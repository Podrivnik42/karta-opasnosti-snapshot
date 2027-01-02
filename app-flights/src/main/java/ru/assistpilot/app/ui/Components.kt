package ru.assistpilot.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.assistpilot.app.R
import ru.assistpilot.app.ui.theme.AssistColors
import java.util.Locale
import kotlin.math.roundToLong

const val CHIP_BACKGROUND_ALPHA = 0.88f
const val LOGO_TITLE_BASE_PHONE_SP = 12f
const val LOGO_TITLE_BASE_TABLET_SP = 13f
const val LOGO_TITLE_MIN_SP = 6f
const val LOGO_SUBTITLE_BASE_PHONE_SP = 8f
const val LOGO_SUBTITLE_BASE_TABLET_SP = 10f
const val LOGO_SUBTITLE_MIN_SP = 4f
const val LOGO_FONT_STEP_SP = 0.5f
const val LOGO_ICON_SIZE_DP = 38f

/**
 * Единый стиль всех элементов главного экрана (приёмка В1, п.1):
 * тёмно-голубой полупрозрачный, скругления 17dp, тонкая рамка Border, мягкая тень.
 * Основа — рецепт карточек настроек ИБ (PanelElevated + Border), с достаточной
 * плотностью для читаемости поверх светлой карты OpenFreeMap.
 */
object AssistSurfaceStyle {
    val background: Color get() = AssistColors.PanelElevated.copy(alpha = 0.78f)
    val borderColor: Color get() = AssistColors.Border
    val shape: Shape get() = RoundedCornerShape(17.dp)
    val shadowElevation: Dp get() = 4.dp
    val borderWidth: Dp get() = 1.dp
}

fun Modifier.assistChip(
    shape: Shape = AssistSurfaceStyle.shape,
    shadowElevation: Dp = AssistSurfaceStyle.shadowElevation,
): Modifier = this
    .shadow(shadowElevation, shape, clip = false)
    .clip(shape)
    .background(AssistSurfaceStyle.background)
    .border(AssistSurfaceStyle.borderWidth, AssistSurfaceStyle.borderColor, shape)

fun fitLogoFontSizeSp(baseSp: Float, minSp: Float, fits: (Float) -> Boolean): Float {
    require(minSp > 0f && baseSp >= minSp)
    var size = baseSp
    while (size > minSp && !fits(size)) size = (size - LOGO_FONT_STEP_SP).coerceAtLeast(minSp)
    return size
}

/** Брендовая табличка АП в дизайн-языке ИБ: знак-шлем 38dp + название + подпись, автоуменьшение шрифта. */
@Composable
fun BrandPlaque(logoTextMaxWidth: Dp, modifier: Modifier = Modifier) {
    val compact = LocalConfiguration.current.screenWidthDp < 600
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val maxWidthPx = with(density) { logoTextMaxWidth.toPx() }
    val titleBase = if (compact) LOGO_TITLE_BASE_PHONE_SP else LOGO_TITLE_BASE_TABLET_SP
    val tracking = if (compact) 0.5f else 0.85f
    val titleSize = remember(compact, maxWidthPx) {
        fitLogoFontSizeSp(titleBase, LOGO_TITLE_MIN_SP) { candidate ->
            measurer.measure(
                text = "АССИСТЕНТ ПИЛОТА",
                style = TextStyle(fontWeight = FontWeight.ExtraBold, fontSize = candidate.sp, letterSpacing = tracking.sp),
                maxLines = 1,
                softWrap = false,
            ).size.width <= maxWidthPx
        }.sp
    }
    val subtitleBase = if (compact) LOGO_SUBTITLE_BASE_PHONE_SP else LOGO_SUBTITLE_BASE_TABLET_SP
    val subtitleSize = remember(compact, maxWidthPx) {
        fitLogoFontSizeSp(subtitleBase, LOGO_SUBTITLE_MIN_SP) { candidate ->
            measurer.measure(
                text = "ПОЛЁТЫ · КАРТА",
                style = TextStyle(fontWeight = FontWeight.Light, fontSize = candidate.sp, letterSpacing = 0.1.sp),
                maxLines = 1,
                softWrap = false,
            ).size.width <= maxWidthPx
        }.sp
    }
    Row(
        modifier = modifier
            .assistChip()
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            painter = painterResource(R.drawable.brand_logo),
            contentDescription = "Знак Ассистента пилота",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(12.dp))
                .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(12.dp)),
        )
        Spacer(Modifier.width(10.dp))
        Column {
            Text(
                text = "АССИСТЕНТ ПИЛОТА",
                color = AssistColors.TextPrimary,
                fontSize = titleSize,
                lineHeight = (titleSize.value * 1.25f).sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = tracking.sp,
                softWrap = false,
                maxLines = 1,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "ПОЛЁТЫ · КАРТА",
                color = AssistColors.TextMuted,
                fontSize = subtitleSize,
                lineHeight = (subtitleSize.value * 1.25f).sp,
                fontWeight = FontWeight.Light,
                letterSpacing = 0.1.sp,
                softWrap = false,
                maxLines = 1,
            )
        }
    }
}

