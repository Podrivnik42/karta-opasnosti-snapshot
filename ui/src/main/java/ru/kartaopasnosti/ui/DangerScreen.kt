package ru.kartaopasnosti.ui

import android.Manifest
import android.content.res.Configuration
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.kartaopasnosti.data.model.DataSourceMode
import ru.kartaopasnosti.data.model.DangerEvent
import ru.kartaopasnosti.data.model.EarlySignalStatus
import ru.kartaopasnosti.data.model.earlyOfficialLinkDelay
import ru.kartaopasnosti.data.model.earlyVisibleNotifications
import ru.kartaopasnosti.data.model.earlyYellowRegionCodes as computeEarlyYellowRegions
import ru.kartaopasnosti.data.model.earlyConfirmedRegionCodes
import ru.kartaopasnosti.data.model.confirmedEarlySignals
import ru.kartaopasnosti.data.model.newestConfirmedEarlySignal
import ru.kartaopasnosti.ui.autozoom.alarmAutoZoomPose
import ru.kartaopasnosti.ui.components.DangerControlColumn
import ru.kartaopasnosti.ui.components.AlertBannerHost
import ru.kartaopasnosti.ui.components.MapTopRightControls
import ru.kartaopasnosti.ui.components.EventFeedPanel
import ru.kartaopasnosti.ui.components.feedPanelMaxHeightDp
import ru.kartaopasnosti.ui.components.RoutePickerDialog
import ru.kartaopasnosti.ui.components.RefreshStatusPlaque
import ru.kartaopasnosti.ui.map.DangerMapCanvas
import ru.kartaopasnosti.ui.map.CameraPose
import ru.kartaopasnosti.ui.map.FederalRoads
import ru.kartaopasnosti.ui.map.FederalRoadsAssetLoader
import ru.kartaopasnosti.ui.map.CityHotPoint
import ru.kartaopasnosti.ui.map.CityHotPoints
import ru.kartaopasnosti.ui.map.CityHotPointsLoader
import ru.kartaopasnosti.ui.map.CityDirectory
import ru.kartaopasnosti.ui.map.CityDirectoryAssetLoader
import ru.kartaopasnosti.ui.map.focusTargetForEvent
import ru.kartaopasnosti.ui.map.focusTargetForEarlySignal
import ru.kartaopasnosti.ui.map.focusTargetForRouteAlertTarget
import ru.kartaopasnosti.ui.map.poseForFocus
import ru.kartaopasnosti.ui.map.AlbersRussia
import ru.kartaopasnosti.ui.map.citySearchZoomForTier
import ru.kartaopasnosti.ui.map.CityBoundaries
import ru.kartaopasnosti.ui.map.CityBoundaryAssetLoader
import ru.kartaopasnosti.ui.map.UkraineBorder
import ru.kartaopasnosti.ui.map.UkraineBorderAssetLoader
import ru.kartaopasnosti.ui.map.CityCardOverlay
import ru.kartaopasnosti.ui.map.CityTapTarget
import ru.kartaopasnosti.ui.map.buildCityCard
import ru.kartaopasnosti.ui.map.Rivers
import ru.kartaopasnosti.ui.map.RiversAssetLoader
import ru.kartaopasnosti.ui.map.RiverCardOverlay
import ru.kartaopasnosti.ui.map.buildRiverCard
import ru.kartaopasnosti.ui.map.RegionCardOverlay
import ru.kartaopasnosti.ui.map.buildRegionCardData
import ru.kartaopasnosti.ui.map.buildRegionBorderContext
import ru.kartaopasnosti.ui.map.MapFocusTarget
import ru.kartaopasnosti.ui.statistics.StatisticsScreen
import ru.kartaopasnosti.ui.tz5.Tz5HomeChips
import ru.kartaopasnosti.ui.tz5.Tz5HomeChipsColumn
import ru.kartaopasnosti.ui.tz5.Tz5Lexicon
import ru.kartaopasnosti.ui.tz5.Tz5Repository
import ru.kartaopasnosti.ui.tz5.Tz5StrikesScreen
import ru.kartaopasnosti.ui.tz5.Tz5ThreatsScreen
import ru.kartaopasnosti.ui.chips.ChipDemoFixture
import ru.kartaopasnosti.ui.chips.ChipExports
import ru.kartaopasnosti.ui.chips.ChipRefreshUi
import ru.kartaopasnosti.ui.chips.ChipSnapshotData
import ru.kartaopasnosti.ui.chips.RHB_CHIP_VISIBLE_WHEN_EMPTY
import ru.kartaopasnosti.ui.chips.RadiationBackground
import ru.kartaopasnosti.ui.chips.RadiationLoadOutcome
import ru.kartaopasnosti.ui.chips.RadiationRepository
import ru.kartaopasnosti.ui.chips.RhbScreen
import ru.kartaopasnosti.ui.chips.TimeScreen
import ru.kartaopasnosti.ui.chips.WeatherLoadOutcome
import ru.kartaopasnosti.ui.chips.WeatherRepository
import ru.kartaopasnosti.ui.chips.WeatherScreen
import ru.kartaopasnosti.ui.chips.WeatherUiState
import ru.kartaopasnosti.ui.chips.WEATHER_REFRESH_MILLIS
import ru.kartaopasnosti.ui.chips.weatherCitiesForRegion
import ru.kartaopasnosti.data.model.RegionCatalog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import ru.kartaopasnosti.ui.map.MapCameraState
import ru.kartaopasnosti.ui.map.MapIdleReturnPolicy
import ru.kartaopasnosti.ui.map.RegionAssetLoader
import ru.kartaopasnosti.ui.map.ScreenRect
import ru.kartaopasnosti.ui.map.WorldMap
import ru.kartaopasnosti.ui.map.LabelRect
import ru.kartaopasnosti.ui.settings.SettingsSheet
import ru.kartaopasnosti.ui.theme.DangerColors
import ru.kartaopasnosti.ui.theme.DangerTheme
import ru.kartaopasnosti.ui.roads.RouteThreatPolicy
import ru.kartaopasnosti.ui.roads.RouteThreatMatch
import ru.kartaopasnosti.ui.roads.newestRouteAlertTarget
import ru.kartaopasnosti.ui.roads.toggleSelectedRouteRef
import ru.kartaopasnosti.ui.monitoring.MonitoringService
import ru.kartaopasnosti.ui.alerts.PipelineConstants

private sealed interface MapLoadState {
    data object Loading : MapLoadState
    data class Ready(
        val world: WorldMap,
        val cities: CityHotPoints,
        val roads: FederalRoads? = null,
        val settlements: CityDirectory? = null,
        val boundaries: CityBoundaries? = null,
        val rivers: Rivers? = null,
    ) : MapLoadState
    data class Error(val message: String) : MapLoadState
}

private data class CameraLayout(
    val width: Float,
    val height: Float,
    val overviewRect: ScreenRect,
    val zoomRect: ScreenRect,
)

