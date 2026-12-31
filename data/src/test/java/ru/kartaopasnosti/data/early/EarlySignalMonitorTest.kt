package ru.kartaopasnosti.data.early

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.kartaopasnosti.data.model.DangerEvent
import ru.kartaopasnosti.data.model.DangerLevel
import ru.kartaopasnosti.data.model.DangerType
import ru.kartaopasnosti.data.model.EarlySignal
import ru.kartaopasnosti.data.model.EarlySignalConfidence
import ru.kartaopasnosti.data.model.EarlySignalStatus
import ru.kartaopasnosti.data.model.EarlySignalType
import ru.kartaopasnosti.data.model.EventKind
import ru.kartaopasnosti.data.model.earlySignalVisibleOnMap
import ru.kartaopasnosti.data.source.EarlySignalParser
import ru.kartaopasnosti.data.source.siblingUrl

class EarlySignalMonitorTest {
    private val now = 1_800_000_000_000L
    private val display = 15L * 60_000L
    private val link = 3L * 60L * 60_000L

    private fun signal(
        id: String = "RU-BEL:drone:$now",
        status: EarlySignalStatus = EarlySignalStatus.ACTIVE,
        confirmations: Int = 1,
        firstAt: Long = now,
    ) = EarlySignal(
        id = id,
        regionCode = "RU-BEL",
        type = EarlySignalType.DRONE,
        place = "Шебекино",
        sourceIds = listOf("lpr1_Belgorod_alarm"),
        confirmations = confirmations,
        confidence = if (confirmations >= 2) EarlySignalConfidence.CONFIDENT else EarlySignalConfidence.WEAK,
        firstAt = firstAt,
        lastAt = firstAt,
        displayUntil = firstAt + display,
        linkUntil = firstAt + link,
        status = status,
    )

    @Test
    fun firstSnapshotSeedsWithoutSoundSecondNewSignalIsNewlyActive() {
        val monitor = EarlySignalMonitor { now }
        val first = monitor.apply(listOf(signal()), now)
        assertTrue(first.newlyActive.isEmpty())
        assertEquals(EarlySignalStatus.ACTIVE, monitor.state.value.signals.single().status)
        val second = monitor.apply(listOf(signal(), signal("RU-BEL:fpv:${now + 1}", firstAt = now + 1)), now + 1)
        assertEquals(listOf("RU-BEL:fpv:${now + 1}"), second.newlyActive.map { it.id })
        assertTrue(second.changes.isEmpty())
    }

    @Test
    fun duplicateIdsInPublishedSnapshotCollapseToSingleSignal() {
        val monitor = EarlySignalMonitor { now }
        val duplicate = signal(status = EarlySignalStatus.CONFIRMED_OFFICIAL)
        val result = monitor.apply(listOf(duplicate, duplicate, signal("RU-KUR:drone:${now + 1}", firstAt = now + 1)), now)
        val stored = monitor.state.value.signals
        assertEquals("один id = одна строка ленты и один LazyColumn key", listOf(duplicate.id, "RU-KUR:drone:${now + 1}"), stored.map { it.id }.sorted())
        assertEquals(2, stored.size)
        assertTrue(result.added.map { it.id }.containsAll(listOf(duplicate.id, "RU-KUR:drone:${now + 1}")))
    }

    @Test
    fun mapTtl120MinutesAndLinkWindow3HoursAreIndependent() {
        val monitor = EarlySignalMonitor { now }
        monitor.apply(listOf(signal()), now)
        assertTrue(monitor.tick(now + display - 1).isEmpty())
        assertTrue("15 минут — только TTL уведомления, статус ещё ACTIVE", monitor.tick(now + display).isEmpty())
        assertTrue(earlySignalVisibleOnMap(monitor.state.value.signals.single(), now + display))
        assertTrue(monitor.tick(now + 120 * 60_000L - 1).isEmpty())
        val expired = monitor.tick(now + 120 * 60_000L)
        assertEquals(EarlySignalStatus.EXPIRED_UNCONFIRMED, expired.single().to)
        assertFalse(monitor.state.value.signals.single().visibleOnMap)
        assertTrue(monitor.tick(now + link - 1).isEmpty())
        assertEquals(EarlySignalStatus.EXPIRED_UNCONFIRMED, monitor.state.value.signals.single().status)
    }

    @Test
    fun lateOfficialEventLinksSignalAfterDisplayExpiryWithDelayMinutes() {
        val monitor = EarlySignalMonitor { now }
        monitor.apply(listOf(signal()), now)
        monitor.tick(now + display + 1)
        assertEquals(EarlySignalStatus.ACTIVE, monitor.state.value.signals.single().status)
        val officialAt = now + 20 * 60_000L
        val event = DangerEvent(
            id = 1,
            occurredAt = officialAt,
            regionCode = "RU-BEL",
            regionName = "Белгородская область",
            dangerType = DangerType.DRONE,
            level = DangerLevel.ATTACK,
            activatedAt = Instant.ofEpochMilli(officialAt).toString(),
            kind = EventKind.ALERT,
            place = null,
        )
        val linked = monitor.reconcileOfficial(listOf(event), now + 20 * 60_000L)
        assertEquals(1, linked.size)
        val active = monitor.state.value.signals.single()
        assertEquals(EarlySignalStatus.CONFIRMED_OFFICIAL, active.status)
        assertNotNull(active.confirmedAt)
        assertEquals(20.0, active.delayMinutes!!, 0.01)
        assertFalse(active.visibleOnMap)
        // Повторная связка не дублирует подтверждённый сигнал.
        assertTrue(monitor.reconcileOfficial(listOf(event), now + 21 * 60_000L).isEmpty())
    }

