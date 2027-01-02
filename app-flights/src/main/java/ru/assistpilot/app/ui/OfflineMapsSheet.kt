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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import ru.assistpilot.app.config.OfflineAreaPolicy
import ru.assistpilot.app.data.AppRepository
import ru.assistpilot.app.data.FlightRegion
import ru.assistpilot.app.data.boundsOrNull
import ru.assistpilot.app.geo.LatLon
import ru.assistpilot.app.geo.Sk42Converter
import ru.assistpilot.app.layers.ImportedLayer
import ru.assistpilot.app.layers.LayerFormat
import ru.assistpilot.app.layers.LayerType
import ru.assistpilot.app.layers.ZoneCategory
import ru.assistpilot.app.layers.orderedLayers
import ru.assistpilot.app.offline.OfflineDownloadCoordinator
import ru.assistpilot.app.offline.OfflinePolicy
import ru.assistpilot.app.offline.OfflineRegionRecord
import ru.assistpilot.app.offline.OfflineStatus
import ru.assistpilot.app.offline.RegionDemRecord
import ru.assistpilot.app.ui.theme.AssistColors
import kotlin.math.roundToInt

@Composable
private fun AssistTextField(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(AssistColors.PanelElevated)
            .border(1.dp, AssistColors.Border, RoundedCornerShape(12.dp))
            .padding(horizontal = 11.dp, vertical = 9.dp),
    ) {
        if (value.isEmpty()) Text(text = placeholder, color = AssistColors.TextMuted, fontSize = 13.sp)
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            textStyle = TextStyle(color = AssistColors.TextPrimary, fontSize = 13.sp),
            cursorBrush = SolidColor(AssistColors.Accent),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Чип «ОФЛАЙН-КАРТЫ»: список загруженных, добавление участка, импорт слоёв, сборка из кэша. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OfflineMapsSheet(
    repo: AppRepository,
    coordinator: OfflineDownloadCoordinator,
    basePoint: LatLon,
    importMessages: List<Pair<Boolean, String>>,
    region: FlightRegion? = null,
    regionDemRecords: List<RegionDemRecord> = emptyList(),
    onDismiss: () -> Unit,
    onPickFiles: () -> Unit,
    onStartRegionDem: (FlightRegion) -> Unit = {},
    onDeleteRegionDem: (RegionDemRecord) -> Unit = {},
    onLayerClick: (ImportedLayer) -> Unit = {},
    onMessage: (String) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val offlineRegions by repo.offlineRegions.collectAsState()
    val layers by repo.layers.collectAsState()
    var showAdd by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<OfflineRegionRecord?>(null) }
    var layerNotice by remember { mutableStateOf<String?>(null) }
    var editingZone by remember { mutableStateOf<ImportedLayer?>(null) }
    val regionDem = region?.let { r -> regionDemRecords.firstOrNull { it.regionCode == r.code } }
    val canDownload = coordinator.canDownloadNow()
    val used = remember(offlineRegions, layers, importMessages, regionDemRecords) { repo.totalStorageBytes() }
    val mapsBytes = remember(offlineRegions, layers, importMessages, regionDemRecords) { repo.mapsStorageBytes() }
    val demBytes = remember(offlineRegions, layers, importMessages, regionDemRecords) { repo.demStorageBytes() }
    val regionDemBytes = remember(regionDemRecords) { repo.regionDemStorageBytes() }
    val layersBytes = remember(offlineRegions, layers, importMessages, regionDemRecords) { repo.layersStorageBytes() }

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
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionLabel("ОФЛАЙН-КАРТЫ", Modifier.weight(1f))
                Text(
                    text = "ЗАКРЫТЬ",
                    color = AssistColors.TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                )
            }
            Spacer(Modifier.height(8.dp))

            SettingsCard(modifier = Modifier.fillMaxWidth()) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("ЗАНЯТО ПРИЛОЖЕНИЕМ", color = AssistColors.TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, modifier = Modifier.weight(1f))
                        Text(OfflinePolicy.formatBytes(used), color = AssistColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "карты ${OfflinePolicy.formatBytes(mapsBytes)} · DEM-кэш ${OfflinePolicy.formatBytes(demBytes)} " +
                            "(в т.ч. регион ${OfflinePolicy.formatBytes(regionDemBytes)}) · слои ${OfflinePolicy.formatBytes(layersBytes)}",
                        color = AssistColors.TextSecondary,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                    )
                }
            }

            Spacer(Modifier.height(14.dp))
            SectionLabel("ЗАГРУЖЕННЫЕ УЧАСТКИ")
            Spacer(Modifier.height(8.dp))
            if (offlineRegions.isEmpty()) {
                InfoCallout("Пока ничего не загружено. Добавьте участок: центр — базовая точка, радиус до 30 км, зумы 5–16. DEM входит в комплект первой загрузки обязательно.")
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (record in offlineRegions.sortedByDescending { it.createdAt }) {
                        RegionCard(
                            record = record,
                            onUpdate = { coordinator.startDownload(record) },
                            onDelete = { pendingDelete = record },
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            ActionButton(
                text = "＋ ДОБАВИТЬ УЧАСТОК",
                onClick = { showAdd = true },
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(14.dp))
            SectionLabel("DEM РЕГИОНА")
            Spacer(Modifier.height(8.dp))
            if (region == null) {
                InfoCallout("Регион не выбран — DEM региона недоступен. Выберите регион в первичных настройках.", color = AssistColors.Warning)
            } else {
                RegionDemCard(
                    region = region,
                    record = regionDem,
                    canDownload = canDownload,
                    onStart = { onStartRegionDem(region) },
                    onDelete = { regionDem?.let(onDeleteRegionDem) },
                )
            }

            Spacer(Modifier.height(16.dp))
            SectionLabel("ИМПОРТ СВОЕГО СЛОЯ")
            Spacer(Modifier.height(8.dp))
            InfoCallout(
                "MBTiles (вектор/растр), GeoTIFF/COG (DEM), HGT/zip-массив (DEM), GeoJSON и KML (зоны). " +
                    "Файлы не покидают устройство: копируются в приватное хранилище приложения и проверяются валидатором. " +
                    "KMZ, PMTiles, .sqlitedb, GeoPackage — вторая очередь.",
            )
            Spacer(Modifier.height(8.dp))
            ActionButton(
                text = "ВЫБРАТЬ ФАЙЛЫ…",
                onClick = onPickFiles,
                modifier = Modifier.fillMaxWidth(),
            )
            if (importMessages.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    for ((ok, text) in importMessages.takeLast(6)) {
                        Text(
                            text = (if (ok) "✓ " else "✗ ") + text,
                            color = if (ok) AssistColors.Safe else AssistColors.DangerSoft,
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            SectionLabel("ИМПОРТИРОВАННЫЕ СЛОИ")
            Spacer(Modifier.height(8.dp))
            if (layers.isEmpty()) {
                InfoCallout("Импортированные слои появятся здесь в общем списке: имя, размер, дата, тип (база / высоты / зоны).")
            } else {
                InfoCallout("Наслоение: база → высоты → зоны. Тап по слою — включить отображение и перейти к области покрытия на карте. Пользовательский DEM замещает/дополняет региональный в своей области.", color = AssistColors.TextMuted)
                layerNotice?.let { notice ->
                    Spacer(Modifier.height(6.dp))
                    InfoCallout(notice, color = AssistColors.Warning)
                }
                Spacer(Modifier.height(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (layer in orderedLayers(layers)) {
                        LayerCard(
                            layer = layer,
                            onToggle = { visible -> repo.updateLayer(layer.id) { it.copy(visible = visible) } },
                            onDelete = { repo.removeLayerRecord(layer.id); onMessage("Слой удалён: ${layer.name}") },
                            onTap = {
                                if (layer.format == "mbtiles_vector") {
                                    val notice = "Показ недоступен в этой версии: векторные MBTiles (${layer.name}) не отрисовываются в В1"
                                    layerNotice = notice
                                    onMessage(notice)
                                } else {
                                    layerNotice = null
                                    onLayerClick(layer)
                                }
                            },
                            onEdit = if (layer.type == LayerType.ZONES) ({ editingZone = layer }) else null,
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            SectionLabel("СБОРКА КАРТЫ ИЗ КЭША ТАЙЛОВ")
            Spacer(Modifier.height(8.dp))
            InfoCallout(
                "Просмотренные и загруженные DEM-тайлы накапливаются в кэше. Из кэша можно собрать слой высот " +
                    "и сохранить его в общем списке слоёв (механика заимствована у ZOV для кэша тайлов).",
            )
            Spacer(Modifier.height(8.dp))
            ActionButton(
                text = "СОБРАТЬ СЛОЙ ИЗ КЭША DEM",
                onClick = {
                    val outcome = repo.assembleDemCacheLayer()
                    onMessage(outcome.error ?: "Слой собран: ${outcome.layer?.name}")
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Нижний z16: улицы и названия в городе; выше z16 офлайн не прогружено (честная строка).",
                color = AssistColors.TextMuted,
                fontSize = 10.5.sp,
                lineHeight = 14.sp,
            )
        }
    }

    if (showAdd) {
        AddAreaDialog(
            center = basePoint,
            policy = repo.calibration.offlineArea,
            canDownload = coordinator.canDownloadNow(),
            onDismiss = { showAdd = false },
            onStart = { name, radiusKm ->
                val now = System.currentTimeMillis()
                val policy = repo.calibration.offlineArea
                val record = OfflineRegionRecord(
                    id = java.util.UUID.randomUUID().toString(),
                    name = name,
                    centerLat = basePoint.lat,
                    centerLon = basePoint.lon,
                    radiusKm = radiusKm,
                    minZoom = policy.zoomMin,
                    maxZoom = policy.zoomMax,
                    estimatedBytes = OfflinePolicy.estimateTotalBytes(basePoint.lat, radiusKm, policy),
                    demTilesTotal = OfflinePolicy.demTileCount(basePoint.lat, radiusKm),
                    demIncluded = true,
                    status = OfflineStatus.PENDING,
                    createdAt = now,
                    updatedAt = now,
                )
                repo.addRegion(record)
                coordinator.startDownload(record)
                showAdd = false
                onMessage("Участок добавлен: ${record.name}")
            },
        )
    }

    editingZone?.let { layer ->
        ZoneLayerEditDialog(
            layer = layer,
            onDismiss = { editingZone = null },
            onSave = { name, category, actualDate, source ->
                val error = repo.updateZoneAttributes(layer.id, name, category, actualDate, source)
                if (error != null) {
                    layerNotice = error
                    onMessage(error)
                } else {
                    layerNotice = null
                    onMessage("Слой зон сохранён: $name")
                    editingZone = null
                }
            },
        )
    }

    pendingDelete?.let { record ->
        DeleteRegionDialog(
            record = record,
            onDismiss = { pendingDelete = null },
            onConfirm = {
                coordinator.deleteRegion(record)
                pendingDelete = null
                onMessage("Участок удаляется: ${record.name}")
            },
        )
    }
}

@Composable
private fun RegionCard(
    record: OfflineRegionRecord,
    onUpdate: () -> Unit,
    onDelete: () -> Unit,
) {
    val statusColor = when (record.status) {
        OfflineStatus.READY -> AssistColors.Safe
        OfflineStatus.ERROR -> AssistColors.Danger
        OfflineStatus.WAITING_WIFI -> AssistColors.Warning
        else -> AssistColors.Accent
    }
    SettingsCard(modifier = Modifier.fillMaxWidth()) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(text = record.name, color = AssistColors.TextPrimary, fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold)
                    Text(
                        text = "Участок · радиус ${OfflinePolicy.formatKm(record.radiusKm)} км · зумы ${record.minZoom}–${record.maxZoom} · вектор + DEM",
                        color = AssistColors.TextMuted,
                        fontSize = 10.5.sp,
                        lineHeight = 14.sp,
                    )
                }
                Spacer(Modifier.width(8.dp))
                StatusBadge(OfflineStatus.label(record.status), statusColor)
            }
            Spacer(Modifier.height(6.dp))
            val total = maxOf(record.downloadedBytes, record.demBytes)
            Text(
                text = "Загружено ${OfflinePolicy.formatBytes(total)} · оценка ${OfflinePolicy.formatBytes(record.estimatedBytes)} · " +
                    "DEM ${record.demTiles}/${record.demTilesTotal} · свежесть ${formatDateTime(record.updatedAt)}",
                color = AssistColors.TextSecondary,
                fontSize = 11.sp,
                lineHeight = 15.sp,
            )
            if (record.isDownloading) {
                Spacer(Modifier.height(6.dp))
                val fraction = if (record.demTilesTotal > 0) record.demTiles.toFloat() / record.demTilesTotal.coerceAtLeast(1) else 0f
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(50))
                        .background(AssistColors.PanelSoft),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(fraction.coerceIn(0f, 1f))
                            .height(4.dp)
                            .background(AssistColors.Accent),
                    )
                }
            }
            if (record.message.isNotBlank()) {
                Spacer(Modifier.height(5.dp))
                Text(
                    text = record.message,
                    color = if (record.status == OfflineStatus.ERROR) AssistColors.DangerSoft else AssistColors.TextSecondary,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionButton(
                    text = if (record.status == OfflineStatus.READY) "ОБНОВИТЬ ПО WI-FI" else "ПОВТОРИТЬ",
                    onClick = onUpdate,
                    modifier = Modifier.weight(1f),
                )
                ActionButton(
                    text = "УДАЛИТЬ",
                    onClick = onDelete,
                    modifier = Modifier.weight(1f),
                    danger = true,
                )
            }
        }
    }
}

@Composable
private fun RegionDemCard(
    region: FlightRegion,
    record: RegionDemRecord?,
    canDownload: Boolean,
    onStart: () -> Unit,
    onDelete: () -> Unit,
) {
    val bounds = region.boundsOrNull()
    val z = OfflinePolicy.REGION_DEM_ZOOM
    val tilesTotal = if (bounds != null) OfflinePolicy.tileCountForBounds(bounds, z) else 0
    val estimate = if (bounds != null) OfflinePolicy.estimateRegionDemBytes(bounds, z) else 0L
    val status = record?.status
    val statusColor = when (status) {
        OfflineStatus.READY -> AssistColors.Safe
        OfflineStatus.ERROR -> AssistColors.Danger
        OfflineStatus.WAITING_WIFI -> AssistColors.Warning
        OfflineStatus.DOWNLOADING -> AssistColors.Accent
        else -> AssistColors.TextMuted
    }
    SettingsCard(modifier = Modifier.fillMaxWidth()) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(text = "DEM РЕГИОНА · ${region.name}", color = AssistColors.TextPrimary, fontSize = 13.5.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold)
                    Text(
                        text = "Снапшот Terrarium · зум $z (~30 м) · приоритет над участками",
                        color = AssistColors.TextMuted,
                        fontSize = 10.5.sp,
                        lineHeight = 14.sp,
                    )
                }
                Spacer(Modifier.width(8.dp))
                StatusBadge(
                    text = if (record == null) "НЕ ЗАГРУЖЕН" else OfflineStatus.label(record.status),
                    color = statusColor,
                )
            }
            Spacer(Modifier.height(6.dp))
            val shownTotal = if (record != null && record.tilesTotal > 0) record.tilesTotal else tilesTotal
            Text(
                text = "Оценка ${OfflinePolicy.formatBytes(estimate)} · тайлов $shownTotal · " +
                    "загружено ${OfflinePolicy.formatBytes(record?.downloadedBytes ?: 0L)}" +
                    (if (record != null) " · ${record.tilesDone}/$shownTotal" else ""),
                color = AssistColors.TextSecondary,
                fontSize = 11.sp,
                lineHeight = 15.sp,
            )
            if (record != null && record.isDownloading) {
                Spacer(Modifier.height(6.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(50))
                        .background(AssistColors.PanelSoft),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(record.progress.coerceIn(0f, 1f))
                            .height(4.dp)
                            .background(AssistColors.Accent),
                    )
                }
            }
            if (!record?.message.isNullOrBlank()) {
                Spacer(Modifier.height(5.dp))
                Text(
                    text = record?.message ?: "",
                    color = if (record?.status == OfflineStatus.ERROR) AssistColors.DangerSoft else AssistColors.TextSecondary,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                )
            }
            if (estimate > 500L * 1024L * 1024L) {
                Spacer(Modifier.height(6.dp))
                InfoCallout(
                    "Большой объём: скачивание только по Wi-Fi, проверьте свободное место на устройстве.",
                    color = AssistColors.Warning,
                )
            }
            if (!canDownload && status != OfflineStatus.READY && status != OfflineStatus.DOWNLOADING) {
                Spacer(Modifier.height(6.dp))
                InfoCallout("Скачивание DEM региона только по Wi-Fi. Подключитесь к Wi-Fi — кнопка станет активной.", color = AssistColors.Warning)
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    record == null || status == OfflineStatus.ERROR || status == OfflineStatus.WAITING_WIFI -> {
                        ActionButton(
                            text = if (status == OfflineStatus.WAITING_WIFI) "ПОВТОРИТЬ" else "ЗАГРУЗИТЬ DEM РЕГИОНА",
                            onClick = onStart,
                            modifier = Modifier.weight(1f),
                            enabled = canDownload,
                        )
                    }
                    status == OfflineStatus.READY -> {
                        ActionButton(
                            text = "ОБНОВИТЬ ПО WI-FI",
                            onClick = onStart,
                            modifier = Modifier.weight(1f),
                            enabled = canDownload,
                        )
                        ActionButton(
                            text = "УДАЛИТЬ",
                            onClick = onDelete,
                            modifier = Modifier.weight(1f),
                            danger = true,
                        )
                    }
                }
            }
            if (record == null || status == OfflineStatus.ERROR) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "DEM региона имеет приоритет над участками; участки остаются быстрыми точечными комплектами (вектор + DEM).",
                    color = AssistColors.TextMuted,
                    fontSize = 10.sp,
                    lineHeight = 14.sp,
                )
            }
        }
    }
}

