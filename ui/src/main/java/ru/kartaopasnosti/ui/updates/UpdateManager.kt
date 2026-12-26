package ru.kartaopasnosti.ui.updates

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class UpdateManager(
    context: Context,
    private val currentCode: Int,
    private val currentName: String,
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val updatesDir = File(appContext.filesDir, "updates")
    private val flag = File(updatesDir, "update-in-progress.flag")
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()
    private var job: Job? = null
    private var apkFile: File? = null

    fun checkForUpdates() {
        if (job?.isActive == true) return
        job = scope.launch {
            _state.value = UpdateState.Checking
            try {
                val release = withContext(Dispatchers.IO) { fetchLatest() }
                _state.value = when {
                    isUpdateAvailable(release, currentCode) -> UpdateState.Available(release)
                    isCurrentRelease(release, currentCode, currentName) -> UpdateState.UpToDate
                    else -> UpdateState.Error("Не удалось определить версию. Проверьте SHA вручную.")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _state.value = UpdateState.Error(updateErrorMessage(e))
            }
        }
    }

    fun downloadAndInstall() {
        val release = (_state.value as? UpdateState.Available)?.release ?: return
        if (job?.isActive == true) return
        job = scope.launch {
            if (!updatesDir.exists()) updatesDir.mkdirs()
            val target = File(updatesDir, "karta-opasnosti-${release.tagName}.apk")
            val part = File(updatesDir, "${target.name}.part")
            apkFile = target
            try {
                _state.value = UpdateState.Downloading(0L, release.sizeBytes)
                withContext(Dispatchers.IO) { download(release, part) { done -> _state.value = UpdateState.Downloading(done, release.sizeBytes) } }
                _state.value = UpdateState.Verifying
                val valid = withContext(Dispatchers.IO) { verifyApkSha256(part, release.digest) }
                if (!valid) {
                    part.delete()
                    _state.value = UpdateState.Error("Ошибка целостности, обновление отменено")
                    return@launch
                }
                if (target.exists()) target.delete()
                if (!part.renameTo(target)) { part.delete(); error("Не удалось сохранить APK") }
                startInstallation(target, release)
            } catch (e: CancellationException) {
                part.delete()
                target.delete()
                apkFile = null
                _state.value = UpdateState.Idle
                throw e
            } catch (e: Throwable) {
                part.delete()
                _state.value = UpdateState.Error(updateErrorMessage(e))
            }
        }
    }

    fun cancelDownload() {
        job?.cancel()
        job = null
    }

    fun cancelInstallation() {
        apkFile?.delete()
        flag.delete()
        apkFile = null
        _state.value = UpdateState.Idle
    }

    fun allowInstall() {
        val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${appContext.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { appContext.startActivity(intent) }
    }

    /** Вызывается при возврате в приложение: разрешение могло быть выдано или установка отменена. */
    fun onResume() {
        val release = (_state.value as? UpdateState.PermissionRequired)?.release ?: return
        if (appContext.packageManager.canRequestPackageInstalls()) {
            val file = apkFile ?: return
            if (file.isFile) startInstallation(file, release)
        } else {
            // Пользователь вернулся из системного диалога/настроек без разрешения.
            _state.value = UpdateState.PermissionRequired(release)
        }
    }

    private fun startInstallation(file: File, release: UpdateRelease) {
        if (!updatesDir.exists()) updatesDir.mkdirs()
        flag.writeText((release.code ?: currentCode + 1).toString())
        if (!appContext.packageManager.canRequestPackageInstalls()) {
            // ACTION_INSTALL_PACKAGE впервые показывает штатный системный запрос разрешения.
            runCatching { appContext.startActivity(installIntent(file)) }
            _state.value = UpdateState.PermissionRequired(release)
            return
        }
        try {
            appContext.startActivity(installIntent(file))
            _state.value = UpdateState.Installing
        } catch (e: Throwable) {
            _state.value = UpdateState.Error("Не удалось запустить установку: ${e.message ?: "ошибка"}")
        }
    }

    private fun installIntent(file: File): Intent {
        val uri = FileProvider.getUriForFile(appContext, "${appContext.packageName}.fileprovider", file)
        return Intent(Intent.ACTION_INSTALL_PACKAGE).setData(uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    private fun fetchLatest(): UpdateRelease = loadLatestWithFallback(
        manifest = { fetchText(UPDATE_MANIFEST_URL).let(::parseUpdateManifest) },
        apiFallback = { fetchText(UPDATE_API_URL, "application/vnd.github+json").let(::parseLatestRelease) },
    )

    private fun fetchText(url: String, accept: String = "application/json"): String {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 20_000
            setRequestProperty("Accept", accept)
            setRequestProperty("User-Agent", "KartaOpasnosti/$currentName")
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IOException("HTTP $code")
            return connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private suspend fun download(release: UpdateRelease, part: File, onProgress: (Long) -> Unit) {
        if (!isAllowedUpdateUrl(release.downloadUrl)) throw IOException("Недопустимый адрес")
        val connection = (URL(release.downloadUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("User-Agent", "KartaOpasnosti/$currentName")
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IOException("HTTP $code")
            var done = 0L
            connection.inputStream.use { input ->
                part.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buffer)
                        if (n < 0) break
                        output.write(buffer, 0, n)
                        done += n
                        onProgress(done)
                    }
                }
            }
        } finally {
            connection.disconnect()
        }
    }

    fun close() {
        job?.cancel()
        scope.cancel()
    }

    companion object {
        /** Новый процесс: флаг означает, что установка не завершилась; APK и флаг удаляются. */
        fun cleanupOnStart(context: Context) {
            val dir = File(context.applicationContext.filesDir, "updates")
            if (!dir.exists()) return
            val flag = File(dir, "update-in-progress.flag")
            if (!flag.exists()) return
            dir.listFiles()?.forEach { file -> if (file.name.endsWith(".apk") || file.name.endsWith(".part") || file == flag) file.delete() }
            flag.delete()
        }
    }
}
