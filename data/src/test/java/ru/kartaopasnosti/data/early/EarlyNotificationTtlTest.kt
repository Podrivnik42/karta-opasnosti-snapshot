package ru.kartaopasnosti.data.early

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.kartaopasnosti.data.model.EarlySignal
import ru.kartaopasnosti.data.model.EarlySignalConfidence
import ru.kartaopasnosti.data.model.EarlySignalStatus
import ru.kartaopasnosti.data.model.EarlySignalType
import ru.kartaopasnosti.data.model.earlyNotificationVisible
import ru.kartaopasnosti.data.source.EarlySignalParser

class EarlyNotificationTtlTest {
    private val base = Instant.parse("2026-12-26T05:00:00Z").toEpochMilli()
    private val ttl = 15L * 60_000L

    private fun signal(
        firstAt: Long = base,
        lastAt: Long = firstAt,
        displayUntil: Long = lastAt + ttl,
        status: EarlySignalStatus = EarlySignalStatus.ACTIVE,
        delay: Double? = null,
    ) = EarlySignal(
        id = "RU-BEL:drone:${firstAt}",
        regionCode = "RU-BEL",
        type = EarlySignalType.DRONE,
        place = "Шебекино",
        sourceIds = listOf("lpr1_Belgorod_alarm"),
        confirmations = 1,
        confidence = EarlySignalConfidence.WEAK,
        firstAt = firstAt,
        lastAt = lastAt,
        displayUntil = displayUntil,
        linkUntil = firstAt + 3L * 60 * 60_000L,
        status = status,
        delayMinutes = delay,
    )

    @Test
    fun ttlIs15MinutesFromActivatedAtNotLastPostOrServerDisplayUntil() {
        val s = signal(firstAt = base, lastAt = base + 5 * 60_000L, displayUntil = base + 20 * 60_000L)
        assertEquals(base + ttl, s.notificationExpiresAt)
        assertTrue(earlyNotificationVisible(s, base + ttl - 1))
        assertFalse(earlyNotificationVisible(s, base + ttl))

        val monitor = EarlySignalMonitor { base }
        monitor.apply(listOf(s), base)
        assertTrue(monitor.tick(base + ttl - 1).isEmpty())
        val expired = monitor.tick(base + ttl)
        assertEquals(EarlySignalStatus.EXPIRED_DISPLAY, expired.single().to)
        assertFalse(earlyNotificationVisible(monitor.state.value.signals.single(), base + ttl))
    }

    @Test
    fun moscowOffsetPostIsAbsoluteForDeviceInAnyTimezone() {
        val text = """
            {"generated_at":"2026-12-26T05:05:00Z","r_signals":[
              {"id":"RU-BEL:drone:tz","region":"RU-BEL","type":"drone","place":"Шебекино",
               "source_ids":["lpr1_Belgorod_alarm"],"confirmations":1,"confidence":"weak",
               "first_at":"2026-12-26T08:00:00+03:00","last_at":"2026-12-26T08:00:00+03:00",
               "display_until":"2026-12-26T08:15:00+03:00","link_until":"2026-12-26T11:00:00+03:00",
               "status":"active"}
            ]}
        """.trimIndent()
        val now = Instant.parse("2026-12-26T05:05:00Z").toEpochMilli()
        val s = EarlySignalParser.parse(text, now).single()
        assertEquals(Instant.parse("2026-12-26T05:00:00Z").toEpochMilli(), s.activatedAt)
        assertEquals(Instant.parse("2026-12-26T05:15:00Z").toEpochMilli(), s.notificationExpiresAt)
        val monitor = EarlySignalMonitor { now }
        monitor.apply(listOf(s), now)
        assertTrue(earlyNotificationVisible(monitor.state.value.signals.single(), now))
        assertTrue(monitor.tick(Instant.parse("2026-12-26T05:14:59Z").toEpochMilli()).isEmpty())
        val changes = monitor.tick(Instant.parse("2026-12-26T05:15:00Z").toEpochMilli())
        assertEquals(EarlySignalStatus.EXPIRED_DISPLAY, changes.single().to)
    }

    @Test
    fun confirmedNotificationRemainsWithBadgeAndClearedUnconfirmedIsHidden() {
        val confirmed = signal(status = EarlySignalStatus.CONFIRMED_OFFICIAL, delay = 4.6)
        assertTrue(earlyNotificationVisible(confirmed, base + 4L * 60 * 60_000L))
        assertEquals("подтверждено через 5 мин", confirmed.notificationBadge)

        val active = signal()
        assertEquals(null, active.notificationBadge)
        val cleared = signal(status = EarlySignalStatus.CLEARED_BY_SOURCE)
        assertFalse(earlyNotificationVisible(cleared, base + 1L))
        assertEquals(null, cleared.notificationBadge)
    }
}
