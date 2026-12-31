package ru.kartaopasnosti.ui.settings

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.roundToInt
import ru.kartaopasnosti.data.model.DataSourceMode
import ru.kartaopasnosti.data.model.RegionCatalog
import ru.kartaopasnosti.data.settings.AppSettings
import ru.kartaopasnosti.data.source.validateRemoteUrl
import ru.kartaopasnosti.data.support.DEFAULT_SUPPORT_BUTTON_TEXT
import ru.kartaopasnosti.data.support.SupportConfig
import ru.kartaopasnosti.ui.DangerScreenState
import ru.kartaopasnosti.ui.LocalAppVersionLabel
import ru.kartaopasnosti.ui.LocalOpenUpdatesRequest
import ru.kartaopasnosti.ui.logging.EventLogStatus
import ru.kartaopasnosti.ui.map.RF_BORDER_LEGEND_TEXT
import ru.kartaopasnosti.ui.map.CITY_MARKER_LEGEND_TEXT
import ru.kartaopasnosti.ui.map.FederalRoads
import ru.kartaopasnosti.ui.map.RoadRoute
import ru.kartaopasnosti.ui.map.ROAD_SEARCH_EMPTY_TEXT
import ru.kartaopasnosti.ui.map.filterRoadRoutes
import ru.kartaopasnosti.ui.map.roadSearchCountLabel
import ru.kartaopasnosti.ui.monitoring.MonitoringDiagnostics
import ru.kartaopasnosti.ui.monitoring.MonitoringServiceState
import ru.kartaopasnosti.ui.monitoring.formatLocalTime
import ru.kartaopasnosti.ui.monitoring.monitoringStatusText
import ru.kartaopasnosti.ui.monitoring.MonitoringCardState
import ru.kartaopasnosti.ui.monitoring.monitoringCardHintText
import ru.kartaopasnosti.ui.monitoring.monitoringCardState
import ru.kartaopasnosti.ui.monitoring.monitoringCardStatusText
import ru.kartaopasnosti.ui.components.sourceModeDisplayName
import ru.kartaopasnosti.ui.roads.RouteEditorUiState
import ru.kartaopasnosti.ui.roads.selectedRoutesCardSubtitle
import ru.kartaopasnosti.ui.roads.toggleSelectedRouteRef
import ru.kartaopasnosti.ui.regions.filterRegions
import ru.kartaopasnosti.ui.regions.selectedRegionsCounter
import ru.kartaopasnosti.ui.regions.selectedRegionsSubtitle
import ru.kartaopasnosti.ui.regions.toggleSelectedRegion
import ru.kartaopasnosti.ui.theme.DangerColors

