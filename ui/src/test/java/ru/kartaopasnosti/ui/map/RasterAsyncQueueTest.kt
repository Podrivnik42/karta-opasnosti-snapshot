package ru.kartaopasnosti.ui.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RasterAsyncQueueTest {
    private val current = MapRasterKey(7, 2, 3, 4)
    private fun target(gx: Int) = RasterPrefetchTarget(current.copy(gridX = gx), CameraPose(0.0, 0.0, 1f), 96, "test")

    @Test fun queueLimitsPrefetchAndDropsOldest() {
        val q = RasterTaskQueue(maxPrefetch = 2)
        assertTrue(q.submit(target(1), current)); assertTrue(q.submit(target(2), current))
        assertTrue("бюджет 2: третья вытесняет старейшую", q.submit(target(4), current))
        assertEquals(2, q.queuedCount); assertEquals(1, q.cancelled)
        assertEquals(current.copy(gridX = 2), q.startNext())
        assertEquals(1, q.activeCount); q.finish(current.copy(gridX = 2)); assertEquals(0, q.activeCount)
        assertEquals(current.copy(gridX = 4), q.startNext())
    }

    @Test fun currentKeyIsNeverQueuedAndChangeCancelsStale() {
        val q = RasterTaskQueue(2)
        assertFalse(q.submit(target(3), current))
        q.submit(target(1), current); q.submit(target(2), current)
        val newKey = current.copy(zoomBucket = 3)
        q.onCurrentChanged(newKey)
        assertEquals(0, q.queuedCount); assertEquals(2, q.cancelled)
        assertNull(q.startNext())
    }

    @Test fun prefetchPrioritizesZoomNeighborsThenPanDirections() {
        val w = MapBounds(-1.0, -0.5, 1.0, 0.5); val pose = CameraPose(0.1, 0.2, 1.1f)
        val out = rasterPrefetchTargets(current, pose, 1000.0, w)
        assertEquals(listOf("zoom_in", "pan_right", "pan_left", "pan_down", "pan_up", "zoom_out"), out.map { it.reason })
        assertTrue(out.none { it.key == current })
        assertTrue(out.all { it.key.gridX != current.gridX || it.key.gridY != current.gridY || it.key.zoomBucket != current.zoomBucket })
        assertEquals(out.size, out.map { it.key }.distinct().size)
    }

    @Test fun zoomOutPrefetchDisabledAtOverviewFloor() {
        val k0 = MapRasterKey(1, 0, 0, 0); val w = MapBounds(-1.0, -0.5, 1.0, 0.5)
        val reasons = rasterPrefetchTargets(k0, CameraPose(0.0, 0.0, 0f), 1000.0, w).map { it.reason }
        assertFalse("zoom_out ниже MIN_LOG не планируется", "zoom_out" in reasons)
        assertTrue("zoom_in планируется", "zoom_in" in reasons)
    }
}
