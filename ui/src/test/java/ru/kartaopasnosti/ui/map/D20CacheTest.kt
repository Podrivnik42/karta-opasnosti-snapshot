package ru.kartaopasnosti.ui.map

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class D20CacheTest {
    private fun src(path: String): String =
        listOf(File(path), File("ui/$path")).first { it.exists() }.readText(Charsets.UTF_8)

    @Test
    fun mapCityAndRiverPathsAreBuiltOncePerAssetAndInvalidatedByRememberKeys() {
        val canvas = src("src/main/java/ru/kartaopasnosti/ui/map/DangerMapCanvas.kt")
        assertTrue(canvas.contains("val cityBoundaryPaths = remember(cityBoundaries)"))
        assertTrue(canvas.contains("val riverPaths = remember(rivers)"))
        assertTrue(canvas.contains("buildCityBoundaryPath(boundary)"))
        assertTrue(canvas.contains("buildRiverPath(river)"))
        assertTrue(canvas.contains("val path = riverPaths[river] ?: return@forEach"))
        assertTrue(canvas.contains("val path = cityBoundaryPaths[boundary] ?: return@forEach"))
        val riverBlock = canvas.substring(canvas.indexOf("Д-18: реки"), canvas.indexOf("Д-16: административные границы городов"))
        assertTrue(!riverBlock.contains("Path()"))
        val cityBlock = canvas.substring(canvas.indexOf("Д-16: административные границы городов"), canvas.indexOf("Правка 4: выбранная и временная"))
        assertTrue(!cityBlock.contains("Path()"))
        // remember(cityBoundaries)/remember(rivers): новая ссылка ассета при смене снапшота
        // пересоздаёт кэш; старый объект ассета не мутируется.
        assertTrue(canvas.contains("private fun buildCityBoundaryPath(boundary: CityBoundary): Path"))
        assertTrue(canvas.contains("private fun buildRiverPath(river: RiverFeature): Path"))
    }

    @Test
    fun statisticsRegionAggregatesAreCachedByJournalSnapshot() {
        val screen = src("src/main/java/ru/kartaopasnosti/ui/statistics/StatisticsScreen.kt")
        assertTrue(screen.contains("val regionCounts24 = remember(records, now) { StatisticsAggregator.regionAlertCounts(records, now, 24) }"))
        assertTrue(screen.contains("val regionCounts48 = remember(records, now) { StatisticsAggregator.regionAlertCounts(records, now, 48) }"))
        // В раскрытой зоне больше нет повторного пересчёта при каждой композиции.
        val distance = screen.substring(screen.indexOf("StatisticsTab.DISTANCE ->"))
        assertTrue(!distance.contains("regionAlertCounts(records, now, 24)"))
    }

    @Test
    fun reusableScrollableSheetIsUsedByCardsAndStatisticsBody() {
        val sheet = src("src/main/java/ru/kartaopasnosti/ui/components/ScrollableSheet.kt")
        assertTrue(sheet.contains("fun ScrollableSheet("))
        assertTrue(sheet.contains("fun ScrollableBody("))
        assertTrue(sheet.contains("BackHandler(onBack = onClose)"))
        assertTrue(sheet.contains(".verticalScroll(rememberScrollState())"))
        assertTrue(sheet.contains("weight(1f, fill = false)"))
        val city = src("src/main/java/ru/kartaopasnosti/ui/map/CityCard.kt")
        val river = src("src/main/java/ru/kartaopasnosti/ui/map/RiverCard.kt")
        val stats = src("src/main/java/ru/kartaopasnosti/ui/statistics/StatisticsScreen.kt")
        assertTrue(city.contains("ScrollableSheet("))
        assertTrue(river.contains("ScrollableSheet("))
        assertTrue(stats.contains("ScrollableBody("))
    }
}