/**
 * Модальная шторка основных настроек v0.9.
 *
 * Здесь остаются только переключатель DEMO/REMOTE (без поля URL), «Мой регион»,
 * строка «Расширенные настройки» (модальное окно с URL, сбросом, интервалом и
 * тогглом фона), автозум, блок поддержки и кликабельная правовая строка.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    state: DangerScreenState,
    selectedRouteRefs: List<String> = state.selectedRouteRefs,
    onDismiss: () -> Unit,
    onSourceModeChange: (DataSourceMode) -> Unit,
    onRemoteUrlChange: (String) -> Unit,
    onPollIntervalChange: (Int) -> Unit,
    onAutoZoomChange: (Boolean) -> Unit,
    onSelectedRegionChange: (String?) -> Unit,
    onSelectedRegionsChange: (List<String>) -> Unit = { onSelectedRegionChange(it.firstOrNull()) },
    onBackgroundMonitoringChange: (Boolean) -> Unit,
    onTtsEnabledChange: (Boolean) -> Unit,
    onOpenStatistics: () -> Unit,
    onEarlySignalsEnabledChange: (Boolean) -> Unit = {},
    onEarlySoundEnabledChange: (Boolean) -> Unit = {},
    onRoadsLayerChange: (Boolean) -> Unit = {},
    onRiversLayerChange: (Boolean) -> Unit = {},
    roads: FederalRoads? = null,
    onSelectedRoutesChange: (List<String>) -> Unit = {},
    autoFocusRouteSearch: Boolean = false,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showAdvanced by rememberSaveable { mutableStateOf(false) }
    var showLegal by rememberSaveable { mutableStateOf(false) }
    var showWebVersion by rememberSaveable { mutableStateOf(false) }
    var showEarlySources by rememberSaveable { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = DangerColors.Panel,
        contentColor = DangerColors.TextPrimary,
        tonalElevation = 0.dp,
        scrimColor = Color.Black.copy(alpha = 0.66f),
        dragHandle = { SheetDragHandle() },
    ) {
        SettingsContent(
            state = state,
            selectedRouteRefs = selectedRouteRefs,
            onDismiss = onDismiss,
            onSourceModeChange = onSourceModeChange,
            onAutoZoomChange = onAutoZoomChange,
            onSelectedRegionChange = onSelectedRegionChange,
            onSelectedRegionsChange = onSelectedRegionsChange,
            onBackgroundMonitoringChange = onBackgroundMonitoringChange,
            onOpenAdvanced = { showAdvanced = true },
            onOpenLegal = { showLegal = true },
            onOpenWebVersion = { showWebVersion = true },
            onOpenStatistics = onOpenStatistics,
            onEarlySignalsEnabledChange = onEarlySignalsEnabledChange,
            onEarlySoundEnabledChange = onEarlySoundEnabledChange,
            onRoadsLayerChange = onRoadsLayerChange,
            onRiversLayerChange = onRiversLayerChange,
            onOpenEarlySources = { showEarlySources = true },
            roads = roads,
            onSelectedRoutesChange = onSelectedRoutesChange,
            autoFocusRouteSearch = autoFocusRouteSearch,
        )
    }

    if (showAdvanced) {
        AdvancedSettingsDialog(
            state = state,
            onDismiss = { showAdvanced = false },
            onRemoteUrlChange = onRemoteUrlChange,
            onPollIntervalChange = onPollIntervalChange,
            onBackgroundMonitoringChange = onBackgroundMonitoringChange,
            onTtsEnabledChange = onTtsEnabledChange,
        )
    }
    if (showLegal) {
        LegalInfoBottomSheet(onDismiss = { showLegal = false })
    }
    if (showWebVersion) {
        WebVersionBottomSheet(onDismiss = { showWebVersion = false })
    }
    if (showEarlySources) {
        EarlySourcesDialog(sources = state.earlySources, onDismiss = { showEarlySources = false })
    }
}

@Composable
private fun SheetDragHandle() {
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
private fun SettingsContent(
    state: DangerScreenState,
    selectedRouteRefs: List<String> = state.selectedRouteRefs,
    onDismiss: () -> Unit,
    onSourceModeChange: (DataSourceMode) -> Unit,
    onAutoZoomChange: (Boolean) -> Unit,
    onSelectedRegionChange: (String?) -> Unit,
    onSelectedRegionsChange: (List<String>) -> Unit = { onSelectedRegionChange(it.firstOrNull()) },
    onBackgroundMonitoringChange: (Boolean) -> Unit,
    onOpenAdvanced: () -> Unit,
    onOpenLegal: () -> Unit,
    onOpenWebVersion: () -> Unit,
    onOpenStatistics: () -> Unit,
    onEarlySignalsEnabledChange: (Boolean) -> Unit,
    onEarlySoundEnabledChange: (Boolean) -> Unit,
    onRoadsLayerChange: (Boolean) -> Unit = {},
    onRiversLayerChange: (Boolean) -> Unit = {},
    onOpenEarlySources: () -> Unit,
    roads: FederalRoads? = null,
    onSelectedRoutesChange: (List<String>) -> Unit = {},
    autoFocusRouteSearch: Boolean = false,
) {
    val settings = state.settings
    val openUpdatesRequest = LocalOpenUpdatesRequest.current
    var showUpdates by rememberSaveable(openUpdatesRequest) { mutableStateOf(openUpdatesRequest > 0) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 20.dp)
            .padding(bottom = 16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "Настройки",
                    color = DangerColors.TextPrimary,
                    fontSize = 24.sp,
                    lineHeight = 29.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.3).sp,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = "Источник данных, регион и поведение карты",
                    color = DangerColors.TextSecondary,
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp,
                )
            }
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(DangerColors.PanelElevated)
                    .border(1.dp, DangerColors.Border, CircleShape)
                    .clickable(role = Role.Button, onClick = onDismiss),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Закрыть настройки",
                    tint = DangerColors.TextSecondary,
                    modifier = Modifier.size(19.dp),
                )
            }
        }

        Spacer(Modifier.height(22.dp))
        SectionLabel("ИСТОЧНИК ДАННЫХ")
        Spacer(Modifier.height(11.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SourceModeCard(
                modifier = Modifier.weight(1f),
                title = sourceModeDisplayName(DataSourceMode.DEMO),
                monogram = "Д",
                subtitle = "Без сети · каждые 20–40 с",
                selected = settings.sourceMode == DataSourceMode.DEMO,
                onClick = { onSourceModeChange(DataSourceMode.DEMO) },
            )
            SourceModeCard(
                modifier = Modifier.weight(1f),
                title = sourceModeDisplayName(DataSourceMode.REMOTE),
                monogram = "О",
                subtitle = "JSON по сохранённому URL · опрос по таймеру",
                selected = settings.sourceMode == DataSourceMode.REMOTE,
                onClick = { onSourceModeChange(DataSourceMode.REMOTE) },
            )
        }

        AnimatedVisibility(
            visible = settings.sourceMode == DataSourceMode.DEMO,
            enter = fadeIn(tween(200)) + expandVertically(tween(220)),
            exit = fadeOut(tween(120)) + shrinkVertically(tween(180)),
        ) {
            Column {
                Spacer(Modifier.height(12.dp))
                InfoCallout(
                    text = "Встроенный генератор: первая тревога — через 24–29 секунд, затем случайные тревоги и отбои каждые 20–40 секунд. Сеть не используется.",
                )
            }
        }

        AnimatedVisibility(
            visible = settings.sourceMode == DataSourceMode.REMOTE,
            enter = fadeIn(tween(200)) + expandVertically(tween(220)),
            exit = fadeOut(tween(120)) + shrinkVertically(tween(180)),
        ) {
            Column {
                Spacer(Modifier.height(12.dp))
                InfoCallout(
                    text = "ОНЛАЙН работает по сохранённому адресу снапшота. URL, сброс к стандартному, интервал опроса и фоновый мониторинг находятся в «Расширенных настройках».",
                )
            }
        }

        Spacer(Modifier.height(18.dp))
        HorizontalDivider(thickness = 0.7.dp, color = DangerColors.Border.copy(alpha = 0.8f))
        Spacer(Modifier.height(18.dp))
        SectionLabel("РАННИЕ СИГНАЛЫ")
        Spacer(Modifier.height(11.dp))
        EarlySignalSettingsSection(
            state = state,
            onEarlySignalsEnabledChange = onEarlySignalsEnabledChange,
            onEarlySoundEnabledChange = onEarlySoundEnabledChange,
            onOpenSources = onOpenEarlySources,
        )

        Spacer(Modifier.height(22.dp))
        HorizontalDivider(thickness = 0.7.dp, color = DangerColors.Border.copy(alpha = 0.8f))
        Spacer(Modifier.height(18.dp))
        SectionLabel("МОИ РЕГИОНЫ")
        Spacer(Modifier.height(11.dp))
        RegionSelector(
            selectedCodes = state.selectedRegionCodes,
            onSelectedRegionsChange = onSelectedRegionsChange,
        )

        Spacer(Modifier.height(22.dp))
        HorizontalDivider(thickness = 0.7.dp, color = DangerColors.Border.copy(alpha = 0.8f))
        Spacer(Modifier.height(18.dp))
        SectionLabel("ВЫБРАННЫЕ ТРАССЫ")
        Spacer(Modifier.height(11.dp))
        RouteSelector(
            roads = roads,
            selectedRefs = selectedRouteRefs,
            onSelectedRoutesChange = onSelectedRoutesChange,
            autoFocusSearch = autoFocusRouteSearch,
        )

        Spacer(Modifier.height(22.dp))
        HorizontalDivider(thickness = 0.7.dp, color = DangerColors.Border.copy(alpha = 0.8f))
        Spacer(Modifier.height(18.dp))
        SectionLabel("СЛОИ")
        Spacer(Modifier.height(11.dp))
        MapLayerSwitch(
            title = "Слой рек",
            subtitle = "Реки на карте: единый программный Path-композит в отдельном буфере. ВЫКЛ — не рисуются, буфер и маска освобождаются; ВКЛ — ленивое восстановление.",
            checked = settings.riversLayerEnabled,
            onCheckedChange = onRiversLayerChange,
        )
        Spacer(Modifier.height(12.dp))
        MapLayerSwitch(
            title = "Слой дорог",
            subtitle = "Федеральные трассы — единый Path-композит в базовом software-слое. Выключенный слой не рисуется и не участвует в растровом кэше.",
            checked = settings.roadsLayerEnabled,
            onCheckedChange = onRoadsLayerChange,
        )

        Spacer(Modifier.height(18.dp))
        SettingsLinkRow(
            icon = Icons.Filled.Settings,
            title = "Расширенные настройки",
            subtitle = "URL снапшота, сброс к стандартному, интервал опроса и фон вкл/выкл",
            onClick = onOpenAdvanced,
        )

        Spacer(Modifier.height(18.dp))
        MonitoringStatusSection(
            diagnostics = state.monitoring,
            backgroundEnabled = state.backgroundMonitoringEnabled,
            onBackgroundMonitoringChange = onBackgroundMonitoringChange,
        )

        Spacer(Modifier.height(22.dp))
        HorizontalDivider(thickness = 0.7.dp, color = DangerColors.Border.copy(alpha = 0.8f))
        Spacer(Modifier.height(18.dp))
        SectionLabel("КАРТА")
        Spacer(Modifier.height(11.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(17.dp))
                .background(DangerColors.PanelElevated.copy(alpha = 0.55f))
                .border(1.dp, DangerColors.Border.copy(alpha = 0.9f), RoundedCornerShape(17.dp))
                .padding(start = 13.dp, end = 10.dp, top = 13.dp, bottom = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(DangerColors.Danger.copy(alpha = 0.12f))
                    .border(1.dp, DangerColors.Danger.copy(alpha = 0.22f), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.Warning,
                    contentDescription = null,
                    tint = DangerColors.DangerBright,
                    modifier = Modifier.size(19.dp),
                )
            }
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = "Автозум на тревогу",
                    color = DangerColors.TextPrimary,
                    fontSize = 14.sp,
                    lineHeight = 19.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = "Плавно приблизить регион на 5 секунд, затем показать следующий или вернуться к обзору России.",
                    color = DangerColors.TextSecondary,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                )
            }
            Spacer(Modifier.width(6.dp))
            Switch(
                checked = settings.autoZoomEnabled,
                onCheckedChange = onAutoZoomChange,
                colors = dangerSwitchColors(),
            )
        }

        Spacer(Modifier.height(16.dp))
        MapLegendCard()

        Spacer(Modifier.height(22.dp))
        HorizontalDivider(thickness = 0.7.dp, color = DangerColors.Border.copy(alpha = 0.8f))
        Spacer(Modifier.height(18.dp))
        SettingsLinkRow(
            icon = Icons.Filled.Settings,
            title = "Статистика",
            subtitle = "Сработки и отбои за 24 / 48 часов",
            onClick = onOpenStatistics,
            accent = DangerColors.Danger,
        )
        Spacer(Modifier.height(14.dp))
        SupportSection(config = state.supportConfig)

        Spacer(Modifier.height(12.dp))
        ContactDeveloperItem(state.logStatus)

        Spacer(Modifier.height(12.dp))
        SettingsLinkRow(
            icon = Icons.Filled.Info,
            title = "ВЕБ-ВЕРСИЯ",
            subtitle = "Получить веб-версию",
            onClick = onOpenWebVersion,
            accent = DangerColors.Accent,
        )

        Spacer(Modifier.height(18.dp))
        SettingsLinkRow(
            icon = Icons.Filled.Info,
            title = "Информация и условия",
            subtitle = "Правовой блок и условия использования",
            onClick = onOpenLegal,
            accent = DangerColors.TextSecondary,
        )

        Spacer(Modifier.height(10.dp))
        SettingsLinkRow(
            icon = Icons.Filled.Settings,
            title = "Обновления",
            subtitle = "Проверить новую версию и установить APK",
            onClick = { showUpdates = !showUpdates },
            accent = DangerColors.TextSecondary,
        )
        if (showUpdates) {
            Spacer(Modifier.height(10.dp))
            UpdatesPanel()
        }

        Spacer(Modifier.height(18.dp))
        Button(
            onClick = onDismiss,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = DangerColors.Accent,
                contentColor = DangerColors.Night,
            ),
        ) {
            Text(
                text = "Готово",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.2.sp,
            )
        }
        val appVersionLabel = LocalAppVersionLabel.current
        if (appVersionLabel.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = appVersionLabel,
                color = DangerColors.TextSecondary.copy(alpha = 0.62f),
                fontSize = 11.sp,
                lineHeight = 15.sp,
                fontWeight = FontWeight.Normal,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RouteSelector(
    roads: FederalRoads?,
    selectedRefs: List<String>,
    onSelectedRoutesChange: (List<String>) -> Unit,
    autoFocusSearch: Boolean = false,
) {
    // Правка 8: раскрытие/сворачивание — только UI-состояние, не DataStore.
    var editor by remember { mutableStateOf(RouteEditorUiState()) }
    var query by rememberSaveable { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    val selectedRoutes = selectedRefs.mapNotNull { roads?.find(it) }
    val subtitle = selectedRoutesCardSubtitle(selectedRoutes)
    val filtered = remember(roads, query) {
        roads?.let { filterRoadRoutes(it, query) } ?: emptyList()
    }
    val routes = remember(filtered) { filtered.sortedBy { it.ref } }
    LaunchedEffect(autoFocusSearch) {
        if (autoFocusSearch) editor = editor.open()
    }
    LaunchedEffect(editor.expanded, editor.focusPending) {
        if (editor.expanded && editor.focusPending) {
            // Фокус только после компоновки/лейаута целевого поля и с защитой от гонки закрытия.
            withFrameNanos { }
            withFrameNanos { }
            runCatching { bringIntoViewRequester.bringIntoView() }
            runCatching { focusRequester.requestFocus() }
            editor = editor.copy(focusPending = false)
        }
    }
    val closeEditor: () -> Unit = {
        query = ""
        editor = editor.collapse()
    }
    Column(Modifier.fillMaxWidth()) {
        // Свёрнутая карточка в стиле «Мой регион»: иконка-квадратик, заголовок,
        // подзаголовок-состояние и «ВЫБРАТЬ» справа. Тап по всей карточке раскрывает редактор.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(17.dp))
                .background(DangerColors.PanelElevated.copy(alpha = 0.55f))
                .border(1.dp, DangerColors.Border.copy(alpha = 0.9f), RoundedCornerShape(17.dp))
                .clickable(role = Role.Button) { editor = editor.open() }
                .padding(13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(DangerColors.Accent.copy(alpha = 0.12f))
                    .border(1.dp, DangerColors.Accent.copy(alpha = 0.24f), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) {
                RouteCardIcon(tint = DangerColors.Accent)
            }
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = "Выбранные трассы",
                    color = DangerColors.TextPrimary,
                    fontSize = 14.sp,
                    lineHeight = 19.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    color = if (selectedRoutes.isNotEmpty()) DangerColors.Accent else DangerColors.TextMuted,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = "ВЫБРАТЬ",
                color = DangerColors.Accent,
                fontSize = 9.sp,
                lineHeight = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
            )
        }
        if (editor.expanded) {
            Spacer(Modifier.height(8.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(17.dp))
                    .background(DangerColors.PanelElevated.copy(alpha = 0.55f))
                    .border(1.dp, DangerColors.Border.copy(alpha = 0.9f), RoundedCornerShape(17.dp))
                    .padding(13.dp),
            ) {
                // Правка 8: поиск — первая строка раскрытого редактора.
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .bringIntoViewRequester(bringIntoViewRequester)
                        .focusRequester(focusRequester),
                    singleLine = true,
                    placeholder = {
                        Text("Поиск по номеру или названию", color = DangerColors.TextMuted, fontSize = 11.5.sp)
                    },
                    textStyle = androidx.compose.ui.text.TextStyle(color = DangerColors.TextPrimary, fontSize = 13.sp),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = roadSearchCountLabel(routes.size),
                    color = DangerColors.TextSecondary,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                )
                Spacer(Modifier.height(6.dp))
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 300.dp)) {
                    item(key = "route-none") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(role = Role.Button) {
                                    onSelectedRoutesChange(emptyList())
                                    closeEditor()
                                }
                                .padding(vertical = 8.dp, horizontal = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Трасса не выбрана",
                                color = if (selectedRefs.isEmpty()) DangerColors.Accent else DangerColors.TextPrimary,
                                fontSize = 13.sp,
                                lineHeight = 17.sp,
                                fontWeight = if (selectedRefs.isEmpty()) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        }
                    }
                    if (routes.isEmpty()) {
                        item(key = "route-empty") {
                            Text(
                                text = ROAD_SEARCH_EMPTY_TEXT,
                                color = DangerColors.TextSecondary,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(vertical = 10.dp),
                            )
                        }
                    } else {
                        items(routes, key = { it.ref }) { route ->
                            val selected = route.ref in selectedRefs
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(role = Role.Button) {
                                        onSelectedRoutesChange(
                                            toggleSelectedRouteRef(selectedRefs, route.ref, roads),
                                        )
                                    }
                                    .padding(vertical = 8.dp, horizontal = 2.dp),
                            ) {
                                Text(
                                    text = route.ref,
                                    color = if (selected) DangerColors.Accent else DangerColors.TextPrimary,
                                    fontSize = 13.sp,
                                    lineHeight = 17.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                )
                                if (route.name.isNotBlank() && route.name != route.ref) {
                                    Text(
                                        text = route.name,
                                        color = if (selected) DangerColors.Accent else DangerColors.TextMuted,
                                        fontSize = 10.sp,
                                        lineHeight = 13.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = ROAD_DATA_ATTRIBUTION,
                    color = DangerColors.TextMuted,
                    fontSize = 10.5.sp,
                    lineHeight = 14.sp,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = SETTLEMENT_DATA_ATTRIBUTION,
                    color = DangerColors.TextMuted,
                    fontSize = 10.5.sp,
                    lineHeight = 14.sp,
                )
            }
        }
    }
}

@Composable
private fun RouteCardIcon(tint: Color) {
    Canvas(Modifier.size(20.dp)) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.20f, h * 0.82f)
            cubicTo(w * 0.08f, h * 0.48f, w * 0.62f, h * 0.54f, w * 0.55f, h * 0.30f)
            cubicTo(w * 0.50f, h * 0.14f, w * 0.88f, h * 0.20f, w * 0.82f, h * 0.46f)
        }
        drawPath(
            path = path,
            color = tint,
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        drawCircle(color = tint, radius = 2.2.dp.toPx(), center = Offset(w * 0.20f, h * 0.82f))
        drawCircle(color = tint, radius = 2.2.dp.toPx(), center = Offset(w * 0.82f, h * 0.46f))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RegionSelector(
    selectedCodes: List<String>,
    onSelectedRegionsChange: (List<String>) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    val subtitle = selectedRegionsSubtitle(selectedCodes)
    val filtered = remember(query) { filterRegions(query) }
    LaunchedEffect(expanded) {
        if (expanded) {
            withFrameNanos { }
            withFrameNanos { }
            runCatching { bringIntoViewRequester.bringIntoView() }
            runCatching { focusRequester.requestFocus() }
        }
    }
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(17.dp))
                .background(DangerColors.PanelElevated.copy(alpha = 0.55f))
                .border(1.dp, DangerColors.Border.copy(alpha = 0.9f), RoundedCornerShape(17.dp))
                .clickable(role = Role.Button) { expanded = !expanded }
                .padding(13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(DangerColors.Safe.copy(alpha = 0.12f))
                    .border(1.dp, DangerColors.Safe.copy(alpha = 0.24f), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.LocationOn,
                    contentDescription = null,
                    tint = DangerColors.Safe,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = "Мои регионы",
                    color = DangerColors.TextPrimary,
                    fontSize = 14.sp,
                    lineHeight = 19.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    color = if (selectedCodes.isNotEmpty()) DangerColors.Safe else DangerColors.TextMuted,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = "ВЫБРАТЬ",
                color = DangerColors.Accent,
                fontSize = 9.sp,
                lineHeight = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
            )
        }
        if (expanded) {
            Spacer(Modifier.height(8.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(17.dp))
                    .background(DangerColors.PanelElevated.copy(alpha = 0.55f))
                    .border(1.dp, DangerColors.Border.copy(alpha = 0.9f), RoundedCornerShape(17.dp))
                    .padding(13.dp),
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .bringIntoViewRequester(bringIntoViewRequester)
                        .focusRequester(focusRequester),
                    singleLine = true,
                    placeholder = {
                        Text("Поиск по названию", color = DangerColors.TextMuted, fontSize = 11.5.sp)
                    },
                    textStyle = androidx.compose.ui.text.TextStyle(color = DangerColors.TextPrimary, fontSize = 13.sp),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = selectedRegionsCounter(selectedCodes),
                    color = if (selectedCodes.isNotEmpty()) DangerColors.Safe else DangerColors.TextSecondary,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                )
                Spacer(Modifier.height(6.dp))
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp)) {
                    items(filtered, key = { it.code }) { region ->
                        val checked = region.code in selectedCodes
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(role = Role.Button) {
                                    onSelectedRegionsChange(toggleSelectedRegion(selectedCodes, region.code))
                                }
                                .padding(vertical = 4.dp, horizontal = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = null,
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = region.name,
                                    color = if (checked) DangerColors.Safe else DangerColors.TextPrimary,
                                    fontSize = 12.5.sp,
                                    lineHeight = 16.sp,
                                    fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Normal,
                                )
                                Text(
                                    text = region.code,
                                    color = DangerColors.TextMuted,
                                    fontSize = 9.5.sp,
                                    lineHeight = 12.sp,
                                    fontFamily = FontFamily.Monospace,
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Пустой выбор — без фильтра по регионам",
                    color = DangerColors.TextMuted,
                    fontSize = 10.sp,
                    lineHeight = 14.sp,
                )
            }
        }
    }
}

@Composable
private fun SettingsLinkRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    accent: Color = DangerColors.Accent,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(17.dp))
            .background(DangerColors.PanelElevated.copy(alpha = 0.42f))
            .border(1.dp, DangerColors.Border.copy(alpha = 0.9f), RoundedCornerShape(17.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(accent.copy(alpha = 0.11f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(19.dp),
            )
        }
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                color = DangerColors.TextPrimary,
                fontSize = 14.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                color = DangerColors.TextSecondary,
                fontSize = 11.sp,
                lineHeight = 15.sp,
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = "›",
            color = DangerColors.TextMuted,
            fontSize = 24.sp,
            lineHeight = 24.sp,
        )
    }
}

@Composable
private fun SupportSection(config: SupportConfig) {
    val uriHandler = LocalUriHandler.current
    SectionLabel("ПОДДЕРЖАТЬ ПРОЕКТ")
    Spacer(Modifier.height(11.dp))
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(17.dp))
            .background(DangerColors.PanelElevated.copy(alpha = 0.55f))
            .border(1.dp, DangerColors.Border.copy(alpha = 0.9f), RoundedCornerShape(17.dp))
            .padding(14.dp),
    ) {
        val description = config.supportText
        if (!description.isNullOrBlank()) {
            Text(
                text = description,
                color = DangerColors.TextSecondary,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
            )
            Spacer(Modifier.height(11.dp))
        }
        Button(
            onClick = {
                runCatching { uriHandler.openUri(config.supportUrl) }
            },
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = DangerColors.Safe,
                contentColor = DangerColors.Night,
            ),
        ) {
            Text(
                text = DEFAULT_SUPPORT_BUTTON_TEXT,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

/**
 * Пункт «Связаться с разработчиком» сразу под поддержкой проекта.
 * Открывает почтовый клиент через ACTION_SENDTO mailto с готовой темой.
 * Если клиента нет — раскрывает плашку с адресом и безопасным копированием.
 */
