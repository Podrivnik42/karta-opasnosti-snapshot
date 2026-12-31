package ru.kartaopasnosti.ui.tz5

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Статические контракты интеграции чипов ТЗ-5; поведение считается моделью Tz5ReportsTest. */
class Tz5UiIntegrationTest {
    private fun source(path: String): String =
        listOf(File("../$path"), File(path)).first { it.exists() }.readText()

    private val screen = source("ui/src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt")
    private val chips = source("ui/src/main/java/ru/kartaopasnosti/ui/tz5/Tz5Chips.kt")
    private val screens = source("ui/src/main/java/ru/kartaopasnosti/ui/tz5/Tz5Screens.kt")

    @Test
    fun chipsAreImmediatelyRightOfBrandedChipAndTapOpensIndependentContext() {
        assertTrue(screen.contains("Tz5HomeChips("))
        assertTrue(screen.contains("start = (screenProfile.chipWidthDp + 4f).dp"))
        assertTrue(screen.contains("onThreatsClick = { tz5Detail = \"threats\" }"))
        assertTrue(screen.contains("onStrikesClick = { tz5Detail = \"strikes\" }"))
        assertTrue(screen.indexOf("Tz5HomeChips(") < screen.indexOf("MapTopRightControls("))
        assertTrue(chips.contains("clickable(role = Role.Button, onClick = onClick)"))
        assertTrue(chips.contains("contentDescription = title"))
        assertTrue(chips.contains("fontWeight = FontWeight.ExtraBold"))
        // W6/W7: в верхнем ряду ширина прежняя (84/116 dp), в телефонной
        // колонке она переопределяется эталонной шириной верхней строки.
        assertTrue(chips.contains("val boxWidth = columnWidth ?: if (compact) 84.dp else 116.dp"))
        assertTrue(chips.contains("fun Tz5HomeChipsColumn("))
    }

    @Test
    fun chipTitlesComeFromSharedLexiconWithExactFallback() {
        assertTrue(screen.contains("tz5Lexicon?.title(\"chip_threats\")"))
        assertTrue(screen.contains("tz5Lexicon?.title(\"chip_strikes\")"))
        assertTrue(screen.contains("\"УНИЧТОЖЕННЫЕ УГРОЗЫ\""))
        assertTrue(screen.contains("\"УДАРЫ ПО ПРОТИВНИКУ\""))
    }

    @Test
    fun twoFullScreensAreSeparateAndCloseByBack() {
        assertTrue(screen.contains("if (detail == \"strikes\")"))
        assertTrue(screen.contains("Tz5StrikesScreen("))
        assertTrue(screen.contains("Tz5ThreatsScreen("))
        assertTrue(screen.contains("onBack = { tz5Detail = null }"))
        assertTrue(screens.contains("fun Tz5ThreatsScreen("))
        assertTrue(screens.contains("fun Tz5StrikesScreen("))
        assertTrue(screens.contains("BackHandler(onBack = onBack)"))
        val threats = screens.substring(screens.indexOf("fun Tz5ThreatsScreen("), screens.indexOf("fun Tz5StrikesScreen("))
        val strikes = screens.substring(screens.indexOf("fun Tz5StrikesScreen("), screens.indexOf("private fun Tz5ScreenFrame("))
        assertFalse("Экран обороны не рисует цели/удары", threats.contains("Tz5StrikesScreen") || threats.contains("enemyContext"))
        assertFalse("Экран ударов не смешивается с обороной", strikes.contains("Tz5ThreatsScreen") || strikes.contains("daily") || strikes.contains("horizon"))
    }

    @Test
    fun defenseScreenUsesLexiconAndKeepsSlicesEwRegionsAndHorizonsSeparate() {
        assertTrue(screens.contains("listOf(\"night\", \"day\", \"day_total\")"))
        assertTrue(screens.contains("lex.sliceHeading(slice)"))
        assertTrue(screens.contains("lex.airDefenseDestroyed(report.slice, item.count, item.targetType)"))
        assertTrue(screens.contains("lex.airDefenseSuppressed(report.slice, item.count, item.targetType)"))
        assertTrue(screens.contains("tz5RegionalBlocks(report, centers, lex)"))
        assertTrue(screens.contains("lex.render(\"without_regional\", \"count\" to block.withoutRegionalAttribution)"))
        assertTrue(screens.contains("tz5HorizonLines(horizon, lex)"))
        assertTrue(screens.contains("lex.note(\"accumulated_from\")"))
        assertTrue(screens.contains("lex.note(\"section_since\")"))
        assertTrue(screens.contains("lex.note(\"no_cumulative\")"))
        assertTrue(screens.contains("lex.sourceCaption(report.source)"))
    }

