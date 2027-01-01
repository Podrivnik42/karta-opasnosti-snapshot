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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.delay
import ru.assistpilot.app.cabinet.Applicant
import ru.assistpilot.app.cabinet.CabinetData
import ru.assistpilot.app.cabinet.CabinetReadiness
import ru.assistpilot.app.cabinet.CabinetRepository
import ru.assistpilot.app.cabinet.DjiCatalog
import ru.assistpilot.app.cabinet.Drone
import ru.assistpilot.app.cabinet.DroneConfiguration
import ru.assistpilot.app.cabinet.DroneType
import ru.assistpilot.app.cabinet.EquipmentCatalog
import ru.assistpilot.app.cabinet.EraGlonass
import ru.assistpilot.app.cabinet.ExternalPilot
import ru.assistpilot.app.cabinet.MaskField
import ru.assistpilot.app.cabinet.NotificationContacts
import ru.assistpilot.app.cabinet.RegistrationStatus
import ru.assistpilot.app.ui.theme.AssistColors
import java.util.UUID

const val CABINET_PRIVACY_TEXT =
    "Личный кабинет нужен для качественной работы с административным разделом: все документы там заполняются автоматически.\n" +
        "Данные остаются только на вашем устройстве: мы никуда не регистрируем вас и ничего не передаём."

sealed interface CabinetRoute {
    data object Home : CabinetRoute
    data object Applicant : CabinetRoute
    data object ExternalPilot : CabinetRoute
    data object Drones : CabinetRoute
    data object AddDrone : CabinetRoute
    data class DroneDetail(val droneId: String) : CabinetRoute
    data class ConfigEditor(val droneId: String, val configId: String) : CabinetRoute
    data object Equipment : CabinetRoute
    data object Era : CabinetRoute
    data object Contacts : CabinetRoute
}

