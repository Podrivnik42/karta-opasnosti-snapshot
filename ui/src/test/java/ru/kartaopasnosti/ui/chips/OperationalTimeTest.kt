package ru.kartaopasnosti.ui.chips

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OperationalTimeTest {
    @Test
    fun firstRunStartsAtZeroWithActualDateAndDoesNotTick() {
        val now = Instant.parse("2026-12-31T16:39:00Z").toEpochMilli()
        val state = OperationalTimeStore.initialState(now)
        val line = OperationalTimeStore.currentLine(state, now + 5_000)
        assertTrue(line.startsWith("2026-12-31 00:00:00") || line.startsWith("2027-01-01 00:00:00"))
        assertEquals(state.baseEpochMillis, OperationalTimeStore.current(state, now + 5_000))
    }

    @Test
    fun manualSetKeepsSecondsFormatAndTicksFromSetValueAcrossRestart() {
        val now = Instant.parse("2026-12-31T16:39:00Z").toEpochMilli()
        val state = OperationalTimeStore.set("2026-12-31", "23:59:58", now)!!
        assertEquals("2026-12-31 23:59:58", OperationalTimeStore.currentLine(state, now))
        assertEquals("2026-12-31 23:59:59", OperationalTimeStore.currentLine(state, now + 1_000))
        assertEquals("2027-01-01 00:00:00", OperationalTimeStore.currentLine(state, now + 2_000))
        // После перезапуска setAt/base сохранены — тик продолжается, а не обнуляется.
        assertEquals("2027-01-01 00:00:10", OperationalTimeStore.currentLine(state, now + 12_000))
        assertNull(OperationalTimeStore.set("2026-02-31", "10:00:00", now))
        assertNull(OperationalTimeStore.set("2026-12-31", "25:00:00", now))
    }

    @Test
    fun resetIsOnlyExplicitAndAlsoUsesActualDate() {
        val now = Instant.parse("2026-12-31T16:39:00Z").toEpochMilli()
        val manual = OperationalTimeStore.set("2020-01-02", "12:34:56", now)!!
        val reset = OperationalTimeStore.reset(now)
        assertEquals(true, reset.isSet)
        assertEquals(0L, OperationalTimeStore.current(reset, now) % 86_400_000L)
        assertNotEquals(manual.baseEpochMillis, reset.baseEpochMillis)
        assertEquals("2026-12-31 00:00:01", OperationalTimeStore.currentLine(reset, now + 1_000))
    }

    @Test
    fun steppersAddCalendarUnits() {
        val now = Instant.parse("2026-12-31T16:39:00Z").toEpochMilli()
        val state = OperationalTimeStore.set("2026-12-31", "23:59:58", now)!!
        assertEquals("2026-12-31 23:59:59", OperationalTimeStore.currentLine(OperationalTimeStore.step(state, "sec", 1, now), now))
        assertEquals("2027-01-01 00:59:58", OperationalTimeStore.currentLine(OperationalTimeStore.step(state, "hour", 1, now), now))
        assertEquals("2027-01-01 23:59:58", OperationalTimeStore.currentLine(OperationalTimeStore.step(state, "day", 1, now), now))
    }
}
