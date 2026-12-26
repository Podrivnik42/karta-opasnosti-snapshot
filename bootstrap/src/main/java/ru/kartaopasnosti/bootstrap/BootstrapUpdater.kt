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

/** Минимальный установщик: releases/latest → download → SHA-256 → ACTION_INSTALL_PACKAGE. */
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
    private var awaitingInstallResult = false
    private var waitingForPermission = false

    fun onButton() {
        if (busy) return
        val pending = pendingFile
        if (pending != null && pending.isFile &&
            (state == BootstrapState.Ready || (state as? BootstrapState.Error)?.kind == BootstrapFailure.INSTALL_DENIED)
        ) {
            install(pending, pendingCode)
        } else {
            startDownload()
        }
    }

    private fun publish(next: BootstrapState) {
        state = next
        main.post { render(next) }
    }

    private fun startDownload() {
        busy = true
        Thread({
            val part = File(dir, "bootstrap-release.apk.part")
            val target = File(dir, "bootstrap-release.apk")
            try {
                publish(BootstrapState.Downloading(0, 1))
                val release = fetchRelease()
                if (release.code <= 1) {
                    publish(BootstrapState.Error(BootstrapFailure.NOT_FOUND))
                    return@Thread
                }
                if (!dir.exists()) dir.mkdirs()
                part.delete()
                publish(BootstrapState.Downloading(0, release.sizeBytes))
                download(release, part)
                publish(BootstrapState.Verifying)
                if (!verifySha256(part, release.digest)) {
                    part.delete()
                    publish(BootstrapState.Error(BootstrapFailure.SHA_MISMATCH))
                    return@Thread
                }
                if (target.exists()) target.delete()
                if (!part.renameTo(target)) {
                    part.delete()
                    publish(BootstrapState.Error(BootstrapFailure.OTHER))
                    return@Thread
                }
                pendingFile = target
                pendingCode = release.code
                publish(BootstrapState.Ready)
                main.post { install(target, release.code) }
            } catch (e: IOException) {
                part.delete()
                publish(BootstrapState.Error(BootstrapFailure.NETWORK))
            } catch (e: Throwable) {
                part.delete()
                publish(BootstrapState.Error(BootstrapFailure.OTHER))
            } finally {
                busy = false
            }
        }, "bootstrap-download").start()
    }

    private fun fetchRelease(): BootstrapRelease {
        val connection = (URL(API_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 20_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "InformBuroBootstrap/1.0")
        }
        try {
            if (connection.responseCode !in 200..299) throw IOException("HTTP ${connection.responseCode}")
            val json = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            return parseBootstrapRelease(json) ?: throw IOException("Некорректный ответ releases/latest")
        } finally {
            connection.disconnect()
        }
    }

    private fun download(release: BootstrapRelease, part: File) {
        val connection = (URL(release.downloadUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("User-Agent", "InformBuroBootstrap/1.0")
        }
        try {
            if (connection.responseCode !in 200..299) throw IOException("HTTP ${connection.responseCode}")
            var downloaded = 0L
            var lastPercent = -1
            connection.inputStream.use { input ->
                part.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        output.write(buffer, 0, n)
                        downloaded += n
                        val percent = ((downloaded * 100) / release.sizeBytes).toInt().coerceIn(0, 100)
                        if (percent != lastPercent) {
                            lastPercent = percent
                            publish(BootstrapState.Downloading(downloaded, release.sizeBytes))
                        }
                    }
                }
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun install(file: File, code: Int) {
        if (!context.packageManager.canRequestPackageInstalls()) {
            awaitingInstallResult = true
            waitingForPermission = true
            publish(BootstrapState.Error(BootstrapFailure.INSTALL_DENIED))
            runCatching { context.startActivity(installIntent(file)) }
            return
        }
        if (!dir.exists()) dir.mkdirs()
        flag.writeText(code.toString())
        awaitingInstallResult = true
        waitingForPermission = false
        publish(BootstrapState.Ready)
        try {
            context.startActivity(installIntent(file))
        } catch (e: Throwable) {
            awaitingInstallResult = false
            publish(BootstrapState.Error(BootstrapFailure.INSTALL_DENIED))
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
                publish(BootstrapState.Error(BootstrapFailure.INSTALL_DENIED))
            }
        } else {
            awaitingInstallResult = false
            if (file.exists()) publish(BootstrapState.Error(BootstrapFailure.INSTALL_DENIED))
        }
    }

    fun close() {
        main.removeCallbacksAndMessages(null)
    }

    companion object {
        const val API_URL = "https://api.github.com/repos/Podrivnik42/karta-opasnosti-snapshot/releases/latest"
    }
}
