package ru.assistpilot.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import ru.assistpilot.app.cabinet.Battery
import ru.assistpilot.app.cabinet.BatteryChemistry
import ru.assistpilot.app.cabinet.CabinetData
import ru.assistpilot.app.cabinet.CabinetReadiness
import ru.assistpilot.app.cabinet.CabinetRepository
import ru.assistpilot.app.cabinet.Drone
import ru.assistpilot.app.cabinet.DroneConfiguration
import ru.assistpilot.app.cabinet.DroneType
import ru.assistpilot.app.cabinet.EquipmentAutofill
import ru.assistpilot.app.cabinet.EquipmentCatalog
import ru.assistpilot.app.cabinet.EquipmentRecord
import ru.assistpilot.app.cabinet.MaskField
import ru.assistpilot.app.cabinet.RadioChannel
import ru.assistpilot.app.cabinet.RadioSpec
import ru.assistpilot.app.cabinet.RadioStructure
import ru.assistpilot.app.cabinet.Receiver
import ru.assistpilot.app.cabinet.RegistrationStatus
import ru.assistpilot.app.cabinet.VideoLink
import ru.assistpilot.app.ui.theme.AssistColors
import java.io.File
import java.util.UUID

@Composable
fun DroneDetailScreen(
    repo: CabinetRepository,
    data: CabinetData,
    droneId: String,
    onBack: () -> Unit,
    onOpenConfig: (String) -> Unit,
    onMessage: (String) -> Unit,
) {
    val currentDrone = data.drones.firstOrNull { it.id == droneId }
    if (currentDrone == null) {
        CabinetTopBar(title = "ДРОН", onBack = onBack)
        Text(text = "Дрон не найден", color = AssistColors.TextSecondary, modifier = Modifier.padding(16.dp))
        return
    }
    var name by remember(droneId) { mutableStateOf(currentDrone.name) }
    var serial by remember(droneId) { mutableStateOf(currentDrone.serial) }
    var motorCount by remember(droneId) { mutableStateOf(currentDrone.motorCount) }
    var motorType by remember(droneId) { mutableStateOf(currentDrone.motorType) }
    var acquiredDate by remember(droneId) { mutableStateOf(currentDrone.acquiredDate) }
    var registrationNumber by remember(droneId) { mutableStateOf(currentDrone.registrationNumber) }
    var identificationIndex by remember(droneId) { mutableStateOf(currentDrone.identificationIndex) }
    var registrationStatus by remember(droneId) { mutableStateOf(currentDrone.registrationStatus) }
    var sizeInches by remember(droneId) { mutableStateOf(currentDrone.sizeInches) }
    var priority by remember(droneId) { mutableStateOf(currentDrone.priority) }
    var photoPath by remember(droneId) { mutableStateOf(currentDrone.photoPath) }
    var visibleConfigs by remember(droneId) { mutableStateOf(5) }
    var pendingDeleteConfig by remember { mutableStateOf<DroneConfiguration?>(null) }
    var pendingDeleteDrone by remember { mutableStateOf(false) }

    fun saveFields() {
        repo.updateDrone(droneId) { d ->
            d.copy(
                name = name.trim(),
                serial = serial.trim(),
                motorCount = motorCount.trim(),
                motorType = motorType.trim(),
                acquiredDate = acquiredDate.trim(),
                registrationNumber = registrationNumber.trim(),
                identificationIndex = identificationIndex.trim(),
                registrationStatus = registrationStatus,
                sizeInches = sizeInches.trim(),
                priority = priority,
                photoPath = photoPath,
                updatedAt = System.currentTimeMillis(),
            )
        }
    }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val path = repo.copyPhotoFromUri(uri, (name.ifBlank { "uav" }) + ".jpg")
            if (path != null) {
                photoPath = path
                saveFields()
                onMessage("Фото БВС сохранено в приватную папку приложения")
            } else {
                onMessage("Не удалось сохранить фото")
            }
        }
    }

    CabinetTopBar(title = "ДРОН · ${currentDrone.name.ifBlank { "без имени" }}", onBack = { saveFields(); onBack() })
    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp).padding(bottom = 24.dp),
    ) {
        if (currentDrone.branch == "commercial") {
            InfoCallout(
                "Коммерческая модель: ${currentDrone.brand} ${currentDrone.model}. Справочник-снапшот v1 — расширяется; параметры из открытых спецификаций. Докупленное оборудование добавляется как ещё одна конфигурация.",
                color = AssistColors.TextMuted,
            )
            Spacer(Modifier.height(8.dp))
        }
        SectionLabel("ОСНОВНОЕ")
        Spacer(Modifier.height(6.dp))
        CabinetField("Название (пользовательское)", name, { name = it }, "Как дрон называется в ангаре и документах.")
        Text(text = "Тип БВС: ${DroneType.label(currentDrone.type)}", color = AssistColors.TextSecondary, fontSize = 12.sp)
        Spacer(Modifier.height(6.dp))
        CabinetField("Серийный номер", serial, { serial = it }, "Серийный номер — в бланках и документах.")
        CabinetField("Количество двигателей", motorCount, { motorCount = it }, "Число двигателей (у квадрокоптера обычно 4).")
        CabinetField("Вид двигателей", motorType, { motorType = it }, "Например: бесколлекторные.")
        CabinetField("Размер, дюймы", sizeInches, { sizeInches = it }, "Число; важно для расчёта оборудования в В3б.")
        Spacer(Modifier.height(6.dp))
        SectionLabel("ДОКУМЕНТЫ И РЕГИСТРАЦИИ · УРОВЕНЬ ДРОНА")
        Spacer(Modifier.height(6.dp))
        InfoCallout("Документы и регистрации относятся строго к этому дрону (не к конфигурации и не к заявителю).", color = AssistColors.TextMuted)
        Spacer(Modifier.height(6.dp))
        CabinetField("Дата приобретения / ввоза", acquiredDate, { acquiredDate = it }, "ДД.ММ.ГГГГ; мягкая подсказка.", mask = MaskField.DATE)
        CabinetField("Учётный номер (если есть)", registrationNumber, { registrationNumber = it }, "Номер из учётной записи, если уже присвоен.")
        CabinetField("Опознавательный индекс (если есть)", identificationIndex, { identificationIndex = it }, "Если присвоен; свободный ввод.")
        Text(text = "Статус учёта", color = AssistColors.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        CabinetSegmented(
            options = listOf(
                RegistrationStatus.NOT_REGISTERED to "НЕ ПОСТАВЛЕН",
                RegistrationStatus.REGISTERED to "ПОСТАВЛЕН",
                RegistrationStatus.DEREGISTERED to "СНЯТ",
            ),
            selected = registrationStatus,
            onSelect = { registrationStatus = it },
        )
        Spacer(Modifier.height(12.dp))
        SectionLabel("ФОТО БВС")
        Spacer(Modifier.height(6.dp))
        CabinetPhoto(photoPath)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionButton(text = "ВЫБРАТЬ ФОТО БВС", onClick = { photoPicker.launch("image/*") }, modifier = Modifier.weight(1f))
            if (photoPath.isNotBlank()) {
                ActionButton(text = "УДАЛИТЬ ФОТО", onClick = {
                    runCatching { File(photoPath).delete() }
                    photoPath = ""
                    saveFields()
                    onMessage("Фото удалено")
                }, modifier = Modifier.weight(1f), danger = true)
            }
        }
        InfoCallout("Фото хранится в приватной папке приложения и встраивается в эталонный бланк, если выбрано.", color = AssistColors.TextMuted)
        Spacer(Modifier.height(12.dp))
        SectionLabel("ПРИОРИТЕТНЫЙ ДРОН")
        Spacer(Modifier.height(6.dp))
        CabinetSegmented(
            options = listOf("no" to "НЕТ", "yes" to "ДА · ПРИОРИТЕТНЫЙ"),
            selected = if (priority) "yes" else "no",
            onSelect = { value ->
                priority = value == "yes"
                saveFields()
                onMessage(if (priority) "Приоритетный дрон: ${name.ifBlank { "дрон" }}" else "Флаг приоритета снят")
            },
        )
        InfoCallout("Приоритетный дрон используется по умолчанию во всех разделах (в В3а — в калькуляции).", color = AssistColors.TextMuted)
        Spacer(Modifier.height(12.dp))
        ActionButton(text = "СОХРАНИТЬ ДАННЫЕ ДРОНА", onClick = { saveFields(); onMessage("Данные дрона сохранены") }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(14.dp))
        SectionLabel("КОНФИГУРАЦИИ · УРОВЕНЬ 2")
        Spacer(Modifier.height(6.dp))
        InfoCallout("Один дрон — несколько конфигураций. Список показывается пачками по 5; добавление — в конце списка.", color = AssistColors.TextMuted)
        Spacer(Modifier.height(6.dp))
        val configs = currentDrone.configurations
        if (configs.isEmpty()) {
            InfoCallout("Конфигураций пока нет. Добавьте первую — пустую (для ручного заполнения) или как дополнительную.", color = AssistColors.Warning)
        }
        for (cfg in configs.take(visibleConfigs)) {
            val readiness = CabinetReadiness.evaluate(cfg, currentDrone.type)
            SettingsCard(modifier = Modifier.fillMaxWidth(), onClick = { saveFields(); onOpenConfig(cfg.id) }) {
                Column(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(text = cfg.name.ifBlank { "Конфигурация без имени" }, color = AssistColors.TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                            Text(
                                text = when (cfg.origin) {
                                    "commercial" -> "штатная комплектация"
                                    "quick" -> "быстрая правка (дополнительная)"
                                    else -> "своя конфигурация"
                                } + (if (data.activeConfigurationId == cfg.id) " · активная" else ""),
                                color = AssistColors.TextMuted,
                                fontSize = 10.sp,
                            )
                        }
                        if (cfg.isStock) {
                            Box(Modifier.clip(RoundedCornerShape(50)).background(AssistColors.Accent.copy(alpha = 0.12f)).border(1.dp, AssistColors.Accent.copy(alpha = 0.5f), RoundedCornerShape(50)).padding(horizontal = 7.dp, vertical = 3.dp)) {
                                Text(text = "ШТАТНАЯ", color = AssistColors.Accent, fontSize = 8.5.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    Spacer(Modifier.height(5.dp))
                    CabinetReadinessView(readiness)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ActionButton(text = "ОТКРЫТЬ", onClick = { saveFields(); onOpenConfig(cfg.id) }, modifier = Modifier.weight(1f))
                        ActionButton(text = "УДАЛИТЬ", onClick = { pendingDeleteConfig = cfg }, modifier = Modifier.weight(1f), danger = true)
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
        }
        if (configs.size > visibleConfigs) {
            ActionButton(text = "ПОКАЗАТЬ ЕЩЁ 5", onClick = { visibleConfigs += 5 }, modifier = Modifier.fillMaxWidth(), selected = false)
            Spacer(Modifier.height(6.dp))
        }
        ActionButton(
            text = "＋ ДОБАВИТЬ КОНФИГУРАЦИЮ" + if (currentDrone.branch == "commercial") " (докупленное оборудование)" else "",
            onClick = {
                saveFields()
                val now = System.currentTimeMillis()
                val newCfg = DroneConfiguration(
                    id = UUID.randomUUID().toString(),
                    name = "Конфигурация ${configs.size + 1}",
                    createdAt = now,
                    updatedAt = now,
                    origin = "own",
                )
                repo.addConfiguration(droneId, newCfg)
                onOpenConfig(newCfg.id)
            },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(14.dp))
        ActionButton(
            text = "УДАЛИТЬ ДРОНА",
            onClick = { pendingDeleteDrone = true },
            modifier = Modifier.fillMaxWidth(),
            danger = true,
        )
    }

    pendingDeleteConfig?.let { cfg ->
        Dialog(onDismissRequest = { pendingDeleteConfig = null }) {
            Surface(shape = RoundedCornerShape(22.dp), color = AssistColors.Panel, border = BorderStroke(1.dp, AssistColors.BorderBright.copy(alpha = 0.7f)), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    SectionLabel("УДАЛИТЬ КОНФИГУРАЦИЮ?")
                    Spacer(Modifier.height(8.dp))
                    Text(text = "«${cfg.name.ifBlank { "без имени" }}» будет удалена из дрона «${currentDrone.name.ifBlank { "без имени" }}».", color = AssistColors.TextSecondary, fontSize = 12.sp, lineHeight = 17.sp)
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ActionButton(text = "ОТМЕНА", onClick = { pendingDeleteConfig = null }, modifier = Modifier.weight(1f), selected = false)
                        ActionButton(text = "УДАЛИТЬ", onClick = {
                            repo.deleteConfiguration(droneId, cfg.id)
                            pendingDeleteConfig = null
                            onMessage("Конфигурация удалена")
                        }, modifier = Modifier.weight(1f), danger = true)
                    }
                }
            }
        }
    }
    if (pendingDeleteDrone) {
        Dialog(onDismissRequest = { pendingDeleteDrone = false }) {
            Surface(shape = RoundedCornerShape(22.dp), color = AssistColors.Panel, border = BorderStroke(1.dp, AssistColors.BorderBright.copy(alpha = 0.7f)), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    SectionLabel("УДАЛИТЬ ДРОНА?")
                    Spacer(Modifier.height(8.dp))
                    Text(text = "Будут удалены данные дрона, все его конфигурации и фото. Действие необратимо.", color = AssistColors.TextSecondary, fontSize = 12.sp, lineHeight = 17.sp)
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ActionButton(text = "ОТМЕНА", onClick = { pendingDeleteDrone = false }, modifier = Modifier.weight(1f), selected = false)
                        ActionButton(text = "УДАЛИТЬ", onClick = {
                            repo.deleteDrone(droneId)
                            pendingDeleteDrone = false
                            onMessage("Дрон удалён")
                            onBack()
                        }, modifier = Modifier.weight(1f), danger = true)
                    }
                }
            }
        }
    }
}

