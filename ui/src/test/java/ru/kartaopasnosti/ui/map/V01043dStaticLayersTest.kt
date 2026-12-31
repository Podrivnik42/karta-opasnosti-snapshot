package ru.kartaopasnosti.ui.map

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.kartaopasnosti.data.settings.AppSettings

/** 13б: этап 2б — невыбранные дороги в едином software-слое, без HW-вектора на старте. */
class V01043dStaticLayersTest {
    private fun src(path: String): String =
        listOf(File(path), File("../$path"), File("ui/$path")).first { it.exists() }.readText(Charsets.UTF_8)

    @Test
    fun roadsAreMergedIntoOnePathInsideBaseSoftwareRaster() {
        val renderer = src("ui/src/main/java/ru/kartaopasnosti/ui/map/StaticMapRasterRenderer.kt")
        val roadBlock = renderer.substring(renderer.indexOf("Этап 2б:"), renderer.indexOf("// Реки намеренно"))
        assertTrue(roadBlock.contains("val roadsPath = Path()"))
        assertTrue(roadBlock.contains("roadsPath.moveTo(s.x, s.y)"))
        assertTrue(roadBlock.contains("roadsPath.lineTo(s.x, s.y)"))
        assertTrue(roadBlock.contains("canvas.drawPath(roadsPath, paint(roadColor, Paint.Style.STROKE, 1.0f))"))
        assertEquals("один drawPath на все федеральные трассы; выбранные синие — отдельным overlay",
            1, Regex("canvas\\.drawPath").findAll(roadBlock).count())
        assertFalse("базовый растр больше не исключает выбранные трассы из дорожного набора",
            roadBlock.contains("selectedRouteRef"))
        assertFalse("по одной Path на маршрут больше нет", roadBlock.contains("screenPath(route.paths"))
        assertFalse(roadBlock.contains("route.paths.forEach { flat ->\n                        val p ="))
    }

    @Test
    fun mainCanvasHasNoVectorRoadFallbackAndRespectsRoadToggle() {
        val canvas = src("ui/src/main/java/ru/kartaopasnosti/ui/map/DangerMapCanvas.kt")
        assertFalse("unselected roads не рисуются вектором на main Canvas даже до готовности растра",
            canvas.contains("if (readyLayer == null && projectedRoads != null && roadLayerVisibleAtZoom(currentPose.logZoom))"))
        assertTrue(canvas.contains("if (roadsLayerEnabled) roads?.let(RoadGeometry::project) else null"))
        // 2Б-27: подсветка выбранной/временной — offscreen selection-overlay (renderer),
        // в основном Canvas остаётся только drawImage.
        val renderer = src("ui/src/main/java/ru/kartaopasnosti/ui/map/StaticMapRasterRenderer.kt")
        assertTrue(renderer.contains("roadHighlights(selectedRouteRefs)"))
        assertTrue(canvas.contains("renderSelectionOverlay("))
        assertTrue(canvas.contains("projectedRoads != null && roadLayerVisibleAtZoom(currentPose.logZoom)"))
        assertFalse("выбор трассы не может включать дорожные бейджи ниже порога 80 %",
            canvas.contains("roadLayerVisibleAtZoom(currentPose.logZoom) || selectedRouteRefs.isNotEmpty()"))
        assertTrue("при отсутствии слоя дорог очищается hit-регистр бейджей",
            canvas.contains("roadBadgeHits.hits = emptyList()"))
        val settings = src("ui/src/main/java/ru/kartaopasnosti/ui/settings/SettingsSheet.kt")
        assertTrue(settings.contains("title = \"Слой дорог\""))
        assertTrue(settings.contains("checked = settings.roadsLayerEnabled"))
        assertTrue(settings.contains("SectionLabel(\"СЛОИ\")"))
        assertTrue(AppSettings().roadsLayerEnabled)
        assertTrue(AppSettings().riversLayerEnabled)
    }

