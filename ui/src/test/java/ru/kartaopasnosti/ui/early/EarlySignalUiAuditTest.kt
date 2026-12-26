package ru.kartaopasnosti.ui.early

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/** Проверка проводки UI слоя 2 в APK v0.10.29 (исходники, без Compose-рантайма). */
class EarlySignalUiAuditTest {
    private fun projectFile(relative: String): File =
        listOf(File("../$relative"), File(relative)).firstOrNull { it.exists() }
            ?: error("Не найден $relative")

    private fun source(relative: String) = projectFile(relative).readText()

    @Test
    fun settingsExposeLayer2SwitchSoundSourcesAndLegalLine() {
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
        val legal = source("ui/src/main/java/ru/kartaopasnosti/ui/settings/LegalInfoBottomSheet.kt")
        assertTrue(legal.contains("Ранние сигналы — сообщения открытых источников, не являются официальным оповещением"))
        assertTrue(legal.contains("и не заменяют указания экстренных служб. При угрозе — 112."))
    }

    @Test
    fun separateEarlyPanelCardMapDotsStatsAndLinkBadgeAreWired() {
        val panel = source("ui/src/main/java/ru/kartaopasnosti/ui/components/EarlySignalPanel.kt")
        assertTrue(panel.contains("⚡ РАННИЙ · "))
        assertTrue(panel.contains("НЕПОДТВЕРЖДЕНО"))
        assertTrue(panel.contains("РАННИХ: "))
        assertTrue(panel.contains("EarlySignalCardDialog"))
        assertTrue(panel.contains("Источники: "))
        assertTrue(panel.contains("подтверждений: "))
        assertTrue(panel.contains("окно связки 3 ч"))
        val screen = source("ui/src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt")
        assertTrue(screen.contains("EarlySignalPanel("))
        assertTrue(screen.contains("earlyMarkers = earlyMarkers"))
        assertTrue(screen.contains("EarlySignalCardDialog("))
        val canvas = source("ui/src/main/java/ru/kartaopasnosti/ui/map/DangerMapCanvas.kt")
        assertTrue(canvas.contains("earlyMarkers"))
        assertTrue(canvas.contains("onEarlyMarkerClick"))
        val feed = source("ui/src/main/java/ru/kartaopasnosti/ui/components/EventFeed.kt")
        assertTrue(feed.contains("подтверждено через \$earlyLinkMinutes мин после раннего сигнала"))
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
