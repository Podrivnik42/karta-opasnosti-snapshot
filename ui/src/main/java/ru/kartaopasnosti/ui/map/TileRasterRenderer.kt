package ru.kartaopasnosti.ui.map

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import kotlin.math.ceil

/** World-space polyline/contour. Closed contours are stroked with round joins/caps. */
data class TileShape(
    val points: FloatArray,
    val color: Int,
    val strokeWidthPx: Float,
    val closed: Boolean = false,
    /** Non-null turns this shape into a filled polygon (holes are cut with EVEN_ODD). */
    val fillColor: Int? = null,
    /** Inner rings of a filled polygon; projected without DP to keep the fill exact. */
    val holes: List<FloatArray> = emptyList(),
)

/** Projects world coordinates to canonical base-screen pixels (before tile origin subtraction). */
fun interface TileProjection { fun project(x: Float, y: Float): FloatArray }

data class TileDrawCommand(
    val points: FloatArray,
    val color: Int,
    val strokeWidthPx: Float,
    val closed: Boolean,
    val holes: List<FloatArray> = emptyList(),
    val fillColor: Int? = null,
)

data class TileCommandStats(
    val sourceShapes: Int,
    val culledBeforeProjection: Int,
    val projectedShapes: Int,
    val sourceVertices: Int,
    val keptVertices: Int,
)

data class TileCommands(val commands: List<TileDrawCommand>, val stats: TileCommandStats)

/**
 * Pure Stage3 geometry pass: bounds-cull in WORLD space before projecting vertices,
 * then DP in tile-local pixel coordinates. Tolerance comes from GfxLevel (progressive
 * coarse, exact fine). Endpoints/closure are preserved by simplifyPolyline/Contour.
 */
fun buildTileCommands(
    shapes: List<TileShape>,
    originX: Int,
    originY: Int,
    tileSize: Int,
    level: GfxLevel,
    projection: TileProjection,
): TileCommands {
    require(tileSize > 0)
    val tolerance = if (level.quality == GfxQuality.PROGRESSIVE) level.lod.progressiveTolerancePx else level.lod.tolerancePx
    val out = ArrayList<TileDrawCommand>()
    var culled = 0; var projected = 0; var sourceVertices = 0; var keptVertices = 0
    for (shape in shapes) {
        val n = shape.points.size / 2
        if (n < 2) continue
        sourceVertices += n + shape.holes.sumOf { it.size / 2 }
        // World AABB corners projected only (4 projections), NOT every vertex yet.
        var minX = Float.POSITIVE_INFINITY; var maxX = Float.NEGATIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY; var maxY = Float.NEGATIVE_INFINITY
        for (i in 0 until n) {
            val x = shape.points[i * 2]; val y = shape.points[i * 2 + 1]
            if (x < minX) minX = x; if (x > maxX) maxX = x
            if (y < minY) minY = y; if (y > maxY) maxY = y
        }
        var sMinX = Float.POSITIVE_INFINITY; var sMaxX = Float.NEGATIVE_INFINITY
        var sMinY = Float.POSITIVE_INFINITY; var sMaxY = Float.NEGATIVE_INFINITY
        for ((wx, wy) in listOf(minX to minY, minX to maxY, maxX to minY, maxX to maxY)) {
            val s = projection.project(wx, wy)
            if (s[0] < sMinX) sMinX = s[0]; if (s[0] > sMaxX) sMaxX = s[0]
            if (s[1] < sMinY) sMinY = s[1]; if (s[1] > sMaxY) sMaxY = s[1]
        }
        val pad = shape.strokeWidthPx + tolerance + 2f
        if (sMaxX + pad < originX || sMinX - pad > originX + tileSize ||
            sMaxY + pad < originY || sMinY - pad > originY + tileSize) { culled++; continue }
        val local = FloatArray(n * 2)
        for (i in 0 until n) {
            val s = projection.project(shape.points[i * 2], shape.points[i * 2 + 1])
            local[i * 2] = s[0] - originX; local[i * 2 + 1] = s[1] - originY
        }
        val isFill = shape.fillColor != null
        // Fill rings must keep their exact shape/winding; DP is for stroke polylines only.
        val simplified = if (isFill) local else if (shape.closed) simplifyContour(local, tolerance) else simplifyPolyline(local, tolerance)
        if (simplified.size < 4) continue
        val localHoles = if (isFill && shape.holes.isNotEmpty()) shape.holes.mapNotNull { hole ->
            if (hole.size < 6) return@mapNotNull null
            val flat = FloatArray(hole.size)
            var i = 0
            while (i + 1 < hole.size) {
                val s = projection.project(hole[i], hole[i + 1])
                flat[i] = s[0] - originX; flat[i + 1] = s[1] - originY
                i += 2
            }
            flat
        } else emptyList()
        projected++; keptVertices += simplified.size / 2 + localHoles.sumOf { it.size / 2 }
        out += TileDrawCommand(simplified, shape.color, shape.strokeWidthPx, shape.closed, localHoles, shape.fillColor)
    }
    return TileCommands(out, TileCommandStats(shapes.size, culled, projected, sourceVertices, keptVertices))
}

