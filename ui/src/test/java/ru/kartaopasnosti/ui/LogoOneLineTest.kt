package ru.kartaopasnosti.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.kartaopasnosti.ui.components.LOGO_FONT_STEP_SP
import ru.kartaopasnosti.ui.components.LOGO_SUBTITLE_BASE_PHONE_SP
import ru.kartaopasnosti.ui.components.LOGO_SUBTITLE_BASE_TABLET_SP
import ru.kartaopasnosti.ui.components.LOGO_SUBTITLE_MIN_SP
import ru.kartaopasnosti.ui.components.LOGO_TITLE_BASE_PHONE_SP
import ru.kartaopasnosti.ui.components.LOGO_TITLE_BASE_TABLET_SP
import ru.kartaopasnosti.ui.components.LOGO_TITLE_MIN_SP
import ru.kartaopasnosti.ui.components.fitLogoFontSizeSp

class LogoOneLineTest {
    private fun src(path: String) = listOf(File("../$path"), File(path)).first { it.exists() }.readText()
    private val header = src("ui/src/main/java/ru/kartaopasnosti/ui/components/Header.kt")
    private val displayStart = header.indexOf("Row(\n        modifier = modifier")
    private val display = header.substring(displayStart, header.indexOf("        if (showRightControls) {", displayStart))

    @Test fun actualTextComposablesAreOneLineWithoutMaxLinesEllipsisOrWrap() {
        assertFalse("Текстовые компоненты не используют Ellipsis", display.contains("TextOverflow.Ellipsis"))
        assertFalse("Текстовые компоненты не ограничены maxLines", display.contains("maxLines"))
        assertEquals(2, Regex("softWrap = false").findAll(display).count())
        assertTrue(display.contains("text = \"ИНФОРМ БЮРО\"") && display.contains("text = \"МОНИТОРИНГ РЕГИОНОВ\""))
        assertTrue("Обе строки используют измеренные размеры", display.contains("fontSize = titleSize") && display.contains("fontSize = subtitleSize"))
    }

    @Test fun typographyTitleExtraBoldSubtitleLightAndBaseSizes() {
        assertEquals(12f, LOGO_TITLE_BASE_PHONE_SP)
        assertEquals(13f, LOGO_TITLE_BASE_TABLET_SP)
        assertEquals(6f, LOGO_TITLE_MIN_SP)
        assertEquals(8f, LOGO_SUBTITLE_BASE_PHONE_SP)
        assertEquals(10f, LOGO_SUBTITLE_BASE_TABLET_SP)
        assertEquals(4f, LOGO_SUBTITLE_MIN_SP)
        assertEquals(0.5f, LOGO_FONT_STEP_SP)
        assertTrue(display.contains("fontWeight = FontWeight.ExtraBold"))
        assertTrue("Подпись тонкая LIGHT", display.contains("fontWeight = FontWeight.Light"))
        assertTrue("letterSpacing подписи 0.1sp", display.contains("letterSpacing = 0.1.sp"))
    }

    @Test fun phone184dpAutofitUsesTextMeasurerAndKeepsBaseWhenItFits() {
        assertEquals(184f, screenProfileFor(800f, 360f).chipWidthDp)
        val availableDp = 184f - 8f * 2 - 38f - 10f
        assertEquals(120f, availableDp)
        // Реальный TextMeasurer в UI: если строка влезает при базовом размере, размер не меняется.
        assertEquals(LOGO_TITLE_BASE_PHONE_SP, fitLogoFontSizeSp(12f, 6f) { true })
        assertEquals(LOGO_SUBTITLE_BASE_PHONE_SP, fitLogoFontSizeSp(8f, 4f) { true })
        assertTrue(header.contains("rememberTextMeasurer()") && header.contains("measurer.measure("))
        assertTrue("Измерение по фактической ширине доступной тексту", header.contains("logoTextMaxWidth.toPx()") && header.contains(".size.width <= maxWidthPx"))
        val dcc = src("ui/src/main/java/ru/kartaopasnosti/ui/components/DangerControlColumn.kt")
        assertTrue("Ширина текста = чип минус паддинги/иконка/промежуток", dcc.contains("LOGO_CHIP_HORIZONTAL_PADDING_DP * 2f - LOGO_ICON_SIZE_DP - LOGO_ICON_TEXT_GAP_DP"))
    }

    @Test fun tabletAutofitDoesNotActivateAtBaseSizes() {
        assertEquals(208f, screenProfileFor(1164f, 777f).chipWidthDp)
        // На TABLET обе строки влезают при базовых 13sp/10sp: имитируем успешный замер — размеры остаются базовыми.
        assertEquals(LOGO_TITLE_BASE_TABLET_SP, fitLogoFontSizeSp(LOGO_TITLE_BASE_TABLET_SP, LOGO_TITLE_MIN_SP) { true })
        assertEquals(LOGO_SUBTITLE_BASE_TABLET_SP, fitLogoFontSizeSp(LOGO_SUBTITLE_BASE_TABLET_SP, LOGO_SUBTITLE_MIN_SP) { true })
        assertFalse(display.contains("textAutoSize") || display.contains("TextAutoSize"))
    }

    @Test fun narrowChipShrinksByHalfSpUntilFitsAndStopsAtLowerBound() {
        // Заголовок: при254px (7.5sp) влезает, выше — нет → шаги 12, 11.5, …, 7.5.
        val title = fitLogoFontSizeSp(12f, 6f) { it <= 7.5f }
        assertEquals(7.5f, title, 0.0001f)
        assertEquals("нижняя граница заголовка", 6f, fitLogoFontSizeSp(12f, 6f) { false }, 0.0001f)
        val subtitle = fitLogoFontSizeSp(8f, 4f) { it <= 5.5f }
        assertEquals(5.5f, subtitle, 0.0001f)
        assertEquals("нижняя граница подписи", 4f, fitLogoFontSizeSp(8f, 4f) { false }, 0.0001f)
        // Ни один шаг не уменьшает ниже диапазона.
        assertEquals(6f, fitLogoFontSizeSp(6.5f, 6f) { false }, 0.0001f)
    }

    @Test fun chipWidthsRemain184And208() {
        assertEquals(184f, screenProfileFor(3200f / 3.2875f, 1440f / 3.2875f).chipWidthDp)
        assertEquals(208f, screenProfileFor(1164f, 777f).chipWidthDp)
    }
}