/** Кругляш 40dp — тот же размер и стиль, что чип настроек ИБ. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun RoundChipButton(
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    icon: @Composable () -> Unit,
) {
    val clickModifier = if (onLongClick != null) {
        Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)
    } else {
        Modifier.clickable(onClick = onClick)
    }
    Box(
        modifier = modifier
            .size(40.dp)
            .assistChip(CircleShape)
            .then(clickModifier)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        icon()
    }
}

@Composable
fun SettingsGlyph(tint: Color = AssistColors.TextSecondary) {
    Icon(imageVector = Icons.Filled.Settings, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
}

@Composable
fun HelpGlyph(tint: Color = AssistColors.TextSecondary) {
    Text(text = "?", color = tint, fontSize = 19.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.SansSerif)
}

/** GPS-кругляш: спутник (корпус, панели, антенна). */
@Composable
fun SatelliteGlyph(tint: Color) {
    Canvas(Modifier.size(22.dp)) {
        val w = size.width
        val h = size.height
        val stroke = 1.6.dp.toPx()
        rotate(-35f, pivot = Offset(w / 2f, h / 2f)) {
            // корпус
            drawRoundRect(
                color = tint,
                topLeft = Offset(w * 0.36f, h * 0.30f),
                size = Size(w * 0.28f, h * 0.40f),
                cornerRadius = CornerRadius(w * 0.06f, w * 0.06f),
                style = Stroke(width = stroke),
            )
            // панели
            drawLine(tint, Offset(w * 0.10f, h * 0.38f), Offset(w * 0.10f, h * 0.62f), stroke * 2f, StrokeCap.Round)
            drawLine(tint, Offset(w * 0.90f, h * 0.38f), Offset(w * 0.90f, h * 0.62f), stroke * 2f, StrokeCap.Round)
            drawLine(tint, Offset(w * 0.10f, h * 0.50f), Offset(w * 0.36f, h * 0.50f), stroke, StrokeCap.Round)
            drawLine(tint, Offset(w * 0.64f, h * 0.50f), Offset(w * 0.90f, h * 0.50f), stroke, StrokeCap.Round)
            // антенна
            drawLine(tint, Offset(w * 0.50f, h * 0.30f), Offset(w * 0.50f, h * 0.12f), stroke, StrokeCap.Round)
            drawCircle(tint, radius = w * 0.05f, center = Offset(w * 0.50f, h * 0.10f))
        }
    }
}

