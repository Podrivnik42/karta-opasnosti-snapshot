package ru.kartaopasnosti.ui.components

/** v0.10.27: параметры автоподбора логотипа. Диапазоны и шаг — часть канона ТЗ. */
const val LOGO_TITLE_BASE_PHONE_SP = 12f
const val LOGO_TITLE_BASE_TABLET_SP = 13f
const val LOGO_TITLE_MIN_SP = 6f
const val LOGO_SUBTITLE_BASE_PHONE_SP = 8f
const val LOGO_SUBTITLE_BASE_TABLET_SP = 10f
const val LOGO_SUBTITLE_MIN_SP = 4f
const val LOGO_FONT_STEP_SP = 0.5f

const val LOGO_CHIP_HORIZONTAL_PADDING_DP = 8f
const val LOGO_ICON_SIZE_DP = 38f
const val LOGO_ICON_TEXT_GAP_DP = 10f

/**
 * Уменьшает размер шагами [LOGO_FONT_STEP_SP], пока строка не поместится
 * в доступную ширину. Нижняя граница диапазона не нарушается.
 */
fun fitLogoFontSizeSp(
    baseSp: Float,
    minSp: Float,
    fits: (Float) -> Boolean,
): Float {
    require(minSp > 0f && baseSp >= minSp)
    var size = baseSp
    while (size > minSp && !fits(size)) {
        size = (size - LOGO_FONT_STEP_SP).coerceAtLeast(minSp)
    }
    return size
}
