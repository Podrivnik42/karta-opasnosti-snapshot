package ru.kartaopasnosti.ui.autozoom

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ru.kartaopasnosti.ui.map.CameraPose

@OptIn(ExperimentalCoroutinesApi::class)
class AutoZoomCoordinatorTest {
    @Test
    fun singleThreatHoldsFiveSecondsThenReturnsToOverview() = runTest {
        val published = mutableListOf<AutoZoomSnapshot>()
        val coordinator = AutoZoomCoordinator(this) { published += it }

        coordinator.update(listOf("A"), autoZoomEnabled = true)
        runCurrent()
        assertEquals("A", coordinator.snapshot.targetRegionCode)
        assertEquals(false, coordinator.snapshot.returnToOverview)

        advanceTimeBy(4_999L)
        runCurrent()
        assertEquals("A", coordinator.snapshot.targetRegionCode)

        advanceTimeBy(1L)
        runCurrent()
        assertNull(coordinator.snapshot.targetRegionCode)
        assertEquals(true, coordinator.snapshot.returnToOverview)
        assertEquals(listOf("A", null), published.map { it.targetRegionCode })
    }

    @Test
    fun multipleThreatsAreShownInOrderThenOverview() = runTest {
        val coordinator = AutoZoomCoordinator(this, 5_000L)
        coordinator.update(listOf("A", "B"), true)
        runCurrent()
        assertEquals("A", coordinator.snapshot.targetRegionCode)

        advanceTimeBy(5_000L)
        runCurrent()
        assertEquals("B", coordinator.snapshot.targetRegionCode)
        assertEquals(false, coordinator.snapshot.returnToOverview)

        advanceTimeBy(5_000L)
        runCurrent()
        assertNull(coordinator.snapshot.targetRegionCode)
        assertEquals(true, coordinator.snapshot.returnToOverview)
    }

    @Test
    fun threatArrivingDuringCurrentDwellIsQueued() = runTest {
        val coordinator = AutoZoomCoordinator(this, 5_000L)
        coordinator.update(listOf("A"), true)
        runCurrent()
        advanceTimeBy(2_000L)
        runCurrent()
        coordinator.update(listOf("A", "B"), true)
        runCurrent()
        assertEquals("A", coordinator.snapshot.targetRegionCode)

        advanceTimeBy(3_000L)
        runCurrent()
        assertEquals("B", coordinator.snapshot.targetRegionCode)
        advanceTimeBy(5_000L)
        runCurrent()
        assertNull(coordinator.snapshot.targetRegionCode)
    }

    @Test
    fun clearedCurrentThreatImmediatelyAdvancesToNextActiveQueuedRegion() = runTest {
        val coordinator = AutoZoomCoordinator(this, 5_000L)
        coordinator.update(listOf("A", "B"), true)
        runCurrent()
        advanceTimeBy(3_000L)
        runCurrent()
        coordinator.update(listOf("B"), true)
        runCurrent()
        assertEquals("B", coordinator.snapshot.targetRegionCode)

        // После отбоя A камера держит B свои 5 секунд, а не остаток чужого таймера.
        advanceTimeBy(2_000L)
        runCurrent()
        assertEquals("B", coordinator.snapshot.targetRegionCode)
        advanceTimeBy(3_000L)
        runCurrent()
        assertNull(coordinator.snapshot.targetRegionCode)
        assertEquals(true, coordinator.snapshot.returnToOverview)
    }

    @Test
    fun clearedWaitingRegionIsSkipped() = runTest {
        val coordinator = AutoZoomCoordinator(this, 5_000L)
        coordinator.update(listOf("A", "B"), true)
        runCurrent()
        coordinator.update(listOf("A"), true)
        runCurrent()
        advanceTimeBy(5_000L)
        runCurrent()
        assertNull(coordinator.snapshot.targetRegionCode)
        assertEquals(true, coordinator.snapshot.returnToOverview)
    }

