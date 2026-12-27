package ru.kartaopasnosti.ui.monitoring

import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class MonitoringDiagnosticsFormattingTest {
    @Test
    fun timeIsFormattedInDeviceLocalZoneWithLocaleLabel() {
        val epoch = Instant.parse("2026-12-24T16:37:00Z").toEpochMilli()
        val novosibirsk = ZoneId.of("Asia/Novosibirsk")
        val russian = Locale.forLanguageTag("ru-RU")
        assertEquals("23:37 НСК", formatLocalTime(epoch, zone = novosibirsk, locale = russian))
        assertEquals("24.12 23:37 НСК", formatLocalTime(epoch, pattern = "dd.MM HH:mm z", zone = novosibirsk, locale = russian))
        assertEquals("19:37 МСК", formatLocalTime(epoch, zone = ZoneId.of("Europe/Moscow"), locale = russian))
        assertEquals("—", formatLocalTime(null))
    }

    @Test
    fun statusTextsMatchDiagnosticsRequirement() {
        assertEquals(
            "Сервис активен",
            monitoringStatusText(MonitoringDiagnostics(serviceState = MonitoringServiceState.ACTIVE)),
        )
        assertEquals(
            "Сервис остановлен",
            monitoringStatusText(MonitoringDiagnostics(serviceState = MonitoringServiceState.STOPPED)),
        )
        assertEquals(
            "Падает: SecurityException: нет разрешения",
            monitoringStatusText(
                MonitoringDiagnostics(
                    serviceState = MonitoringServiceState.FAILED,
                    failureReason = "SecurityException: нет разрешения",
                ),
            ),
        )
    }

    @Test
    fun serviceFailureKeepsExceptionTypeAndReason() {
        assertEquals(
            "IllegalStateException: boom",
            describeServiceFailure(IllegalStateException("boom")),
        )
        assertEquals(
            "SecurityException: без описания",
            describeServiceFailure(SecurityException()),
        )
    }

    @Test
    fun monitoringCardDistinguishesDisabledSuspendedAndWorkingStates() {
        val active = MonitoringDiagnostics(serviceState = MonitoringServiceState.ACTIVE)
        val stopped = MonitoringDiagnostics(serviceState = MonitoringServiceState.STOPPED)
        assertEquals(MonitoringCardState.BACKGROUND_DISABLED, monitoringCardState(false, active))
        assertEquals("Фоновый режим выключен в настройках приложения", monitoringCardStatusText(MonitoringCardState.BACKGROUND_DISABLED))
        assertEquals("Данные обновляются при открытии приложения", monitoringCardHintText(MonitoringCardState.BACKGROUND_DISABLED))

        assertEquals(MonitoringCardState.SUSPENDED_BY_SYSTEM, monitoringCardState(true, stopped))
        assertEquals("Фоновый сервис приостановлен системой", monitoringCardStatusText(MonitoringCardState.SUSPENDED_BY_SYSTEM))
        assertEquals("Проверьте настройки батареи и автозапуск", monitoringCardHintText(MonitoringCardState.SUSPENDED_BY_SYSTEM))

        assertEquals(MonitoringCardState.WORKING, monitoringCardState(true, active))
        assertEquals("Работает", monitoringCardStatusText(MonitoringCardState.WORKING))
        assertEquals(null, monitoringCardHintText(MonitoringCardState.WORKING))
    }

    @Test
    fun emptyLastErrorIsNotTreatedAsWorkingAndServiceDeathIsSuspended() {
        val stoppedNoError = MonitoringDiagnostics(
            serviceState = MonitoringServiceState.STOPPED,
            lastErrorMessage = null,
            lastErrorAt = null,
        )
        assertEquals(MonitoringCardState.SUSPENDED_BY_SYSTEM, monitoringCardState(true, stoppedNoError))
        val diedAfterStart = stoppedNoError.copy(serviceState = MonitoringServiceState.STOPPED)
        assertEquals(MonitoringCardState.SUSPENDED_BY_SYSTEM, monitoringCardState(true, diedAfterStart))
        assertEquals(MonitoringCardState.BACKGROUND_DISABLED, monitoringCardState(false, MonitoringDiagnostics(serviceState = MonitoringServiceState.ACTIVE)))
        // Переключение тумблера меняет состояние: выкл → вкл при реально активном сервисе → работает.
        assertEquals(MonitoringCardState.WORKING, monitoringCardState(true, MonitoringDiagnostics(serviceState = MonitoringServiceState.ACTIVE)))
        val failed = MonitoringDiagnostics(serviceState = MonitoringServiceState.FAILED, failureReason = "boom")
        assertEquals(MonitoringCardState.SUSPENDED_BY_SYSTEM, monitoringCardState(true, failed))
    }

    @Test
    fun settingsCardShowsThreeStatesAndActions() {
        val source = listOf(
            java.io.File("ui/src/main/java/ru/kartaopasnosti/ui/settings/SettingsSheet.kt"),
            java.io.File("src/main/java/ru/kartaopasnosti/ui/settings/SettingsSheet.kt"),
        ).first { it.exists() }.readText(Charsets.UTF_8)
        val card = source.substring(source.indexOf("private fun MonitoringStatusSection("))
        assertEquals(true, card.contains("monitoringCardState(backgroundEnabled, diagnostics)"))
        assertEquals(true, card.contains("\"Включить фон\""))
        assertEquals(true, card.contains("onBackgroundMonitoringChange(true)"))
        assertEquals(true, card.contains("\"Настройки батареи\""))
        assertEquals(true, card.contains("monitoringCardHintText(cardState)"))
        assertEquals(true, source.contains("backgroundEnabled = state.backgroundMonitoringEnabled"))
    }
}