    @Test
    fun clearedBySourceRemovesSignalBeforeTtlAndStatsCountFinalStatuses() {
        val monitor = EarlySignalMonitor { now }
        val first = signal(id = "RU-BEL:drone:$now")
        val second = signal(id = "RU-KUR:missile:$now", firstAt = now + 1)
        monitor.apply(listOf(first, second), now)
        val result = monitor.apply(
            listOf(first.copy(status = EarlySignalStatus.CLEARED_BY_SOURCE), second),
            now + 1,
        )
        assertTrue(result.changes.any { it.to == EarlySignalStatus.CLEARED_BY_SOURCE })
        val stats = monitor.statsFor(24, now + 1)
        assertEquals(2, stats.total)
        assertEquals(1, stats.clearedBySource)
        assertEquals(1, stats.active)
        assertEquals(0.0, stats.shareConfirmed, 0.0)
        val afterLink = monitor.tick(now + link + 1)
        assertTrue(afterLink.any { it.to == EarlySignalStatus.EXPIRED_UNCONFIRMED })
        val finalStats = monitor.statsFor(48, now + link + 1)
        assertEquals(2, finalStats.total)
        assertEquals(1, finalStats.expiredUnconfirmed)
        assertEquals(1, finalStats.clearedBySource)
    }

    @Test
    fun parserReadsPublishedShapeAndSourcesConfig() {
        val text = """
            {"generated_at":"2026-12-26T08:13:19Z","r_signals":[
              {"id":"RU-BEL:drone:1","region":"RU-BEL","type":"drone","place":"Шебекино",
               "source_ids":["lpr1_Belgorod_alarm"],"confirmations":1,"confidence":"weak",
               "first_at":"2026-12-26T08:00:00+00:00","last_at":"2026-12-26T08:00:00+00:00",
               "display_until":"2026-12-26T08:15:00+00:00","link_until":"2026-12-26T11:00:00+00:00",
               "status":"active","confirmed_by":null,"confirmed_at":null,"delay_minutes":null},
              {"id":"RU-KUR:missile:2","region":"RU-KUR","type":"missile","place":null,
               "source_ids":["a","b"],"confirmations":2,"confidence":"confident",
               "first_at":"2026-12-26T07:00:00Z","last_at":"2026-12-26T07:01:00Z",
               "display_until":"2026-12-26T07:16:00Z","link_until":"2026-12-26T10:00:00Z",
               "status":"confirmed_official","confirmed_by":"МЧС","confirmed_at":"2026-12-26T07:05:00Z",
               "delay_minutes":5.0}
            ]}
        """.trimIndent()
        val parsedNow = Instant.parse("2026-12-26T08:05:00Z").toEpochMilli()
        val signals = EarlySignalParser.parse(text, parsedNow)
        assertEquals(2, signals.size)
        val first = signals.first { it.id == "RU-BEL:drone:1" }
        assertEquals(EarlySignalType.DRONE, first.type)
        assertEquals(EarlySignalStatus.ACTIVE, first.status)
        assertEquals("Шебекино", first.place)
        assertEquals("Белгородская область", first.regionName)
        val second = signals.first { it.id == "RU-KUR:missile:2" }
        assertEquals(EarlySignalStatus.CONFIRMED_OFFICIAL, second.status)
        assertEquals("RU-KRS", second.regionCode)
        assertEquals("Курская область", second.regionName)
        assertEquals(5.0, second.delayMinutes!!, 0.01)
        assertEquals(EarlySignalConfidence.CONFIDENT, second.confidence)

        val sources = EarlySignalParser.parseSources(
            """{"version":1,"sources":[{"id":"gubernator_46","label":"Курская область","regions":["RU-KUR"],"enabled":true,"source_type":"official"},{"id":"radar_lnr","label":"ЛНР","enabled":false}]}""",
        )
        assertEquals(2, sources.size)
        assertTrue(sources[0].isOfficial)
        assertTrue(sources[0].enabled)
        assertFalse(sources[1].enabled)
    }

    @Test
    fun siblingUrlResolvesRSignalsAndSourcesBesideSnapshot() {
        assertEquals(
            "https://example.test/feed/r_signals.json",
            siblingUrl("https://example.test/feed/snapshot.json", "r_signals.json"),
        )
        assertEquals(
            "https://example.test/feed/early_sources.json",
            siblingUrl("https://example.test/feed/snapshot.json?v=1", "early_sources.json"),
        )
        assertEquals(null, siblingUrl("not-a-url", "r_signals.json"))
    }
}
