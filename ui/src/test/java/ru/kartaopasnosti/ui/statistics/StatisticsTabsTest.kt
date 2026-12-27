package ru.kartaopasnosti.ui.statistics

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.kartaopasnosti.ui.map.CityHotPoint
import ru.kartaopasnosti.ui.map.CityHotPoints
import ru.kartaopasnosti.ui.map.LonLat
import ru.kartaopasnosti.ui.map.RoadRoute

class StatisticsTabsTest {
    private val hour = 3_600_000L
    private val now = 2_000_000_000_000L
    private fun rec(at: Long, kind: String = "ALERT", region: String = "RU-MOW", place: String? = null) =
        StatisticsRecord(at, null, region, kind, "DRONE", place, null, "fresh")

    private fun src(path: String): String =
        listOf(File(path), File("ui/$path")).first { it.exists() }.readText(Charsets.UTF_8)

    @Test
    fun selectedRegionsCount24And48HoursAndIgnoreUnselectedRegions() {
        val rows = listOf(
            rec(now - hour, region = "RU-MOW", place = "Москва"),
            rec(now - 2 * hour, region = "RU-NVS", place = "Новосибирск"),
            rec(now - 3 * hour, region = "RU-NVS", place = "Новосибирск"),
            rec(now - 25 * hour, region = "RU-MOW", place = "Москва"),
            rec(now - 30 * hour, region = "RU-SPE", place = "Санкт-Петербург"),
            rec(now - hour, kind = "ALL_CLEAR", region = "RU-MOW"),
            rec(now - 48 * hour, region = "RU-NVS", place = "Новосибирск"),
        )
        val selected = listOf("RU-MOW", "RU-NVS")
        assertEquals(3, StatisticsAggregator.selectedRegionsAlerts(rows, now, 24, selected).size)
        assertEquals(5, StatisticsAggregator.selectedRegionsAlerts(rows, now, 48, selected).size)
        assertEquals("пустой список = фильтр не активен", 3, StatisticsAggregator.selectedRegionsAlerts(rows, now, 24, emptyList()).size)
    }

    @Test
    fun topFiveSettlementsAreSortedByCountAndLimited() {
        val rows = buildList {
            repeat(7) { add(rec(now - (it + 1) * 1000L, place = "Город-A")) }
            repeat(5) { add(rec(now - (it + 20) * 1000L, place = "Город-B")) }
            repeat(4) { add(rec(now - (it + 30) * 1000L, place = "Город-C")) }
            repeat(3) { add(rec(now - (it + 40) * 1000L, place = "Город-D")) }
            repeat(2) { add(rec(now - (it + 50) * 1000L, place = "Город-E")) }
            repeat(1) { add(rec(now - (it + 60) * 1000L, place = "Город-F")) }
            add(rec(now - hour, place = null))
            add(rec(now - hour, region = "RU-SPE", place = "Не выбран"))
        }
        val top = StatisticsAggregator.topSettlements(rows, now, 24, listOf("RU-MOW"))
        assertEquals(5, top.size)
        assertEquals(listOf("Город-A", "Город-B", "Город-C", "Город-D", "Город-E"), top.map { it.place })
        assertEquals(listOf(7, 5, 4, 3, 2), top.map { it.total })
        assertEquals(4, StatisticsAggregator.topSettlements(rows, now, 24, listOf("RU-MOW"), limit = 4).size)
    }

    @Test
    fun routeTabUsesFiftyKmBufferAndBoth24And48HourWindows() {
        val cities = CityHotPoints.from(
            listOf(
                CityHotPoint("Москва", emptyList(), "RU-MOW", 55.5, 37.0),
                CityHotPoint("Тула", emptyList(), "RU-TUL", 54.2, 37.6),
            ),
        )
        val route = RoadRoute(
            ref = "М-4",
            name = "«Дон»",
            lines = listOf(listOf(LonLat(37.0, 55.0), LonLat(37.0, 56.0))),
            regions = setOf("RU-MOW"),
        )
        val rows = listOf(
            rec(now - hour, region = "RU-MOW", place = "Москва"),
            rec(now - 2 * hour, region = "RU-MOW", place = null), // ON_ROUTE_REGION
            rec(now - 25 * hour, region = "RU-MOW", place = "Москва"),
            rec(now - 30 * hour, region = "RU-TUL", place = "Тула"), // >50 км, регион не пересекается
            rec(now - 3 * hour, region = "RU-MOW", place = "Москва", kind = "ALL_CLEAR"),
        )
        assertEquals(2, StatisticsAggregator.routeAlerts(rows, now, 24, route, cities).size)
        assertEquals(3, StatisticsAggregator.routeAlerts(rows, now, 48, route, cities).size)
        val routeRows = StatisticsAggregator.routeRows(rows, now, 24, route, cities)
        assertEquals(setOf("Москва", "RU-MOW"), routeRows.map { it.label }.toSet())
        assertEquals(1, routeRows.first { it.label == "Москва" }.total)
        assertTrue("вне 50 км и вне региона не попадает", StatisticsAggregator.routeAlerts(rows, now, 24, route, cities).none { it.place == "Тула" })
    }

    @Test
    fun routeTabIsHiddenUntilRouteSelectedAndRowsFocusThroughCallback() {
        val screen = src("src/main/java/ru/kartaopasnosti/ui/statistics/StatisticsScreen.kt")
        val danger = src("src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt")
        assertTrue(screen.contains("if (selectedRoute != null)"))
        assertTrue(screen.contains("StatisticsTab.ROUTE"))
        assertTrue(screen.contains("onFocusTarget"))
        assertTrue(screen.contains("focusPlace(row.place, row.regionCode)"))
        assertTrue(screen.contains("StatisticsTab.ALL -> when (level)"))
        assertTrue(screen.contains("val records = remember(refreshKey) { journal.read(now) }"))
        assertTrue("статистика читает журнал снапшотов, а не историю ленты", !screen.contains("journal.read(now, state"))
        assertTrue(danger.contains("refreshKey = state.events.maxOfOrNull { it.id } ?: 0L"))
        assertTrue(danger.contains("onFocusTarget = { target ->"))
        assertTrue(danger.contains("focusMapTarget(target)"))
        assertTrue(danger.contains("selectedRegionCodes = state.selectedRegionCodes"))
    }
}
