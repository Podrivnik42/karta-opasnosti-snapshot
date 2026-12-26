package ru.kartaopasnosti.ui.early

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.kartaopasnosti.data.model.EarlySignal
import ru.kartaopasnosti.data.model.EarlySignalConfidence
import ru.kartaopasnosti.data.model.EarlySignalStatus
import ru.kartaopasnosti.data.model.EarlySignalType
import ru.kartaopasnosti.ui.components.earlyAlertBannerCaption
import ru.kartaopasnosti.ui.components.earlyAlertBannerTitle

class EarlyBannerLayoutTest {
    private fun file(path: String): File =
        listOf(File("../$path"), File(path)).firstOrNull { it.exists() } ?: error("Не найден $path")

    private fun src(path: String) = file(path).readText()

    private val column = src("ui/src/main/java/ru/kartaopasnosti/ui/components/DangerControlColumn.kt")
    private val screen = src("ui/src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt")
    private val banner = src("ui/src/main/java/ru/kartaopasnosti/ui/components/AlertBanner.kt")

    @Test
    fun earlyBannerIsInsideSameFixedColumnBannerZoneAndUsesSharedBannerCard() {
        val zone = column.substring(column.indexOf("// НЕЗАВИСИМАЯ зона плашки"))
        assertTrue("Ранняя плашка живёт в той же зоне, что боевая", zone.contains("EarlyAlertBannerHost("))
        assertTrue("Боевая плашка остаётся в зоне", zone.contains("AlertBannerHost("))
        assertTrue(zone.contains(".height(BANNER_ZONE_HEIGHT_DP.dp)"))
        assertTrue("Ранняя плашка не рисуется в DangerScreen вне колонки", !screen.contains("EarlyAlertBannerHost("))
        assertFalse("Ранний Banner не во всю ширину экрана", screen.substring(screen.indexOf("// Слой 3: лента")).contains("EarlyAlertBannerHost("))

        val earlyContent = banner.substring(banner.indexOf("private fun EarlyAlertBannerContent"), banner.indexOf("private fun AlertBannerContent"))
        val battleContent = banner.substring(banner.indexOf("private fun AlertBannerContent"), banner.indexOf("private fun BannerCard"))
        assertTrue("Ранняя плашка использует тот же BannerCard", earlyContent.contains("BannerCard("))
        assertTrue("Боевая плашка использует тот же BannerCard", battleContent.contains("BannerCard("))
        assertTrue(banner.contains("private fun BannerCard("))
        assertTrue("BannerCard — единственный fillMaxWidth-контейнер плашки", banner.substring(banner.indexOf("private fun BannerCard(")).contains(".fillMaxWidth()"))
    }

    @Test
    fun earlyBannerTitleAndCaptionMarkUnofficialWithoutWarningWord() {
        val signal = EarlySignal(
            id = "s1", regionCode = "RU-BEL", type = EarlySignalType.DRONE, place = "Шебекино",
            sourceIds = listOf("lpr1_Belgorod_alarm"), confirmations = 1,
            confidence = EarlySignalConfidence.WEAK, firstAt = 1_800_000_000_000L,
            lastAt = 1_800_000_000_000L, displayUntil = 1_800_000_900_000L,
            linkUntil = 1_800_010_800_000L, status = EarlySignalStatus.ACTIVE,
        )
        assertEquals("⚡ Шебекино — Белгородская область: БПЛА", earlyAlertBannerTitle(signal))
        assertTrue(earlyAlertBannerCaption(signal).contains("РАННИЙ СИГНАЛ"))
        assertTrue(earlyAlertBannerCaption(signal).contains("НЕПОДТВЕРЖДЕНО"))
    }

    @Test
    fun earlyBannerTimerSourceDoesNotUsePostTimestamps() {
        val controller = src("ui/src/main/java/ru/kartaopasnosti/ui/alerts/EarlyBannerController.kt")
        assertFalse(controller.contains("firstAt"))
        assertFalse(controller.contains("lastAt"))
        assertFalse(controller.contains("displayUntil"))
        assertFalse(controller.contains("activatedAt"))
        assertTrue(controller.contains("BANNER_PLANNED_MILLIS"))
        assertTrue(controller.contains("delay(durationMillis)"))
    }

    @Test
    fun countersStaySeparateAndLegalLineIsUnchanged() {
        assertTrue(screen.contains("activeCount = state.active.size"))
        assertTrue(screen.contains("earlyBannerSignal = if (state.settings.earlySignalsEnabled) state.earlyBannerSignal else null"))
        val chip = src("ui/src/main/java/ru/kartaopasnosti/ui/components/EarlyCounterChip.kt")
        assertTrue(chip.contains("⚡ РАННИХ: \$count"))
        assertTrue(chip.contains("MapChip("))
        val legal = src("ui/src/main/java/ru/kartaopasnosti/ui/components/EarlyLegalText.kt")
        assertTrue(legal.contains("Ранние сигналы — сообщения открытых источников, не являются официальным оповещением"))
        assertTrue(legal.contains("и не заменяют указания экстренных служб. При угрозе — 112."))
        val engine = src("ui/src/main/java/ru/kartaopasnosti/ui/monitoring/MonitoringEngine.kt")
        assertTrue(engine.contains("private val threatBannerController = ThreatBannerController"))
        assertTrue(engine.contains("private val earlyBannerController = EarlyBannerController"))
        assertTrue(engine.contains("val bannerEvent: StateFlow<DangerEvent?> = threatBannerController.event"))
        assertTrue(engine.contains("val earlyBannerEvent: StateFlow<EarlySignal?> = earlyBannerController.event"))
        val vm = src("ui/src/main/java/ru/kartaopasnosti/ui/DangerViewModel.kt")
        assertTrue(vm.contains("val bannerEvent: DangerEvent? = null"))
        assertTrue(vm.contains("val earlyBannerSignal: EarlySignal? = null"))
    }

    @Test
    fun earlyLayerLogsAllRequiredEventsThroughEventLog() {
        val controller = src("ui/src/main/java/ru/kartaopasnosti/ui/alerts/EarlyBannerController.kt")
        assertTrue(controller.contains("banner_show id="))
        assertTrue(controller.contains("banner_hide id="))
        assertTrue(controller.contains("banner_change from="))
        assertTrue(controller.contains("reason=battle_priority"))
        assertTrue(controller.contains("eventLog: EventLog"))
        val engine = src("ui/src/main/java/ru/kartaopasnosti/ui/monitoring/MonitoringEngine.kt")
        assertTrue(engine.contains("earlyBannerController = EarlyBannerController(scope, eventLog = eventLog)"))
        assertTrue(engine.contains("earlyNotificationLog = EarlyNotificationLog(eventLog)"))
        assertTrue(engine.contains("\"получен сигнал id="))
        assertTrue(engine.contains("earlyNotificationLog.sync("))
        assertTrue(engine.contains("earlyBannerController.onNewSignals(result.newlyActive)"))
        val effects = src("ui/src/main/java/ru/kartaopasnosti/ui/alerts/EarlySignalEffects.kt")
        assertTrue(effects.contains("beep_sent id="))
        val notifyLog = src("ui/src/main/java/ru/kartaopasnosti/ui/alerts/EarlyNotificationLog.kt")
        assertTrue(notifyLog.contains("notification_ttl_applied id="))
        assertTrue(notifyLog.contains("notification_ttl_expired id="))
        assertTrue(notifyLog.contains("notification_confirmed id="))
    }
}
