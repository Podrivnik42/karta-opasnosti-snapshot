package ru.kartaopasnosti.ui.early

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Проверка UI слоя 2 после FIX-BANNER-EARLY-2: панель удалена, остались плашка/лента/счётчик. */
class EarlySignalUiAuditTest {
    private fun projectFile(relative: String): File =
        listOf(File("../$relative"), File(relative)).firstOrNull { it.exists() }
            ?: error("Не найден $relative")

    private fun source(relative: String) = projectFile(relative).readText()

    private fun fileExists(relative: String): Boolean =
        listOf(File("../$relative"), File(relative)).any { it.exists() }

    @Test
    fun settingsExposeLayer2SwitchSoundSourcesNewCounterSemanticsAndLegalLine() {
        val settings = source("ui/src/main/java/ru/kartaopasnosti/ui/settings/SettingsSheet.kt")
        val section = source("ui/src/main/java/ru/kartaopasnosti/ui/settings/EarlySignalSettings.kt")
        assertTrue(settings.contains("EarlySignalSettingsSection("))
        assertTrue(settings.contains("EarlySourcesDialog("))
        assertTrue(section.contains("Источники оповещений"))
        assertTrue(section.contains("Только официальные (по умолчанию) / Официальные + ранние"))
        assertTrue(section.contains("Звук ранних сигналов"))
        assertTrue(section.contains("Ранние сигналы — источники"))
        assertTrue(section.contains("EARLY_LEGAL_LINE"))
        assertTrue(section.contains("early_sources.json"))
        assertTrue(section.contains("Получено: "))
        assertTrue(section.contains(" · В окне 15 мин: "))
        assertTrue(section.contains("earlySignalsIn15MinWindowCount("))
        assertFalse("Старая неоднозначная строка «отображается» удалена", section.contains("отображается:"))
        val legal = source("ui/src/main/java/ru/kartaopasnosti/ui/components/EarlyLegalText.kt")
        assertTrue(legal.contains("Ранние сигналы — сообщения открытых источников, не являются официальным оповещением"))
        assertTrue(legal.contains("и не заменяют указания экстренных служб. При угрозе — 112."))
        val legalSheet = source("ui/src/main/java/ru/kartaopasnosti/ui/settings/LegalInfoBottomSheet.kt")
        assertTrue(legalSheet.contains("Ранние сигналы — сообщения открытых источников, не являются официальным оповещением"))
    }

