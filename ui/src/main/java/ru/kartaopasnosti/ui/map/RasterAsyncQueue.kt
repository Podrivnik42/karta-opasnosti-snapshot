package ru.kartaopasnosti.ui.map

/** Правка 25 / Д-23: цель фоновой генерации растра (текущая или упреждающая). */
data class RasterPrefetchTarget(
    val key: MapRasterKey,
    val basePose: CameraPose,
    val marginPx: Int,
    val reason: String,
)

/**
 * Планировщик ограниченного prefetch. Чистая логика без Android:
 * приоритет zoom N+1 → N-1 → соседние ячейки панорамирования.
 */
class RasterTaskQueue(private val maxPrefetch: Int = 2) {
    private val queued = LinkedHashSet<MapRasterKey>()
    private val active = LinkedHashSet<MapRasterKey>()
    var cancelled: Int = 0; private set
    val queuedCount: Int get() = queued.size
    val activeCount: Int get() = active.size

    fun submit(target: RasterPrefetchTarget, current: MapRasterKey): Boolean {
        if (target.key == current) return false
        if (target.key in queued || target.key in active) return false
        if (queued.size + active.size >= maxPrefetch) {
            val dropped = queued.firstOrNull() ?: return false
            queued.remove(dropped); cancelled++
        }
        queued += target.key
        return true
    }

    fun startNext(): MapRasterKey? {
        val key = queued.firstOrNull() ?: return null
        queued.remove(key); active += key; return key
    }

    fun finish(key: MapRasterKey) { active.remove(key) }

    /** Смена текущего ключа отменяет устаревшие queued-задачи; активная завершится и будет отброшена. */
    fun onCurrentChanged(current: MapRasterKey) {
        val it = queued.iterator()
        while (it.hasNext()) if (it.next() != current) { it.remove(); cancelled++ }
        queued.remove(current)
    }
}

/** Упреждающие цели: zoom ±1 и четыре направления панорамирования (приоритет по списку). */
fun rasterPrefetchTargets(
    currentKey: MapRasterKey,
    currentPose: CameraPose,
    overviewScale: Double,
    worldBounds: MapBounds,
    overscanPx: Int = RASTER_OVERSCAN_PX,
): List<RasterPrefetchTarget> {
    val out = ArrayList<RasterPrefetchTarget>()
    fun add(bucket: Int, cx: Double, cy: Double, reason: String) {
        if (bucket < 0 || bucket > 12) return
        val (gx, gy) = rasterGridFor(bucket, cx, cy, overviewScale)
        val key = MapRasterKey(currentKey.snapshotEpoch, bucket, gx, gy)
        if (key == currentKey) return
        val margin = if (bucket <= 0) 0 else overscanPx
        val pose = rasterBasePose(bucket, cx, cy, overviewScale, worldBounds)
        out += RasterPrefetchTarget(key, pose, margin, reason)
    }
    val b = currentKey.zoomBucket
    // Р-26.2: N+1 → направления свайпа → N-1. Приоритет направлений выше
    // дальнего zoom-out; через один фоновый слот LRU=1 готовим pan-соседа.
    add(b + 1, currentPose.centerX, currentPose.centerY, "zoom_in")
    val cell = rasterCellWorld(b.coerceAtLeast(1), overviewScale)
    add(b, currentPose.centerX + cell, currentPose.centerY, "pan_right")
    add(b, currentPose.centerX - cell, currentPose.centerY, "pan_left")
    add(b, currentPose.centerX, currentPose.centerY + cell, "pan_down")
    add(b, currentPose.centerX, currentPose.centerY - cell, "pan_up")
    add(b - 1, currentPose.centerX, currentPose.centerY, "zoom_out")
    return out.distinctBy { it.key }
}
