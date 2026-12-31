package ru.kartaopasnosti.ui.statistics

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import ru.kartaopasnosti.data.model.DangerType
import ru.kartaopasnosti.data.model.BORDER_ZONE_KEYS
import ru.kartaopasnosti.data.model.EarlySignal
import ru.kartaopasnosti.data.model.earlySignalStats
import ru.kartaopasnosti.ui.map.CityHotPoints
import ru.kartaopasnosti.ui.map.FederalRoads
import ru.kartaopasnosti.ui.map.MapFocusTarget
import ru.kartaopasnosti.ui.map.RoadRoute
import ru.kartaopasnosti.ui.map.WorldMap
import ru.kartaopasnosti.ui.map.focusTargetForPlace
import ru.kartaopasnosti.ui.theme.DangerColors
import ru.kartaopasnosti.ui.components.ScrollableBody
import ru.kartaopasnosti.ui.monitoring.formatLocalTime

private enum class StatisticsLevel { OVERVIEW, TYPES, REGIONS, REGION }

private enum class StatisticsTab(val title: String) {
    ALL("Все"),
    SELECTED("Выбранные регионы"),
    ROUTE("Трасса"),
    DISTANCE("Удалённость"),
}

@Composable
fun StatisticsScreen(
    onBack: () -> Unit,
    onShowRegionOnMap: (String) -> Unit,
    earlySignals: List<EarlySignal> = emptyList(),
    selectedRegionCodes: List<String> = emptyList(),
    selectedRouteRefs: List<String> = emptyList(),
    roads: FederalRoads? = null,
    cities: CityHotPoints? = null,
    world: WorldMap? = null,
    refreshKey: Long = 0L,
    onFocusTarget: (MapFocusTarget) -> Unit = {},
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val now = remember { System.currentTimeMillis() }
    val journal = remember { StatisticsJournal(context) }
    val regionCenters = remember(context) {
        runCatching { RegionCentersAssetLoader.load(context.applicationContext.assets) }.getOrNull()
    }
    // Журнал статистики не зависит от истории ленты: её очистка не меняет счётчики.
    val records = remember(refreshKey) { journal.read(now) }
    // Д-20: агрегаты по регионам считаются один раз на снимок журнала, а не при каждом раскрытии.
    val regionCounts24 = remember(records, now) { StatisticsAggregator.regionAlertCounts(records, now, 24) }
    val regionCounts48 = remember(records, now) { StatisticsAggregator.regionAlertCounts(records, now, 48) }
    var period by remember { mutableIntStateOf(24) }
    var level by remember { mutableStateOf(StatisticsLevel.OVERVIEW) }
    var selectedType by remember { mutableStateOf<DangerType?>(null) }
    var selectedRegion by remember { mutableStateOf<String?>(null) }
    var expandedZone by remember { mutableStateOf<String?>(null) }
    var showRouteRegions by remember { mutableStateOf(false) }
    val selectedRoutes = remember(roads, selectedRouteRefs) {
        selectedRouteRefs.mapNotNull { roads?.find(it) }
    }
    val selectedRoute = selectedRoutes.firstOrNull()
    val visibleTabs = buildList {
        add(StatisticsTab.ALL)
        add(StatisticsTab.SELECTED)
        if (selectedRoute != null) add(StatisticsTab.ROUTE)
        add(StatisticsTab.DISTANCE)
    }
    var tab by remember { mutableStateOf(StatisticsTab.ALL) }
    var showExportDialog by remember { mutableStateOf(false) }
    val exportDirectory = remember(context) { statisticsExportDirectory(context) }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        cleanupStatisticsExportDirectory(exportDirectory)
    }
    DisposableEffect(context) {
        onDispose { cleanupStatisticsExportDirectory(exportDirectory) }
    }
    LaunchedEffect(selectedRouteRefs) {
        if (selectedRoute == null && tab == StatisticsTab.ROUTE) tab = StatisticsTab.ALL
    }
    val overview = remember(records, period) { StatisticsAggregator.overview(records, now, period) }
    val regionsAll = remember(records, period) { StatisticsAggregator.regions(records, now, period) }
    val regions = remember(regionsAll, selectedType) {
        selectedType?.let { t -> regionsAll.filter { it.byType[t].orZero() > 0 } } ?: regionsAll
    }
    val focusPlace: (String?, String) -> Unit = { place, regionCode ->
        if (cities != null && world != null) {
            focusTargetForPlace(place, regionCode, cities, world)?.let(onFocusTarget)
        }
    }
    val exportInput = StatisticsExportInput(
        now = now,
        records = records,
        earlySignals = earlySignals,
        periodHours = period,
        activeTabTitle = tab.title,
        selectedRegionCodes = selectedRegionCodes,
        selectedRoute = selectedRoute,
        cities = cities,
        regionCenters = regionCenters,
    )
    fun launchExport(includeSummary: Boolean, includeJournal: Boolean) {
        runCatching {
            val files = writeStatisticsExportFiles(context, now, exportInput, includeSummary, includeJournal)
            val send = statisticsExportIntent(context, files)
            exportLauncher.launch(Intent.createChooser(send, "Выгрузить статистику"))
        }.onFailure { cleanupStatisticsExportDirectory(exportDirectory) }
    }
    BackHandler(enabled = level != StatisticsLevel.OVERVIEW || tab != StatisticsTab.ALL) {
        if (level != StatisticsLevel.OVERVIEW) {
            level = when (level) {
                StatisticsLevel.REGION -> StatisticsLevel.REGIONS
                else -> StatisticsLevel.OVERVIEW
            }
        } else {
            tab = StatisticsTab.ALL
        }
    }
    ScrollableBody(
        modifier = Modifier.fillMaxSize().background(DangerColors.Night)
            .statusBarsPadding().navigationBarsPadding().padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "← Назад",
                color = DangerColors.DangerBright,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable {
                    when {
                        tab != StatisticsTab.ALL -> tab = StatisticsTab.ALL
                        level == StatisticsLevel.OVERVIEW -> onBack()
                        level == StatisticsLevel.REGION -> level = StatisticsLevel.REGIONS
                        else -> level = StatisticsLevel.OVERVIEW
                    }
                }.padding(8.dp),
            )
            Text("Статистика", color = DangerColors.TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
        Row(
            modifier = Modifier.padding(vertical = 8.dp).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            visibleTabs.forEach { item ->
                val active = item == tab
                Text(
                    text = item.title,
                    color = if (active) DangerColors.Accent else DangerColors.TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (active) DangerColors.Accent.copy(alpha = 0.16f) else DangerColors.Panel)
                        .border(1.dp, if (active) DangerColors.Accent.copy(alpha = 0.5f) else DangerColors.Border, RoundedCornerShape(10.dp))
                        .clickable { tab = item }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                )
            }
        }
        when (tab) {
            StatisticsTab.ALL -> when (level) {
                StatisticsLevel.OVERVIEW -> {
                    PeriodSelector(period) { period = it }
                    Info("Сработок: ${overview.alerts}")
                    Info("Отбоев: ${overview.clears}")
                    Info("Пиковый час: ${overview.peakHour?.let { "%02d:00–%02d:59".format(it, it) + " " + formatLocalTime(now, pattern = "z") } ?: "—"}")
                    Info("Территорий-участников: ${overview.territories}")
                    Info("Отработано конвейером ${overview.processed} из ${overview.accepted} — за текущую сессию")
                    val early24 = remember(earlySignals, now) { earlySignalStats(earlySignals, 24, now) }
                    val early48 = remember(earlySignals, now) { earlySignalStats(earlySignals, 48, now) }
                    fun pct(share: Double): String = String.format(java.util.Locale.ROOT, "%.1f", share * 100.0).replace('.', ',') + "%"
                    Spacer(Modifier.height(10.dp))
                    Info("РАННИЙ СЛОЙ · КАЧЕСТВО ПУЛА")
                    Info("24 ч: сигналов ${early24.total}; подтверждено офиц. ${early24.confirmedOfficial} (${pct(early24.shareConfirmed)}); истекло без подтв. ${early24.expiredUnconfirmed} (${pct(early24.shareExpiredUnconfirmed)})")
                    Info("48 ч: сигналов ${early48.total}; подтверждено офиц. ${early48.confirmedOfficial} (${pct(early48.shareConfirmed)}); истекло без подтв. ${early48.expiredUnconfirmed} (${pct(early48.shareExpiredUnconfirmed)})")
                    Info("Ещё в наблюдении: ${early24.active + early24.expiredDisplay}; уверенных: ${early24.confident}; снято отбоем: ${early24.clearedBySource}")
                    Spacer(Modifier.height(12.dp))
                    MenuRow("Опасности: БПЛА ${overview.byType[DangerType.DRONE]}, ракетная ${overview.byType[DangerType.MISSILE]}, воздушная ${overview.byType[DangerType.AIR]}") {
                        selectedType = null; level = StatisticsLevel.TYPES
                    }
                    MenuRow("Регионы (${overview.territories})") { level = StatisticsLevel.REGIONS }
                }
                StatisticsLevel.TYPES -> {
                    Info("Опасности за $period ч")
                    DangerType.entries.forEach { t ->
                        MenuRow("${t.displayTitle}: ${overview.byType[t].orZero()}") {
                            selectedType = t; level = StatisticsLevel.REGIONS
                        }
                    }
                }
                StatisticsLevel.REGIONS -> {
                    Info(if (selectedType == null) "Регионы за $period ч" else "${selectedType!!.displayTitle}: регионы")
                    regions.forEach { row ->
                        MenuRow("${formatRegionDistance(row.regionCode, regionCenters)} — ${row.total}") {
                            selectedRegion = row.regionCode; level = StatisticsLevel.REGION
                        }
                    }
                }
                StatisticsLevel.REGION -> {
                    val code = selectedRegion
                    val row = regionsAll.firstOrNull { it.regionCode == code }
                    if (row != null) {
                        Info("Регион $code за $period ч")
                        Info(formatRegionDistance(row.regionCode, regionCenters))
                        DangerType.entries.forEach { t -> Info("${t.displayTitle}: ${row.byType[t].orZero()}") }
                        Info("Первая сработка: ${format(row.firstAt)}")
                        Info("Последняя сработка: ${format(row.lastAt)}")
                        Button(onClick = { onShowRegionOnMap(row.regionCode) }, Modifier.padding(top = 12.dp)) {
                            Text("Показать на карте")
                        }
                    }
                }
            }

            StatisticsTab.SELECTED -> {
                PeriodSelector(period) { period = it }
                val count24 = remember(records, selectedRegionCodes, now) {
                    StatisticsAggregator.selectedRegionsAlerts(records, now, 24, selectedRegionCodes).size
                }
                val count48 = remember(records, selectedRegionCodes, now) {
                    StatisticsAggregator.selectedRegionsAlerts(records, now, 48, selectedRegionCodes).size
                }
                val top = remember(records, selectedRegionCodes, period) {
                    StatisticsAggregator.topSettlements(records, now, period, selectedRegionCodes)
                }
                Info(if (selectedRegionCodes.isEmpty()) "Фильтр не активен: показаны все регионы" else "Выбрано регионов: ${selectedRegionCodes.size}")
                if (selectedRegionCodes.isNotEmpty()) {
                    Info("Выбранные регионы: " + selectedRegionCodes.joinToString("; ") { formatRegionDistance(it, regionCenters) })
                }
                Info("Событий 24 ч: $count24 · 48 ч: $count48")
                Info("Топ-5 населённых пунктов за $period ч")
                if (top.isEmpty()) {
                    Info("Нет событий с населёнными пунктами")
                } else {
                    top.forEach { row ->
                        MenuRow("${row.label} — ${row.total}${distanceSuffix(row.borderDistanceKm, row.borderZone)}") {
                            focusPlace(row.place, row.regionCode)
                        }
                    }
                }
            }

            StatisticsTab.ROUTE -> {
                val route = selectedRoute
                if (route == null) {
                    Info("Трасса не выбрана")
                } else {
                    if (selectedRoutes.size > 1) {
                        Info("Выбрано трасс: ${selectedRoutes.size} — статистика по первой (${selectedRoutes.first().ref})")
                    }
                    PeriodSelector(period) { period = it }
                    val count24 = remember(records, route, cities, now) {
                        StatisticsAggregator.routeAlerts(records, now, 24, route, cities).size
                    }
                    val count48 = remember(records, route, cities, now) {
                        StatisticsAggregator.routeAlerts(records, now, 48, route, cities).size
                    }
                    val rows = remember(records, route, cities, period) {
                        StatisticsAggregator.routeRows(records, now, period, route, cities)
                    }
                    Info("Трасса ${route.title}")
                    Info("Событий в буфере 50 км 24 ч: $count24 · 48 ч: $count48")
                    MenuRow(if (showRouteRegions) "По регионам ▾" else "По регионам ▸") {
                        showRouteRegions = !showRouteRegions
                    }
                    if (showRouteRegions) {
                        val r24 = remember(records, route, cities, now) {
                            StatisticsAggregator.routeRegionCounts(records, now, 24, route, cities)
                        }
                        val r48 = remember(records, route, cities, now) {
                            StatisticsAggregator.routeRegionCounts(records, now, 48, route, cities)
                        }
                        val codes = (r24.keys + r48.keys).distinct()
                            .sortedWith(compareByDescending<String> { r48[it] ?: 0 }.thenBy { regionDisplayName(it) })
                        if (codes.isEmpty()) Info("Нет регионов в буфере трассы")
                        codes.forEach { code ->
                            MenuRow("${formatRegionDistance(code, regionCenters)} — 24 ч: ${r24[code] ?: 0} · 48 ч: ${r48[code] ?: 0}") {
                                onShowRegionOnMap(code)
                            }
                        }
                    }
                    if (rows.isEmpty()) {
                        Info("Нет событий на трассе за $period ч")
                    } else {
                        rows.forEach { row ->
                            MenuRow("${row.label} — ${row.total}${distanceSuffix(row.borderDistanceKm, row.borderZone)}") {
                                focusPlace(row.place, row.regionCode)
                            }
                        }
                    }
                }
            }

            StatisticsTab.DISTANCE -> {
                PeriodSelector(period) { period = it }
                val available = remember(records) { StatisticsAggregator.borderZoneDataAvailable(records) }
                val counts24 = remember(records) { StatisticsAggregator.borderZoneCounts(records, now, 24) }
                val counts48 = remember(records) { StatisticsAggregator.borderZoneCounts(records, now, 48) }
                Info("События по удалённости от границы с Украиной")
                Text(
                    "Расстояния считаются от границы с Украиной",
                    color = DangerColors.TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
                BORDER_ZONE_KEYS.forEach { zone ->
                    val c24 = counts24.getValue(zone)
                    val c48 = counts48.getValue(zone)
                    val text = if (!available) {
                        "${borderZoneDisplayTitle(zone)} — 24 ч: — · 48 ч: —"
                    } else {
                        "${borderZoneDisplayTitle(zone)} — 24 ч: $c24 · 48 ч: $c48"
                    }
                    MenuRow("$text${if (expandedZone == zone) " ▾" else " ▸"}") {
                        expandedZone = if (expandedZone == zone) null else zone
                    }
                    if (expandedZone == zone) {
                        if (!available) {
                            Info("Нет данных о удалённости в старом журнале")
                        } else {
                            val zoneCenters = regionCenters?.inZone(zone).orEmpty()
                                .sortedBy { regionDisplayName(it.code) }
                            if (zoneCenters.isEmpty()) {
                                Info("Нет регионов в этой зоне")
                            } else {
                                zoneCenters.forEach { center ->
                                    MenuRow(
                                        "${formatRegionDistance(center.code, regionCenters)} — 24 ч: ${regionCounts24[center.code] ?: 0} · 48 ч: ${regionCounts48[center.code] ?: 0}",
                                    ) { onShowRegionOnMap(center.code) }
                                }
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = { showExportDialog = true },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("ВЫГРУЗИТЬ СТАТИСТИКУ")
        }
        if (showExportDialog) {
            AlertDialog(
                onDismissRequest = { showExportDialog = false },
                containerColor = DangerColors.Panel,
                title = { Text("Выгрузить статистику", color = DangerColors.TextPrimary, fontWeight = FontWeight.Bold) },
                text = {
                    Column {
                        listOf(
                            Triple("Сводка (TXT)", true, false),
                            Triple("Журнал (CSV)", false, true),
                            Triple("Оба файла", true, true),
                        ).forEach { (label, summary, journal) ->
                            TextButton(
                                onClick = {
                                    showExportDialog = false
                                    launchExport(summary, journal)
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(label, color = DangerColors.Accent, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                },
                confirmButton = {},
                dismissButton = {
                    TextButton(onClick = { showExportDialog = false }) {
                        Text("Отмена", color = DangerColors.TextSecondary)
                    }
                },
            )
        }
    }
}

@Composable
private fun PeriodSelector(period: Int, onPeriod: (Int) -> Unit) {
    Row(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(24, 48).forEach { h ->
            Button(onClick = { onPeriod(h) }) { Text(if (h == period) "● ${h} ч" else "$h ч") }
        }
    }
}

private fun Int?.orZero(): Int = this ?: 0

@Composable
private fun Info(text: String) {
    Text(text, color = DangerColors.TextPrimary, fontSize = 15.sp, lineHeight = 22.sp, modifier = Modifier.padding(vertical = 4.dp))
}

@Composable
private fun MenuRow(text: String, onClick: () -> Unit) {
    Text(
        text = text,
        color = DangerColors.TextPrimary,
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp).clickable(onClick = onClick)
            .background(DangerColors.Panel, RoundedCornerShape(12.dp)).padding(12.dp),
    )
}

private fun format(at: Long?): String =
    formatLocalTime(at, pattern = "dd.MM HH:mm z")
