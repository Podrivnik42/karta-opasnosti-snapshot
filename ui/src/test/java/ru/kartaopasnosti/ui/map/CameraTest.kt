package ru.kartaopasnosti.ui.map

import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraTest {
    private val world: WorldMap by lazy {
        val path = listOf("../app/src/main/assets/regions.json", "app/src/main/assets/regions.json")
            .firstOrNull { File(it).exists() } ?: error("Не найден assets/regions.json")
        RegionGeometry.project(RegionGeoJsonCodec.decode(File(path).readText(Charsets.UTF_8)))
    }
    private val width = 1080f
    private val height = 2400f
    private val overviewRect = ScreenRect(32f, 320f, 1048f, 1780f)
    private val zoomRect = ScreenRect(48f, 560f, 990f, 1690f)
    private val model = MapCameraModel(world.bounds, width, height, overviewRect, zoomRect)

    @Test
    fun overviewFitsWholeCountryInsideOverviewRectangle() {
        val corners = listOf(
            MapPoint(world.bounds.minX, world.bounds.minY),
            MapPoint(world.bounds.minX, world.bounds.maxY),
            MapPoint(world.bounds.maxX, world.bounds.minY),
            MapPoint(world.bounds.maxX, world.bounds.maxY),
        )
        corners.forEach { corner ->
            val screen = model.worldToScreen(corner, model.overview)
            assertTrue("$screen вне области обзора $overviewRect", screen.x >= overviewRect.left - 1f)
            assertTrue("$screen вне области обзора $overviewRect", screen.x <= overviewRect.right + 1f)
            assertTrue("$screen вне области обзора $overviewRect", screen.y >= overviewRect.top - 1f)
            assertTrue("$screen вне области обзора $overviewRect", screen.y <= overviewRect.bottom + 1f)
        }
        assertEquals(overviewRect.centerX, model.worldToScreen(MapPoint(world.bounds.centerX, world.bounds.centerY), model.overview).x, 0.1f)
        assertEquals(overviewRect.centerY, model.worldToScreen(MapPoint(world.bounds.centerX, world.bounds.centerY), model.overview).y, 0.1f)
        assertEquals(0f, model.overview.logZoom)
    }

    @Test
    fun fitRegionCentersRegionInSafeRectangleAndZoomsIn() {
        val moscow = world.region("RU-MOW")!!
        val pose = model.fitRegion(moscow.bounds)
        assertTrue("Автозум на Москву должен приближать карту", pose.logZoom > 0f)
        assertTrue(pose.logZoom <= MapCameraModel.MAX_LOG_ZOOM)
        val center = model.worldToScreen(MapPoint(moscow.bounds.centerX, moscow.bounds.centerY), pose)
        assertEquals(zoomRect.centerX, center.x, 1f)
        assertEquals(zoomRect.centerY, center.y, 1f)
        val topLeft = model.worldToScreen(MapPoint(moscow.bounds.minX, moscow.bounds.maxY), pose)
        val bottomRight = model.worldToScreen(MapPoint(moscow.bounds.maxX, moscow.bounds.minY), pose)
        assertTrue(topLeft.x >= zoomRect.left - 1f && bottomRight.x <= zoomRect.right + 1f)
        assertTrue(topLeft.y >= zoomRect.top - 1f && bottomRight.y <= zoomRect.bottom + 1f)
    }

    @Test
    fun hugeAndTinyRegionsStayWithinAllowedZoom() {
        val sakha = world.region("RU-SA")!!
        val moscow = world.region("RU-MOW")!!
        val sevastopol = world.region("RU-SEV")!!
        val large = model.fitRegion(sakha.bounds)
        val tiny = model.fitRegion(sevastopol.bounds)
        assertTrue(large.logZoom in 0f..MapCameraModel.MAX_LOG_ZOOM)
        assertTrue(tiny.logZoom in 0f..MapCameraModel.MAX_LOG_ZOOM)
        assertTrue("Крошечный регион должен упираться в ограничение масштаба", tiny.logZoom == MapCameraModel.MAX_LOG_ZOOM)
        assertTrue(model.fitRegion(moscow.bounds).logZoom > large.logZoom)
    }

    @Test
    fun pinchKeepsWorldPointUnderFingers() {
        val pose = model.overview
        val centroidX = 360f
        val centroidY = 940f
        val panX = 24f
        val panY = -18f
        val anchor = model.screenToWorld(centroidX, centroidY, pose)
        val next = model.transform(pose, centroidX, centroidY, panX, panY, 1.8f)
        val after = model.worldToScreen(anchor, next)

        assertEquals(centroidX + panX, after.x, 0.05f)
        assertEquals(centroidY + panY, after.y, 0.05f)
        assertTrue(next.logZoom > pose.logZoom)
    }

    @Test
    fun zoomButtonsScaleAroundViewportCenterAndRespectLimits() {
        // Берём крупный регион: его автозум не упирается в верхний предел масштаба.
        val start = model.fitRegion(world.region("RU-SA")!!.bounds)
        val centerWorld = model.screenToWorld(width / 2f, height / 2f, start)
        val zoomedIn = model.zoomAround(start, 1.5f, width / 2f, height / 2f)
        val after = model.worldToScreen(centerWorld, zoomedIn)
        assertEquals(width / 2f, after.x, 0.05f)
        assertEquals(height / 2f, after.y, 0.05f)
        assertTrue(zoomedIn.logZoom > start.logZoom)

        val maxed = model.zoomAround(CameraPose(start.centerX, start.centerY, MapCameraModel.MAX_LOG_ZOOM), 2f, width / 2f, height / 2f)
        assertEquals(MapCameraModel.MAX_LOG_ZOOM, maxed.logZoom, 0.0001f)
        val mined = model.zoomAround(CameraPose(start.centerX, start.centerY, MapCameraModel.MIN_LOG_ZOOM), 0.5f, width / 2f, height / 2f)
        assertEquals(MapCameraModel.MIN_LOG_ZOOM, mined.logZoom, 0.0001f)
        assertTrue(abs(model.scale(model.overview) - model.overviewScale) < 1e-9)
    }
}
