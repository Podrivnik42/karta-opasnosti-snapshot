package ru.kartaopasnosti.ui.map

import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * F14F Stage4A-1 / 2Б-28: [workerCount] background threads share ONE synchronized queue and
 * own queue→render→acceptResult→cache publication. Duplicate protection and generation
 * semantics stay in TileRenderQueue; every task is taken by exactly one worker.
 * Generic T keeps the core JVM-testable; production passes T = android.graphics.Bitmap and
 * render = { task -> renderTile(shapesFor(task), task.originX, task.originY, task.key.level,
 * projection).first }. No UI/Canvas dependency here.
 */
class TileRenderWorker<T>(
    private val queue: TileRenderQueue,
    private val cache: TileCache<T>,
    private val render: (TileTask) -> T,
    private val onError: (TileTask, Throwable) -> Unit = { task, error ->
        System.err.println("KartaTileWorker ERROR ${task.key}: ${error::class.java.simpleName}: ${error.message}")
    },
    private val onUnpublished: (TileTask, T) -> Unit = { _, _ -> },
    workerCount: Int = 2,
) {
    private val workers: Int = workerCount.coerceAtLeast(1)
    private val lock = Object()
    private val threadIndex = AtomicInteger(0)
    private val executor: ExecutorService = Executors.newFixedThreadPool(workers) { r ->
        Thread(r, "KartaTileWorker-${threadIndex.incrementAndGet()}").apply { isDaemon = true }
    }
    private val errorLog = CopyOnWriteArrayList<String>()
    private val renderCount = AtomicInteger(0)
    @Volatile private var running = false
    val errors: List<String> get() = errorLog.toList()
    val renderedTasks: Int get() = renderCount.get()
    val isAlive: Boolean get() = running && !executor.isShutdown

    fun start() = synchronized(lock) {
        if (running) return
        running = true
        repeat(workers) { executor.execute { loop() } }
    }

    /** Adds a task; returns false for queued/active duplicate. Wakes the worker. */
    fun submit(task: TileTask): Boolean {
        val added = queue.enqueue(task)
        if (added) synchronized(lock) { lock.notifyAll() }
        return added
    }

    /** Camera/level changed: stale queued dropped, stale active result will be rejected. */
    fun cancelStale(allowed: Set<TileKey>): Int {
        val n = queue.cancelStale(allowed)
        synchronized(lock) { lock.notifyAll() }
        return n
    }

    private fun loop() {
        while (running && !Thread.currentThread().isInterrupted) {
            val task: TileTask?
            synchronized(lock) {
                task = queue.takeNext()
                if (task == null) {
                    try { lock.wait(20L) } catch (_: InterruptedException) { Thread.currentThread().interrupt() }
                }
            }
            if (task == null) continue
            val generationAtStart = queue.generation
            try {
                renderCount.incrementAndGet()
                val value = render(task)
                // Cooperative cancellation: a non-interruptible Canvas draw may finish late.
                if (!running) { onUnpublished(task, value); queue.complete(task.key); continue }
                if (queue.acceptResult(task.key, generationAtStart)) {
                    if (!cache.put(task.key, value)) onUnpublished(task, value)
                } else {
                    onUnpublished(task, value)
                }
            } catch (t: Throwable) {
                // Worker must survive any renderer failure and continue with next task.
                val msg = "${task.key}: ${t::class.java.simpleName}: ${t.message}"
                errorLog += msg; onError(task, t)
            } finally {
                queue.complete(task.key)
            }
        }
    }

    /** Stops accepting work, interrupts blocked wait, waits up to [timeoutMs]. */
    fun stop(timeoutMs: Long = 1000L) {
        running = false
        synchronized(lock) { lock.notifyAll() }
        executor.shutdownNow()
        try { executor.awaitTermination(timeoutMs, TimeUnit.MILLISECONDS) } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }
}
