package ru.kartaopasnosti.ui.map

import kotlin.math.abs

/** One background tile task. PROGRESSIVE is scheduled before EXACT for same cell. */
data class TileTask(
    val key: TileKey,
    val priorityDistance: Long,
    val originX: Int,
    val originY: Int,
) : Comparable<TileTask> {
    override fun compareTo(other: TileTask): Int {
        val d = priorityDistance.compareTo(other.priorityDistance)
        if (d != 0) return d
        val q = priority(key.level.quality).compareTo(priority(other.key.level.quality))
        if (q != 0) return q
        val l = other.key.layer.ordinal.compareTo(other.key.layer.ordinal)
        if (l != 0) return l
        val c = key.col.compareTo(other.key.col); if (c != 0) return c
        return key.row.compareTo(other.key.row)
    }
    private fun priority(q: GfxQuality) = if (q == GfxQuality.PROGRESSIVE) 0 else 1
}

/** Pure generation counter: worker checks isCancelled(key,generation) between tiles. */
class TileRenderQueue {
    private val heap = java.util.PriorityQueue<TileTask>()
    private val queued = HashMap<TileKey, TileTask>()
    private val active = HashSet<TileKey>()
    private val activeGeneration = HashMap<TileKey, Long>()
    private val cancelled = HashSet<TileKey>()
    @get:Synchronized
    var generation: Long = 0L; private set
    @get:Synchronized
    val queuedCount: Int get() = queued.size
    @get:Synchronized
    val activeCount: Int get() = active.size

    /** Returns false for duplicate queued/active task. */
    @Synchronized
    fun enqueue(task: TileTask): Boolean {
        val k = task.key
        if (k in queued || k in active) return false
        cancelled.remove(k); queued[k] = task; heap.add(task); return true
    }

    /** Pops nearest task; caller must later call complete(key). */
    @Synchronized
    fun takeNext(): TileTask? {
        while (true) {
            val t = heap.poll() ?: return null
            if (queued.remove(t.key) != null && t.key !in cancelled) {
                cancelled.remove(t.key); active += t.key; activeGeneration[t.key] = generation; return t
            }
        }
    }

    @Synchronized
    fun complete(key: TileKey) { active.remove(key); activeGeneration.remove(key) }

    /**
     * Camera moved/LOD changed: cancel queued tasks not in [allowed], and mark active
     * ones stale. Current tile is allowed to finish its draw, but its result is dropped.
     */
    @Synchronized
    fun cancelStale(allowed: Set<TileKey>): Int {
        generation++
        var count = 0
        val qi = queued.keys.iterator()
        while (qi.hasNext()) { val k = qi.next(); if (k !in allowed) { qi.remove(); cancelled += k; count++ } }
        val ai = active.iterator()
        while (ai.hasNext()) { val k = ai.next(); if (k !in allowed) { cancelled += k; count++ } }
        return count
    }

    /** Worker cooperative check after a non-interruptible Canvas draw. */
    @Synchronized
    fun acceptResult(key: TileKey, generationAtStart: Long): Boolean =
        activeGeneration[key] == generationAtStart && key !in cancelled

    @Synchronized
    fun clear() { heap.clear(); queued.clear(); active.clear(); activeGeneration.clear(); cancelled.clear(); generation++ }
}

/** Manhattan/Chebyshev hybrid priority: centre visible tile first, then rings outwards. */
fun tileDistanceToViewport(centerCol: Int, centerRow: Int, col: Int, row: Int): Long {
    val dc = abs(col - centerCol).toLong(); val dr = abs(row - centerRow).toLong()
    return maxOf(dc, dr) * 1_000_000L + dc * dc + dr * dr
}
