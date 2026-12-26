package ru.kartaopasnosti.data.early

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.kartaopasnosti.data.model.EarlySignal
import ru.kartaopasnosti.data.model.EarlySignalConfidence
import ru.kartaopasnosti.data.model.EarlySignalStatus
import ru.kartaopasnosti.data.model.EarlySignalType
import ru.kartaopasnosti.data.model.earlyCounterShouldShow
import ru.kartaopasnosti.data.model.earlySignalsIn15MinWindowCount
import ru.kartaopasnosti.data.model.earlyVisibleNotifications

class EarlyLayerVisibilityTest {
    private val now = 1_800_000_000_000L
    private val minute = 60_000L

    private fun signal(
        id: String,
        firstAt: Long = now - minute,
        status: EarlySignalStatus = EarlySignalStatus.ACTIVE,
    ) = EarlySignal(
        id = id,
        regionCode = "RU-BEL",
        type = EarlySignalType.DRONE,
        place = "Шебекино",
        sourceIds = listOf("lpr1_Belgorod_alarm"),
        confirmations = 1,
        confidence = EarlySignalConfidence.WEAK,
        firstAt = firstAt,
        lastAt = firstAt,
        displayUntil = firstAt + 15 * minute,
        linkUntil = firstAt + 3 * 60 * minute,
        status = status,
    )

    @Test
    fun panelRemovedForZeroOneAndEighteenButFeedCounterVisibilityIsCountBased() {
        // Панель удалена из DangerScreen на уровне исходника (EarlySignalUiAuditTest).
        // Здесь проверяем, что никакой зависимости «показать панель» от N не осталось:
        // ранние доступны только как уведомления ленты и компактный счётчик при N>0.
        for (n in listOf(0, 1, 18)) {
            val signals = (1..n).map { signal("s$it") }
            val visible = earlyVisibleNotifications(signals, enabled = true, now = now)
            assertEquals(n, visible.size)
            assertEquals(n > 0, earlyCounterShouldShow(enabled = true, visibleCount = visible.size))
            assertTrue("Выключенный слой не отдаёт уведомления при N=$n", earlyVisibleNotifications(signals, enabled = false, now = now).isEmpty())
            assertFalse("Выключенный слой не показывает счётчик при N=$n", earlyCounterShouldShow(enabled = false, visibleCount = n))
        }
    }

    @Test
    fun settingsCounterSemanticsAreTotalAndPure15MinuteWindow() {
        val signals = listOf(
            signal("in5", now - 5 * minute),
            signal("confirmed10", now - 10 * minute, EarlySignalStatus.CONFIRMED_OFFICIAL),
            signal("atExpiry15", now - 15 * minute),
            signal("old20", now - 20 * minute, EarlySignalStatus.EXPIRED_DISPLAY),
            signal("future1", now + minute),
        )
        assertEquals(5, signals.size)
        assertEquals(2, earlySignalsIn15MinWindowCount(signals, now))
        val visible = earlyVisibleNotifications(signals, enabled = true, now = now)
        assertEquals(listOf("confirmed10", "in5"), visible.map { it.id }.sorted())
    }

    @Test
    fun switchOffHidesBannerLayerFeedAndCounter() {
        val signals = listOf(signal("a"), signal("b", status = EarlySignalStatus.CONFIRMED_OFFICIAL))
        assertTrue(earlyVisibleNotifications(signals, enabled = false, now = now).isEmpty())
        assertFalse(earlyCounterShouldShow(enabled = false, visibleCount = signals.size))
        assertEquals(2, earlyVisibleNotifications(signals, enabled = true, now = now).size)
        assertTrue(earlyCounterShouldShow(enabled = true, visibleCount = 2))
    }
}
