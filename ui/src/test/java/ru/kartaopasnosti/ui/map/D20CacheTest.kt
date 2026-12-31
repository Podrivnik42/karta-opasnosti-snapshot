package ru.kartaopasnosti.ui.map

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class D20CacheTest {
    private fun src(path: String): String =
        listOf(File(path), File("ui/$path")).first { it.exists() }.readText(Charsets.UTF_8)

    @Test
    fun staticFallbackIsRemovedAndRiversAreMergedInsideSoftwareRenderer() {
        val canvas = src("src/main/java/ru/kartaopasnosti/ui/map/DangerMapCanvas.kt")
        // Этап 2в: статика больше не строит Compose Path для стартового fallback.
        assertTrue(!canvas.contains("val cityBoundaryPaths = remember(cityBoundaries)"))
        assertTrue(!canvas.contains("buildCityBoundaryPath(boundary)"))
        assertTrue(!canvas.contains("private fun buildCityBoundaryPath("))
        assertTrue(!canvas.contains("readyLayer == null"))
        val overlay = src("src/main/java/ru/kartaopasnosti/ui/map/SoftwareRiverOverlayRenderer.kt")
        // Этап 2а: отдельных Compose Path на реку в композиции больше нет.
        assertTrue(overlay.contains("class MergedRiverPaths"))
        assertTrue(overlay.contains("target.moveTo(flat[0], flat[1])"))
        assertTrue(!canvas.contains("val riverPaths = remember(rivers)"))
        assertTrue(!canvas.contains("private fun buildRiverPath("))
        // В горячем Canvas реки больше не строят Path на кадр.
        val overlayBlock = canvas.substring(canvas.indexOf("fun drawRasterOverlay"), canvas.indexOf("val outgoing = outgoingRaster"))
        assertTrue(!overlayBlock.contains("Path()"))
        // remember(cityBoundaries)/remember(rivers): новая ссылка ассета при смене снапшота
        // пересоздаёт кэш; старый объект ассета не мутируется.
        // Госграница перенесена в единый software-слой, а не отдельный graphicsLayer.
        val raster = src("src/main/java/ru/kartaopasnosti/ui/map/StaticMapRasterRenderer.kt")
        assertTrue(raster.contains("val borderPath = world.rfBorder?.let { border -> screenPath(border.rings) }"))
        assertTrue(raster.contains("canvas.drawPath(borderPath, paint(stateBorderShadow"))
        assertTrue(raster.contains("canvas.drawPath(borderPath, paint(stateBorder"))
        assertTrue(!canvas.contains("CompositingStrategy.Offscreen"))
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
