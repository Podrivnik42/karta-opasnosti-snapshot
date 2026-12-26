package ru.kartaopasnosti.ui.map

import ru.kartaopasnosti.ui.alerts.PipelineConstants

/**
 * FIX-MAP-RETURN: чистая политика автовозврата карты.
 * Таймер стартует только после отпускания пальца; во время жеста или
 * текущей анимации зума он не тикает. Возврат всегда в overview (Z0).
 */
object MapIdleReturnPolicy {
    const val IDLE_MILLIS = PipelineConstants.MAP_IDLE_RETURN_MILLIS
    const val RETURN_ANIMATION_MILLIS = PipelineConstants.MAP_RETURN_ANIMATION_MILLIS

    fun shouldReturn(
        lastTouchEndAt: Long?,
        now: Long,
        interacting: Boolean,
        animating: Boolean,
    ): Boolean = !interacting && !animating && lastTouchEndAt != null &&
        now - lastTouchEndAt >= IDLE_MILLIS

    /** Остаток до возврата; null означает, что таймер на паузе/не запущен. */
    fun remainingMillis(
        lastTouchEndAt: Long?,
        now: Long,
        interacting: Boolean,
        animating: Boolean,
    ): Long? {
        if (interacting || animating || lastTouchEndAt == null) return null
        return (lastTouchEndAt + IDLE_MILLIS - now).coerceAtLeast(0L)
    }

    /** Стартовое положение — это всегда overview/Z0, ниже которого зум запрещён. */
    fun returnTarget(model: MapCameraModel): CameraPose = model.overview
}