@Composable
fun CabinetScreen(repo: CabinetRepository, catalog: DjiCatalog, onClose: () -> Unit) {
    val data by repo.data.collectAsState()
    val context = LocalContext.current
    val equipmentCatalog = remember { EquipmentCatalog(context) }
    var route by remember { mutableStateOf<CabinetRoute>(CabinetRoute.Home) }
    var message by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(message) {
        if (message != null) {
            delay(4200)
            message = null
        }
    }
    Box(Modifier.fillMaxSize().background(AssistColors.Night).clickable(onClick = {})) {
        Column(Modifier.fillMaxSize().navigationBarsPadding()) {
            when (val r = route) {
                CabinetRoute.Home -> CabinetHome(
                    repo = repo,
                    data = data,
                    onClose = onClose,
                    onNavigate = { route = it },
                    onMessage = { message = it },
                )
                CabinetRoute.Applicant -> ApplicantScreen(
                    initial = data.applicant,
                    onBack = { route = CabinetRoute.Home },
                    onSave = { applicant ->
                        repo.updateApplicant(applicant)
                        message = "Заявитель сохранён"
                        route = CabinetRoute.Home
                    },
                )
                CabinetRoute.ExternalPilot -> ExternalPilotScreen(
                    initial = data.externalPilot,
                    onBack = { route = CabinetRoute.Home },
                    onSave = { block ->
                        repo.updateExternalPilot(block)
                        message = "Допуск внешнего пилота сохранён"
                        route = CabinetRoute.Home
                    },
                )
                CabinetRoute.Drones -> DronesListScreen(
                    data = data,
                    onBack = { route = CabinetRoute.Home },
                    onOpenDrone = { route = CabinetRoute.DroneDetail(it) },
                    onAddDrone = { route = CabinetRoute.AddDrone },
                    onMessage = { message = it },
                )
                CabinetRoute.AddDrone -> AddDroneFlowScreen(
                    repo = repo,
                    catalog = catalog,
                    equipmentCatalog = equipmentCatalog,
                    data = data,
                    onBack = { route = CabinetRoute.Drones },
                    onAdded = { droneId ->
                        message = "Дрон добавлен в личный кабинет"
                        route = CabinetRoute.DroneDetail(droneId)
                    },
                )
                is CabinetRoute.DroneDetail -> DroneDetailScreen(
                    repo = repo,
                    data = data,
                    droneId = r.droneId,
                    onBack = { route = CabinetRoute.Drones },
                    onOpenConfig = { configId -> route = CabinetRoute.ConfigEditor(r.droneId, configId) },
                    onMessage = { message = it },
                )
                is CabinetRoute.ConfigEditor -> ConfigurationEditorScreen(
                    repo = repo,
                    data = data,
                    equipmentCatalog = equipmentCatalog,
                    droneId = r.droneId,
                    configId = r.configId,
                    quickMode = false,
                    onExit = { route = CabinetRoute.DroneDetail(r.droneId) },
                    onMessage = { message = it },
                )
                CabinetRoute.Era -> EraScreen(
                    initial = data.eraGlonass,
                    onBack = { route = CabinetRoute.Home },
                    onSave = { block ->
                        repo.updateEraGlonass(block)
                        message = "ЭРА-ГЛОНАСС сохранена"
                        route = CabinetRoute.Home
                    },
                )
                CabinetRoute.Contacts -> ContactsScreen(
                    initial = data.notificationContacts,
                    onBack = { route = CabinetRoute.Home },
                    onSave = { contacts ->
                        repo.updateNotificationContacts(contacts)
                        message = "Контакты сохранены"
                        route = CabinetRoute.Home
                    },
                )
                CabinetRoute.Equipment -> EquipmentRegistryScreen(
                    repo = repo,
                    catalog = catalog,
                    equipmentCatalog = equipmentCatalog,
                    data = data,
                    onBack = { route = CabinetRoute.Home },
                )
            }
        }
        message?.let { text ->
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(AssistColors.PanelElevated.copy(alpha = 0.96f))
                    .border(1.dp, AssistColors.Accent.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 9.dp),
            ) {
                Text(text = text, color = AssistColors.TextPrimary, fontSize = 11.5.sp, lineHeight = 15.sp)
            }
        }
        if (!data.onboardingShown) {
            PrivacyIntroDialog(onDismiss = { repo.setOnboardingShown() })
        }
    }
}

