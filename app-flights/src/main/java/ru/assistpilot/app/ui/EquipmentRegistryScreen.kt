package ru.assistpilot.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.assistpilot.app.cabinet.CabinetData
import ru.assistpilot.app.cabinet.CabinetRepository
import ru.assistpilot.app.cabinet.DjiCatalog
import ru.assistpilot.app.cabinet.EquipmentAutofill
import ru.assistpilot.app.cabinet.EquipmentCatalog
import ru.assistpilot.app.cabinet.EquipmentRecord
import ru.assistpilot.app.cabinet.ModuleMode
import ru.assistpilot.app.ui.theme.AssistColors
import java.util.UUID

@Composable
fun EquipmentRegistryScreen(
    repo: CabinetRepository,
    catalog: DjiCatalog,
    equipmentCatalog: EquipmentCatalog,
    data: CabinetData,
    onBack: () -> Unit,
) {
    var tab by remember { mutableStateOf("dji") }
    var customKind by remember { mutableStateOf("transmitter") }
    var notice by remember { mutableStateOf<String?>(null) }
    val allTransmitters = equipmentCatalog.transmitters + data.equipment.filter { it.kind == "transmitter" }
    val allReceivers = equipmentCatalog.receivers + data.equipment.filter { it.kind == "receiver" }
    val allVideo = equipmentCatalog.videoReceivers + data.equipment.filter { it.kind == "video_receiver" }
    val allEquip = equipmentCatalog.builtInAll() + data.equipment

    CabinetTopBar(title = "СПРАВОЧНИК АППАРАТУРЫ", onBack = onBack)
    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        InfoCallout(equipmentCatalog.snapshotNote.ifBlank { "Реестр аппаратуры: DJI / RadioMaster / свой пульт. Справочник-снапшот v1 — расширяется." }, color = AssistColors.TextMuted)
        CabinetSegmented(
            options = listOf("dji" to "КАТАЛОГ DJI", "rm" to "RADIOMASTER", "custom" to "СВОЙ ПУЛЬТ / АППАРАТУРА"),
            selected = tab,
            onSelect = { tab = it; notice = null },
        )
        notice?.let { InfoCallout(it, color = AssistColors.TextSecondary) }
        when (tab) {
            "dji" -> {
                SectionLabel("DJI · ПЕРВАЯ ОЧЕРЕДЬ (${catalog.models.count { it.queue == 1 }})")
                for (model in catalog.models.filter { it.queue == 1 }) {
                    val controller = model.stockControllerId.takeIf { it.isNotBlank() }?.let { equipmentCatalog.byId(it) }
                    DjiModelCard(model, controller)
                }
                SectionLabel("DJI · ОЧЕРЕДЬ 2 (${catalog.models.count { it.queue == 2 }})")
                for (model in catalog.models.filter { it.queue == 2 }) {
                    val controller = model.stockControllerId.takeIf { it.isNotBlank() }?.let { equipmentCatalog.byId(it) }
                    DjiModelCard(model, controller)
                }
                SectionLabel("DJI · ВИДЕОПРИЁМНИКИ (${allVideo.count { it.brand == "DJI" }})")
                for (vr in allVideo.filter { it.brand == "DJI" }) {
                    EquipmentCard(vr, highlightNotes = true, allEquipment = allEquip)
                }
                ActionButton(text = "＋ СВОЙ ВИДЕОПРИЁМНИК", onClick = { customKind = "video_receiver"; tab = "custom" }, modifier = Modifier.fillMaxWidth(), selected = false)
            }
            "rm" -> {
                SectionLabel("RADIOMASTER · ПУЛЬТЫ · ПЕРВАЯ ОЧЕРЕДЬ (${allTransmitters.count { it.brand == "RadioMaster" && it.queue == 1 && !it.surface }})")
                for (tx in allTransmitters.filter { it.brand == "RadioMaster" && it.queue == 1 && !it.surface }) {
                    EquipmentCard(tx, highlightNotes = true, allEquipment = allEquip, onClone = {
                        val copy = tx.copy(
                            id = "my-${tx.id}-${UUID.randomUUID().toString().take(8)}",
                            model = "${tx.model} · моя связка",
                            builtIn = false,
                            source = "Копия каталожной записи (кабинет)",
                        )
                        repo.addEquipment(copy)
                        notice = "Копия пульта добавлена в «СВОЙ ПУЛЬТ / АППАРАТУРА» — привяжите внешний модуль в разделе «СВОЙ»"
                    })
                }
                ActionButton(text = "＋ СВОЙ ПУЛЬТ", onClick = { customKind = "transmitter"; tab = "custom" }, modifier = Modifier.fillMaxWidth(), selected = false)
                SectionLabel("RADIOMASTER · АРХИВ (СНЯТ С ПРОДАЖИ) (${allTransmitters.count { it.brand == "RadioMaster" && it.queue == 2 }})")
                for (tx in allTransmitters.filter { it.brand == "RadioMaster" && it.queue == 2 }) {
                    EquipmentCard(tx, highlightNotes = true, allEquipment = allEquip, onClone = {
                        val copy = tx.copy(
                            id = "my-${tx.id}-${UUID.randomUUID().toString().take(8)}",
                            model = "${tx.model} · моя связка",
                            builtIn = false,
                            source = "Копия каталожной записи (кабинет)",
                        )
                        repo.addEquipment(copy)
                        notice = "Копия пульта добавлена в «СВОЙ ПУЛЬТ / АППАРАТУРА» — привяжите внешний модуль в разделе «СВОЙ»"
                    })
                }
                SectionLabel("RADIOMASTER · ПРИЁМНИКИ (${allReceivers.count { it.brand == "RadioMaster" }})")
                for (rx in allReceivers.filter { it.brand == "RadioMaster" }) {
                    EquipmentCard(rx, highlightNotes = true, allEquipment = allEquip)
                }
                ActionButton(text = "＋ СВОЙ ПРИЁМНИК", onClick = { customKind = "receiver"; tab = "custom" }, modifier = Modifier.fillMaxWidth(), selected = false)
                SectionLabel("ВНЕШНИЕ МОДУЛИ (${equipmentCatalog.externalModules.size + data.equipment.count { it.kind == "external_module" }})")
                for (m in equipmentCatalog.externalModules + data.equipment.filter { it.kind == "external_module" }) {
                    EquipmentCard(m, highlightNotes = true, allEquipment = allEquip)
                }
                ActionButton(text = "＋ СВОЙ ВНЕШНИЙ МОДУЛЬ", onClick = { customKind = "external_module"; tab = "custom" }, modifier = Modifier.fillMaxWidth(), selected = false)
                SectionLabel("SURFACE — НЕ ДЛЯ БВС (${equipmentCatalog.surfaceControllers.size})")
                for (s in equipmentCatalog.surfaceControllers) {
                    EquipmentCard(s, highlightNotes = true, allEquipment = allEquip)
                }
            }
            else -> {
                CustomEquipmentForm(
                    repo = repo,
                    data = data,
                    equipmentCatalog = equipmentCatalog,
                    kind = customKind,
                    onKindChange = { customKind = it },
                    onMessage = { notice = it },
                )
            }
        }
    }
}

