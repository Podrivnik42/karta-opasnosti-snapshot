package ru.kartaopasnosti.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.kartaopasnosti.ui.map.CameraPose
import ru.kartaopasnosti.ui.map.MapBounds
import ru.kartaopasnosti.ui.map.MapCameraModel
import ru.kartaopasnosti.ui.map.MapCameraState
import ru.kartaopasnosti.ui.map.ScreenRect

class ScreenProfileTest {
    private fun src(path: String) = listOf(File("../$path"), File(path)).first { it.exists() }.readText()

    @Test fun classBoundaryByShortSideAt600dp() {
        assertEquals(ScreenClass.TABLET, screenClassFor(600f, 900f))
        assertEquals(ScreenClass.TABLET, screenClassFor(900f, 600f))
        assertEquals(ScreenClass.PHONE, screenClassFor(599.9f, 900f))
        assertEquals(ScreenClass.PHONE, screenClassFor(900f, 599.9f))
        assertEquals(ScreenClass.PHONE, screenClassFor(360f, 800f))
        assertEquals(ScreenClass.PHONE, screenClassFor(800f, 360f))
        assertEquals(ScreenClass.TABLET, screenClassFor(777f, 1164f))
    }

    @Test fun w6ChipLayoutUsesSame600dpBoundaryAndOrientation() {
        val phoneLand = screenProfileFor(800f, 360f)
        val phonePortrait = screenProfileFor(360f, 800f)
        val tabletLand = screenProfileFor(1164f, 777f)
        val tabletPortrait = screenProfileFor(777f, 1164f)
        assertEquals(ChipLayoutMode.RIGHT_COLUMN, chipLayoutModeFor(phoneLand, isLandscape = true))
        assertEquals(ChipLayoutMode.HIDDEN, chipLayoutModeFor(phonePortrait, isLandscape = false))
        assertEquals(ChipLayoutMode.TOP_ROW, chipLayoutModeFor(tabletLand, isLandscape = true))
        assertEquals(ChipLayoutMode.TOP_ROW, chipLayoutModeFor(tabletPortrait, isLandscape = false))
        assertEquals(ScreenClass.PHONE, screenClassFor(844f, 390f))
        assertEquals(ChipLayoutMode.RIGHT_COLUMN, chipLayoutModeFor(screenProfileFor(844f, 390f), true))
        assertEquals(ScreenClass.TABLET, screenClassFor(900f, 600f))
        assertEquals(ChipLayoutMode.TOP_ROW, chipLayoutModeFor(screenProfileFor(900f, 600f), false))
    }

    @Test fun w76W77PhoneModesHaveNoExtraTopOffsetAndTabletKeepsRow() {
        val screen = src("ui/src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt")
        assertTrue(screen.contains("val columnTopPaddingDp = topRowHeightDp + 6.dp"))
        assertTrue(screen.contains("chipLayoutMode == ChipLayoutMode.TOP_ROW -> 8.dp"))
        assertTrue(screen.contains("else -> 6.dp"))
        assertFalse(screen.contains("62.dp + topRowHeightDp"))
        assertTrue(screen.contains("statusBarsPadding()"))
        assertTrue(screen.contains("topAlign = chipLayoutMode != ChipLayoutMode.TOP_ROW"))
        assertTrue(screen.contains("leadingSpacerDp = if (chipLayoutMode == ChipLayoutMode.RIGHT_COLUMN) 12.dp else 0.dp"))
        val header = src("ui/src/main/java/ru/kartaopasnosti/ui/components/Header.kt")
        assertTrue(header.contains("topAlign: Boolean = false"))
        assertTrue(header.contains("if (topAlign) Alignment.Top else Alignment.CenterVertically"))
        assertTrue(header.contains("leadingSpacerDp: Dp = 0.dp"))
        assertTrue(header.contains("if (leadingSpacerDp > 0.dp) Spacer(Modifier.width(leadingSpacerDp))"))
    }

