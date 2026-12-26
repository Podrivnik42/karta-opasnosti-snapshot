package ru.kartaopasnosti.ui.map

import java.io.File
import kotlin.math.min
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ZoomFloorTest {
    private val world: WorldMap by lazy {
        val path = listOf("../app/src/main/assets/regions.json", "app/src/main/assets/regions.json")
            .firstOrNull { File(it).exists() } ?: error("Не найден assets/regions.json")
        RegionGeometry.project(RegionGeoJsonCodec.decode(File(path).readText(Charsets.UTF_8)))
    }

    private data class Config(val name: String, val width: Float, val height: Float)

    private val configs = listOf(
        Config("phone-portrait", 1080f, 2400f),
        Config("phone-landscape", 2400f, 1080f),
        Config("tablet-portrait", 1600f, 2560f),
        Config("tablet-landscape", 2560f, 1600f),
    )

    private fun safeRect(width: Float, height: Float) =
        ScreenRect(left = 24f, top = 96f, right = width - 24f, bottom = height - 96f)

    private fun model(config: Config): MapCameraModel {
        val rect = safeRect(config.width, config.height)
        return MapCameraModel(world.bounds, config.width, config.height, rect, rect)
    }

    @Test
    fun z0IsComputedFromWorldBoundsAndSafeViewportForAllFourConfigurations() {
        val scales = mutableSetOf<Float>()
        for (config in configs) {
            val rect = safeRect(config.width, config.height)
            val model = model(config)
            val expected = min(rect.width / world.bounds.width.toFloat(), rect.height / world.bounds.height.toFloat()) * 0.96f
            assertEquals("${config.name}: Z0 из bounds+viewport", expected, model.overviewScale.toFloat(), 0.001f)
            scales += model.overviewScale.toFloat()
            assertEquals("${config.name}: overview = Z0", 0f, model.overview.logZoom, 0f)
            val corners = listOf(
                MapPoint(world.bounds.minX, world.bounds.minY),
                MapPoint(world.bounds.minX, world.bounds.maxY),
                MapPoint(world.bounds.maxX, world.bounds.minY),
                MapPoint(world.bounds.maxX, world.bounds.maxY),
            )
            corners.forEach { corner ->
                val screen = model.worldToScreen(corner, model.overview)
                assertTrue("${config.name}: $screen вне safe rect", screen.x >= rect.left - 1f && screen.x <= rect.right + 1f)
                assertTrue("${config.name}: $screen вне safe rect", screen.y >= rect.top - 1f && screen.y <= rect.bottom + 1f)
            }
        }
        assertEquals("Все четыре конфигурации дают разные Z0", 4, scales.size)
    }

    @Test
    fun gestureZoomOutAndZoomButtonNeverGoBelowZ0() {
        val model = model(configs.first())
        val centroid = androidx.compose.ui.geometry.Offset(540f, 1200f)
        val pinchedOut = model.transform(model.overview, centroid.x, centroid.y, 0f, 0f, 0.2f)
        assertEquals("Жест зумирования не уходит ниже Z0", 0f, pinchedOut.logZoom, 0f)
        assertEquals("На Z0 карта не уменьшается", model.overviewScale, model.scale(pinchedOut), 1e-9)
        val buttonOut = model.zoomAround(model.overview, 1f / 1.55f, 540f, 1200f)
        assertEquals("Кнопка − на Z0 не уменьшает", 0f, buttonOut.logZoom, 0f)
        val zoomedIn = CameraPose(model.overview.centerX, model.overview.centerY, 2.5f)
        val outFromZoom = model.transform(zoomedIn, centroid.x, centroid.y, 0f, 0f, 0.05f)
        assertEquals("Сильный зум-аут клампится к Z0", 0f, outFromZoom.logZoom, 0f)
        assertEquals(0f, model.clamp(CameraPose(model.overview.centerX, model.overview.centerY, -0.75f)).logZoom, 0f)
        assertEquals(0f, MapCameraModel.MIN_LOG_ZOOM, 0f)
    }

    @Test
    fun stateGestureAndZoomButtonClampAtZ0() {
        val config = configs.first()
        val state = MapCameraState()
        val rect = safeRect(config.width, config.height)
        state.configure(world.bounds, config.width, config.height, rect, rect)
        state.applyGesture(androidx.compose.ui.geometry.Offset(540f, 1200f), androidx.compose.ui.geometry.Offset(0f, 0f), 0.1f)
        assertEquals(0f, state.pose!!.logZoom, 0f)
        state.zoomBy(0.25f)
        assertEquals(0f, state.pose!!.logZoom, 0f)
        state.zoomBy(1.55f)
        assertTrue(state.pose!!.logZoom > 0f)
        state.zoomBy(0.01f)
        assertEquals(0f, state.pose!!.logZoom, 0f)
    }

    @Test
    fun inertialOrAnimationTargetBelowFloorReturnsToZ0Within300Ms() {
        val model = model(configs.first())
        val below = CameraPose(model.overview.centerX, model.overview.centerY, -0.6f)
        val settle = model.zoomFloorTarget(below, durationMillis = 1_200)
        assertEquals("Инерционный перелёт клампится к Z0", 0f, settle.pose.logZoom, 0f)
        assertTrue("Возврат к Z0 ≤ 300 мс", settle.durationMillis in 1..300)
        val alreadyAbove = CameraPose(model.overview.centerX, model.overview.centerY, 1.2f)
        val normal = model.zoomFloorTarget(alreadyAbove, durationMillis = 1_200)
        assertEquals(alreadyAbove.logZoom, normal.pose.logZoom, 0f)
        assertEquals("Обычная анимация не укорачивается", 1_200, normal.durationMillis)
    }

    @Test
    fun rotationRecomputesZ0AndReturnsToNewOverviewForPhoneAndTablet() {
        for ((portrait, landscape) in listOf(
            configs[0] to configs[1],
            configs[2] to configs[3],
        )) {
            val state = MapCameraState()
            val pRect = safeRect(portrait.width, portrait.height)
            state.configure(world.bounds, portrait.width, portrait.height, pRect, pRect)
            val portraitZ0 = state.model!!.overviewScale
            state.zoomBy(2f)
            assertTrue(state.pose!!.logZoom > 0f)
            val lRect = safeRect(landscape.width, landscape.height)
            state.configure(world.bounds, landscape.width, landscape.height, lRect, lRect)
            assertTrue("${portrait.name}→${landscape.name}: Z0 пересчитан", state.model!!.overviewScale != portraitZ0)
            assertEquals(0f, state.pose!!.logZoom, 0f)
            assertEquals("После поворота pose = новый overview/Z0", state.model!!.overview, state.pose)
            state.configure(world.bounds, portrait.width, portrait.height, pRect, pRect)
            assertEquals(portraitZ0, state.model!!.overviewScale, 1e-9)
            assertEquals(state.model!!.overview, state.pose)
        }
    }
}