    @Test
    fun persistentEarlyPanelIsGoneFromMapButCompactCounterAndFeedNotificationsRemain() {
        assertFalse("EarlySignalPanel.kt удалён", fileExists("ui/src/main/java/ru/kartaopasnosti/ui/components/EarlySignalPanel.kt"))
        val screen = source("ui/src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt")
        assertFalse(screen.contains("EarlySignalPanel("))
        assertFalse(screen.contains("EarlySignalCardDialog("))
        assertFalse("Ранние точки/карточка больше не рендерятся на карте", screen.contains("earlyMarkers = earlyMarkers"))
        assertFalse(screen.contains("onEarlyMarkerClick ="))
        assertTrue(screen.contains("earlyNotifications = filteredFeedEarly"))
        assertTrue(screen.contains("val filteredFeedEarly = if (feedCityFilter == null)"))
        assertTrue(screen.contains("earlyCount = earlyNotifications.size"))
        assertTrue(screen.contains("earlyEnabled = state.settings.earlySignalsEnabled"))
        assertTrue(screen.contains("earlyBannerSignal = if (state.settings.earlySignalsEnabled) state.earlyBannerSignal else null"))

        val feedSource = source("ui/src/main/java/ru/kartaopasnosti/ui/components/EventFeed.kt")
        assertTrue(feedSource.contains("EarlyCounterChip("))
        assertTrue(feedSource.contains("earlyCounterShouldShow(earlyEnabled, earlyCount)"))
        val column = source("ui/src/main/java/ru/kartaopasnosti/ui/components/DangerControlColumn.kt")
        assertFalse("Д-9: ранний чип перенесён в бар ленты", column.contains("EarlyCounterChip("))
        val mapControls = source("ui/src/main/java/ru/kartaopasnosti/ui/components/MapControls.kt")
        assertTrue("Общий MapChip для счётчика угроз и РАННИХ", mapControls.contains("internal fun MapChip("))
        val statusChipStart = mapControls.indexOf("fun MapStatusChip(")
        assertTrue(mapControls.substring(statusChipStart).contains("MapChip("))
        assertTrue(
            "Д-9: в баре ленты порядок Активных → Ранних → Подтверждённых",
            feedSource.indexOf("MapStatusChip(") < feedSource.indexOf("EarlyCounterChip(") &&
                feedSource.indexOf("EarlyCounterChip(") < feedSource.indexOf("ConfirmedEarlyCounterChip("),
        )
        val chip = source("ui/src/main/java/ru/kartaopasnosti/ui/components/EarlyCounterChip.kt")
        assertTrue(chip.contains("⚡ РАННИХ: \$count"))
        assertTrue(chip.contains("MapChip("))
        assertTrue(chip.contains("val accent = earlyWarningVisualStyle().accent"))
        assertTrue(chip.contains("dotColor = accent"))
        assertTrue(chip.contains("borderColor = accent.copy(alpha = 0.55f)"))
        assertTrue(chip.contains("FontWeight.SemiBold"))
        assertTrue(chip.contains("fontSize = if (compact) 9.sp else 11.sp"))
        assertTrue(chip.contains("lineHeight = if (compact) 12.sp else 14.sp"))
        assertFalse("В компактном счётчике нет юрстроки/списка", chip.contains("EARLY_LEGAL_LINE") || chip.contains("ранние сигналы —"))

        val feed = source("ui/src/main/java/ru/kartaopasnosti/ui/components/EventFeed.kt")
        assertTrue(feed.contains("earlyNotifications: List<EarlySignal> = emptyList()"))
        assertTrue(feed.contains("EarlyNotificationRow("))
        assertTrue(feed.contains("⚡ РАННИЕ УВЕДОМЛЕНИЯ · 15 МИН"))
        assertTrue(feed.contains("НЕПОДТВЕРЖДЕНО"))
        assertTrue(feed.contains("signal.notificationBadge"))
        assertFalse("Юрстрока в ленту не добавлена: разворачивания нет", feed.contains("EARLY_LEGAL_LINE"))
        val earlyRow = feed.substring(
            feed.indexOf("private fun EarlyNotificationRow"),
            feed.indexOf("/**", feed.indexOf("private fun EarlyNotificationRow") + 10),
        )
        assertTrue("Ранняя строка использует боевой EventMotionBand", earlyRow.contains("EventMotionBand("))
        assertTrue("Ранняя строка использует боевой DangerTypeIcon", earlyRow.contains("DangerTypeIcon("))
        assertTrue(earlyRow.contains("earlyMotionEventId(signal.id)"))
        assertTrue(earlyRow.contains("earlySignalAccent(signal)"))
        assertTrue(earlyRow.contains("earlySignalBattleDangerType(signal)"))
        val battleRow = feed.substring(feed.indexOf("private fun EventRow"))
        assertTrue(battleRow.contains("EventMotionBand("))
        assertTrue(battleRow.contains("DangerTypeIcon("))

        val canvas = source("ui/src/main/java/ru/kartaopasnosti/ui/map/DangerMapCanvas.kt")
        assertFalse("Ранние точки удалены с карты", canvas.contains("earlyMarkers"))
        assertFalse(canvas.contains("EarlyMapMarker"))
        assertFalse(canvas.contains("onEarlyMarkerClick"))
        assertTrue(canvas.contains("earlyRegionCodes: List<String> = emptyList()"))
        assertTrue(canvas.contains("earlyWarningStyle = remember { earlyWarningVisualStyle() }"))
        // 2Б-27: early/active — только offscreen Bitmap, в кадре drawImage.
        assertTrue(canvas.contains("layer.earlyOverlay?.let"))
        assertTrue(canvas.contains("layer.activeOverlay?.let"))
        assertTrue(canvas.indexOf("layer.earlyOverlay?.let") < canvas.indexOf("layer.activeOverlay?.let"))
        assertFalse("На карте нет ранних силуэтов/траекторий", canvas.contains("earlyFlightSignals"))
        assertFalse("На карте нет FeedMotion-слоя", canvas.contains("feedMotionSpec(") || canvas.contains("feedTrailPoints("))
        assertFalse(canvas.contains("feedHorizontalProgress(") || canvas.contains("feedVerticalOffset(") || canvas.contains("feedSlopeDegrees("))
        assertFalse("На карте нет EventMotionBand", canvas.contains("EventMotionBand"))
        assertFalse(canvas.contains("flightClock"))
        assertTrue(screen.contains("earlyRegionCodes = earlyYellowRegionCodes"))
        assertFalse(screen.contains("earlyFlightSignals"))
        assertTrue(screen.contains("earlyConfirmedRegionCodes"))
        val stats = source("ui/src/main/java/ru/kartaopasnosti/ui/statistics/StatisticsScreen.kt")
        assertTrue(stats.contains("РАННИЙ СЛОЙ · КАЧЕСТВО ПУЛА"))
        assertTrue(stats.contains("24 ч:"))
        assertTrue(stats.contains("48 ч:"))
        val engine = source("ui/src/main/java/ru/kartaopasnosti/ui/monitoring/MonitoringEngine.kt")
        assertTrue(engine.contains("EarlySignalEffects"))
        assertTrue(engine.contains("handleEarlyUpdate"))
        assertTrue(engine.contains("R-SIGNAL"))
    }
}