@Composable
private fun DjiModelCard(model: ru.assistpilot.app.cabinet.CatalogModel, controller: EquipmentRecord?) {
    SettingsCard(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(text = model.model, color = AssistColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (model.queue == 2) StatusBadge("ОЧЕРЕДЬ 2", AssistColors.TextMuted)
            }
            Text(
                text = "Тип: ${ru.assistpilot.app.cabinet.DroneType.label(model.type)} · макс. взлётная масса: ${model.maxTakeoffMassG.ifBlank { "уточнить" }} г · размер: ${model.sizeInches}″ · двигатели: ${model.motorCount} × ${model.motorType}",
                color = AssistColors.TextSecondary,
                fontSize = 10.5.sp,
                lineHeight = 14.sp,
            )
            Text(
                text = "Управление: ${model.controlFrequencies.ifBlank { "уточнить" }} · дальность FCC: ${model.rangeFccKm.ifBlank { "уточнить" }} км · CE: ${model.rangeCeKm.ifBlank { "уточнить" }} км",
                color = AssistColors.TextSecondary,
                fontSize = 10.5.sp,
                lineHeight = 14.sp,
            )
            Text(
                text = "АКБ: ${model.batteryChemistry} · ${model.batteryS}S · ${model.batteryCapacityMah} мАч",
                color = AssistColors.TextSecondary,
                fontSize = 10.5.sp,
            )
            if (controller != null) {
                Text(
                    text = "Штатный пульт: ${controller.brand} ${controller.model} · модуль ${controller.moduleVersion} · ${controller.frequencies} · FCC ${controller.maxPowerFccMw} мВт / EU-LBT ${controller.maxPowerEuLbtMw} мВт · питание ${controller.powerSupply} · масса ${controller.massWithoutBatteryG} г · ${controller.displaySticks}",
                    color = AssistColors.TextMuted,
                    fontSize = 9.5.sp,
                    lineHeight = 13.sp,
                )
                if (controller.notes.isNotBlank()) {
                    Text(text = "Пульт: ${controller.notes}", color = AssistColors.Warning, fontSize = 9.5.sp, lineHeight = 13.sp)
                }
            }
            if (model.unconfirmed.isNotBlank()) {
                Text(text = model.unconfirmed, color = AssistColors.Warning, fontSize = 9.5.sp, lineHeight = 13.sp)
            }
        }
    }
}

