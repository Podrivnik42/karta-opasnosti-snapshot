package ru.assistpilot.app.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.delay
import ru.assistpilot.app.BuildConfig
import ru.assistpilot.app.data.AppRepository
import ru.assistpilot.app.data.FlightRegion
import ru.assistpilot.app.data.boundsOrNull
import ru.assistpilot.app.logging.AppLog
import ru.assistpilot.app.logging.LogExport
import ru.assistpilot.app.layers.ZONES_LAYER_DISCLAIMER
import ru.assistpilot.app.offline.OfflinePolicy
import ru.assistpilot.app.offline.OfflineStatus
import ru.assistpilot.app.offline.RegionDemRecord
import ru.assistpilot.app.settings.ContactDeveloper
import ru.assistpilot.app.route.RoutePlanCodec
import ru.assistpilot.app.route.SavedRoute
import ru.assistpilot.app.ui.theme.AssistColors

const val AP_STUB_DIALOG =
    "АССИСТЕНТ ПИЛОТА — раздел в разработке. В ближайших обновлениях здесь появятся: " +
        "личный кабинет пилота, калькуляция маршрутов и библиотека знаний. Небо ждёт."

/** Честная строка АП при тапе по «Информ Бюро» (дополнение №2, п.6.2). */
const val IB_BRIDGE_STUB =
    "Мост к «Информ Бюро» появится в обновлениях. " +
        "Внутри приложения «Ассистент пилота» раздел «Информ Бюро» не запускается."

const val SUPPORT_STUB_TEXT =
    "Раздел готовится — реквизиты поддержки появятся в ближайшем обновлении. " +
        "Развитие проекта продолжается и без поддержки."

@Composable
fun SheetDragHandle() {
    Box(
        modifier = Modifier
            .padding(top = 10.dp, bottom = 4.dp)
            .width(38.dp)
            .height(4.dp)
            .clip(CircleShape)
            .background(Color(0xFF3B566E)),
    )
}

@Composable
fun ActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    danger: Boolean = false,
    selected: Boolean = true,
) {
    val background = when {
        !enabled -> AssistColors.PanelSoft
        danger -> AssistColors.Danger.copy(alpha = 0.16f)
        selected -> AssistColors.Accent.copy(alpha = 0.18f)
        else -> AssistColors.PanelElevated
    }
    val borderColor = when {
        !enabled -> AssistColors.Border.copy(alpha = 0.6f)
        danger -> AssistColors.Danger.copy(alpha = 0.6f)
        selected -> AssistColors.Accent.copy(alpha = 0.7f)
        else -> AssistColors.Border
    }
    val textColor = when {
        !enabled -> AssistColors.TextMuted
        danger -> AssistColors.DangerSoft
        selected -> AssistColors.Accent
        else -> AssistColors.TextSecondary
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(background)
            .border(1.dp, borderColor, RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = textColor,
            fontSize = 12.sp,
            lineHeight = 15.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.5.sp,
            maxLines = 2,
        )
    }
}

@Composable
private fun SettingsSheetHeader(title: String, onClose: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        SectionLabel(title, Modifier.weight(1f))
        Text(
            text = "ЗАКРЫТЬ",
            color = AssistColors.TextSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.6.sp,
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onClose)
                .padding(horizontal = 8.dp, vertical = 6.dp),
        )
    }
}