/** Подключает ViewModel к экрану и подписывается на состояние с учётом жизненного цикла. */
@Composable
fun DangerRoute(viewModel: DangerViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var permissionCheckedAfterRequest by remember { mutableStateOf(false) }
    var permissionEpoch by remember { mutableStateOf(0) }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (!granted) {
            // Отказ не блокирует мониторинг: предупреждаем, но сервис запускаем по требованию v0.9.2.
            Toast.makeText(
                context.applicationContext,
                "Уведомления запрещены. Сервис мониторинга будет запущен, но постоянное уведомление может быть не видно в шторке.",
                Toast.LENGTH_LONG,
            ).show()
        }
        permissionCheckedAfterRequest = true
        permissionEpoch++
    }

    // v0.9.2: при включении тоггла сначала запрашиваем POST_NOTIFICATIONS (если не выдан),
    // и только после ответа диалога запускаем сервис. При отказе — предупреждение, но запуск.
    LaunchedEffect(state.backgroundMonitoringEnabled, permissionEpoch) {
        val appContext = context.applicationContext
        val intent = Intent(appContext, MonitoringService::class.java)
            .putExtra(MonitoringService.EXTRA_USER_START, true)
        if (!state.backgroundMonitoringEnabled) {
            permissionCheckedAfterRequest = false
            runCatching { appContext.stopService(intent) }
            return@LaunchedEffect
        }
        val needsNotificationPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            appContext.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        if (needsNotificationPermission && !permissionCheckedAfterRequest) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            return@LaunchedEffect
        }
        try {
            // Явный foreground-запуск; onStartCommand немедленно вызывает startForeground.
            ContextCompat.startForegroundService(appContext, intent)
        } catch (error: Throwable) {
            // Никаких молчаливых смертей: причина попадёт в «Состояние мониторинга».
            viewModel.reportServiceStartFailure(error)
        }
    }

    DangerScreen(
        state = state,
        onSettingsSourceModeChange = viewModel::setSourceMode,
        onSettingsRemoteUrlChange = viewModel::setRemoteUrl,
        onSettingsPollIntervalChange = viewModel::setPollIntervalSeconds,
        onSettingsAutoZoomChange = viewModel::setAutoZoomEnabled,
        onUserCameraAction = viewModel::cancelAutoZoom,
        onSoundToggle = viewModel::toggleSound,
        onSelectedRegionChange = viewModel::setSelectedRegionCode,
        onSelectedRegionsChange = viewModel::setSelectedRegionCodes,
        onSelectedRoutesChange = viewModel::setSelectedRouteRefs,
        onBackgroundMonitoringChange = { enabled ->
            viewModel.setBackgroundMonitoringEnabled(enabled)
        },
        onTtsEnabledChange = viewModel::setTtsEnabled,
        onEarlySignalsEnabledChange = viewModel::setEarlySignalsEnabled,
        onEarlySoundEnabledChange = viewModel::setEarlySoundEnabled,
        onRoadsLayerChange = viewModel::setRoadsLayerEnabled,
        onRiversLayerChange = viewModel::setRiversLayerEnabled,
        onSettingsOpened = viewModel::refreshSupportConfig,
        onRefreshMap = viewModel::refreshMapNow,
        onFeedPanelLog = viewModel::logFeedPanelDiagnostic,
        onClearHistory = viewModel::clearEventHistory,
        onRefreshChips = viewModel::refreshChipsFromSnapshot,
    )
}

/**
 * Полноэкранный экран карты опасности: офлайн-карта России, плашка тревоги,
 * лента событий, статус источника, ручное управление камерой и настройки.
 */
