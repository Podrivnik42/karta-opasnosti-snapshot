package ru.kartaopasnosti.ui.alerts

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.kartaopasnosti.data.model.DangerEvent
import ru.kartaopasnosti.data.model.DangerLevel
import ru.kartaopasnosti.data.model.DangerType
import ru.kartaopasnosti.data.model.EventKind
import ru.kartaopasnosti.ui.logging.EventLog

@OptIn(ExperimentalCoroutinesApi::class)
class AlertEffectsIsolationTest {
    private class ThrowingNotifier : AlertNotifier {
        var calls = 0
        override fun notifyNewAlert() {
            calls++
            if (calls == 3) throw IllegalStateException("boom-on-third")
        }
        override fun notifySelectedRegionAlert() { notifyNewAlert() }
        override fun release() = Unit
    }

    private class RecordingLog : EventLog {
        val lines = mutableListOf<String>()
        override fun log(tag: String, message: String) { lines += "$tag | $message" }
    }

    private fun alert(id: Long) = DangerEvent(
        id = id,
        occurredAt = id,
        regionCode = "RU-KHER",
        regionName = "Херсонская область",
        dangerType = DangerType.values()[((id - 1) % 4).toInt()],
        level = DangerLevel.ATTACK,
        activatedAt = "10:0$id",
        kind = EventKind.ALERT,
        place = null,
    )

    @Test
    fun exceptionOnThirdOfFiveStillProcessesFourthAndFifthAndAdvancesPointer() = runTest {
        val notifier = ThrowingNotifier()
        val log = RecordingLog()
        val effects = AlertEffects(
            notifier = notifier,
            bellBlinkController = BellBlinkController(this),
            threatBannerController = ThreatBannerController(this),
            initialLastEventId = 0L,
            eventLog = log,
        )
        val events = (1L..5L).map(::alert)
        effects.onEvents(events, now = 0L)
        runCurrent()

        assertEquals("Попытка обработки была для всех пяти событий", 5, notifier.calls)
        assertEquals("Указатель сдвинут на id последнего события", 5L, effects.lastProcessedIdForTest)
        assertTrue(log.lines.any { it.contains("решение id=3: исключение") })
        assertTrue(log.lines.any { it.contains("boom-on-third") })
        assertTrue(log.lines.any { it.contains("решение id=4: обработано") })
        assertTrue(log.lines.any { it.contains("решение id=5: обработано") })
    }

    @Test
    fun repeatedBatchWithSameIdsProcessesNothingAgain() = runTest {
        val notifier = ThrowingNotifier()
        val effects = AlertEffects(
            notifier = notifier,
            bellBlinkController = BellBlinkController(this),
            threatBannerController = ThreatBannerController(this),
            initialLastEventId = 0L,
        )
        val events = (1L..5L).map(::alert)
        effects.onEvents(events, now = 0L)
        runCurrent()
        assertEquals(5, notifier.calls)
        effects.onEvents(events, now = 30_000L)
        runCurrent()
        assertEquals("Повторные id не обрабатываются и не звучат снова", 5, notifier.calls)
        assertEquals(5L, effects.lastProcessedIdForTest)
    }

    @Test
    fun secondIdenticalSnapshotLogsOnlyAggregateSkippedLine() = runTest {
        val log = RecordingLog()
        val effects = AlertEffects(
            notifier = ThrowingNotifier(),
            bellBlinkController = BellBlinkController(this),
            threatBannerController = ThreatBannerController(this),
            initialLastEventId = 0L,
            eventLog = log,
        )
        val events = (1L..5L).map(::alert)
        effects.onEvents(events, now = 0L)
        runCurrent()
        log.lines.clear()
        effects.onEvents(events, now = 30_000L)
        runCurrent()

        val alertLogLines = log.lines.filter { it.startsWith("AlertEffects |") }
        assertEquals(2, alertLogLines.size)
        assertTrue(alertLogLines.any { it == "AlertEffects | onEvents: размер пачки=5" })
        assertTrue(alertLogLines.any { it == "AlertEffects | пропущено 5 (id 1–5), fresh=0" })
        assertTrue(alertLogLines.none { it.contains("событие id=") })
    }
}