@Composable
private fun PrivacyIntroDialog(onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = AssistColors.Panel,
            border = BorderStroke(1.dp, AssistColors.BorderBright.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(18.dp)) {
                SectionLabel("ЛИЧНЫЙ КАБИНЕТ")
                Spacer(Modifier.height(10.dp))
                Text(
                    text = CABINET_PRIVACY_TEXT,
                    color = AssistColors.TextPrimary,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                )
                Spacer(Modifier.height(14.dp))
                ActionButton(text = "ПОНЯТНО", onClick = onDismiss, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun CabinetHome(
    repo: CabinetRepository,
    data: CabinetData,
    onClose: () -> Unit,
    onNavigate: (CabinetRoute) -> Unit,
    onMessage: (String) -> Unit,
) {
    CabinetTopBar(title = "ЛИЧНЫЙ КАБИНЕТ", onBack = onClose, backLabel = "ЗАКРЫТЬ")
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        InfoCallout(
            "Данные хранятся только на устройстве: текстовые поля — в шифрованном хранилище (EncryptedSharedPreferences), фото — в приватной папке приложения. Сети и аналитики из кабинета нет.",
            color = AssistColors.TextMuted,
        )
        val activeDrone = data.drones.firstOrNull { it.id == data.activeDroneId } ?: data.drones.firstOrNull { it.priority } ?: data.drones.firstOrNull()
        val activeConfig = activeDrone?.configurations?.firstOrNull { it.id == data.activeConfigurationId } ?: activeDrone?.configurations?.firstOrNull()
        val priority = data.drones.firstOrNull { it.priority }
        SettingRow(
            title = "ЗАЯВИТЕЛЬ",
            subtitle = when (data.applicant.status) {
                "ip" -> "ИП · ${data.applicant.fullName.ifBlank { "не заполнено" }}"
                "legal" -> "Юрлицо · ${data.applicant.orgName.ifBlank { "не заполнено" }}"
                else -> "Физлицо · ${data.applicant.fullName.ifBlank { "не заполнено" }}"
            },
            onClick = { onNavigate(CabinetRoute.Applicant) },
        )
        SettingRow(
            title = "ДОПУСК ВНЕШНЕГО ПИЛОТА",
            subtitle = if (data.externalPilot.enabled) "Включён · ${data.externalPilot.certificateType.ifBlank { "свидетельство" }} ${data.externalPilot.number}" else "Опционально · не заполнено",
            onClick = { onNavigate(CabinetRoute.ExternalPilot) },
        )
        SettingRow(
            title = "ДРОНЫ",
            subtitle = "Дронов: ${data.drones.size}" + (priority?.let { " · приоритетный: ${it.name.ifBlank { "без имени" }}" } ?: " · приоритетный не выбран"),
            onClick = { onNavigate(CabinetRoute.Drones) },
        )
        SettingRow(
            title = "СПРАВОЧНИК АППАРАТУРЫ",
            subtitle = "Реестр: каталог DJI · RadioMaster · свой пульт/приёмник/видеоприёмник",
            onClick = { onNavigate(CabinetRoute.Equipment) },
        )
        SettingRow(
            title = "КОНФИГУРАЦИИ",
            subtitle = if (activeDrone != null) {
                "${activeDrone.name.ifBlank { "Дрон" }} · ${activeConfig?.name ?: "нет конфигураций"}"
            } else "Сначала добавьте дрон в разделе «Дроны»",
            onClick = {
                if (activeDrone != null) onNavigate(CabinetRoute.DroneDetail(activeDrone.id)) else onMessage("Сначала добавьте дрон в разделе «Дроны»")
            },
        )
        SettingRow(
            title = "ЭРА-ГЛОНАСС",
            subtitle = if (data.eraGlonass.confirmed) "Кабинет подтверждён · ${data.eraGlonass.date}" else "Кабинет не подтверждён",
            onClick = { onNavigate(CabinetRoute.Era) },
        )
        SettingRow(
            title = "КОНТАКТЫ ДЛЯ УВЕДОМЛЕНИЙ",
            subtitle = listOf(data.notificationContacts.phone, data.notificationContacts.email).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "не заполнено" },
            onClick = { onNavigate(CabinetRoute.Contacts) },
        )
        Spacer(Modifier.height(6.dp))
        ActionButton(
            text = "ВЫГРУЗИТЬ ДАННЫЕ КАБИНЕТА (JSON)",
            onClick = {
                val f = repo.exportJson()
                onMessage("Выгружено в приватную папку: ${f.absolutePath}")
            },
            modifier = Modifier.fillMaxWidth(),
        )
        InfoCallout("Импорт данных кабинета появится в В2+. Сеть из кабинета не используется.", color = AssistColors.TextMuted)
    }
}

@Composable
private fun ApplicantScreen(
    initial: Applicant,
    onBack: () -> Unit,
    onSave: (Applicant) -> Unit,
) {
    var a by remember { mutableStateOf(initial) }
    CabinetTopBar(title = "ЗАЯВИТЕЛЬ", onBack = onBack)
    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp).padding(bottom = 24.dp),
    ) {
        InfoCallout("Статус заявителя определяет состав данных для бланков. Поля можно заполнять постепенно — сохранение не блокируется.", color = AssistColors.TextMuted)
        Spacer(Modifier.height(8.dp))
        SectionLabel("СТАТУС")
        Spacer(Modifier.height(6.dp))
        CabinetSegmented(
            options = listOf("individual" to "ФИЗЛИЦО", "ip" to "ИП", "legal" to "ЮРЛИЦО"),
            selected = a.status,
            onSelect = { a = a.copy(status = it) },
        )
        Spacer(Modifier.height(12.dp))
        if (a.status == "legal") {
            SectionLabel("ЮРЛИЦО")
            Spacer(Modifier.height(6.dp))
            CabinetField("Наименование", a.orgName, { a = a.copy(orgName = it) }, "Как в учредительных документах — подставляется в бланки.")
            CabinetField("ОГРН", a.ogrn, { a = a.copy(ogrn = it) }, "15 цифр. Нужен для административных бланков.", mask = MaskField.OGRN)
            CabinetField("ИНН", a.inn, { a = a.copy(inn = it) }, "10 цифр для организации.", mask = MaskField.INN)
            CabinetField("Юридический адрес", a.legalAddress, { a = a.copy(legalAddress = it) }, "Адрес по ЕГРЮЛ — для документов.", singleLine = false)
            CabinetField("Фактический адрес", a.actualAddress, { a = a.copy(actualAddress = it) }, "Где организация фактически находится.", singleLine = false)
            CabinetField("Телефон", a.phone, { a = a.copy(phone = it) }, "Для связи по документам.", mask = MaskField.PHONE)
            CabinetField("Email", a.email, { a = a.copy(email = it) }, "Для уведомлений и отправки бланков.", mask = MaskField.EMAIL)
            Spacer(Modifier.height(6.dp))
            SectionLabel("ПОДПИСАНТ")
            Spacer(Modifier.height(6.dp))
            CabinetField("Должность", a.signatoryPosition, { a = a.copy(signatoryPosition = it) }, "Кто подписывает документы от организации.")
            CabinetField("ФИО подписанта", a.signatoryName, { a = a.copy(signatoryName = it) }, "Полностью, как в документах.")
            CabinetField("Основание полномочий", a.signatoryBasis, { a = a.copy(signatoryBasis = it) }, "Приказ, доверенность или устав — свободная формулировка.")
        } else {
            SectionLabel("ФИЗЛИЦО")
            Spacer(Modifier.height(6.dp))
            CabinetField("ФИО", a.fullName, { a = a.copy(fullName = it) }, "Полностью (фамилия, имя, отчество) — для всех бланков и документов.")
            CabinetField("Дата рождения", a.birthDate, { a = a.copy(birthDate = it) }, "Формат ДД.ММ.ГГГГ; подсказка мягкая.", mask = MaskField.DATE)
            CabinetField("Место рождения", a.birthPlace, { a = a.copy(birthPlace = it) }, "Город/населённый пункт, как в паспорте.")
            CabinetField("СНИЛС", a.snils, { a = a.copy(snils = it) }, "Маска XXX-XXX-XXX XX; помогает, но не блокирует ввод.", mask = MaskField.SNILS)
            CabinetField("Серия паспорта", a.passportSeries, { a = a.copy(passportSeries = it) }, "4 цифры.", mask = MaskField.PASSPORT_SERIES)
            CabinetField("Номер паспорта", a.passportNumber, { a = a.copy(passportNumber = it) }, "6 цифр.", mask = MaskField.PASSPORT_NUMBER)
            CabinetField("Кем выдан паспорт", a.passportIssuedBy, { a = a.copy(passportIssuedBy = it) }, "Свободная строка, как в паспорте.")
            CabinetField("Дата выдачи паспорта", a.passportIssuedDate, { a = a.copy(passportIssuedDate = it) }, "ДД.ММ.ГГГГ.", mask = MaskField.DATE)
            CabinetField("Адрес регистрации", a.address, { a = a.copy(address = it) }, "Адрес по месту регистрации — для заявлений.", singleLine = false)
            CabinetField("Телефон", a.phone, { a = a.copy(phone = it) }, "Для связи и уведомлений.", mask = MaskField.PHONE)
            CabinetField("Email", a.email, { a = a.copy(email = it) }, "Для отправки бланков и уведомлений.", mask = MaskField.EMAIL)
            if (a.status == "ip") {
                Spacer(Modifier.height(6.dp))
                SectionLabel("ИП")
                Spacer(Modifier.height(6.dp))
                CabinetField("ОГРНИП", a.ogrnip, { a = a.copy(ogrnip = it) }, "15 цифр; нужен для документов ИП.", mask = MaskField.OGRNIP)
                CabinetField("ИНН", a.inn, { a = a.copy(inn = it) }, "12 цифр для ИП.", mask = MaskField.INN)
            }
        }
        Spacer(Modifier.height(12.dp))
        ActionButton(text = "СОХРАНИТЬ", onClick = { onSave(a) }, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun ExternalPilotScreen(
    initial: ExternalPilot,
    onBack: () -> Unit,
    onSave: (ExternalPilot) -> Unit,
) {
    var p by remember { mutableStateOf(initial) }
    CabinetTopBar(title = "ДОПУСК ВНЕШНЕГО ПИЛОТА", onBack = onBack)
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp).padding(bottom = 24.dp)) {
        InfoCallout("Опциональный блок. Поля свободные, без проверки государственных документов — данные остаются на устройстве.", color = AssistColors.TextMuted)
        Spacer(Modifier.height(8.dp))
        SectionLabel("ЕСТЬ ДОПУСК")
        Spacer(Modifier.height(6.dp))
        CabinetSegmented(
            options = listOf("no" to "НЕТ", "yes" to "ДА"),
            selected = if (p.enabled) "yes" else "no",
            onSelect = { p = p.copy(enabled = it == "yes") },
        )
        Spacer(Modifier.height(10.dp))
        if (p.enabled) {
            CabinetField("Свидетельство / удостоверение", p.certificateType, { p = p.copy(certificateType = it) }, "Название документа — свободная строка.")
            CabinetField("Номер", p.number, { p = p.copy(number = it) }, "Номер документа, если есть.")
            CabinetField("Срок действия", p.validUntil, { p = p.copy(validUntil = it) }, "ДД.ММ.ГГГГ; мягкая подсказка.", mask = MaskField.DATE)
            CabinetField("Примечание", p.note, { p = p.copy(note = it) }, "Любая полезная пометка.")
        }
        Spacer(Modifier.height(12.dp))
        ActionButton(text = "СОХРАНИТЬ", onClick = { onSave(p) }, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun EraScreen(initial: EraGlonass, onBack: () -> Unit, onSave: (EraGlonass) -> Unit) {
    var e by remember { mutableStateOf(initial) }
    CabinetTopBar(title = "ЭРА-ГЛОНАСС", onBack = onBack)
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp).padding(bottom = 24.dp)) {
        InfoCallout("Храним только флаг «кабинет подтверждён» и дату. Пароли и логины НЕ храним никогда.", color = AssistColors.TextMuted)
        Spacer(Modifier.height(8.dp))
        SectionLabel("КАБИНЕТ ПОДТВЕРЖДЁН")
        Spacer(Modifier.height(6.dp))
        CabinetSegmented(
            options = listOf("no" to "НЕТ", "yes" to "ДА"),
            selected = if (e.confirmed) "yes" else "no",
            onSelect = { e = e.copy(confirmed = it == "yes") },
        )
        Spacer(Modifier.height(10.dp))
        if (e.confirmed) {
            CabinetField("Дата подтверждения", e.date, { e = e.copy(date = it) }, "ДД.ММ.ГГГГ.", mask = MaskField.DATE)
        }
        Spacer(Modifier.height(12.dp))
        ActionButton(text = "СОХРАНИТЬ", onClick = { onSave(e) }, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun ContactsScreen(initial: NotificationContacts, onBack: () -> Unit, onSave: (NotificationContacts) -> Unit) {
    var c by remember { mutableStateOf(initial) }
    CabinetTopBar(title = "КОНТАКТЫ ДЛЯ УВЕДОМЛЕНИЙ", onBack = onBack)
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp).padding(bottom = 24.dp)) {
        InfoCallout("Контакты используются только для уведомлений и подготовленных документов; в сеть из кабинета ничего не отправляется.", color = AssistColors.TextMuted)
        Spacer(Modifier.height(8.dp))
        CabinetField("Телефон", c.phone, { c = c.copy(phone = it) }, "Свободный формат.", mask = MaskField.PHONE)
        CabinetField("Email", c.email, { c = c.copy(email = it) }, "Свободный формат, мягкая подсказка.", mask = MaskField.EMAIL)
        Spacer(Modifier.height(12.dp))
        ActionButton(text = "СОХРАНИТЬ", onClick = { onSave(c) }, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun DronesListScreen(
    data: CabinetData,
    onBack: () -> Unit,
    onOpenDrone: (String) -> Unit,
    onAddDrone: () -> Unit,
    onMessage: (String) -> Unit,
) {
    var visible by remember { mutableStateOf(5) }
    CabinetTopBar(title = "ДРОНЫ · УРОВЕНЬ 1", onBack = onBack)
    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        InfoCallout("Документы и регистрации — строго на уровне дрона. Конфигурации — на втором уровне внутри дрона. Списки показываются пачками по 5.", color = AssistColors.TextMuted)
        if (data.drones.isEmpty()) {
            InfoCallout("Дронов пока нет. Добавьте первый дрон: сначала выбирается тип (квадрокоптер/крыло), затем ветка «Свой/самсбор» или «Коммерческий».", color = AssistColors.Warning)
        }
        for (drone in data.drones.take(visible)) {
            val cfg = drone.configurations.firstOrNull { it.id == data.activeConfigurationId } ?: drone.configurations.firstOrNull()
            val readiness = cfg?.let { CabinetReadiness.evaluate(it, drone.type) }
            SettingsCard(modifier = Modifier.fillMaxWidth(), onClick = { onOpenDrone(drone.id) }) {
                Column(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(text = drone.name.ifBlank { "Дрон без названия" }, color = AssistColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            Text(
                                text = "${DroneType.label(drone.type)} · ${if (drone.branch == "commercial") "коммерческий" else "свой/самосбор"}" +
                                    (if (drone.brand.isNotBlank() || drone.model.isNotBlank()) " · ${drone.brand} ${drone.model}" else ""),
                                color = AssistColors.TextMuted,
                                fontSize = 10.5.sp,
                                lineHeight = 14.sp,
                            )
                            Text(text = "Учёт: ${RegistrationStatus.label(drone.registrationStatus)}", color = AssistColors.TextSecondary, fontSize = 10.5.sp)
                        }
                        if (drone.priority) {
                            Box(
                                modifier = Modifier.clip(RoundedCornerShape(50)).background(AssistColors.Accent.copy(alpha = 0.14f))
                                    .border(1.dp, AssistColors.Accent.copy(alpha = 0.6f), RoundedCornerShape(50)).padding(horizontal = 7.dp, vertical = 3.dp),
                            ) {
                                Text(text = "ПРИОРИТЕТНЫЙ", color = AssistColors.Accent, fontSize = 8.5.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    if (readiness != null) {
                        Spacer(Modifier.height(6.dp))
                        Text(text = if (cfg != null) "Конфигурация: ${cfg.name.ifBlank { "без имени" }}" else "Конфигураций нет", color = AssistColors.TextSecondary, fontSize = 10.sp)
                        Spacer(Modifier.height(3.dp))
                        CabinetReadinessView(readiness)
                    }
                }
            }
        }
        if (data.drones.size > visible) {
            ActionButton(text = "ПОКАЗАТЬ ЕЩЁ 5", onClick = { visible += 5 }, modifier = Modifier.fillMaxWidth(), selected = false)
        }
        ActionButton(text = "＋ ДОБАВИТЬ ДРОНА", onClick = onAddDrone, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun AddDroneFlowScreen(
    repo: CabinetRepository,
    catalog: DjiCatalog,
    equipmentCatalog: EquipmentCatalog,
    data: CabinetData,
    onBack: () -> Unit,
    onAdded: (String) -> Unit,
) {
    var step by remember { mutableStateOf(0) } // 0 type, 1 branch, 2 form/commercial
    var type by remember { mutableStateOf(DroneType.QUADCOPTER) }
    var branch by remember { mutableStateOf("self") }
    var name by remember { mutableStateOf("") }
    var serial by remember { mutableStateOf("") }
    var motorCount by remember { mutableStateOf("4") }
    var motorType by remember { mutableStateOf("Бесколлекторные") }
    var acquiredDate by remember { mutableStateOf("") }
    var registrationNumber by remember { mutableStateOf("") }
    var identificationIndex by remember { mutableStateOf("") }
    var registrationStatus by remember { mutableStateOf(RegistrationStatus.NOT_REGISTERED) }
    var sizeInches by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }

    CabinetTopBar(title = "ДОБАВИТЬ ДРОНА", onBack = {
        if (step > 0) step-- else onBack()
    })
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp).padding(bottom = 24.dp)) {
        InfoCallout("Шаг 1: тип БВС (квадрокоптер по умолчанию или крыло). Шаг 2: ветка добавления. Затем — данные дрона.", color = AssistColors.TextMuted)
        Spacer(Modifier.height(10.dp))
        if (step == 0) {
            SectionLabel("ШАГ 1 · ТИП БВС")
            Spacer(Modifier.height(6.dp))
            CabinetSegmented(
                options = listOf(DroneType.QUADCOPTER to "КВАДРОКОПТЕР\n(по умолчанию)", DroneType.WING to "КРЫЛО"),
                selected = type,
                onSelect = { type = it },
            )
            Spacer(Modifier.height(12.dp))
            ActionButton(text = "ДАЛЕЕ", onClick = { step = 1 }, modifier = Modifier.fillMaxWidth())
        } else if (step == 1) {
            SectionLabel("ШАГ 2 · ВЕТКА ДОБАВЛЕНИЯ")
            Spacer(Modifier.height(6.dp))
            CabinetSegmented(
                options = listOf("self" to "СВОЙ / САМОСБОР", "commercial" to "КОММЕРЧЕСКИЙ"),
                selected = branch,
                onSelect = { branch = it },
            )
            Spacer(Modifier.height(8.dp))
            InfoCallout(
                if (branch == "commercial") "Коммерческий: бренд → модель → параметры из встроенного офлайн-справочника; модель добавляется со штатной комплектацией как конфигурация по умолчанию."
                else "Свой/самосбор: ручное заполнение параметров дрона; конфигурация создаётся пустой и заполняется на втором уровне.",
                color = AssistColors.TextMuted,
            )
            Spacer(Modifier.height(12.dp))
            ActionButton(text = "ДАЛЕЕ", onClick = { step = 2 }, modifier = Modifier.fillMaxWidth())
        } else if (branch == "commercial") {
            SectionLabel("КОММЕРЧЕСКИЙ · СПРАВОЧНИК МОДЕЛЕЙ")
            Spacer(Modifier.height(6.dp))
            InfoCallout("${catalog.snapshotNote} (${catalog.models.size} позиций).", color = AssistColors.TextMuted)
            Spacer(Modifier.height(6.dp))
            for (brand in catalog.brands) {
                Text(text = "БРЕНД: $brand", color = AssistColors.Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                for (model in catalog.modelsByBrand(brand)) {
                    val controller = model.stockControllerId.takeIf { it.isNotBlank() }?.let { equipmentCatalog.byId(it) }
                    SettingsCard(modifier = Modifier.fillMaxWidth(), onClick = {
                        val cfgId = UUID.randomUUID().toString()
                        val built = catalog.buildCommercialDrone(model, controller = controller, userConfigId = cfgId).copy(
                            priority = data.drones.isEmpty(),
                            name = model.model,
                            createdAt = System.currentTimeMillis(),
                            updatedAt = System.currentTimeMillis(),
                        )
                        repo.addDrone(built)
                        onAdded(built.id)
                    }) {
                        Column {
                            Text(text = model.model, color = AssistColors.TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                            Text(
                                text = "тип: ${DroneType.label(model.type)} · ${model.sizeInches}″ · ${model.weightG} г · АКБ ${model.batteryChemistry} ${model.batteryS}S ${model.batteryCapacityMah} мАч",
                                color = AssistColors.TextSecondary,
                                fontSize = 10.5.sp,
                                lineHeight = 14.sp,
                            )
                            Text(
                                text = "Пульт: ${controller?.let { "${it.brand} ${it.model}" } ?: "уточнить"} · управление: ${model.controlFrequencies.ifBlank { "уточнить" }} · дальность FCC/CE: ${model.rangeFccKm.ifBlank { "уточнить" }}/${model.rangeCeKm.ifBlank { "уточнить" }} км" + (if (model.queue == 2) " · очередь 2" else ""),
                                color = AssistColors.TextMuted,
                                fontSize = 9.5.sp,
                            )
                            Text(text = "Штатная комплектация: ${model.protocol.ifBlank { "радио уточняется" }} · ${model.note}", color = AssistColors.TextMuted, fontSize = 9.5.sp)
                        }
                    }
                    Spacer(Modifier.height(5.dp))
                }
            }
        } else {
            SectionLabel("СВОЙ / САМОСБОР · ДАННЫЕ ДРОНА")
            Spacer(Modifier.height(6.dp))
            CabinetField("Название (пользовательское)", name, { name = it }, "Как вы называете дрон в ангаре.")
            CabinetField("Серийный номер", serial, { serial = it }, "Если есть; используется в бланках.")
            CabinetField("Количество двигателей", motorCount, { motorCount = it }, "Число двигателей (для квадрокоптера обычно 4).")
            CabinetField("Вид двигателей", motorType, { motorType = it }, "Например: бесколлекторные.")
            CabinetField("Размер, дюймы", sizeInches, { sizeInches = it }, "Число; важно для расчёта в В3б.")
            CabinetField("Дата приобретения/ввоза", acquiredDate, { acquiredDate = it }, "ДД.ММ.ГГГГ.", mask = MaskField.DATE)
            CabinetField("Учётный номер (если есть)", registrationNumber, { registrationNumber = it }, "Если дрон уже на учёте.")
            CabinetField("Опознавательный индекс (если есть)", identificationIndex, { identificationIndex = it }, "Если присвоен.")
            Spacer(Modifier.height(4.dp))
            Text("Статус учёта", color = AssistColors.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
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
            ActionButton(text = "ДОБАВИТЬ ДРОНА", onClick = {
                val now = System.currentTimeMillis()
                val cfgId = UUID.randomUUID().toString()
                val drone = Drone(
                    id = UUID.randomUUID().toString(),
                    name = name.trim().ifBlank { "Дрон ${data.drones.size + 1}" },
                    type = type,
                    branch = "self",
                    brand = "",
                    model = "",
                    serial = serial.trim(),
                    motorCount = motorCount.trim(),
                    motorType = motorType.trim(),
                    acquiredDate = acquiredDate.trim(),
                    registrationNumber = registrationNumber.trim(),
                    identificationIndex = identificationIndex.trim(),
                    registrationStatus = registrationStatus,
                    sizeInches = sizeInches.trim(),
                    priority = data.drones.isEmpty(),
                    configurations = listOf(DroneConfiguration(id = cfgId, name = "Конфигурация 1", createdAt = now, updatedAt = now, origin = "own")),
                    createdAt = now,
                    updatedAt = now,
                )
                repo.addDrone(drone)
                onAdded(drone.id)
            }, modifier = Modifier.fillMaxWidth())
        }
    }
}
