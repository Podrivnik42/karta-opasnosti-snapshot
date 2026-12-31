package ru.kartaopasnosti.ui.map

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import kotlin.math.ceil
import kotlin.math.abs

/** Готовый статический слой: bitmap в канонической base-pose плюс размер полей. */
data class RasterLayer(
    val bitmap: Bitmap,
    val basePose: CameraPose,
    val marginPx: Int,
    /** 1 — bitmap в пикселях base-экрана; 2 — уменьшенный в 2 раза fallback обзора. */
    val downsample: Int = 1,
    /** Готовые растровые маски динамических векторных слоёв; Path в кадре не рисуется. */
    val activeOverlay: VectorOverlayLayer? = null,
    val earlyOverlay: VectorOverlayLayer? = null,
    /** Выбранные регионы/карточка/подсветка трасс — тоже offscreen Bitmap. */
    val selectionOverlay: VectorOverlayLayer? = null,
)

/** Прозрачный offscreen-растр векторного слоя в той же base-pose, что и основной RasterLayer. */
data class VectorOverlayLayer(
    val bitmap: Bitmap,
    val basePose: CameraPose,
    val marginPx: Int,
    val downsample: Int = RASTER_STATIC_DOWNSAMPLE,
)

fun VectorOverlayLayer.recycle() {
    if (!bitmap.isRecycled) bitmap.recycle()
}

/** Р-26.3 memory: base-растр рендерится в половинном разрешении и тянется ×2 в draw-фазе. */
const val RASTER_STATIC_DOWNSAMPLE: Int = 2

/** Освобождает SOFTWARE-буфер базовой статики; повторный вызов безопасен. */
fun RasterLayer.recycle() {
    if (!bitmap.isRecycled) bitmap.recycle()
    activeOverlay?.recycle()
    earlyOverlay?.recycle()
    selectionOverlay?.recycle()
}

/** Д-20.1/Д-20.6: Android Bitmap-рендер статических слоёв в экранных координатах base-pose. */
class AndroidStaticRasterCache(private val maxBytes: Long = 32L * 1024L * 1024L) {
    private val entries = object : LinkedHashMap<MapRasterKey, RasterLayer>(8, 0.75f, true) {}
    val sizeBytes: Long get() = entries.values.sumOf { it.bitmap.byteCount.toLong() }
    fun retainViewport(epoch: Int, zoomBucket: Int, gridX: Int, gridY: Int) {
        entries.keys.removeAll { it.snapshotEpoch != epoch || it.zoomBucket != zoomBucket || it.gridX != gridX || it.gridY != gridY }
    }
    fun get(key: MapRasterKey): RasterLayer? = entries[key]
    fun put(key: MapRasterKey, layer: RasterLayer) {
        if (layer.bitmap.byteCount.toLong() > maxBytes) { layer.bitmap.recycle(); return }
        entries[key] = layer
        while (sizeBytes > maxBytes) {
            val it = entries.entries.iterator()
            val oldest = it.next()
            it.remove()
            oldest.value.bitmap.recycle()
        }
    }
    fun clear() { entries.values.forEach { it.bitmap.recycle() }; entries.clear() }
}

