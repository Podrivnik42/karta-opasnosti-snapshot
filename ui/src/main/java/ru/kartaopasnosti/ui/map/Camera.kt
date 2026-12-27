package ru.kartaopasnosti.ui.map

import kotlin.math.ln
import kotlin.math.min
import kotlin.math.pow

/** Прямоугольная область на экране в пикселях. */
data class ScreenRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f
}

/** Положение камеры: центр в координатах проекции и логарифм масштаба относительно обзора России. */
data class CameraPose(
    val centerX: Double,
    val centerY: Double,
    val logZoom: Float,
)

/** Цель анимации с учётом пола Z0: ниже стартового зума — не более 300 мс возврата. */
data class ZoomFloorTarget(
    val pose: CameraPose,
    val durationMillis: Int,
)

/**
 * Чистая математика камеры без зависимостей от Android.
 *
 * Экранная координата точки: x = width/2 + (worldX - centerX) * scale,
 * y = height/2 - (worldY - centerY) * scale. Ось Y мира направлена вверх.
 */
class MapCameraModel(
    val worldBounds: MapBounds,
    val width: Float,
    val height: Float,
    private val overviewRect: ScreenRect,
    private val zoomRect: ScreenRect,
) {
    /** Масштаб обзора всей России: карта целиком помещается в безопасной области. */
    val overviewScale: Double

    /** Исходное положение камеры: вся Россия по центру области обзора. */
    val overview: CameraPose

    init {
        require(width > 0f && height > 0f) { "Размер карты должен быть положительным" }
        require(overviewRect.width > 0f && overviewRect.height > 0f) { "Некорректная область обзора" }
        require(zoomRect.width > 0f && zoomRect.height > 0f) { "Некорректная область автозума" }
        require(worldBounds.width > 0.0 && worldBounds.height > 0.0) { "Некорректные границы мира" }

        overviewScale = min(
            overviewRect.width / worldBounds.width,
            overviewRect.height / worldBounds.height,
        ) * OVERVIEW_FILL
        overview = centeredPose(
            worldX = worldBounds.centerX,
            worldY = worldBounds.centerY,
            targetX = overviewRect.centerX,
            targetY = overviewRect.centerY,
            scale = overviewScale,
            logZoom = 0f,
        )
    }

    fun scale(pose: CameraPose): Double = overviewScale * 2.0.pow(pose.logZoom.toDouble())

    fun worldToScreen(point: MapPoint, pose: CameraPose): ScreenPoint {
        val scale = scale(pose)
        return ScreenPoint(
            x = width / 2f + ((point.x - pose.centerX) * scale).toFloat(),
            y = height / 2f - ((point.y - pose.centerY) * scale).toFloat(),
        )
    }

    fun screenToWorld(x: Float, y: Float, pose: CameraPose): MapPoint {
        val scale = scale(pose)
        return MapPoint(
            x = pose.centerX + (x - width / 2f) / scale,
            y = pose.centerY - (y - height / 2f) / scale,
        )
    }

    /** Плавно приближает камеру к центру указанной области, не выходя за допустимый масштаб. */
    fun fitRegion(region: MapBounds, paddingFraction: Float = 0.08f): CameraPose {
        val safeFraction = (1f + 2f * paddingFraction).coerceAtLeast(1f)
        val fitScale = min(
            zoomRect.width / (region.width * safeFraction),
            zoomRect.height / (region.height * safeFraction),
        )
        val requestedLog = log2(fitScale / overviewScale).toFloat()
        val logZoom = requestedLog.coerceIn(MIN_LOG_ZOOM, MAX_LOG_ZOOM)
        val scale = overviewScale * 2.0.pow(logZoom.toDouble())
        return centeredPose(
            worldX = region.centerX,
            worldY = region.centerY,
            targetX = zoomRect.centerX,
            targetY = zoomRect.centerY,
            scale = scale,
            logZoom = logZoom,
        )
    }

    /**
     * Центрирует точку в безопасной zoom-зоне с заданной кратностью увеличения
     * относительно обзора России. Для городского фокуса кратность ~10.
     */
    fun focusOnPoint(
        point: MapPoint,
        zoomFactor: Double = CITY_FOCUS_ZOOM_FACTOR,
    ): CameraPose {
        val safeFactor = zoomFactor.coerceAtLeast(1.0)
        val requestedLog = log2(safeFactor).toFloat()
        val logZoom = requestedLog.coerceIn(MIN_LOG_ZOOM, MAX_LOG_ZOOM)
        val scale = overviewScale * 2.0.pow(logZoom.toDouble())
        return centeredPose(
            worldX = point.x,
            worldY = point.y,
            targetX = zoomRect.centerX,
            targetY = zoomRect.centerY,
            scale = scale,
            logZoom = logZoom,
        )
    }

    /** Д-13: фиксированный logZoom для зумо-лестницы поиска городов (защищённый клампом). */
    fun focusOnPointAtLogZoom(point: MapPoint, logZoom: Float): CameraPose {
        val clamped = logZoom.coerceIn(MIN_LOG_ZOOM, MAX_LOG_ZOOM)
        val scale = overviewScale * 2.0.pow(clamped.toDouble())
        return centeredPose(
            worldX = point.x,
            worldY = point.y,
            targetX = zoomRect.centerX,
            targetY = zoomRect.centerY,
            scale = scale,
            logZoom = clamped,
        )
    }

    /**
     * Применяет жест масштабирования и панорамирования.
     * Мировая точка под пальцами остаётся под пальцами после жеста.
     */
    fun transform(
        pose: CameraPose,
        centroidX: Float,
        centroidY: Float,
        panX: Float,
        panY: Float,
        zoomFactor: Float,
    ): CameraPose {
        val factor = zoomFactor.toDouble().coerceIn(0.05, 20.0)
        val requestedLog = pose.logZoom + (ln(factor) / ln(2.0)).toFloat()
        val nextLog = requestedLog.coerceIn(MIN_LOG_ZOOM, MAX_LOG_ZOOM)
        val oldScale = scale(pose)
        val nextScale = overviewScale * 2.0.pow(nextLog.toDouble())

        // Мировая точка, которая была под центроидом до жеста.
        val anchorX = pose.centerX + (centroidX - width / 2f) / oldScale
        val anchorY = pose.centerY - (centroidY - height / 2f) / oldScale
        // После жеста она должна оказаться в точке centroid + pan.
        val nextCenterX = anchorX + (width / 2f - (centroidX + panX)) / nextScale
        val nextCenterY = anchorY + ((centroidY + panY) - height / 2f) / nextScale
        return clamp(CameraPose(nextCenterX, nextCenterY, nextLog))
    }

    /** Масштабирование относительно заданной экранной точки (например, центра кнопкой «+»). */
    fun zoomAround(pose: CameraPose, zoomFactor: Float, focusX: Float, focusY: Float): CameraPose =
        transform(pose, focusX, focusY, 0f, 0f, zoomFactor)

    /**
     * Клампит цель инерционной/любой анимации к Z0. Если цель ушла ниже Z0
     * (например, fling-зум-аут), возврат к полу выполняется не дольше 300 мс.
     */
    fun zoomFloorTarget(target: CameraPose, durationMillis: Int): ZoomFloorTarget {
        val belowFloor = target.logZoom < MIN_LOG_ZOOM
        return ZoomFloorTarget(
            pose = clamp(target),
            durationMillis = if (belowFloor) {
                durationMillis.coerceAtLeast(0).coerceAtMost(ZOOM_FLOOR_RETURN_MILLIS)
            } else {
                durationMillis.coerceAtLeast(0)
            },
        )
    }

    /** Не позволяет увести карту бесконечно далеко за пределы России. */
    fun clamp(pose: CameraPose): CameraPose {
        val marginX = worldBounds.width * 0.5
        val marginY = worldBounds.height * 0.5
        return CameraPose(
            centerX = pose.centerX.coerceIn(worldBounds.minX - marginX, worldBounds.maxX + marginX),
            centerY = pose.centerY.coerceIn(worldBounds.minY - marginY, worldBounds.maxY + marginY),
            logZoom = pose.logZoom.coerceIn(MIN_LOG_ZOOM, MAX_LOG_ZOOM),
        )
    }

    private fun centeredPose(
        worldX: Double,
        worldY: Double,
        targetX: Float,
        targetY: Float,
        scale: Double,
        logZoom: Float,
    ): CameraPose = clamp(
        CameraPose(
            centerX = worldX + (width / 2f - targetX) / scale,
            centerY = worldY + (targetY - height / 2f) / scale,
            logZoom = logZoom,
        ),
    )

    companion object {
        /** Небольшой воздух вокруг карты России в исходном обзоре. */
        const val OVERVIEW_FILL = 0.96f
        /** Z0 — overview, в который вписана вся Россия; зумить дальше наружу запрещено. */
        const val MIN_LOG_ZOOM = 0f
        const val MAX_LOG_ZOOM = 6.0f
        /** Максимальное время плавного возврата к Z0 после инерционного перелёта. */
        const val ZOOM_FLOOR_RETURN_MILLIS = 300

        private fun log2(value: Double): Double = ln(value) / ln(2.0)
    }
}

/** Экранная точка в пикселях. */
data class ScreenPoint(val x: Float, val y: Float)