    @Test fun phoneCompactDimensionsApplyWhileTabletRemainsUnchanged() {
        val phone = screenProfileFor(360f, 800f)
        val phoneLand = screenProfileFor(800f, 360f)
        val tablet = screenProfileFor(1164f, 777f)
        assertTrue(phone.compact && phoneLand.compact)
        assertEquals(PHONE_CONTROL_SCALE, 0.8f)
        assertEquals(PHONE_FEED_HEADER_SCALE, 0.8f)
        assertTrue(phone.chipMaxWidthDp <= 348f)
        assertEquals(0.8f, phone.feedHeaderScale)
        assertFalse(tablet.compact)
        assertEquals(208f, tablet.chipMaxWidthDp)
        assertEquals(1f, tablet.feedHeaderScale)
        val controls = src("ui/src/main/java/ru/kartaopasnosti/ui/components/MapControls.kt")
        assertTrue(controls.contains("density.density * (if (compact) PHONE_CONTROL_SCALE else 1f)"))
        assertTrue(controls.contains("if (compact) 9.sp else 11.sp"))
        val feed = src("ui/src/main/java/ru/kartaopasnosti/ui/components/EventFeed.kt")
        assertTrue(feed.contains("if (compact) 21.dp else 26.dp") && feed.contains("if (compact) 12.sp else 15.sp"))
        val dcc = src("ui/src/main/java/ru/kartaopasnosti/ui/components/DangerControlColumn.kt")
        assertTrue(dcc.contains("if (compact) Modifier.wrapContentWidth() else Modifier.fillMaxWidth()"))
        assertTrue("PHONE зона плашки без фиксированной высоты", dcc.contains("if (compact) Modifier else Modifier.height(BANNER_ZONE_HEIGHT_DP.dp)"))
        val screen = src("ui/src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt")
        assertTrue(screen.contains("screenProfile.compact") && screen.contains("compact = screenProfile.compact"))
    }

    @Test fun logoTitleAndSubtitleNeverEllipsizedEvenOnPhonePortrait() {
        val header = src("ui/src/main/java/ru/kartaopasnosti/ui/components/Header.kt")
        val rowStart = header.indexOf("Row(\n        modifier = modifier")
        val titleBlock = header.substring(rowStart, header.indexOf("        if (showRightControls) {", rowStart))
        assertFalse("Заголовок не имеет Ellipsis", titleBlock.contains("TextOverflow.Ellipsis"))
        assertFalse("Заголовок не ограничен maxLines", titleBlock.contains("maxLines"))
        assertTrue(titleBlock.contains("\"ИНФОРМ БЮРО\"") && titleBlock.contains("\"МОНИТОРИНГ РЕГИОНОВ\""))
        assertTrue("phone чип ограничен доступной шириной и wrap по контенту", screenProfileFor(320f, 640f).chipMaxWidthDp == 308f)
    }

    @Test fun phonePortraitLandscapeRotationRecomputesFullScreenOverviewScale() {
        val world = MapBounds(19.64252, 41.18886, 190.33842, 81.85732)
        val state = MapCameraState()
        fun rect(w: Float, h: Float) = ScreenRect(0f, 0f, w, h)
        state.configure(world, 1080f, 2400f, rect(1080f, 2400f), rect(1080f, 2400f))
        val portraitScale = minOf(1080f / world.width.toFloat(), 2400f / world.height.toFloat()) * 0.96f
        assertEquals(portraitScale, state.model!!.overviewScale.toFloat(), 0.001f)
        assertEquals(0f, state.pose!!.logZoom)
        // Имитируем сохранённый неточный pose (например, после жеста/анимации перед поворотом).
        state.applyGesture(androidx.compose.ui.geometry.Offset(540f, 1200f), androidx.compose.ui.geometry.Offset(0f, 1f), 1.01f)
        state.configure(world, 2400f, 1080f, rect(2400f, 1080f), rect(2400f, 1080f))
        val landscapeScale = minOf(2400f / world.width.toFloat(), 1080f / world.height.toFloat()) * 0.96f
        assertEquals("landscape overviewScale = min(W/worldW,H/worldH)*0.96", landscapeScale, state.model!!.overviewScale.toFloat(), 0.001f)
        assertEquals("Поворот сбрасывает старый pose в новый full-screen overview", state.model!!.overview, state.pose)
        // Обратно portrait — также новый расчёт, ни лента, ни статусбар не вычитаются.
        state.configure(world, 1080f, 2400f, rect(1080f, 2400f), rect(1080f, 2400f))
        assertEquals(portraitScale, state.model!!.overviewScale.toFloat(), 0.001f)
        assertEquals(state.model!!.overview, state.pose)
        assertEquals(0f, state.pose!!.logZoom)
    }
}
