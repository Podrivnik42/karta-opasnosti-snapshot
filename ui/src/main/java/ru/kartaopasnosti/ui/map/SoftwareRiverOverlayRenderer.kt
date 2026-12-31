package ru.kartaopasnosti.ui.map

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import kotlin.math.ceil

/**
 * Р-26.3 / SOFT-OVERLAY: реки рендерятся ОДИН РАЗ программным android.graphics.Canvas
 * в прозрачный offscreen-bitmap. Это не аппаратный композиторский Offscreen GL:
 * память живёт в Bitmap heap (ARGB_8888), а не в аппаратных текстурах композитора.
 *
 * Этап 2а: все линии рек заранее сливаются в ОБЩИЙ Path-композит (два стилевых
 * под-Path: магистрали и притоки — разная толщина/альфа одного Paint не выразить).
 * Вместо 151 Path/151 drawPath на буфер приходится 2 Path и 2 drawPath.
 * В горячем кадре — только один drawImage готового буфера.
 *
 * Буфер меньше base-экрана в [RIVER_OVERLAY_DOWNSAMPLE] раз. Полный охват
 * viewport+15% overscan сохраняется. Владелец буфера — отдельный [RiverMask]:
 * тумблер OFF перерабатывает его полностью, ON создаёт заново лениво.
 */
const val RIVER_OVERLAY_DOWNSAMPLE: Int = 4

/** Готовый программный буфер рек и его каноническая поза. Не входит в RasterLayer. */
data class RiverMask(
    val bitmap: Bitmap,
    val basePose: CameraPose,
    val marginPx: Int,
    val downsample: Int = RIVER_OVERLAY_DOWNSAMPLE,
) {
    fun recycle() {
        if (!bitmap.isRecycled) bitmap.recycle()
    }
}

object SoftwareRiverOverlayRenderer {
    /**
     * Один общий Path-композит на стилевой класс. Все мировые сегменты рек
     * добавляются в два переиспользуемых Path до начала рисования; отдельных
     * Path на реку (и тем более на кадр) больше нет.
     */
    private class MergedRiverPaths {
        val major = Path()
        val minor = Path()
        var majorSubpaths = 0
        var minorSubpaths = 0

        fun build(rivers: Rivers) {
            rivers.rivers.forEach { river ->
                val target = if (river.major) major else minor
                river.paths.forEach { flat ->
                    if (flat.size < 4) return@forEach
                    target.moveTo(flat[0], flat[1])
                    var i = 2
                    while (i + 1 < flat.size) {
                        target.lineTo(flat[i], flat[i + 1])
                        i += 2
                    }
                    if (river.major) majorSubpaths++ else minorSubpaths++
                }
            }
        }
    }

    fun render(
        width: Int,
        height: Int,
        density: Float,
        model: MapCameraModel,
        basePose: CameraPose,
        rivers: Rivers?,
        marginPx: Int,
        downsample: Int = RIVER_OVERLAY_DOWNSAMPLE,
    ): RiverMask? {
        if (rivers == null || rivers.rivers.isEmpty() || width <= 0 || height <= 0) return null
        val ds = downsample.coerceAtLeast(1)
        val baseScale = model.scale(basePose)
        if (!baseScale.isFinite() || baseScale <= 0.0) return null
        return runCatching {
            val fullWidth = width + marginPx * 2
            val fullHeight = height + marginPx * 2
            val bitmap = Bitmap.createBitmap(
                ceil(fullWidth.toDouble() / ds).toInt(),
                ceil(fullHeight.toDouble() / ds).toInt(),
                Bitmap.Config.ARGB_8888,
            )
            bitmap.eraseColor(android.graphics.Color.TRANSPARENT)
            val canvas = Canvas(bitmap)
            // world -> base-screen: (W/2 + x*baseScale, H/2 - y*baseScale),
            // затем base-screen -> пиксели overlay: (s + margin) / ds.
            val k = baseScale / ds
            canvas.save()
            canvas.translate(
                (width / 2.0 + marginPx).toFloat() / ds,
                (height / 2.0 + marginPx).toFloat() / ds,
            )
            canvas.scale(k.toFloat(), -k.toFloat())
            val merged = MergedRiverPaths().apply { build(rivers) }
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeJoin = Paint.Join.ROUND
                strokeCap = Paint.Cap.ROUND
            }
            // Ширина задана в dp и делится на baseScale, т.к. canvas уже
            // масштабирован из мировых единиц. /ds компенсирует уменьшенный
            // буфер: после upscale в draw-фазе толщина совпадёт с base-экраном.
            if (merged.minorSubpaths > 0) {
                paint.color = android.graphics.Color.argb(107, 0x5D, 0x8F, 0xBA)
                paint.strokeWidth = (riverLineWidthDp(false) * density / baseScale).toFloat()
                canvas.drawPath(merged.minor, paint)
            }
            if (merged.majorSubpaths > 0) {
                paint.color = android.graphics.Color.argb(148, 0x5D, 0x8F, 0xBA)
                paint.strokeWidth = (riverLineWidthDp(true) * density / baseScale).toFloat()
                canvas.drawPath(merged.major, paint)
            }
            canvas.restore()
            RiverMask(bitmap, basePose, marginPx, ds)
        }.getOrNull()
    }
}
