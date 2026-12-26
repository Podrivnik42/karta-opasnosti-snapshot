package ru.kartaopasnosti.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import ru.kartaopasnosti.data.model.EarlySignal
import ru.kartaopasnosti.data.model.EarlySignalStatus
import ru.kartaopasnosti.data.model.earlyNotificationVisible
import ru.kartaopasnosti.ui.monitoring.formatLocalTime
import ru.kartaopasnosti.ui.theme.DangerColors

private val EARLY_GOLD = Color(0xFFFFD23F)
private val EARLY_TEXT = Color(0xFFFFF4C2)
private val EARLY_DIM = Color(0xFFC9B97C)

/**
 * Системные уведомления слоя 2 в ленте (отдельно от боевой EventFeed).
 * TTL 15 минут от activated_at: неподтверждённое уведомление снимается по TTL;
 * подтверждённое официально остаётся с бейджем «подтверждено через N мин».
 * Это не on-screen баннер: он живёт в DangerControlColumn и показывается 10 секунд.
 */
@Composable
fun EarlySignalPanel(
    signals: List<EarlySignal>,
    enabled: Boolean,
    onSignalClick: (EarlySignal) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    if (!enabled) return
    val visible = remember(signals) {
        val now = System.currentTimeMillis()
        signals.filter { earlyNotificationVisible(it, now) }.sortedByDescending { it.lastAt }
    }
    if (visible.isEmpty()) return
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp)
            .padding(top = 4.dp, bottom = 4.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF2B2614))
            .border(1.dp, Color(0xFF7B6520), RoundedCornerShape(14.dp))
            .padding(horizontal = 9.dp, vertical = 7.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "⚡ РАННИЕ СИГНАЛЫ · 15 МИН",
                color = EARLY_GOLD,
                fontSize = if (compact) 8.sp else 9.sp,
                lineHeight = if (compact) 10.sp else 12.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.5.sp,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "РАННИХ: ${visible.size}",
                color = EARLY_GOLD,
                fontSize = if (compact) 8.sp else 9.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        Spacer(Modifier.heightIn(min = 3.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = if (compact) 74.dp else 126.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            visible.forEachIndexed { index, signal ->
                if (index > 0) {
                    HorizontalDivider(thickness = 0.5.dp, color = Color(0xFF7B6520).copy(alpha = 0.55f))
                }
                val confirmed = signal.status == EarlySignalStatus.CONFIRMED_OFFICIAL
                val statusLabel = if (confirmed) "ПОДТВЕРЖДЕНО ОФИЦИАЛЬНО" else "НЕПОДТВЕРЖДЕНО"
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSignalClick(signal) }
                        .padding(vertical = 4.dp),
                ) {
                    Text(
                        text = "⚡ РАННИЙ · ${signal.regionName} · ${signal.type.displayTitle} · " +
                            "${formatLocalTime(signal.lastAt, pattern = "HH:mm")} · $statusLabel",
                        color = EARLY_TEXT,
                        fontSize = if (compact) 9.sp else 11.sp,
                        lineHeight = if (compact) 12.sp else 15.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${signal.place ?: "без геопривязки"} · ${if (signal.confident) "уверенный" else "слабый"} · " +
                            "источников: ${signal.confirmations} · ${signal.sourceIds.joinToString(", ").ifBlank { "—" }}",
                        color = EARLY_DIM,
                        fontSize = if (compact) 7.sp else 9.sp,
                        lineHeight = if (compact) 9.sp else 12.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    signal.notificationBadge?.let { badge ->
                        Text(
                            text = badge,
                            color = EARLY_GOLD,
                            fontSize = if (compact) 8.sp else 10.sp,
                            lineHeight = if (compact) 10.sp else 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/** Карточка раннего сигнала (по клику на точку карты или строку ранней секции). */
@Composable
fun EarlySignalCardDialog(signal: EarlySignal, onDismiss: () -> Unit) {
    val confirmed = signal.status == EarlySignalStatus.CONFIRMED_OFFICIAL
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(DangerColors.Panel)
                .border(1.dp, EARLY_GOLD, RoundedCornerShape(18.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Text(
                text = if (confirmed) "⚡ РАННИЙ СИГНАЛ · ПОДТВЕРЖДЕНО ОФИЦИАЛЬНО"
                else "⚡ РАННИЙ СИГНАЛ · НЕПОДТВЕРЖДЕНО",
                color = EARLY_GOLD,
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.5.sp,
            )
            Text(
                text = signal.regionName + (signal.place?.let { " · $it" } ?: " · без геопривязки"),
                color = DangerColors.TextPrimary,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "${signal.type.displayTitle} · ${if (signal.confident) "уверенный" else "слабый"} · подтверждений: ${signal.confirmations}",
                color = EARLY_TEXT,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
            signal.notificationBadge?.let { badge ->
                Text(
                    text = badge,
                    color = EARLY_GOLD,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Text(
                text = "Источники: ${signal.sourceIds.joinToString(", ").ifBlank { "—" }}",
                color = DangerColors.TextSecondary,
                fontSize = 12.sp,
            )
            Text(
                text = "Время: ${formatLocalTime(signal.firstAt, pattern = "dd.MM HH:mm")} · " +
                    (if (confirmed) "подтверждено официально"
                    else "до ${formatLocalTime(signal.notificationExpiresAt, pattern = "HH:mm")}") +
                    " · окно связки 3 ч",
                color = DangerColors.TextSecondary,
                fontSize = 11.sp,
            )
            Text(
                text = EARLY_LEGAL_LINE,
                color = DangerColors.TextSecondary.copy(alpha = 0.82f),
                fontSize = 9.sp,
                lineHeight = 13.sp,
            )
            Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("Закрыть") }
        }
    }
}

const val EARLY_LEGAL_LINE =
    "Ранние сигналы — сообщения открытых источников, не являются официальным оповещением " +
        "и не заменяют указания экстренных служб. При угрозе — 112."
