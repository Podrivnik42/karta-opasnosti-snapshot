package ru.kartaopasnosti.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.kartaopasnosti.ui.map.MapBounds
import ru.kartaopasnosti.ui.map.MapCameraModel
import ru.kartaopasnosti.ui.map.MapPoint

class ComfortZoomPocoTest {
    private val world = MapBounds(-0.7099696369879719, -0.1477649506779687, 0.5727510965654764, 0.5430744504392565)
    private fun src(path: String) = listOf(File("../$path"), File(path)).first { it.exists() }.readText()
    private fun model(w: Float, h: Float, feedTop: Int): MapCameraModel {
        val r = overviewRectForFeed(ScreenClass.PHONE, true, w, h, feedTop)
        return MapCameraModel(world, w, h, r, r)
    }

    @Test fun poco3200x1440Density526FitsNinetySixPercentOfVisibleHeight() {
        val w = 3200f; val h = 1440f; val hvis = 1248
        assertEquals(ScreenClass.PHONE, screenClassFor(w / (526f / 160f), h / (526f / 160f)))
        val m = model(w, h, hvis)
        val expected = minOf(w / world.width.toFloat(), hvis / world.height.toFloat()) * 0.96f
        assertEquals(expected, m.overviewScale.toFloat(), 0.02f)
        assertEquals(1734.24f, m.overviewScale.toFloat(), 0.05f)
        val top = m.worldToScreen(MapPoint(world.centerX, world.maxY), m.overview).y
        val south = m.worldToScreen(MapPoint(world.centerX, world.minY), m.overview).y
        val projectedHeight = south - top
        assertEquals("Проекция мира занимает 96% Hvis", hvis * 0.96f, projectedHeight, 0.1f)
        assertTrue("Юг $south выше фактического верха ленты $hvis", south < hvis)
        assertTrue("Верх $top ниже статус-бара", top > 0f)
        assertEquals("Центр по видимой области", hvis / 2f, (top + south) / 2f, 0.1f)
    }

    @Test fun oldPreOffsetMeasurementReproducedWrongScaleAndNewAfterOffsetIsCorrect() {
        val wrong = model(3200f, 1440f, feedTop = 864) // runtime v25: верх ДО offset, не видимый
        val right = model(3200f, 1440f, feedTop = 1248) // runtime v26 после offset
        assertEquals(1200.63f, wrong.overviewScale.toFloat(), 0.05f)
        assertEquals(1734.24f, right.overviewScale.toFloat(), 0.05f)
        val wrongHeight = wrong.worldToScreen(MapPoint(world.centerX, world.minY), wrong.overview).y -
            wrong.worldToScreen(MapPoint(world.centerX, world.maxY), wrong.overview).y
        assertEquals("Ошибочный масштаб заполнял только ~66% Hvis", 1248f * 0.6645f, wrongHeight, 2f)
        val feed = src("ui/src/main/java/ru/kartaopasnosti/ui/components/EventFeed.kt")
        val offset = feed.indexOf(".offset {")
        val measured = feed.indexOf(".onGloballyPositioned", offset)
        assertTrue("onGloballyPositioned должен стоять ПОСЛЕ offset, иначе измеряется верх до сдвига", offset > 0 && measured > offset)
        val screen = src("ui/src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt")
        assertFalse("временный FitDiag лог удалён из финального кода", screen.contains("FitDiag"))
    }

    @Test fun unitsArePixelsAndDensityIndependentForSamePixelViewport() {
        // 3200x1440 остаётся PHONE на 480/526/560 dpi; rect и масштаб считаются в px, не в dp.
        for (dpi in listOf(480f, 526f, 560f)) {
            val density = dpi / 160f
            val widthDp = 3200f / density
            val heightDp = 1440f / density
            assertEquals(ScreenClass.PHONE, screenClassFor(widthDp, heightDp))
            val m = model(3200f, 1440f, 1248)
            assertEquals(1734.24f, m.overviewScale.toFloat(), 0.05f)
        }
    }

    @Test fun native2400x1080AfterMeasurementFixUsesRealFeedTopNotOldPreOffset() {
        // Runtime v25 на 2400x1080: feedTopPx=648 (до offset) → scale900.47. После фикса фактический ~927px.
        val fixed = model(2400f, 1080f, feedTop = 927)
        assertEquals(1288.27f, fixed.overviewScale.toFloat(), 0.1f)
        val south = fixed.worldToScreen(MapPoint(world.centerX, world.minY), fixed.overview).y
        assertTrue(south < 927f)
        val old = model(2400f, 1080f, feedTop = 648)
        assertEquals(900.47f, old.overviewScale.toFloat(), 0.05f)
    }
}