@Composable
fun DangerScreen(
    state: DangerScreenState,
    onSettingsSourceModeChange: (DataSourceMode) -> Unit,
    onSettingsRemoteUrlChange: (String) -> Unit,
    onSettingsPollIntervalChange: (Int) -> Unit,
    onSettingsAutoZoomChange: (Boolean) -> Unit,
    onUserCameraAction: () -> Unit,
    onSoundToggle: () -> Unit,
    onSelectedRegionChange: (String?) -> Unit,
    onSelectedRegionsChange: (List<String>) -> Unit = { onSelectedRegionChange(it.firstOrNull()) },
    onSelectedRoutesChange: (List<String>) -> Unit = {},
    onBackgroundMonitoringChange: (Boolean) -> Unit,
    onTtsEnabledChange: (Boolean) -> Unit,
    onEarlySignalsEnabledChange: (Boolean) -> Unit = {},
    onEarlySoundEnabledChange: (Boolean) -> Unit = {},
    onRoadsLayerChange: (Boolean) -> Unit = {},
    onRiversLayerChange: (Boolean) -> Unit = {},
    onSettingsOpened: () -> Unit,
    onRefreshMap: () -> Unit,
    onFeedPanelLog: (String) -> Unit,
    onClearHistory: () -> Unit = {},
    onRefreshChips: () -> Unit = {},
) {
    val context = LocalContext.current
    val assets = context.applicationContext.assets
    val mapState by produceState<MapLoadState>(initialValue = MapLoadState.Loading, key1 = assets) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                MapLoadState.Ready(
                    world = RegionAssetLoader.load(assets),
                    cities = CityHotPointsLoader.load(assets),
                    roads = runCatching { FederalRoadsAssetLoader.load(assets) }.getOrNull(),
                    settlements = runCatching { CityDirectoryAssetLoader.load(assets) }.getOrNull(),
                    boundaries = runCatching { CityBoundaryAssetLoader.load(assets) }.getOrNull(),
                    rivers = runCatching { RiversAssetLoader.load(assets) }.getOrNull(),
                )
            }
                .getOrElse { error ->
                    MapLoadState.Error(error.message ?: "Неизвестная ошибка чтения regions.json")
                }
        }
    }

    DangerTheme {
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showStatistics by rememberSaveable { mutableStateOf(false) }
    // ТЗ-5: два независимых полноэкранных контекста. Снимок читается из ресурса
    // только при первом открытии чипа; в idle сетевых запросов нет вообще.
    var tz5Detail by rememberSaveable { mutableStateOf<String?>(null) }
    val tz5Lexicon = remember { runCatching { Tz5Lexicon.load() }.getOrNull() }
    val tz5Data = remember(tz5Detail != null) {
        if (tz5Detail != null) runCatching { Tz5Repository.loadBundled() }.getOrNull() else null
    }
    // ТЗ-6: чипы МЕТЕОДАННЫЕ и РХБ + процессы (срезы 06:00/18:00, значок обновления, выгрузка).
    val isDemoSource = state.settings.sourceMode == DataSourceMode.DEMO
    val chipRegionCode = state.selectedRegionCode ?: state.settings.myRegionCode ?: "RU-NVS"
    val chipRegionName = remember(chipRegionCode) { RegionCatalog.find(chipRegionCode)?.name ?: chipRegionCode }
    val chipDemo = remember { runCatching { ChipDemoFixture.load() }.getOrDefault(ChipSnapshotData()) }
    val chipSnapshot: ChipSnapshotData = if (isDemoSource) chipDemo else state.chips
    var chipNow by remember { mutableStateOf(System.currentTimeMillis()) }
    val chipSlice = remember(chipSnapshot, chipRegionCode, chipNow) { chipSnapshot.sliceFor(chipRegionCode, chipNow) }
    val weatherRepo = remember { WeatherRepository() }
    var weatherUi by remember { mutableStateOf(WeatherUiState()) }
    var weatherCityId by rememberSaveable(chipRegionCode) { mutableStateOf<String?>(null) }
    val radiationRepo = remember { RadiationRepository() }
    var radiationUi by remember { mutableStateOf<RadiationBackground?>(null) }
    var radiationLoading by remember { mutableStateOf(false) }
    var radiationError by remember { mutableStateOf<String?>(null) }
    var rhbCityId by rememberSaveable(chipRegionCode) { mutableStateOf<String?>(null) }
    var chipRefresh by remember { mutableStateOf(ChipRefreshUi()) }
    val chipScope = rememberCoroutineScope()
    // Список городов региона считается только при открытом метео-чипе и вне главного потока.
    val weatherCitiesState = produceState(
        initialValue = emptyList<ru.kartaopasnosti.ui.chips.WeatherCity>(),
        mapState,
        chipRegionCode,
        tz5Detail,
    ) {
        val ready = mapState as? MapLoadState.Ready
        if ((tz5Detail == "weather" || tz5Detail == "rhb") && ready != null) {
            value = withContext(Dispatchers.Default) {
                val dir = ready.settlements
                if (dir != null) weatherCitiesForRegion(dir.cities, chipRegionCode, ready.world) else emptyList()
            }
        }
    }
    val weatherCities = weatherCitiesState.value
    val chipTz5Data = remember(tz5Data, chipSnapshot.rawTz5, tz5Lexicon, isDemoSource) {
        if (isDemoSource) {
            tz5Data
        } else {
            val fromSnapshot = chipSnapshot.rawTz5?.let { raw ->
                tz5Lexicon?.let { lex -> runCatching { Tz5Repository.parse(raw, lex) }.getOrNull() }
            }
            fromSnapshot ?: tz5Data
        }
    }
    val onSnapshotChipRefresh: () -> Unit = {
        if (!chipRefresh.refreshing) {
            chipRefresh = ChipRefreshUi(refreshing = true, updatedAtMillis = chipRefresh.updatedAtMillis)
            chipScope.launch {
                delay(200L)
                onRefreshChips()
                chipRefresh = ChipRefreshUi(refreshing = false, updatedAtMillis = System.currentTimeMillis())
            }
        }
    }
    val onWeatherRefresh: () -> Unit = {
        if (!weatherUi.loading) {
            chipScope.launch {
                weatherUi = weatherUi.copy(loading = true, error = null)
                weatherUi = when (val outcome = weatherRepo.load(chipRegionCode, weatherCities, allowNetwork = true)) {
                    is WeatherLoadOutcome.Fresh -> weatherUi.copy(
                        loading = false, cache = outcome.cache, error = null,
                        updatedAtMillis = outcome.cache.fetchedAtMillis,
                    )
                    is WeatherLoadOutcome.Cached -> weatherUi.copy(
                        loading = false, cache = outcome.cache, error = outcome.error,
                        updatedAtMillis = outcome.cache.fetchedAtMillis,
                    )
                    is WeatherLoadOutcome.Failed -> weatherUi.copy(loading = false, error = outcome.error)
                }
                chipNow = System.currentTimeMillis()
            }
        }
    }
    val weatherLifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(tz5Detail, chipRegionCode, weatherCities.size) {
        if (tz5Detail != "weather") return@LaunchedEffect
        weatherLifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                val now = System.currentTimeMillis()
                chipNow = now
                val cached = weatherRepo.cached(chipRegionCode)
                if (cached == null || now - cached.fetchedAtMillis >= WEATHER_REFRESH_MILLIS) {
                    weatherUi = weatherUi.copy(loading = true, error = null)
                    weatherUi = when (val outcome = weatherRepo.load(chipRegionCode, weatherCities, allowNetwork = true)) {
                        is WeatherLoadOutcome.Fresh -> weatherUi.copy(
                            loading = false, cache = outcome.cache, error = null,
                            updatedAtMillis = outcome.cache.fetchedAtMillis,
                        )
                        is WeatherLoadOutcome.Cached -> weatherUi.copy(
                            loading = false, cache = outcome.cache, error = outcome.error,
                            updatedAtMillis = outcome.cache.fetchedAtMillis,
                        )
                        is WeatherLoadOutcome.Failed -> weatherUi.copy(loading = false, error = outcome.error)
                    }
                } else if (weatherUi.cache?.fetchedAtMillis != cached.fetchedAtMillis) {
                    weatherUi = weatherUi.copy(
                        loading = false, cache = cached, error = null,
                        updatedAtMillis = cached.fetchedAtMillis,
                    )
                }
                delay(60_000L)
            }
        }
    }
    LaunchedEffect(tz5Detail, isDemoSource) {
        if (tz5Detail != "rhb" || isDemoSource) return@LaunchedEffect
        radiationLoading = true
        radiationError = null
        when (val outcome = radiationRepo.load(allowNetwork = true)) {
            is RadiationLoadOutcome.Fresh -> {
                radiationUi = outcome.background
                radiationError = null
            }
            is RadiationLoadOutcome.Cached -> {
                radiationUi = outcome.background
                radiationError = outcome.error
            }
            is RadiationLoadOutcome.Failed -> radiationError = outcome.error
        }
        radiationLoading = false
    }
    val onRhbRefresh: () -> Unit = {
        if (!radiationLoading) {
            chipScope.launch {
                radiationLoading = true
                radiationError = null
                when (val outcome = radiationRepo.load(allowNetwork = true)) {
                    is RadiationLoadOutcome.Fresh -> {
                        radiationUi = outcome.background
                        radiationError = null
                    }
                    is RadiationLoadOutcome.Cached -> {
                        radiationUi = outcome.background
                        radiationError = outcome.error
                    }
                    is RadiationLoadOutcome.Failed -> radiationError = outcome.error
                }
                radiationLoading = false
            }
            onSnapshotChipRefresh()
        }
    }
    var routePickerRef by rememberSaveable { mutableStateOf<String?>(null) }
    // Последняя трасса, выбранная из списка: только для немедленного fit-pose рендера
    // до прихода анимации камеры. Тап по линии на карте сюда не пишет и камеру не двигает.
    var routeFocusRef by remember { mutableStateOf<String?>(null) }
    var citySearchOpen by remember { mutableStateOf(false) }
        var highlightedCityId by remember { mutableStateOf<String?>(null) }
        var highlightedCityUntil by remember { mutableStateOf(0L) }
        var cityCardTarget by remember { mutableStateOf<CityTapTarget?>(null) }
        var riverCardName by remember { mutableStateOf<String?>(null) }
        var regionCardCode by remember { mutableStateOf<String?>(null) }
        var feedCityFilter by remember { mutableStateOf<String?>(null) }
        val borderContour: UkraineBorder? = remember(assets) {
            runCatching { UkraineBorderAssetLoader.load(assets) }.getOrNull()
        }
        val openUpdatesRequest = LocalOpenUpdatesRequest.current
        LaunchedEffect(openUpdatesRequest) { if (openUpdatesRequest > 0) showSettings = true }
        var viewportSize by remember { mutableStateOf(IntSize.Zero) }
        var feedTopPx by remember { mutableIntStateOf(0) }
        var topRightSize by remember { mutableStateOf(IntSize.Zero) }
        val camera = remember { MapCameraState() }
        val scope = rememberCoroutineScope()
        // FIX-MAP-RETURN: таймер стартует после отпускания пальца; жест/анимация его паузят.
        var mapInteracting by remember { mutableStateOf(false) }
        var mapIdleSince by remember { mutableStateOf<Long?>(null) }
        var mapReturnArmed by remember { mutableStateOf(false) }
        var mapWasAnimating by remember { mutableStateOf(false) }
        val onMapTouchStart: () -> Unit = {
            mapInteracting = true
            mapIdleSince = null
            mapReturnArmed = true
        }
        val onMapTouchEnd: () -> Unit = {
            mapInteracting = false
            mapReturnArmed = true
            mapIdleSince = SystemClock.uptimeMillis()
        }
        val density = LocalDensity.current
        val configuration = LocalConfiguration.current
        val statusTop = WindowInsets.statusBars.getTop(density).toFloat()
        val navigationBottom = WindowInsets.navigationBars.getBottom(density).toFloat()
        val hasViewport = viewportSize.width > 0 && viewportSize.height > 0
        val isLandscape = if (hasViewport) {
            viewportSize.width > viewportSize.height
        } else {
            configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        }
        // Фактическая высота окна после первого layout; до него — оценка из Configuration.
        val windowHeightDp = if (hasViewport) {
            with(density) { viewportSize.height.toDp() }
        } else {
            configuration.screenHeightDp.dp
        }
        val windowWidthDp = if (hasViewport) {
            with(density) { viewportSize.width.toDp() }
        } else {
            configuration.screenWidthDp.dp
        }
        val layoutSpec = remember(viewportSize, isLandscape) {
            mainLayoutSpec(windowWidthDp.value, windowHeightDp.value, isLandscape)
        }
        val screenProfile = remember(viewportSize) {
            screenProfileFor(windowWidthDp.value, windowHeightDp.value)
        }
        val chipLayoutMode = remember(screenProfile.screenClass, isLandscape) {
            chipLayoutModeFor(screenProfile, isLandscape)
        }
        val columnWidthDp = if (topRightSize.width > 0) {
            with(density) { topRightSize.width.toDp() }
        } else 136.dp
        val topRowHeightDp = if (topRightSize.height > 0) {
            with(density) { topRightSize.height.toDp() }
        } else 30.dp
        // W7-6: в телефонной горизонтали правая строка «ОНЛАЙН»+шестерёнка
        // стартует на том же statusBars + 6 dp, что и левая карточка; колонка
        // начинается сразу под этой строкой, без прежнего 62-dp отступа.
        val columnTopPaddingDp = topRowHeightDp + 6.dp
        val columnMaxHeightDp = if (feedTopPx > 0) {
            (with(density) { feedTopPx.toDp() } - with(density) { statusTop.toDp() } -
                columnTopPaddingDp - 6.dp).coerceAtLeast(34.dp)
        } else (windowHeightDp * 0.5f).coerceAtLeast(34.dp)
        val uiExclusionRects: List<LabelRect> = remember(viewportSize, feedTopPx, density, screenProfile.chipWidthDp) {
            if (viewportSize.width <= 0 || viewportSize.height <= 0) emptyList() else buildList {
                val width = viewportSize.width.toFloat()
                val height = viewportSize.height.toFloat()
                val leftWidth = with(density) { (screenProfile.chipWidthDp.dp + 10.dp).toPx() }
                val rightWidth = with(density) { 156.dp.toPx() }
                add(LabelRect(0f, 0f, leftWidth, height))
                add(LabelRect(width - rightWidth, 0f, width, with(density) { 96.dp.toPx() }))
                if (feedTopPx > 0) add(LabelRect(0f, feedTopPx.toFloat(), width, height))
            }
        }
        // Задача 3 v0.10.44: потолок достаточен для реснички + до трёх строк, но не fullscreen.
        // Тело ленты дополнительно ограничено фактической суммой трёх строк (EventFeedPanel).
        val feedMaxPanelHeight = feedPanelMaxHeightDp(windowWidthDp.value, windowHeightDp.value).dp
        val navBottomDp = with(density) { navigationBottom.toDp() }
        val overlaysBottomPadding = if (isLandscape) {
            (feedMaxPanelHeight - navBottomDp + 8.dp).coerceAtLeast(8.dp)
        } else {
            268.dp
        }

        // Безопасные области считаются в локальных координатах карты (справа от колонки / под ней).
        val cameraLayout = remember(
            viewportSize,
            statusTop,
            navigationBottom,
            density,
            isLandscape,
            screenProfile.screenClass,
            feedTopPx,
        ) {
            // v0.10.22: fit-to-bounds по ПОЛНОЙ площади экрана (от края до края).
            // Чипы, плашка и лента — верхние слои; резервировать под них поля запрещено.
            // Прямоугольник зависит только от размеров экрана и пересчитывается при повороте.
            val width = viewportSize.width.toFloat()
            val height = viewportSize.height.toFloat()
            if (width > 0f && height > 0f) {
                val rect = overviewRectForFeed(screenProfile.screenClass, isLandscape, width, height, feedTopPx)
                CameraLayout(width = width, height = height, overviewRect = rect, zoomRect = rect)
            } else null
        }

        val world = (mapState as? MapLoadState.Ready)?.world
        val cityDirectory = (mapState as? MapLoadState.Ready)?.cities
        val roads = (mapState as? MapLoadState.Ready)?.roads
        val settlements = (mapState as? MapLoadState.Ready)?.settlements
        val boundaries = (mapState as? MapLoadState.Ready)?.boundaries
        val rivers = (mapState as? MapLoadState.Ready)?.rivers
        val selectedRoutes = state.selectedRouteRefs.mapNotNull { ref -> roads?.find(ref) }
        val focusRoute: (String?) -> Unit = { ref ->
            if (!ref.isNullOrBlank()) {
                val bounds = roads?.find(ref)?.worldBounds()
                val model = camera.model
                if (bounds != null && model != null) {
                    // A-2 v0.10.40: выбор трассы — зум до маршрута, без автовозврата.
                    onUserCameraAction()
                    mapReturnArmed = false
                    mapIdleSince = null
                    scope.launch { camera.animateTo(model.fitRegion(bounds), durationMillis = 800) }
                }
            }
        }
        val changeSelectedRoutes: (List<String>, String?) -> Unit = { refs, focusRef ->
            routeFocusRef = focusRef?.takeIf { it in refs }
            onSelectedRoutesChange(refs)
            focusRoute(focusRef)
        }
        val updateSelectedRoutesFromList: (List<String>) -> Unit = { next ->
            val added = next.firstOrNull { it !in state.selectedRouteRefs }
            changeSelectedRoutes(next, added)
        }
        // C2: тап по видимой линии — переключатель мультивыбора без зума камеры.
        val toggleRouteOnMap: (String) -> Unit = { ref ->
            routeFocusRef = null
            onSelectedRoutesChange(toggleSelectedRouteRef(state.selectedRouteRefs, ref, roads))
        }
        val earlyNotifications = remember(state.earlySignals, state.settings.earlySignalsEnabled) {
            earlyVisibleNotifications(
                signals = state.earlySignals,
                enabled = state.settings.earlySignalsEnabled,
                now = System.currentTimeMillis(),
            )
        }
        val confirmedEarly = remember(state.earlySignals) { confirmedEarlySignals(state.earlySignals) }
        val routeHitByEvent: Map<Long, RouteThreatMatch?> = remember(
            state.events, state.selectedRouteRefs, cityDirectory, roads,
        ) {
            state.events.associate { event ->
                event.id to RouteThreatPolicy.matchAny(event.place, event.regionCode, cityDirectory, selectedRoutes)
            }
        }
        val routeHitByEarly: Map<String, RouteThreatMatch?> = remember(
            earlyNotifications, state.selectedRouteRefs, cityDirectory, roads,
        ) {
            earlyNotifications.associate { signal ->
                signal.id to RouteThreatPolicy.matchAny(signal, cityDirectory, selectedRoutes)
            }
        }
        val activeRouteBattle = remember(state.active, state.selectedRouteRefs, cityDirectory, roads) {
            if (selectedRoutes.isEmpty()) emptyList()
            else state.active.filter {
                RouteThreatPolicy.matchAny(it.place, it.regionCode, cityDirectory, selectedRoutes) != null
            }
        }
        val activeRouteEarly = remember(earlyNotifications, routeHitByEarly) {
            earlyNotifications.filter { routeHitByEarly[it.id] != null }
        }
        val selectedRouteAlert = activeRouteBattle.isNotEmpty() || activeRouteEarly.isNotEmpty()
        val newestRouteAlert = remember(activeRouteBattle, activeRouteEarly, selectedRoutes) {
            newestRouteAlertTarget(activeRouteBattle, activeRouteEarly, cityDirectory, selectedRoutes)
        }
        val earlyLinkMinutes = remember(state.events, state.earlySignals) {
            val now = System.currentTimeMillis()
            state.events.associate { event ->
                event.id to earlyOfficialLinkDelay(event, state.earlySignals, now)
            }
        }
        val activeCityMarkers: List<CityHotPoint> = remember(state.active, cityDirectory) {
            if (cityDirectory == null) {
                emptyList()
            } else {
                state.active
                    .mapNotNull { danger -> cityDirectory.find(danger.place) }
                    .distinctBy { city -> city.name }
            }
        }
        val cityNameForEvent: (DangerEvent) -> String? = remember(cityDirectory) {
            { event ->
                val place = event.place
                if (place.isNullOrBlank()) null else cityDirectory?.find(place)?.name ?: place
            }
        }
        val cityCardData = cityCardTarget?.let { target ->
            buildCityCard(
                name = target.name, lat = target.lat, lon = target.lon,
                directory = settlements, world = world, roads = roads, border = borderContour,
                active = state.active, hotPoints = cityDirectory?.all ?: emptyList(),
                boundaries = boundaries,
                rivers = rivers,
                cityId = target.id,
            )
        }
        val riverCardData = riverCardName?.let { buildRiverCard(it, rivers, settlements, world) }
        val filteredFeedEvents = if (feedCityFilter == null) state.events else state.events.filter { event ->
            cityNameForEvent(event)?.equals(feedCityFilter, ignoreCase = true) == true ||
                event.place?.trim()?.equals(feedCityFilter, ignoreCase = true) == true
        }
        val filteredFeedEarly = if (feedCityFilter == null) state.earlySignals else state.earlySignals.filter { signal ->
            signal.place?.trim()?.equals(feedCityFilter, ignoreCase = true) == true ||
                cityDirectory?.find(signal.place)?.name?.equals(feedCityFilter, ignoreCase = true) == true
        }
        val bannerCityName = state.bannerEvent?.let(cityNameForEvent)
        val earlyMapNow = System.currentTimeMillis()
        val regionBorderContext = remember(regionCardCode, world, settlements, borderContour) {
            val region = regionCardCode?.let { code -> world?.region(code) }
            if (region != null && settlements != null && borderContour != null) {
                buildRegionBorderContext(
                    region, settlements, borderContour, hotPoints = cityDirectory?.all.orEmpty(),
                )
            } else null
        }
        val regionCardData = regionCardCode?.let { code ->
            world?.region(code)?.let { region ->
                buildRegionCardData(
                    code = code,
                    name = region.name,
                    events = state.events.filter { it.regionCode == code },
                    earlySignals = state.earlySignals.filter { it.regionCode == code },
                    now = earlyMapNow,
                    borderContext = regionBorderContext,
                )
            }
        }
        val earlyYellowRegionCodes = remember(
            state.earlySignals, state.settings.earlySignalsEnabled, state.active, earlyMapNow,
        ) {
            computeEarlyYellowRegions(
                signals = state.earlySignals,
                enabled = state.settings.earlySignalsEnabled,
                now = earlyMapNow,
                activeRegionCodes = state.active.map { it.regionCode }.toSet(),
            )
        }
        val activeRegionCodes = remember(state.active, state.earlySignals, state.settings.earlySignalsEnabled) {
            (state.active.map { it.regionCode } +
                earlyConfirmedRegionCodes(state.earlySignals, state.settings.earlySignalsEnabled))
                .distinct()
        }

        LaunchedEffect(world, cameraLayout) {
            if (world != null && cameraLayout != null) {
                camera.configure(
                    worldBounds = world.bounds,
                    width = cameraLayout.width,
                    height = cameraLayout.height,
                    overviewRect = cameraLayout.overviewRect,
                    zoomRect = cameraLayout.zoomRect,
                )
            }
        }

        // Автозум: цель — регион из очереди; null с returnToOverview — плавный возврат к России.
        LaunchedEffect(
            state.autoZoom.targetRegionCode,
            state.autoZoom.returnToOverview,
            state.autoZoom.targetEventId,
            camera.model,
            world,
        ) {
            val currentModel = camera.model ?: return@LaunchedEffect
            val targetCode = state.autoZoom.targetRegionCode
            if (targetCode != null && world != null) {
                val region = world.region(targetCode) ?: return@LaunchedEffect
                camera.animateTo(alarmAutoZoomPose(currentModel.fitRegion(region.bounds)), durationMillis = 1_300)
            } else if (state.autoZoom.returnToOverview) {
                camera.animateTo(currentModel.overview, durationMillis = 1_200)
            }
        }

        val zoomInAction: () -> Unit = {
            onUserCameraAction()
            camera.zoomBy(1.55f)
        }
        val zoomOutAction: () -> Unit = {
            onUserCameraAction()
            camera.zoomBy(1f / 1.55f)
        }
        val overviewAction: () -> Unit = {
            onUserCameraAction()
            val overview = camera.model?.overview
            if (overview != null) scope.launch { camera.animateTo(overview, durationMillis = 700) }
        }
        val refreshAction: () -> Unit = {
            onUserCameraAction()
            onRefreshMap()
        }
        // Единая навигационная команда для боевого и раннего тапа ленты:
        // city → focusOnPoint(10×), иначе region → fitRegion; один и тот же animateTo(800).
        // Дополнение FIX-MAP-RETURN: тап-фокус взводит автовозврат; 10с стартуют после
        // завершения этой анимации (animationInProgress → mapIdleSince в эффекте ниже).
        val focusMapTarget: (MapFocusTarget) -> Unit = { target ->
            val model = camera.model
            if (model != null && world != null) {
                onUserCameraAction()
                val pose = model.poseForFocus(target)
                mapReturnArmed = true
                mapIdleSince = SystemClock.uptimeMillis()
                scope.launch { camera.animateTo(pose, durationMillis = 800) }
            }
        }
        // A-2 v0.10.40: явный поиск/выбор города или трассы — остаёмся на цели, без автовозврата.
        val focusPoseNoReturn: (CameraPose) -> Unit = { pose ->
            onUserCameraAction()
            mapReturnArmed = false
            mapIdleSince = null
            scope.launch { camera.animateTo(pose, durationMillis = 800) }
        }
        LaunchedEffect(viewportSize) {
            // Поворот/смена размеров сбрасывает старый таймер: новый Z0 уже пересчитан камерой.
            mapInteracting = false
            mapIdleSince = null
            mapReturnArmed = false
        }
        LaunchedEffect(camera.animationInProgress) {
            if (camera.animationInProgress) {
                mapWasAnimating = true
                mapIdleSince = null
            } else if (mapWasAnimating) {
                mapWasAnimating = false
                if (mapReturnArmed && !mapInteracting) {
                    mapIdleSince = SystemClock.uptimeMillis()
                }
            }
        }
        LaunchedEffect(mapInteracting, mapIdleSince, camera.animationInProgress, camera.model) {
            if (mapInteracting || camera.animationInProgress) return@LaunchedEffect
            val since = mapIdleSince ?: return@LaunchedEffect
            val remaining = MapIdleReturnPolicy.remainingMillis(
                lastTouchEndAt = since,
                now = SystemClock.uptimeMillis(),
                interacting = false,
                animating = false,
            ) ?: return@LaunchedEffect
            if (remaining > 0L) delay(remaining)
            if (mapIdleSince == since && !mapInteracting && !camera.animationInProgress) {
                val model = camera.model ?: return@LaunchedEffect
                mapReturnArmed = false
                mapIdleSince = null
                onUserCameraAction()
                scope.launch {
                    camera.animateTo(
                        target = model.overview,
                        durationMillis = PipelineConstants.MAP_RETURN_ANIMATION_MILLIS.toInt(),
                    )
                }
            }
        }
        val controls: @Composable () -> Unit = {
            DangerControlColumn(
                sourceMode = state.settings.sourceMode,
                connection = state.connection,
                errorMessage = state.errorMessage,
                bannerEvent = state.bannerEvent,
                bannerCityName = bannerCityName,
                refreshing = state.mapRefreshing,
                onSettingsClick = {
                    onSettingsOpened()
                    showSettings = true
                },
                onZoomIn = zoomInAction,
                onZoomOut = zoomOutAction,
                onOverview = overviewAction,
                onRefresh = refreshAction,
                modifier = Modifier.width(screenProfile.chipWidthDp.dp),
                compact = screenProfile.compact,
                earlyBannerSignal = if (state.settings.earlySignalsEnabled) state.earlyBannerSignal else null,
                cityDirectory = settlements,
                mapWorld = world,
                citySearchExpanded = citySearchOpen,
                onCitySearchToggle = { citySearchOpen = !citySearchOpen },
                onCitySearchDismiss = { citySearchOpen = false },
                onCitySelected = { city, _ ->
                    highlightedCityId = city.id
                    highlightedCityUntil = SystemClock.uptimeMillis() + 45_000L
                    val target = MapFocusTarget.City(
                        point = AlbersRussia.project(city.lon, city.lat),
                        logZoom = citySearchZoomForTier(city.tier),
                    )
                    camera.model?.let { model -> focusPoseNoReturn(model.poseForFocus(target)) }
                },
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { viewportSize = it }
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            DangerColors.BackgroundTop,
                            DangerColors.BackgroundMiddle,
                            DangerColors.BackgroundBottom,
                        ),
                    ),
                ),
        ) {
            // Слой 1 (нижний): КАРТА на весь экран. Рисуется и под колонкой, и под плашкой.
            if (world != null) {
                DangerMapCanvas(
                    world = world,
                    camera = camera,
                    activeRegionCodes = activeRegionCodes,
                    selectedRegionCodes = state.selectedRegionCodes,
                    cityMarkers = activeCityMarkers,
                    onUserGesture = onUserCameraAction,
                    modifier = Modifier.fillMaxSize(),
                    earlyRegionCodes = earlyYellowRegionCodes,
                    onMapTouchStart = onMapTouchStart,
                    onMapTouchEnd = onMapTouchEnd,
                    roads = roads,
                settlements = settlements,
                cityBoundaries = boundaries,
                rivers = rivers,
                onCityTap = { cityCardTarget = it; riverCardName = null; regionCardCode = null },
                onRiverTap = { name ->
                    if (riverCardName != null || cityCardTarget != null || regionCardCode != null) {
                        riverCardName = null
                        cityCardTarget = null
                        regionCardCode = null
                    } else riverCardName = name
                },
                onRegionTap = { code -> riverCardName = null; cityCardTarget = null; regionCardCode = code },
                regionCardHighlightCode = regionCardCode,
                    uiExclusionRects = uiExclusionRects,
                    selectedRouteRefs = state.selectedRouteRefs,
                    routeFocusRef = routeFocusRef,
                    onRoadTap = { ref -> routePickerRef = ref },
                    onRoadLineTap = toggleRouteOnMap,
                    onMapEmptyTap = {
                        citySearchOpen = false
                        cityCardTarget = null
                        riverCardName = null
                        regionCardCode = null
                    },
                    roadsLayerEnabled = state.settings.roadsLayerEnabled,
                    riversLayerEnabled = state.settings.riversLayerEnabled,
                    highlightedCityId = highlightedCityId,
                    highlightedCityUntilElapsed = highlightedCityUntil,
                )
            } else {
                Box(Modifier.fillMaxSize())
            }
            // Лёгкое затемнение сверху нужно только для читаемости правого бейджа/шестерёнки.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (isLandscape) 100.dp else 130.dp)
                    .align(Alignment.TopCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0xB806111D), Color.Transparent),
                        ),
                    ),
            )
            when (val load = mapState) {
                MapLoadState.Loading -> MapLoadingIndicator(Modifier.align(Alignment.Center))
                is MapLoadState.Error -> MapLoadError(load.message, Modifier.align(Alignment.Center))
                is MapLoadState.Ready -> Unit
            }
            // Слой 2: компактная непрозрачная колонка поверх карты слева.
            controls()
            // W6/W7: планшет/широкий — прежний ряд; телефон landscape — колонка
            // справа под «ОНЛАЙН»+шестерёнкой; телефон portrait — не компонуем.
            if (chipLayoutMode == ChipLayoutMode.TOP_ROW) {
                Tz5HomeChips(
                    threatsTitle = tz5Lexicon?.title("chip_threats") ?: "УНИЧТОЖЕННЫЕ УГРОЗЫ",
                    strikesTitle = tz5Lexicon?.title("chip_strikes") ?: "УДАРЫ ПО ПРОТИВНИКУ",
                    compact = screenProfile.compact,
                    onThreatsClick = { tz5Detail = "threats" },
                    onStrikesClick = { tz5Detail = "strikes" },
                    weatherTitle = "МЕТЕОДАННЫЕ",
                    rhbTitle = "РХБ ОБСТАНОВКА",
                    onWeatherClick = { tz5Detail = "weather" },
                    onRhbClick = { tz5Detail = "rhb" },
                    onTimeClick = { tz5Detail = "time" },
                    showWeather = true,
                    showRhb = RHB_CHIP_VISIBLE_WHEN_EMPTY,
                    timeActive = tz5Detail == null,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .statusBarsPadding()
                        .padding(top = 6.dp, start = (screenProfile.chipWidthDp + 4f).dp),
                )
            } else if (chipLayoutMode == ChipLayoutMode.RIGHT_COLUMN) {
                Tz5HomeChipsColumn(
                    threatsTitle = tz5Lexicon?.title("chip_threats") ?: "УНИЧТОЖЕННЫЕ УГРОЗЫ",
                    strikesTitle = tz5Lexicon?.title("chip_strikes") ?: "УДАРЫ ПО ПРОТИВНИКУ",
                    compact = screenProfile.compact,
                    onThreatsClick = { tz5Detail = "threats" },
                    onStrikesClick = { tz5Detail = "strikes" },
                    weatherTitle = "МЕТЕОДАННЫЕ",
                    rhbTitle = "РХБ ОБСТАНОВКА",
                    onWeatherClick = { tz5Detail = "weather" },
                    onRhbClick = { tz5Detail = "rhb" },
                    onTimeClick = { tz5Detail = "time" },
                    showWeather = true,
                    showRhb = RHB_CHIP_VISIBLE_WHEN_EMPTY,
                    timeActive = tz5Detail == null,
                    columnWidth = columnWidthDp,
                    maxHeight = columnMaxHeightDp,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(top = columnTopPaddingDp, end = 14.dp),
                )
            }
            // DEMO/REMOTE-бейдж и шестерёнка возвращены в правый верхний угол, как в v0.10.17.
            MapTopRightControls(
                sourceMode = state.settings.sourceMode,
                connection = state.connection,
                onSettingsClick = { onSettingsOpened(); showSettings = true },
                // W7-7: телефонный портрет, как и landscape, ставит «ОНЛАЙН»
                // на верх строки; планшетный ряд сохраняет CenterVertically.
                topAlign = chipLayoutMode != ChipLayoutMode.TOP_ROW,
                // TZ-TIMEFIX: только телефонный landscape; строка и колонка
                // расширяются влево на 12 dp (~1,9 мм), правый край на месте.
                leadingSpacerDp = if (chipLayoutMode == ChipLayoutMode.RIGHT_COLUMN) 12.dp else 0.dp,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    // W7-6/W7-7: телефонные режимы (portrait и landscape) ставят
                    // строку «ОНЛАЙН»+шестерёнка на statusBars + 6 dp — на один
                    // уровень с карточкой «ИНФОРМ БЮРО». Планшетный ряд — 8 dp.
                    .padding(
                        top = when {
                            chipLayoutMode == ChipLayoutMode.TOP_ROW -> 8.dp
                            else -> 6.dp
                        },
                        end = 14.dp,
                    )
                    .onSizeChanged { topRightSize = it },
            )
            if (world != null) {
                RefreshStatusPlaque(
                    message = state.mapRefreshMessage,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(
                            start = 24.dp,
                            end = 24.dp,
                            bottom = if (isLandscape) overlaysBottomPadding else overlaysBottomPadding + 44.dp,
                        ),
                )
            }
            // Слой 3: лента внизу во всю ширину. Плашка теперь живёт в постоянной зоне
            // под левым блоком чипов (DangerControlColumn), а не над лентой.
            Column(modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                EventFeedPanel(
                    events = filteredFeedEvents,
                    bellBlinking = state.bellBlinking,
                    soundEnabled = state.soundEnabled,
                    onToggleSound = onSoundToggle,
                    onEventClick = { event ->
                        if (world != null && cityDirectory != null) {
                            focusTargetForEvent(event, cityDirectory, world)?.let(focusMapTarget)
                        }
                    },
                    onEarlyNotificationClick = { signal ->
                        if (world != null && cityDirectory != null) {
                            focusTargetForEarlySignal(signal, cityDirectory, world)?.let(focusMapTarget)
                        }
                    },
                    cityNameForEvent = cityNameForEvent,
                    maxPanelHeight = feedMaxPanelHeight,
                    onFeedPanelLog = onFeedPanelLog,
                    modifier = Modifier.fillMaxWidth(),
                    compact = screenProfile.compact,
                    onFeedTopChanged = { top -> if (top != feedTopPx) feedTopPx = top },
                    earlyLinkMinutesForEvent = { event -> earlyLinkMinutes[event.id] },
                    earlyNotifications = filteredFeedEarly,
                    cityFocus = feedCityFilter,
                    onClearCityFocus = { feedCityFilter = null },
                    routeHitForEvent = { event -> routeHitByEvent[event.id] },
                    routeHitForEarly = { signal -> routeHitByEarly[signal.id] },
                    onClearHistory = onClearHistory,
                    lastSuccessAt = state.lastSuccessAt,
                    activeCount = state.active.size,
                    earlyCount = earlyNotifications.size,
                    earlyEnabled = state.settings.earlySignalsEnabled,
                    confirmedEarlyCount = confirmedEarly.size,
                    onConfirmedEarlyClick = {
                        if (world != null && cityDirectory != null) {
                            newestConfirmedEarlySignal(state.earlySignals)?.let { signal ->
                                focusTargetForEarlySignal(signal, cityDirectory, world)?.let(focusMapTarget)
                            }
                        }
                    },
                    selectedRouteRefs = state.selectedRouteRefs,
                    selectedRouteAlert = selectedRouteAlert,
                    onClearSelectedRoute = { changeSelectedRoutes(emptyList(), null) },
                    onSelectedRouteAlertClick = {
                        if (world != null && cityDirectory != null) {
                            newestRouteAlert?.let { target ->
                                focusTargetForRouteAlertTarget(target, cityDirectory, world)?.let(focusMapTarget)
                            }
                        }
                    },
                )
            }
            if (cityCardData != null) {
                androidx.compose.foundation.layout.Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    CityCardOverlay(
                        data = cityCardData,
                        onClose = { cityCardTarget = null },
                        onEventsClick = {
                            feedCityFilter = cityCardData.name
                            cityCardTarget = null
                        },
                    )
                }
            }
            if (riverCardData != null) {
                androidx.compose.foundation.layout.Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    RiverCardOverlay(data = riverCardData, onClose = { riverCardName = null })
                }
            }
            if (regionCardData != null) {
                androidx.compose.foundation.layout.Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    RegionCardOverlay(data = regionCardData, onClose = { regionCardCode = null })
                }
            }
            val detail = tz5Detail
            if (detail == "weather") {
                WeatherScreen(
                    regionCode = chipRegionCode,
                    regionName = chipRegionName,
                    cities = weatherCities,
                    cache = weatherUi.cache,
                    selectedCityId = weatherCityId ?: weatherCities.firstOrNull()?.id,
                    loading = weatherUi.loading,
                    error = weatherUi.error,
                    slice = chipSlice,
                    nowMillis = chipNow,
                    refresh = if (weatherUi.loading) ChipRefreshUi(refreshing = true)
                    else ChipRefreshUi(updatedAtMillis = weatherUi.cache?.fetchedAtMillis),
                    onRefresh = onWeatherRefresh,
                    onSelectCity = { id -> weatherCityId = id },
                    onBack = { tz5Detail = null },
                )
            }
            if (detail == "rhb") {
                RhbScreen(
                    report = chipSnapshot.rhb,
                    slice = chipSlice,
                    regionCode = chipRegionCode,
                    refresh = if (radiationLoading) ChipRefreshUi(refreshing = true) else chipRefresh,
                    onRefresh = onRhbRefresh,
                    onBack = { tz5Detail = null },
                    background = radiationUi,
                    cities = weatherCities,
                    selectedCityId = rhbCityId ?: weatherCities.firstOrNull()?.id,
                    loading = radiationLoading,
                    error = radiationError,
                    onSelectCity = { id -> rhbCityId = id },
                )
            }
            if (detail == "time") {
                TimeScreen(onBack = { tz5Detail = null })
            }
            if (detail != null && tz5Lexicon != null && chipTz5Data != null) {
                if (detail == "strikes") {
                    Tz5StrikesScreen(
                        data = chipTz5Data,
                        lex = tz5Lexicon,
                        onBack = { tz5Detail = null },
                        refresh = chipRefresh,
                        onRefresh = onSnapshotChipRefresh,
                        sliceText = chipSlice.stateLabel,
                        exportText = ChipExports.strikes(chipTz5Data, chipSlice, chipRegionCode),
                    )
                } else if (detail == "threats") {
                    Tz5ThreatsScreen(
                        data = chipTz5Data,
                        lex = tz5Lexicon,
                        onBack = { tz5Detail = null },
                        refresh = chipRefresh,
                        onRefresh = onSnapshotChipRefresh,
                        sliceText = chipSlice.stateLabel,
                        exportText = ChipExports.defense(chipTz5Data, chipSlice, chipRegionCode),
                    )
                }
            }
        }

        if (showSettings) {
            SettingsSheet(
                state = state,
                onDismiss = {
                    showSettings = false
                },
                onSourceModeChange = onSettingsSourceModeChange,
                onRemoteUrlChange = onSettingsRemoteUrlChange,
                onPollIntervalChange = onSettingsPollIntervalChange,
                onAutoZoomChange = onSettingsAutoZoomChange,
                onSelectedRegionChange = onSelectedRegionChange,
                onSelectedRegionsChange = onSelectedRegionsChange,
                onBackgroundMonitoringChange = onBackgroundMonitoringChange,
                onTtsEnabledChange = onTtsEnabledChange,
                onEarlySignalsEnabledChange = onEarlySignalsEnabledChange,
                onEarlySoundEnabledChange = onEarlySoundEnabledChange,
                onRoadsLayerChange = onRoadsLayerChange,
                onRiversLayerChange = onRiversLayerChange,
                roads = roads,
                onSelectedRoutesChange = updateSelectedRoutesFromList,
                selectedRouteRefs = state.selectedRouteRefs,
                onOpenStatistics = {
                    showSettings = false
                    showStatistics = true
                },
            )
        }
        if (showStatistics) {
            StatisticsScreen(
                earlySignals = state.earlySignals,
                selectedRegionCodes = state.selectedRegionCodes,
                selectedRouteRefs = state.selectedRouteRefs,
                roads = roads,
                cities = cityDirectory,
                world = world,
                refreshKey = state.events.maxOfOrNull { it.id } ?: 0L,
                onFocusTarget = { target ->
                    focusMapTarget(target)
                    showStatistics = false
                },
                onBack = { showStatistics = false },
                onShowRegionOnMap = { code ->
                    val targetModel = camera.model
                    val region = world?.region(code)
                    if (targetModel != null && region != null) {
                        onUserCameraAction()
                        val pose = targetModel.poseForFocus(MapFocusTarget.Region(region.bounds))
                        scope.launch { camera.animateTo(pose, durationMillis = 800) }
                    }
                    showStatistics = false
                },
            )
        }
        if (routePickerRef != null && roads != null) {
            RoutePickerDialog(
                roads = roads,
                initialRef = routePickerRef,
                selectedRefs = state.selectedRouteRefs,
                onToggle = toggleRouteOnMap,
                onDismiss = { routePickerRef = null },
            )
        }
    }
}

@Composable
private fun MapLoadingIndicator(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(34.dp),
            color = DangerColors.Accent,
            trackColor = DangerColors.Border,
            strokeWidth = 2.5.dp,
        )
        Spacer(Modifier.height(13.dp))
        Text(
            text = "Загружаем офлайн-карту…",
            color = DangerColors.TextSecondary,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun MapLoadError(message: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(horizontal = 34.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = Icons.Filled.Warning,
            contentDescription = null,
            tint = DangerColors.Warning,
            modifier = Modifier.size(34.dp),
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = "Не удалось загрузить карту",
            color = DangerColors.TextPrimary,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(5.dp))
        Text(
            text = message,
            color = DangerColors.TextSecondary,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            textAlign = TextAlign.Center,
        )
    }
}