    @Test
    fun userGestureStopsTourWithoutForcingOverviewAndNextThreatWorksAgain() = runTest {
        val coordinator = AutoZoomCoordinator(this, 5_000L)
        coordinator.update(listOf("A"), true)
        runCurrent()
        advanceTimeBy(2_000L)
        runCurrent()

        coordinator.cancelByUser()
        assertNull(coordinator.snapshot.targetRegionCode)
        assertEquals(false, coordinator.snapshot.returnToOverview)
        advanceTimeBy(20_000L)
        runCurrent()
        assertNull(coordinator.snapshot.targetRegionCode)
        assertEquals(false, coordinator.snapshot.returnToOverview)

        // Новая угроза B должна снова запустить автозум, а старая активная A — нет.
        coordinator.update(listOf("A", "B"), true)
        runCurrent()
        assertEquals("B", coordinator.snapshot.targetRegionCode)
        advanceTimeBy(5_000L)
        runCurrent()
        assertNull(coordinator.snapshot.targetRegionCode)
        assertEquals(true, coordinator.snapshot.returnToOverview)
    }

    @Test
    fun disablingAutoZoomCancelsQueueAndReturnsToOverview() = runTest {
        val coordinator = AutoZoomCoordinator(this, 5_000L)
        coordinator.update(listOf("A", "B"), true)
        runCurrent()
        coordinator.update(listOf("A", "B"), false)
        runCurrent()
        assertNull(coordinator.snapshot.targetRegionCode)
        assertEquals(true, coordinator.snapshot.returnToOverview)
        advanceTimeBy(30_000L)
        runCurrent()
        assertNull(coordinator.snapshot.targetRegionCode)

        coordinator.update(listOf("A", "B"), true)
        runCurrent()
        assertEquals("A", coordinator.snapshot.targetRegionCode)
    }

    @Test
    fun threatsWhileDisabledDoNotZoomUntilEnabled() = runTest {
        val coordinator = AutoZoomCoordinator(this, 5_000L)
        coordinator.update(emptyList(), false)
        runCurrent()
        coordinator.update(listOf("A"), false)
        runCurrent()
        assertNull(coordinator.snapshot.targetRegionCode)

        coordinator.update(listOf("A"), true)
        runCurrent()
        assertEquals("A", coordinator.snapshot.targetRegionCode)
    }

    @Test
    fun reactivatedRegionStartsNewTour() = runTest {
        val coordinator = AutoZoomCoordinator(this, 5_000L)
        coordinator.update(listOf("A"), true)
        runCurrent()
        advanceTimeBy(5_000L)
        runCurrent()
        assertNull(coordinator.snapshot.targetRegionCode)

        coordinator.update(emptyList(), true)
        runCurrent()
        coordinator.update(listOf("A"), true)
        runCurrent()
        assertEquals("A", coordinator.snapshot.targetRegionCode)
    }

    @Test
    fun duplicateTypesInSameRegionDoNotDuplicateQueueEntry() = runTest {
        val coordinator = AutoZoomCoordinator(this, 5_000L)
        coordinator.update(listOf("A", "A"), true)
        runCurrent()
        assertEquals("A", coordinator.snapshot.targetRegionCode)
        advanceTimeBy(5_000L)
        runCurrent()
        assertNull(coordinator.snapshot.targetRegionCode)
        assertEquals(true, coordinator.snapshot.returnToOverview)
    }

    @Test
    fun alarmAutoZoomCapsSmallRegionAt68PercentButKeepsLargeRegionLower() {
        assertEquals(4.08f, ALARM_AUTO_ZOOM_MAX_LOG_ZOOM, 1e-5f)
        val small = CameraPose(centerX = 1.0, centerY = 2.0, logZoom = 5.9f)
        assertEquals(4.08f, alarmAutoZoomPose(small).logZoom, 1e-5f)
        val large = CameraPose(centerX = 1.0, centerY = 2.0, logZoom = 3.1f)
        assertEquals(3.1f, alarmAutoZoomPose(large).logZoom, 1e-5f)
    }
}
