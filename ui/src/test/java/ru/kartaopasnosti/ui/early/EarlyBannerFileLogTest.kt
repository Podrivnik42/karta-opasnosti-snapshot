package ru.kartaopasnosti.ui.early

import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executor
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ru.kartaopasnosti.ui.logging.EventLogSink
import ru.kartaopasnosti.ui.logging.FileEventLog

class EarlyBannerFileLogTest {
    @get:Rule
    val temp = TemporaryFolder()

    private class Sink(private val file: File) : EventLogSink {
        override fun currentSize(): Long = if (file.exists()) file.length() else 0L
        override fun append(text: String) {
            FileOutputStream(file, true).use { it.write(text.toByteArray(StandardCharsets.UTF_8)) }
        }
        override fun rotateToBackup(): Boolean = false
        override fun truncateCurrent(): Boolean = file.delete()
    }

    @Test
    fun earlySignalTagAndMessagesReachActualFileEventLog() {
        val file = File(temp.root, "events.log")
        val log = FileEventLog(Sink(file), Executor { it.run() })
        log.log("R-SIGNAL", "получен сигнал id=RU-BEL:drone:1")
        log.log("R-SIGNAL", "banner_show id=RU-BEL:drone:1 planned=10000 reason=queue")
        log.log("R-SIGNAL", "banner_hide id=RU-BEL:drone:1 reason=planned")
        log.log("R-SIGNAL", "beep_sent id=RU-BEL:drone:1 ms=120 sent=true")
        log.log("R-SIGNAL", "notification_ttl_applied id=RU-BEL:drone:1")
        log.log("R-SIGNAL", "notification_ttl_expired id=RU-BEL:drone:1 reason=ttl_15m")
        val text = file.readText(Charsets.UTF_8)
        assertTrue(text.contains("| R-SIGNAL | получен сигнал id=RU-BEL:drone:1"))
        assertTrue(text.contains("| R-SIGNAL | banner_show id=RU-BEL:drone:1 planned=10000 reason=queue"))
        assertTrue(text.contains("| R-SIGNAL | banner_hide id=RU-BEL:drone:1 reason=planned"))
        assertTrue(text.contains("| R-SIGNAL | beep_sent id=RU-BEL:drone:1 ms=120 sent=true"))
        assertTrue(text.contains("| R-SIGNAL | notification_ttl_applied id=RU-BEL:drone:1"))
        assertTrue(text.contains("| R-SIGNAL | notification_ttl_expired id=RU-BEL:drone:1 reason=ttl_15m"))
    }
}
