package ru.assistpilot.app.ui

import android.Manifest
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.assistpilot.app.data.AppRepository
import ru.assistpilot.app.data.FlightRegion
import ru.assistpilot.app.data.boundsOrNull
import ru.assistpilot.app.cabinet.CabinetData
import ru.assistpilot.app.cabinet.CabinetReadiness
import ru.assistpilot.app.cabinet.CabinetRepository
import ru.assistpilot.app.cabinet.DjiCatalog
import ru.assistpilot.app.cabinet.DroneConfiguration
import ru.assistpilot.app.cabinet.DroneType
import ru.assistpilot.app.cabinet.EquipmentCatalog
import ru.assistpilot.app.geo.LatLon
import ru.assistpilot.app.geo.Sk42Converter
import ru.assistpilot.app.geo.haversineKm
import ru.assistpilot.app.gps.GpsTracker
import ru.assistpilot.app.layers.LayerFormat
import ru.assistpilot.app.offline.OfflineDownloadCoordinator
import ru.assistpilot.app.offline.OfflinePolicy
import ru.assistpilot.app.offline.OfflineRegionRecord
import ru.assistpilot.app.offline.OfflineStatus
import ru.assistpilot.app.offline.RegionDemRecord
import ru.assistpilot.app.offline.DemSample
import ru.assistpilot.app.offline.RadioHorizonMath
import ru.assistpilot.app.offline.RadioHorizonResult
import ru.assistpilot.app.layers.ImportedLayer
import ru.assistpilot.app.layers.LayerBounds
import ru.assistpilot.app.layers.LayerType
import ru.assistpilot.app.layers.ZONES_LAYER_DISCLAIMER
import ru.assistpilot.app.security.PinState
import ru.assistpilot.app.ui.theme.AssistColors
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun FlightsApp(repo: AppRepository) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var gpsEnabled by remember { mutableStateOf(repo.prefs.gpsEnabled) }
    var gpsPoint by remember { mutableStateOf<LatLon?>(null) }
    var gpsCenteredOnFirstFix by remember { mutableStateOf(false) }
    var basePoint by remember { mutableStateOf(LatLon(repo.prefs.lastRegionLat, repo.prefs.lastRegionLon)) }
    var elevationQuery by remember { mutableStateOf(basePoint) }
    var zoom by remember { mutableDoubleStateOf(repo.prefs.lastZoom) }
    var demSample by remember { mutableStateOf<DemSample>(DemSample.NoData("регион не выбран")) }
    var message by remember { mutableStateOf<String?>(null) }
    var settingsOpen by remember { mutableStateOf(false) }
    var offlineOpen by remember { mutableStateOf(false) }
    var securityOpen by remember { mutableStateOf(false) }
    var regionOpen by remember { mutableStateOf(false) }
    var regionDemOpen by remember { mutableStateOf(false) }
    var pinState by remember { mutableStateOf(repo.pinManager.state()) }
    var unlocked by remember { mutableStateOf(!repo.pinManager.state().enabled) }
    var importMessages by remember { mutableStateOf<List<Pair<Boolean, String>>>(emptyList()) }
    var highlightedChip by remember { mutableStateOf<String?>(null) }
    var routeCalcOpen by remember { mutableStateOf(false) }
    var routeCalcMode by remember { mutableStateOf("AB") }
    var routeCalcInitialSaved by remember { mutableStateOf<ru.assistpilot.app.route.SavedRoute?>(null) }
    var routeCalcEverOpened by remember { mutableStateOf(false) }
    var routePickMode by remember { mutableStateOf(false) }
    var routePickPoint by remember { mutableStateOf<LatLon?>(null) }
    var hangarExpanded by remember { mutableStateOf(false) }
    var zonesLayerEnabled by remember { mutableStateOf(repo.prefs.zonesLayerEnabled) }
    var radioHorizonOpen by remember { mutableStateOf(false) }
    var radioHorizonIconVariant by remember { mutableStateOf("arc") }
    var radioHorizonProfile by remember { mutableStateOf<RadioHorizonResult?>(null) }
    // ДОП-13: точка старта существует только при включённой РГ и только автоматическая.
    var boundStartPoint by remember { mutableStateOf<LatLon?>(null) }
    var brandPlaqueBounds by remember { mutableStateOf<Rect?>(null) }
    var cameraMoving by remember { mutableStateOf(false) }
    var selectedRegionCode by remember { mutableStateOf(repo.prefs.selectedRegionCode) }
    var demoOfferRegion by remember { mutableStateOf<FlightRegion?>(null) }
    var regionPromptShown by remember { mutableStateOf(false) }
    var isOnline by remember { mutableStateOf(isNetworkConnected(context)) }
    var mapTimedOut by remember { mutableStateOf(false) }
    val offlineRegions by repo.offlineRegions.collectAsState()
    val layers by repo.layers.collectAsState()
    val regionDemRecords by repo.regionDemRecords.collectAsState()
    val controller = remember { FlightsMapController() }
    val coordinator = remember { OfflineDownloadCoordinator(context, repo) }
    val gpsTracker = remember { GpsTracker(context) }
    val cabinetRepo = remember { CabinetRepository(context) }
    val catalog = remember { DjiCatalog(context) }
    val equipmentCatalog = remember { EquipmentCatalog(context) }
    val cabinetData by cabinetRepo.data.collectAsState()
    var cabinetOpen by remember { mutableStateOf(false) }
    var adminOpen by remember { mutableStateOf(false) }
    var quickEdit by remember { mutableStateOf<Pair<String, String>?>(null) }
    var pendingQuickDraft by remember { mutableStateOf<DroneConfiguration?>(null) }
    var pendingQuickDroneId by remember { mutableStateOf<String?>(null) }
    val currentRegion = repo.regions.firstOrNull { it.code == selectedRegionCode }
    val regionName = currentRegion?.name
    val regionDem = regionDemRecords.firstOrNull { it.regionCode == selectedRegionCode }
    val regionDemReady = regionDem?.isReady == true
    val regionSelected = selectedRegionCode != null
    // При открытой РГ точка старта — снимок привязки; при закрытой РГ с GPS работает
    // прежняя точка позиционирования (для чипа «УДАЛЕНИЕ»), без GPS точки нет.
    val positioningPoint = if (radioHorizonOpen) boundStartPoint else if (gpsEnabled) gpsPoint else null
    val density = LocalDensity.current
    // ДОП-8: рабочие чипы — сразу под брендированным чипом «АССИСТЕНТ ПИЛОТА».
    val leftColumnTop = brandPlaqueBounds?.let { b ->
        with(density) { (b.bottom + 6.dp.toPx()).toDp() }
    } ?: 80.dp
    val toggleRadioHorizonIcon: () -> Unit = {
        radioHorizonIconVariant = if (radioHorizonIconVariant == "arc") "terrain" else "arc"
        message = if (radioHorizonIconVariant == "terrain") {
            "Иконка радио-горизонта: рельеф с расходящейся волной"
        } else {
            "Иконка радио-горизонта: дуга горизонта с вертикальным лучом"
        }
    }

    // Первый запуск: выбор региона в первичных настройках (одиночная привязка).
    LaunchedEffect(Unit) {
        if (selectedRegionCode == null && !regionPromptShown) {
            regionPromptShown = true
            regionOpen = true
        }
    }

    // Монитор сети: без сети — честное состояние вместо вечного ожидания карты.
    DisposableEffect(Unit) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val mainHandler = Handler(Looper.getMainLooper())
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                mainHandler.post { isOnline = true }
            }
            override fun onLost(network: Network) {
                mainHandler.post { isOnline = isNetworkConnected(context) }
            }
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                mainHandler.post { isOnline = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) }
            }
        }
        try { cm?.registerDefaultNetworkCallback(callback) } catch (_: Throwable) {}
        onDispose { try { cm?.unregisterNetworkCallback(callback) } catch (_: Throwable) {} }
    }

    LaunchedEffect(message) {
        if (message != null) {
            delay(3400)
            message = null
        }
    }
    LaunchedEffect(highlightedChip) {
        if (highlightedChip != null) {
            delay(1500)
            highlightedChip = null
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            repo.prefs.gpsEnabled = true
            gpsEnabled = true
            message = "GPS включён: точка позиционирования на карте; «ВОЗВРАТ» центрирует на ней"
        } else {
            repo.prefs.gpsEnabled = false
            gpsEnabled = false
            message = "Доступ к геолокации не предоставлен — GPS выключен, ручная наводка"
        }
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                val results = withContext(Dispatchers.IO) {
                    uris.map { uri ->
                        val name = queryDisplayName(context, uri)
                        repo.importFromUri(uri, name)
                    }
                }
                importMessages = results.map { out ->
                    val layer = out.layer
                    if (out.error != null || layer == null) {
                        false to (out.error ?: "импорт не выполнен")
                    } else {
                        true to "Импортировано: ${layer.name} (${LayerFormat.label(layer.format)}, ${OfflinePolicy.formatBytes(layer.sizeBytes)})"
                    }
                }
                message = if (results.any { it.layer != null }) {
                    "Импорт завершён: слоёв ${results.count { it.layer != null }}"
                } else {
                    "Импорт не удался — подробности в разделе ОФЛАЙН-КАРТЫ"
                }
            }
        }
    }

    SideEffect {
        controller.onCameraMove = { p, z ->
            cameraMoving = true
            basePoint = p
            zoom = z
        }
        controller.onCameraIdle = { p, z ->
            cameraMoving = false
            basePoint = p
            elevationQuery = p
            repo.prefs.lastRegionLat = p.lat
            repo.prefs.lastRegionLon = p.lon
            repo.prefs.lastZoom = z
        }
        controller.onStyleError = { message = "Карта: $it" }
        controller.onMapTap = if (routePickMode) {
            { p ->
                routePickPoint = p
                routePickMode = false
                routeCalcOpen = true
            }
        } else null
    }

    LaunchedEffect(gpsEnabled) {
        if (gpsEnabled) {
            val started = gpsTracker.start { lat, lon ->
                val p = LatLon(lat, lon)
                gpsPoint = p
                // Первичная подводка камеры к GPS при первом фиксе; далее возврат ТОЛЬКО по кнопке «ВОЗВРАТ».
                if (!gpsCenteredOnFirstFix) {
                    gpsCenteredOnFirstFix = true
                    controller.moveTo(lat, lon, null, animate = true)
                }
            }
            if (!started) {
                if (!gpsTracker.hasPermission()) {
                    gpsEnabled = false
                    repo.prefs.gpsEnabled = false
                    message = "GPS: нет разрешения на геолокацию — ручная наводка"
                } else {
                    message = "GPS: провайдеры недоступны — ручная наводка"
                }
            }
        } else {
            gpsTracker.stop()
            gpsPoint = null
            gpsCenteredOnFirstFix = false
        }
    }
    // ДОП-13: если РГ включили с GPS до первого фикса — привязываем старт к первому фиксу.
    LaunchedEffect(radioHorizonOpen, gpsEnabled, gpsPoint) {
        if (radioHorizonOpen && gpsEnabled && boundStartPoint == null) {
            gpsPoint?.let { boundStartPoint = it }
        }
    }
    DisposableEffect(Unit) {
        onDispose { gpsTracker.stop() }
    }
    LaunchedEffect(controller.ready, isOnline) {
        if (controller.ready) {
            mapTimedOut = false
        } else if (!isOnline) {
            mapTimedOut = true
        } else {
            mapTimedOut = false
            delay(14_000)
            if (!controller.ready) mapTimedOut = true
        }
    }
    val demVersion = offlineRegions.joinToString("|") { "${it.id}:${it.status}:${it.demTiles}" } +
        "#" + layers.joinToString("|") { "${it.id}:${it.visible}:${it.format}:${it.addedAt}" } +
        "#" + regionDemRecords.joinToString("|") { "${it.regionCode}:${it.status}:${it.tilesDone}:${it.tilesTotal}" }
    LaunchedEffect(elevationQuery, regionSelected, demVersion, isOnline) {
        if (!regionSelected) {
            demSample = DemSample.NoData("регион не выбран")
        } else {
            val p = elevationQuery
            demSample = withContext(Dispatchers.IO) {
                repo.elevationAt(p.lat, p.lon, selectedRegionCode, regionDemReady, isOnline)
            }
        }
    }
    // Живой радио-горизонт: профиль по линии «GPS-фикс → прицел», локальный DEM-кэш,
    // пересчёт при панорамировании/зуме с троттлингом ~15 Гц (conflate + минимальный интервал 66 мс).
    LaunchedEffect(radioHorizonOpen, positioningPoint, selectedRegionCode, demVersion, demSample) {
        radioHorizonProfile = null
        if (!radioHorizonOpen) return@LaunchedEffect
        val start = positioningPoint ?: return@LaunchedEffect
        var lastCalcNanos = 0L
        snapshotFlow { basePoint to zoom }
            .conflate()
            .collect { (reticle, _) ->
                val nowNanos = System.nanoTime()
                val gapNanos = lastCalcNanos + 66_000_000L - nowNanos
                if (gapNanos > 0L) delay(gapNanos / 1_000_000L + 1L)
                lastCalcNanos = System.nanoTime()
                radioHorizonProfile = withContext(Dispatchers.IO) {
                    RadioHorizonMath.buildProfile(
                        start = start,
                        end = reticle,
                        sampler = { point ->
                            val sample = repo.elevationLocalAt(point.lat, point.lon, selectedRegionCode)
                            (sample as? DemSample.Height)?.meters
                        },
                    )
                }
            }
    }

    fun openLayerOnMap(layer: ImportedLayer) {
        repo.updateLayer(layer.id) { it.copy(visible = true) }
        val b = layer.bounds
        if (b != null) {
            val centerLat = (b.south + b.north) / 2.0
            val centerLon = (b.west + b.east) / 2.0
            val center = LatLon(centerLat, centerLon)
            basePoint = center
            elevationQuery = center
            repo.prefs.lastRegionLat = centerLat
            repo.prefs.lastRegionLon = centerLon
            controller.moveTo(centerLat, centerLon, zoomForBounds(b), animate = true)
        }
        offlineOpen = false
        message = if (b != null) {
            "Слой включён: ${layer.name} · карта центрирована на область покрытия"
        } else {
            "Слой включён: ${layer.name} · границы покрытия неизвестны, карта не перемещена"
        }
    }

    fun toggleGps() {
        if (gpsEnabled) {
            gpsEnabled = false
            repo.prefs.gpsEnabled = false
            gpsTracker.stop()
            gpsPoint = null
            gpsCenteredOnFirstFix = false
            message = "GPS выключен — маркер и «УДАЛЕНИЕ» скрыты, ручная наводка"
        } else {
            if (gpsTracker.hasPermission()) {
                repo.prefs.gpsEnabled = true
                gpsEnabled = true
                message = "GPS включён: точка позиционирования на карте; «ВОЗВРАТ» центрирует на ней"
            } else {
                // Разрешение запрашивается ТОЛЬКО при первом включении GPS-кругляша.
                permissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
            }
        }
    }

    Box(Modifier.fillMaxSize().background(AssistColors.Night)) {
        if (pinState.enabled && !unlocked) {
            PinLockScreen(repo, onUnlocked = { unlocked = true })
        } else {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                // Правая колонка — 4 кругляша (181dp); брендинг-чип: отступы 64dp (8+8+38+10),
                // справа от него — компактная роза компаса 30dp + зазор 10dp (без фона).
                val logoMax = (maxWidth - 10.dp - 10.dp - 181.dp - 64.dp - 8.dp - 40.dp).coerceIn(40.dp, 190.dp)

                FlightsMapView(controller, basePoint.lat, basePoint.lon, zoom, Modifier.fillMaxSize())
                MapOverlays(
                    controller, layers, repo, Modifier.fillMaxSize(),
                    showZones = zonesLayerEnabled,
                    gpsPoint = gpsPoint,
                    manualStartPoint = boundStartPoint,
                )

                Reticle(Modifier.align(Alignment.Center))

                // РГ — фоновый полупрозрачный инструмент поверх карты (не модальный слой):
                // рисуется до чипов/координат/Ангара, чтобы они оставались поверх и живыми.
                if (radioHorizonOpen) {
                    RadioHorizonOverlay(
                        gpsEnabled = gpsEnabled,
                        positioningPoint = positioningPoint,
                        profile = radioHorizonProfile,
                        cameraMoving = cameraMoving,
                        onMoveStartToPeak = { p ->
                            boundStartPoint = p
                            message = "Точка старта перенесена на блокирующую вершину"
                        },
                    )
                }

                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .statusBarsPadding()
                        .padding(start = 10.dp, top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    BrandPlaque(
                        logoTextMaxWidth = logoMax,
                        modifier = Modifier.onGloballyPositioned { c ->
                            val p = c.positionInRoot()
                            brandPlaqueBounds = Rect(p.x, p.y, p.x + c.size.width, p.y + c.size.height)
                        },
                    )
                    CompassRose()
                }

                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(end = 10.dp, top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    RoundChipButton(
                        onClick = { message = "РАЗДЕЛ В РАЗРАБОТКЕ · справка расчёта появится в В3а" },
                        contentDescription = "Справка",
                    ) {
                        HelpGlyph()
                    }
                    RoundChipButton(
                        onClick = { toggleGps() },
                        contentDescription = if (gpsEnabled) "GPS включён" else "GPS выключен",
                        active = gpsEnabled,
                    ) {
                        SatelliteGlyph(if (gpsEnabled) AssistColors.Accent else AssistColors.TextSecondary)
                    }
                    val returnActive = gpsEnabled && gpsPoint != null
                    RoundChipButton(
                        onClick = {
                            val gp = gpsPoint
                            if (gpsEnabled && gp != null) {
                                controller.moveTo(gp.lat, gp.lon, null, animate = true)
                                message = "Возврат к точке позиционирования"
                            } else {
                                message = if (!gpsEnabled) "GPS выключен · включите GPS"
                                else "GPS включён · фикс ещё не получен — подождите"
                            }
                        },
                        contentDescription = if (returnActive) "Возврат к точке позиционирования" else "Возврат (неактивен)",
                        active = returnActive,
                    ) {
                        ReturnGlyph(if (returnActive) AssistColors.Accent else AssistColors.TextMuted.copy(alpha = 0.45f))
                    }
                    RoundChipButton(onClick = { settingsOpen = true }, contentDescription = "Настройки") {
                        SettingsGlyph()
                    }
                }

                Column(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 10.dp, top = leftColumnTop),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    RoundChipButton(
                        onClick = {
                            if (radioHorizonOpen) {
                                radioHorizonOpen = false
                                boundStartPoint = null
                            } else {
                                hangarExpanded = false
                                radioHorizonOpen = true
                                // ДОП-9/13: единственная логика — автоматическая привязка в момент включения РГ.
                                boundStartPoint = RadioHorizonMath.startPointWhileHorizonOpen(
                                    open = true,
                                    gpsEnabled = gpsEnabled,
                                    gpsFix = gpsPoint,
                                    crosshair = basePoint,
                                )
                            }
                        },
                        contentDescription = if (radioHorizonOpen) "Радио-горизонт: закрыть" else "Радио-горизонт",
                        active = radioHorizonOpen,
                        onLongClick = toggleRadioHorizonIcon,
                    ) {
                        RadioHorizonGlyph(
                            radioHorizonIconVariant,
                            if (radioHorizonOpen) AssistColors.Accent else AssistColors.TextSecondary,
                        )
                    }
                    RoundChipButton(
                        onClick = {
                            highlightedChip = "radius"
                            routeCalcMode = "RADIUS"
                            routeCalcInitialSaved = null
                            routeCalcEverOpened = true
                            routeCalcOpen = true
                        },
                        contentDescription = "Радиус",
                        active = highlightedChip == "radius",
                    ) {
                        RadiusGlyph(if (highlightedChip == "radius") AssistColors.Accent else AssistColors.TextSecondary)
                    }
                    RoundChipButton(
                        onClick = {
                            highlightedChip = "trajectory"
                            routeCalcMode = "AB"
                            routeCalcInitialSaved = null
                            routeCalcEverOpened = true
                            routeCalcOpen = true
                        },
                        contentDescription = "Траектория",
                        active = highlightedChip == "trajectory",
                    ) {
                        TrajectoryGlyph(if (highlightedChip == "trajectory") AssistColors.Accent else AssistColors.TextSecondary)
                    }
                    RoundChipButton(
                        onClick = {
                            highlightedChip = "equipment"
                            message = "РАЗДЕЛ В РАЗРАБОТКЕ · чип «Оборудование» появится в В3б"
                        },
                        contentDescription = "Оборудование",
                        active = highlightedChip == "equipment",
                    ) {
                        EquipmentGlyph(if (highlightedChip == "equipment") AssistColors.Accent else AssistColors.TextSecondary)
                    }
                }

                CoordinatesPanel(
                    point = basePoint,
                    demSample = demSample,
                    regionSelected = regionSelected,
                    gpsPoint = positioningPoint,
                    modifier = Modifier
                        // ДОП-8: чипы данных возвращены в правый нижний угол, с зазором до ленты АНГАР.
                        .align(Alignment.BottomEnd)
                        .navigationBarsPadding()
                        .padding(end = 10.dp, bottom = 92.dp),
                )

                // Модальные слои не наслаиваются: при открытой быстрой правке шторка Ангара
                // убирается из композиции, но её состояние (hangarExpanded) сохраняется для возврата.
                if (quickEdit == null) {
                    if (hangarExpanded) {
                        // Затемняющий scrim поверх карты и всех чипов; сама шторка Ангара — ниже него.
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.58f))
                                .clickable { hangarExpanded = false },
                        )
                    }
                    HangarBar(
                        expanded = hangarExpanded,
                        onToggle = { hangarExpanded = !hangarExpanded },
                        cabinet = cabinetData,
                        onSelectConfig = { droneId, configId ->
                            cabinetRepo.setActiveConfiguration(droneId, configId)
                            val d = cabinetData.drones.firstOrNull { it.id == droneId }
                            val c = d?.configurations?.firstOrNull { it.id == configId }
                            message = "Активна конфигурация: ${d?.name?.ifBlank { "дрон" } ?: "дрон"} · ${c?.name?.ifBlank { "без имени" } ?: "конфигурация"}"
                            hangarExpanded = false
                        },
                        onQuickEdit = { droneId, configId -> quickEdit = droneId to configId },
                        onOpenCabinet = { hangarExpanded = false; cabinetOpen = true },
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }

                if (!controller.ready) {
                    val badgeModifier = Modifier.align(Alignment.Center).padding(top = 90.dp)
                    when {
                        !isOnline -> ConnectionBadge("НЕТ ПОДКЛЮЧЕНИЯ · ОФЛАЙН", AssistColors.Warning, badgeModifier)
                        mapTimedOut -> ConnectionBadge("КАРТА НЕ ЗАГРУЖЕНА · НЕТ ОТВЕТА СЕТИ", AssistColors.DangerSoft, badgeModifier)
                        else -> LoadingBadge(badgeModifier)
                    }
                }

                val offlineReadyCount = offlineRegions.count { it.isReady }
                val mapStatusBanner: String? = when {
                    !isOnline -> buildString {
                        append("НЕТ ПОДКЛЮЧЕНИЯ")
                        if (offlineReadyCount > 0) append(" · офлайн-участков: $offlineReadyCount")
                        else append(" · офлайн-контент не загружен")
                        if (!regionSelected) append(" · регион не выбран")
                    }
                    !controller.ready && mapTimedOut -> "КАРТА НЕ ЗАГРУЖЕНА · нет ответа сети — повторите позже"
                    else -> null
                }
                mapStatusBanner?.let { text ->
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .statusBarsPadding()
                            .padding(top = 58.dp, start = 16.dp, end = 16.dp),
                    ) {
                        MessageBanner(text)
                    }
                }

                message?.let { text ->
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(
                                start = 16.dp,
                                end = 16.dp,
                                // Сообщение не должно ложиться поверх раскрытой шторки Ангара
                                // (шторка до 340dp + нижний бар).
                                bottom = if (hangarExpanded) 430.dp else 60.dp,
                            ),
                    ) {
                        MessageBanner(text)
                    }
                }
            }

            if (routeCalcEverOpened) {
                RouteCalcScreen(
                    repo = repo,
                    cabinetRepo = cabinetRepo,
                    initialPoint = basePoint,
                    initialMode = routeCalcMode,
                    initialSaved = routeCalcInitialSaved,
                    visible = routeCalcOpen,
                    pendingPick = routePickPoint,
                    onPickConsumed = { routePickPoint = null },
                    onRequestMapPick = {
                        routeCalcOpen = false
                        routePickMode = true
                        message = "Тапните по карте — добавить точку маршрута"
                    },
                    onDismiss = {
                        routeCalcOpen = false
                        routePickMode = false
                        routeCalcInitialSaved = null
                    },
                )
            }
            if (settingsOpen) {
                AssistSettingsSheet(
                    repo = repo,
                    regionName = regionName,
                    pinEnabled = pinState.enabled,
                    region = currentRegion,
                    regionDem = regionDem,
                    onDismiss = { settingsOpen = false },
                    onOpenOffline = { offlineOpen = true },
                    onOpenSecurity = { securityOpen = true },
                    onOpenRegion = { regionOpen = true },
                    onOpenRegionDem = { settingsOpen = false; regionDemOpen = true },
                    onOpenCabinet = { settingsOpen = false; cabinetOpen = true },
                    onOpenAdmin = { settingsOpen = false; adminOpen = true },
                    onMessage = { message = it },
                    zonesLayerEnabled = zonesLayerEnabled,
                    zonesLayerCount = layers.count { it.type == LayerType.ZONES },
                    onZonesLayerChange = { enabled ->
                        repo.prefs.zonesLayerEnabled = enabled
                        zonesLayerEnabled = enabled
                        message = if (enabled) ZONES_LAYER_DISCLAIMER else "Слой бесполётных зон выключен"
                    },
                    onOpenSavedRoute = { route ->
                        settingsOpen = false
                        routeCalcMode = route.inputs.mode
                        routeCalcInitialSaved = route
                        routeCalcEverOpened = true
                        routeCalcOpen = true
                    },
                )
            }
            if (offlineOpen) {
                OfflineMapsSheet(
                    repo = repo,
                    coordinator = coordinator,
                    basePoint = basePoint,
                    importMessages = importMessages,
                    region = currentRegion,
                    regionDemRecords = regionDemRecords,
                    onDismiss = { offlineOpen = false },
                    onPickFiles = { filePicker.launch(arrayOf("*/*")) },
                    onStartRegionDem = { region ->
                        coordinator.startRegionDem(region)
                        message = if (coordinator.canDownloadNow()) {
                            "DEM региона загружается (зум ${OfflinePolicy.REGION_DEM_ZOOM})"
                        } else {
                            "DEM региона ожидает Wi-Fi — повторите в ОФЛАЙН-КАРТЫ"
                        }
                    },
                    onDeleteRegionDem = { record ->
                        coordinator.deleteRegionDem(record)
                        message = "DEM региона удалён: ${record.regionName}"
                    },
                    onLayerClick = { layer -> openLayerOnMap(layer) },
                    onMessage = { message = it },
                )
            }
            if (securityOpen) {
                SecuritySheet(
                    repo = repo,
                    pinState = pinState,
                    onDismiss = { securityOpen = false },
                    onPinStateChanged = { newState: PinState ->
                        pinState = newState
                        if (!newState.enabled) unlocked = true
                    },
                    onLockNow = { unlocked = false },
                    onMessage = { message = it },
                )
            }
            if (regionOpen) {
                RegionPickerDialog(
                    repo = repo,
                    selectedCode = selectedRegionCode,
                    onSelect = { region ->
                        repo.prefs.selectedRegionCode = region.code
                        selectedRegionCode = region.code
                        regionOpen = false
                        basePoint = LatLon(region.lat, region.lon)
                        controller.moveTo(region.lat, region.lon, maxOf(controller.currentZoom(), 8.0), animate = true)
                        message = "Регион выбран: ${region.name}"
                        demoOfferRegion = region
                    },
                    onDismiss = { regionOpen = false },
                )
            }
            demoOfferRegion?.let { region ->
                val regionBounds = region.boundsOrNull()
                DemoOfferDialog(
                    region = region,
                    canDownload = coordinator.canDownloadNow(),
                    regionDemEstimateBytes = if (regionBounds != null) OfflinePolicy.estimateRegionDemBytes(regionBounds) else 0L,
                    regionDemTiles = if (regionBounds != null) OfflinePolicy.tileCountForBounds(regionBounds, OfflinePolicy.REGION_DEM_ZOOM) else 0,
                    onLater = { demoOfferRegion = null },
                    onAcceptRegionDem = {
                        coordinator.startRegionDem(region)
                        demoOfferRegion = null
                        message = if (coordinator.canDownloadNow()) {
                            "DEM региона загружается (зум ${OfflinePolicy.REGION_DEM_ZOOM})"
                        } else {
                            "DEM региона создан и ожидает Wi-Fi — повторите в ОФЛАЙН-КАРТЫ"
                        }
                    },
                    onAccept = {
                        val now = System.currentTimeMillis()
                        val policy = repo.calibration.offlineArea
                        val radiusKm = 10.0
                        val record = OfflineRegionRecord(
                            id = java.util.UUID.randomUUID().toString(),
                            name = "Демо-участок: ${region.name} (${OfflinePolicy.formatKm(radiusKm)} км)",
                            centerLat = region.lat,
                            centerLon = region.lon,
                            radiusKm = radiusKm,
                            minZoom = policy.zoomMin,
                            maxZoom = policy.zoomMax,
                            estimatedBytes = OfflinePolicy.estimateTotalBytes(region.lat, radiusKm, policy),
                            demTilesTotal = OfflinePolicy.demTileCount(region.lat, radiusKm),
                            demIncluded = true,
                            status = OfflineStatus.PENDING,
                            createdAt = now,
                            updatedAt = now,
                        )
                        repo.addRegion(record)
                        coordinator.startDownload(record)
                        demoOfferRegion = null
                        message = if (coordinator.canDownloadNow()) {
                            "Демо-участок загружается (карта + DEM)"
                        } else {
                            "Демо-участок создан и ожидает Wi-Fi — повторите в ОФЛАЙН-КАРТЫ"
                        }
                    },
                )
            }
            if (regionDemOpen) {
                RegionDemDialog(
                    region = currentRegion,
                    record = regionDem,
                    canDownload = coordinator.canDownloadNow(),
                    onDismiss = { regionDemOpen = false },
                    onDownload = {
                        currentRegion?.let { region ->
                            coordinator.startRegionDem(region)
                            message = if (coordinator.canDownloadNow()) {
                                "DEM региона загружается (зум ${OfflinePolicy.REGION_DEM_ZOOM})"
                            } else {
                                "DEM региона ожидает Wi-Fi — повторите в ОФЛАЙН-КАРТЫ"
                            }
                        }
                        regionDemOpen = false
                    },
                    onDelete = {
                        regionDem?.let { record ->
                            coordinator.deleteRegionDem(record)
                            message = "DEM региона удалён: ${record.regionName}"
                        }
                        regionDemOpen = false
                    },
                )
            }
            if (cabinetOpen) {
                CabinetScreen(repo = cabinetRepo, catalog = catalog, onClose = { cabinetOpen = false })
            }
            if (adminOpen) {
                AdminBlanksScreen(repo = cabinetRepo, onClose = { adminOpen = false })
            }
            quickEdit?.let { pair ->
                val droneId = pair.first
                val configId = pair.second
                // Единственная модальная поверхность: сплошной фон на весь экран, без карты
                // и без шторки Ангара под ним. Закрытие вернёт раскрытый Ангар (состояние сохранено).
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(AssistColors.Night)
                        .navigationBarsPadding()
                        .clickable(onClick = {}),
                ) {
                    ConfigurationEditorScreen(
                        repo = cabinetRepo,
                        data = cabinetData,
                        equipmentCatalog = equipmentCatalog,
                        droneId = droneId,
                        configId = configId,
                        quickMode = true,
                        onExit = { quickEdit = null },
                        onMessage = { message = it },
                        onQuickSave = { draft ->
                            pendingQuickDraft = draft
                            pendingQuickDroneId = droneId
                        },
                    )
                }
            }
            pendingQuickDraft?.let { draft ->
                val quickDroneId = pendingQuickDroneId
                Dialog(onDismissRequest = { pendingQuickDraft = null; pendingQuickDroneId = null }) {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = AssistColors.Panel,
                        border = BorderStroke(1.dp, AssistColors.BorderBright.copy(alpha = 0.7f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(16.dp)) {
                            SectionLabel("СОХРАНИТЬ В ЛИЧНОМ КАБИНЕТЕ?")
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "Правка будет сохранена как ДОПОЛНИТЕЛЬНАЯ конфигурация (не перезапись). Один дрон — несколько конфигураций; управление — в кабинете.",
                                color = AssistColors.TextSecondary,
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                            )
                            Spacer(Modifier.height(12.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ActionButton(
                                    text = "НЕ СОХРАНЯТЬ",
                                    onClick = { pendingQuickDraft = null; pendingQuickDroneId = null; quickEdit = null },
                                    modifier = Modifier.weight(1f),
                                    selected = false,
                                )
                                ActionButton(
                                    text = "СОХРАНИТЬ В ЛИЧНОМ КАБИНЕТЕ",
                                    onClick = {
                                        if (quickDroneId != null) {
                                            val clone = cabinetRepo.quickSaveAsAdditional(quickDroneId, draft)
                                            message = "Сохранено как дополнительная конфигурация: ${clone.name}"
                                            quickEdit = null
                                        }
                                        pendingQuickDraft = null
                                        pendingQuickDroneId = null
                                    },
                                    modifier = Modifier.weight(1.4f),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun isNetworkConnected(context: Context): Boolean {
    return try {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val network = cm?.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    } catch (_: Throwable) {
        false
    }
}

@Composable
private fun DemoOfferDialog(
    region: FlightRegion,
    canDownload: Boolean,
    regionDemEstimateBytes: Long,
    regionDemTiles: Int,
    onLater: () -> Unit,
    onAcceptRegionDem: () -> Unit,
    onAccept: () -> Unit,
) {
    Dialog(onDismissRequest = onLater) {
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
                SectionLabel("РЕГИОН ВЫБРАН")
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Регион «${region.name}» привязан (одиночная привязка).",
                    color = AssistColors.TextPrimary,
                    fontSize = 14.sp,
                    lineHeight = 19.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Загрузить DEM региона — высоты по всей области одним снапшотом? " +
                        "Terrarium, зум ${OfflinePolicy.REGION_DEM_ZOOM} (~30 м), " +
                        "≈${OfflinePolicy.formatBytes(regionDemEstimateBytes)} ($regionDemTiles тайлов), только по Wi-Fi. " +
                        "DEM региона имеет приоритет над участками.",
                    color = AssistColors.TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Или загрузить демо-участок вокруг выбранного центра: ${region.center} " +
                        "(${"%.4f".format(region.lat)}, ${"%.4f".format(region.lon)}), радиус 10 км, зумы 5–16, " +
                        "вектор + DEM (DEM обязателен), только по Wi-Fi.",
                    color = AssistColors.TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                )
                Spacer(Modifier.height(8.dp))
                InfoCallout(
                    if (canDownload) "Wi-Fi подключён — можно загрузить DEM региона или демо-участок сейчас."
                    else "Wi-Fi сейчас нет: загрузка начнётся после подключения (статус «ожидает Wi-Fi», кнопка «Повторить» в ОФЛАЙН-КАРТЫ).",
                    color = if (canDownload) AssistColors.Safe else AssistColors.Warning,
                )
                Spacer(Modifier.height(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionButton(
                        text = "ЗАГРУЗИТЬ DEM РЕГИОНА",
                        onClick = onAcceptRegionDem,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ActionButton(text = "ПОЗЖЕ", onClick = onLater, modifier = Modifier.weight(1f), selected = false)
                        ActionButton(text = "ЗАГРУЗИТЬ ДЕМО-УЧАСТОК", onClick = onAccept, modifier = Modifier.weight(1.6f))
                    }
                }
            }
        }
    }
}

@Composable
private fun RegionDemDialog(
    region: FlightRegion?,
    record: RegionDemRecord?,
    canDownload: Boolean,
    onDismiss: () -> Unit,
    onDownload: () -> Unit,
    onDelete: () -> Unit,
) {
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
                SectionLabel("DEM РЕГИОНА")
                Spacer(Modifier.height(8.dp))
                if (region == null) {
                    Text(
                        text = "Регион не выбран. Выберите регион в первичных настройках — затем загрузите DEM региона.",
                        color = AssistColors.TextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        ActionButton(text = "ЗАКРЫТЬ", onClick = onDismiss, selected = false)
                    }
                    return@Column
                }
                val bounds = region.boundsOrNull()
                val estimate = if (bounds != null) OfflinePolicy.estimateRegionDemBytes(bounds) else 0L
                val tiles = if (bounds != null) OfflinePolicy.tileCountForBounds(bounds, OfflinePolicy.REGION_DEM_ZOOM) else 0
                Text(
                    text = "Регион «${region.name}» — высоты по всей области одним снапшотом. " +
                        "Terrarium, зум ${OfflinePolicy.REGION_DEM_ZOOM} (~30 м на широте РФ).",
                    color = AssistColors.TextPrimary,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Оценка объёма: ≈${OfflinePolicy.formatBytes(estimate)} ($tiles тайлов). " +
                        "Скачивание ТОЛЬКО по Wi-Fi. Прогресс и статус — в «ОФЛАЙН-КАРТЫ».",
                    color = AssistColors.TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                )
                Spacer(Modifier.height(6.dp))
                InfoCallout(
                    "DEM региона имеет приоритет над участками; участки остаются быстрыми точечными комплектами (вектор + DEM).",
                    color = AssistColors.TextMuted,
                )
                if (record != null) {
                    Spacer(Modifier.height(8.dp))
                    val statusText = when (record.status) {
                        OfflineStatus.READY -> "Загружен · ${OfflinePolicy.formatBytes(record.downloadedBytes)} · тайлов ${record.tilesDone}/${record.tilesTotal}"
                        OfflineStatus.ERROR -> "Ошибка: ${record.message}"
                        OfflineStatus.WAITING_WIFI -> "Ожидает Wi-Fi · тайлов ${record.tilesDone}/${record.tilesTotal}"
                        else -> "Загружается · ${record.tilesDone}/${record.tilesTotal} · ${(record.progress * 100).toInt()}%"
                    }
                    Text(text = statusText, color = AssistColors.TextSecondary, fontSize = 11.5.sp, lineHeight = 16.sp)
                }
                if (!canDownload) {
                    Spacer(Modifier.height(6.dp))
                    InfoCallout("Скачивание DEM региона только по Wi-Fi. Подключитесь к Wi-Fi — кнопка станет активной.", color = AssistColors.Warning)
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionButton(text = "ЗАКРЫТЬ", onClick = onDismiss, modifier = Modifier.weight(1f), selected = false)
                    if (record?.isReady == true) {
                        ActionButton(text = "УДАЛИТЬ", onClick = onDelete, modifier = Modifier.weight(1f), danger = true)
                        ActionButton(text = "ОБНОВИТЬ ПО WI-FI", onClick = onDownload, modifier = Modifier.weight(1.4f), enabled = canDownload)
                    } else {
                        ActionButton(
                            text = if (record?.status == OfflineStatus.WAITING_WIFI) "ПОВТОРИТЬ" else "ЗАГРУЗИТЬ DEM РЕГИОНА",
                            onClick = onDownload,
                            modifier = Modifier.weight(1.4f),
                            enabled = canDownload,
                        )
                    }
                }
            }
        }
    }
}

private fun zoomForBounds(bounds: LayerBounds): Double {
    val span = maxOf(bounds.north - bounds.south, bounds.east - bounds.west).coerceAtLeast(0.01)
    return (kotlin.math.floor(kotlin.math.log2(360.0 / span)) + 1.0).coerceIn(5.0, 14.0)
}

private fun queryDisplayName(context: Context, uri: Uri): String {
    try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) c.getString(idx)?.let { if (it.isNotBlank()) return it }
            }
        }
    } catch (_: Throwable) {
    }
    return uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':') ?: "layer"
}

