package ru.kartaopasnosti.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** Единая палитра «ночного штаба»: тёмная карта, холодные акценты и красный сигнал тревоги. */
object DangerColors {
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
    /** Яркий зелёный контур выбранного «Моего региона» (не влияет на заливку). */
    val SelectedRegionOutline = Color(0xFF36E67D)
    /** Территории с monitored=false: приглушённая оливково-серая заливка/контур. */
    val UnmonitoredFill = Color(0xFF737966)
    val UnmonitoredOutline = Color(0xFF8E947E)
    /** Государственная граница РФ: тёплое золото с тёмной подложкой, не красный. */
    val StateBorder = Color(0xFFFFE2A6)
    val StateBorderShadow = Color(0xFF06101A)
    val Warning = Color(0xFFFFB45C)
    val Land = Color(0xFF11283B)
    val LandOutline = Color(0xFF3C6480)
}

private val DangerColorScheme = darkColorScheme(
    primary = DangerColors.Danger,
    onPrimary = Color.White,
    primaryContainer = DangerColors.DangerDeep,
    onPrimaryContainer = Color.White,
    secondary = DangerColors.Accent,
    onSecondary = DangerColors.Night,
    background = DangerColors.Night,
    onBackground = DangerColors.TextPrimary,
    surface = DangerColors.Panel,
    onSurface = DangerColors.TextPrimary,
    surfaceVariant = DangerColors.PanelElevated,
    onSurfaceVariant = DangerColors.TextSecondary,
    outline = DangerColors.BorderBright,
    outlineVariant = DangerColors.Border,
    error = DangerColors.Danger,
    onError = Color.White,
)

private val DangerTypography = Typography(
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

/** Тёмная тема Material 3, используется всем интерфейсом приложения. */
@Composable
fun DangerTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DangerColorScheme,
        typography = DangerTypography,
        content = content,
    )
}
