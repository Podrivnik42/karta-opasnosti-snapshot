package ru.kartaopasnosti.ui.map

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.kartaopasnosti.data.model.DangerEvent
import ru.kartaopasnosti.data.model.DangerLevel
import ru.kartaopasnosti.data.model.DangerType
import ru.kartaopasnosti.data.model.EventKind
import ru.kartaopasnosti.data.model.EarlySignal
import ru.kartaopasnosti.data.model.EarlySignalConfidence
import ru.kartaopasnosti.data.model.EarlySignalStatus
import ru.kartaopasnosti.data.model.EarlySignalType

class MapFocusTest {
    private val world: WorldMap by lazy {
        val text = asset("regions.json").readText(Charsets.UTF_8)
        RegionGeometry.project(RegionGeoJsonCodec.decode(text))
    }
    private val cities: CityHotPoints by lazy {
        CityHotPointsCodec.decode(asset("cities-hot-points.json").readText(Charsets.UTF_8))
    }
    private val model: MapCameraModel by lazy {
        MapCameraModel(
            worldBounds = world.bounds,
            width = 1000f,
            height = 600f,
            overviewRect = ScreenRect(10f, 60f, 990f, 560f),
            zoomRect = ScreenRect(20f, 100f, 980f, 540f),
        )
    }

    private fun event(
        regionCode: String,
        place: String?,
        type: DangerType = DangerType.DRONE,
    ) = DangerEvent(
        id = 1L,
        occurredAt = 1_000L,
        regionCode = regionCode,
        regionName = "тест",
        dangerType = type,
        level = DangerLevel.ATTACK,
        activatedAt = "10:00",
        kind = EventKind.ALERT,
        place = place,
    )

    private fun asset(name: String): File =
        listOf(File("../app/src/main/assets/$name"), File("app/src/main/assets/$name"))
            .firstOrNull { it.exists() } ?: error("Не найден assets/$name")

    private fun early(regionCode: String, place: String?) = EarlySignal(
        id = "focus-early-$regionCode-$place",
        regionCode = regionCode,
        type = EarlySignalType.DRONE,
        place = place,
        sourceIds = listOf("lpr1_Belgorod_alarm"),
        confirmations = 1,
        confidence = EarlySignalConfidence.WEAK,
        firstAt = 1_000L,
        lastAt = 1_000L,
        displayUntil = 901_000L,
        linkUntil = 10_801_000L,
        status = EarlySignalStatus.ACTIVE,
    )

    @Test
    fun cityClickTargetUsesCityDirectoryCoordinatesAndReadableZoom() {
        val target = focusTargetForEvent(
            event("RU-ZAP", "Мелитополь"),
            cities,
            world,
        ) as MapFocusTarget.City
        val city = cities.find("Мелитополь")!!
        assertEquals(AlbersRussia.project(city.lon, city.lat).x, target.point.x, 1e-9)
        assertEquals(AlbersRussia.project(city.lon, city.lat).y, target.point.y, 1e-9)

        val pose = model.poseForFocus(target)
        val onScreen = model.worldToScreen(target.point, pose)
        val expectedCenter = ScreenRect(20f, 100f, 980f, 540f).let { it.centerX to it.centerY }
        assertEquals(expectedCenter.first, onScreen.x, 0.05f)
        assertEquals(expectedCenter.second, onScreen.y, 0.05f)
        val factor = model.scale(pose) / model.overviewScale
        assertTrue("Ориентир зума города ~9–11, факт $factor", factor in 9.0..11.0)
    }

    @Test
    fun aliasTorezFocusesCanonicalChistyakovoCoordinates() {
        val aliasTarget = focusTargetForEvent(event("RU-DNR", "Торез"), cities, world) as MapFocusTarget.City
        val canonicalTarget = focusTargetForEvent(event("RU-DNR", "Чистяково"), cities, world) as MapFocusTarget.City
        val chistyakovo = cities.find("Чистяково")!!
        val expected = AlbersRussia.project(chistyakovo.lon, chistyakovo.lat)
        assertEquals(expected.x, aliasTarget.point.x, 1e-9)
        assertEquals(expected.y, aliasTarget.point.y, 1e-9)
        assertEquals(canonicalTarget, aliasTarget)
    }

    @Test
    fun oblastClickTargetsWholeRegionBoundingBoxCenter() {
        val target = focusTargetForEvent(event("RU-KHER", null), cities, world) as MapFocusTarget.Region
        val region = world.region("RU-KHER")!!
        assertEquals(region.bounds, target.bounds)
        val pose = model.poseForFocus(target)
        val center = MapPoint(region.bounds.centerX, region.bounds.centerY)
        val onScreen = model.worldToScreen(center, pose)
        val zoomRect = ScreenRect(20f, 100f, 980f, 540f)
        assertEquals(zoomRect.centerX, onScreen.x, 0.05f)
        assertEquals(zoomRect.centerY, onScreen.y, 0.05f)

        val corners = listOf(
            MapPoint(region.bounds.minX, region.bounds.minY),
            MapPoint(region.bounds.minX, region.bounds.maxY),
            MapPoint(region.bounds.maxX, region.bounds.minY),
            MapPoint(region.bounds.maxX, region.bounds.maxY),
        )
        corners.forEach { corner ->
            val p = model.worldToScreen(corner, pose)
            assertTrue("Полигон должен целиком вписываться в экран", p.x in zoomRect.left..zoomRect.right)
            assertTrue("Полигон должен целиком вписываться в экран", p.y in zoomRect.top..zoomRect.bottom)
        }
    }

    @Test
    fun unknownCityFallsBackToRegionAndUnknownRegionIsNoOp() {
        val fallback = focusTargetForEvent(event("RU-KHER", "Нет такого города"), cities, world)
        assertNotNull(fallback)
        assertTrue(fallback is MapFocusTarget.Region)
        assertEquals(world.region("RU-KHER")!!.bounds, (fallback as MapFocusTarget.Region).bounds)

        assertNull(focusTargetForEvent(event("RU-UNKNOWN", null), cities, world))
        assertNull(focusTargetForEvent(event("RU-UNKNOWN", "Нет такого города"), cities, world))
    }

    @Test
    fun earlyRowTapSelectsSameCityOrRegionTargetAsBattleRow() {
        val earlyCity = early("RU-ZAP", "Мелитополь")
        val battleCity = event("RU-ZAP", "Мелитополь")
        val cityTarget = focusTargetForEvent(battleCity, cities, world)
        assertEquals(cityTarget, focusTargetForEarlySignal(earlyCity, cities, world))
        assertEquals(model.poseForFocus(cityTarget!!), model.poseForFocus(focusTargetForEarlySignal(earlyCity, cities, world)!!))

        val earlyRegion = early("RU-KHER", null)
        val battleRegion = event("RU-KHER", null)
        val regionTarget = focusTargetForEvent(battleRegion, cities, world)
        assertEquals(regionTarget, focusTargetForEarlySignal(earlyRegion, cities, world))
        assertEquals(model.poseForFocus(regionTarget!!), model.poseForFocus(focusTargetForEarlySignal(earlyRegion, cities, world)!!))
    }
}