/** Настройки АП в стиле ИБ: ДЕМО/ОНЛАЙН-карточки, скругления 17dp, разделы-заглушки волны В1. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AssistSettingsSheet(
    repo: AppRepository,
    regionName: String?,
    pinEnabled: Boolean,
    region: FlightRegion? = null,
    regionDem: RegionDemRecord? = null,
    onDismiss: () -> Unit,
    onOpenOffline: () -> Unit,
    onOpenSecurity: () -> Unit,
    onOpenRegion: () -> Unit,
    onOpenRegionDem: () -> Unit = {},
    onOpenCabinet: () -> Unit = {},
    onOpenAdmin: () -> Unit = {},
    onMessage: (String) -> Unit,
    zonesLayerEnabled: Boolean = false,
    zonesLayerCount: Int = 0,
    onZonesLayerChange: (Boolean) -> Unit = {},
    onOpenSavedRoute: (SavedRoute) -> Unit = {},
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current
    var calculatorsExpanded by remember { mutableStateOf(false) }
    var savedRoutesExpanded by remember { mutableStateOf(false) }
    var settingsNotice by remember { mutableStateOf<String?>(null) }
    var supportStubOpen by remember { mutableStateOf(false) }
    var pendingLogExport by remember { mutableStateOf<LogExport.Payload?>(null) }
    LaunchedEffect(settingsNotice) {
        if (settingsNotice != null) {
            delay(4500)
            settingsNotice = null
        }
    }
    val notify: (String) -> Unit = { msg ->
        settingsNotice = msg
        onMessage(msg)
    }

    fun handleLogExportResult(uri: Uri?) {
        val payload = pendingLogExport
        pendingLogExport = null
        if (payload == null) return
        if (uri == null) {
            notify("Сохранение отменено — лог не выгружен")
            return
        }
        if (!LogExport.writeToUri(context, uri, payload)) {
            notify("Не удалось записать лог в выбранное место")
            return
        }
        val sharedFile = LogExport.saveForShare(context, payload)
        notify("Лог выгружен: ${payload.fileName}")
        if (sharedFile != null) LogExport.share(context, sharedFile, payload)
    }

    val logTextLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain"),
    ) { uri -> handleLogExportResult(uri) }
    val logZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri -> handleLogExportResult(uri) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = AssistColors.Panel,
        contentColor = AssistColors.TextPrimary,
        tonalElevation = 0.dp,
        scrimColor = Color.Black.copy(alpha = 0.66f),
        dragHandle = { SheetDragHandle() },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp),
        ) {
            SettingsSheetHeader("НАСТРОЙКИ", onDismiss)
            settingsNotice?.let { notice ->
                Spacer(Modifier.height(8.dp))
                InfoCallout(notice)
            }
            Spacer(Modifier.height(8.dp))

            SectionLabel("РАЗДЕЛ ПРИЛОЖЕНИЯ")
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ModeCard(
                    title = "ИНФОРМ БЮРО",
                    subtitle = "Мониторинг регионов",
                    selected = false,
                    onClick = {
                        notify(IB_BRIDGE_STUB)
                    },
                    modifier = Modifier.weight(1f),
                )
                ModeCard(
                    title = "АССИСТЕНТ ПИЛОТА",
                    subtitle = "Полёты и карта",
                    selected = true,
                    onClick = {
                        repo.prefs.selectedSection = "ap"
                        notify("Активный раздел: «Ассистент пилота»")
                    },
                    modifier = Modifier.weight(1f),
                )
            }

            Spacer(Modifier.height(16.dp))
            SectionLabel("ПЕРВИЧНЫЕ НАСТРОЙКИ")
            Spacer(Modifier.height(8.dp))
            SettingRow(
                title = "РЕГИОН ПОЛЁТОВ",
                subtitle = regionName ?: "Не выбран — нажмите, чтобы выбрать регион",
                onClick = onOpenRegion,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            val regionDemSubtitle = when {
                region == null -> "Сначала выберите регион"
                regionDem == null -> {
                    val b = region.boundsOrNull()
                    if (b != null) "Не загружен · ≈${OfflinePolicy.formatBytes(OfflinePolicy.estimateRegionDemBytes(b))} · зум ${OfflinePolicy.REGION_DEM_ZOOM} · только Wi-Fi"
                    else "Не загружен · границы региона неизвестны"
                }
                regionDem.status == OfflineStatus.READY ->
                    "Загружен · ${OfflinePolicy.formatBytes(regionDem.downloadedBytes)} · тайлов ${regionDem.tilesDone}/${regionDem.tilesTotal}"
                regionDem.status == OfflineStatus.ERROR -> "Ошибка: ${regionDem.message}"
                regionDem.status == OfflineStatus.WAITING_WIFI -> "Ожидает Wi-Fi · тайлов ${regionDem.tilesDone}/${regionDem.tilesTotal}"
                else -> "Загружается · ${regionDem.tilesDone}/${regionDem.tilesTotal} · ${(regionDem.progress * 100).toInt()}%"
            }
            SettingRow(
                title = "DEM РЕГИОНА",
                subtitle = regionDemSubtitle,
                onClick = onOpenRegionDem,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(6.dp))
            InfoCallout(
                "Регион — одиночная привязка (один регион на приложение). " +
                    "Снапшот региона не подключён — федеральный режим.",
            )
            Spacer(Modifier.height(8.dp))
            SettingRow(
                title = "СЛОЙ БЕСПОЛЁТНЫХ ЗОН",
                subtitle = (if (zonesLayerEnabled) "ВКЛЮЧЕН" else "ВЫКЛ") + " · слоёв: $zonesLayerCount",
                onClick = { onZonesLayerChange(!zonesLayerEnabled) },
            )
            if (zonesLayerEnabled) {
                Spacer(Modifier.height(6.dp))
                InfoCallout(ZONES_LAYER_DISCLAIMER, color = AssistColors.Warning)
            }

            Spacer(Modifier.height(16.dp))
            SectionLabel("РАЗДЕЛЫ")
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingRow(
                    title = "ЛИЧНЫЙ КАБИНЕТ",
                    subtitle = "Дроны, конфигурации, заявитель, ЭРА-ГЛОНАСС, контакты",
                    onClick = { onDismiss(); onOpenCabinet() },
                )
                SettingRow(
                    title = "БИБЛИОТЕКА",
                    subtitle = "Темы и методички · отдельная волна контента",
                    onClick = { notify("РАЗДЕЛ В РАЗРАБОТКЕ · Библиотека появится отдельной волной") },
                )
                SettingRow(
                    title = "АДМИНИСТРАТИВНЫЙ РАЗДЕЛ",
                    subtitle = "10 бланков · эталон В2 «Постановка на учёт БВС · физлицо»",
                    onClick = { onDismiss(); onOpenAdmin() },
                )
                SettingRow(
                    title = "КАЛЬКУЛЯТОРЫ",
                    subtitle = "16 калькуляторов: энергетика 5 · радиосвязь 6 · самолёты 5 · с В3а",
                    onClick = { calculatorsExpanded = !calculatorsExpanded },
                )
                if (calculatorsExpanded) {
                    CalculatorChips(notify)
                }
                SettingRow(
                    title = "ОФЛАЙН-КАРТЫ",
                    subtitle = "Участки, DEM, импорт слоёв, сборка из кэша",
                    onClick = { onDismiss(); onOpenOffline() },
                )
                SettingRow(
                    title = "АРХИВ КАЛЬКУЛЯЦИЙ",
                    subtitle = "До 5 последних · сохранённые маршруты В3а",
                    onClick = { savedRoutesExpanded = !savedRoutesExpanded },
                )
                if (savedRoutesExpanded) {
                    val saved = RoutePlanCodec.decode(repo.prefs.savedRoutesJson)
                    if (saved.isEmpty()) {
                        Text("Сохранённых маршрутов пока нет", color = AssistColors.TextMuted, fontSize = 10.sp)
                    } else {
                        saved.forEach { route ->
                            Text(
                                "${route.name} · ${route.result.totalDistanceKm.toString().take(4)} км · ${RoutePlanCodec.decode(repo.prefs.savedRoutesJson).size} сохран.",
                                color = AssistColors.TextSecondary,
                                fontSize = 10.sp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onDismiss(); onOpenSavedRoute(route) },
                            )
                        }
                    }
                }
                SettingRow(
                    title = "БЕЗОПАСНОСТЬ",
                    subtitle = "Пин-код на приложение: " + (if (pinEnabled) "включён" else "отключён") + " · по умолчанию отключён",
                    onClick = { onDismiss(); onOpenSecurity() },
                )
                SettingRow(
                    title = "СВЯЗАТЬСЯ С РАЗРАБОТЧИКОМ",
                    subtitle = "Открывается ваша почтовая программа",
                    onClick = {
                        val spec = ContactDeveloper.intentSpec(BuildConfig.VERSION_NAME)
                        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse(spec.mailtoUri)).apply {
                            putExtra(Intent.EXTRA_SUBJECT, spec.subject)
                        }
                        try {
                            AppLog.i("CONTACT", "email intent to ${ContactDeveloper.maskEmail()} subject=${spec.subject}")
                            context.startActivity(intent)
                        } catch (t: Throwable) {
                            AppLog.w("CONTACT", "email intent failed: ${t.javaClass.simpleName}")
                            notify("Почтовая программа не найдена — напишите на ${ContactDeveloper.EMAIL}")
                        }
                    },
                )
                SettingRow(
                    title = "ВЫГРУЗИТЬ ЛОГ",
                    subtitle = "Логи хранятся только на вашем устройстве",
                    onClick = {
                        val payload = LogExport.fromContext(context)
                        if (payload == null) {
                            notify("Логов пока нет — выгружать нечего")
                        } else {
                            pendingLogExport = payload
                            try {
                                if (payload.zipped) logZipLauncher.launch(payload.fileName)
                                else logTextLauncher.launch(payload.fileName)
                            } catch (t: Throwable) {
                                pendingLogExport = null
                                AppLog.w("LOGEXPORT", "SAF launch failed: ${t.javaClass.simpleName}")
                                notify("Не удалось открыть системный выбор файла")
                            }
                        }
                    },
                )
                SettingRow(
                    title = "ПОДДЕРЖАТЬ ПРОЕКТ",
                    subtitle = "Реквизиты поддержки появятся в ближайшем обновлении",
                    onClick = { supportStubOpen = true },
                )
            }

            Spacer(Modifier.height(16.dp))
            InfoCallout(
                "АССИСТЕНТ ПИЛОТА · v${BuildConfig.VERSION_NAME} (code ${BuildConfig.VERSION_CODE}) · волна В2. " +
                    "Карта: OpenFreeMap / MapLibre Native. Внутренний контур — публикации запрещены.",
                color = AssistColors.TextMuted,
            )
        }
    }
    if (supportStubOpen) {
        Dialog(onDismissRequest = { supportStubOpen = false }) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = AssistColors.Panel,
                border = BorderStroke(1.dp, AssistColors.BorderBright.copy(alpha = 0.7f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(18.dp)) {
                    SectionLabel("ПОДДЕРЖАТЬ ПРОЕКТ")
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = SUPPORT_STUB_TEXT,
                        color = AssistColors.TextPrimary,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        ActionButton(text = "ПОНЯТНО", onClick = { supportStubOpen = false }, selected = false)
                    }
                }
            }
        }
    }
}

/** Чип-контейнер калькуляторов: группы ЭНЕРГЕТИКА (5) / РАДИОСВЯЗЬ (6) / САМОЛЁТЫ (5). */
@Composable
private fun CalculatorChips(onMessage: (String) -> Unit) {
    val groups = listOf(
        "ЭНЕРГЕТИКА · 5" to listOf(
            "Время полёта", "Ёмкость АКБ под задачу", "Тяговооружённость (TWR)",
            "Просадка АКБ", "Масса и центровка",
        ),
        "РАДИОСВЯЗЬ · 6" to listOf(
            "Бюджет связи (Friis)", "Радиогоризонт", "Зона Френеля",
            "Обратный link budget", "Ветер по высоте", "Снос и путевая скорость",
        ),
        "САМОЛЁТЫ · 5" to listOf(
            "Нагрузка на крыло", "Скорость свала", "Центровка по MAC",
            "Сервоприводы", "Статическая тяга",
        ),
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(17.dp))
            .background(AssistColors.PanelElevated.copy(alpha = 0.35f))
            .border(1.dp, AssistColors.Border.copy(alpha = 0.7f), RoundedCornerShape(17.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for ((groupName, items) in groups) {
            Text(text = groupName, color = AssistColors.Accent, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.1.sp)
            for (pair in items.chunked(2)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (item in pair) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(50))
                                .background(AssistColors.Panel.copy(alpha = 0.8f))
                                .border(1.dp, AssistColors.BorderBright.copy(alpha = 0.5f), RoundedCornerShape(50))
                                .clickable {
                                    onMessage("РАЗДЕЛ В РАЗРАБОТКЕ · калькулятор «$item» — с В3а")
                                }
                                .padding(horizontal = 9.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = item,
                                color = AssistColors.TextSecondary,
                                fontSize = 10.5.sp,
                                lineHeight = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                            )
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        Text(
            text = "Калькуляторы появятся в В3а/В3б. Группы «Карта высот», «Измерители», «Пульты» — в обновлениях.",
            color = AssistColors.TextMuted,
            fontSize = 10.sp,
            lineHeight = 14.sp,
        )
    }
}

/** Одиночная привязка региона полётов с поиском. */
@Composable
fun RegionPickerDialog(
    repo: AppRepository,
    selectedCode: String?,
    onSelect: (FlightRegion) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(query, repo.regions) {
        if (query.isBlank()) repo.regions
        else repo.regions.filter { it.name.contains(query.trim(), ignoreCase = true) || it.center.contains(query.trim(), ignoreCase = true) }
    }
    Dialog(onDismissRequest = onDismiss) {
        androidx.compose.material3.Surface(
            shape = RoundedCornerShape(22.dp),
            color = AssistColors.Panel,
            border = BorderStroke(1.dp, AssistColors.BorderBright.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp)) {
                SectionLabel("РЕГИОН ПОЛЁТОВ · ОДИНОЧНАЯ ПРИВЯЗКА")
                Spacer(Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(AssistColors.PanelElevated)
                        .border(1.dp, AssistColors.Border, RoundedCornerShape(12.dp))
                        .padding(horizontal = 11.dp, vertical = 9.dp),
                ) {
                    if (query.isEmpty()) {
                        Text(text = "Поиск региона…", color = AssistColors.TextMuted, fontSize = 13.sp)
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = TextStyle(color = AssistColors.TextPrimary, fontSize = 13.sp),
                        cursorBrush = SolidColor(AssistColors.Accent),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(filtered, key = { it.code }) { region ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onSelect(region) }
                                .padding(horizontal = 6.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioIndicator(selected = region.code == selectedCode)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(text = region.name, color = AssistColors.TextPrimary, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = "${region.center} · ${"%.4f".format(region.lat)}, ${"%.4f".format(region.lon)}",
                                    color = AssistColors.TextMuted,
                                    fontSize = 10.5.sp,
                                    lineHeight = 14.sp,
                                )
                            }
                        }
                        HorizontalDivider(thickness = 0.5.dp, color = AssistColors.Border.copy(alpha = 0.4f))
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    ActionButton(text = "ЗАКРЫТЬ", onClick = onDismiss, selected = false)
                }
            }
        }
    }
}