/**
 * Android rasterizer for ONE 512×512 transparent ARGB tile. Culling/DP happen in
 * [buildTileCommands]; Canvas receives only already-local simplified paths.
 */
fun renderTile(
    shapes: List<TileShape>,
    originX: Int,
    originY: Int,
    level: GfxLevel,
    projection: TileProjection,
    tileSize: Int = TILE_SIZE_PX,
    backgroundColor: Int = 0,
    config: Bitmap.Config = Bitmap.Config.ARGB_8888,
): Pair<Bitmap, TileCommandStats> {
    val bitmap = Bitmap.createBitmap(tileSize, tileSize, config)
    bitmap.eraseColor(backgroundColor) // 2Б-27 BASE: opaque black (RGB565) as the original raster
    val commands = buildTileCommands(shapes, originX, originY, tileSize, level, projection)
    if (commands.commands.isNotEmpty()) {
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND
        }
        for (cmd in commands.commands) {
            val path = Path(); path.moveTo(cmd.points[0], cmd.points[1])
            var i = 2; while (i + 1 < cmd.points.size) { path.lineTo(cmd.points[i], cmd.points[i + 1]); i += 2 }
            for (hole in cmd.holes) {
                if (hole.size < 6) continue
                path.moveTo(hole[0], hole[1])
                var j = 2
                while (j + 1 < hole.size) { path.lineTo(hole[j], hole[j + 1]); j += 2 }
                path.close()
            }
            if (cmd.closed) path.close()
            if (cmd.holes.isNotEmpty()) path.fillType = Path.FillType.EVEN_ODD
            val fillColor = cmd.fillColor
            if (fillColor != null) {
                paint.style = Paint.Style.FILL
                paint.color = fillColor
                canvas.drawPath(path, paint)
            }
            if (cmd.strokeWidthPx > 0f && (fillColor == null || cmd.color != 0)) {
                paint.style = Paint.Style.STROKE
                paint.color = cmd.color
                paint.strokeWidth = cmd.strokeWidthPx
                canvas.drawPath(path, paint)
            }
        }
    }
    return bitmap to commands.stats
}

/** Pixel bounds of non-transparent pixels; empty tile returns null (test helper). */
fun Bitmap.nonTransparentBounds(): IntArray? {
    val w = width; val h = height; val px = IntArray(w * h)
    getPixels(px, 0, w, 0, 0, w, h)
    var l = w; var t = h; var r = -1; var b = -1
    for (y in 0 until h) for (x in 0 until w) if ((px[y * w + x] ushr 24) != 0) {
        if (x < l) l = x; if (x > r) r = x; if (y < t) t = y; if (y > b) b = y
    }
    return if (r < 0) null else intArrayOf(l, t, r, b)
}