    @Test
    fun strikesScreenRendersAllRequestedSectionsFromDataWithHonestEmptyStates() {
        assertTrue(screens.contains("lex.note(\"section_scale\")"))
        assertTrue(screens.contains("lex.render(\"scale_value\", \"count\" to ctx.scaleDistricts)"))
        assertTrue(screens.contains("lex.note(\"no_scale\")"))
        assertTrue(screens.contains("lex.note(\"section_cumulative_losses\")"))
        assertTrue(screens.contains("lex.note(\"no_cumulative_losses\")"))
        assertTrue(screens.contains("lex.note(\"section_group_losses\")"))
        assertTrue(screens.contains("lex.note(\"no_group_losses\")"))
        assertTrue(screens.contains("lex.note(\"section_liberated\")"))
        assertTrue(screens.contains("ctx.liberatedSettlements"))
        assertTrue(screens.contains("val enemy = data.enemy.sortedByDescending { it.publishedAt }"))
        assertTrue(screens.contains("for (report in enemy)"))
        assertTrue(screens.contains("for (target in report.targets)"))
        assertTrue(screens.contains("lex.categoryLabel(target.category)"))
        assertTrue(screens.contains("target.description"))
        assertTrue(screens.contains("target.geography"))
        assertTrue(screens.contains("lex.note(\"targets_list_only\")"))
        assertTrue(screens.contains("lex.note(\"coordinates_absent\")"))
        assertTrue(screens.contains("lex.render(\"source_line\""))
    }

    @Test
    fun targetsNeverCreateMapOverlayAndCoordinatesAreNotConsumed() {
        assertFalse(screens.contains("DangerMapCanvas"))
        assertFalse(screens.contains("drawCircle"))
        assertFalse(screens.contains("coordinatesPresent"))
        assertFalse(screens.contains("lat ="))
        assertFalse(screens.contains("lon ="))
        assertFalse(screens.contains("MapFocusTarget"))
        assertFalse(screens.contains("CityCard"))
    }

    @Test
    fun idleChipDoesNotPollAndSnapshotIsReadOnlyOnDemandFromBundledResource() {
        // ТЗ-6 + R4: LaunchedEffect/delay относятся к метео (видимый чип) и к
        // РХБ-слою 1 (прямой запрос ФИАЦ при открытом РХБ-чипе), не к ТЗ-5.
        val tz5Lines = screen.lines().filter {
            it.contains("tz5", ignoreCase = true) && !it.contains("weather", ignoreCase = true) &&
                !it.contains("chipRegionCode") && !it.contains("radiation", ignoreCase = true) &&
                !it.contains("isDemoSource") && !it.contains("rhb", ignoreCase = true)
        }
        assertFalse(tz5Lines.any { it.contains("LaunchedEffect") || it.contains("delay(") || it.contains("while (") })
        assertTrue(screen.contains("if (tz5Detail != null) runCatching { Tz5Repository.loadBundled() }.getOrNull() else null"))
        val repo = source("ui/src/main/java/ru/kartaopasnosti/ui/tz5/Tz5Reports.kt")
        assertTrue(repo.contains("@Volatile"))
        assertTrue(repo.contains("cached ?: synchronized(this)"))
        assertTrue(repo.contains("getResourceAsStream(name)"))
        assertFalse("Никаких HTTP-вызовов в UI ТЗ-5", screens.contains("http://") || screens.contains("HttpURLConnection") || screens.contains("OkHttp"))
        assertFalse("Ресурс только читается", repo.contains("writeText") || repo.contains("FileOutputStream"))
    }

    @Test
    fun noOwnerExampleNumbersAreHardcodedIntoProductionScreens() {
        assertFalse(screens.contains("335"))
        assertFalse(screens.contains("143"))
        assertFalse(chips.contains("335") || chips.contains("143"))
        assertFalse(screen.contains("335") || screen.contains("143"))
    }
}
