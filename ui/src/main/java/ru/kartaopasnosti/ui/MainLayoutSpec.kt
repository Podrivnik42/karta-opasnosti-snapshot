package ru.kartaopasnosti.ui

import ru.kartaopasnosti.ui.map.ScreenRect


/**
 * Геометрия слоёв v0.10.19. Карта всегда рендерится на весь экран (0,0,width,height).
 * Колонка — непрозрачный оверлей слева поверх карты; плашка — оверлей во всю ширину
 * над лентой. Зумированные полигоны/метки остаются в границах карты, а под колонкой
 * и плашкой их закрывает непрозрачный/полноширинный верхний слой.
 */
data class MainLayoutSpec(
    val mapLeftDp: Float = 0f,
    val mapTopDp: Float = 0f,
    val mapWidthDp: Float,
    val mapHeightDp: Float,
    val columnWidthDp: Float,
    val columnOpaque: Boolean = true,
    val bannerWidthDp: Float,
    val bannerAboveFeed: Boolean = true,
)

const val LAYER_COLUMN_WIDTH_DP = 208f
/** Непрозрачность фонов чипов и плашки: 88% (в пределах 85–90%). */
const val CHIP_BACKGROUND_ALPHA = 0.88f
const val ALERT_BANNER_ALPHA = 0.88f
/** Постоянная зона плашки под блоком; не зависит от видимости плашки. */
const val BANNER_ZONE_HEIGHT_DP = 78f

/**
 * v0.10.25: целевой overview. Только PHONE landscape — по фактическому верху
 * свёрнутой/развёрнутой ленты (Hvis). Portrait и TABLET — прежний полный экран.
 */
fun overviewRectForFeed(
    screenClass: ScreenClass,
    isLandscape: Boolean,
    widthPx: Float,
    heightPx: Float,
    feedTopPx: Int,
): ScreenRect {
    val full = ScreenRect(0f, 0f, widthPx, heightPx)
    if (screenClass != ScreenClass.PHONE || !isLandscape) return full
    if (feedTopPx <= 0 || feedTopPx >= heightPx.toInt()) return full
    return ScreenRect(0f, 0f, widthPx, feedTopPx.toFloat())
}

fun mainLayoutSpec(widthDp: Float, heightDp: Float, isLandscape: Boolean): MainLayoutSpec {
    require(widthDp > 0f && heightDp > 0f)
    return MainLayoutSpec(
        mapLeftDp = 0f,
        mapTopDp = 0f,
        mapWidthDp = widthDp,
        mapHeightDp = heightDp,
        columnWidthDp = LAYER_COLUMN_WIDTH_DP,
        columnOpaque = true,
        bannerWidthDp = widthDp,
        bannerAboveFeed = true,
    )
}
