package ru.kartaopasnosti.ui.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TileRenderQueueTest {
    private val exact = GfxLevel.exact(TileLod.MID, 2)
    private val prog = GfxLevel.progressive(TileLod.MID, 2)
    private fun k(col: Int, row: Int = 0, level: GfxLevel = exact, layer: TileLayerKind = TileLayerKind.BASE) = TileKey(1, layer, level, 4, col, row)
    private fun task(col: Int, row: Int = 0, level: GfxLevel = exact, layer: TileLayerKind = TileLayerKind.BASE) = TileTask(k(col, row, level, layer), tileDistanceToViewport(0, 0, col, row), col * 512, row * 512)

    @Test fun nearestTileTakenFirst() { val q = TileRenderQueue(); listOf(task(3), task(1), task(2)).forEach { assertTrue(q.enqueue(it)) }; assertEquals(1, q.takeNext()!!.key.col); assertEquals(2, q.takeNext()!!.key.col); assertEquals(3, q.takeNext()!!.key.col); assertNull(q.takeNext()) }
    @Test fun sameRingCloserEuclideanFirst() { val q = TileRenderQueue(); q.enqueue(task(1, 1)); q.enqueue(task(0, 2)); q.enqueue(task(2, 0)); assertEquals(1, q.takeNext()!!.key.col); assertEquals(0, q.takeNext()!!.key.col); assertEquals(2, q.takeNext()!!.key.col) }
    @Test fun duplicateQueuedRejected() { val q = TileRenderQueue(); assertTrue(q.enqueue(task(0))); assertFalse(q.enqueue(task(0))); assertEquals(1, q.queuedCount) }
    @Test fun duplicateActiveRejected() { val q = TileRenderQueue(); q.enqueue(task(0)); assertNotNull(q.takeNext()); assertFalse(q.enqueue(task(0))); assertEquals(1, q.activeCount) }
    @Test fun progressiveBeforeExactSameCell() { val q = TileRenderQueue(); q.enqueue(task(0, level = exact)); q.enqueue(task(0, level = prog)); assertEquals(GfxQuality.PROGRESSIVE, q.takeNext()!!.key.level.quality); assertEquals(GfxQuality.EXACT, q.takeNext()!!.key.level.quality) }
    @Test fun completeFreesActiveForReenqueue() { val q = TileRenderQueue(); val t = task(0); q.enqueue(t); q.takeNext(); q.complete(t.key); assertEquals(0, q.activeCount); assertTrue(q.enqueue(t)) }
    @Test fun cancelDropsQueuedOutsideAllowed() { val q = TileRenderQueue(); q.enqueue(task(0)); q.enqueue(task(5)); val n = q.cancelStale(setOf(k(5))); assertEquals(1, n); assertEquals(1, q.queuedCount); assertEquals(5, q.takeNext()!!.key.col) }
    @Test fun cancelMarksActiveStaleAndRejectsLateResult() { val q = TileRenderQueue(); q.enqueue(task(0)); val t = q.takeNext()!!; val g = q.generation; assertTrue(q.acceptResult(t.key, g)); q.cancelStale(emptySet()); assertFalse(q.acceptResult(t.key, g)); assertEquals(1, q.activeCount) }
    @Test fun allowedActiveResultAccepted() { val q = TileRenderQueue(); q.enqueue(task(0)); val t = q.takeNext()!!; val g = q.generation; q.cancelStale(setOf(t.key)); assertTrue(q.acceptResult(t.key, g)) }
    @Test fun clearDropsAllAndAdvancesGeneration() { val q = TileRenderQueue(); q.enqueue(task(0)); q.takeNext(); q.enqueue(task(1)); val g = q.generation; q.clear(); assertEquals(0, q.queuedCount); assertEquals(0, q.activeCount); assertTrue(q.generation > g); assertNull(q.takeNext()) }
}
