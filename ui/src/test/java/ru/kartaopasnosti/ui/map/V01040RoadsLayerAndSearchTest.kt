package ru.kartaopasnosti.ui.map

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.kartaopasnosti.data.settings.AppSettings

/** Регрессии A-1/A-2 v0.10.40: тумблер слоя трасс и поиск без автовозврата. */
class V01040RoadsLayerAndSearchTest {
    private fun source(path: String): String =
        listOf(File("../$path"), File(path)).first { it.exists() }.readText()

    @Test
    fun roadsLayerDefaultsOnAndDoesNotRestartConnection() {
        val defaults = AppSettings()
        assertTrue("A-1: слой трасс по умолчанию включён", defaults.roadsLayerEnabled)
        assertEquals(defaults.connectionKey, defaults.copy(roadsLayerEnabled = false).connectionKey)
        val repo = source("data/src/main/java/ru/kartaopasnosti/data/settings/SharedPreferencesSettingsRepository.kt")
        assertTrue(repo.contains("KEY_ROADS_ENABLED"))
        assertTrue(repo.contains("getBoolean(KEY_ROADS_ENABLED, true)"))
        assertTrue(repo.contains("putBoolean(KEY_ROADS_ENABLED, next.roadsLayerEnabled)"))
    }

    @Test
    fun disabledRoadsAreAbsentInVectorAndRasterPaths() {
        val map = source("ui/src/main/java/ru/kartaopasnosti/ui/map/DangerMapCanvas.kt")
        assertTrue(map.contains("if (roadsLayerEnabled) roads?.let(RoadGeometry::project) else null"))
        assertTrue(map.contains("roadsLayerEnabled = state.settings.roadsLayerEnabled") ||
            source("ui/src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt").contains("roadsLayerEnabled = state.settings.roadsLayerEnabled"))
        val epoch = map.substring(map.indexOf("val staticRasterEpoch"), map.indexOf("val roadBadgeHits"))
        assertTrue("выключение входит в epoch растра", epoch.contains("roadsLayerEnabled"))
        val settings = source("ui/src/main/java/ru/kartaopasnosti/ui/settings/SettingsSheet.kt")
        assertTrue(settings.contains("Слой дорог"))
        assertTrue(settings.contains("checked = settings.roadsLayerEnabled"))
    }

    @Test
    fun explicitCityAndRouteSearchStayAtTargetWithoutAutoReturn() {
        val screen = source("ui/src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt")
        val block = screen.substring(screen.indexOf("val focusPoseNoReturn"), screen.indexOf("LaunchedEffect(viewportSize)"))
        assertTrue(block.contains("mapReturnArmed = false"))
        assertTrue(block.contains("mapIdleSince = null"))
        assertFalse("no-return helper не должен взводить таймер", block.contains("mapReturnArmed = true"))
        val cityBlock = screen.substring(screen.indexOf("onCitySelected = { city"), screen.indexOf("Box(", screen.indexOf("onCitySelected = { city")))
        assertTrue(cityBlock.contains("focusPoseNoReturn"))
        assertFalse(cityBlock.contains("focusMapTarget("))
        val routeBlock = screen.substring(screen.indexOf("val focusRoute"), screen.indexOf("val changeSelectedRoutes"))
        assertTrue(routeBlock.contains("worldBounds()"))
        assertTrue(routeBlock.contains("mapReturnArmed = false"))
        assertTrue(routeBlock.contains("camera.animateTo(model.fitRegion(bounds)"))
        assertTrue(screen.contains("onSelectedRoutesChange = updateSelectedRoutesFromList"))
        assertTrue("боевые уведомления по-прежнему используют автозум-таймер", screen.contains("focusTargetForEvent(event, cityDirectory, world)?.let(focusMapTarget)"))
    }

    @Test
    fun roadWorldBoundsCoverAllProjectedVertices() {
        val a = LonLat(30.0, 55.0)
        val b = LonLat(40.0, 50.0)
        val route = RoadRoute("T", "test", listOf(listOf(a, b)))
        val bounds = route.worldBounds()
        assertNotNull(bounds)
        for (p in listOf(a, b)) {
            val q = AlbersRussia.project(p.lon, p.lat)
            assertTrue(q.x in bounds!!.minX..bounds.maxX)
            assertTrue(q.y in bounds.minY..bounds.maxY)
        }
    }
}
