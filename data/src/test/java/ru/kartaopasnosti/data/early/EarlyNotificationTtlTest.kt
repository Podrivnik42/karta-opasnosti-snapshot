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
import ru.kartaopasnosti.data.model.earlySignalVisibleOnMap
import ru.kartaopasnosti.data.model.earlyYellowRegionCodes
import ru.kartaopasnosti.data.model.earlyConfirmedRegionCodes
import ru.kartaopasnosti.data.source.EarlySignalParser

class EarlyNotificationTtlTest {
    private val base = Instant.parse("2026-12-26T05:00:00Z").toEpochMilli()
    private val ttl = 15L * 60_000L
    private val mapTtl = 120L * 60_000L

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
    fun notificationTtlIs15MinutesAndMapTtlIs120Minutes() {
        val s = signal(firstAt = base, lastAt = base + 5 * 60_000L, displayUntil = base + 20 * 60_000L)
        assertEquals(base + ttl, s.notificationExpiresAt)
        assertTrue(earlyNotificationVisible(s, base + ttl - 1))
        assertFalse(earlyNotificationVisible(s, base + ttl))
        assertEquals(base + mapTtl, s.mapExpiresAt)
        assertTrue(earlySignalVisibleOnMap(s, base + ttl))
        assertTrue(earlySignalVisibleOnMap(s, base + mapTtl - 1))
        assertFalse(earlySignalVisibleOnMap(s, base + mapTtl))

        val monitor = EarlySignalMonitor { base }
        monitor.apply(listOf(s), base)
        assertTrue(monitor.tick(base + ttl - 1).isEmpty())
        assertTrue("в 15 минут уведомление истекло, но карта ещё жёлтая", monitor.tick(base + ttl).isEmpty())
        assertFalse(earlyNotificationVisible(monitor.state.value.signals.single(), base + ttl))
        assertTrue(earlySignalVisibleOnMap(monitor.state.value.signals.single(), base + ttl))
        assertEquals(EarlySignalStatus.ACTIVE, monitor.state.value.signals.single().status)
        val expired = monitor.tick(base + mapTtl)
        assertEquals(EarlySignalStatus.EXPIRED_UNCONFIRMED, expired.single().to)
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
        assertTrue(monitor.tick(Instant.parse("2026-12-26T05:15:00Z").toEpochMilli()).isEmpty())
        assertFalse(earlyNotificationVisible(monitor.state.value.signals.single(), Instant.parse("2026-12-26T05:15:00Z").toEpochMilli()))
        assertTrue(earlySignalVisibleOnMap(monitor.state.value.signals.single(), Instant.parse("2026-12-26T05:15:00Z").toEpochMilli()))
        val changes = monitor.tick(Instant.parse("2026-12-26T07:00:00Z").toEpochMilli())
        assertEquals(EarlySignalStatus.EXPIRED_UNCONFIRMED, changes.single().to)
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

    @Test
    fun confirmedSignalIsRedNotYellowAndActiveOfficialRegionHasNoDuplicateYellow() {
        val active = signal(firstAt = base)
        val confirmed = signal(status = EarlySignalStatus.CONFIRMED_OFFICIAL, delay = 4.6)
        assertEquals(listOf("RU-BEL"), earlyYellowRegionCodes(listOf(active), enabled = true, now = base + 60 * 60_000L, activeRegionCodes = emptySet()))
        assertTrue(earlyYellowRegionCodes(listOf(confirmed), enabled = true, now = base + 60 * 60_000L, activeRegionCodes = emptySet()).isEmpty())
        assertEquals(listOf("RU-BEL"), earlyConfirmedRegionCodes(listOf(confirmed), enabled = true))
        assertTrue(
            "под активным официальным событием того же региона ранний слой не дублируется",
            earlyYellowRegionCodes(listOf(active), enabled = true, now = base + 60 * 60_000L, activeRegionCodes = setOf("RU-BEL")).isEmpty(),
        )
        assertTrue(earlyYellowRegionCodes(listOf(active), enabled = false, now = base + 60 * 60_000L, activeRegionCodes = emptySet()).isEmpty())
        assertEquals(120L * 60_000L, mapTtl)
        assertEquals(15L * 60_000L, ttl)
        assertEquals(3L * 60L * 60_000L, active.linkUntil - active.firstAt)
    }
}