@Composable
private fun EquipmentCard(
    record: EquipmentRecord,
    highlightNotes: Boolean,
    allEquipment: List<EquipmentRecord> = emptyList(),
    onClone: (() -> Unit)? = null,
) {
    SettingsCard(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(text = record.displayName, color = AssistColors.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (record.queue == 2) StatusBadge("АРХИВ · СНЯТ С ПРОДАЖИ", AssistColors.Warning)
                if (record.surface) StatusBadge("SURFACE — НЕ ДЛЯ БВС", AssistColors.Warning)
                if (record.isDualBand) StatusBadge("2 ДИАПАЗОНА", AssistColors.Accent)
                if (record.kind == "transmitter") {
                    if (record.notes.contains("уточнить", ignoreCase = true)) StatusBadge("УТОЧНИТЬ", AssistColors.Warning)
                } else if (record.notes.contains("уточнить", ignoreCase = true) || record.channelsCount.contains("уточнить")) {
                    StatusBadge("УТОЧНИТЬ", AssistColors.Warning)
                }
            }
            when (record.kind) {
                "transmitter" -> {
                    Text(text = "Модуль: ${record.moduleVersion.ifBlank { "уточнить" }} · частоты: ${record.frequencies.ifBlank { "уточнить" }} · режим: ${ModuleMode.label(record.moduleMode)}", color = AssistColors.TextSecondary, fontSize = 10.5.sp, lineHeight = 14.sp)
                    Text(text = "Мощность: FCC ${record.maxPowerFccMw.ifBlank { "уточнить" }} мВт · EU-LBT ${record.maxPowerEuLbtMw.ifBlank { "уточнить" }} мВт", color = AssistColors.TextSecondary, fontSize = 10.5.sp, lineHeight = 14.sp)
                    Text(text = "Питание: ${record.powerSupply.ifBlank { "уточнить" }} · масса без АКБ: ${record.massWithoutBatteryG.ifBlank { "уточнить" }} г · протокол: ${record.protocolText.ifBlank { "уточнить" }}", color = AssistColors.TextSecondary, fontSize = 10.5.sp, lineHeight = 14.sp)
                    if (record.displaySticks.isNotBlank()) Text(text = "Дисплей/стики: ${record.displaySticks}", color = AssistColors.TextMuted, fontSize = 10.sp)
                    if (record.installedModuleId.isNotBlank()) {
                        val mod = allEquipment.firstOrNull { it.id == record.installedModuleId }
                        Text(text = "Установлен внешний модуль: ${mod?.displayName ?: record.installedModuleId}", color = AssistColors.Accent, fontSize = 10.sp)
                    }
                }
                "external_module" -> {
                    Text(text = "Модуль: ${record.moduleVersion.ifBlank { "уточнить" }} · частоты: ${record.frequencies.ifBlank { "уточнить" }} · режим: ${ModuleMode.label(record.moduleMode)} · разъём: ${record.connectorType.ifBlank { "уточнить" }}", color = AssistColors.TextSecondary, fontSize = 10.5.sp, lineHeight = 14.sp)
                    Text(text = "Мощность: FCC ${record.maxPowerFccMw.ifBlank { "уточнить" }} мВт · EU-LBT ${record.maxPowerEuLbtMw.ifBlank { "уточнить" }} мВт · питание: ${record.powerSupply.ifBlank { "уточнить" }} · протокол: ${record.protocolText.ifBlank { "уточнить" }}", color = AssistColors.TextSecondary, fontSize = 10.5.sp, lineHeight = 14.sp)
                }
                "receiver" -> {
                    Text(text = "Протокол: ${record.protocolText.ifBlank { "уточнить" }} · частота: ${record.frequencies.ifBlank { "уточнить" }} · режим: ${ModuleMode.label(record.moduleMode)}", color = AssistColors.TextSecondary, fontSize = 10.5.sp, lineHeight = 14.sp)
                    Text(text = "Каналы: ${record.channelsCount.ifBlank { "уточнить" }} · антенна: ${record.antennaType.ifBlank { "уточнить" }}", color = AssistColors.TextSecondary, fontSize = 10.5.sp, lineHeight = 14.sp)
                }
                else -> {
                    Text(text = "Протокол: ${record.protocolText.ifBlank { "уточнить" }} · частота: ${record.frequencies.ifBlank { "уточнить" }} · антенна: ${record.antennaType.ifBlank { "уточнить" }}", color = AssistColors.TextSecondary, fontSize = 10.5.sp, lineHeight = 14.sp)
                }
            }
            if (record.notes.isNotBlank()) {
                Text(text = record.notes, color = if (highlightNotes && record.notes.contains("уточнить", ignoreCase = true)) AssistColors.Warning else AssistColors.TextMuted, fontSize = 9.5.sp, lineHeight = 13.sp)
            }
            if (onClone != null) {
                Spacer(Modifier.height(6.dp))
                ActionButton(
                    text = "СОЗДАТЬ СВОЮ СВЯЗКУ (КОПИЯ В КАБИНЕТ)",
                    onClick = onClone,
                    modifier = Modifier.fillMaxWidth(),
                    selected = false,
                )
            }
        }
    }
}