@Composable
private fun Reticle(modifier: Modifier = Modifier) {
    Canvas(modifier.size(46.dp)) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val halo = 4.5.dp.toPx()
        val stroke = 1.6.dp.toPx()
        val gap = 8.dp.toPx()
        val len = size.width * 0.43f
        val dark = Color(0xCC040A12)
        // тёмная подложка
        drawLine(dark, Offset(cx - len, cy), Offset(cx - gap, cy), halo, StrokeCap.Round)
        drawLine(dark, Offset(cx + gap, cy), Offset(cx + len, cy), halo, StrokeCap.Round)
        drawLine(dark, Offset(cx, cy - len), Offset(cx, cy - gap), halo, StrokeCap.Round)
        drawLine(dark, Offset(cx, cy + gap), Offset(cx, cy + len), halo, StrokeCap.Round)
        drawCircle(dark, radius = 11.dp.toPx(), center = Offset(cx, cy), style = Stroke(width = halo))
        // акцент
        drawLine(AssistColors.Accent, Offset(cx - len, cy), Offset(cx - gap, cy), stroke, StrokeCap.Round)
        drawLine(AssistColors.Accent, Offset(cx + gap, cy), Offset(cx + len, cy), stroke, StrokeCap.Round)
        drawLine(AssistColors.Accent, Offset(cx, cy - len), Offset(cx, cy - gap), stroke, StrokeCap.Round)
        drawLine(AssistColors.Accent, Offset(cx, cy + gap), Offset(cx, cy + len), stroke, StrokeCap.Round)
        drawCircle(AssistColors.Accent, radius = 11.dp.toPx(), center = Offset(cx, cy), style = Stroke(width = stroke))
        drawCircle(AssistColors.Accent, radius = 2.2.dp.toPx(), center = Offset(cx, cy))
        drawCircle(Color.White, radius = 0.9.dp.toPx(), center = Offset(cx, cy))
    }
}