/** ВОЗВРАТ: прицел/перекрестие со стрелкой к центру — вернуть камеру к GPS-точке. */
@Composable
fun ReturnGlyph(tint: Color) {
    Canvas(Modifier.size(22.dp)) {
        val w = size.width
        val h = size.height
        val cx = w / 2f
        val cy = h / 2f
        val stroke = 1.6.dp.toPx()
        drawCircle(tint, radius = w * 0.30f, center = Offset(cx, cy), style = Stroke(width = stroke))
        drawLine(tint, Offset(cx, h * 0.08f), Offset(cx, h * 0.28f), stroke, StrokeCap.Round)
        drawLine(tint, Offset(cx, h * 0.72f), Offset(cx, h * 0.92f), stroke, StrokeCap.Round)
        drawLine(tint, Offset(w * 0.08f, cy), Offset(w * 0.28f, cy), stroke, StrokeCap.Round)
        drawLine(tint, Offset(w * 0.72f, cy), Offset(w * 0.92f, cy), stroke, StrokeCap.Round)
        // стрелка к центру (сверху-справа)
        val tip = Offset(w * 0.60f, h * 0.40f)
        drawLine(tint, Offset(w * 0.88f, h * 0.12f), tip, stroke * 1.25f, StrokeCap.Round)
        drawLine(tint, tip, Offset(w * 0.60f, h * 0.24f), stroke * 1.25f, StrokeCap.Round)
        drawLine(tint, tip, Offset(w * 0.76f, h * 0.40f), stroke * 1.25f, StrokeCap.Round)
        drawCircle(tint, radius = w * 0.055f, center = Offset(cx, cy))
    }
}

/** РАДИУС = точка посередине круга. */
@Composable
fun RadiusGlyph(tint: Color) {
    Canvas(Modifier.size(22.dp)) {
        val stroke = 1.7.dp.toPx()
        drawCircle(color = tint, radius = size.minDimension * 0.34f, style = Stroke(width = stroke))
        drawCircle(color = tint, radius = size.minDimension * 0.09f)
        // лёгкие засечки диаметра
        drawLine(tint, Offset(size.width * 0.12f, size.height / 2f), Offset(size.width * 0.22f, size.height / 2f), stroke, StrokeCap.Round)
        drawLine(tint, Offset(size.width * 0.78f, size.height / 2f), Offset(size.width * 0.88f, size.height / 2f), stroke, StrokeCap.Round)
    }
}

/** ТРАЕКТОРИЯ = маленькая ломаная. */
@Composable
fun TrajectoryGlyph(tint: Color) {
    Canvas(Modifier.size(22.dp)) {
        val w = size.width
        val h = size.height
        val stroke = 1.7.dp.toPx()
        val p = Path().apply {
            moveTo(w * 0.12f, h * 0.78f)
            lineTo(w * 0.36f, h * 0.36f)
            lineTo(w * 0.58f, h * 0.62f)
            lineTo(w * 0.88f, h * 0.22f)
        }
        drawPath(p, color = tint, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(tint, radius = w * 0.06f, center = Offset(w * 0.12f, h * 0.78f))
        drawCircle(tint, radius = w * 0.06f, center = Offset(w * 0.36f, h * 0.36f))
        drawCircle(tint, radius = w * 0.06f, center = Offset(w * 0.58f, h * 0.62f))
        drawCircle(tint, radius = w * 0.06f, center = Offset(w * 0.88f, h * 0.22f))
    }
}

/** ОБОРУДОВАНИЕ = электронный чип/микросхема. */
@Composable
fun EquipmentGlyph(tint: Color) {
    Canvas(Modifier.size(22.dp)) {
        val w = size.width
        val h = size.height
        val stroke = 1.6.dp.toPx()
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.28f, h * 0.28f),
            size = Size(w * 0.44f, h * 0.44f),
            cornerRadius = CornerRadius(w * 0.06f, w * 0.06f),
            style = Stroke(width = stroke),
        )
        drawRoundRect(
            color = tint.copy(alpha = 0.55f),
            topLeft = Offset(w * 0.40f, h * 0.40f),
            size = Size(w * 0.20f, h * 0.20f),
            cornerRadius = CornerRadius(w * 0.03f, w * 0.03f),
            style = Stroke(width = stroke),
        )
        // ножки
        for (f in listOf(0.38f, 0.50f, 0.62f)) {
            drawLine(tint, Offset(w * f, h * 0.28f), Offset(w * f, h * 0.12f), stroke, StrokeCap.Round)
            drawLine(tint, Offset(w * f, h * 0.72f), Offset(w * f, h * 0.88f), stroke, StrokeCap.Round)
            drawLine(tint, Offset(w * 0.28f, h * f), Offset(w * 0.12f, h * f), stroke, StrokeCap.Round)
            drawLine(tint, Offset(w * 0.72f, h * f), Offset(w * 0.88f, h * f), stroke, StrokeCap.Round)
        }
    }
}

