package ru.kartaopasnosti.ui.map

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max

/** F14F raster layer identity. The key never contains camera pose/time. */
enum class TileLayerKind { BASE, ACTIVE, EARLY, RIVER }

/** Progressive pass is published first; exact replaces it atomically when ready. */
enum class GfxQuality { PROGRESSIVE, EXACT }

enum class TileLod(val minLogZoom: Float, val tolerancePx: Double, val progressiveTolerancePx: Double) {
    FAR(0f, 1.5, 3.0),
    MID(1.0f, 0.75, 2.0),
    NEAR(3.0f, 0.25, 1.5);

    companion object {
        fun forLogZoom(logZoom: Float): TileLod =
            entries.lastOrNull { logZoom + 1e-4f >= it.minLogZoom } ?: FAR
    }
}

/** Logical detail generation level (part of TileKey). */
data class GfxLevel(
    val lod: TileLod,
    val quality: GfxQuality,
    val downsample: Int,
) {
    companion object {
        fun progressive(lod: TileLod, downsample: Int) = GfxLevel(lod, GfxQuality.PROGRESSIVE, downsample)
        fun exact(lod: TileLod, downsample: Int) = GfxLevel(lod, GfxQuality.EXACT, downsample)
    }
}

/**
 * Incremental tile identity. col/row are GLOBAL indices of a fixed 512 screen-base pixel
 * grid; camera center is deliberately absent, so moving by half a screen reuses every
 * tile whose key stayed in the new visible window.
 */
data class TileKey(
    val snapshotEpoch: Int,
    val layer: TileLayerKind,
    val level: GfxLevel,
    val zoomBucket: Int,
    val col: Int,
    val row: Int,
)

const val TILE_SIZE_PX: Int = 512
const val TILE_CACHE_BUDGET_BYTES: Long = 250L * 1024L * 1024L

/** Global grid index for a coordinate in canonical base pixels (may be negative). */
fun tileIndexOf(basePixel: Double, tileSize: Int = TILE_SIZE_PX): Int {
    require(tileSize > 0)
    return floor(basePixel / tileSize.toDouble()).toInt()
}

data class TileCoord(val col: Int, val row: Int)

/**
 * Pure LRU cache. Actual size comes from [sizeOf] (production: bitmap.allocationByteCount).
 * Keys in the protected visible window (+1 ring) are never LRU-evicted; retainWindow
 * explicitly drops tiles outside the window. Budget is enforced BEFORE insertion.
 *
 * Thread-safe: the single render worker inserts/rejects results while the UI thread
 * peeks tiles for drawing and trims the window. [onEvict] is invoked outside the lock
 * for every value that leaves the cache (LRU victim, replaced value, remove, clear).
 */
class TileCache<T>(
    private val budgetBytes: Long = TILE_CACHE_BUDGET_BYTES,
    private val sizeOf: (T) -> Long,
    private val onEvict: (T) -> Unit = {},
) {
    private val lock = Any()
    private val entries = object : LinkedHashMap<TileKey, T>(16, 0.75f, true) {}
    private val protectedKeys = HashSet<TileKey>()
    private var bytesInternal: Long = 0L
    val bytes: Long get() = synchronized(lock) { bytesInternal }
    val size: Int get() = synchronized(lock) { entries.size }
    val keys: Set<TileKey> get() = synchronized(lock) { entries.keys.toSet() }

    fun peek(key: TileKey): T? = synchronized(lock) { entries[key] }
    fun get(key: TileKey): T? = synchronized(lock) { entries[key] }
    fun contains(key: TileKey): Boolean = synchronized(lock) { entries.containsKey(key) }

    /** Marks visible keys + [ring] as protected and drops tiles outside that window. */
    fun retainWindow(visible: Collection<TileCoord>, ring: Int = 1) {
        require(ring >= 0)
        val removed = ArrayList<T>()
        synchronized(lock) {
            if (visible.isEmpty()) {
                removed += entries.values
                entries.clear(); protectedKeys.clear(); bytesInternal = 0L
            } else {
                val minCol = visible.minOf { it.col } - ring
                val maxCol = visible.maxOf { it.col } + ring
                val minRow = visible.minOf { it.row } - ring
                val maxRow = visible.maxOf { it.row } + ring
                protectedKeys.clear()
                for (col in minCol..maxCol) for (row in minRow..maxRow) {
                    // Current pose is not part of the key, so protect all layers/levels that are
                    // within the rectangular neighbourhood; stale epochs/levels will fall out on rotate.
                    protectedKeys.addAll(entries.keys.filter { it.col == col && it.row == row })
                }
                val it = entries.entries.iterator()
                while (it.hasNext()) {
                    val e = it.next()
                    if (e.key.col !in minCol..maxCol || e.key.row !in minRow..maxRow) {
                        bytesInternal -= sizeOf(e.value).coerceAtLeast(0L)
                        removed += e.value
                        it.remove()
                    }
                }
                if (bytesInternal < 0L) bytesInternal = 0L
            }
        }
        removed.forEach(onEvict)
    }

    /**
     * Inserts a tile. If the value alone is larger than budget returns false.
     * LRU victims are removed until bytes+valueSize <= budget. If every candidate is
     * protected, returns false without modifying existing entries.
     */
    fun put(key: TileKey, value: T): Boolean {
        val valueSize = sizeOf(value).coerceAtLeast(0L)
        if (valueSize > budgetBytes) return false
        val evicted = ArrayList<T>()
        val accepted: Boolean
        synchronized(lock) {
            val old = entries.remove(key)
            if (old != null) bytesInternal -= sizeOf(old).coerceAtLeast(0L)
            val victims = ArrayList<Pair<TileKey, T>>()
            var projected = bytesInternal + valueSize
            for ((k, v) in entries) {
                if (projected <= budgetBytes) break
                if (k in protectedKeys) continue
                victims += k to v; projected -= sizeOf(v).coerceAtLeast(0L)
            }
            if (projected > budgetBytes) {
                // Cannot evict protected entries: restore replaced old entry and reject.
                if (old != null) entries[key] = old
                bytesInternal = entries.values.sumOf { sizeOf(it).coerceAtLeast(0L) }
                accepted = false
            } else {
                if (old != null && old !== value) evicted += old
                for ((k, v) in victims) {
                    entries.remove(k)
                    bytesInternal -= sizeOf(v).coerceAtLeast(0L)
                    evicted += v
                }
                entries[key] = value
                bytesInternal += valueSize
                if (bytesInternal < 0L) bytesInternal = 0L
                accepted = true
            }
        }
        evicted.forEach(onEvict)
        return accepted
    }

    fun remove(key: TileKey): T? {
        val removed = synchronized(lock) {
            val found = entries.remove(key)
            if (found != null) {
                bytesInternal -= sizeOf(found).coerceAtLeast(0L)
                protectedKeys.remove(key)
                if (bytesInternal < 0L) bytesInternal = 0L
            }
            found
        }
        if (removed != null) onEvict(removed)
        return removed
    }

    /** Removes every entry matching [predicate]; values are reported via [onEvict]. */
    fun removeWhere(predicate: (TileKey) -> Boolean): Int {
        val removed = ArrayList<T>()
        synchronized(lock) {
            val it = entries.entries.iterator()
            while (it.hasNext()) {
                val e = it.next()
                if (predicate(e.key)) {
                    bytesInternal -= sizeOf(e.value).coerceAtLeast(0L)
                    removed += e.value
                    it.remove()
                }
            }
            if (bytesInternal < 0L) bytesInternal = 0L
        }
        removed.forEach(onEvict)
        return removed.size
    }

    fun clear(): List<T> {
        val out = synchronized(lock) {
            val snapshot = entries.values.toList()
            entries.clear(); protectedKeys.clear(); bytesInternal = 0L
            snapshot
        }
        out.forEach(onEvict)
        return out
    }
}

