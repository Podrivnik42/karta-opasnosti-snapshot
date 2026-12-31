package ru.kartaopasnosti.ui.map

import android.util.Log
import java.util.Locale

/** F14F per-tile performance counters (captured via `adb logcat -s KartaTilePerf`). */
object TilePerfLog {
    private const val TAG = "KartaTilePerf"

    fun tile(
        task: TileTask,
        zone: String,
        elapsedMs: Long,
        stats: TileCommandStats,
        bitmapBytes: Long,
    ) {
        Log.i(
            TAG,
            "tile zone=$zone layer=${task.key.layer} q=${task.key.level.quality} " +
                "lod=${task.key.level.lod} bucket=${task.key.zoomBucket} col=${task.key.col} row=${task.key.row} " +
                "originX=${task.originX} originY=${task.originY} ms=$elapsedMs " +
                "src=${stats.sourceShapes} culled=${stats.culledBeforeProjection} projected=${stats.projectedShapes} " +
                "srcV=${stats.sourceVertices} keptV=${stats.keptVertices} bytes=$bitmapBytes",
        )
    }

    fun cache(size: Int, bytes: Long, bucket: Int?) {
        Log.i(TAG, "cache size=$size bytes=$bytes bucket=$bucket")
    }

    fun roads(bucket: Int, visible: Boolean, roadShapes: Int) {
        Log.i(TAG, "roads bucket=$bucket visible=$visible roadShapes=$roadShapes")
    }

    fun rivers(bucket: Int, visible: Boolean, riverShapes: Int) {
        Log.i(TAG, "rivers bucket=$bucket visible=$visible riverShapes=$riverShapes")
    }

    fun route(
        selected: List<String>,
        focusRef: String?,
        elapsedMs: Long,
        bytes: Long,
        sinceTapMs: Long? = null,
        reused: Boolean = false,
    ) {
        Log.i(
            TAG,
            "route selected=${selected.joinToString(",").ifEmpty { "-" }} " +
                "count=${selected.size} focus=${focusRef ?: "-"} ms=$elapsedMs bytes=$bytes" +
                (sinceTapMs?.let { " sinceTapMs=$it" } ?: "") +
                (if (reused) " reused=true" else ""),
        )
    }

    /** Exact camera pose snapshot for reproducible same-pose comparison with the original. */
    fun pose(
        logZoom: Float,
        centerX: Double,
        centerY: Double,
        width: Float,
        height: Float,
        bucket: Int,
    ) {
        Log.i(
            TAG,
            String.format(
                Locale.US,
                "pose logZoom=%.5f centerX=%.6f centerY=%.6f width=%.1f height=%.1f bucket=%d",
                logZoom, centerX, centerY, width, height, bucket,
            ),
        )
    }
}