@Composable
private fun ContactDeveloperItem(logStatus: EventLogStatus) {
    val context = LocalContext.current
    var showFallback by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        SettingsLinkRow(
            icon = Icons.Filled.Email,
            title = "Связаться с разработчиком",
            subtitle = FEEDBACK_EMAIL,
            onClick = {
                showFallback = !openFeedbackEmail(context)
            },
        )
        val logFile = logAttachmentFile(context)
        val hasLog = logStatus.writtenCount > 0L && logFile.isFile && logFile.length() > 0L
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(
                onClick = {
                    if (!openFeedbackLogEmail(context)) {
                        Toast.makeText(
                            context.applicationContext,
                            "Не удалось открыть почтовый клиент",
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                },
                enabled = hasLog,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(
                    1.dp,
                    DangerColors.BorderBright.copy(alpha = if (hasLog) 0.65f else 0.25f),
                ),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = DangerColors.TextPrimary,
                    disabledContentColor = DangerColors.TextSecondary.copy(alpha = 0.65f),
                ),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    horizontal = 12.dp,
                    vertical = 6.dp,
                ),
            ) {
                Text(
                    text = "Приложить лог",
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            if (!hasLog) {
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Лог пуст",
                    color = DangerColors.TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                )
            }
        }
        AnimatedVisibility(
            visible = showFallback,
            enter = fadeIn(tween(180)) + expandVertically(tween(220)),
            exit = fadeOut(tween(140)) + shrinkVertically(tween(180)),
        ) {
            Column(
                modifier = Modifier
                    .padding(top = 8.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(15.dp))
                    .background(DangerColors.Warning.copy(alpha = 0.10f))
                    .border(1.dp, DangerColors.Warning.copy(alpha = 0.42f), RoundedCornerShape(15.dp))
                    .padding(12.dp),
            ) {
                Text(
                    text = "Почтовый клиент не найден",
                    color = DangerColors.Warning,
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(5.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = FEEDBACK_EMAIL,
                        color = DangerColors.TextPrimary,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = {
                            val copied = copyFeedbackEmail(context)
                            Toast.makeText(
                                context.applicationContext,
                                if (copied) "Адрес скопирован" else "Не удалось скопировать адрес",
                                Toast.LENGTH_SHORT,
                            ).show()
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, DangerColors.Warning.copy(alpha = 0.6f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = DangerColors.Warning),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(
                            horizontal = 12.dp,
                            vertical = 6.dp,
                        ),
                    ) {
                        Text(
                            text = "Скопировать",
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Модальное окно «Расширенные настройки». Внутри только то, что убрано из основного
 * списка: URL снапшота с кнопкой сброса, интервал опроса и тоггл фонового мониторинга.
 * Тап по затемнённому фону закрывает окно; тапы по карточке не всплывают наружу.
 */
@Composable
private fun AdvancedSettingsDialog(
    state: DangerScreenState,
    onDismiss: () -> Unit,
    onRemoteUrlChange: (String) -> Unit,
    onPollIntervalChange: (Int) -> Unit,
    onBackgroundMonitoringChange: (Boolean) -> Unit,
    onTtsEnabledChange: (Boolean) -> Unit,
) {
    val settings = state.settings
    val urlError = remember(settings.remoteUrl) { validateRemoteUrl(settings.remoteUrl) }
    val outerInteraction = remember { MutableInteractionSource() }
    val cardInteraction = remember { MutableInteractionSource() }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.28f))
                .clickable(
                    interactionSource = outerInteraction,
                    indication = null,
                    onClick = onDismiss,
                )
                .padding(horizontal = 20.dp, vertical = 28.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(DangerColors.Panel)
                    .border(1.dp, DangerColors.BorderBright.copy(alpha = 0.72f), RoundedCornerShape(24.dp))
                    .clickable(
                        interactionSource = cardInteraction,
                        indication = null,
                        onClick = {},
                    )
                    .verticalScroll(rememberScrollState())
                    .imePadding()
                    .padding(20.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "Расширенные настройки",
                            color = DangerColors.TextPrimary,
                            fontSize = 20.sp,
                            lineHeight = 25.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = "URL снапшота, интервал опроса и фоновый мониторинг",
                            color = DangerColors.TextSecondary,
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(DangerColors.PanelElevated)
                            .border(1.dp, DangerColors.Border, CircleShape)
                            .clickable(role = Role.Button, onClick = onDismiss),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Закрыть расширенные настройки",
                            tint = DangerColors.TextSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }

                Spacer(Modifier.height(18.dp))
                OutlinedTextField(
                    value = settings.remoteUrl,
                    onValueChange = onRemoteUrlChange,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("URL JSON-ленты") },
                    placeholder = { Text(AppSettings.DEFAULT_REMOTE_URL) },
                    singleLine = true,
                    isError = urlError != null,
                    shape = RoundedCornerShape(14.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    supportingText = {
                        Text(
                            text = urlError ?: "Ответ — массив записей region_code, danger_type, level, status, updated_at, activated_at.",
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                        )
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = DangerColors.TextPrimary,
                        unfocusedTextColor = DangerColors.TextPrimary,
                        errorTextColor = DangerColors.TextPrimary,
                        cursorColor = DangerColors.Accent,
                        focusedBorderColor = DangerColors.Accent,
                        unfocusedBorderColor = DangerColors.BorderBright,
                        errorBorderColor = DangerColors.DangerBright,
                        focusedLabelColor = DangerColors.Accent,
                        unfocusedLabelColor = DangerColors.TextSecondary,
                        errorLabelColor = DangerColors.DangerSoft,
                        focusedPlaceholderColor = DangerColors.TextMuted,
                        unfocusedPlaceholderColor = DangerColors.TextMuted,
                        focusedSupportingTextColor = DangerColors.TextSecondary,
                        unfocusedSupportingTextColor = DangerColors.TextMuted,
                        errorSupportingTextColor = DangerColors.DangerSoft,
                        focusedContainerColor = DangerColors.PanelElevated.copy(alpha = 0.45f),
                        unfocusedContainerColor = DangerColors.PanelElevated.copy(alpha = 0.35f),
                        errorContainerColor = DangerColors.PanelElevated.copy(alpha = 0.35f),
                    ),
                )
                Spacer(Modifier.height(2.dp))
                OutlinedButton(
                    onClick = { onRemoteUrlChange(AppSettings.DEFAULT_REMOTE_URL) },
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, DangerColors.Accent.copy(alpha = 0.45f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = DangerColors.Accent),
                ) {
                    Text(
                        text = "Сбросить к стандартному",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                Spacer(Modifier.height(14.dp))
                PollIntervalControl(
                    seconds = settings.pollIntervalSeconds,
                    onCommit = onPollIntervalChange,
                )

                Spacer(Modifier.height(16.dp))
                HorizontalDivider(thickness = 0.7.dp, color = DangerColors.Border.copy(alpha = 0.8f))
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(DangerColors.PanelElevated.copy(alpha = 0.55f))
                        .border(1.dp, DangerColors.Border.copy(alpha = 0.9f), RoundedCornerShape(16.dp))
                        .padding(start = 13.dp, end = 10.dp, top = 12.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "Фон вкл/выкл",
                            color = DangerColors.TextPrimary,
                            fontSize = 14.sp,
                            lineHeight = 19.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = "Foreground Service: опрос каждые 30 с и звуковые оповещения, даже когда приложение закрыто. По умолчанию выключено.",
                            color = DangerColors.TextSecondary,
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    Switch(
                        checked = state.backgroundMonitoringEnabled,
                        onCheckedChange = onBackgroundMonitoringChange,
                        colors = dangerSwitchColors(checkedTrack = DangerColors.Safe),
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(DangerColors.PanelElevated.copy(alpha = 0.55f))
                        .border(1.dp, DangerColors.Border.copy(alpha = 0.9f), RoundedCornerShape(16.dp))
                        .padding(start = 13.dp, end = 10.dp, top = 12.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "Озвучка вкл/выкл",
                            color = DangerColors.TextPrimary,
                            fontSize = 14.sp,
                            lineHeight = 19.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = "Голосовые оповещения: системный TextToSpeech произносит боевую фразу по словарю веба (pitch 0.8/0.66, rate 0.95); для «Моего региона» — «Внимание!». Пачка событий одного типа за короткое окно — одно произношение. По умолчанию включено (паритет с веб).",
                            color = DangerColors.TextSecondary,
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    Switch(
                        checked = state.ttsEnabled,
                        onCheckedChange = onTtsEnabledChange,
                        colors = dangerSwitchColors(checkedTrack = DangerColors.Accent),
                    )
                }
                Spacer(Modifier.height(10.dp))
                InfoCallout(
                    text = "При включении фона Android запросит разрешение на уведомления. В шторке появится постоянное уведомление «ИНФОРМ БЮРО: мониторинг активен». И фон, и озвучка подчиняются колокольчику-mute: при выключенном звуке ни бипы, ни TTS не произносятся. Если системный TTS недоступен, остаётся обычный звуковой сигнал.",
                )

                Spacer(Modifier.height(18.dp))
                Button(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    shape = RoundedCornerShape(15.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = DangerColors.Accent,
                        contentColor = DangerColors.Night,
                    ),
                ) {
                    Text(
                        text = "Готово",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Composable
private fun dangerSwitchColors(checkedTrack: Color = DangerColors.Danger) = SwitchDefaults.colors(
    checkedThumbColor = Color.White,
    checkedTrackColor = checkedTrack,
    checkedBorderColor = checkedTrack,
    uncheckedThumbColor = DangerColors.TextSecondary,
    uncheckedTrackColor = DangerColors.PanelSoft,
    uncheckedBorderColor = DangerColors.BorderBright,
)

/** Строка легенды карты для выделенной государственной границы РФ. */
@Composable
private fun MapLegendCard() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(15.dp))
            .background(DangerColors.PanelElevated.copy(alpha = 0.42f))
            .border(1.dp, DangerColors.Border.copy(alpha = 0.85f), RoundedCornerShape(15.dp))
            .padding(horizontal = 13.dp, vertical = 11.dp),
    ) {
        Text(
            text = "ЛЕГЕНДА КАРТЫ",
            color = DangerColors.Accent,
            fontSize = 9.5.sp,
            lineHeight = 12.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.2.sp,
        )
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.width(44.dp).height(16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(CircleShape)
                        .background(DangerColors.StateBorderShadow),
                )
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(2.4.dp)
                        .clip(CircleShape)
                        .background(DangerColors.StateBorder),
                )
            }
            Spacer(Modifier.width(10.dp))
            Text(
                text = RF_BORDER_LEGEND_TEXT,
                color = DangerColors.TextSecondary,
                fontSize = 11.5.sp,
                lineHeight = 16.sp,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.width(44.dp).height(16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .size(11.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.96f)),
                )
                Box(
                    Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(DangerColors.Danger),
                )
            }
            Spacer(Modifier.width(10.dp))
            Text(
                text = CITY_MARKER_LEGEND_TEXT,
                color = DangerColors.TextSecondary,
                fontSize = 11.5.sp,
                lineHeight = 16.sp,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** Раздел «Состояние мониторинга» под строкой «Расширенные настройки». */
@Composable
private fun MonitoringStatusSection(
    diagnostics: MonitoringDiagnostics,
    backgroundEnabled: Boolean,
    onBackgroundMonitoringChange: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val cardState = monitoringCardState(backgroundEnabled, diagnostics)
    val statusText = monitoringCardStatusText(cardState)
    val statusColor = when (cardState) {
        MonitoringCardState.WORKING -> DangerColors.Safe
        MonitoringCardState.BACKGROUND_DISABLED -> DangerColors.TextSecondary
        MonitoringCardState.SUSPENDED_BY_SYSTEM -> DangerColors.Warning
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(17.dp))
            .background(DangerColors.PanelElevated.copy(alpha = 0.55f))
            .border(1.dp, DangerColors.Border.copy(alpha = 0.9f), RoundedCornerShape(17.dp))
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(statusColor),
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = "Состояние мониторинга",
                    color = DangerColors.TextPrimary,
                    fontSize = 14.sp,
                    lineHeight = 19.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = statusText,
                    color = statusColor,
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                monitoringCardHintText(cardState)?.let { hint ->
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = hint,
                        color = DangerColors.TextSecondary,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                    )
                }
                if (cardState == MonitoringCardState.SUSPENDED_BY_SYSTEM &&
                    diagnostics.serviceState == MonitoringServiceState.FAILED &&
                    !diagnostics.failureReason.isNullOrBlank()
                ) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = "Причина: ${diagnostics.failureReason}",
                        color = DangerColors.DangerBright,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        HorizontalDivider(thickness = 0.7.dp, color = DangerColors.Border.copy(alpha = 0.8f))
        Spacer(Modifier.height(10.dp))
        DiagnosticValue(
            label = "Последний успешный опрос",
            value = formatLocalTime(diagnostics.lastSuccessAt),
        )
        Spacer(Modifier.height(7.dp))
        val errorValue = if (diagnostics.lastErrorAt == null) {
            "—"
        } else {
            val message = diagnostics.lastErrorMessage?.takeIf { it.isNotBlank() }
            formatLocalTime(diagnostics.lastErrorAt) + if (message != null) " · $message" else ""
        }
        DiagnosticValue(label = "Последняя ошибка", value = errorValue)
        if (diagnostics.systemRestartedAt != null) {
            Spacer(Modifier.height(9.dp))
            Text(
                text = "Перезапущен системой в ${formatLocalTime(diagnostics.systemRestartedAt)}",
                color = DangerColors.Warning,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Spacer(Modifier.height(12.dp))
        when (cardState) {
            MonitoringCardState.BACKGROUND_DISABLED -> {
                Button(
                    onClick = { onBackgroundMonitoringChange(true) },
                    modifier = Modifier.fillMaxWidth().height(44.dp),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text("Включить фон", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            MonitoringCardState.SUSPENDED_BY_SYSTEM,
            MonitoringCardState.WORKING,
            -> {
                OutlinedButton(
                    onClick = { openBatteryOptimizationSettings(context) },
                    modifier = Modifier.fillMaxWidth().height(44.dp),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, DangerColors.Warning.copy(alpha = 0.5f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = DangerColors.Warning),
                ) {
                    Text(
                        text = "Настройки батареи",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
private fun DiagnosticValue(label: String, value: String) {
    Column(Modifier.fillMaxWidth()) {
        Text(
            text = label,
            color = DangerColors.TextMuted,
            fontSize = 10.5.sp,
            lineHeight = 14.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(1.dp))
        Text(
            text = value,
            color = DangerColors.TextSecondary,
            fontSize = 12.sp,
            lineHeight = 16.sp,
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        color = DangerColors.Accent,
        fontSize = 10.sp,
        lineHeight = 13.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.4.sp,
    )
}

@Composable
private fun SourceModeCard(
    title: String,
    monogram: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val background by animateColorAsState(
        targetValue = if (selected) DangerColors.Accent.copy(alpha = 0.105f) else DangerColors.PanelElevated.copy(alpha = 0.45f),
        animationSpec = tween(180),
        label = "Фон карточки источника",
    )
    val border by animateColorAsState(
        targetValue = if (selected) DangerColors.Accent.copy(alpha = 0.8f) else DangerColors.Border,
        animationSpec = tween(180),
        label = "Рамка карточки источника",
    )
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(17.dp))
            .background(background)
            .border(1.dp, border, RoundedCornerShape(17.dp))
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
            .padding(13.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(29.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (selected) DangerColors.Accent.copy(alpha = 0.17f) else DangerColors.PanelSoft),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = monogram,
                    color = if (selected) DangerColors.Accent else DangerColors.TextMuted,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = title,
                color = if (selected) DangerColors.TextPrimary else DangerColors.TextSecondary,
                fontSize = 14.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.4.sp,
                modifier = Modifier.weight(1f),
                maxLines = 1,
            )
            RadioIndicator(selected = selected)
        }
        Spacer(Modifier.height(9.dp))
        Text(
            text = subtitle,
            color = if (selected) DangerColors.TextSecondary else DangerColors.TextMuted,
            fontSize = 11.sp,
            lineHeight = 15.sp,
        )
    }
}

@Composable
private fun RadioIndicator(selected: Boolean) {
    Box(
        modifier = Modifier
            .size(18.dp)
            .clip(CircleShape)
            .border(1.5.dp, if (selected) DangerColors.Accent else DangerColors.TextMuted, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Box(Modifier.size(9.dp).clip(CircleShape).background(DangerColors.Accent))
        }
    }
}

@Composable
private fun PollIntervalControl(seconds: Int, onCommit: (Int) -> Unit) {
    var draft by remember(seconds) { mutableFloatStateOf(seconds.toFloat()) }
    val rounded = draft.roundToInt().coerceIn(AppSettings.MIN_POLL_SECONDS, AppSettings.MAX_POLL_SECONDS)
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "Интервал опроса",
                    color = DangerColors.TextPrimary,
                    fontSize = 13.5.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Как часто запрашивать JSON-ленту",
                    color = DangerColors.TextMuted,
                    fontSize = 11.5.sp,
                    lineHeight = 15.sp,
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(DangerColors.Accent.copy(alpha = 0.12f))
                    .border(1.dp, DangerColors.Accent.copy(alpha = 0.22f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "$rounded с",
                    color = DangerColors.Accent,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    lineHeight = 15.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                )
            }
        }
        Spacer(Modifier.height(2.dp))
        Slider(
            value = draft,
            onValueChange = { raw ->
                draft = ((raw / 5f).roundToInt().coerceIn(1, 60) * 5).toFloat()
            },
            onValueChangeFinished = { onCommit(rounded) },
            valueRange = AppSettings.MIN_POLL_SECONDS.toFloat()..AppSettings.MAX_POLL_SECONDS.toFloat(),
            steps = 58,
            colors = SliderDefaults.colors(
                thumbColor = DangerColors.Accent,
                activeTrackColor = DangerColors.Accent,
                inactiveTrackColor = DangerColors.BorderBright.copy(alpha = 0.7f),
                activeTickColor = DangerColors.Night.copy(alpha = 0.35f),
                inactiveTickColor = DangerColors.TextMuted.copy(alpha = 0.35f),
            ),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("5 с", color = DangerColors.TextMuted, fontSize = 10.sp, lineHeight = 13.sp)
            Text("300 с", color = DangerColors.TextMuted, fontSize = 10.sp, lineHeight = 13.sp)
        }
    }
}

@Composable
private fun InfoCallout(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(DangerColors.Accent.copy(alpha = 0.065f))
            .border(1.dp, DangerColors.Accent.copy(alpha = 0.13f), RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier.padding(top = 4.dp).size(5.dp).clip(CircleShape).background(DangerColors.Accent),
        )
        Spacer(Modifier.width(9.dp))
        Text(
            text = text,
            color = DangerColors.TextSecondary,
            fontSize = 11.5.sp,
            lineHeight = 16.sp,
            modifier = Modifier.weight(1f),
        )
    }
}

/** Общий вид тумблеров блока «Слои»: реки и федеральные трассы. */
@Composable
private fun MapLayerSwitch(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                color = DangerColors.TextPrimary,
                fontSize = 14.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = subtitle,
                color = DangerColors.TextSecondary,
                fontSize = 11.5.sp,
                lineHeight = 16.sp,
            )
        }
        Spacer(Modifier.width(6.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = dangerSwitchColors(),
        )
    }
}
