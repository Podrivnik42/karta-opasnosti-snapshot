package ru.kartaopasnosti.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.kartaopasnosti.ui.theme.DangerColors
import ru.kartaopasnosti.data.model.confirmedEarlyCounterShouldShow
import ru.kartaopasnosti.data.model.confirmedEarlyCounterText

/**
 * Компактный индикатор раннего слоя в зоне карты: отдельный чип между
 * «Активных угроз: N» и кнопками зума. Геометрия, высота, радиус и типографика
 * — из общего MapChip/MapStatusChip; отличается только золотой акцент.
 * Показывается только при earlySignalsEnabled && N>0. Кликабельность отложена:
 * в ленте пока нет фильтра ранних. Юрстроку не содержит.
 */
@Composable
fun EarlyCounterChip(
    count: Int,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val accent = earlyWarningVisualStyle().accent
    MapChip(
        modifier = modifier,
        compact = compact,
        dotColor = accent,
        backgroundColor = DangerColors.Panel.copy(alpha = 0.42f),
        borderColor = accent.copy(alpha = 0.55f),
        borderWidth = 0.5.dp,
        contentDescription = "⚡ РАННИХ: $count",
    ) {
        Text(
            text = "⚡ РАННИХ: $count",
            color = accent.copy(alpha = 0.72f),
            fontSize = if (compact) 9.sp else 11.sp,
            lineHeight = if (compact) 12.sp else 14.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.1.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Д-8: подтверждённые ранние сигналы; N=0 — чип не показывается; тап фокусирует новейший. */
@Composable
fun ConfirmedEarlyCounterChip(
    count: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    if (!confirmedEarlyCounterShouldShow(count)) return
    MapChip(
        modifier = modifier.clickable(role = Role.Button, onClick = onClick),
        compact = compact,
        dotColor = DangerColors.Danger,
        backgroundColor = DangerColors.Panel.copy(alpha = 0.42f),
        borderColor = DangerColors.Danger.copy(alpha = 0.55f),
        borderWidth = 0.5.dp,
        contentDescription = confirmedEarlyCounterText(count),
    ) {
        Text(
            text = confirmedEarlyCounterText(count),
            color = Color.White,
            fontSize = if (compact) 9.sp else 11.sp,
            lineHeight = if (compact) 12.sp else 14.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.1.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
