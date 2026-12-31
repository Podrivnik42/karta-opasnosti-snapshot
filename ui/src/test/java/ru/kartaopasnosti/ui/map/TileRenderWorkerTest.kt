package ru.kartaopasnosti.ui.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class TileRenderWorkerTest {
    private val level = GfxLevel.progressive(TileLod.MID, 2)
    private fun key(col: Int) = TileKey(1, TileLayerKind.BASE, level, 4, col, 0)
    private fun task(col: Int) = TileTask(key(col), col.toLong(), col * 512, 0)
    private fun cache() = TileCache<String>(budgetBytes = 1000, sizeOf = { 1L })
    private fun waitFor(timeoutMs: Long = 2000, cond: () -> Boolean): Boolean {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) { if (cond()) return true; Thread.sleep(10) }
        return cond()
    }

    @Test fun taskIsRenderedByBackgroundThreadAndPublishedIntoCache() {
        val cache = cache(); val q = TileRenderQueue(); val threads = java.util.Collections.synchronizedList(ArrayList<String>())
        val w = TileRenderWorker(q, cache, render = { threads += Thread.currentThread().name; "bitmap-${it.key.col}" })
        w.start(); assertTrue(w.submit(task(7)))
        assertTrue(waitFor { cache.peek(key(7)) == "bitmap-7" })
        assertEquals(listOf("bitmap-7"), cache.keys.map { cache.peek(it) })
        assertTrue(threads.single().startsWith("KartaTileWorker")); assertTrue(w.isAlive); w.stop()
    }

    @Test fun lateResultAfterGenerationChangeIsDiscardedAndReportedUnpublished() {
        val started = CountDownLatch(1); val release = CountDownLatch(1); val cache = cache(); val q = TileRenderQueue()
        val rejected = java.util.Collections.synchronizedList(ArrayList<String>())
        val w = TileRenderWorker(q, cache, render = { started.countDown(); release.await(2, TimeUnit.SECONDS); "late" }, onUnpublished = { t, _ -> rejected += "r${t.key.col}" })
        w.start(); w.submit(task(1)); assertTrue(started.await(2, TimeUnit.SECONDS))
        assertEquals(1, w.cancelStale(emptySet())); release.countDown()
        assertTrue(waitFor { rejected.contains("r1") }); assertNull(cache.peek(key(1))); assertTrue(w.isAlive); w.stop()
    }

    @Test fun duplicateActiveTaskIsNotQueuedOrRenderedTwice() {
        val started = CountDownLatch(1); val release = CountDownLatch(1); val cache = cache(); val calls = AtomicInteger(0); val q = TileRenderQueue()
        val w = TileRenderWorker(q, cache, render = { calls.incrementAndGet(); started.countDown(); release.await(2, TimeUnit.SECONDS); "one" })
        w.start(); assertTrue(w.submit(task(2))); assertTrue(started.await(2, TimeUnit.SECONDS)); assertFalse(w.submit(task(2)))
        release.countDown(); assertTrue(waitFor { cache.peek(key(2)) == "one" }); assertEquals(1, calls.get()); w.stop()
    }

    @Test fun exceptionInRendererIsLoggedAndWorkerContinuesWithNextTask() {
        val cache = cache(); val q = TileRenderQueue(); val errors = java.util.Collections.synchronizedList(ArrayList<String>())
        val w = TileRenderWorker(q, cache, render = { if (it.key.col == 3) error("boom") else "ok${it.key.col}" }, onError = { t, e -> errors += "bad${t.key.col}:${e.message}" })
        w.start(); assertTrue(w.submit(task(3))); assertTrue(w.submit(task(4)))
        // Two workers may finish col=4 before col=3 has logged its error; wait for both.
        assertTrue(waitFor { cache.peek(key(4)) == "ok4" && errors.isNotEmpty() })
        assertNull(cache.peek(key(3))); assertEquals(listOf("bad3:boom"), errors); assertEquals(1, w.errors.size); assertTrue(w.errors[0].contains("IllegalStateException")); assertTrue(w.isAlive); w.stop()
    }

    @Test fun stopEndsWorkerAndNoFurtherTaskIsRendered() {
        val cache = cache(); val q = TileRenderQueue(); val w = TileRenderWorker(q, cache, render = { "v" }); w.start(); w.stop()
        assertFalse(w.isAlive); assertTrue(w.submit(task(5))); Thread.sleep(80); assertNull(cache.peek(key(5)))
    }

    @Test fun twoWorkersRenderTwoTasksInParallel() {
        val cache = cache(); val q = TileRenderQueue(); val bothStarted = CountDownLatch(2)
        val release = CountDownLatch(1)
        val w = TileRenderWorker(
            q, cache,
            render = { bothStarted.countDown(); release.await(2, TimeUnit.SECONDS); "v${it.key.col}" },
            workerCount = 2,
        )
        w.start(); assertTrue(w.submit(task(1))); assertTrue(w.submit(task(2)))
        assertTrue("two workers must enter render concurrently", bothStarted.await(2, TimeUnit.SECONDS))
        release.countDown()
        assertTrue(waitFor { cache.peek(key(1)) == "v1" && cache.peek(key(2)) == "v2" })
        assertEquals(2, w.renderedTasks); w.stop()
    }
}