@Composable
private fun LayerCard(
    layer: ImportedLayer,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit,
    onTap: () -> Unit,
    onEdit: (() -> Unit)? = null,
) {
    SettingsCard(modifier = Modifier.fillMaxWidth(), onClick = onTap) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(text = layer.name, color = AssistColors.TextPrimary, fontSize = 13.5.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold)
                    Text(
                        text = "${LayerType.label(layer.type).uppercase()} · ${LayerFormat.label(layer.format)} · " +
                            "${OfflinePolicy.formatBytes(layer.sizeBytes)} · ${formatDateTime(layer.addedAt)}",
                        color = AssistColors.TextMuted,
                        fontSize = 10.5.sp,
                        lineHeight = 14.sp,
                    )
                }
                Spacer(Modifier.width(8.dp))
                StatusBadge(
                    text = if (layer.type == LayerType.ZONES) {
                        if (layer.visible) "ВКЛЮЧЕН" else "ВЫКЛЮЧЕН"
                    } else {
                        if (layer.visible) "НА КАРТЕ" else "СКРЫТ"
                    },
                    color = if (layer.visible) AssistColors.Accent else AssistColors.TextMuted,
                )
            }
            if (layer.type == LayerType.ZONES) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Тип зон: ${ZoneCategory.label(layer.zoneCategory)} · актуальность: ${layer.actualDate.ifBlank { "не указана" }} · источник: ${layer.source.ifBlank { "не указан" }}",
                    color = ZoneCategoryColor(layer.zoneCategory),
                    fontSize = 10.5.sp,
                    lineHeight = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            if (layer.message.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(text = layer.message, color = AssistColors.TextSecondary, fontSize = 10.5.sp, lineHeight = 14.sp)
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionButton(
                    text = if (layer.type == LayerType.ZONES) {
                        if (layer.visible) "ВЫКЛЮЧИТЬ" else "ВКЛЮЧИТЬ"
                    } else {
                        if (layer.visible) "СКРЫТЬ" else "ПОКАЗАТЬ"
                    },
                    onClick = { onToggle(!layer.visible) },
                    modifier = Modifier.weight(1f),
                    selected = false,
                )
                if (onEdit != null) {
                    ActionButton(
                        text = "ИЗМЕНИТЬ",
                        onClick = onEdit,
                        modifier = Modifier.weight(1f),
                        selected = false,
                    )
                }
                ActionButton(
                    text = "УДАЛИТЬ",
                    onClick = onDelete,
                    modifier = Modifier.weight(1f),
                    danger = true,
                )
            }
        }
    }
}