/** Радио-горизонт, вариант «дуга горизонта + вертикальный луч от точки». */
@Composable
fun RadioHorizonArcGlyph(tint: Color) {
    Canvas(Modifier.size(22.dp)) {
        val w = size.width
        val h = size.height
        val stroke = 1.6.dp.toPx()
        val horizon = Path().apply {
            moveTo(w * 0.08f, h * 0.74f)
            quadraticBezierTo(w * 0.50f, h * 0.42f, w * 0.92f, h * 0.74f)
        }
        drawPath(horizon, color = tint, style = Stroke(width = stroke, cap = StrokeCap.Round))
        drawLine(tint, Offset(w * 0.50f, h * 0.80f), Offset(w * 0.50f, h * 0.16f), stroke, StrokeCap.Round)
        drawCircle(tint, radius = w * 0.075f, center = Offset(w * 0.50f, h * 0.80f))
        // короткие волны у вершины луча
        drawArc(tint, startAngle = 205f, sweepAngle = 130f, useCenter = false, topLeft = Offset(w * 0.30f, h * 0.02f), size = Size(w * 0.40f, h * 0.28f), style = Stroke(width = stroke * 0.8f, cap = StrokeCap.Round))
    }
}

/** Радио-горизонт, вариант «ломаная рельефа с расходящейся волной». */
@Composable
fun RadioHorizonTerrainGlyph(tint: Color) {
    Canvas(Modifier.size(22.dp)) {
        val w = size.width
        val h = size.height
        val stroke = 1.6.dp.toPx()
        val terrain = Path().apply {
            moveTo(w * 0.06f, h * 0.78f)
            lineTo(w * 0.26f, h * 0.52f)
            lineTo(w * 0.42f, h * 0.68f)
            lineTo(w * 0.60f, h * 0.36f)
            lineTo(w * 0.78f, h * 0.62f)
            lineTo(w * 0.94f, h * 0.48f)
        }
        drawPath(terrain, color = tint, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        val origin = Offset(w * 0.50f, h * 0.86f)
        for (i in 0..2) {
            val radius = w * (0.16f + i * 0.11f)
            drawArc(
                tint,
                startAngle = 205f,
                sweepAngle = 130f,
                useCenter = false,
                topLeft = Offset(origin.x - radius, origin.y - radius),
                size = Size(radius * 2f, radius * 2f),
                style = Stroke(width = stroke * 0.8f, cap = StrokeCap.Round),
            )
        }
        drawCircle(tint, radius = w * 0.06f, center = origin)
    }
}

@Composable
fun RadioHorizonGlyph(variant: String, tint: Color) {
    if (variant == "terrain") RadioHorizonTerrainGlyph(tint) else RadioHorizonArcGlyph(tint)
}

/**
 * Компас — условное обозначение прямо на карте (дополнение к п.В):
 * чёрная тонкая роза (вертикаль, горизонталь, короткие диагонали) без подложки/круга,
 * маленькая красная стрелка севера вверх и русская «С» над ней. Цвета фиксированные, без прозрачности.
 */
@Composable
fun CompassRose(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(width = 30.dp, height = 38.dp)
            .semantics { contentDescription = "Компас: север сверху" },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val cx = w / 2f
            val cy = h * 0.66f
            val black = Color.Black
            val red = Color(0xFFD32F2F)
            val line = 1.05.dp.toPx()
            // крест-роза: вертикаль, горизонталь, короткие диагонали
            drawLine(black, Offset(cx, cy - 11.dp.toPx()), Offset(cx, cy + 11.dp.toPx()), line)
            drawLine(black, Offset(cx - 11.dp.toPx(), cy), Offset(cx + 11.dp.toPx(), cy), line)
            drawLine(black, Offset(cx - 5.dp.toPx(), cy - 5.dp.toPx()), Offset(cx + 5.dp.toPx(), cy + 5.dp.toPx()), line * 0.8f)
            drawLine(black, Offset(cx + 5.dp.toPx(), cy - 5.dp.toPx()), Offset(cx - 5.dp.toPx(), cy + 5.dp.toPx()), line * 0.8f)
            // красная стрелка севера из центра вверх
            val tip = Offset(cx, cy - 12.5.dp.toPx())
            drawLine(red, Offset(cx, cy), tip, 1.5.dp.toPx())
            drawLine(red, tip, Offset(cx - 3.dp.toPx(), cy - 8.dp.toPx()), 1.4.dp.toPx())
            drawLine(red, tip, Offset(cx + 3.dp.toPx(), cy - 8.dp.toPx()), 1.4.dp.toPx())
        }
        Text(
            text = "С",
            color = Color(0xFFD32F2F),
            fontSize = 8.sp,
            lineHeight = 9.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = (-1).dp),
        )
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = AssistColors.Accent,
        fontSize = 10.sp,
        lineHeight = 13.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.4.sp,
        modifier = modifier,
    )
}

