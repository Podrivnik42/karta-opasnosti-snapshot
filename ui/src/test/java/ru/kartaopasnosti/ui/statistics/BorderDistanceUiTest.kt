package ru.kartaopasnosti.ui.statistics

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.kartaopasnosti.data.model.BORDER_ZONE_KEYS
import ru.kartaopasnosti.data.history.EventHistoryCodec
import ru.kartaopasnosti.data.model.DangerEvent
import ru.kartaopasnosti.data.model.DangerLevel
import ru.kartaopasnosti.data.model.DangerMonitorState
import ru.kartaopasnosti.data.model.DangerRecord
import ru.kartaopasnosti.data.model.DangerStatus
import ru.kartaopasnosti.data.model.DangerType
import ru.kartaopasnosti.data.model.DangerUpdate
import ru.kartaopasnosti.data.model.EventKind
import ru.kartaopasnosti.data.monitor.DangerMonitorReducer
import ru.kartaopasnosti.data.source.DangerFeedParser

class BorderDistanceUiTest {
    private val hour = 3_600_000L
    private val now = 2_000_000_000_000L
    private fun src(path: String): String =
        listOf(File(path), File("ui/$path")).first { it.exists() }.readText(Charsets.UTF_8)

    @Test
    fun snapshotV2ReadsBorderFieldsAndOldSnapshotWithoutThemStartsNull() {
        val json = """
            {"schema_version":2,"events":[
              {"region_code":"RU-BEL","danger_type":"drone","level":"attack","status":"active","updated_at":"2026-12-27T10:00:00Z","place":"Белгород","border_distance_km":31.41,"border_zone":"0-100"},
              {"region_code":"RU-NVS","danger_type":"drone","level":"warning","status":"active","updated_at":"2026-12-27T10:00:00Z"}
            ],"r_signals":[{"id":"early"}]}
        """.trimIndent()
        val parsed = DangerFeedParser.parse(json)
        assertEquals(31.41, parsed[0].borderDistanceKm!!, 0.001)
        assertEquals("0-100", parsed[0].borderZone)
        assertNull("старый снапшот без поля — null, не падение", parsed[1].borderDistanceKm)
        assertNull(parsed[1].borderZone)
        // История сохраняет поля; старые записи декодируются с null.
        val event = DangerEvent(
            id = 1, occurredAt = now, regionCode = "RU-BEL", regionName = "Белгородская область",
            dangerType = DangerType.DRONE, level = DangerLevel.ATTACK, activatedAt = null,
            kind = EventKind.ALERT, borderDistanceKm = 31.41, borderZone = "0-100",
        )
        val decoded = EventHistoryCodec.decode(EventHistoryCodec.encode(listOf(event))).single()
        assertEquals(31.41, decoded.borderDistanceKm!!, 0.001)
        assertEquals("0-100", decoded.borderZone)
        assertNull(EventHistoryCodec.decode("""[{"id":1,"occurredAt":1,"regionCode":"RU-BEL","regionName":"x","dangerType":"drone","level":"warning","kind":"ALERT"}]""").single().borderZone)
    }

    @Test
    fun reducerCopiesBorderFieldsOnlyToAlertAndAllClearKeepsNull() {
        val record = DangerRecord(
            regionCode = "RU-BEL", regionName = "Белгородская область", dangerType = DangerType.DRONE,
            level = DangerLevel.ATTACK, status = DangerStatus.ACTIVE, activatedAt = "10:00",
            updatedAt = "2026-12-27T10:00:00Z", place = "Белгород",
            borderDistanceKm = 31.41, borderZone = "0-100",
        )
        val state = DangerMonitorReducer.reduce(DangerMonitorState(), DangerUpdate.Snapshot(listOf(record), 100L))
        assertEquals(31.41, state.events.single().borderDistanceKm!!, 0.001)
        assertEquals("0-100", state.events.single().borderZone)
        val clear = DangerMonitorReducer.reduce(state, DangerUpdate.Snapshot(emptyList(), 200L))
        assertTrue(clear.events.any { it.kind == EventKind.ALL_CLEAR && it.borderZone == null })
    }

    @Test
    fun borderZoneCounts24And48NewestAndUnavailableOldJournal() {
        fun rec(at: Long, zone: String? = "0-100", kind: String = "ALERT") = StatisticsRecord(
            at, null, "RU-BEL", kind, "DRONE", "Белгород", null, "fresh", border_zone = zone,
        )
        val rows = listOf(
            rec(now - hour, "0-100"),
            rec(now - 2 * hour, "100-500"),
            rec(now - 25 * hour, "0-100"),
            rec(now - 30 * hour, ">1000"),
            rec(now - 3 * hour, "0-100", kind = "ALL_CLEAR"),
            rec(now - 4 * hour, null),
        )
        val c24 = StatisticsAggregator.borderZoneCounts(rows, now, 24)
        val c48 = StatisticsAggregator.borderZoneCounts(rows, now, 48)
        assertEquals(BORDER_ZONE_KEYS, c24.keys.toList())
        assertEquals(mapOf("0-100" to 1, "100-500" to 1, "500-1000" to 0, ">1000" to 0), c24)
        assertEquals(mapOf("0-100" to 2, "100-500" to 1, "500-1000" to 0, ">1000" to 1), c48)
        assertEquals(now - hour, StatisticsAggregator.newestBorderZoneRecord(rows, now, 24, "0-100")!!.received_at)
        assertEquals(now - 2 * hour, StatisticsAggregator.newestBorderZoneRecord(rows, now, 24, "100-500")!!.received_at)
        assertNull(StatisticsAggregator.newestBorderZoneRecord(rows, now, 24, "500-1000"))
        assertTrue(StatisticsAggregator.borderZoneDataAvailable(rows))
        assertFalse("старый журнал без border_zone → показываем —", StatisticsAggregator.borderZoneDataAvailable(listOf(rec(now - hour, null))))
        assertTrue("пустой журнал — нули, не ошибка", StatisticsAggregator.borderZoneDataAvailable(emptyList()))
        assertEquals(List(4) { 0 }, StatisticsAggregator.borderZoneCounts(emptyList(), now, 24).values.toList())
    }

    @Test
    fun distanceTabIsPermanentShowsBothPeriodsZerosDashAndFocus() {
        val screen = src("src/main/java/ru/kartaopasnosti/ui/statistics/StatisticsScreen.kt")
        assertTrue(screen.contains("DISTANCE(\"Удалённость\")"))
        assertTrue(screen.contains("add(StatisticsTab.DISTANCE)"))
        assertTrue(screen.contains("BORDER_ZONE_KEYS.forEach"))
        assertTrue(screen.contains("24 ч: \$c24 · 48 ч: \$c48"))
        assertTrue(screen.contains("24 ч: — · 48 ч: —"))
        // Правка 2 Д-17: зона раскрывает список регионов, тап по региону фокусирует карту.
        assertTrue(screen.contains("expandedZone = if (expandedZone == zone) null else zone"))
        assertTrue(screen.contains("onShowRegionOnMap(center.code)"))
        assertTrue(screen.contains("Расстояния считаются от границы с Украиной"))
        // «Трасса» скрывается по условию выбора, «Удалённость» добавляется всегда.
        assertTrue(screen.contains("if (selectedRoute != null) add(StatisticsTab.ROUTE)"))
    }
}