object StaticMapRasterRenderer {
    /**
     * F12: один раз рисует заливку и контур векторного слоя в прозрачный ARGB-bitmap
     * в канонической base-pose. Дальше слой живёт только как изображение под аффинной
     * матрицей камеры и перерисовывается лишь при смене данных/зум-бакета/сетки.
     */
    fun renderVectorOverlay(
        width: Int,
        height: Int,
        density: Float,
        model: MapCameraModel,
        pose: CameraPose,
        world: WorldMap,
        regionCodes: List<String>,
        fillColor: Int,
        strokeColor: Int,
        strokeDp: Float,
        marginPx: Int = RASTER_OVERSCAN_PX,
        downsample: Int = RASTER_STATIC_DOWNSAMPLE,
    ): VectorOverlayLayer? {
        if (width <= 0 || height <= 0 || regionCodes.isEmpty()) return null
        return runCatching {
            val ds = downsample.coerceAtLeast(1)
            val bitmap = Bitmap.createBitmap(
                ceil((width + marginPx * 2).toDouble() / ds).toInt(),
                ceil((height + marginPx * 2).toDouble() / ds).toInt(),
                Bitmap.Config.ARGB_8888,
            )
            val canvas = Canvas(bitmap)
            canvas.save()
            canvas.scale(1f / ds, 1f / ds)
            canvas.translate(marginPx.toFloat(), marginPx.toFloat())
            val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = fillColor
                style = Paint.Style.FILL
            }
            val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = strokeColor
                style = Paint.Style.STROKE
                strokeWidth = strokeDp * density
                strokeJoin = Paint.Join.ROUND
                strokeCap = Paint.Cap.ROUND
            }
            regionCodes.distinct().forEach { code ->
                val region = world.region(code) ?: return@forEach
                val p = Path()
                region.polygons.flatMap { it.rings }.forEach { flat ->
                    if (flat.size < 4) return@forEach
                    var first = true
                    var i = 0
                    while (i + 1 < flat.size) {
                        val s = model.worldToScreen(MapPoint(flat[i].toDouble(), flat[i + 1].toDouble()), pose)
                        if (first) {
                            p.moveTo(s.x, s.y)
                            first = false
                        } else {
                            p.lineTo(s.x, s.y)
                        }
                        i += 2
                    }
                    p.close()
                }
                canvas.drawPath(p, fill)
                canvas.drawPath(p, stroke)
            }
            canvas.restore()
            VectorOverlayLayer(bitmap, pose, marginPx, ds)
        }.getOrNull()
    }

    /**
     * 2Б-27: селективные векторные слои (выбранные регионы, карточка региона)
     * также рисуются один раз в прозрачный offscreen Bitmap. В основном Canvas
     * остаётся только drawImage. Трассы живут в отдельном лёгком route-overlay.
     */
    fun renderSelectionOverlay(
        width: Int,
        height: Int,
        density: Float,
        model: MapCameraModel,
        pose: CameraPose,
        world: WorldMap,
        selectedRegionCodes: List<String>,
        regionCardHighlightCode: String?,
        selectedOutlineColor: Int,
        cardShadowColor: Int,
        cardColor: Int,
        marginPx: Int = RASTER_OVERSCAN_PX,
        downsample: Int = RASTER_STATIC_DOWNSAMPLE,
    ): VectorOverlayLayer? {
        if (width <= 0 || height <= 0) return null
        if (selectedRegionCodes.isEmpty() && regionCardHighlightCode == null) return null
        return runCatching {
            val ds = downsample.coerceAtLeast(1)
            val bitmap = Bitmap.createBitmap(
                ceil((width + marginPx * 2).toDouble() / ds).toInt(),
                ceil((height + marginPx * 2).toDouble() / ds).toInt(),
                Bitmap.Config.ARGB_8888,
            )
            val canvas = Canvas(bitmap)
            canvas.save()
            canvas.scale(1f / ds, 1f / ds)
            canvas.translate(marginPx.toFloat(), marginPx.toFloat())
            fun regionPath(region: RegionShape): Path {
                val p = Path()
                region.polygons.flatMap { it.rings }.forEach { flat ->
                    if (flat.size < 4) return@forEach
                    var first = true
                    var i = 0
                    while (i + 1 < flat.size) {
                        val s = model.worldToScreen(MapPoint(flat[i].toDouble(), flat[i + 1].toDouble()), pose)
                        if (first) { p.moveTo(s.x, s.y); first = false } else p.lineTo(s.x, s.y)
                        i += 2
                    }
                    p.close()
                }
                return p
            }
            fun stroke(color: Int, widthPx: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color
                style = Paint.Style.STROKE
                strokeWidth = widthPx
                strokeJoin = Paint.Join.ROUND
                strokeCap = Paint.Cap.ROUND
            }
            for (code in selectedRegionCodes.distinct()) {
                val region = world.region(code) ?: continue
                canvas.drawPath(regionPath(region), stroke(selectedOutlineColor, 2.6f * density))
            }
            regionCardHighlightCode?.let { code ->
                world.region(code)?.let { region ->
                    val path = regionPath(region)
                    canvas.drawPath(path, stroke(cardShadowColor, 5.4f * density))
                    canvas.drawPath(path, stroke(cardColor, 3.2f * density))
                }
            }
            canvas.restore()
            VectorOverlayLayer(bitmap, pose, marginPx, ds)
        }.getOrNull()
    }

    /**
     * 2Б-29 D3 / TZ-CONT-0129: лёгкий отдельный слой мультивыбора трасс. Рендерит только
     * полилинии выбранных трасс, вне тайловой очереди и вне пересборки
     * base/active/early overlay. Возвращает прозрачный bitmap под матрицей камеры.
     */
    fun renderRouteHighlightOverlay(
        width: Int,
        height: Int,
        density: Float,
        model: MapCameraModel,
        pose: CameraPose,
        roads: ProjectedRoads?,
        selectedRouteRefs: Collection<String>,
        roadShadowColor: Int,
        selectedRoadColor: Int,
        marginPx: Int = RASTER_OVERSCAN_PX,
        downsample: Int = RASTER_STATIC_DOWNSAMPLE,
    ): VectorOverlayLayer? {
        if (width <= 0 || height <= 0) return null
        val highlights = roadHighlights(selectedRouteRefs)
        if (roads == null || highlights.isEmpty()) return null
        return runCatching {
            val ds = downsample.coerceAtLeast(1)
            val bitmap = Bitmap.createBitmap(
                ceil((width + marginPx * 2).toDouble() / ds).toInt(),
                ceil((height + marginPx * 2).toDouble() / ds).toInt(),
                Bitmap.Config.ARGB_8888,
            )
            val canvas = Canvas(bitmap)
            canvas.save()
            canvas.scale(1f / ds, 1f / ds)
            canvas.translate(marginPx.toFloat(), marginPx.toFloat())
            fun stroke(color: Int, widthPx: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color
                style = Paint.Style.STROKE
                strokeWidth = widthPx
                strokeJoin = Paint.Join.ROUND
                strokeCap = Paint.Cap.ROUND
            }
            // D3: координаты трасс вне viewport на максимальном зуме могут быть
            // миллионами пикселей. Клиппим каждый отрезок к области bitmap+margin,
            // иначе Canvas тратит сотни миллисекунд на гигантские Path bounds.
            val clipLeft = -marginPx.toFloat()
            val clipTop = -marginPx.toFloat()
            val clipRight = (width + marginPx).toFloat()
            val clipBottom = (height + marginPx).toFloat()
            fun outCode(x: Float, y: Float): Int {
                var code = 0
                if (x < clipLeft) code = code or 1 else if (x > clipRight) code = code or 2
                if (y < clipTop) code = code or 4 else if (y > clipBottom) code = code or 8
                return code
            }
            val clipped = FloatArray(4)
            fun clipSegment(x0: Float, y0: Float, x1: Float, y1: Float): Boolean {
                var ax = x0; var ay = y0; var bx = x1; var by = y1
                var ca = outCode(ax, ay); var cb = outCode(bx, by)
                while (true) {
                    if ((ca or cb) == 0) {
                        clipped[0] = ax; clipped[1] = ay; clipped[2] = bx; clipped[3] = by
                        return true
                    }
                    if ((ca and cb) != 0) return false
                    val out = if (ca != 0) ca else cb
                    var nx = ax; var ny = ay
                    if ((out and 3) != 0) {
                        if (bx == ax) return false
                        nx = if ((out and 1) != 0) clipLeft else clipRight
                        ny = ay + (by - ay) * (nx - ax) / (bx - ax)
                    } else {
                        if (by == ay) return false
                        ny = if ((out and 4) != 0) clipTop else clipBottom
                        nx = ax + (bx - ax) * (ny - ay) / (by - ay)
                    }
                    if (out == ca) { ax = nx; ay = ny; ca = outCode(ax, ay) }
                    else { bx = nx; by = ny; cb = outCode(bx, by) }
                }
            }
            for (highlight in highlights) {
                val route = roads.find(highlight.ref) ?: continue
                val path = Path()
                for (flat in route.paths) {
                    if (flat.size < 4) continue
                    var penDown = false
                    var endX = 0f; var endY = 0f
                    var i = 0
                    while (i + 1 < flat.size) {
                        if (i + 3 < flat.size) {
                            val s0 = model.worldToScreen(MapPoint(flat[i].toDouble(), flat[i + 1].toDouble()), pose)
                            val s1 = model.worldToScreen(MapPoint(flat[i + 2].toDouble(), flat[i + 3].toDouble()), pose)
                            if (clipSegment(s0.x, s0.y, s1.x, s1.y)) {
                                val x0 = clipped[0]; val y0 = clipped[1]
                                val x1 = clipped[2]; val y1 = clipped[3]
                                if (!penDown || abs(endX - x0) > 0.5f || abs(endY - y0) > 0.5f) {
                                    path.moveTo(x0, y0)
                                }
                                path.lineTo(x1, y1)
                                endX = x1; endY = y1
                                penDown = true
                            } else {
                                penDown = false
                            }
                        }
                        i += 2
                    }
                }
                if (!path.isEmpty) {
                    canvas.drawPath(path, stroke(roadShadowColor, (roadLineWidthDp(true) + 2.2f) * density))
                    canvas.drawPath(path, stroke(selectedRoadColor, roadLineWidthDp(true) * density))
                }
            }
            canvas.restore()
            VectorOverlayLayer(bitmap, pose, marginPx, ds)
        }.getOrNull()
    }

    fun render(
        width: Int, height: Int, density: Float,
        model: MapCameraModel, pose: CameraPose, world: WorldMap,
        landFills: List<Int>, monitoredOutline: Int, unmonitoredFill: Int, unmonitoredOutline: Int,
        roads: ProjectedRoads?,
        cityBoundaries: CityBoundaries?, settlements: CityDirectory?,
        roadVisible: Boolean, roadColor: Int,
        stateBorderShadow: Int = android.graphics.Color.argb(235, 6, 16, 26),
        stateBorder: Int = android.graphics.Color.argb(255, 255, 213, 74),
        marginPx: Int = RASTER_OVERSCAN_PX,
        downsample: Int = RASTER_STATIC_DOWNSAMPLE,
    ): Bitmap? {
        if (width <= 0 || height <= 0) return null
        return runCatching {
            // Р-26.3: RGB_565 — вдвое меньше памяти на bitmap; карта статичная,
            // прозрачность не требуется (непокрытые пиксели фон рисуются под слоем).
            val ds = downsample.coerceAtLeast(1)
            val bitmap = Bitmap.createBitmap(
                ceil((width + marginPx * 2).toDouble() / ds).toInt(),
                ceil((height + marginPx * 2).toDouble() / ds).toInt(),
                Bitmap.Config.RGB_565,
            )
            val canvas = Canvas(bitmap)
            canvas.save()
            // В bitmap-координатах base-экран уменьшен в ds раз; поля тоже.
            canvas.scale(1f / ds, 1f / ds)
            canvas.translate(marginPx.toFloat(), marginPx.toFloat())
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
            // Этап 2б: все федеральные трассы — один общий Path-композит в базовом
            // software-слое (только выше порога 80%). Выбранные трассы дополнительно
            // подсвечиваются синим отдельным лёгким overlay на любом зуме.
            if (roads != null && roadVisible) {
                val roadsPath = Path()
                roads.routes.forEach { route ->
                    route.paths.forEach { flat ->
                        var i = 0
                        var first = true
                        while (i + 1 < flat.size) {
                            val s = model.worldToScreen(
                                MapPoint(flat[i].toDouble(), flat[i + 1].toDouble()), pose,
                            )
                            if (first) {
                                roadsPath.moveTo(s.x, s.y)
                                first = false
                            } else {
                                roadsPath.lineTo(s.x, s.y)
                            }
                            i += 2
                        }
                    }
                }
                canvas.drawPath(roadsPath, paint(roadColor, Paint.Style.STROKE, 1.0f))
            }
            // Реки намеренно НЕ рисуются в основном растре: это отдельный
            // прозрачный SOFTWARE-буфер SoftwareRiverOverlayRenderer.
            // Границы городов: заливка + контур.
            if (cityBoundaries != null && settlements != null) {
                visibleCityBoundaries(cityBoundaries, settlements, model, pose, width.toFloat(), height.toFloat()).forEach { boundary ->
                    val p = screenPath(boundary.rings)
                    canvas.drawPath(p, paint(android.graphics.Color.argb(20, 0x8F, 0xA8, 0xBC), Paint.Style.FILL))
                    canvas.drawPath(p, paint(android.graphics.Color.argb(148, 0x8F, 0xA8, 0xBC), Paint.Style.STROKE, 1.4f))
                }
            }
            // Этап 2в: госграница РФ (1648 колец) — статика единого software-слоя,
            // а не отдельный hardware graphicsLayer/Offscreen. Два Stroke-прохода
            // по одному Path выполняются только при пересборке буфера.
            val borderPath = world.rfBorder?.let { border -> screenPath(border.rings) }
            if (borderPath != null) {
                canvas.drawPath(borderPath, paint(stateBorderShadow, Paint.Style.STROKE, 4.8f))
                canvas.drawPath(borderPath, paint(stateBorder, Paint.Style.STROKE, 2.4f))
            }
            canvas.restore()
            bitmap
        }.getOrNull()
    }
}
