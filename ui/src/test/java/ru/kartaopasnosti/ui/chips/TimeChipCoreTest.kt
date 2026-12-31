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
    fun rhbHistoryTimeSortsDescending() {
        val latest = rhbTimeValue("31.12.2026 06:00")
        val evening = rhbTimeValue("30.12.2026 18:00")
        val morning = rhbTimeValue("30.12.2026 06:00")
        assertTrue(latest > evening)
        assertTrue(evening > morning)
    }
}
