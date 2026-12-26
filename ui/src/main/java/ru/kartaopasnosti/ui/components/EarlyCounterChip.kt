package ru.kartaopasnosti.ui.components

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp

private val EARLY_COUNTER_GOLD = Color(0xFFFFD23F)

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
    MapChip(
        modifier = modifier,
        compact = compact,
        dotColor = EARLY_COUNTER_GOLD,
        borderColor = EARLY_COUNTER_GOLD.copy(alpha = 0.55f),
        contentDescription = "⚡ РАННИХ: $count",
    ) {
        Text(
            text = "⚡ РАННИХ: $count",
            color = EARLY_COUNTER_GOLD,
            fontSize = if (compact) 9.sp else 11.sp,
            lineHeight = if (compact) 12.sp else 14.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.1.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
