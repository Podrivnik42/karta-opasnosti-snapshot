package ru.assistpilot.app

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.assistpilot.app.logging.LogExport
import ru.assistpilot.app.settings.ContactDeveloper
import ru.assistpilot.app.ui.SUPPORT_STUB_TEXT
import java.io.ByteArrayInputStream
import java.io.File
import java.util.zip.ZipInputStream

class SettingsAccTest {
    private fun tempDir(tag: String): File {
        val base = File("build/tmp").apply { mkdirs() }
        return File(base, "$tag-${System.nanoTime()}").apply { mkdirs() }
    }

    @Test
    fun developerEmailIntentSpecMasksAddressAndBuildsSubject() {
        val spec = ContactDeveloper.intentSpec("0.1.11")
        assertEquals("android.intent.action.SENDTO", spec.action)
        assertEquals("mailto:karta.opasnosti@yandex.ru", spec.mailtoUri)
        assertEquals("Ассистент пилота v0.1.11", spec.subject)
        assertEquals("karta.opasnosti@yandex.ru", ContactDeveloper.EMAIL)
        assertEquals("k***@yandex.ru", ContactDeveloper.maskEmail())
        assertNotEquals(ContactDeveloper.EMAIL, ContactDeveloper.maskEmail())
        assertFalse(ContactDeveloper.maskEmail().contains("opasnosti"))
        assertEquals("***", ContactDeveloper.maskEmail("без-собаки"))
    }

    @Test
    fun supportStubAndVersionArePublished() {
        assertEquals(
            "Раздел готовится — реквизиты поддержки появятся в ближайшем обновлении. Развитие проекта продолжается и без поддержки.",
            SUPPORT_STUB_TEXT,
        )
        assertEquals("0.1.11", BuildConfig.VERSION_NAME)
        assertEquals(12, BuildConfig.VERSION_CODE)
    }

    @Test
    fun logExportSmallSingleFileIsPlainText() {
        val dir = tempDir("ap-log-export")
        try {
            assertNull(LogExport.fromDirectory(dir))
            File(dir, "flights.log").writeText("line-1\nline-2\n", Charsets.UTF_8)
            val payload = LogExport.fromDirectory(dir, 1_700_000_000_000L)
            assertNotNull(payload)
            payload!!
            assertEquals("flights.log", payload.fileName)
            assertEquals("text/plain", payload.mimeType)
            assertFalse(payload.zipped)
            assertEquals(listOf("flights.log"), payload.sourceNames)
            assertArrayEquals("line-1\nline-2\n".toByteArray(Charsets.UTF_8), payload.bytes)
            // ровно 1 000 000 байт — ещё не «более 1 МБ»
            File(dir, "flights.log").writeBytes(ByteArray(LogExport.MAX_PLAIN_BYTES.toInt()) { 'x'.code.toByte() })
            assertFalse(LogExport.fromDirectory(dir, 1_700_000_000_000L)!!.zipped)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun logExportOverOneMegabyteBecomesZip() {
        val dir = tempDir("ap-log-zip")
        try {
            File(dir, "flights.log").writeBytes(ByteArray(LogExport.MAX_PLAIN_BYTES.toInt() + 1) { 'x'.code.toByte() })
            File(dir, "other.log").writeText("other", Charsets.UTF_8)
            val payload = LogExport.fromDirectory(dir, 1_700_000_000_000L)
            assertNotNull(payload)
            payload!!
            assertTrue(payload.zipped)
            assertEquals("application/zip", payload.mimeType)
            assertTrue(payload.fileName.startsWith("logs_") && payload.fileName.endsWith(".zip"))
            assertEquals(listOf("flights.log", "other.log"), payload.sourceNames)
            val names = mutableListOf<String>()
            ZipInputStream(ByteArrayInputStream(payload.bytes)).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    names += entry.name
                    zip.closeEntry()
                }
            }
            assertEquals(listOf("flights.log", "other.log"), names)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun logExportSeveralSmallFilesAreCombinedText() {
        val dir = tempDir("ap-log-combine")
        try {
            File(dir, "a.log").writeText("AAAA", Charsets.UTF_8)
            File(dir, "b.log").writeText("BBBB", Charsets.UTF_8)
            val payload = LogExport.fromDirectory(dir, 1_700_000_000_000L)
            assertNotNull(payload)
            payload!!
            assertFalse(payload.zipped)
            assertEquals("text/plain", payload.mimeType)
            assertTrue(payload.fileName.startsWith("logs_") && payload.fileName.endsWith(".log"))
            assertEquals(listOf("a.log", "b.log"), payload.sourceNames)
            val text = String(payload.bytes, Charsets.UTF_8)
            assertTrue(text.contains("===== a.log ====="))
            assertTrue(text.contains("===== b.log ====="))
            assertTrue(text.contains("AAAA"))
            assertTrue(text.contains("BBBB"))
        } finally {
            dir.deleteRecursively()
        }
    }
}
