package ru.kartaopasnosti.ui.alerts

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.kartaopasnosti.data.model.EarlySignal
import ru.kartaopasnosti.data.model.EarlySignalConfidence
import ru.kartaopasnosti.data.model.EarlySignalStatus
import ru.kartaopasnosti.data.model.EarlySignalType
import ru.kartaopasnosti.ui.logging.EventLog

@OptIn(ExperimentalCoroutinesApi::class)
class EarlyBannerControllerTest {
    private class RecordingLog : EventLog {
        val lines = mutableListOf<String>()
        override fun log(tag: String, message: String) { lines += "$tag | $message" }
    }

    private fun signal(id: String, firstAt: Long = Long.MIN_VALUE / 4) = EarlySignal(
        id = id,
        regionCode = "RU-BEL",
        type = EarlySignalType.DRONE,
        place = "Шебекино",
        sourceIds = listOf("lpr1_Belgorod_alarm"),
        confirmations = 1,
        confidence = EarlySignalConfidence.WEAK,
        firstAt = firstAt,
        lastAt = firstAt,
        displayUntil = firstAt + 900_000L,
        linkUntil = firstAt + 10_800_000L,
        status = EarlySignalStatus.ACTIVE,
    )

    @Test
    fun plannedTenSecondsHidesBannerRegardlessOfAncientOrFuturePostTime() = runTest {
        val log = RecordingLog()
        val banner = EarlyBannerController(this, eventLog = log)
        val ancient = signal("ancient", firstAt = -1_000_000_000_000L)
        banner.onNewSignals(listOf(ancient))
        runCurrent()
        assertEquals(ancient, banner.event.value)
        assertTrue(log.lines.any { it.contains("banner_show id=ancient planned=10000") })

        advanceTimeBy(EarlyBannerController.DEFAULT_DURATION_MILLIS - 1)
        runCurrent()
        assertEquals("До planned=10с плашка ещё видна", ancient, banner.event.value)
        advanceTimeBy(1)
        runCurrent()
        assertNull("После planned=10с плашка скрыта без участия времени поста", banner.event.value)
        assertTrue(log.lines.any { it.contains("banner_hide id=ancient reason=planned") })

        val future = signal("future", firstAt = Long.MAX_VALUE / 4)
        banner.onNewSignals(listOf(future))
        runCurrent()
        assertEquals(future, banner.event.value)
        advanceTimeBy(EarlyBannerController.DEFAULT_DURATION_MILLIS)
        runCurrent()
        assertNull("Будущее время поста не удерживает плашку дольше planned=10с", banner.event.value)
    }

    @Test
    fun fifoQueueShowsNextAfterTenSecondsAndLogsChangeReason() = runTest {
        val log = RecordingLog()
        val banner = EarlyBannerController(this, eventLog = log)
        val first = signal("s1")
        val second = signal("s2")
        banner.onNewSignals(listOf(first, second))
        runCurrent()
        assertEquals(first, banner.event.value)

        advanceTimeBy(10_000L)
        runCurrent()
        assertEquals(second, banner.event.value)
        assertTrue(log.lines.any { it.contains("banner_change from=s1 to=s2 reason=planned") })

        advanceTimeBy(10_000L)
        runCurrent()
        assertNull(banner.event.value)
    }

    @Test
    fun battleBannerHasPriorityAndEarlyResumesWithoutTouchingBattleController() = runTest {
        val log = RecordingLog()
        val early = EarlyBannerController(this, eventLog = log)
        val first = signal("early1")
        val second = signal("early2")
        early.onNewSignals(listOf(first, second))
        runCurrent()
        assertEquals(first, early.event.value)

        early.onBattleBannerVisible(true)
        assertNull("Боевой баннер не перекрывается ранним", early.event.value)
        assertTrue(log.lines.any { it.contains("banner_hide id=early1 reason=battle_priority") })
        assertNull(early.event.value)

        early.onBattleBannerVisible(false)
        runCurrent()
        assertEquals("После боевого возвращается прерванная ранняя", first, early.event.value)
        assertTrue(log.lines.any { it.contains("banner_show id=early1 planned=10000 reason=battle_resumed") })
        advanceTimeBy(10_000L)
        runCurrent()
        assertEquals(second, early.event.value)
    }

    @Test
    fun resetHidesCurrentAndClearsQueueWithReason() = runTest {
        val log = RecordingLog()
        val banner = EarlyBannerController(this, eventLog = log)
        banner.onNewSignals(listOf(signal("s1"), signal("s2")))
        runCurrent()
        banner.reset("early_disabled")
        assertNull(banner.event.value)
        assertEquals(0, banner.totalCountForTest)
        assertTrue(log.lines.any { it.contains("banner_hide id=s1 reason=early_disabled") })
        assertTrue(log.lines.any { it.contains("banner_queue_cleared count=1 reason=early_disabled") })
        advanceTimeBy(30_000L)
        runCurrent()
        assertNull(banner.event.value)
    }

    @Test
    fun repeatedIdIsNotShownTwice() = runTest {
        val banner = EarlyBannerController(this)
        val s = signal("same")
        banner.onNewSignals(listOf(s))
        runCurrent()
        banner.onNewSignals(listOf(s))
        assertEquals(0, banner.pendingCountForTest)
        advanceTimeBy(10_000L)
        runCurrent()
        assertNull(banner.event.value)
    }
}
