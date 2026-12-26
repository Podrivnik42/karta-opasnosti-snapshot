package ru.kartaopasnosti.ui.logging

import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FileEventLogTest {
    @get:Rule
    val temp = TemporaryFolder()

    private class DirectorySink(private val directory: File) : EventLogSink {
        val current = File(directory, FileEventLog.FILE_NAME)
        val backup = File(directory, FileEventLog.BACKUP_NAME)

        override fun currentSize(): Long = if (current.exists()) current.length() else 0L

        override fun append(text: String) {
            FileOutputStream(current, true).use { it.write(text.toByteArray(StandardCharsets.UTF_8)) }
        }

        override fun rotateToBackup(): Boolean {
            if (!current.exists()) return false
            if (backup.exists()) backup.delete()
            if (!current.renameTo(backup)) return false
            current.createNewFile()
            return true
        }

        override fun truncateCurrent(): Boolean {
            if (!current.exists()) current.createNewFile()
            FileOutputStream(current, false).close()
            return true
        }
    }

    @Test
    fun fileOverTwoMegabytesRotatesToLog1AndStartsNewEmptyFile() {
        val sink = DirectorySink(temp.root)
        FileOutputStream(sink.current, false).use { it.write(ByteArray(2 * 1024 * 1024 + 1) { 'x'.code.toByte() }) }
        val oldSize = sink.current.length()
        assertTrue("Исходный файл больше 2 МБ", oldSize > FileEventLog.DEFAULT_LIMIT_BYTES)

        val log = FileEventLog.forTest(sink)
        log.log("TEST", "строка после превышения")

        assertTrue("Ротация создана", sink.backup.exists())
        assertTrue("Старый файл стал log-1", sink.backup.length() > oldSize)
        assertTrue("Новый текущий файл существует", sink.current.exists())
        assertEquals("Новый текущий файл пуст", 0L, sink.current.length())
    }

    @Test
    fun secondFileEventLogInstanceAppendsAndKeepsFirstLine() {
        val firstSink = DirectorySink(temp.root)
        val first = FileEventLog.forTest(firstSink)
        first.log("Snapshot", "первая строка")
        val firstLine = firstSink.current.readText(Charsets.UTF_8).lines().first()

        val secondSink = DirectorySink(temp.root)
        val second = FileEventLog.forTest(secondSink)
        second.log("Snapshot", "вторая строка")

        val lines = secondSink.current.readText(Charsets.UTF_8).lines().filter { it.isNotBlank() }
        assertEquals(2, lines.size)
        assertEquals(firstLine, lines.first())
        assertTrue(lines.last().endsWith("| Snapshot | вторая строка"))
    }

    @Test
    fun lineUsesDeviceOffsetTimestampTagAndMessage() {
        val sink = DirectorySink(temp.root)
        val log = FileEventLog.forTest(sink)
        log.log("AlertEffects", "id=7 kind=ALERT place=Лазурное activated_at=10:05")
        val line = sink.current.readText(Charsets.UTF_8)
        assertTrue(
            Regex("""^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(?:[+-]\d{2}:\d{2}|Z) \| AlertEffects \| id=7 kind=ALERT place=Лазурное activated_at=10:05\n$""")
                .matches(line),
        )
    }

    @Test
    fun mediaStoreFailureIsWrittenToInternalFallbackWithReasonAndDoesNotLoseEvent() {
        val fallback = DirectorySink(temp.newFolder("internal-files"))
        var primaryCalls = 0
        val failingMediaStore = object : EventLogSink {
            override fun currentSize(): Long {
                primaryCalls++
                throw SecurityException("insert denied by provider")
            }
            override fun append(text: String) {
                primaryCalls++
                throw SecurityException("insert denied by provider")
            }
            override fun rotateToBackup(): Boolean = throw SecurityException("insert denied by provider")
            override fun truncateCurrent(): Boolean = throw SecurityException("insert denied by provider")
        }
        val log = FileEventLog.forTest(failingMediaStore, fallbackSink = fallback)
        log.log("Snapshot", "получен снапшот: записей=34, fresh событий=8")

        val text = fallback.current.readText(Charsets.UTF_8)
        assertTrue(text.contains("| FileEventLog | MEDIASTORE_FAILED: insert denied by provider\n"))
        assertTrue(text.contains("| Snapshot | получен снапшот: записей=34, fresh событий=8\n"))
        val firstStatus = log.logStatus.value
        assertEquals(null, firstStatus.failureReason)
        assertEquals("insert denied by provider", firstStatus.mediaStoreFailureReason)
        assertEquals(EventLogChannel.INTERNAL, firstStatus.channel)
        assertEquals(1L, firstStatus.attemptedCount)
        assertEquals(2L, firstStatus.writtenCount)
        assertEquals(0, firstStatus.queueDepth)
        assertEquals("Лог: INTERNAL, записей 2 / попыток 1", formatLogNotificationLine(firstStatus))

        log.log("Snapshot", "второй опрос")
        val secondStatus = log.logStatus.value
        assertEquals("MediaStore больше не пробуется", 1, primaryCalls)
        assertEquals(EventLogChannel.INTERNAL, secondStatus.channel)
        assertEquals("insert denied by provider", secondStatus.mediaStoreFailureReason)
        assertEquals(null, secondStatus.failureReason)
        assertEquals(2L, secondStatus.attemptedCount)
        assertEquals(3L, secondStatus.writtenCount)
        assertEquals("Лог: INTERNAL, записей 3 / попыток 2", formatLogNotificationLine(secondStatus))
        assertTrue(fallback.current.readText(Charsets.UTF_8).contains("| Snapshot | второй опрос\n"))
    }

    @Test
    fun failingInternalChannelShowsBothReasonsInFailedStatusAndNotification() {
        val primary = object : EventLogSink {
            override fun currentSize(): Long = throw SecurityException("mediastore down")
            override fun append(text: String) = throw SecurityException("mediastore down")
            override fun rotateToBackup(): Boolean = throw SecurityException("mediastore down")
            override fun truncateCurrent(): Boolean = throw SecurityException("mediastore down")
        }
        val failingInternal = object : EventLogSink {
            override fun currentSize(): Long = throw java.io.IOException("internal disk full")
            override fun append(text: String) = throw java.io.IOException("internal disk full")
            override fun rotateToBackup(): Boolean = throw java.io.IOException("internal disk full")
            override fun truncateCurrent(): Boolean = throw java.io.IOException("internal disk full")
        }
        val log = FileEventLog.forTest(primary, fallbackSink = failingInternal)
        log.log("Snapshot", "не потерять причину")

        val status = log.logStatus.value
        assertEquals(EventLogChannel.INTERNAL, status.channel)
        assertEquals("mediastore down", status.mediaStoreFailureReason)
        assertEquals("internal disk full", status.failureReason)
        assertEquals(1L, status.attemptedCount)
        assertEquals(0L, status.writtenCount)
        assertEquals(0, status.queueDepth)
        assertEquals(
            "Лог: FAILED — internal disk full (MediaStore: mediastore down) / попыток 1",
            formatLogNotificationLine(status),
        )
    }

    @Test
    fun activeStatusCountGrowsAndNotificationLineIsFormatted() {
        val sink = DirectorySink(temp.root)
        val log = FileEventLog.forTest(sink)
        assertEquals(EventLogStatus.Idle, log.logStatus.value)
        log.log("Snapshot", "первая запись")
        assertEquals(EventLogStatus(1L, 1L, 0), log.logStatus.value)
        log.log("AlertEffects", "вторая запись")
        assertEquals(EventLogStatus(2L, 2L, 0), log.logStatus.value)
        assertEquals("Лог: записей 2 / попыток 2 / очередь 0", formatLogNotificationLine(log.logStatus.value))
    }

    @Test
    fun failedNotificationReasonIsTruncatedToAboutEightyChars() {
        val reason = "X".repeat(120)
        val line = formatLogNotificationLine(EventLogStatus(attemptedCount = 4L, failureReason = reason))
        assertTrue(line.startsWith("Лог: FAILED — "))
        assertTrue(line.length <= "Лог: FAILED — ".length + 80 + " / попыток 4".length)
        assertTrue(line.endsWith("… / попыток 4"))
    }

    @Test
    fun notificationFormatsAttemptsWrittenAndQueueCombinations() {
        assertEquals(
            "Лог: записей 0 / попыток 0 / очередь 0",
            formatLogNotificationLine(EventLogStatus(0, 0, 0)),
        )
        assertEquals(
            "Лог: записей 0 / попыток 3 / очередь 2",
            formatLogNotificationLine(EventLogStatus(3, 0, 2)),
        )
        assertEquals(
            "Лог: записей 5 / попыток 7 / очередь 0",
            formatLogNotificationLine(EventLogStatus(7, 5, 0)),
        )
        assertEquals(
            "Лог: FAILED — причина / попыток 7",
            formatLogNotificationLine(EventLogStatus(7, 5, 0, failureReason = "причина")),
        )
        assertEquals(
            "Лог: INTERNAL, записей 5 / попыток 7",
            formatLogNotificationLine(EventLogStatus(7, 5, 0, channel = EventLogChannel.INTERNAL)),
        )
    }

    @Test
    fun firstWriteInsertsFileAndSecondWriteAppendsWithoutInsert() {
        var inserts = 0
        var opens = 0
        val files = linkedMapOf<String, StringBuilder>()
        val recovery = RecoveringAppendFile(
            findExisting = { files.keys.firstOrNull() },
            insertNew = {
                val id = "uri-${++inserts}"
                files[id] = StringBuilder()
                id
            },
            openAppend = { id ->
                opens++
                object : OutputStream() {
                    override fun write(b: ByteArray, off: Int, len: Int) {
                        files.getValue(id).append(String(b, off, len, Charsets.UTF_8))
                    }
                    override fun write(b: Int) = error("Не используется")
                }
            },
        )
        recovery.append("первая\n")
        recovery.append("вторая\n")
        assertEquals("Повторного insert нет", 1, inserts)
        assertEquals(2, opens)
        assertEquals("первая\nвторая\n", files.getValue("uri-1").toString())
    }

    @Test
    fun fileNotFoundOnStaleUriInsertsNewFileAndRetriesSameWrite() {
        var inserts = 0
        var discarded: String? = null
        val files = linkedMapOf("uri-stale" to StringBuilder())
        val recovery = RecoveringAppendFile(
            findExisting = { files.keys.firstOrNull() },
            insertNew = {
                val id = "uri-new-${++inserts}"
                files[id] = StringBuilder()
                id
            },
            openAppend = { id ->
                if (id == "uri-stale") throw java.io.FileNotFoundException("No item at $id")
                object : OutputStream() {
                    override fun write(b: ByteArray, off: Int, len: Int) {
                        files.getValue(id).append(String(b, off, len, Charsets.UTF_8))
                    }
                    override fun write(b: Int) = error("Не используется")
                }
            },
            discardStale = {
                discarded = it
                files.remove(it)
            },
        )
        recovery.append("запись после восстановления\n")
        assertEquals("uri-stale", discarded)
        assertEquals("Вставка ровно одна", 1, inserts)
        assertEquals("запись после восстановления\n", files.getValue("uri-new-1").toString())
    }
}
