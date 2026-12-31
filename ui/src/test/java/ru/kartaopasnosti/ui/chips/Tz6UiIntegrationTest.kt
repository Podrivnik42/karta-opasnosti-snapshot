package ru.kartaopasnosti.ui.chips

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** ТЗ-6: статические контракты чипов МЕТЕОДАННЫЕ + РХБ ОБСТАНОВКА и процессов во всех чипах. */
class Tz6UiIntegrationTest {
    private fun source(path: String): String =
        listOf(File("../$path"), File(path)).first { it.exists() }.readText()

    private val screen = source("ui/src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt")
    private val chips = source("ui/src/main/java/ru/kartaopasnosti/ui/tz5/Tz5Chips.kt")
    private val tz5Screens = source("ui/src/main/java/ru/kartaopasnosti/ui/tz5/Tz5Screens.kt")
    private val tz6Screens = source("ui/src/main/java/ru/kartaopasnosti/ui/chips/Tz6Screens.kt")
    private val frame = source("ui/src/main/java/ru/kartaopasnosti/ui/chips/ChipScreenFrame.kt")
    private val core = source("ui/src/main/java/ru/kartaopasnosti/ui/chips/ChipCore.kt")
    private val weather = source("ui/src/main/java/ru/kartaopasnosti/ui/chips/WeatherRepository.kt")
    private val export = source("ui/src/main/java/ru/kartaopasnosti/ui/chips/ChipExport.kt")

    @Test
    fun fourChipsCollapsedOnlyTitlesWeatherAndRhbOpenOwnScreens() {
        assertTrue(chips.contains("weatherTitle: String = \"МЕТЕОДАННЫЕ\""))
        assertTrue(chips.contains("rhbTitle: String = \"РХБ ОБСТАНОВКА\""))
        assertTrue(chips.contains("onWeatherClick: () -> Unit"))
        assertTrue(chips.contains("onRhbClick: () -> Unit"))
        assertTrue(screen.contains("\"МЕТЕОДАННЫЕ\""))
        assertTrue(screen.contains("\"РХБ ОБСТАНОВКА\""))
        assertTrue(screen.contains("onWeatherClick = { tz5Detail = \"weather\" }"))
        assertTrue(screen.contains("onRhbClick = { tz5Detail = \"rhb\" }"))
        assertTrue(screen.contains("showRhb = RHB_CHIP_VISIBLE_WHEN_EMPTY"))
        assertTrue(screen.contains("WeatherScreen("))
        assertTrue(screen.contains("RhbScreen("))
        // Свёрнутый чип — только название (никаких данных/температуры в чипе).
        assertTrue(chips.contains("Tz5HomeChip(weatherTitle, compact, onWeatherClick)"))
        assertTrue(chips.contains("Tz5HomeChip(rhbTitle, compact, onRhbClick)"))
    }

    @Test
    fun rhbVisibilityEmptyAndTtsContract() {
        assertTrue(core.contains("const val RHB_CHIP_VISIBLE_WHEN_EMPTY = true"))
        assertTrue(core.contains("const val RHB_TTS_ENABLED = false"))
        assertTrue(core.contains("const val RHB_EMPTY_TEXT = \"нет данных по сводке за период\""))
        assertTrue(tz6Screens.contains("RHB_EMPTY_TEXT"))
        assertTrue(tz6Screens.contains("\"РХБ ОБСТАНОВКА\""))
        // РХБ-экран не вызывает синтез речи.
        assertFalse(tz6Screens.contains("TextToSpeech"))
        assertFalse(tz6Screens.contains("speak("))
        assertFalse(tz6Screens.contains("announce"))
    }

