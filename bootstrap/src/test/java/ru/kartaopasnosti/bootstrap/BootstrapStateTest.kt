package ru.kartaopasnosti.bootstrap

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BootstrapStateTest {
    @Test fun buttonLabelsCoverIdleDownloadingReadyAndErrors() {
        assertEquals("ПОЛУЧИТЬ ПРИЛОЖЕНИЕ", bootstrapButtonLabel(BootstrapState.Idle))
        assertEquals("СКАЧИВАНИЕ… 45%", bootstrapButtonLabel(BootstrapState.Downloading(45, 100)))
        assertEquals("ПРОВЕРКА SHA-256…", bootstrapButtonLabel(BootstrapState.Verifying))
        assertEquals("ГОТОВО К УСТАНОВКЕ", bootstrapButtonLabel(BootstrapState.Ready))
        assertEquals("ПОВТОРИТЬ", bootstrapButtonLabel(BootstrapState.Error(BootstrapFailure.NETWORK)))
        assertEquals("ПОВТОРИТЬ", bootstrapButtonLabel(BootstrapState.Error(BootstrapFailure.SHA_MISMATCH)))
        assertEquals("ПОВТОРИТЬ", bootstrapButtonLabel(BootstrapState.Error(BootstrapFailure.INSTALL_DENIED)))
        assertEquals("ПОЛУЧИТЬ ПРИЛОЖЕНИЕ", bootstrapButtonLabel(BootstrapState.Error(BootstrapFailure.NOT_FOUND)))
        assertEquals(0, BootstrapState.Downloading(0, 0).percent)
        assertEquals(100, BootstrapState.Downloading(120, 100).percent)
    }

    @Test fun statusMessagesExplainErrorsAndNotFound() {
        assertEquals("Ошибка сети. Проверьте соединение и повторите.", bootstrapStatusText(BootstrapState.Error(BootstrapFailure.NETWORK)))
        assertEquals("SHA не совпал. Повторите загрузку.", bootstrapStatusText(BootstrapState.Error(BootstrapFailure.SHA_MISMATCH)))
        assertEquals("Установка отклонена. Разрешите установку в настройках.", bootstrapStatusText(BootstrapState.Error(BootstrapFailure.INSTALL_DENIED)))
        assertEquals("Ничего не найдено, попробуйте позже", bootstrapStatusText(BootstrapState.Error(BootstrapFailure.NOT_FOUND)))
        assertEquals("", bootstrapStatusText(BootstrapState.Idle))
    }

    @Test fun shaVerificationAcceptsGoodApkAndRejectsBrokenOrMalformedDigest() {
        val file = Files.createTempFile("bootstrap-sha", ".apk").toFile()
        try {
            file.writeBytes(byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8))
            val good = "sha256:" + sha256Hex(file)
            assertTrue(verifySha256(file, good))
            assertTrue(verifySha256(file, good.uppercase()))
            val broken = file.apply { writeBytes(byteArrayOf(1, 2, 3, 4, 5, 6, 7, 9)) }
            assertFalse(verifySha256(broken, good))
            assertFalse(verifySha256(broken, "sha256:1234"))
            assertFalse(verifySha256(File(file.parentFile, "missing-bootstrap.apk"), good))
        } finally {
            file.delete()
        }
    }

    @Test fun latestReleaseJsonParsesCode45AssetSizeAndDigest() {
        val hash = "15d13d2c4ace91a0ca946a7a155cf42a9a51f90d9a717e7193a10a7674c0fd72"
        val json = """{"tag_name":"v0.10.15","body":"Уведомления о новых релизах и раздел «О задержке данных»\n- Пункт\ncode=45","assets":[{"name":"karta-opasnosti_v15_2026-12-25.apk","size":2710360,"digest":"sha256:$hash","browser_download_url":"https://github.com/Podrivnik42/karta-opasnosti-snapshot/releases/download/v0.10.15/karta-opasnosti_v15_2026-12-25.apk"}]}"""
        val r = parseBootstrapRelease(json)
        assertNotNull(r)
        assertEquals(45, r!!.code)
        assertEquals("v0.10.15", r.tagName)
        assertEquals("karta-opasnosti_v15_2026-12-25.apk", r.assetName)
        assertEquals(2_710_360L, r.sizeBytes)
        assertEquals("sha256:$hash", r.digest)
        assertTrue(r.notes.contains("code=45"))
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
