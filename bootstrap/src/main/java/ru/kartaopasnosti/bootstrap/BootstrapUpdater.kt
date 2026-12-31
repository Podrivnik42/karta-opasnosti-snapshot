package ru.kartaopasnosti.bootstrap

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

private class ReleaseNotFoundException(message: String) : IOException(message)
private class DownloadInterruptedException(message: String) : IOException(message)
private class ManifestInvalidException(message: String) : IOException(message)

/**
 * Установщик v2: releases/latest → asset по шаблону → latest.json Pages → download →
 * SHA-256/размер → системный установщик Android. Имена файлов не захардкожены.
 */
class BootstrapUpdater(
    private val activity: Activity,
    private val render: (BootstrapState) -> Unit,
) {
    private val context = activity.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val dir = File(context.filesDir, "updates")
    private val flag = File(dir, "update-in-progress.flag")
    @Volatile private var state: BootstrapState = BootstrapState.Idle
    @Volatile private var busy = false
    private var pendingFile: File? = null
    private var pendingCode = 0
    private var pendingRelease: BootstrapRelease? = null
    private var pendingSha: String? = null
    private var awaitingInstallResult = false
    private var waitingForPermission = false

    fun onButton() {
        if (busy) return
        val pending = pendingFile?.takeIf { it.isFile }
        when (bootstrapUserAction(state, pending != null)) {
            BootstrapUserAction.INSTALL -> if (pending != null) install(pending, pendingCode)
            BootstrapUserAction.DOWNLOAD -> startDownload()
            BootstrapUserAction.NONE -> Unit
        }
    }

    private fun publish(next: BootstrapState) {
        state = next
        main.post { render(next) }
    }

    private fun startDownload() {
        if (busy) return
        busy = true
        pendingFile = null
        pendingCode = 0
        pendingRelease = null
        pendingSha = null
        Thread({
            val part = File(dir, "bootstrap-release.apk.part")
            val target = File(dir, "bootstrap-release.apk")
            var release: BootstrapRelease? = null
            try {
                publish(BootstrapState.Resolving)
                release = fetchRelease()
                val manifest = fetchManifest()
                manifestMismatch(release, manifest)?.let {
                    publish(BootstrapState.Error(it, release))
                    return@Thread
                }
                if (!dir.exists()) dir.mkdirs()
                part.delete()
                publish(BootstrapState.Downloading(0, release.sizeBytes, release))
                download(release, part)
                publish(BootstrapState.Verifying(release))
                val actualSha = sha256Hex(part)
                if (part.length() != manifest.sizeBytes || !actualSha.equals(manifest.sha256, ignoreCase = true)) {
                    part.delete()
                    publish(BootstrapState.Error(BootstrapFailure.SHA_MISMATCH, release))
                    return@Thread
                }
                if (target.exists()) target.delete()
                if (!part.renameTo(target)) {
                    part.delete()
                    publish(BootstrapState.Error(BootstrapFailure.OTHER, release))
                    return@Thread
                }
                pendingFile = target
                pendingCode = release.code
                pendingRelease = release
                pendingSha = actualSha
                publish(BootstrapState.Ready(release, actualSha))
                // SHA-256 и версия остаются на экране до явного нажатия «УСТАНОВИТЬ»:
                // системный установщик не перекрывает экран проверки сразу после загрузки.
            } catch (e: ReleaseNotFoundException) {
                part.delete()
                publish(BootstrapState.Error(BootstrapFailure.NOT_FOUND, release))
            } catch (e: DownloadInterruptedException) {
                part.delete()
                publish(BootstrapState.Error(BootstrapFailure.DOWNLOAD_INTERRUPTED, release))
            } catch (e: ManifestInvalidException) {
                part.delete()
                publish(BootstrapState.Error(BootstrapFailure.MANIFEST_MISMATCH, release))
            } catch (e: IOException) {
                part.delete()
                publish(BootstrapState.Error(BootstrapFailure.NETWORK, release))
            } catch (e: Throwable) {
                part.delete()
                publish(BootstrapState.Error(BootstrapFailure.OTHER, release))
            } finally {
                busy = false
            }
        }, "bootstrap-download-v2").start()
    }

    private fun open(url: String, accept: String, readTimeoutMs: Int): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = readTimeoutMs
            instanceFollowRedirects = true
            setRequestProperty("Accept", accept)
            setRequestProperty("User-Agent", "InformBuroBootstrap/2.0")
        }

    private fun fetchRelease(): BootstrapRelease {
        val connection = open(API_URL, "application/vnd.github+json", 20_000)
        try {
            val status = connection.responseCode
            if (status == 404) throw ReleaseNotFoundException("HTTP 404 releases/latest")
            if (status !in 200..299) throw IOException("HTTP $status releases/latest")
            val json = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            return parseBootstrapRelease(json) ?: throw ReleaseNotFoundException("В релизе нет полного APK по шаблону")
        } finally {
            connection.disconnect()
        }
    }

    private fun fetchManifest(): BootstrapManifest {
        val connection = open(MANIFEST_URL, "application/json", 20_000)
        try {
            val status = connection.responseCode
            if (status !in 200..299) throw IOException("HTTP $status latest.json")
            val json = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            return parseBootstrapManifest(json) ?: throw ManifestInvalidException("Некорректный latest.json")
        } finally {
            connection.disconnect()
        }
    }

    private fun download(release: BootstrapRelease, part: File) {
        val connection = open(release.downloadUrl, "application/octet-stream", 30_000)
        var downloaded = 0L
        var completedNormally = false
        try {
            val status = try {
                connection.responseCode
            } catch (e: IOException) {
                throw DownloadInterruptedException("Обрыв соединения до ответа: ${e.message}")
            }
            if (status == 404) throw ReleaseNotFoundException("HTTP 404 asset")
            if (status !in 200..299) throw DownloadInterruptedException("HTTP $status asset")
            var lastPercent = -1
            try {
                connection.inputStream.use { input ->
                    part.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val n = try {
                                input.read(buffer)
                            } catch (e: IOException) {
                                throw DownloadInterruptedException("Обрыв потока: ${e.message}")
                            }
                            if (n < 0) break
                            if (downloaded + n > release.sizeBytes) {
                                throw DownloadInterruptedException("Получено больше ожидаемого размера")
                            }
                            output.write(buffer, 0, n)
                            downloaded += n
                            val percent = ((downloaded * 100) / release.sizeBytes).toInt().coerceIn(0, 100)
                            if (percent != lastPercent) {
                                lastPercent = percent
                                publish(BootstrapState.Downloading(downloaded, release.sizeBytes, release))
                            }
                        }
                    }
                }
                completedNormally = true
            } catch (e: DownloadInterruptedException) {
                throw e
            } catch (e: IOException) {
                throw DownloadInterruptedException("Обрыв записи: ${e.message}")
            }
        } finally {
            connection.disconnect()
        }
        downloadFailureFor(release.sizeBytes, downloaded, completedNormally)?.let {
            throw DownloadInterruptedException("Получено $downloaded из ${release.sizeBytes} байт")
        }
    }

    private fun install(file: File, code: Int) {
        if (!context.packageManager.canRequestPackageInstalls()) {
            awaitingInstallResult = true
            waitingForPermission = true
            publish(BootstrapState.Error(BootstrapFailure.INSTALL_DENIED, pendingRelease))
            runCatching { context.startActivity(installIntent(file)) }
            return
        }
        if (!dir.exists()) dir.mkdirs()
        flag.writeText(code.toString())
        awaitingInstallResult = true
        waitingForPermission = false
        publish(BootstrapState.Ready(pendingRelease, pendingSha))
        try {
            context.startActivity(installIntent(file))
        } catch (e: Throwable) {
            awaitingInstallResult = false
            publish(BootstrapState.Error(BootstrapFailure.INSTALL_DENIED, pendingRelease))
        }
    }

    private fun installIntent(file: File): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return Intent(Intent.ACTION_INSTALL_PACKAGE).setData(uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /** Возврат из системного диалога/установщика. */
    fun onResume() {
        if (!awaitingInstallResult) return
        val file = pendingFile ?: return
        if (waitingForPermission) {
            if (context.packageManager.canRequestPackageInstalls()) {
                waitingForPermission = false
                awaitingInstallResult = false
                install(file, pendingCode)
            } else {
                awaitingInstallResult = false
                publish(BootstrapState.Error(BootstrapFailure.INSTALL_DENIED, pendingRelease))
            }
        } else {
            awaitingInstallResult = false
            if (file.exists()) {
                publish(BootstrapState.Error(BootstrapFailure.INSTALL_DENIED, pendingRelease))
            }
        }
    }

    fun close() {
        main.removeCallbacksAndMessages(null)
    }

    companion object {
        const val API_URL = "https://api.github.com/repos/Podrivnik42/karta-opasnosti-snapshot/releases/latest"
        const val MANIFEST_URL = "https://podrivnik42.github.io/karta-opasnosti-snapshot/latest.json"
    }
}