@Composable
private fun CustomEquipmentForm(
    repo: CabinetRepository,
    data: CabinetData,
    equipmentCatalog: EquipmentCatalog,
    kind: String,
    onKindChange: (String) -> Unit,
    onMessage: (String) -> Unit,
) {
    var editingId by remember { mutableStateOf<String?>(null) }
    var brand by remember { mutableStateOf("") }
    var model by remember { mutableStateOf("") }
    var moduleVersion by remember { mutableStateOf("") }
    var frequencies by remember { mutableStateOf("") }
    var fcc by remember { mutableStateOf("") }
    var lbt by remember { mutableStateOf("") }
    var powerSupply by remember { mutableStateOf("") }
    var mass by remember { mutableStateOf("") }
    var protocolText by remember { mutableStateOf("") }
    var displaySticks by remember { mutableStateOf("") }
    var channelsCount by remember { mutableStateOf("") }
    var antennaType by remember { mutableStateOf("") }
    var connectorType by remember { mutableStateOf("") }
    var installedModuleId by remember { mutableStateOf("") }
    var moduleMode by remember { mutableStateOf(ModuleMode.SINGLE) }
    var notes by remember { mutableStateOf("") }
    var modulePicker by remember { mutableStateOf(false) }

    fun load(record: EquipmentRecord) {
        editingId = record.id
        onKindChange(record.kind)
        brand = record.brand; model = record.model; moduleVersion = record.moduleVersion; frequencies = record.frequencies
        fcc = record.maxPowerFccMw; lbt = record.maxPowerEuLbtMw; powerSupply = record.powerSupply; mass = record.massWithoutBatteryG
        protocolText = record.protocolText; displaySticks = record.displaySticks; channelsCount = record.channelsCount; antennaType = record.antennaType; notes = record.notes
        connectorType = record.connectorType; installedModuleId = record.installedModuleId
        moduleMode = record.moduleMode.ifBlank { ModuleMode.SINGLE }
    }

    InfoCallout("«СВОЙ ПУЛЬТ / СВОЯ АППАРАТУРА»: ручной ввод по тем же полям; после сохранения запись работает в реестре как обычная и доступна для выбора в конфигурациях. Записи кабинета — данные владельца, в общий каталог они не попадают.", color = AssistColors.TextMuted)
    Spacer(Modifier.height(4.dp))
    SectionLabel("ВИД АППАРАТУРЫ")
    Spacer(Modifier.height(4.dp))
    CabinetSegmented(
        options = listOf(
            "transmitter" to "ПУЛЬТ",
            "receiver" to "ПРИЁМНИК",
            "video_receiver" to "ВИДЕОПРИЁМНИК",
            "external_module" to "ВНЕШНИЙ МОДУЛЬ",
        ),
        selected = kind,
        onSelect = { newKind ->
            onKindChange(newKind)
            if ((newKind == "receiver" || newKind == "video_receiver") && moduleMode == ModuleMode.SWITCHABLE) {
                moduleMode = ModuleMode.SINGLE
            }
        },
    )
    Spacer(Modifier.height(6.dp))
    CabinetField("Бренд", brand, { brand = it }, "Например: RadioMaster, DJI, самосбор.")
    CabinetField("Модель / название", model, { model = it }, "Пользовательское или каталожное название.")
    if (kind == "transmitter" || kind == "external_module") {
        CabinetField("Версия модуля", moduleVersion, { moduleVersion = it }, "ELRS / CC2500 / 4-in-1 / фирменный RF.")
        CabinetField("Диапазоны частот", frequencies, { frequencies = it }, "2.4 ГГц / 868 / 915 / 900 МГц; для двухдиапазонного укажите через «+» (например: 2.4 ГГц + 900 МГц).")
        CabinetField("Макс. мощность FCC, мВт", fcc, { fcc = it }, "Отдельно от EU-LBT: для РФ значим FCC-вариант; если неизвестно — «уточнить».")
        CabinetField("Макс. мощность EU-LBT, мВт", lbt, { lbt = it }, "Отдельная строка EU-LBT; если неизвестно — «уточнить».")
        CabinetField("Питание", powerSupply, { powerSupply = it }, "2×18650 / 2×21700 / LiPo 2S / встроенная АКБ.")
        CabinetField("Масса без батареи, г", mass, { mass = it }, "Число или «уточнить».")
        CabinetField("Протокол (текст)", protocolText, { protocolText = it }, "Например: ELRS, Crossfire/CRSF, CC2500 или свой — свободный ввод, не блокируется; справочник протоколов — В3б.")
        Spacer(Modifier.height(4.dp))
        SectionLabel("РЕЖИМ МОДУЛЯ")
        Spacer(Modifier.height(4.dp))
        CabinetSegmented(
            options = listOf(
                ModuleMode.SINGLE to "ОДНОДИАПАЗОННЫЙ",
                ModuleMode.SWITCHABLE to "ПЕРЕКЛЮЧАЕМЫЙ (2,4 ИЛИ 900)",
                ModuleMode.SIMULTANEOUS to "Gemini-XROSSBAND (A+B)",
            ),
            selected = moduleMode,
            onSelect = { moduleMode = it },
        )
        InfoCallout("Режим задаёт пути связи: однодиапазонный — один путь; переключаемый — одна строка-путь с выбором диапазона; Gemini-XROSSBAND — пути A, B и A+B сразу.", color = AssistColors.TextMuted)
        if (kind == "external_module") {
            CabinetField("Разъём", connectorType, { connectorType = it }, "JR / Nano / Lite / Micro — свободный ввод.")
        } else {
            CabinetField("Дисплей / стики (факультативно)", displaySticks, { displaySticks = it }, "Например: OLED, стики Hall, EdgeTX.")
            val modules = equipmentCatalog.externalModules + data.equipment.filter { it.kind == "external_module" }
            val selectedModule = modules.firstOrNull { it.id == installedModuleId }
            Spacer(Modifier.height(4.dp))
            SectionLabel("УСТАНОВЛЕННЫЙ ВНЕШНИЙ МОДУЛЬ")
            Spacer(Modifier.height(4.dp))
            Text(
                text = selectedModule?.let { "Выбран: ${it.displayName} · ${it.frequencies} · FCC ${it.maxPowerFccMw} / EU-LBT ${it.maxPowerEuLbtMw} мВт" } ?: "не выбран",
                color = if (selectedModule != null) AssistColors.Accent else AssistColors.TextMuted,
                fontSize = 10.5.sp,
                lineHeight = 14.sp,
            )
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionButton(text = "ВЫБРАТЬ МОДУЛЬ", onClick = { modulePicker = true }, modifier = Modifier.weight(1f), selected = false)
                if (installedModuleId.isNotBlank()) {
                    ActionButton(text = "СБРОСИТЬ", onClick = { installedModuleId = "" }, modifier = Modifier.weight(1f), selected = false)
                }
            }
            InfoCallout("Личные связки (пульт + установленный модуль) хранятся только в вашем кабинете и не попадают в общий каталог. Модуль добавляет отдельные строки-каналы на каждый диапазон.", color = AssistColors.TextMuted)
            if (modulePicker) {
                EquipmentPickerDialog(
                    title = "ВЫБРАТЬ ВНЕШНИЙ МОДУЛЬ",
                    records = modules,
                    onDismiss = { modulePicker = false },
                    onSelect = { installedModuleId = it.id; modulePicker = false },
                )
            }
        }
    } else {
        CabinetField("Протокол (текст)", protocolText, { protocolText = it }, "Для приёмника — ELRS, FrSky и т.п.; свободный ввод.")
        CabinetField("Диапазон частот", frequencies, { frequencies = it }, "2.4 ГГц / 868 / 915 / 2.4+900.")
        CabinetField("Канальность", channelsCount, { channelsCount = it }, "Число каналов или «уточнить».")
        CabinetField("Антенна (тип/разъём)", antennaType, { antennaType = it }, "U.FL/IPEX, SMA, встроенная; факультативно.")
        Spacer(Modifier.height(4.dp))
        SectionLabel(if (kind == "video_receiver") "РЕЖИМ ВИДЕОПРИЁМНИКА" else "РЕЖИМ ПРИЁМНИКА")
        Spacer(Modifier.height(4.dp))
        CabinetSegmented(
            options = listOf(
                ModuleMode.SINGLE to "ОДНОДИАПАЗОННЫЙ",
                ModuleMode.SIMULTANEOUS to "ДВУХДИАПАЗОННЫЙ GEMINI (2,4 + 900/915)",
            ),
            selected = moduleMode,
            onSelect = { moduleMode = it },
        )
        InfoCallout("Для двухдиапазонного укажите оба диапазона через «+» в поле частот (например: 2.4 ГГц + 915 МГц). Путь «A+B сразу» появится в конфигурации только при двухдиапазонном приёмнике; при однодиапазонном — только его частота.", color = AssistColors.TextMuted)
    }
    CabinetField("Примечания / пометки «уточнить»", notes, { notes = it }, "Всё, что не подтверждено официально, помечайте «уточнить».", singleLine = false)
    Spacer(Modifier.height(6.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ActionButton(
            text = if (editingId == null) "СОХРАНИТЬ В РЕЕСТР" else "ОБНОВИТЬ ЗАПИСЬ",
            onClick = {
                if (model.isBlank() && brand.isBlank()) {
                    onMessage("Укажите бренд или модель аппаратуры")
                    return@ActionButton
                }
                val parsedBands = EquipmentAutofill.parseBands(frequencies)
                val bands = when (kind) {
                    "receiver", "video_receiver" ->
                        if (moduleMode == ModuleMode.SIMULTANEOUS) parsedBands else parsedBands.take(1)
                    else -> if (parsedBands.size > 1) parsedBands else emptyList()
                }
                val record = EquipmentRecord(
                    id = editingId ?: UUID.randomUUID().toString(),
                    kind = kind, brand = brand.trim(), model = model.trim(), moduleVersion = moduleVersion.trim(),
                    frequencies = frequencies.trim(), maxPowerFccMw = fcc.trim(), maxPowerEuLbtMw = lbt.trim(),
                    powerSupply = powerSupply.trim(), massWithoutBatteryG = mass.trim(), protocolText = protocolText.trim(),
                    displaySticks = displaySticks.trim(), channelsCount = channelsCount.trim(), antennaType = antennaType.trim(),
                    connectorType = connectorType.trim(), installedModuleId = if (kind == "transmitter") installedModuleId else "",
                    moduleMode = moduleMode,
                    simultaneousDualBand = moduleMode == ModuleMode.SIMULTANEOUS,
                    notes = notes.trim(), builtIn = false, bandList = bands, source = "Пользовательский ввод (кабинет)",
                )
                if (editingId == null) repo.addEquipment(record) else repo.updateEquipment(record)
                editingId = record.id
                onMessage(
                    when (record.kind) {
                        "transmitter" -> "Свой пульт сохранён и доступен в реестре"
                        "external_module" -> "Свой внешний модуль сохранён и доступен в реестре"
                        else -> "Своя аппаратура сохранена и доступна в реестре"
                    },
                )
            },
            modifier = Modifier.weight(1f),
        )
        ActionButton(
            text = "НОВЫЙ",
            onClick = {
                editingId = null; onKindChange("transmitter"); brand = ""; model = ""; moduleVersion = ""; frequencies = ""; fcc = ""; lbt = ""
                powerSupply = ""; mass = ""; protocolText = ""; displaySticks = ""; channelsCount = ""; antennaType = ""; notes = ""
                connectorType = ""; installedModuleId = ""
                moduleMode = ModuleMode.SINGLE
            },
            modifier = Modifier.weight(1f),
            selected = false,
        )
    }
    Spacer(Modifier.height(10.dp))
    SectionLabel("МОИ ЗАПИСИ (${data.equipment.size})")
    if (data.equipment.isEmpty()) {
        InfoCallout("Пока нет своих записей. Добавьте пульт/приёмник/видеоприёмник — после сохранения он появится в выборе аппаратуры в конфигурациях.", color = AssistColors.TextMuted)
    }
    for (rec in data.equipment) {
        SettingsCard(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth()) {
                Text(text = "${rec.displayName} · ${when (rec.kind) { "receiver" -> "приёмник"; "video_receiver" -> "видеоприёмник"; "external_module" -> "внешний модуль"; else -> "пульт" }}", color = AssistColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text(text = "Модуль: ${rec.moduleVersion.ifBlank { "—" }} · частоты: ${rec.frequencies.ifBlank { "—" }} · FCC ${rec.maxPowerFccMw.ifBlank { "—" }} / EU-LBT ${rec.maxPowerEuLbtMw.ifBlank { "—" }} мВт", color = AssistColors.TextSecondary, fontSize = 10.sp, lineHeight = 13.sp)
                Spacer(Modifier.height(5.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionButton(text = "ИЗМЕНИТЬ", onClick = { load(rec) }, modifier = Modifier.weight(1f), selected = false)
                    ActionButton(text = "УДАЛИТЬ", onClick = {
                        repo.deleteEquipment(rec.id)
                        if (editingId == rec.id) editingId = null
                        onMessage("Запись удалена из реестра")
                    }, modifier = Modifier.weight(1f), danger = true)
                }
            }
        }
    }
}
