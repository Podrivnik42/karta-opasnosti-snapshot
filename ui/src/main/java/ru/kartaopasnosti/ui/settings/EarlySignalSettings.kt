package ru.kartaopasnosti.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import ru.kartaopasnosti.data.model.EarlySource
import ru.kartaopasnosti.data.model.earlySignalsIn15MinWindowCount
import ru.kartaopasnosti.ui.DangerScreenState
import ru.kartaopasnosti.ui.components.EARLY_LEGAL_LINE
import ru.kartaopasnosti.ui.monitoring.formatLocalTime
import ru.kartaopasnosti.ui.theme.DangerColors

private val EARLY_GOLD = Color(0xFFFFD23F)

@Composable
private fun earlySwitchColors() = SwitchDefaults.colors(
    checkedThumbColor = DangerColors.Night,
    checkedTrackColor = EARLY_GOLD,
    uncheckedThumbColor = DangerColors.TextSecondary,
    uncheckedTrackColor = DangerColors.Border,
    uncheckedBorderColor = DangerColors.BorderBright,
)

/**
 * Раздел «РАННИЕ СИГНАЛЫ» в настройках APK: переключатель слоя 2, поднастройка звука,
 * экран публичных источников и юридическая строка дословно из ТЗ.
 */
@Composable
fun EarlySignalSettingsSection(
    state: DangerScreenState,
    onEarlySignalsEnabledChange: (Boolean) -> Unit,
    onEarlySoundEnabledChange: (Boolean) -> Unit,
    onOpenSources: () -> Unit,
) {
    val settings = state.settings
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(17.dp))
            .background(DangerColors.PanelElevated.copy(alpha = 0.55f))
            .border(1.dp, DangerColors.Border.copy(alpha = 0.9f), RoundedCornerShape(17.dp))
            .padding(13.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "Источники оповещений",
                    color = DangerColors.TextPrimary,
                    fontSize = 14.sp,
                    lineHeight = 19.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = "Только официальные (по умолчанию) / Официальные + ранние",
                    color = DangerColors.TextSecondary,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                )
            }
            Switch(
                checked = settings.earlySignalsEnabled,
                onCheckedChange = onEarlySignalsEnabledChange,
                colors = earlySwitchColors(),
            )
        }
        AnimatedVisibility(
            visible = settings.earlySignalsEnabled,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            Column {
                Spacer(Modifier.height(10.dp))
                HorizontalDivider(thickness = 0.6.dp, color = DangerColors.Border.copy(alpha = 0.8f))
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "Звук ранних сигналов",
                            color = DangerColors.TextPrimary,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "слабый — короткий бип; уверенный — голос; выкл — тишина и вибрация 150 мс",
                            color = DangerColors.TextSecondary,
                            fontSize = 10.5.sp,
                            lineHeight = 15.sp,
                        )
                    }
                    Switch(
                        checked = settings.earlySoundEnabled,
                        onCheckedChange = onEarlySoundEnabledChange,
                        colors = earlySwitchColors(),
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = onOpenSources) {
                    Text("Ранние сигналы — источники", fontSize = 12.sp)
                }
                Spacer(Modifier.height(6.dp))
                val inWindow = earlySignalsIn15MinWindowCount(state.earlySignals, System.currentTimeMillis())
                val status = when {
                    state.earlyError != null -> "r_signals.json недоступен: ${state.earlyError}. Повтор по таймеру опроса."
                    state.earlyLastSuccessAt != null ->
                        "Получено: ${state.earlySignals.size} · В окне 15 мин: $inWindow; " +
                            "обновлено: ${formatLocalTime(state.earlyLastSuccessAt, pattern = "HH:mm:ss")}"
                    else -> "Ранние сигналы включены. Ожидание данных r_signals…"
                }
                Text(status, color = DangerColors.TextSecondary, fontSize = 10.5.sp, lineHeight = 15.sp)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = EARLY_LEGAL_LINE,
            color = DangerColors.TextSecondary.copy(alpha = 0.82f),
            fontSize = 9.sp,
            lineHeight = 13.sp,
        )
    }
}

/** Экран «Ранние сигналы — источники»: публичный пул из early_sources.json (edit without rebuild). */
@Composable
fun EarlySourcesDialog(sources: List<EarlySource>, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(DangerColors.Panel)
                .border(1.dp, DangerColors.BorderBright, RoundedCornerShape(18.dp))
                .padding(16.dp),
        ) {
            Text(
                text = "Ранние сигналы — источники",
                color = DangerColors.TextPrimary,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Публичный пул каналов. Список обновляется из early_sources.json без пересборки клиента.",
                color = DangerColors.TextSecondary,
                fontSize = 10.5.sp,
                lineHeight = 15.sp,
            )
            Spacer(Modifier.height(10.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (sources.isEmpty()) {
                    Text("Список источников пока не загружен.", color = DangerColors.TextSecondary, fontSize = 12.sp)
                }
                sources.forEach { source ->
                    Column {
                        Text(
                            text = "${source.id} · ${source.label} · ${if (source.enabled) "включён" else "выключен"}",
                            color = if (source.enabled) DangerColors.TextPrimary else DangerColors.TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            lineHeight = 16.sp,
                        )
                        val note = when {
                            source.isOfficial -> "официальный источник — в раннем слое не дублируется"
                            else -> source.note.orEmpty()
                        }
                        if (note.isNotBlank()) {
                            Text(note, color = DangerColors.TextSecondary, fontSize = 10.sp, lineHeight = 14.sp)
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("Закрыть") }
        }
    }
}
