package ru.kartaopasnosti.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.kartaopasnosti.data.model.ConnectionStatus
import ru.kartaopasnosti.ui.theme.DangerColors
import ru.kartaopasnosti.ui.PHONE_CONTROL_SCALE

/**
 * Группа кнопок ручного управления картой: «+», «−» и обзор России.
 * В portrait используется вертикальная колонка, в landscape — компактная горизонтальная строка.
 */
@Composable
fun MapControls(
    onZoomIn: () -> Unit,
    onZoomOut: () -> Unit,
    onOverview: () -> Unit,
    onRefresh: () -> Unit,
    refreshing: Boolean = false,
    horizontal: Boolean = false,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(17.dp)
    val containerModifier = modifier
        .clip(shape)
        .background(DangerColors.Panel.copy(alpha = 0.90f))
        .border(1.dp, DangerColors.BorderBright.copy(alpha = 0.7f), shape)
        .padding(2.dp)
    val density = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(
            density.density * (if (compact) PHONE_CONTROL_SCALE else 1f),
            density.fontScale,
        ),
    ) {
    if (horizontal) {
        Row(
            modifier = containerModifier,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ControlButton(onClick = onZoomIn, description = "Приблизить карту") { ZoomInGlyph() }
            ControlVerticalDivider()
            ControlButton(onClick = onZoomOut, description = "Отдалить карту") { ZoomOutGlyph() }
            ControlVerticalDivider()
            ControlButton(onClick = onOverview, description = "Показать всю Россию") { OverviewGlyph() }
            ControlVerticalDivider()
            ControlButton(onClick = onRefresh, description = "Обновить карту") { RefreshGlyph(refreshing) }
        }
    } else {
        Column(
            modifier = containerModifier,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ControlButton(onClick = onZoomIn, description = "Приблизить карту") { ZoomInGlyph() }
            ControlDivider()
            ControlButton(onClick = onZoomOut, description = "Отдалить карту") { ZoomOutGlyph() }
            ControlDivider()
            ControlButton(onClick = onOverview, description = "Показать всю Россию") { OverviewGlyph() }
            ControlDivider()
            ControlButton(onClick = onRefresh, description = "Обновить карту") { RefreshGlyph(refreshing) }
        }
    }
    }
}

@Composable
private fun ZoomInGlyph() {
    Icon(
        imageVector = Icons.Filled.Add,
        contentDescription = null,
        tint = DangerColors.TextPrimary,
        modifier = Modifier.size(20.dp),
    )
}

@Composable
private fun ZoomOutGlyph() {
    Canvas(Modifier.size(18.dp)) {
        drawLine(
            color = DangerColors.TextPrimary,
            start = Offset(size.width * 0.2f, size.height / 2f),
            end = Offset(size.width * 0.8f, size.height / 2f),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round,
        )
    }
}

@Composable
private fun RefreshGlyph(refreshing: Boolean) {
    val transition = rememberInfiniteTransition(label = "Вращение кнопки обновления")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "Угол поворота иконки обновления",
    )
    Icon(
        imageVector = Icons.Filled.Refresh,
        contentDescription = null,
        tint = DangerColors.TextPrimary,
        modifier = Modifier.size(20.dp).rotate(if (refreshing) angle else 0f),
    )
}

