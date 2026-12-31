package ru.kartaopasnosti.ui

/** v0.10.24: класс устройства по короткой стороне окна в dp (не по ориентации). */
enum class ScreenClass { TABLET, PHONE }

data class ScreenProfile(
    val screenClass: ScreenClass,
    val compact: Boolean,
    val chipMaxWidthDp: Float,
    /** Фактическая ширина блока чипов в текущем профиле (она же ширина зоны плашки). */
    val chipWidthDp: Float,
    val feedHeaderScale: Float,
)

const val TABLET_MIN_SHORT_SIDE_DP = 600f
const val PHONE_CONTROL_SCALE = 0.8f
const val PHONE_FEED_HEADER_SCALE = 0.8f
/** Фактическая натуральная ширина компактного блока чипов (header/counter/controls), dp. */
const val PHONE_CHIP_WIDTH_DP = 184f

fun screenClassFor(widthDp: Float, heightDp: Float): ScreenClass =
    if (minOf(widthDp, heightDp) >= TABLET_MIN_SHORT_SIDE_DP) ScreenClass.TABLET else ScreenClass.PHONE

fun screenProfileFor(widthDp: Float, heightDp: Float): ScreenProfile {
    val cls = screenClassFor(widthDp, heightDp)
    return if (cls == ScreenClass.TABLET) {
        ScreenProfile(cls, compact = false, chipMaxWidthDp = LAYER_COLUMN_WIDTH_DP, chipWidthDp = LAYER_COLUMN_WIDTH_DP, feedHeaderScale = 1f)
    } else {
        ScreenProfile(cls, compact = true, chipMaxWidthDp = (widthDp - 12f).coerceAtLeast(160f), chipWidthDp = PHONE_CHIP_WIDTH_DP, feedHeaderScale = PHONE_FEED_HEADER_SCALE)
    }
}

/** W6: где живут чипы ТЗ-5/ТЗ-6 в текущем профиле. */
enum class ChipLayoutMode { TOP_ROW, RIGHT_COLUMN, HIDDEN }

/**
 * W6-1…W6-4: планшет/широкий — прежний верхний ряд; телефон landscape —
 * колонка справа под строкой «ОНЛАЙН» + шестерёнка; телефон portrait — чипы
 * не попадают в дерево композиции. Порог — существующий 600 dp по короткой
 * стороне, тот же, что у ScreenClass.
 */
fun chipLayoutModeFor(profile: ScreenProfile, isLandscape: Boolean): ChipLayoutMode =
    when {
        profile.screenClass == ScreenClass.TABLET -> ChipLayoutMode.TOP_ROW
        isLandscape -> ChipLayoutMode.RIGHT_COLUMN
        else -> ChipLayoutMode.HIDDEN
    }
