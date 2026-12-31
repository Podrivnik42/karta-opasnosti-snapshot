package ru.kartaopasnosti.ui.map

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.kartaopasnosti.data.model.ActiveDanger
import ru.kartaopasnosti.data.model.DangerLevel
import ru.kartaopasnosti.data.model.DangerType

class CityCardTest {
    private fun file(asset: String): File =
        listOf(File("../app/src/main/assets/$asset"), File("app/src/main/assets/$asset")).first { it.exists() }
    private fun src(path: String): String =
        listOf(File(path), File("ui/$path")).first { it.exists() }.readText(Charsets.UTF_8)
    private fun directory() = CityDirectoryCodec.decode(file("cities_russia.json").readText(Charsets.UTF_8))
    private fun world() = RegionGeometry.project(RegionGeoJsonCodec.decode(file("regions.json").readText(Charsets.UTF_8)))
    private fun roads() = FederalRoadsCodec.decode(file("federal_roads.json").readText(Charsets.UTF_8))
    private fun border() = UkraineBorderAssetLoader.decode(file("russia-ukraine-border.json").readText(Charsets.UTF_8))

    @Test
    fun directoryCardUsesAssetPopulationTypeTierRegionBorderAndRoutes() {
        val dir = directory(); val world = world(); val roads = roads(); val border = border()
        val moscow = dir.findByName("Москва")!!
        val card = buildCityCard(moscow.name, moscow.lat, moscow.lon, dir, world, roads, border, emptyList(), emptyList())
        assertEquals("город", card.typeLabel)
        assertEquals(1, card.tier)
        assertEquals(13274285, card.population)
        assertTrue(card.regionName!!.contains("Москва"))
        assertTrue(card.distanceKm!! > 400.0)
        assertEquals("—", card.areaLabel)

        val oskol = dir.findByName("Старый Оскол")!!
        val oskolCard = buildCityCard(oskol.name, oskol.lat, oskol.lon, dir, world, roads, border, emptyList(), emptyList())
        assertTrue(oskolCard.regionName!!.contains("Белгородская"))
        assertEquals(3, oskolCard.tier)
        assertEquals(221676, oskolCard.population)
        assertNotNull(oskolCard.distanceKm)

        val pgt = dir.findByName("Калевала")!!
        assertEquals("ПГТ", pgt.typeLabel())
        assertNull(dir.findByName("Можга")!!.population)
        assertTrue(dir.cities.any { it.population == null })
        val dmd = dir.findByName("Домодедово")!!
        val dmdCard = buildCityCard(dmd.name, dmd.lat, dmd.lon, dir, world, roads, border, emptyList(), emptyList())
        assertTrue(dmdCard.routes.contains("М-4"))
    }

    @Test
    fun borderMetricUsesUkraineContourForKnownAndOutsideRfPoints() {
        val dir = directory(); val border = border()
        val belgorod = dir.findByName("Белгород")!!
        val card = buildCityCard(belgorod.name, belgorod.lat, belgorod.lon, dir, null, null, border, emptyList(), emptyList())
        assertEquals(31.41, card.distanceKm!!, 0.5)
        assertEquals("0-100", card.borderZone)
        // Точка вне РФ (Варшава): тот же контур, расстояние считается, не падает.
        val outside = buildCityCard("Вне РФ", 52.2297, 21.0122, dir, null, null, border, emptyList(), emptyList())
        assertNotNull(outside.distanceKm)
        assertTrue(outside.distanceKm!! > 0.0)
        assertTrue(outside.regionName == null)
    }

    @Test
    fun activeEventsCountAndCardLink() {
        val hot = CityHotPoint("Домодедово", emptyList(), "RU-MOS", 55.4368, 37.7681)
        val active = listOf(
            ActiveDanger("RU-MOS", "Московская область", DangerType.DRONE, DangerLevel.ATTACK, null, 1L, "", "Домодедово"),
        )
        assertEquals(1, activeEventsCountForCity("Домодедово", active, listOf(hot)))
        val source = src("src/main/java/ru/kartaopasnosti/ui/map/CityCard.kt")
        assertTrue(source.contains("События: \${data.activeEvents}"))
        assertTrue(source.contains("ScrollableSheet("))
        assertTrue(source.contains("closeContentDescription = \"Закрыть карточку\""))
        assertTrue(src("src/main/java/ru/kartaopasnosti/ui/components/ScrollableSheet.kt").contains("BackHandler(onBack = onClose)"))
        assertTrue(source.contains("onEventsClick"))
    }

    @Test
    fun tapsWorkForBothCityLayersAndDoNotBreakZoomCollision() {
        val canvas = src("src/main/java/ru/kartaopasnosti/ui/map/DangerMapCanvas.kt")
        val screen = src("src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt")
        assertTrue(canvas.contains("onCityTap: (CityTapTarget) -> Unit"))
        assertTrue(canvas.contains("CityLabelHit(city.id, city.name, city.lat, city.lon, placed"))
        assertTrue(canvas.contains("cityLabelHits.hit(down.position.x, down.position.y)"))
        assertTrue(canvas.contains("skipOnCollision = true"))
        assertTrue(canvas.contains("val placed = drawOutlinedMapLabel("))
        assertTrue(screen.contains("onCityTap = { cityCardTarget = it"))
        assertTrue(screen.contains("CityCardOverlay("))
        assertTrue(screen.contains("onClose = { cityCardTarget = null }"))
        assertTrue(screen.contains("cityCardTarget = null"))
        // Обе лестницы подписей не изменены; карточка — отдельный оверлей поверх карты.
        assertTrue(canvas.contains("visibleCityLabels(cityMarkers, currentPose.logZoom)"))
        assertTrue(canvas.contains("visibleDirectoryCityLabels("))
        assertTrue(screen.contains("feedCityFilter = cityCardData.name"))
        assertTrue(screen.contains("onClearCityFocus = { feedCityFilter = null }"))
        val feed = src("src/main/java/ru/kartaopasnosti/ui/components/EventFeed.kt")
        assertTrue(feed.contains("ГОРОД: \$cityFocus ×"))
        assertTrue(feed.contains("onClearCityFocus"))
    }
}
