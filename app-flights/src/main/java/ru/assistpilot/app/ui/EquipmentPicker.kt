package ru.assistpilot.app.ui

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import ru.assistpilot.app.cabinet.EquipmentRecord
import ru.assistpilot.app.cabinet.ModuleMode
import ru.assistpilot.app.ui.theme.AssistColors

/** Диалог выбора аппаратуры из реестра (пульты / приёмники / видеоприёмники / внешние модули). */
@Composable
fun EquipmentPickerDialog(
    title: String,
    records: List<EquipmentRecord>,
    onSelect: (EquipmentRecord) -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = AssistColors.Panel,
            border = BorderStroke(1.dp, AssistColors.BorderBright.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(14.dp)) {
                SectionLabel(title)
                Spacer(Modifier.height(8.dp))
                if (records.isEmpty()) {
                    InfoCallout("В реестре пока нет подходящих записей. Добавьте свою через «СВОЙ ПУЛЬТ / СВОЯ АППАРАТУРА».", color = AssistColors.Warning)
                }
                Column(
                    modifier = Modifier
                        .heightIn(max = 470.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    for (r in records) {
                        SettingsCard(modifier = Modifier.fillMaxWidth(), onClick = { onSelect(r) }) {
                            Column(Modifier.fillMaxWidth()) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(text = r.displayName, color = AssistColors.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                    if (r.queue == 2) StatusBadge("АРХИВ", AssistColors.Warning)
                                    if (r.isDualBand) StatusBadge("2 ДИАПАЗОНА", AssistColors.Accent)
                                    if (r.notes.contains("уточнить", ignoreCase = true)) StatusBadge("УТОЧНИТЬ", AssistColors.Warning)
                                }
                                val detail = when (r.kind) {
                                    "transmitter" -> "Модуль: ${r.moduleVersion.ifBlank { "уточнить" }} · ${r.frequencies.ifBlank { "уточнить" }} · режим: ${ModuleMode.label(r.moduleMode)} · FCC ${r.maxPowerFccMw.ifBlank { "уточнить" }} / EU-LBT ${r.maxPowerEuLbtMw.ifBlank { "уточнить" }} мВт · питание ${r.powerSupply.ifBlank { "уточнить" }}"
                                    "receiver" -> "Протокол: ${r.protocolText.ifBlank { "уточнить" }} · ${r.frequencies.ifBlank { "уточнить" }} · каналы ${r.channelsCount.ifBlank { "уточнить" }} · антенна ${r.antennaType.ifBlank { "уточнить" }}"
                                    "video_receiver" -> "Протокол: ${r.protocolText.ifBlank { "уточнить" }} · ${r.frequencies.ifBlank { "уточнить" }} · антенна ${r.antennaType.ifBlank { "уточнить" }}"
                                    else -> "Модуль: ${r.moduleVersion.ifBlank { "уточнить" }} · ${r.frequencies.ifBlank { "уточнить" }} · режим: ${ModuleMode.label(r.moduleMode)} · FCC ${r.maxPowerFccMw.ifBlank { "уточнить" }} / EU-LBT ${r.maxPowerEuLbtMw.ifBlank { "уточнить" }} мВт · разъём ${r.connectorType.ifBlank { "уточнить" }}"
                                }
                                Text(text = detail, color = AssistColors.TextSecondary, fontSize = 10.sp, lineHeight = 13.sp)
                                if (r.notes.isNotBlank()) {
                                    Text(text = r.notes, color = if (r.notes.contains("уточнить", ignoreCase = true)) AssistColors.Warning else AssistColors.TextMuted, fontSize = 9.5.sp, lineHeight = 12.sp)
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    ActionButton(text = "ЗАКРЫТЬ", onClick = onDismiss, selected = false)
                }
            }
        }
    }
}