@Composable
private fun ControlButton(onClick: () -> Unit, description: String, content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .size(42.dp)
            .clip(RoundedCornerShape(13.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
private fun ControlDivider() {
    HorizontalDivider(modifier = Modifier.width(22.dp), thickness = 0.5.dp, color = DangerColors.BorderBright.copy(alpha = 0.6f))
}

@Composable
private fun ControlVerticalDivider() {
    Box(
        Modifier
            .width(0.5.dp)
            .height(22.dp)
            .background(DangerColors.BorderBright.copy(alpha = 0.6f)),
    )
}

@Composable
private fun OverviewGlyph() {
    Canvas(Modifier.size(18.dp)) {
        val color = DangerColors.TextPrimary
        val stroke = 1.7.dp.toPx()
        val w = size.width
        val h = size.height
        val corner = w * 0.24f
        // Четыре уголка рамки и точка в центре — символ «показать всю карту».
        drawLine(color, Offset(w * 0.12f, h * 0.12f + corner), Offset(w * 0.12f, h * 0.12f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.12f, h * 0.12f), Offset(w * 0.12f + corner, h * 0.12f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.88f, h * 0.12f + corner), Offset(w * 0.88f, h * 0.12f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.88f, h * 0.12f), Offset(w * 0.88f - corner, h * 0.12f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.12f, h * 0.88f - corner), Offset(w * 0.12f, h * 0.88f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.12f, h * 0.88f), Offset(w * 0.12f + corner, h * 0.88f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.88f, h * 0.88f - corner), Offset(w * 0.88f, h * 0.88f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.88f, h * 0.88f), Offset(w * 0.88f - corner, h * 0.88f), stroke, StrokeCap.Round)
        drawCircle(color = DangerColors.Accent, radius = 1.9.dp.toPx(), center = Offset(w / 2f, h / 2f))
    }
}

/** Данные для компактного статуса над лентой событий. */
data class MapStatus(
    val text: String,
    val tone: StatusTone,
    val pulsing: Boolean = false,
)

enum class StatusTone { DANGER, SAFE, WAITING, WARNING }

/** Общая геометрия/типографика чипов в левой колонке карты (статус и РАННИХ). */
@Composable
internal fun MapChip(
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    dotColor: Color,
    dotAlpha: Float = 1f,
    backgroundColor: Color = DangerColors.Panel.copy(alpha = 0.86f),
    borderColor: Color = DangerColors.BorderBright.copy(alpha = 0.55f),
    borderWidth: Dp = 1.dp,
    contentDescription: String,
    content: @Composable () -> Unit,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(backgroundColor)
            .border(borderWidth, borderColor, RoundedCornerShape(50))
            .padding(horizontal = if (compact) 8.dp else 11.dp, vertical = if (compact) 5.dp else 8.dp)
            .semantics { this.contentDescription = contentDescription },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(if (compact) 6.dp else 7.dp)
                .alpha(dotAlpha)
                .clip(CircleShape)
                .background(dotColor),
        )
        Spacer(Modifier.width(if (compact) 5.dp else 7.dp))
        content()
    }
}

/**
 * Строка состояния карты: отсутствие угроз, число активных угроз или текущий
 * регион автозума. При отсутствии успешных данных не утверждает, что безопасно.
 */
@Composable
fun MapStatusChip(
    status: MapStatus,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    activeThreats: Boolean = false,
) {
    val toneDotColor = when (status.tone) {
        StatusTone.DANGER -> DangerColors.DangerBright
        StatusTone.SAFE -> DangerColors.Safe
        StatusTone.WAITING -> DangerColors.Accent
        StatusTone.WARNING -> DangerColors.Warning
    }
    // Боевой счётчик: сигнальный красный dot и белый жирный текст всегда; красная
    // тонкая рамка — только при N>0 (pulsing). При N=0 рамка остаётся нейтральной.
    val dotColor = if (activeThreats) DangerColors.Danger else toneDotColor
    val textColor = if (activeThreats) Color.White else DangerColors.TextSecondary
    val textWeight = if (activeThreats) FontWeight.Bold else FontWeight.SemiBold
    val redBorder = activeThreats && status.pulsing
    val pulse = rememberInfiniteTransition(label = "Пульсация статуса карты")
    val dotAlpha by pulse.animateFloat(
        initialValue = if (status.pulsing) 0.35f else 1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
        label = "Яркость точки статуса",
    )
    MapChip(
        modifier = modifier,
        compact = compact,
        dotColor = dotColor,
        dotAlpha = if (status.pulsing) dotAlpha else 1f,
        borderColor = if (redBorder) {
            DangerColors.Danger.copy(alpha = 0.70f)
        } else {
            DangerColors.BorderBright.copy(alpha = 0.55f)
        },
        borderWidth = 1.dp,
        contentDescription = status.text,
    ) {
        AnimatedContent(
            targetState = status.text,
            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
            label = "Текст статуса карты",
        ) { text ->
            Text(
                text = text,
                color = textColor,
                fontSize = if (compact) 9.sp else 11.sp,
                lineHeight = if (compact) 12.sp else 14.sp,
                fontWeight = textWeight,
                letterSpacing = 0.1.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Собирает текст статуса из состояния экрана; вынесено отдельно, чтобы не смешивать с вёрсткой. */
fun buildMapStatus(
    activeCount: Int,
    connection: ConnectionStatus,
    autoZoomRegionName: String?,
): MapStatus = when {
    autoZoomRegionName != null -> MapStatus(
        text = "Автозум · $autoZoomRegionName",
        tone = StatusTone.DANGER,
        pulsing = true,
    )
    activeCount > 0 -> MapStatus(
        text = "Активных угроз: $activeCount",
        tone = StatusTone.DANGER,
        pulsing = true,
    )
    connection == ConnectionStatus.CONNECTING -> MapStatus(
        text = "Ожидаем данные источника…",
        tone = StatusTone.WAITING,
        pulsing = true,
    )
    connection == ConnectionStatus.ERROR -> MapStatus(
        text = "Данные могли устареть",
        tone = StatusTone.WARNING,
    )
    else -> MapStatus(text = "Угроз не обнаружено", tone = StatusTone.SAFE)
}

/**
 * v0.10.18: постоянный счётчик в колонке. Текст всегда «Активных угроз: N»,
 * включая N=0; тон/пульсация — прежняя логика счёта активных угроз.
 */
fun activeThreatCounter(activeCount: Int): MapStatus = MapStatus(
    text = "Активных угроз: $activeCount",
    tone = if (activeCount > 0) StatusTone.DANGER else StatusTone.SAFE,
    pulsing = activeCount > 0,
)