/** Карточка настроек в стиле ДЕМО/ОНЛАЙН (скругление 17dp, фон PanelElevated 0.45, рамка Border). */
@Composable
fun SettingsCard(
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(17.dp)
    val base = modifier
        .clip(shape)
        .background(if (selected) AssistColors.Accent.copy(alpha = 0.105f) else AssistColors.PanelElevated.copy(alpha = 0.45f))
        .border(1.dp, if (selected) AssistColors.Accent.copy(alpha = 0.8f) else AssistColors.Border, shape)
    val clickable = if (onClick != null) base.clickable(onClick = onClick) else base
    Box(clickable.padding(13.dp)) { content() }
}

@Composable
fun SettingRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SettingsCard(modifier = modifier.fillMaxWidth(), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(text = title, color = AssistColors.TextPrimary, fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.4.sp)
                Spacer(Modifier.height(3.dp))
                Text(text = subtitle, color = AssistColors.TextMuted, fontSize = 11.sp, lineHeight = 15.sp)
            }
            Spacer(Modifier.width(8.dp))
            Text(text = "›", color = AssistColors.Accent, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun InfoCallout(text: String, modifier: Modifier = Modifier, color: Color = AssistColors.Accent) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(color.copy(alpha = 0.08f))
            .border(1.dp, color.copy(alpha = 0.24f), RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 9.dp),
    ) {
        Text(text = text, color = AssistColors.TextSecondary, fontSize = 11.5.sp, lineHeight = 16.sp)
    }
}

@Composable
fun RadioIndicator(selected: Boolean, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(18.dp)
            .clip(CircleShape)
            .border(1.5.dp, if (selected) AssistColors.Accent else AssistColors.TextMuted, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) Box(Modifier.size(9.dp).clip(CircleShape).background(AssistColors.Accent))
    }
}

@Composable
fun ModeCard(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SettingsCard(modifier = modifier, selected = selected, onClick = onClick) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.fillMaxWidth()) {
                // Тот же брендированный шлем 38dp, что в бренд-чипе верхнего левого угла.
                Image(
                    painter = painterResource(R.drawable.brand_logo),
                    contentDescription = "Знак Ассистента пилота",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(12.dp))
                        .align(Alignment.Center),
                )
                RadioIndicator(selected = selected, modifier = Modifier.align(Alignment.TopEnd))
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = title,
                color = if (selected) AssistColors.TextPrimary else AssistColors.TextSecondary,
                fontSize = 13.sp,
                lineHeight = 17.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.4.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = subtitle,
                color = if (selected) AssistColors.TextSecondary else AssistColors.TextMuted,
                fontSize = 11.sp,
                lineHeight = 15.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

fun formatMeters(value: Double): String {
    val negative = value < 0
    val abs = kotlin.math.abs(value)
    val whole = abs.toLong()
    val fraction = kotlin.math.round((abs - whole) * 10.0).toInt().coerceIn(0, 9)
    val grouped = whole.toString().reversed().chunked(3).joinToString(" ").reversed()
    return (if (negative) "-" else "") + grouped + "." + fraction
}

fun formatDateTime(epochMs: Long): String {
    if (epochMs <= 0L) return "—"
    val fmt = java.text.SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.US)
    return fmt.format(java.util.Date(epochMs))
}
