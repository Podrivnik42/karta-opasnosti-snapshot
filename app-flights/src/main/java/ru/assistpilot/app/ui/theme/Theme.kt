package ru.assistpilot.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Дизайн-язык «Ассистента пилота» — полное наследование от ИБ (раздел 3 ТЗ-1):
 * цветовые гаммы, шрифты, скругления, тени перенесены 1:1 из ru.kartaopasnosti.ui.theme.DangerColors.
 */
object AssistColors {
    val Night = Color(0xFF040A12)
    val BackgroundTop = Color(0xFF071523)
    val BackgroundMiddle = Color(0xFF07111D)
    val BackgroundBottom = Color(0xFF040A12)
    val Panel = Color(0xFF0B1725)
    val PanelElevated = Color(0xFF112235)
    val PanelSoft = Color(0xFF13283C)
    val Border = Color(0xFF21374B)
    val BorderBright = Color(0xFF335773)
    val TextPrimary = Color(0xFFF4F8FD)
    val TextSecondary = Color(0xFFA7BCD1)
    val TextMuted = Color(0xFF70879E)
    val Accent = Color(0xFF6ED8FF)
    val AccentDim = Color(0xFF2B87A9)
    val Danger = Color(0xFFFF4756)
    val DangerBright = Color(0xFFFF7680)
    val DangerDeep = Color(0xFFB91629)
    val DangerSoft = Color(0xFFFFA7AD)
    val Safe = Color(0xFF43DDA0)
    val Warning = Color(0xFFFFB45C)
    val Land = Color(0xFF11283B)
    val LandOutline = Color(0xFF3C6480)
    /** Зоны (импортированный GeoJSON) — тёплый янтарно-красный, лёгкая заливка. */
    val ZoneFill = Color(0xFFFF6B4A)
    val ZoneLine = Color(0xFFFFB08A)
}

private val AssistColorScheme = darkColorScheme(
    primary = AssistColors.Danger,
    onPrimary = Color.White,
    primaryContainer = AssistColors.DangerDeep,
    onPrimaryContainer = Color.White,
    secondary = AssistColors.Accent,
    onSecondary = AssistColors.Night,
    background = AssistColors.Night,
    onBackground = AssistColors.TextPrimary,
    surface = AssistColors.Panel,
    onSurface = AssistColors.TextPrimary,
    surfaceVariant = AssistColors.PanelElevated,
    onSurfaceVariant = AssistColors.TextSecondary,
    outline = AssistColors.BorderBright,
    outlineVariant = AssistColors.Border,
    error = AssistColors.Danger,
    onError = Color.White,
)

private val AssistTypography = Typography(
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 29.sp,
        letterSpacing = (-0.3).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 25.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 21.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 19.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 19.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.1.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.2.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 10.sp,
        lineHeight = 13.sp,
        letterSpacing = 1.1.sp,
    ),
)

@Composable
fun AssistTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AssistColorScheme,
        typography = AssistTypography,
        content = content,
    )
}
