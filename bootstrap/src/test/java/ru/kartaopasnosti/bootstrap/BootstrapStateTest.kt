package ru.kartaopasnosti.bootstrap

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BootstrapStateTest {
    private val sha = "ac1bd938484d652b0dbc85f62dfbfa951c6495f29103cad139755b81031926b2"
    private val assetName = "karta-opasnosti_v0.10.43_2026-12-28.apk"
    private val url = "https://github.com/Podrivnik42/karta-opasnosti-snapshot/releases/download/v0.10.43/$assetName"
    private val apiJson = """
        {"tag_name":"v0.10.43","body":"Публикация\ncode=73","assets":[
          {"name":"karta-opasnosti_v73_old.apk","size":100,"digest":"sha256:$sha","browser_download_url":"https://github.com/Podrivnik42/karta-opasnosti-snapshot/releases/download/v0.10.43/karta-opasnosti_v73_old.apk"},
          {"name":"karta-opasnosti_installer_v2.apk","size":99999999,"digest":"sha256:$sha","browser_download_url":"https://github.com/Podrivnik42/karta-opasnosti-snapshot/releases/download/v0.10.43/karta-opasnosti_installer_v2.apk"},
          {"name":"checksums.txt","size":70,"digest":null,"browser_download_url":"https://github.com/Podrivnik42/karta-opasnosti-snapshot/releases/download/v0.10.43/checksums.txt"},
          {"name":"$assetName","size":4336044,"digest":"sha256:$sha","browser_download_url":"$url"}
        ]}
    """.trimIndent()
    private val manifestJson = """
        {"code":73,"versionName":"0.10.43","url":"$url","sha256":"$sha","size_bytes":4336044,"notes":"code=73"}
    """.trimIndent()

    @Test fun buttonLabelsCoverAllStatesAndEveryErrorOffersRetry() {
        assertEquals("ПОЛУЧИТЬ ПРИЛОЖЕНИЕ", bootstrapButtonLabel(BootstrapState.Idle))
        assertEquals("ПОИСК РЕЛИЗА…", bootstrapButtonLabel(BootstrapState.Resolving))
        assertEquals("СКАЧИВАНИЕ… 45%", bootstrapButtonLabel(BootstrapState.Downloading(45, 100)))
        assertEquals("ПРОВЕРКА SHA-256…", bootstrapButtonLabel(BootstrapState.Verifying()))
        assertEquals("УСТАНОВИТЬ", bootstrapButtonLabel(BootstrapState.Ready()))
        for (kind in BootstrapFailure.entries) {
            assertEquals("Ошибка $kind обязана предлагать повтор", "ПОВТОРИТЬ", bootstrapButtonLabel(BootstrapState.Error(kind)))
        }
        assertEquals(0, BootstrapState.Downloading(0, 0).percent)
        assertEquals(100, BootstrapState.Downloading(120, 100).percent)
    }

    @Test fun statusMessagesUseOwnerRequiredWordingAndShowShaAfterDownload() {
        assertEquals("нет сети", bootstrapStatusText(BootstrapState.Error(BootstrapFailure.NETWORK)))
        assertEquals("релиз не найден", bootstrapStatusText(BootstrapState.Error(BootstrapFailure.NOT_FOUND)))
        assertEquals("скачивание прервано", bootstrapStatusText(BootstrapState.Error(BootstrapFailure.DOWNLOAD_INTERRUPTED)))
        assertEquals("SHA-256 не совпал с latest.json", bootstrapStatusText(BootstrapState.Error(BootstrapFailure.SHA_MISMATCH)))
        assertEquals("SHA-256 совпал с latest.json: $sha", bootstrapStatusText(BootstrapState.Ready(sha256 = sha)))
        assertEquals("", bootstrapStatusText(BootstrapState.Idle))
        assertTrue(bootstrapStatusText(BootstrapState.Resolving).contains("релиз"))
    }

    @Test fun parseApiSelectsSingleFullApkByPatternAndIgnoresInstallerAndForeignAssets() {
        val r = parseBootstrapRelease(apiJson)
        assertNotNull(r)
        assertEquals(73, r!!.code)
        assertEquals("v0.10.43", r.tagName)
        assertEquals("0.10.43", r.versionName)
        assertEquals(assetName, r.assetName)
        assertEquals(url, r.downloadUrl)
        assertEquals(4_336_044L, r.sizeBytes)
        assertEquals("sha256:$sha", r.digest)
        assertTrue(isFullApkAssetName("karta-opasnosti_v0.10.45_2026-12-29.apk"))
        assertFalse(isFullApkAssetName("karta-opasnosti_installer_v2.apk"))
        assertFalse(isFullApkAssetName("karta-opasnosti_v1.apk.sha256"))
        assertFalse(isFullApkAssetName("other_karta-opasnosti_v1.apk"))
        assertNull("404/пустой объект — релиз не найден", parseBootstrapRelease("{\"message\":\"Not Found\"}"))
        val onlyInstaller = apiJson
            .replace("karta-opasnosti_v73_old.apk", "karta-opasnosti_old_installer.apk")
            .replace(assetName, "karta-opasnosti_installer_full.apk")
        assertNull("только installer — релиз не найден", parseBootstrapRelease(onlyInstaller))
    }

    @Test fun chosenReleaseMatchesPagesManifestAndDetectsVersionOrDigestMismatch() {
        val release = parseBootstrapRelease(apiJson)!!
        val manifest = parseBootstrapManifest(manifestJson)!!
        assertEquals("0.10.43", manifest.versionName)
        assertEquals(sha, manifest.sha256)
        assertNull(manifestMismatch(release, manifest))
        assertEquals(BootstrapFailure.MANIFEST_MISMATCH, manifestMismatch(release, manifest.copy(versionName = "0.10.44")))
        assertEquals(BootstrapFailure.MANIFEST_MISMATCH, manifestMismatch(release, manifest.copy(url = "https://example.invalid/app.apk")))
        assertEquals(BootstrapFailure.MANIFEST_MISMATCH, manifestMismatch(release, manifest.copy(sha256 = "0".repeat(64))))
        assertNull("битый latest.json", parseBootstrapManifest("{\"sha256\":\"1234\"}"))
        val noDigest = parseBootstrapRelease(apiJson.replace("\"digest\":\"sha256:$sha\",", ""))
        assertNotNull("API digest необязателен: истина сверяется с latest.json", noDigest)
        assertNull(manifestMismatch(noDigest!!, manifest))
    }

    @Test fun shaVerificationAcceptsManifestBoundApkAndRejectsBrokenOrTruncatedFile() {
        val file = Files.createTempFile("bootstrap-sha-v2", ".apk").toFile()
        try {
            file.writeBytes(byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8))
            val manifest = BootstrapManifest(1, "1.0", "https://example.invalid/app.apk", sha256Hex(file), 8L)
            assertTrue(verifyDownloadedAgainstManifest(file, manifest))
            assertTrue(verifySha256(file, "sha256:${manifest.sha256}"))
            assertFalse("недобор размера — прерывание", verifyDownloadedAgainstManifest(file, manifest.copy(sizeBytes = 9L)))
            val broken = file.apply { writeBytes(byteArrayOf(1, 2, 3, 4, 5, 6, 7, 9)) }
            assertFalse(verifyDownloadedAgainstManifest(broken, manifest))
            assertFalse(verifySha256(broken, "sha256:1234"))
            assertFalse(verifySha256(File(file.parentFile, "missing-bootstrap.apk"), manifest.sha256))
        } finally {
            file.delete()
        }
    }

    @Test fun notFound404NetworkBreakAndRetryAreDistinctAndActionable() {
        assertEquals(BootstrapFailure.NOT_FOUND, metadataFailureForHttp(404))
        assertEquals(BootstrapFailure.NETWORK, metadataFailureForHttp(503))
        assertNotNull(metadataFailureForHttp(500))
        assertEquals(BootstrapFailure.NETWORK, metadataFailureForHttp(500))
        assertNull(downloadFailureFor(expected = 100, received = 100, completedNormally = true))
        assertEquals(BootstrapFailure.DOWNLOAD_INTERRUPTED, downloadFailureFor(expected = 100, received = 99, completedNormally = true))
        assertEquals(BootstrapFailure.DOWNLOAD_INTERRUPTED, downloadFailureFor(expected = 100, received = 100, completedNormally = false))
        val failed = BootstrapState.Error(BootstrapFailure.DOWNLOAD_INTERRUPTED)
        assertEquals("ПОВТОРИТЬ", bootstrapButtonLabel(failed))
        assertEquals(BootstrapUserAction.DOWNLOAD, bootstrapUserAction(failed, hasPendingFile = false))
        assertEquals(BootstrapUserAction.NONE, bootstrapUserAction(BootstrapState.Downloading(1, 100), hasPendingFile = false))
        assertEquals(BootstrapUserAction.INSTALL, bootstrapUserAction(BootstrapState.Ready(), hasPendingFile = true))
        assertEquals(BootstrapUserAction.INSTALL, bootstrapUserAction(BootstrapState.Error(BootstrapFailure.INSTALL_DENIED), hasPendingFile = true))
        assertEquals(BootstrapUserAction.DOWNLOAD, bootstrapUserAction(BootstrapState.Error(BootstrapFailure.NETWORK), hasPendingFile = true))
    }

    @Test fun releaseInfoScreenShowsSelectedVersionAndAssetBeforeAndAfterDownload() {
        val release = parseBootstrapRelease(apiJson)!!
        val expected = "v0.10.43 · $assetName"
        assertEquals(expected, bootstrapReleaseInfo(BootstrapState.Downloading(1, 4336044, release)))
        assertEquals(expected, bootstrapReleaseInfo(BootstrapState.Verifying(release)))
        assertEquals(expected, bootstrapReleaseInfo(BootstrapState.Ready(release, sha)))
        assertEquals(expected, bootstrapReleaseInfo(BootstrapState.Error(BootstrapFailure.NETWORK, release)))
        assertNull(bootstrapReleaseInfo(BootstrapState.Idle))
    }

    @Test fun canonicalScreenTextsAreExact() {
        assertEquals("ТУРИСТ приветствует вас", BootstrapText.GREETING)
        assertEquals("ИНФОРМ БЮРО / Карты опасности", BootstrapText.TITLE)
        assertTrue(BootstrapText.ANNOUNCEMENT.startsWith("Добрый день, уважаемые коллеги!\n\nВашему вниманию"))
        assertTrue(BootstrapText.ANNOUNCEMENT.endsWith("используйте официальные каналы экстренных служб."))
        assertEquals("Прочитайте внимательно, что написано, — и для получения рабочей версии приложения нажмите кнопку «Получить приложение».", BootstrapText.CALL)
        assertEquals("ПОЛУЧИТЬ ПРИЛОЖЕНИЕ", BootstrapText.BUTTON)
        assertEquals("~2,6 МБ · далее обновления автоматически в приложении", BootstrapText.CAPTION)
        assertEquals("ПОБЕДА БУДЕТ ЗА НАМИ", BootstrapText.FINAL)
    }
}
