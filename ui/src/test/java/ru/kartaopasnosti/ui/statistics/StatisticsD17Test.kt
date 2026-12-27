package ru.kartaopasnosti.ui.statistics

import java.io.File
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.kartaopasnosti.data.model.DangerType

class StatisticsD17Test {
    private fun file(asset: String): File =
        listOf(File("../app/src/main/assets/$asset"), File("app/src/main/assets/$asset")).first { it.exists() }
    private fun src(path: String): String =
        listOf(File(path), File("ui/$path")).first { it.exists() }.readText(Charsets.UTF_8)
    private fun centers() = RegionCentersAssetLoader.decode(file("region_centers.json").readText(Charsets.UTF_8))
    private val now = Instant.parse("2026-12-27T12:00:00Z").toEpochMilli()
    private val hour = 3_600_000L

    private fun rec(at: Long, region: String, type: String = "DRONE", place: String? = "Белгород", km: Double? = 31.41, zone: String? = "0-100") =
        StatisticsRecord(
            received_at = at, region_code = region, kind = "ALERT", danger_type = type,
            place = place, flag = "fresh", border_distance_km = km, border_zone = zone,
        )

    @Test
    fun centersHaveDistancesAndZonesFromD10() {
        val cs = centers()
        assertEquals(89, cs.centers.size)
        val bel = cs.find("RU-BEL")!!
        assertEquals(31.41, bel.distance_km, 0.1)
        assertEquals("0-100", bel.zone)
        val nvs = cs.find("RU-NVS")!!
        assertTrue(nvs.distance_km > 1000.0)
        assertEquals(">1000", nvs.zone)
        assertEquals(89, cs.centers.map { it.code }.toSet().size)
        val belLine = formatRegionDistance("RU-BEL", cs)
        assertTrue(belLine.contains("Белгородская область"))
        assertTrue(belLine.contains("31 км"))
        assertTrue(belLine.contains("зона 0–100"))
        assertTrue(formatRegionDistance("RU-NVS", cs).contains(">1000"))
        // Состав зон покрывает все 89 регионов без пересечений.
        assertEquals(89, ru.kartaopasnosti.data.model.BORDER_ZONE_KEYS.sumOf { cs.inZone(it).size })
        assertTrue(cs.inZone("0-100").any { it.code == "RU-BEL" })
        assertTrue(cs.inZone(">1000").any { it.code == "RU-NVS" })
    }

    @Test
    fun aggregatorsCarryDistancesAndTypeZoneRouteCuts() {
        val rows = listOf(
            rec(now - hour, "RU-BEL", "DRONE", "Белгород"),
            rec(now - 2 * hour, "RU-BEL", "MISSILE", "Шебекино", 35.0, "0-100"),
            rec(now - 30 * hour, "RU-NVS", "DRONE", "Новосибирск", 2921.07, ">1000"),
        )
        val top = StatisticsAggregator.topSettlements(rows, now, 24, listOf("RU-BEL"))
        assertEquals(2, top.size)
        assertTrue(top.all { it.borderDistanceKm != null && it.borderZone != null })
        val byType = StatisticsAggregator.typeRegionCounts(rows, now, 24)
        assertEquals(1, byType[DangerType.DRONE]!!["RU-BEL"])
        assertEquals(1, byType[DangerType.MISSILE]!!["RU-BEL"])
        assertEquals(2, StatisticsAggregator.regionAlertCounts(rows, now, 24)["RU-BEL"])
        val route = ru.kartaopasnosti.ui.map.RoadRoute("М-4", "Дон", emptyList(), regions = setOf("RU-BEL", "RU-KRS"))
        val routeCounts = StatisticsAggregator.routeRegionCounts(rows, now, 24, route, null)
        assertEquals(2, routeCounts["RU-BEL"])
        assertEquals(0, routeCounts["RU-KRS"])
    }