    @Test
    fun regionZoneHeaderAndPerRowZonesArePresent() {
        assertEquals("в зоне 0–100 км", regionZoneHeader("0-100"))
        assertEquals("в зоне 100–500 км", regionZoneHeader("100-500"))
        assertEquals("в зоне 500–1000 км", regionZoneHeader("500-1000"))
        assertEquals("в зоне >1000 км", regionZoneHeader(">1000"))
    }

    @Test
    fun stage2cBorderAndRemainingStaticAreSoftwareBitmapNotHwOffscreen() {
        val renderer = src("ui/src/main/java/ru/kartaopasnosti/ui/map/StaticMapRasterRenderer.kt")
        val canvas = src("ui/src/main/java/ru/kartaopasnosti/ui/map/DangerMapCanvas.kt")
        val borderBlock = renderer.substring(renderer.indexOf("Этап 2в: госграница"), renderer.indexOf("canvas.restore()", renderer.indexOf("Этап 2в: госграница")))
        assertTrue(borderBlock.contains("val borderPath = world.rfBorder?.let { border -> screenPath(border.rings) }"))
        assertTrue(borderBlock.contains("Paint.Style.STROKE, 4.8f"))
        assertTrue(borderBlock.contains("Paint.Style.STROKE, 2.4f"))
        assertEquals(2, Regex("canvas\\.drawPath\\(borderPath").findAll(borderBlock).count())
        assertTrue(canvas.contains("DangerColors.StateBorderShadow.toArgb()"))
        assertTrue(canvas.contains("DangerColors.StateBorder.toArgb()"))
        assertFalse(canvas.contains("graphicsLayer"))
        assertFalse(canvas.contains("CompositingStrategy.Offscreen"))
        assertFalse(canvas.contains("borderRender"))
        assertFalse(canvas.contains("readyLayer == null"))
        assertFalse(canvas.contains("buildGraticulePaths"))
        // 2Б-27: динамика early/active — только offscreen Bitmap поверх основного Canvas.
        assertTrue(canvas.contains("layer.earlyOverlay?.let"))
        assertTrue(canvas.contains("layer.activeOverlay?.let"))
        assertTrue(canvas.contains("markerPulseState.value"))
        assertTrue(canvas.contains("drawOutlinedMapLabel("))
    }

    @Test
    fun cameraAnimationNoLongerGatesTileCatchUpOnlyTouchDoes() {
        val canvas = src("ui/src/main/java/ru/kartaopasnosti/ui/map/DangerMapCanvas.kt")
        assertTrue(canvas.contains("busy = mapTouching"))
        assertFalse(canvas.contains("mapTouching || camera.animationInProgress"))
        assertTrue(canvas.contains("snapshotFlow { Triple(camera.pose, mapTouching, camera.animationInProgress) }"))
        assertFalse("180-мс debounce у трассового слоя снят для D3",
            canvas.contains("snapshotFlow { camera.pose }.drop(1)"))
        assertTrue(canvas.contains("delay(TILE_IDLE_DEBOUNCE_MS)"))
    }

    @Test
    fun routeHighlightIsSeparateLightOverlayAndOldOverlayFrameIsKept() {
        val canvas = src("ui/src/main/java/ru/kartaopasnosti/ui/map/DangerMapCanvas.kt")
        val renderer = src("ui/src/main/java/ru/kartaopasnosti/ui/map/StaticMapRasterRenderer.kt")
        assertTrue(renderer.contains("fun renderRouteHighlightOverlay("))
        assertTrue(canvas.contains("renderRouteHighlightOverlay("))
        assertTrue(canvas.contains("routeHighlightLayer?.let"))
        assertTrue(canvas.contains("overlayFrame = next"))
        assertTrue(canvas.contains("old?.let { frame ->"))
        assertTrue(canvas.contains("val staticRasterEpoch = remember(world, cityBoundaries, rivers, roads, roadsLayerEnabled, riversLayerEnabled)"))
        assertFalse(canvas.contains("world, cityBoundaries, rivers, roads, selectedRouteRef, transientRouteRef, roadsLayerEnabled"))
    }
}
