package ru.kartaopasnosti.ui.updates

import java.io.File
import java.io.IOException
import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class UpdateCoreTest {
    @get:Rule val temp = TemporaryFolder()
    private val sha = "616d0644a77f9d1ed85a91656bd94ecbd7c763b4c407ae48a4091f13219ed904"
    private fun response(notes: String = "SHA-256: abc | code=37", digest: String = "sha256:$sha", size: Long = 11_746_866L) =
        """{"tag_name":"v0.10.7","body":"$notes","assets":[{"browser_download_url":"https://github.com/Podrivnik42/karta-opasnosti-snapshot/releases/download/v0.10.7/karta.apk","size":$size,"digest":"$digest"}]}"""

    @Test fun parsesCode37FromNotesAndReleaseAsset() {
        assertEquals(37, parseReleaseCode("SHA-256: abc | code=37"))
        assertEquals(42, parseReleaseCode("code=42"))
        val r = parseLatestRelease(response())
        assertEquals("v0.10.7", r.tagName); assertEquals(37, r.code)
        assertEquals(11_746_866L, r.sizeBytes); assertEquals("sha256:$sha", r.digest)
        assertTrue(isUpdateAvailable(r, 36))
    }

    @Test fun notesWithoutCodeIsUnknownNotDowngradeOrUpdate() {
        val r = parseLatestRelease(response(notes = "SHA-256: only"))
        assertEquals(null, r.code)
        assertFalse(isUpdateAvailable(r, 36))
        assertFalse(isCurrentRelease(r, 36, "0.10.6"))
        assertTrue(isCurrentRelease(r, 37, "0.10.7"))
    }

    @Test fun shaVerificationAcceptsGoodAndRejectsCorruptFile() {
        val file = temp.newFile("update.apk")
        file.writeBytes(byteArrayOf(1, 2, 3, 4, 5))
        val good = "sha256:" + MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }
        assertTrue(verifyApkSha256(file, good))
        assertFalse(verifyApkSha256(file, "sha256:" + "0".repeat(64)))
        assertFalse(verifyApkSha256(file, null))
        assertFalse(verifyApkSha256(file, "md5:1234"))
    }

    @Test fun statusStringsCoverAvailableDownloadVerifyCancelAndPermission() {
        val r = parseLatestRelease(response())
        assertEquals("Вы последней версии", updateStatusText(UpdateState.UpToDate, "Версия 0.10.7 (сборка 37)"))
        assertTrue(updateStatusText(UpdateState.Available(r), "").startsWith("Доступно: v0.10.7 (сборка 37), 11.2 МБ"))
        assertEquals("Скачивание… 45%", updateStatusText(UpdateState.Downloading(45, 100), ""))
        assertEquals("Проверка SHA-256…", updateStatusText(UpdateState.Verifying, ""))
        assertEquals("Установка запущена", updateStatusText(UpdateState.Installing, ""))
        assertTrue(updateStatusText(UpdateState.PermissionRequired(r), "").contains("Разрешить установку"))
        assertEquals("Ошибка целостности, обновление отменено", updateStatusText(UpdateState.Error("Ошибка целостности, обновление отменено"), ""))
    }

    @Test fun networkFailureHasClearNoConnectionState() {
        assertEquals("Нет соединения", updateErrorMessage(IOException("Failed to connect")))
        assertEquals("Нет соединения", updateStatusText(UpdateState.Error(updateErrorMessage(IOException())), ""))
    }

    @Test fun downloadAcceptsOnlyHttpsReleaseAssetOfThisRepository() {
        assertTrue(isAllowedUpdateUrl("https://github.com/Podrivnik42/karta-opasnosti-snapshot/releases/download/v0.10.7/karta.apk"))
        assertFalse(isAllowedUpdateUrl("http://github.com/Podrivnik42/karta-opasnosti-snapshot/releases/download/v0.10.7/karta.apk"))
        assertFalse(isAllowedUpdateUrl("https://evil.example/Podrivnik42/karta-opasnosti-snapshot/releases/download/x/karta.apk"))
        assertFalse(isAllowedUpdateUrl("https://github.com/Other/repo/releases/download/v0.10.7/karta.apk"))
    }
}