/**
 * Iterative Douglas-Peucker for a flat [x0,y0,...] polyline. Tolerance is in the same
 * pixel units as points. Endpoints are always kept; input is not mutated.
 */
fun simplifyPolyline(points: FloatArray, tolerancePx: Double): FloatArray {
    require(points.size % 2 == 0) { "flat x,y array expected" }
    val n = points.size / 2
    if (n <= 2 || tolerancePx <= 0.0) return points.copyOf()
    val keep = BooleanArray(n); keep[0] = true; keep[n - 1] = true
    val starts = ArrayDeque<Int>(); val ends = ArrayDeque<Int>()
    starts.addLast(0); ends.addLast(n - 1)
    val tol = tolerancePx * tolerancePx
    while (starts.isNotEmpty()) {
        val last = ends.removeLast(); val first = starts.removeLast()
        if (last <= first + 1) continue
        val ax = points[first * 2].toDouble(); val ay = points[first * 2 + 1].toDouble()
        val bx = points[last * 2].toDouble(); val by = points[last * 2 + 1].toDouble()
        val dx = bx - ax; val dy = by - ay; val len2 = dx * dx + dy * dy
        var worst = -1; var worstD = -1.0
        for (i in first + 1 until last) {
            val px = points[i * 2].toDouble(); val py = points[i * 2 + 1].toDouble()
            val d = if (len2 == 0.0) {
                val ex = px - ax; val ey = py - ay; ex * ex + ey * ey
            } else {
                val cross = (px - ax) * dy - (py - ay) * dx
                cross * cross / len2
            }
            if (d > worstD) { worstD = d; worst = i }
        }
        if (worst > 0 && worstD > tol) {
            keep[worst] = true
            starts.addLast(first); ends.addLast(worst)
            starts.addLast(worst); ends.addLast(last)
        }
    }
    var count = 0; for (k in keep) if (k) count++
    val out = FloatArray(count * 2); var at = 0
    for (i in 0 until n) if (keep[i]) { out[at++] = points[i * 2]; out[at++] = points[i * 2 + 1] }
    return out
}

/**
 * Closed contour: a duplicated last point uses normal DP; otherwise split ring at the
 * point farthest from anchor0, simplify two halves and rejoin without duplicate anchor.
 */
fun simplifyContour(points: FloatArray, tolerancePx: Double): FloatArray {
    require(points.size % 2 == 0)
    val n = points.size / 2
    if (n <= 3 || tolerancePx <= 0.0) return points.copyOf()
    val firstX = points[0]; val firstY = points[1]
    val lastX = points[(n - 1) * 2]; val lastY = points[(n - 1) * 2 + 1]
    if (firstX == lastX && firstY == lastY) return simplifyPolyline(points, tolerancePx)
    var far = 1; var farD = -1.0
    for (i in 1 until n) {
        val dx = points[i * 2].toDouble() - firstX; val dy = points[i * 2 + 1].toDouble() - firstY
        val d = dx * dx + dy * dy; if (d > farD) { farD = d; far = i }
    }
    val a = simplifyPolyline(points.copyOfRange(0, (far + 1) * 2), tolerancePx)
    val tail = FloatArray((n - far + 1) * 2)
    System.arraycopy(points, far * 2, tail, 0, (n - far) * 2)
    tail[tail.size - 2] = firstX; tail[tail.size - 1] = firstY
    val b = simplifyPolyline(tail, tolerancePx)
    val out = FloatArray(a.size + b.size - 2)
    System.arraycopy(a, 0, out, 0, a.size - 2)
    System.arraycopy(b, 0, out, a.size - 2, b.size)
    return out
}
