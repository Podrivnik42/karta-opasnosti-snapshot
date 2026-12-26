package ru.kartaopasnosti.ui.map

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import kotlin.math.abs

/**
 * Изменяемое состояние камеры для Compose.
 *
 * Анимации защищены номером поколения: новый жест или новая анимация
 * отменяют запись кадров старой, даже если её корутина ещё не завершилась.
 */
@Stable
class MapCameraState {
    var model: MapCameraModel? by mutableStateOf(null)
        private set

    var pose: CameraPose? by mutableStateOf(null)
        private set

    /** Идёт ли сейчас анимация камеры (для паузы таймера автовозврата). */
    var animationInProgress: Boolean by mutableStateOf(false)
        private set

    private var animationGeneration: Long = 0L

    /** Пересчитывает геометрию камеры при изменении размера карты или безопасных отступов. */
    fun configure(
        worldBounds: MapBounds,
        width: Float,
        height: Float,
        overviewRect: ScreenRect,
        zoomRect: ScreenRect,
    ) {
        if (width <= 0f || height <= 0f) return
        val previousModel = model
        val previousPose = pose
        val nextModel = MapCameraModel(worldBounds, width, height, overviewRect, zoomRect)
        animationGeneration++
        animationInProgress = false
        model = nextModel
        pose = when {
            previousPose == null || previousModel == null -> nextModel.overview
            // v0.10.24: поворот/изменение размеров всегда пересчитывает overview от нового
            // полного экрана. Раньше старый pose (центр/масштаб) мог сохраниться, и на
            // телефоне landscape южная граница уходила за экран/ленту.
            previousModel.width != width || previousModel.height != height -> nextModel.overview
            isOverview(previousPose, previousModel) -> nextModel.overview
            // Старый/инерционный pose ниже Z0 — возвращаем к новому overview без задержки.
            previousPose.logZoom <= MapCameraModel.MIN_LOG_ZOOM + 1e-5f -> nextModel.overview
            else -> previousPose.copy(
                logZoom = previousPose.logZoom.coerceIn(
                    MapCameraModel.MIN_LOG_ZOOM,
                    MapCameraModel.MAX_LOG_ZOOM,
                ),
            )
        }
    }

    /** Жест панорамирования/щипка; камера не прыгает под пальцем. */
    fun applyGesture(centroid: Offset, pan: Offset, zoom: Float) {
        val currentModel = model ?: return
        val currentPose = pose ?: return
        pose = currentModel.transform(
            pose = currentPose,
            centroidX = centroid.x,
            centroidY = centroid.y,
            panX = pan.x,
            panY = pan.y,
            zoomFactor = zoom,
        )
    }

    /** Мгновенное масштабирование кнопками относительно центра экрана. */
    fun zoomBy(factor: Float) {
        val currentModel = model ?: return
        val currentPose = pose ?: return
        stopAnimation()
        pose = currentModel.zoomAround(
            pose = currentPose,
            zoomFactor = factor,
            focusX = currentModel.width / 2f,
            focusY = currentModel.height / 2f,
        )
    }

    /** Отменяет запись кадров текущей анимации, не меняя положение карты. */
    fun stopAnimation() {
        animationGeneration++
        animationInProgress = false
    }

    fun fitRegion(bounds: MapBounds): CameraPose? = model?.fitRegion(bounds)

    fun overviewPose(): CameraPose? = model?.overview

    /**
     * Плавно переводит камеру в [target]. Центр интерполируется линейно,
     * масштаб — логарифмически, чтобы скорость изменения размера была равномерной.
     */
    suspend fun animateTo(target: CameraPose, durationMillis: Int) {
        val start = pose ?: return
        val settle = model?.zoomFloorTarget(target, durationMillis)
        val safeTarget = settle?.pose ?: target
        val safeDuration = settle?.durationMillis ?: durationMillis
        val generation = ++animationGeneration
        if (posesEqual(start, safeTarget)) {
            pose = safeTarget
            animationInProgress = false
            return
        }
        animationInProgress = true
        try {
            animate(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = tween(durationMillis = safeDuration, easing = FastOutSlowInEasing),
            ) { fraction, _ ->
                if (generation == animationGeneration) {
                    val t = fraction.toDouble()
                    pose = CameraPose(
                        centerX = start.centerX + (safeTarget.centerX - start.centerX) * t,
                        centerY = start.centerY + (safeTarget.centerY - start.centerY) * t,
                        logZoom = start.logZoom + (safeTarget.logZoom - start.logZoom) * fraction,
                    )
                }
            }
            if (generation == animationGeneration) {
                pose = safeTarget
            }
        } finally {
            if (generation == animationGeneration) {
                animationInProgress = false
            }
        }
    }

    private fun isOverview(pose: CameraPose, model: MapCameraModel): Boolean =
        posesEqual(pose, model.overview)

    private fun posesEqual(a: CameraPose, b: CameraPose): Boolean =
        abs(a.centerX - b.centerX) < 1e-7 &&
            abs(a.centerY - b.centerY) < 1e-7 &&
            abs(a.logZoom - b.logZoom) < 1e-5f
}
