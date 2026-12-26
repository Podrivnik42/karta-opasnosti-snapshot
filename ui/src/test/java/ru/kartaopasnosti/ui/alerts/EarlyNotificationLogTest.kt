package ru.kartaopasnosti.ui.alerts

import org.junit.Assert.assertTrue
import org.junit.Test
import ru.kartaopasnosti.data.model.EarlySignal
import ru.kartaopasnosti.data.model.EarlySignalConfidence
import ru.kartaopasnosti.data.model.EarlySignalStatus
import ru.kartaopasnosti.data.model.EarlySignalType
import ru.kartaopasnosti.ui.logging.EventLog

class EarlyNotificationLogTest {
    private class RecordingLog : EventLog {
        val lines = mutableListOf<String>()
        override fun log(tag: String, message: String) { lines += "$tag | $message" }
    }

    private fun signal(id: String = "s1", status: EarlySignalStatus = EarlySignalStatus.ACTIVE, delay: Double? = null) =
        EarlySignal(
            id = id,
            regionCode = "RU-BEL",
            type = EarlySignalType.DRONE,
            place = "Шебекино",
            sourceIds = listOf("lpr1_Belgorod_alarm"),
            confirmations = 1,
            confidence = EarlySignalConfidence.WEAK,
            firstAt = 1_800_000_000_000L,
            lastAt = 1_800_000_000_000L,
            displayUntil = 1_800_000_900_000L,
            linkUntil = 1_800_010_800_000L,
            status = status,
            delayMinutes = delay,
        )

    @Test
    fun logsNotificationTtlAppliedAndExpiredAndConfirmedBadge() {
        val log = RecordingLog()
        val tracker = EarlyNotificationLog(log)
        val active = signal("active")
        tracker.sync(listOf(active), active.firstAt)
        assertTrue(log.lines.any { it == "R-SIGNAL | notification_ttl_applied id=active activated_at=${active.activatedAt} expires_at=${active.notificationExpiresAt} ttlMs=900000" })

        tracker.sync(listOf(active.copy(status = EarlySignalStatus.EXPIRED_DISPLAY)), active.notificationExpiresAt)
        assertTrue(log.lines.any { it == "R-SIGNAL | notification_ttl_expired id=active reason=ttl_15m" })

        val confirmed = signal("confirmed", status = EarlySignalStatus.CONFIRMED_OFFICIAL, delay = 5.0)
        tracker.sync(listOf(confirmed), confirmed.firstAt + 5 * 60_000L)
        assertTrue(log.lines.any { it == "R-SIGNAL | notification_confirmed id=confirmed badge=подтверждено через 5 мин" })
    }

    @Test
    fun resetAllowsSameIdToLogAppliedAgainAfterReenable() {
        val log = RecordingLog()
        val tracker = EarlyNotificationLog(log)
        val s = signal("same")
        tracker.sync(listOf(s), s.firstAt)
        tracker.reset()
        tracker.sync(listOf(s), s.firstAt)
        assertTrue(log.lines.count { it.contains("notification_ttl_applied id=same") } == 2)
    }
}