@Composable
private fun CoordWindow(
    label: String,
    value: String,
    note: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .assistChip()
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Text(text = label, color = AssistColors.Accent, fontSize = 9.sp, lineHeight = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.1.sp)
        Text(
            text = value,
            color = AssistColors.TextPrimary,
            fontSize = 11.5.sp,
            lineHeight = 15.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
        )
        Text(text = note, color = AssistColors.TextMuted, fontSize = 9.sp, lineHeight = 12.sp)
    }
}

@Composable
private fun CoordinatesPanel(
    point: LatLon,
    demSample: DemSample,
    regionSelected: Boolean,
    gpsPoint: LatLon?,
    modifier: Modifier = Modifier,
) {
    val sk = remember(point) { Sk42Converter.toSk42(point) }
    val density = LocalDensity.current
    var skSize by remember { mutableStateOf<IntSize?>(null) }
    val heightChipText = if (demSample is DemSample.Height && regionSelected) {
        "ВЫСОТА (DEM): ${demSample.meters.roundToInt()} м"
    } else {
        "ВЫСОТА (DEM): нет данных"
    }
    val heightColor = if (regionSelected && demSample is DemSample.Height) AssistColors.Safe else AssistColors.TextSecondary
    val noDataDetail: String? = when {
        !regionSelected -> "Причина: регион не выбран"
        demSample is DemSample.NoData -> {
            val reason = demSample.reason
            if (reason.contains("доступен офлайн")) reason else "Причина: $reason"
        }
        else -> null
    }
    val skRowWidth = skSize?.let { with(density) { it.width.toDp() } }
    val skRowHeight = skSize?.let { with(density) { it.height.toDp() } }
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        CoordWindow(label = "WGS-84", value = point.formatWgs84(), note = "широта, долгота · 6 знаков")
        CoordWindow(
            label = "СК-42 · ЗОНА ${sk.zone}",
            value = "X ${formatMeters(sk.xMeters)} м · Y ${formatMeters(sk.yMeters)} м",
            note = "зональная СК-42, метры",
            modifier = Modifier.onGloballyPositioned { skSize = it.size },
        )
        // ДОП-8: «ВЫСОТА (DEM)» и «УДАЛЕНИЕ» — в одной строке; WGS-84 и СК-42 — столбиком над ними.
        if (skRowWidth != null && skRowHeight != null) {
            if (gpsPoint != null) {
                val km = haversineKm(point, gpsPoint)
                val distanceText = RadioHorizonMath.formatDistance(km * 1000.0)
                Row(
                    modifier = Modifier.width(skRowWidth).height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SingleLineCoordChip(
                        text = heightChipText,
                        textColor = heightColor,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                    SingleLineCoordChip(
                        text = "УДАЛЕНИЕ: $distanceText",
                        textColor = AssistColors.Accent,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
            } else {
                SingleLineCoordChip(
                    text = heightChipText,
                    textColor = heightColor,
                    modifier = Modifier.widthIn(max = skRowWidth),
                )
            }
        }
        if (!regionSelected) {
            Box(
                modifier = Modifier
                    .assistChip()
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Text(
                    text = "РЕГИОН НЕ ВЫБРАН · высоты и зоны не отрисовываются",
                    color = AssistColors.Warning,
                    fontSize = 9.sp,
                    lineHeight = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        if (noDataDetail != null && skRowWidth != null) {
            Box(
                modifier = Modifier
                    .widthIn(max = skRowWidth)
                    .assistChip()
                    .padding(horizontal = 8.dp, vertical = 5.dp),
            ) {
                Text(
                    text = noDataDetail,
                    color = AssistColors.TextSecondary,
                    fontSize = 9.5.sp,
                    lineHeight = 13.sp,
                )
            }
        }
    }
}

@Composable
private fun SingleLineCoordChip(
    text: String,
    textColor: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .assistChip()
            .padding(horizontal = 7.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = textColor,
            fontSize = 9.5.sp,
            lineHeight = 12.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun HangarBar(
    expanded: Boolean,
    onToggle: () -> Unit,
    cabinet: CabinetData,
    onSelectConfig: (String, String) -> Unit,
    onQuickEdit: (String, String) -> Unit,
    onOpenCabinet: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val topRounded = RoundedCornerShape(topStart = 17.dp, topEnd = 17.dp)
    val activeDrone = cabinet.drones.firstOrNull { it.id == cabinet.activeDroneId }
        ?: cabinet.drones.firstOrNull { it.priority }
        ?: cabinet.drones.firstOrNull()
    val activeConfig = activeDrone?.configurations?.firstOrNull { it.id == cabinet.activeConfigurationId }
        ?: activeDrone?.configurations?.firstOrNull()
    var expandedDroneId by remember { mutableStateOf<String?>(null) }
    var visibleDrones by remember { mutableStateOf(5) }
    Column(modifier = modifier.fillMaxWidth()) {
        AnimatedVisibility(
            visible = expanded,
            enter = slideInVertically { it / 2 } + fadeIn(),
            exit = slideOutVertically { it / 2 } + fadeOut(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 340.dp)
                    .shadow(10.dp, topRounded, clip = false)
                    .clip(topRounded)
                    .background(AssistColors.Panel)
                    .border(1.dp, AssistColors.Border, topRounded)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionLabel("АНГАР", Modifier.weight(1f))
                    Text(text = "СВЕРНУТЬ ▾", color = AssistColors.Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(8.dp))
                if (cabinet.drones.isEmpty()) {
                    Text(
                        text = "В ангаре пока пусто. Добавьте дрон в личном кабинете — он появится здесь, и его конфигурацию можно будет сделать активной.",
                        color = AssistColors.TextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                    )
                    Spacer(Modifier.height(8.dp))
                    ActionButton(text = "ОТКРЫТЬ ЛИЧНЫЙ КАБИНЕТ", onClick = onOpenCabinet, modifier = Modifier.fillMaxWidth())
                } else {
                    if (activeDrone != null && activeConfig != null) {
                        Text(text = "АКТИВНАЯ КОНФИГУРАЦИЯ", color = AssistColors.TextMuted, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "${activeDrone.name.ifBlank { "Дрон" }} · ${activeConfig.name.ifBlank { "без имени" }}",
                            color = AssistColors.TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(Modifier.height(4.dp))
                        CabinetReadinessView(CabinetReadiness.evaluate(activeConfig, activeDrone.type))
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ActionButton(text = "БЫСТРАЯ ПРАВКА", onClick = { onQuickEdit(activeDrone.id, activeConfig.id) }, modifier = Modifier.weight(1f))
                            ActionButton(text = "В КАБИНЕТ", onClick = onOpenCabinet, modifier = Modifier.weight(1f), selected = false)
                        }
                    } else if (activeDrone != null) {
                        InfoCallout("У дрона «${activeDrone.name.ifBlank { "Дрон" }}» нет конфигураций. Откройте личный кабинет и добавьте конфигурацию.", color = AssistColors.Warning)
                    }
                    Spacer(Modifier.height(10.dp))
                    SectionLabel("ДРОНЫ")
                    Spacer(Modifier.height(6.dp))
                    for (d in cabinet.drones.take(visibleDrones)) {
                        SettingsCard(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                if (d.configurations.size == 1) {
                                    onSelectConfig(d.id, d.configurations.first().id)
                                } else {
                                    expandedDroneId = if (expandedDroneId == d.id) null else d.id
                                }
                            },
                        ) {
                            Column(Modifier.fillMaxWidth()) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(text = d.name.ifBlank { "Дрон без названия" }, color = AssistColors.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                        Text(
                                            text = "${DroneType.label(d.type)} · конфигураций: ${d.configurations.size}" + (if (d.priority) " · приоритетный" else ""),
                                            color = AssistColors.TextMuted,
                                            fontSize = 10.sp,
                                        )
                                    }
                                    Text(text = if (expandedDroneId == d.id) "▾" else "›", color = AssistColors.Accent, fontSize = 16.sp)
                                }
                                if (expandedDroneId == d.id) {
                                    Spacer(Modifier.height(5.dp))
                                    if (d.configurations.isEmpty()) {
                                        Text(text = "Конфигураций нет — добавьте в личном кабинете.", color = AssistColors.Warning, fontSize = 10.5.sp)
                                    }
                                    for (cfg in d.configurations) {
                                        SettingsCard(modifier = Modifier.fillMaxWidth(), onClick = { onSelectConfig(d.id, cfg.id) }) {
                                            Column(Modifier.fillMaxWidth()) {
                                                Text(text = cfg.name.ifBlank { "Конфигурация" }, color = AssistColors.TextPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                                Spacer(Modifier.height(2.dp))
                                                CabinetReadinessView(CabinetReadiness.evaluate(cfg, d.type))
                                            }
                                        }
                                        Spacer(Modifier.height(4.dp))
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                    }
                    if (cabinet.drones.size > visibleDrones) {
                        ActionButton(text = "ПОКАЗАТЬ ЕЩЁ 5", onClick = { visibleDrones += 5 }, modifier = Modifier.fillMaxWidth(), selected = false)
                        Spacer(Modifier.height(6.dp))
                    }
                    ActionButton(text = "ОТКРЫТЬ ЛИЧНЫЙ КАБИНЕТ", onClick = onOpenCabinet, modifier = Modifier.fillMaxWidth(), selected = false)
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (expanded) {
                        // В раскрытом виде бар — часть единой сплошной шторки (без просвечивания карты).
                        Modifier
                            .background(AssistColors.Panel)
                            .border(1.dp, AssistColors.Border)
                    } else {
                        // В свёрнутом виде «АНГАР» — инструмент поверх карты, полупрозрачный.
                        Modifier.assistChip(topRounded)
                    },
                )
                .clickable(onClick = onToggle),
        ) {
            // Фон бара растянут под системную полосу жестов (edge-to-edge), белого разрыва нет.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = if (expanded) "▾" else "▴", color = AssistColors.Accent, fontSize = 12.sp)
                Spacer(Modifier.width(8.dp))
                Text(text = "АНГАР", color = AssistColors.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 2.sp)
                Spacer(Modifier.width(8.dp))
                Text(text = "дроны и конфигурации", color = AssistColors.TextMuted, fontSize = 10.sp)
            }
        }
    }
}

@Composable
private fun MessageBanner(
    text: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .assistChip()
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Text(
            text = text,
            color = AssistColors.TextPrimary,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ConnectionBadge(text: String, color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .assistChip(CircleShape)
            .padding(horizontal = 14.dp, vertical = 9.dp),
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 10.5.sp,
            lineHeight = 14.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.9.sp,
        )
    }
}

@Composable
private fun LoadingBadge(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .assistChip(CircleShape)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(modifier = Modifier.size(15.dp), color = AssistColors.Accent, strokeWidth = 2.dp)
        Spacer(Modifier.width(9.dp))
        Text(text = "ЗАГРУЗКА КАРТЫ…", color = AssistColors.TextSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.9.sp)
    }
}
