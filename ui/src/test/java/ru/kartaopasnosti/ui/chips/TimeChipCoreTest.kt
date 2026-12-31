package ru.kartaopasnosti.ui.chips

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TimeChipCoreTest {

    @Test
    fun zonesAndDefaultsAreCorrect() {
        assertEquals(14, TimeChipCore.zones.size)
        assertEquals("Asia/Novosibirsk", TimeChipCore.defaultZone.id)
        assertEquals(420, TimeChipCore.defaultZone.offsetMinutes)
        assertEquals("НСК", TimeChipCore.defaultZone.label)
        assertEquals(180, TimeChipCore.moscow.offsetMinutes)
        assertEquals("МСК", TimeChipCore.moscow.label)
    }

    @Test
    fun moscowAndNovosibirskAcrossMidnight() {
        val instant = Instant.parse("2026-12-31T20:30:45Z").toEpochMilli()
        assertEquals(TimeChipCore.Parts("2026-12-31", "23:30:45"), TimeChipCore.partsAt(instant, 180))
        assertEquals(TimeChipCore.Parts("2027-01-01", "03:30:45"), TimeChipCore.partsAt(instant, 420))
        assertEquals(TimeChipCore.Parts("2026-12-31", "17:30:45"), TimeChipCore.partsAt(instant, -180))
        assertEquals(TimeChipCore.Parts("2027-01-01", "10:30:45"), TimeChipCore.partsAt(instant, 840))
        assertEquals(TimeChipCore.Parts("2026-12-31", "08:30:45"), TimeChipCore.partsAt(instant, -720))
    }

    @Test
    fun offsetLabels() {
        assertEquals("UTC+7", TimeChipCore.formatOffset(420))
        assertEquals("UTC-3", TimeChipCore.formatOffset(-180))
        assertEquals("UTC+0", TimeChipCore.formatOffset(0))
        assertEquals("UTC+5:30", TimeChipCore.formatOffset(330))
    }

    @Test
    fun chipAndSettingsLinesUseExactDateTimeZoneFormat() {
        val instant = Instant.parse("2026-12-31T06:51:00Z").toEpochMilli()
        assertEquals("2026-12-31 09:51:00 МСК", TimeChipCore.lineAt(instant, 180, "МСК"))
        assertEquals("2026-12-31 13:51:00 НСК", TimeChipCore.lineAt(instant, 420, "НСК"))
        assertEquals("2026-12-31 16:51:00 ВЛД", TimeChipCore.lineAt(instant, 600, "ВЛД"))
    }

    @Test
    fun phoneCascadeRemovesSecondsAndLabelsAndUsesDotDateButKeepsInternalSeconds() {
        val instant = Instant.parse("2026-12-31T06:51:07Z").toEpochMilli()
        assertEquals("2026.12.31 09:51", TimeChipCore.phoneLineAt(instant, 180))
        assertEquals("2026.12.31 13:51", TimeChipCore.phoneLineAt(instant, 420))
        assertEquals(TimeChipCore.Parts("2026-12-31", "09:51:07"), TimeChipCore.partsAt(instant, 180))
        assertEquals("2026-12-31 09:51:07 МСК", TimeChipCore.lineAt(instant, 180, "МСК"))
        // Переход через полночь: дата меняется вместе с временем пояса.
        val midnight = Instant.parse("2026-12-31T20:30:45Z").toEpochMilli()
        assertEquals("2027.01.01 10:30", TimeChipCore.phoneLineAt(midnight, 840))
        assertEquals("2026.12.31 23:30", TimeChipCore.phoneLineAt(midnight, 180))
    }

    @Test
    fun storedZoneRestoresDefaultsAndClampsManualOffset() {
        assertEquals(TimeChipCore.defaultZone, TimeChipCore.zoneFromStored(null, null, null))
        assertEquals(
            TimeChipCore.zones.first { it.id == "Asia/Vladivostok" },
            TimeChipCore.zoneFromStored("Asia/Vladivostok", "старая метка", 1),
        )
        assertEquals(
            TimeZoneOption("manual", "Вручную", "UTC-12", -720),
            TimeChipCore.zoneFromStored("manual", "UTC-12", -999),
        )
        assertEquals(
            TimeZoneOption("manual", "Вручную", "UTC+14", 840),
            TimeChipCore.zoneFromStored("manual", "UTC+14", 999),
        )
    }

    @Test
    fun rhbHistoryTimeSortsDescending() {
        val latest = rhbTimeValue("31.12.2026 06:00")
        val evening = rhbTimeValue("30.12.2026 18:00")
        val morning = rhbTimeValue("30.12.2026 06:00")
        assertTrue(latest > evening)
        assertTrue(evening > morning)
    }
}