    @Test
    fun weatherIsDirectOpenMeteoWith15MinCacheVisibleOnlyAndAttribution() {
        assertTrue(weather.contains("https://api.open-meteo.com/v1/forecast?latitude="))
        assertTrue(weather.contains("wind_speed_unit=ms"))
        assertTrue(weather.contains("timezone=auto"))
        assertTrue(core.contains("const val WEATHER_REFRESH_MILLIS = 15 * 60 * 1000L"))
        assertTrue(weather.contains("now - existing.fetchedAtMillis < WEATHER_REFRESH_MILLIS"))
        assertTrue(core.contains("const val OPEN_METEO_ATTRIBUTION = \"Погодные данные: Open-Meteo.com\""))
        assertTrue(tz6Screens.contains("OPEN_METEO_ATTRIBUTION"))
        assertTrue(tz6Screens.contains("uriHandler.openUri(OPEN_METEO_URL)"))
        // Автозапрос только при открытом чипе и RESUMED-жизненном цикле; в фоне таймера нет.
        assertTrue(screen.contains("if (tz5Detail != \"weather\") return@LaunchedEffect"))
        assertTrue(screen.contains("weatherLifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED)"))
        assertTrue(screen.contains("delay(60_000L)"))
    }

    @Test
    fun allChipsHaveRefreshIconAndExportAtBottom() {
        assertTrue(frame.contains("↻"))
        assertTrue(frame.contains("contentDescription = \"Обновить\""))
        assertTrue(frame.contains("refresh.text()"))
        assertTrue(frame.contains("ВЫГРУЗИТЬ СТАТИСТИКУ"))
        assertTrue(frame.contains("ChipExports.share(context, exportTitle, exportText)"))
        assertTrue(core.contains("refreshing -> \"обновляется\""))
        assertTrue(core.contains("\"обновлено \""))
        // ТЗ-5-экраны получили те же значки/выгрузку и общий каркас.
        assertTrue(tz5Screens.contains("ChipScreenFrame("))
        assertTrue(tz5Screens.contains("refresh: ChipRefreshUi = ChipRefreshUi()"))
        assertTrue(tz5Screens.contains("onRefresh: () -> Unit = {}"))
        assertTrue(tz5Screens.contains("exportText: String? = null"))
        assertTrue(tz5Screens.contains("sliceText: String? = null"))
        // В DangerScreen у всех четырёх чипов передан refresh/export/срез.
        assertTrue(screen.contains("onRefresh = onSnapshotChipRefresh"))
        assertTrue(screen.contains("ChipExports.strikes(chipTz5Data, chipSlice, chipRegionCode)"))
        assertTrue(screen.contains("ChipExports.defense(chipTz5Data, chipSlice, chipRegionCode)"))
        assertTrue(screen.contains("sliceText = chipSlice.stateLabel"))
        assertTrue(export.contains("Системный шеринг") || export.contains("ACTION_SEND"))
        assertTrue(export.contains("Intent.ACTION_SEND"))
    }

    @Test
    fun slicesComeFromSnapshotWithAstronomicalRegionTime() {
        assertTrue(core.contains("const val CHIP_SLICE_SCHEDULE = \"06:00/18:00\""))
        assertTrue(core.contains("fun astronomicalSliceAt(nowMillis: Long, regionCode: String?): ChipSlice"))
        assertTrue(core.contains("atTime(6, 0)"))
        assertTrue(core.contains("atTime(18, 0)"))
        assertTrue(core.contains("по состоянию на"))
        assertTrue(core.contains("slicesByRegion"))
        assertTrue(screen.contains("chipSnapshot.sliceFor(chipRegionCode, chipNow)"))
        // Кнопка обновления пересчитывает из последнего снапшота, без сети.
        assertTrue(screen.contains("onRefreshChips()"))
        assertTrue(screen.contains("onRefreshChips = viewModel::refreshChipsFromSnapshot"))
    }

    @Test
    fun demoFixturesOnlyInDemoModeAndRemoteUsesSnapshot() {
        assertTrue(screen.contains("val isDemoSource = state.settings.sourceMode == DataSourceMode.DEMO"))
        assertTrue(screen.contains("val chipSnapshot: ChipSnapshotData = if (isDemoSource) chipDemo else state.chips"))
        assertTrue(core.contains("const val RESOURCE = \"tz6_demo_chips.json\""))
        // DEMO-фикстура не читается в REMOTE: ветка выбора явная.
        assertTrue(screen.contains("if (isDemoSource) chipDemo else state.chips"))
    }
}
