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
}