private fun ZoneCategoryColor(kind: String): Color = Color(ZoneCategory.colorArgb(kind))

@Composable
private fun ZoneLayerEditDialog(
    layer: ImportedLayer,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String) -> Unit,
) {
    var name by remember(layer.id) { mutableStateOf(layer.name) }
    var category by remember(layer.id) { mutableStateOf(layer.zoneCategory) }
    var actualDate by remember(layer.id) { mutableStateOf(layer.actualDate) }
    var source by remember(layer.id) { mutableStateOf(layer.source) }
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = AssistColors.Panel,
            border = BorderStroke(1.dp, AssistColors.BorderBright.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
            ) {
                SectionLabel("СЛОЙ БЕСПОЛЁТНЫХ ЗОН")
                Spacer(Modifier.height(8.dp))
                Text(text = "Название слоя", color = AssistColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                AssistTextField(value = name, onChange = { name = it }, placeholder = "Название слоя")
                Spacer(Modifier.height(8.dp))
                Text(text = "Тип зон", color = AssistColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                CabinetSegmented(
                    options = listOf(
                        ZoneCategory.FORBIDDEN to "ЗАПРЕТНЫЕ",
                        ZoneCategory.RESTRICTED to "ОГРАНИЧЕННЫЕ",
                        ZoneCategory.ALLOWED to "РАЗРЕШЁННЫЕ",
                    ),
                    selected = category,
                    onSelect = { category = it },
                )
                Spacer(Modifier.height(8.dp))
                Text(text = "Дата актуальности", color = AssistColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                AssistTextField(value = actualDate, onChange = { actualDate = it }, placeholder = "Не указана — впишите вручную")
                Spacer(Modifier.height(8.dp))
                Text(text = "Источник", color = AssistColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                AssistTextField(value = source, onChange = { source = it }, placeholder = "Источник данных")
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionButton(text = "ОТМЕНА", onClick = onDismiss, modifier = Modifier.weight(1f), selected = false)
                    ActionButton(text = "СОХРАНИТЬ", onClick = { onSave(name, category, actualDate, source) }, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun AddAreaDialog(
    center: LatLon,
    policy: OfflineAreaPolicy,
    canDownload: Boolean,
    onDismiss: () -> Unit,
    onStart: (name: String, radiusKm: Double) -> Unit,
) {
    var radiusKm by remember { mutableFloatStateOf(minOf(30f, policy.maxRadiusKm.toFloat())) }
    var name by remember { mutableStateOf("") }
    val radius = (radiusKm * 2f).roundToInt() / 2f
    val estimateVector = OfflinePolicy.estimateVectorBytes(center.lat, radius.toDouble(), policy)
    val estimateDem = OfflinePolicy.estimateDemBytes(center.lat, radius.toDouble())
    val estimate = estimateVector + estimateDem
    val errors = OfflinePolicy.validateArea(center, radius.toDouble(), policy.zoomMin, policy.zoomMax, policy)
    val sk = Sk42Converter.toSk42(center)
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = AssistColors.Panel,
            border = BorderStroke(1.dp, AssistColors.BorderBright.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
            ) {
                SectionLabel("ДОБАВИТЬ УЧАСТОК")
                Spacer(Modifier.height(10.dp))
                Text("ЦЕНТР = БАЗОВАЯ ТОЧКА", color = AssistColors.TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
                Spacer(Modifier.height(3.dp))
                Text(text = "WGS-84: ${center.formatWgs84()}", color = AssistColors.TextPrimary, fontSize = 12.sp)
                Text(
                    text = "СК-42: зона ${sk.zone} · X ${formatMeters(sk.xMeters)} м · Y ${formatMeters(sk.yMeters)} м",
                    color = AssistColors.TextSecondary,
                    fontSize = 11.sp,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "Радиус: ${OfflinePolicy.formatKm(radius.toDouble())} км (до ${OfflinePolicy.formatKm(policy.maxRadiusKm)} км)",
                    color = AssistColors.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Slider(
                    value = radiusKm,
                    onValueChange = { radiusKm = it.coerceIn(0.5f, policy.maxRadiusKm.toFloat()) },
                    valueRange = 0.5f..policy.maxRadiusKm.toFloat(),
                    colors = SliderDefaults.colors(
                        thumbColor = AssistColors.Accent,
                        activeTrackColor = AssistColors.Accent,
                        inactiveTrackColor = AssistColors.PanelSoft,
                    ),
                )
                Text(
                    text = "Зумы: ${policy.zoomMin}–${policy.zoomMax} (улицы и названия в городе; выше z${policy.zoomMax} — не прогружено)",
                    color = AssistColors.TextSecondary,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                )
                Spacer(Modifier.height(8.dp))
                InfoCallout(
                    "Оценка размера: ≈ ${OfflinePolicy.formatBytes(estimate)} " +
                        "(вектор ${OfflinePolicy.formatBytes(estimateVector)} + DEM ${OfflinePolicy.formatBytes(estimateDem)}). " +
                        "Ориентир ТЗ: 30 км ≈ 100–200 МБ.",
                )
                Spacer(Modifier.height(6.dp))
                InfoCallout(
                    "DEM входит в комплект первой загрузки участка ОБЯЗАТЕЛЬНО (Terrarium, зумы ${OfflinePolicy.DEM_ZOOM_RANGE.first}–${OfflinePolicy.DEM_ZOOM_RANGE.last}).",
                    color = AssistColors.Safe,
                )
                Spacer(Modifier.height(6.dp))
                if (canDownload) {
                    InfoCallout("Wi-Fi подключён — скачивание доступно.", color = AssistColors.Safe)
                } else {
                    InfoCallout("Скачивание ТОЛЬКО по Wi-Fi. Подключитесь к Wi-Fi — кнопка станет активной.", color = AssistColors.Warning)
                }
                Spacer(Modifier.height(10.dp))
                Text("НАЗВАНИЕ УЧАСТКА (необязательно)", color = AssistColors.TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
                Spacer(Modifier.height(4.dp))
                AssistTextField(
                    value = name,
                    onChange = { name = it.take(60) },
                    placeholder = "Участок ${OfflinePolicy.formatKm(radius.toDouble())} км",
                    modifier = Modifier.fillMaxWidth(),
                )
                if (errors.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text(text = errors.joinToString("; "), color = AssistColors.DangerSoft, fontSize = 11.sp, lineHeight = 15.sp)
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionButton(text = "ОТМЕНА", onClick = onDismiss, modifier = Modifier.weight(1f), selected = false)
                    ActionButton(
                        text = "СКАЧАТЬ",
                        onClick = {
                            val finalName = name.trim().ifBlank { "Участок ${OfflinePolicy.formatKm(radius.toDouble())} км" }
                            onStart(finalName, radius.toDouble())
                        },
                        modifier = Modifier.weight(1f),
                        enabled = canDownload && errors.isEmpty(),
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Обновление — по Wi-Fi, кнопка «Обновить по Wi-Fi» у загруженного участка. Удаление освобождает карты участка.",
                    color = AssistColors.TextMuted,
                    fontSize = 10.sp,
                    lineHeight = 14.sp,
                )
            }
        }
    }
}

@Composable
private fun DeleteRegionDialog(
    record: OfflineRegionRecord,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = AssistColors.Panel,
            border = BorderStroke(1.dp, AssistColors.BorderBright.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp)) {
                SectionLabel("УДАЛИТЬ УЧАСТОК?")
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "«${record.name}» — локальные карты участка будут удалены из приватного хранилища приложения. " +
                        "Кэш DEM остаётся доступен для сборки слоя из кэша.",
                    color = AssistColors.TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                )
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionButton(text = "ОТМЕНА", onClick = onDismiss, modifier = Modifier.weight(1f), selected = false)
                    ActionButton(text = "УДАЛИТЬ", onClick = onConfirm, modifier = Modifier.weight(1f), danger = true)
                }
            }
        }
    }
}
