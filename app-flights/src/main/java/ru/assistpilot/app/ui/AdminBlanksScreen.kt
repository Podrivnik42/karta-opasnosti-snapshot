package ru.assistpilot.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.assistpilot.app.admin.BlankActions
import ru.assistpilot.app.admin.BlankBuilder
import ru.assistpilot.app.admin.BlankTemplate
import ru.assistpilot.app.cabinet.CabinetRepository
import ru.assistpilot.app.offline.OfflinePolicy
import ru.assistpilot.app.ui.theme.AssistColors
import java.io.File

@Composable
fun AdminBlanksScreen(repo: CabinetRepository, onClose: () -> Unit) {
    val data by repo.data.collectAsState()
    val context = LocalContext.current
    val templates = remember { BlankBuilder.loadTemplates(context) }
    var selected by remember { mutableStateOf<BlankTemplate?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    Box(Modifier.fillMaxSize().background(AssistColors.Night).clickable(onClick = {})) {
        Column(Modifier.fillMaxSize().navigationBarsPadding()) {
            val current = selected
            if (current == null) {
                CabinetTopBar(title = "АДМИНИСТРАТИВНЫЙ РАЗДЕЛ", onBack = onClose, backLabel = "ЗАКРЫТЬ")
                Column(
                    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp).padding(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    InfoCallout(
                        "Каркас генератора бланков: шаблон + подстановка данных кабинета. 10 бланков; эталон В2 — «Постановка на учёт БВС · физлицо». Остальные 9 — заглушки (В3+). Новые бланки добавляются данными (blank_templates.json), не кодом.",
                        color = AssistColors.TextMuted,
                    )
                    for (t in templates) {
                        SettingsCard(modifier = Modifier.fillMaxWidth(), onClick = {
                            notice = when {
                                !t.implemented -> "Бланк «${t.title}» — заглушка; генерация появится в В3+."
                                t.applicantStatus == "individual" && data.applicant.status != "individual" ->
                                    "Эталонный бланк «${t.title}» доступен для статуса ФИЗЛИЦО; для ИП/юрлица — заглушка (В3+)."
                                else -> null
                            }
                            if (notice == null) selected = t
                        }) {
                            Column(Modifier.fillMaxWidth()) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(text = t.title, color = AssistColors.TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                    Box(
                                        Modifier.clip(RoundedCornerShape(50))
                                            .background(if (t.implemented) AssistColors.Safe.copy(alpha = 0.14f) else AssistColors.PanelSoft)
                                            .border(1.dp, if (t.implemented) AssistColors.Safe.copy(alpha = 0.55f) else AssistColors.Border, RoundedCornerShape(50))
                                            .padding(horizontal = 7.dp, vertical = 3.dp),
                                    ) {
                                        Text(
                                            text = if (t.implemented) "ЭТАЛОН" else "ЗАГЛУШКА",
                                            color = if (t.implemented) AssistColors.Safe else AssistColors.TextMuted,
                                            fontSize = 8.5.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                }
                                if (t.subtitle.isNotBlank()) {
                                    Spacer(Modifier.height(3.dp))
                                    Text(text = t.subtitle, color = AssistColors.TextMuted, fontSize = 10.5.sp, lineHeight = 14.sp)
                                }
                            }
                        }
                    }
                    notice?.let { InfoCallout(it, color = AssistColors.Warning) }
                }
            } else {
                ReferenceBlankScreen(repo, current, onBack = { selected = null })
            }
        }
    }
}

@Composable
private fun ReferenceBlankScreen(
    repo: CabinetRepository,
    template: BlankTemplate,
    onBack: () -> Unit,
) {
    val data by repo.data.collectAsState()
    val context = LocalContext.current
    val initialDrone = remember { repo.activeDrone() }
    var selectedDroneId by remember { mutableStateOf(initialDrone?.id) }
    var generatedFile by remember { mutableStateOf<File?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }

    val drone = data.drones.firstOrNull { it.id == selectedDroneId } ?: initialDrone
    val config = drone?.configurations?.firstOrNull { it.id == data.activeConfigurationId } ?: drone?.configurations?.firstOrNull()
    val photoExists = drone?.photoPath?.takeIf { it.isNotBlank() }?.let { File(it).exists() } == true
    val content = BlankBuilder.build(template, data.applicant, drone, config, photoExists)
    val hint = BlankBuilder.missingHint(content.missing)

    CabinetTopBar(title = template.title, onBack = onBack)
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp).padding(bottom = 24.dp)) {
        InfoCallout(
            "Генерация DOCX из данных кабинета (заявитель + выбранный дрон + его активная конфигурация). Правило: генерация при ЛЮБОМ наборе данных; незаполненное — «— (внести от руки)»; никаких блокировок.",
            color = AssistColors.TextMuted,
        )
        Spacer(Modifier.height(8.dp))
        SectionLabel("ДРОН ДЛЯ БЛАНКА")
        Spacer(Modifier.height(6.dp))
        if (data.drones.isEmpty()) {
            InfoCallout("Дронов в кабинете нет — поля БВС будут отмечены прочерками «внести от руки». Генерация всё равно доступна.", color = AssistColors.Warning)
        } else {
            for (d in data.drones) {
                val selected = d.id == drone?.id
                SettingsCard(modifier = Modifier.fillMaxWidth(), selected = selected, onClick = {
                    selectedDroneId = d.id
                    generatedFile = null
                }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(text = d.name.ifBlank { "Дрон без названия" }, color = AssistColors.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                            Text(text = "${ru.assistpilot.app.cabinet.DroneType.label(d.type)} · ${d.serial.ifBlank { "серийный номер не заполнен" }}", color = AssistColors.TextMuted, fontSize = 10.sp)
                        }
                        RadioIndicator(selected = selected)
                    }
                }
                Spacer(Modifier.height(5.dp))
            }
        }
        Spacer(Modifier.height(6.dp))
        SectionLabel("ПРЕДПРОСМОТР ПОЛЕЙ")
        Spacer(Modifier.height(6.dp))
        if (hint != null) {
            InfoCallout(hint, color = AssistColors.Warning)
            Spacer(Modifier.height(6.dp))
        } else {
            InfoCallout("Все поля бланка заполнены из кабинета.", color = AssistColors.Safe)
            Spacer(Modifier.height(6.dp))
        }
        SettingsCard(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth()) {
                for (row in content.rows) {
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                        Text(text = row.label, color = AssistColors.TextMuted, fontSize = 10.5.sp, modifier = Modifier.weight(0.45f))
                        Text(text = row.value, color = AssistColors.TextPrimary, fontSize = 10.5.sp, lineHeight = 14.sp, modifier = Modifier.weight(0.55f))
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        ActionButton(text = "СГЕНЕРИРОВАТЬ DOCX", onClick = {
            try {
                val file = BlankActions.generateDocx(context, content, drone?.photoPath)
                repo.logBlankGenerated(template.id, drone?.id, content.missing.size)
                generatedFile = file
                notice = "DOCX сформирован в приватной папке: ${file.absolutePath}"
            } catch (t: Throwable) {
                notice = "Не удалось сформировать DOCX: ${t.message}"
            }
        }, modifier = Modifier.fillMaxWidth())
        notice?.let { InfoCallout(it, color = AssistColors.TextSecondary) }
        val file = generatedFile
        if (file != null && file.exists()) {
            Spacer(Modifier.height(10.dp))
            SectionLabel("ОТПРАВИТЬ")
            Spacer(Modifier.height(6.dp))
            InfoCallout("Файл: ${file.name} · ${OfflinePolicy.formatBytes(file.length())} · приватная папка приложения (files/exports).", color = AssistColors.TextMuted)
            Spacer(Modifier.height(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ActionButton(text = "ПЕЧАТЬ", onClick = {
                    val ok = BlankActions.print(context, content, template.title)
                    notice = if (ok) "Запрос печати отправлен системному PrintManager" else "Печать недоступна на устройстве"
                }, modifier = Modifier.fillMaxWidth())
                ActionButton(text = "МЕССЕНДЖЕР (SHARE)", onClick = {
                    try { BlankActions.shareToMessenger(context, file, template.title); notice = "Открыт выбор мессенджера" }
                    catch (t: Throwable) { notice = "Нет приложения для отправки: ${t.message}" }
                }, modifier = Modifier.fillMaxWidth())
                ActionButton(text = "EMAIL", onClick = {
                    try { BlankActions.sendEmail(context, file, template.title); notice = "Открыт выбор почтового приложения" }
                    catch (t: Throwable) { notice = "Нет почтового приложения: ${t.message}" }
                }, modifier = Modifier.fillMaxWidth())
            }
        }
        Spacer(Modifier.height(10.dp))
        InfoCallout("Сроки и порядок подачи по бланку — отдельная справка-заглушка (контент В3+).", color = AssistColors.TextMuted)
        Spacer(Modifier.height(6.dp))
        InfoCallout("Для ИП/юрлица и остальных 9 бланков — заглушки с названиями (В3+).", color = AssistColors.TextMuted)
    }
}
