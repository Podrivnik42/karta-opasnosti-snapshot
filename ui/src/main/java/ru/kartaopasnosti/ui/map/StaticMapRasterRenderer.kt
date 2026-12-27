package ru.kartaopasnosti.ui.map

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path

/** Д-20.1: Android Bitmap-рендер четырёх статических слоёв в экранных координатах. */
class AndroidStaticRasterCache(private val maxBytes: Long = 32L * 1024L * 1024L) {
    private val entries = object : LinkedHashMap<MapRasterKey, Bitmap>(8, 0.75f, true) {}
    val sizeBytes: Long get() = entries.values.sumOf { it.byteCount.toLong() }
    fun retainViewport(epoch: Int, zoomBucket: Int, gridX: Int, gridY: Int) {
        entries.keys.removeAll { it.snapshotEpoch != epoch || it.zoomBucket != zoomBucket || it.gridX != gridX || it.gridY != gridY }
    }
    fun get(key: MapRasterKey): Bitmap? = entries[key]
    fun put(key: MapRasterKey, bitmap: Bitmap) {
        if (bitmap.byteCount.toLong() > maxBytes) { bitmap.recycle(); return }
        entries[key] = bitmap
        while (sizeBytes > maxBytes) {
            val it = entries.entries.iterator()
            val oldest = it.next()
            it.remove()
            oldest.value.recycle()
        }
    }
    fun clear() { entries.values.forEach { it.recycle() }; entries.clear() }
}

object StaticMapRasterRenderer {
    fun render(
        width: Int, height: Int, density: Float,
        model: MapCameraModel, pose: CameraPose, world: WorldMap,
        landFills: List<Int>, monitoredOutline: Int, unmonitoredFill: Int, unmonitoredOutline: Int,
        roads: ProjectedRoads?, selectedRouteRef: String?, transientRouteRef: String?,
        rivers: Rivers?, cityBoundaries: CityBoundaries?, settlements: CityDirectory?,
        roadVisible: Boolean, roadColor: Int,
    ): Bitmap? {
        if (width <= 0 || height <= 0) return null
        return runCatching {
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            fun screenPath(rings: List<FloatArray>, close: Boolean = true): Path {
                val p = Path()
                rings.forEach { flat ->
                    if (flat.size < 4) return@forEach
                    var first = true; var i = 0
                    while (i + 1 < flat.size) {
                        val s = model.worldToScreen(MapPoint(flat[i].toDouble(), flat[i + 1].toDouble()), pose)
                        if (first) { p.moveTo(s.x, s.y); first = false } else p.lineTo(s.x, s.y)
                        i += 2
                    }
                    if (close) p.close()
                }
                return p
            }
            fun paint(color: Int, style: Paint.Style, strokeDp: Float? = null): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color; this.style = style
                if (strokeDp != null) { strokeWidth = strokeDp * density; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND }
            }
            // Регионы: заливка и контуры — фоновая основа.
            val regionPaths = world.regions.associate { it.code to screenPath(it.polygons.flatMap { poly -> poly.rings }) }
            world.regions.forEachIndexed { index, region ->
                val p = regionPaths[region.code] ?: return@forEachIndexed
                canvas.drawPath(p, paint(if (region.monitored) landFills[index % landFills.size] else unmonitoredFill, Paint.Style.FILL))
            }
            world.regions.forEach { region ->
                val p = regionPaths[region.code] ?: return@forEach
                canvas.drawPath(p, paint(if (region.monitored) monitoredOutline else unmonitoredOutline, Paint.Style.STROKE, if (region.monitored) 0.7f else 0.85f))
            }
            // Федеральные трассы (невыбранные; выбранная/временная — динамические).
            if (roads != null && roadVisible) {
                roads.routes.forEach { route ->
                    if (route.ref == selectedRouteRef || route.ref == transientRouteRef) return@forEach
                    val p = screenPath(route.paths, close = false)
                    canvas.drawPath(p, paint(roadColor, Paint.Style.STROKE, 1.0f))
                }
            }
            // Реки.
            if (rivers != null) {
                visibleRiverFeatures(rivers, model, pose, width.toFloat(), height.toFloat()).forEach { river ->
                    val p = screenPath(river.paths, close = false)
                    canvas.drawPath(p, paint(android.graphics.Color.argb(if (river.major) 148 else 107, 0x5D, 0x8F, 0xBA), Paint.Style.STROKE, riverLineWidthDp(river.major)))
                }
            }
            // Границы городов: заливка + контур.
            if (cityBoundaries != null && settlements != null) {
                visibleCityBoundaries(cityBoundaries, settlements, model, pose, width.toFloat(), height.toFloat()).forEach { boundary ->
                    val p = screenPath(boundary.rings)
                    canvas.drawPath(p, paint(android.graphics.Color.argb(20, 0x8F, 0xA8, 0xBC), Paint.Style.FILL))
                    canvas.drawPath(p, paint(android.graphics.Color.argb(148, 0x8F, 0xA8, 0xBC), Paint.Style.STROKE, 1.4f))
                }
            }
            bitmap
        }.getOrNull()
    }
}