    @Test
    fun allFourPlacesShowRegionAndPlaceDistances() {
        val screen = src("src/main/java/ru/kartaopasnosti/ui/statistics/StatisticsScreen.kt")
        // 1. Все → типы → регионы.
        assertTrue(screen.contains("formatRegionDistance(row.regionCode, regionCenters)} — \${row.total}"))
        // 2. Выбранные регионы: подзаголовок и топ-5 НП с distanceSuffix.
        assertTrue(screen.contains("Выбранные регионы: \" + selectedRegionCodes.joinToString"))
        assertTrue(screen.contains("distanceSuffix(row.borderDistanceKm, row.borderZone)"))
        // 3. Трасса: раскрытие «По регионам» и счётчики 24/48.
        assertTrue(screen.contains("По регионам ▾") && screen.contains("По регионам ▸"))
        assertTrue(screen.contains("routeRegionCounts(records, now, 24, route, cities)"))
        assertTrue(screen.contains("formatRegionDistance(code, regionCenters)} — 24 ч:"))
        // 4. Удалённость: зона раскрывает регионы.
        assertTrue(screen.contains("expandedZone"))
        assertTrue(screen.contains("regionCenters?.inZone(zone)"))
        assertTrue(screen.contains("formatRegionDistance(center.code, regionCenters)} — 24 ч:"))
        assertTrue(screen.contains("regionAlertCounts(records, now, 24)"))
        assertTrue(screen.contains("onShowRegionOnMap(center.code)"))
        assertTrue(!screen.contains("newestBorderZoneRecord(records"))
    }

    @Test
    fun exportSummaryContainsTypeAndZoneCutsWithRegionDistancesAndCsvColumn() {
        val cs = centers()
        val rows = listOf(rec(now - hour, "RU-BEL", "DRONE", "Белгород"))
        val text = StatisticsExportGenerator.summary(
            StatisticsExportInput(now = now, records = rows, periodHours = 24, regionCenters = cs),
        )
        assertTrue(text.contains("РАЗРЕЗЫ ПО ТИПАМ И РЕГИОНАМ (24/48 ч)"))
        assertTrue(text.contains("Белгородская область · 31 км · зона 0–100 — 1"))
        assertTrue(text.contains("24 ч · БПЛА: 1"))
        assertTrue(text.contains("0–100 км: 24 ч — 1; 48 ч — 1"))
        assertTrue(text.contains("зона 0–100 — 24 ч: 1; 48 ч: 1"))
        val csv = StatisticsExportGenerator.journalCsv(rows)
        assertTrue(csv.contains("Расстояние до границы с Украиной, км"))
        assertTrue(csv.contains(";31.41;0-100;"))
        val generator = src("src/main/java/ru/kartaopasnosti/ui/statistics/StatisticsExportGenerator.kt")
        assertTrue(generator.contains("typeRegionCounts(records, now, hours)"))
        assertTrue(generator.contains("distanceSuffix(row.borderDistanceKm, row.borderZone)"))
    }

    @Test
    fun zoneHeaderTogglesAndRegionTapFocusesMap() {
        val screen = src("src/main/java/ru/kartaopasnosti/ui/statistics/StatisticsScreen.kt")
        assertTrue(screen.contains("expandedZone = if (expandedZone == zone) null else zone"))
        assertTrue(screen.contains("if (expandedZone == zone)"))
        assertTrue(screen.contains(") { onShowRegionOnMap(center.code) }"))
        assertTrue(screen.contains("val zoneCenters = regionCenters?.inZone(zone).orEmpty()"))
    }

    @Test
    fun entireStatisticsScreenScrollsAndExportButtonIsInFlow() {
        val screen = src("src/main/java/ru/kartaopasnosti/ui/statistics/StatisticsScreen.kt")
        assertTrue(screen.contains("ScrollableBody("))
        assertTrue(src("src/main/java/ru/kartaopasnosti/ui/components/ScrollableSheet.kt").contains("Column(modifier.verticalScroll(rememberScrollState()), content = content)"))
        assertFalse(screen.contains("LazyColumn"))
        val button = screen.indexOf("ВЫГРУЗИТЬ СТАТИСТИКУ")
        val distanceBranch = screen.indexOf("StatisticsTab.DISTANCE ->")
        assertTrue("кнопка идёт после содержимого всех вкладок в том же прокручиваемом Column", button > distanceBranch)
        assertTrue(screen.contains("regions.forEach { row ->"))
        assertTrue(screen.contains("top.forEach { row ->"))
        assertTrue(screen.contains("rows.forEach { row ->"))
        assertTrue(screen.contains("Modifier.fillMaxWidth()"))
        // Тапы по строкам остались clickable в MenuRow.
        assertTrue(screen.contains(".clickable(onClick = onClick)"))
    }
}
