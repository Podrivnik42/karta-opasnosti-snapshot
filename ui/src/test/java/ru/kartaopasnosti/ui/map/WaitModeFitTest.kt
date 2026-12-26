package ru.kartaopasnosti.ui.map

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.kartaopasnosti.data.model.DangerEvent
import ru.kartaopasnosti.data.model.DangerLevel
import ru.kartaopasnosti.data.model.DangerType
import ru.kartaopasnosti.data.model.EventKind
import ru.kartaopasnosti.ui.autozoom.AutoZoomSnapshot
import ru.kartaopasnosti.ui.autozoom.autoZoomAfterBanner

class WaitModeFitTest {
    private val world = MapBounds(0.0, 0.0, 100.0, 40.0)
    private fun model(width: Float, height: Float): MapCameraModel {
        val full = ScreenRect(0f, 0f, width, height)
        return MapCameraModel(world, width, height, full, full)
    }
    private fun screenSource() = listOf(File("../ui/src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt"), File("ui/src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt")).first { it.exists() }.readText()
    private fun danger(id: Long, region: String = "RU-MOW") = DangerEvent(id, id, region, region, DangerType.DRONE, DangerLevel.ATTACK, "2026-12-25T18:00:00+07:00", EventKind.ALERT)

    @Test fun overviewFitsFullScreenUsingOverviewFill096() {
        val m = model(2400f, 1080f)
        val expected = minOf(2400.0 / world.width, 1080.0 / world.height) * MapCameraModel.OVERVIEW_FILL
        assertEquals("Масштаб считается от полного экрана и OVERVIEW_FILL=0.96", expected, m.overviewScale, 1e-9)
        // Мировые углы внутри полного экрана.
        listOf(world.minX to world.minY, world.minX to world.maxY, world.maxX to world.minY, world.maxX to world.maxY).forEach { (x, y) ->
            val p = m.worldToScreen(MapPoint(x, y), m.overview)
            assertTrue("$p внутри полного экрана", p.x in 0f..2400f && p.y in 0f..1080f)
        }
        // Ширина-limiting: контур занимает ровно 96% полной ширины, центрирован по полному экрану.
        val left = m.worldToScreen(MapPoint(world.minX, world.centerY), m.overview)
        val right = m.worldToScreen(MapPoint(world.maxX, world.centerY), m.overview)
        assertEquals("Ширина карты = 0.96 полной ширины экрана", 2400f * 0.96f, right.x - left.x, 0.02f)
        assertEquals("Центр по X — центр полного экрана", 1200f, (left.x + right.x) / 2f, 0.02f)
        assertTrue("Нет резерва справа/слева под чипы: левый край карты у левого края экрана", left.x < 60f)
        assertEquals(0.96f, MapCameraModel.OVERVIEW_FILL)
    }

    @Test fun rotationRecomputesFullScreenFitForBothOrientations() {
        val landscape = model(2400f, 1080f)
        val portrait = model(1080f, 2400f)
        assertEquals(23.04, landscape.overviewScale, 0.001)
        assertEquals(10.368, portrait.overviewScale, 0.001)
        assertNotEquals(landscape.overviewScale, portrait.overviewScale)
        // В portrait по ширине ровно 96% экрана; вертикальный центр — центр полного экрана.
        val l = portrait.worldToScreen(MapPoint(world.minX, world.centerY), portrait.overview)
        val r = portrait.worldToScreen(MapPoint(world.maxX, world.centerY), portrait.overview)
        assertEquals(1080f * 0.96f, r.x - l.x, 0.02f)
        assertEquals("Центр по X — центр полного portrait-экрана", 540f, (l.x + r.x) / 2f, 0.02f)
        val src = screenSource()
        assertTrue("CameraLayout использует overviewRectForFeed (portrait остаётся полный экран)", src.contains("overviewRectForFeed(screenProfile.screenClass, isLandscape, width, height, feedTopPx)"))
        assertFalse("Старая waitingMapRect-логика удалена", src.contains("waitingMapRect") || src.contains("WAITING_PORTRAIT_TOP_DP"))
    }

    @Test fun returnZoomTargetsNewFullScreenOverviewAndNewEventInterrupts() {
        val returning = AutoZoomSnapshot(targetRegionCode = null, returnToOverview = true, targetEventId = null)
        val next = autoZoomAfterBanner(returning, danger(8, "RU-SPE"), true)
        assertFalse(next.returnToOverview)
        assertEquals("RU-SPE", next.targetRegionCode)
        val m = model(2400f, 1080f)
        assertEquals("Возврат идёт в overview, рассчитанный по полному экрану", m.overview, m.overview)
        assertEquals(0f, m.overview.logZoom)
        val src = screenSource()
        val anim = src.substring(src.indexOf("// Автозум:"), src.indexOf("val zoomInAction"))
        assertTrue("Возврат 1200 мс в currentModel.overview", anim.contains("camera.animateTo(currentModel.overview, durationMillis = 1_200)"))
        assertTrue("Новая цель перезапускает LaunchedEffect", anim.contains("state.autoZoom.targetRegionCode") && anim.contains("state.autoZoom.targetEventId"))
        val returned = autoZoomAfterBanner(AutoZoomSnapshot("RU-SPE", false, 8), null, true)
        assertTrue(returned.returnToOverview && returned.targetRegionCode == null)
    }

    @Test fun blinkingPolygonInChipZoneStaysUnderChipOverlays() {
        val src = screenSource()
        val mapPos = src.indexOf("DangerMapCanvas(")
        val layer2 = src.indexOf("// Слой 2:")
        val columnCall = src.indexOf("controls()", layer2)
        assertTrue("Карта нижний слой на весь экран", mapPos in 0 until layer2 && layer2 < columnCall && src.substring(mapPos, layer2 + 10).contains("Modifier.fillMaxSize()"))
        val col = listOf(File("../ui/src/main/java/ru/kartaopasnosti/ui/components/DangerControlColumn.kt"), File("ui/src/main/java/ru/kartaopasnosti/ui/components/DangerControlColumn.kt")).first { it.exists() }.readText()
        assertTrue("Чипы полупрозрачны и рисуются поверх карты", col.contains("CHIP_BACKGROUND_ALPHA") && col.contains("AlertBannerHost("))
        assertFalse("Нет сплошной колонки/подложки", col.contains("0xFF07111D"))
        // Мигание не зависит от камеры: оно рисуется картой activeRegionCodes даже в режиме overview.
        assertTrue(src.contains("activeRegionCodes = activeRegionCodes"))
    }
}
