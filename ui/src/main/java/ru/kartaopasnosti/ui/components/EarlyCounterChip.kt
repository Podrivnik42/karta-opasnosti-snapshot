package ru.kartaopasnosti.ui.components

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.kartaopasnosti.ui.theme.DangerColors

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
