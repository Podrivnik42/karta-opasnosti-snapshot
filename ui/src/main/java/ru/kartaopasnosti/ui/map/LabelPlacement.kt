package ru.kartaopasnosti.ui.map

/** Прямоугольник подписи в экранных пикселях. */
data class LabelRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    /** Пересечение с учётом минимального зазора [gap] между подписями. */
    fun intersects(other: LabelRect, gap: Float): Boolean =
        left - gap < other.right &&
            right + gap > other.left &&
            top - gap < other.bottom &&
            bottom + gap > other.top
}

/**
 * Размещение подписей активных регионов без наложений (используется в landscape).
 *
 * Для каждой подписи перебираются позиции под маячком, над ним, справа и слева.
 * Берётся первая, которая целиком помещается на экране и не пересекает уже занятые
 * подписи с зазором [gap]. Если все варианты заняты, подпись скрывается — маячок
 * при этом остаётся на карте.
 */
object LabelPlacement {
    fun placeLabel(
        centerX: Float,
        centerY: Float,
        pillWidth: Float,
        pillHeight: Float,
        canvasWidth: Float,
        canvasHeight: Float,
        edgeMargin: Float,
        beaconOffset: Float,
        gap: Float,
        occupied: List<LabelRect>,
    ): LabelRect? {
        val minLeft = edgeMargin
        val maxLeft = (canvasWidth - edgeMargin - pillWidth).coerceAtLeast(minLeft)
        val minTop = edgeMargin
        val maxTop = (canvasHeight - edgeMargin - pillHeight).coerceAtLeast(minTop)

        val preferredLeft = (centerX - pillWidth / 2f).coerceIn(minLeft, maxLeft)
        val centeredTop = (centerY - pillHeight / 2f).coerceIn(minTop, maxTop)
        val candidates = listOf(
            LabelRect(
                left = preferredLeft,
                top = (centerY + beaconOffset).coerceIn(minTop, maxTop),
                right = preferredLeft + pillWidth,
                bottom = (centerY + beaconOffset).coerceIn(minTop, maxTop) + pillHeight,
            ),
            LabelRect(
                left = preferredLeft,
                top = (centerY - beaconOffset - pillHeight).coerceIn(minTop, maxTop),
                right = preferredLeft + pillWidth,
                bottom = (centerY - beaconOffset - pillHeight).coerceIn(minTop, maxTop) + pillHeight,
            ),
            LabelRect(
                left = (centerX + beaconOffset).coerceIn(minLeft, maxLeft),
                top = centeredTop,
                right = (centerX + beaconOffset).coerceIn(minLeft, maxLeft) + pillWidth,
                bottom = centeredTop + pillHeight,
            ),
            LabelRect(
                left = (centerX - beaconOffset - pillWidth).coerceIn(minLeft, maxLeft),
                top = centeredTop,
                right = (centerX - beaconOffset - pillWidth).coerceIn(minLeft, maxLeft) + pillWidth,
                bottom = centeredTop + pillHeight,
            ),
        )
        return candidates.firstOrNull { candidate ->
            candidate.left >= edgeMargin &&
                candidate.top >= edgeMargin &&
                candidate.right <= canvasWidth - edgeMargin &&
                candidate.bottom <= canvasHeight - edgeMargin &&
                occupied.none { existing -> existing.intersects(candidate, gap) }
        }
    }
}