@Composable
fun ConfigurationEditorScreen(
    repo: CabinetRepository,
    data: CabinetData,
    equipmentCatalog: EquipmentCatalog,
    droneId: String,
    configId: String,
    quickMode: Boolean = false,
    onExit: () -> Unit,
    onMessage: (String) -> Unit = {},
    onQuickSave: ((DroneConfiguration) -> Unit)? = null,
) {
    val drone = data.drones.firstOrNull { it.id == droneId }
    val config = drone?.configurations?.firstOrNull { it.id == configId }
    if (drone == null || config == null) {
        CabinetTopBar(title = "КОНФИГУРАЦИЯ", onBack = onExit)
        Text(text = "Конфигурация не найдена", color = AssistColors.TextSecondary, modifier = Modifier.padding(16.dp))
        return
    }
    var draft by remember(droneId, configId) { mutableStateOf(config) }
    val readiness = CabinetReadiness.evaluate(draft, drone.type)
    val equipmentAll = remember(data.equipment, equipmentCatalog) { equipmentCatalog.builtInAll() + data.equipment }
    val transmitters = remember(data.equipment, equipmentCatalog) {
        equipmentCatalog.transmitters.filter { !it.surface && it.queue == 1 } + data.equipment.filter { it.kind == "transmitter" }
    }
    val receivers = remember(data.equipment, equipmentCatalog) {
        equipmentCatalog.receivers + data.equipment.filter { it.kind == "receiver" }
    }
    val videoReceivers = remember(data.equipment, equipmentCatalog) {
        equipmentCatalog.videoReceivers + data.equipment.filter { it.kind == "video_receiver" }
    }
    var pickerKind by remember { mutableStateOf<String?>(null) }

    fun normalizeDraft(d: DroneConfiguration): DroneConfiguration {
        val chs = d.radio.controlChannels
        if (chs.isEmpty()) return d
        val idx = chs.indexOfFirst { it.active }.let { if (it >= 0) it else d.radio.activeChannelIndex }
            .coerceIn(0, chs.size - 1)
        return d.copy(
            radio = d.radio.copy(
                controlChannels = chs.mapIndexed { i, c -> c.copy(active = i == idx) },
                activeChannelIndex = idx,
            ),
        )
    }

    fun saveNormal() {
        repo.updateConfiguration(droneId, normalizeDraft(draft))
        onMessage("Конфигурация сохранена")
        onExit()
    }

    fun onSaveClick() {
        if (quickMode) onQuickSave?.invoke(normalizeDraft(draft)) else saveNormal()
    }

    CabinetTopBar(
        title = if (quickMode) "БЫСТРАЯ ПРАВКА" else "КОНФИГУРАЦИЯ",
        onBack = { if (!quickMode) { repo.updateConfiguration(droneId, normalizeDraft(draft)); onExit() } else onExit() },
    )
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp).padding(bottom = 24.dp)) {
        SettingsCard(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth()) {
                Text(text = "ГОТОВНОСТЬ К КАЛЬКУЛЯЦИИ", color = AssistColors.TextMuted, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
                Spacer(Modifier.height(5.dp))
                CabinetReadinessView(readiness)
                if (!readiness.ready) {
                    Spacer(Modifier.height(4.dp))
                    Text(text = "Обязательный минимум: радио (пульт + приёмник + VTX + видеоприёмник), энергия (АКБ + масса)" + (if (drone.type == DroneType.WING) ", для крыла — площадь крыла" else "") + ".", color = AssistColors.TextMuted, fontSize = 10.sp, lineHeight = 13.sp)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        InfoCallout(if (quickMode) "Быстрая правка: при сохранении в кабинет будет создана ДОПОЛНИТЕЛЬНАЯ конфигурация (не перезапись)." else "Изменения сохраняются кнопкой ниже; «Назад» также сохраняет черновик.", color = AssistColors.TextMuted)
        Spacer(Modifier.height(8.dp))
        ActionButton(text = if (quickMode) "СОХРАНИТЬ" else "СОХРАНИТЬ КОНФИГУРАЦИЮ", onClick = { onSaveClick() }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(12.dp))
        SectionLabel("НАЗВАНИЕ")
        Spacer(Modifier.height(6.dp))
        CabinetField("Имя конфигурации", draft.name, { draft = draft.copy(name = it) }, "Например: «Штатная», «Дальний вылет», «С грузом».")

        Spacer(Modifier.height(8.dp))
        SectionLabel("РАДИО")
        Spacer(Modifier.height(6.dp))
        Text(text = "Первичная ветка: аналог/цифра", color = AssistColors.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
        Text(text = "У аналога плавная деградация, у цифры резкий обрыв — это пригодится расчёту в В3а.", color = AssistColors.TextMuted, fontSize = 10.sp, lineHeight = 13.sp)
        Spacer(Modifier.height(5.dp))
        CabinetSegmented(
            options = listOf("analog" to "АНАЛОГ", "digital" to "ЦИФРА"),
            selected = draft.radio.branch,
            onSelect = { draft = draft.copy(radio = draft.radio.copy(branch = it)) },
        )
        Spacer(Modifier.height(10.dp))
        val compatHint = EquipmentAutofill.compatibilityHint(draft.radio, equipmentAll)
        if (compatHint != null) {
            InfoCallout("Совместимость: $compatHint", color = AssistColors.Warning)
            Spacer(Modifier.height(6.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(text = "ПУТИ СВЯЗИ (АЛЬТЕРНАТИВЫ)", color = AssistColors.Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, modifier = Modifier.weight(1f))
        }
        InfoCallout("Строки-каналы — это ПУТИ СВЯЗИ (альтернативы), а не суммирующиеся каналы; активен ровно один путь. Встроенный двухдиапазонный пульт даёт пути A, B и (для Gemini-XROSSBAND) «оба диапазона сразу»; внешний модуль — отдельный путь вместо встроенного. Протокол — свободный ввод; вне известного перечня — подпись «Свой протокол».", color = AssistColors.TextMuted)
        Spacer(Modifier.height(6.dp))
        draft.radio.controlChannels.forEachIndexed { index, channel ->
            SettingsCard(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val pathTitle = "ПУТЬ ${index + 1}" + (if (channel.pathLabel.isNotBlank()) " · ${channel.pathLabel}" else "")
                        Text(text = pathTitle, color = AssistColors.Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp, modifier = Modifier.weight(1f))
                        if (channel.simultaneous) {
                            Box(Modifier.clip(RoundedCornerShape(50)).background(AssistColors.Accent.copy(alpha = 0.14f)).border(1.dp, AssistColors.Accent.copy(alpha = 0.55f), RoundedCornerShape(50)).padding(horizontal = 7.dp, vertical = 3.dp)) {
                                Text(text = "A+B", color = AssistColors.Accent, fontSize = 8.5.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        val label = RadioStructure.protocolLabel(channel.protocol)
                        if (label == "Свой протокол") {
                            Box(Modifier.clip(RoundedCornerShape(50)).background(AssistColors.Warning.copy(alpha = 0.14f)).border(1.dp, AssistColors.Warning.copy(alpha = 0.55f), RoundedCornerShape(50)).padding(horizontal = 7.dp, vertical = 3.dp)) {
                                Text(text = "Свой протокол", color = AssistColors.Warning, fontSize = 8.5.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    Spacer(Modifier.height(5.dp))
                    val selectedEquip = equipmentAll.firstOrNull { it.id == channel.equipmentId }
                    Text(
                        text = when {
                            selectedEquip != null && selectedEquip.kind == "external_module" ->
                                "Внешний модуль: ${selectedEquip.displayName} · ${selectedEquip.frequencies} · разъём ${selectedEquip.connectorType.ifBlank { "уточнить" }} · мощность фактическая (выберите ниже)"
                            selectedEquip != null ->
                                "Пульт из реестра: ${selectedEquip.displayName} · ${selectedEquip.frequencies} · FCC ${selectedEquip.maxPowerFccMw.ifBlank { "уточнить" }} / EU-LBT ${selectedEquip.maxPowerEuLbtMw.ifBlank { "уточнить" }} мВт"
                            channel.equipmentId.isNotBlank() -> "Аппаратура из реестра: ${channel.equipmentId} (не найдена)"
                            else -> "Пульт не выбран из реестра — свободный ввод"
                        },
                        color = if (selectedEquip != null) AssistColors.TextSecondary else AssistColors.TextMuted,
                        fontSize = 10.sp,
                        lineHeight = 13.sp,
                    )
                    if (selectedEquip?.notes?.contains("уточнить", ignoreCase = true) == true) {
                        Text(text = selectedEquip.notes, color = AssistColors.Warning, fontSize = 9.5.sp, lineHeight = 12.sp)
                    }
                    Spacer(Modifier.height(4.dp))
                    ActionButton(text = "ВЫБРАТЬ ПУЛЬТ ИЗ РЕЕСТРА", onClick = { pickerKind = "tx" }, modifier = Modifier.fillMaxWidth(), selected = false)
                    Spacer(Modifier.height(4.dp))
                    CabinetField("Протокол", channel.protocol, { draft = draft.copy(radio = draft.radio.copy(controlChannels = draft.radio.controlChannels.mapIndexed { i, c -> if (i == index) c.copy(protocol = it) else c })) }, "Свободный ввод (ELRS, Crossfire, DJI O3/O4, свой и т.п.).")
                    CabinetField("Частота, МГц", channel.frequencyMhz, { draft = draft.copy(radio = draft.radio.copy(controlChannels = draft.radio.controlChannels.mapIndexed { i, c -> if (i == index) c.copy(frequencyMhz = it) else c })) }, "Например: 868, 915, 2400.")
                    CabinetField("Мощность, мВт (фактическая)", channel.powerMw, { draft = draft.copy(radio = draft.radio.copy(controlChannels = draft.radio.controlChannels.mapIndexed { i, c -> if (i == index) c.copy(powerMw = it) else c })) }, "Для внешнего модуля — фактически выставленная пилотом (25/50/100/250/1000/2000 мВт), не каталожный максимум.")
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (mw in EquipmentAutofill.ACTUAL_POWER_PRESETS_MW) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (channel.powerMw == mw) AssistColors.Accent.copy(alpha = 0.16f) else AssistColors.PanelElevated.copy(alpha = 0.5f))
                                    .border(1.dp, if (channel.powerMw == mw) AssistColors.Accent.copy(alpha = 0.7f) else AssistColors.Border, RoundedCornerShape(10.dp))
                                    .clickable { draft = draft.copy(radio = draft.radio.copy(controlChannels = draft.radio.controlChannels.mapIndexed { i, c -> if (i == index) c.copy(powerMw = mw) else c })) }
                                    .padding(vertical = 5.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(text = mw, color = AssistColors.TextSecondary, fontSize = 9.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    if (draft.radio.controlChannels.size > 1) {
                        ActionButton(text = "УДАЛИТЬ КАНАЛ", onClick = {
                            val remaining = draft.radio.controlChannels.filterIndexed { i, _ -> i != index }
                            draft = draft.copy(radio = draft.radio.copy(controlChannels = remaining.mapIndexed { i, c -> c.copy(active = i == 0) }, activeChannelIndex = 0))
                        }, modifier = Modifier.fillMaxWidth(), danger = true)
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
        }
        ActionButton(text = "＋ ДОБАВИТЬ ПУТЬ СВЯЗИ", onClick = {
            draft = draft.copy(radio = draft.radio.copy(controlChannels = draft.radio.controlChannels + RadioChannel()))
        }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        SectionLabel("АКТИВНЫЙ ПУТЬ СВЯЗИ ДЛЯ РАСЧЁТА")
        Spacer(Modifier.height(4.dp))
        InfoCallout("Выбор активного пути — за пилотом; в В3а калькуляция идёт по активному пути, а «а что если» сравнивает пути между собой. Внешний модуль не суммируется со встроенным — это отдельная альтернатива.", color = AssistColors.TextMuted)
        Spacer(Modifier.height(5.dp))
        val activeIndex = draft.radio.controlChannels.indexOfFirst { it.active }
            .let { if (it >= 0) it else draft.radio.activeChannelIndex }
            .coerceIn(0, (draft.radio.controlChannels.size - 1).coerceAtLeast(0))
        draft.radio.controlChannels.forEachIndexed { idx, ch ->
            SettingsCard(
                modifier = Modifier.fillMaxWidth(),
                selected = activeIndex == idx,
                onClick = {
                    draft = draft.copy(
                        radio = draft.radio.copy(
                            controlChannels = draft.radio.controlChannels.mapIndexed { i, c -> c.copy(active = i == idx) },
                            activeChannelIndex = idx,
                        ),
                    )
                },
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioIndicator(selected = activeIndex == idx)
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(text = "ПУТЬ ${idx + 1}" + (if (ch.pathLabel.isNotBlank()) " · ${ch.pathLabel}" else "") + " · ${ch.protocol.ifBlank { "—" }}", color = AssistColors.TextPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                        Text(text = "${ch.frequencyMhz.ifBlank { "—" }} МГц · ${ch.powerMw.ifBlank { "мощность не задана" }} мВт", color = AssistColors.TextSecondary, fontSize = 10.5.sp)
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
        }
        Spacer(Modifier.height(10.dp))
        SectionLabel("ПРИЁМНИК")
        Spacer(Modifier.height(6.dp))
        InfoCallout("Приёмник — отдельная строка; автозаполнение из полей аппаратуры с возможностью правки.", color = AssistColors.TextMuted)
        Spacer(Modifier.height(6.dp))
        val selectedReceiver = equipmentAll.firstOrNull { it.id == draft.radio.receiver.equipmentId }
        Text(
            text = selectedReceiver?.let { "Приёмник из реестра: ${it.displayName} · ${it.protocolText.ifBlank { "уточнить" }} · ${it.frequencies.ifBlank { "уточнить" }}" }
                ?: "Приёмник не выбран из реестра — свободный ввод",
            color = if (selectedReceiver != null) AssistColors.TextSecondary else AssistColors.TextMuted,
            fontSize = 10.sp,
            lineHeight = 13.sp,
        )
        Spacer(Modifier.height(4.dp))
        ActionButton(text = "ВЫБРАТЬ ПРИЁМНИК ИЗ РЕЕСТРА", onClick = { pickerKind = "rx" }, modifier = Modifier.fillMaxWidth(), selected = false)
        Spacer(Modifier.height(4.dp))
        ActionButton(text = "АВТОЗАПОЛНИТЬ ИЗ ПУЛЬТА", onClick = {
            val src = draft.radio.controlChannels.firstOrNull { it.protocol.isNotBlank() || it.frequencyMhz.isNotBlank() || it.powerMw.isNotBlank() } ?: RadioChannel()
            draft = draft.copy(radio = draft.radio.copy(receiver = draft.radio.receiver.copy(protocol = src.protocol, frequencyMhz = src.frequencyMhz, powerMw = src.powerMw)))
        }, modifier = Modifier.fillMaxWidth(), selected = false)
        Spacer(Modifier.height(6.dp))
        CabinetField("Протокол приёмника", draft.radio.receiver.protocol, { draft = draft.copy(radio = draft.radio.copy(receiver = draft.radio.receiver.copy(protocol = it))) }, "Обычно совпадает с пультом; можно править.")
        CabinetField("Частота приёмника, МГц", draft.radio.receiver.frequencyMhz, { draft = draft.copy(radio = draft.radio.copy(receiver = draft.radio.receiver.copy(frequencyMhz = it))) }, "Рабочая частота приёма.")
        CabinetField("Мощность приёмника, мВт", draft.radio.receiver.powerMw, { draft = draft.copy(radio = draft.radio.copy(receiver = draft.radio.receiver.copy(powerMw = it))) }, "Если применимо/известно.")
        CabinetField("Антенны приёмника", draft.radio.receiver.antennas, { draft = draft.copy(radio = draft.radio.copy(receiver = draft.radio.receiver.copy(antennas = it))) }, "Свободный текст: тип, количество, длина.")

        Spacer(Modifier.height(10.dp))
        SectionLabel("ВИДЕОТРАКТ · ГДЕ СМОТРИМ")
        Spacer(Modifier.height(6.dp))
        CabinetSegmented(
            options = listOf("helmet" to "ШЛЕМ", "monitor" to "МОНИТОР"),
            selected = draft.radio.video.watchWhere,
            onSelect = { draft = draft.copy(radio = draft.radio.copy(video = draft.radio.video.copy(watchWhere = it))) },
        )
        Spacer(Modifier.height(6.dp))
        val selectedVideo = equipmentAll.firstOrNull { it.id == draft.radio.video.equipmentId }
        Text(
            text = selectedVideo?.let { "Видеоприёмник из реестра: ${it.displayName} · ${it.protocolText.ifBlank { "уточнить" }} · ${it.frequencies.ifBlank { "уточнить" }}" }
                ?: "Видеоприёмник не выбран из реестра — свободный ввод",
            color = if (selectedVideo != null) AssistColors.TextSecondary else AssistColors.TextMuted,
            fontSize = 10.sp,
            lineHeight = 13.sp,
        )
        Spacer(Modifier.height(4.dp))
        ActionButton(text = "ВЫБРАТЬ ВИДЕОПРИЁМНИК ИЗ РЕЕСТРА", onClick = { pickerKind = "video" }, modifier = Modifier.fillMaxWidth(), selected = false)
        Spacer(Modifier.height(4.dp))
        CabinetField("Частота видеоприёмника, МГц", draft.radio.video.videoReceiverFrequencyMhz, { draft = draft.copy(radio = draft.radio.copy(video = draft.radio.video.copy(videoReceiverFrequencyMhz = it))) }, "Например: 5800.")
        CabinetField("Мощность VTX, мВт", draft.radio.video.vtxPowerMw, { draft = draft.copy(radio = draft.radio.copy(video = draft.radio.video.copy(vtxPowerMw = it))) }, "Мощность видеопередатчика.")
        CabinetField("Антенны видео", draft.radio.video.antennas, { draft = draft.copy(radio = draft.radio.copy(video = draft.radio.video.copy(antennas = it))) }, "Свободный текст: тип, количество, поляризация.")

        Spacer(Modifier.height(10.dp))
        SectionLabel("ЭНЕРГИЯ")
        Spacer(Modifier.height(6.dp))
        Text(text = "Химия АКБ", color = AssistColors.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        CabinetSegmented(
            options = listOf("LiPo" to "LiPo", "LiHV" to "LiHV", "LiFePO4" to "LiFePO4"),
            selected = draft.energy.battery.chemistry,
            onSelect = { draft = draft.copy(energy = draft.energy.copy(battery = draft.energy.battery.copy(chemistry = it))) },
        )
        Spacer(Modifier.height(4.dp))
        CabinetSegmented(
            options = listOf("Li-ion 18650" to "Li-ion 18650", "Li-ion 21700" to "Li-ion 21700"),
            selected = draft.energy.battery.chemistry,
            onSelect = { draft = draft.copy(energy = draft.energy.copy(battery = draft.energy.battery.copy(chemistry = it))) },
        )
        Spacer(Modifier.height(6.dp))
        CabinetField("S (банок последовательно)", draft.energy.battery.cellsS, { draft = draft.copy(energy = draft.energy.copy(battery = draft.energy.battery.copy(cellsS = it))) }, "Число банок, например 6.")
        CabinetField("Ёмкость, мАч", draft.energy.battery.capacityMah, { draft = draft.copy(energy = draft.energy.copy(battery = draft.energy.battery.copy(capacityMah = it))) }, "Номинальная ёмкость АКБ.")
        CabinetField("C-rating", draft.energy.battery.cRating, { draft = draft.copy(energy = draft.energy.copy(battery = draft.energy.battery.copy(cRating = it))) }, "Ток разряда, например 20C.")
        CabinetField("Возраст / циклы (опционально)", draft.energy.battery.ageCycles, { draft = draft.copy(energy = draft.energy.copy(battery = draft.energy.battery.copy(ageCycles = it))) }, "Числа или текст; опционально.")
        CabinetField("Состояние АКБ (свободно)", draft.energy.battery.condition, { draft = draft.copy(energy = draft.energy.copy(battery = draft.energy.battery.copy(condition = it))) }, "Например: «без вздутий, 30 циклов».")
        Spacer(Modifier.height(6.dp))
        CabinetField("Масса дрона, г", draft.energy.droneMassG, { draft = draft.copy(energy = draft.energy.copy(droneMassG = it)) }, "Сухая масса дрона без АКБ и нагрузки.")
        CabinetField("Масса АКБ, г", draft.energy.batteryMassG, { draft = draft.copy(energy = draft.energy.copy(batteryMassG = it)) }, "Масса аккумулятора.")
        CabinetField("Масса полезной нагрузки, г", draft.energy.payloadMassG, { draft = draft.copy(energy = draft.energy.copy(payloadMassG = it)) }, "Может быть 0.")
        CabinetField("Базовая мощность, Вт", draft.energy.powerBaseW, { draft = draft.copy(energy = draft.energy.copy(powerBaseW = it)) }, "Для калькуляции времени; из официальных данных или «уточнить».")
        CabinetField("КПД тракта η", draft.energy.eta, { draft = draft.copy(energy = draft.energy.copy(eta = it)) }, "Например 0,9.")
        CabinetField("Температурный коэффициент k_T", draft.energy.kThermal, { draft = draft.copy(energy = draft.energy.copy(kThermal = it)) }, "Например 1,0.")
        CabinetField("Высотный коэффициент k_H", draft.energy.kHumidity, { draft = draft.copy(energy = draft.energy.copy(kHumidity = it)) }, "Например 0,8.")
        CabinetField("Ветровой коэффициент k_W", draft.energy.kWind, { draft = draft.copy(energy = draft.energy.copy(kWind = it)) }, "Например 0,8.")
        CabinetField("Максимальная скорость V_max, м/с", draft.energy.vMaxMs, { draft = draft.copy(energy = draft.energy.copy(vMaxMs = it)) }, "Например 20.")
        CabinetField("Резерв, доля", draft.energy.reserveFraction, { draft = draft.copy(energy = draft.energy.copy(reserveFraction = it)) }, "Например 0,2.")

        if (drone.type == DroneType.WING) {
            Spacer(Modifier.height(10.dp))
            SectionLabel("КРЫЛО")
            Spacer(Modifier.height(6.dp))
            CabinetField("Площадь крыла, дм²", draft.wing.areaDm2, { draft = draft.copy(wing = draft.wing.copy(areaDm2 = it)) }, "Обязательно для крыла: используется в расчёте и индикаторе готовности.")
            CabinetField("Профиль крыла (свободно)", draft.wing.airfoil, { draft = draft.copy(wing = draft.wing.copy(airfoil = it)) }, "Например: Clark Y, собственный профиль.")
        }

        Spacer(Modifier.height(14.dp))
        ActionButton(text = if (quickMode) "СОХРАНИТЬ" else "СОХРАНИТЬ КОНФИГУРАЦИЮ", onClick = { onSaveClick() }, modifier = Modifier.fillMaxWidth())
    }
    pickerKind?.let { kind ->
        val records = when (kind) {
            "tx" -> transmitters
            "rx" -> receivers
            else -> videoReceivers
        }
        EquipmentPickerDialog(
            title = when (kind) {
                "tx" -> "ВЫБРАТЬ ПУЛЬТ ИЗ РЕЕСТРА"
                "rx" -> "ВЫБРАТЬ ПРИЁМНИК ИЗ РЕЕСТРА"
                else -> "ВЫБРАТЬ ВИДЕОПРИЁМНИК ИЗ РЕЕСТРА"
            },
            records = records,
            onDismiss = { pickerKind = null },
            onSelect = { rec ->
                when (kind) {
                    "tx" -> {
                        draft = draft.copy(radio = EquipmentAutofill.applyTransmitterToRadio(draft.radio, rec, equipmentAll))
                    }
                    "rx" -> {
                        draft = draft.copy(radio = EquipmentAutofill.applyReceiverToRadio(draft.radio, rec, equipmentAll))
                    }
                    else -> draft = draft.copy(radio = draft.radio.copy(video = EquipmentAutofill.applyVideo(draft.radio.video, rec)))
                }
                pickerKind = null
            },
        )
    }
}
