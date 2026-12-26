package ru.kartaopasnosti.ui.alerts

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.kartaopasnosti.data.model.DangerEvent
import ru.kartaopasnosti.data.model.DangerKey
import ru.kartaopasnosti.data.model.DangerLevel
import ru.kartaopasnosti.data.model.DangerType
import ru.kartaopasnosti.data.model.EventKind
import ru.kartaopasnosti.ui.logging.EventLog

@OptIn(ExperimentalCoroutinesApi::class)
class ThreatBannerQueueTest {
    private class RecordingLog : EventLog {
        val lines = mutableListOf<String>()
        override fun log(tag: String, message: String) { lines += "$tag | $message" }
    }

    private fun alert(
        id: Long,
        type: DangerType = DangerType.DRONE,
        place: String? = null,
    ) = DangerEvent(
        id = id,
        occurredAt = id,
        regionCode = "RU-KHER",
        regionName = "Херсонская область",
        dangerType = type,
        level = DangerLevel.ATTACK,
        activatedAt = "10:0$id",
        kind = EventKind.ALERT,
        place = place,
    )

    private fun clear(id: Long, type: DangerType = DangerType.DRONE, place: String? = null) = DangerEvent(
        id = id,
        occurredAt = id,
        regionCode = "RU-KHER",
        regionName = "Херсонская область",
        dangerType = type,
        level = DangerLevel.ATTACK,
        activatedAt = "10:00",
        kind = EventKind.ALL_CLEAR,
        place = place,
    )

    @Test
    fun threeAlertsAreShownSequentiallyInArrivalOrder() = runTest {
        val banner = ThreatBannerController(this)
        val events = listOf(alert(1), alert(2), alert(3))
        events.forEach { banner.onEvent(it) }
        runCurrent()
        assertEquals(1L, banner.event.value?.id)
        assertEquals(2, banner.pendingCountForTest)

        events.forEachIndexed { index, event ->
            if (index > 0) {
                advanceTimeBy(ThreatBannerController.DEFAULT_DURATION_MILLIS)
                runCurrent()
            }
            assertEquals(event.id, banner.event.value?.id)
        }
        advanceTimeBy(ThreatBannerController.DEFAULT_DURATION_MILLIS)
        runCurrent()
        assertNull(banner.event.value)
        assertEquals(0, banner.totalCountForTest)
    }

    @Test
    fun allClearInMiddleClearsCurrentAndWholeQueue() = runTest {
        val banner = ThreatBannerController(this)
        val first = alert(1)
        val second = alert(2)
        val third = alert(3)
        banner.onEvent(first)
        runCurrent()
        banner.onEvent(second)
        banner.onEvent(third)
        runCurrent()
        assertEquals(first, banner.event.value)
        assertEquals(2, banner.pendingCountForTest)

        // Ключ отбоя намеренно не совпадает с ключами ожидающих: очистка глобальна.
        banner.onEvent(clear(99, type = DangerType.MISSILE))
        runCurrent()
        assertNull("ALL_CLEAR скрыл текущую плашку", banner.event.value)
        assertEquals("ALL_CLEAR очистил очередь", 0, banner.totalCountForTest)
        advanceTimeBy(ThreatBannerController.DEFAULT_DURATION_MILLIS * 3)
        runCurrent()
        assertNull("После глобального ALL_CLEAR очередь не продолжает показ", banner.event.value)
    }

    @Test
    fun activeLogicalKeyRepeatIsNotQueuedButCanReturnAfterAllClear() = runTest {
        val banner = ThreatBannerController(this)
        val first = alert(1, place = "Лазурное")
        val repeat = alert(2, place = "Лазурное")
        val third = alert(3, place = "Лазурное")
        val active = setOf(first.key)
        banner.onEvent(first, active)
        banner.onEvent(repeat, active)
        runCurrent()
        assertEquals("Первый ALERT ключа поставлен", first, banner.event.value)
        assertEquals("Повтор активного ключа не поставлен", 0, banner.pendingCountForTest)

        banner.onEvent(clear(4, place = "Лазурное"), activeKeys = emptySet())
        runCurrent()
        assertNull(banner.event.value)
        banner.onEvent(third, active)
        runCurrent()
        assertEquals("После ALL_CLEAR ключ снова ставится", third, banner.event.value)
    }

    @Test
    fun sixthAlertDropsOldestWaitingWithoutInterruptingCurrentAndLogsDrop() = runTest {
        val log = RecordingLog()
        val banner = ThreatBannerController(this, eventLog = log)
        (1L..6L).forEach { banner.onEvent(alert(it, type = DangerType.values()[((it - 1) % 4).toInt()])) }
        // Разные типы не обязательны при пустом activeKeys: дедупликация активных ключей не срабатывает.
        runCurrent()
        assertEquals("Текущая плашка с озвучкой не прерывается", 1L, banner.event.value?.id)
        assertEquals("Текущая + ожидающие = 5", 5, banner.totalCountForTest)
        assertEquals(4, banner.pendingCountForTest)
        assertTrue(log.lines.any { it.contains("очередь вытеснена: id=2") })
        assertTrue(log.lines.none { it.contains("плашка скрыта: id=1") })
    }

    @Test
    fun repeatOfActiveKeyIsNotEnqueuedWhenQueueIsNotEmptyAndClearRemovesOnlyItsKeyDedup() = runTest {
        val banner = ThreatBannerController(this)
        val first = alert(1)
        val other = alert(2, type = DangerType.MISSILE)
        val repeat = alert(3)
        banner.onEvent(first, setOf(first.key))
        banner.onEvent(other, setOf(first.key, other.key))
        banner.onEvent(repeat, setOf(first.key, other.key))
        runCurrent()
        assertEquals(first, banner.event.value)
        assertEquals("other стоит в очереди, repeat подавлен", 1, banner.pendingCountForTest)
    }
}
