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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.assistpilot.app.data.AppRepository
import ru.assistpilot.app.data.FlightRegion
import ru.assistpilot.app.geo.LatLon
import ru.assistpilot.app.geo.Sk42Converter
import ru.assistpilot.app.gps.GpsTracker
import ru.assistpilot.app.layers.LayerFormat
import ru.assistpilot.app.offline.OfflineDownloadCoordinator
import ru.assistpilot.app.offline.OfflinePolicy
import ru.assistpilot.app.offline.OfflineRegionRecord
import ru.assistpilot.app.offline.OfflineStatus
import ru.assistpilot.app.security.PinState
import ru.assistpilot.app.ui.theme.AssistColors
import kotlin.math.roundToInt

@Composable
fun FlightsApp(repo: AppRepository) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var gpsEnabled by remember { mutableStateOf(repo.prefs.gpsEnabled) }
    var basePoint by remember { mutableStateOf(LatLon(repo.prefs.lastRegionLat, repo.prefs.lastRegionLon)) }
    var elevationQuery by remember { mutableStateOf(basePoint) }
    var zoom by remember { mutableDoubleStateOf(repo.prefs.lastZoom) }
    var elevation by remember { mutableStateOf<Double?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var settingsOpen by remember { mutableStateOf(false) }
    var offlineOpen by remember { mutableStateOf(false) }
    var securityOpen by remember { mutableStateOf(false) }
    var regionOpen by remember { mutableStateOf(false) }
    var pinState by remember { mutableStateOf(repo.pinManager.state()) }
    var unlocked by remember { mutableStateOf(!repo.pinManager.state().enabled) }
    var importMessages by remember { mutableStateOf<List<Pair<Boolean, String>>>(emptyList()) }
    var highlightedChip by remember { mutableStateOf<String?>(null) }
    var hangarExpanded by remember { mutableStateOf(false) }
    var selectedRegionCode by remember { mutableStateOf(repo.prefs.selectedRegionCode) }
    var demoOfferRegion by remember { mutableStateOf<FlightRegion?>(null) }
    var regionPromptShown by remember { mutableStateOf(false) }
    var isOnline by remember { mutableStateOf(isNetworkConnected(context)) }
    var mapTimedOut by remember { mutableStateOf(false) }
    val offlineRegions by repo.offlineRegions.collectAsState()
    val layers by repo.layers.collectAsState()
    val controller = remember { FlightsMapController() }
    val coordinator = remember { OfflineDownloadCoordinator(context, repo) }
    val gpsTracker = remember { GpsTracker(context) }
    val regionName = repo.regions.firstOrNull { it.code == selectedRegionCode }?.name
    val regionSelected = selectedRegionCode != null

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
            message = "GPS включён: базовая точка подтягивается к координатам GPS"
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
            if (!gpsEnabled) basePoint = p
            zoom = z
        }
        controller.onCameraIdle = { p, z ->
            if (!gpsEnabled) {
                basePoint = p
                elevationQuery = p
                repo.prefs.lastRegionLat = p.lat
                repo.prefs.lastRegionLon = p.lon
                repo.prefs.lastZoom = z
            }
        }
        controller.onStyleError = { message = "Карта: $it" }
    }

    LaunchedEffect(gpsEnabled) {
        if (gpsEnabled) {
            val started = gpsTracker.start { lat, lon ->
                val p = LatLon(lat, lon)
                basePoint = p
                elevationQuery = p
                controller.moveTo(lat, lon, null, animate = true)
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
        "#" + layers.joinToString("|") { "${it.id}:${it.visible}:${it.format}:${it.addedAt}" }
    LaunchedEffect(elevationQuery, regionSelected, demVersion) {
        if (!regionSelected) {
            elevation = null
        } else {
            val p = elevationQuery
            elevation = withContext(Dispatchers.IO) { repo.elevationAt(p.lat, p.lon) }
        }
    }

    fun toggleGps() {
        if (gpsEnabled) {
            gpsEnabled = false
            repo.prefs.gpsEnabled = false
            gpsTracker.stop()
            message = "GPS выключен — ручная наводка (базовая точка = прицел)"
        } else {
            if (gpsTracker.hasPermission()) {
                repo.prefs.gpsEnabled = true
                gpsEnabled = true
                message = "GPS включён: базовая точка подтягивается к координатам GPS"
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
                val logoMax = (maxWidth - 10.dp - 10.dp - 134.dp - 8.dp).coerceIn(70.dp, 190.dp)

                FlightsMapView(controller, basePoint.lat, basePoint.lon, zoom, Modifier.fillMaxSize())
                MapOverlays(controller, layers, repo, Modifier.fillMaxSize(), showZones = regionSelected)

                Reticle(Modifier.align(Alignment.Center))

                BrandPlaque(
                    logoTextMaxWidth = logoMax,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .statusBarsPadding()
                        .padding(start = 10.dp, top = 6.dp),
                )

                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(end = 10.dp, top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    RoundChipButton(onClick = { settingsOpen = true }, contentDescription = "Настройки") {
                        SettingsGlyph()
                    }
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
                }

                Column(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    RoundChipButton(
                        onClick = {
                            highlightedChip = "radius"
                            message = "РАЗДЕЛ В РАЗРАБОТКЕ · чип «Радиус» появится в В3а"
                        },
                        contentDescription = "Радиус",
                        active = highlightedChip == "radius",
                    ) {
                        RadiusGlyph(if (highlightedChip == "radius") AssistColors.Accent else AssistColors.TextSecondary)
                    }
                    RoundChipButton(
                        onClick = {
                            highlightedChip = "trajectory"
                            message = "РАЗДЕЛ В РАЗРАБОТКЕ · чип «Траектория» появится в В3а"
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
                    elevation = elevation,
                    regionSelected = regionSelected,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .navigationBarsPadding()
                        .padding(end = 10.dp, bottom = 56.dp),
                )

                HangarBar(
                    expanded = hangarExpanded,
                    onToggle = { hangarExpanded = !hangarExpanded },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )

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
                        MessageBanner(text, borderColor = AssistColors.Warning.copy(alpha = 0.6f))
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
                                bottom = if (hangarExpanded) 330.dp else 60.dp,
                            ),
                    ) {
                        MessageBanner(text)
                    }
                }
            }

            if (settingsOpen) {
                AssistSettingsSheet(
                    repo = repo,
                    regionName = regionName,
                    pinEnabled = pinState.enabled,
                    onDismiss = { settingsOpen = false },
                    onOpenOffline = { offlineOpen = true },
                    onOpenSecurity = { securityOpen = true },
                    onOpenRegion = { regionOpen = true },
                    onMessage = { message = it },
                )
            }
            if (offlineOpen) {
                OfflineMapsSheet(
                    repo = repo,
                    coordinator = coordinator,
                    basePoint = basePoint,
                    importMessages = importMessages,
                    onDismiss = { offlineOpen = false },
                    onPickFiles = { filePicker.launch(arrayOf("*/*")) },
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
                DemoOfferDialog(
                    region = region,
                    canDownload = coordinator.canDownloadNow(),
                    onLater = { demoOfferRegion = null },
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
    onLater: () -> Unit,
    onAccept: () -> Unit,
) {
    Dialog(onDismissRequest = onLater) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = AssistColors.Panel,
            border = BorderStroke(1.dp, AssistColors.BorderBright.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp)) {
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
                    text = "Загрузить демо-участок вокруг выбранного центра? Центр: ${region.center} " +
                        "(${"%.4f".format(region.lat)}, ${"%.4f".format(region.lon)}), радиус 10 км, зумы 5–16, " +
                        "вектор + DEM (DEM обязателен). Скачивание только по Wi-Fi.",
                    color = AssistColors.TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                )
                Spacer(Modifier.height(8.dp))
                InfoCallout(
                    if (canDownload) "Wi-Fi подключён — демо-участок можно загрузить сейчас."
                    else "Wi-Fi сейчас нет: демо-участок будет создан в статусе «ожидает Wi-Fi» и загрузится после подключения (кнопка «Повторить»).",
                    color = if (canDownload) AssistColors.Safe else AssistColors.Warning,
                )
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionButton(text = "ПОЗЖЕ", onClick = onLater, modifier = Modifier.weight(1f), selected = false)
                    ActionButton(text = "ЗАГРУЗИТЬ ДЕМО-УЧАСТОК", onClick = onAccept, modifier = Modifier.weight(1.6f))
                }
            }
        }
    }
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
private fun CoordWindow(label: String, value: String, note: String) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(AssistColors.Panel.copy(alpha = 0.88f))
            .border(1.dp, AssistColors.Border.copy(alpha = 0.85f), RoundedCornerShape(12.dp))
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
    elevation: Double?,
    regionSelected: Boolean,
    modifier: Modifier = Modifier,
) {
    val sk = remember(point) { Sk42Converter.toSk42(point) }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        CoordWindow(label = "WGS-84", value = point.formatWgs84(), note = "широта, долгота · 6 знаков")
        CoordWindow(
            label = "СК-42 · ЗОНА ${sk.zone}",
            value = "X ${formatMeters(sk.xMeters)} м · Y ${formatMeters(sk.yMeters)} м",
            note = "зональная СК-42, метры",
        )
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(AssistColors.Panel.copy(alpha = 0.88f))
                .border(1.dp, AssistColors.Border.copy(alpha = 0.85f), RoundedCornerShape(12.dp))
                .padding(horizontal = 10.dp, vertical = 5.dp),
        ) {
            Text(
                text = when {
                    !regionSelected -> "ВЫСОТА (DEM): нет данных — регион не выбран"
                    elevation != null -> "ВЫСОТА (DEM): ${elevation.roundToInt()} м"
                    else -> "ВЫСОТА (DEM): нет данных"
                },
                color = if (regionSelected && elevation != null) AssistColors.Safe else AssistColors.TextMuted,
                fontSize = 10.sp,
                lineHeight = 13.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.6.sp,
            )
        }
        if (!regionSelected) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(AssistColors.Panel.copy(alpha = 0.88f))
                    .border(1.dp, AssistColors.Warning.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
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
    }
}

@Composable
private fun HangarBar(
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth().navigationBarsPadding()) {
        AnimatedVisibility(
            visible = expanded,
            enter = slideInVertically { it / 2 } + fadeIn(),
            exit = slideOutVertically { it / 2 } + fadeOut(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 300.dp)
                    .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                    .background(AssistColors.Panel.copy(alpha = 0.96f))
                    .border(1.dp, AssistColors.Border, RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionLabel("АНГАР", Modifier.weight(1f))
                    Text(text = "СВЕРНУТЬ ▾", color = AssistColors.Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(8.dp))
                Text(text = "Личный кабинет: дроны и конфигурации", color = AssistColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Раздел в разработке. Волна В2: список дронов из личного кабинета; тап по дрону подтянет его конфигурацию на главный экран как активную.",
                    color = AssistColors.TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                )
                Spacer(Modifier.height(10.dp))
                InfoCallout("Пока в ангаре пусто. Активная конфигурация появится после В2.")
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp)
                .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                .background(AssistColors.Panel.copy(alpha = 0.94f))
                .border(1.dp, AssistColors.BorderBright.copy(alpha = 0.55f), RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                .clickable(onClick = onToggle),
            contentAlignment = Alignment.Center,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(text = if (expanded) "▾" else "▴", color = AssistColors.Accent, fontSize = 12.sp)
                Spacer(Modifier.width(8.dp))
                Text(text = "АНГАР", color = AssistColors.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 2.sp)
                Spacer(Modifier.width(8.dp))
                Text(text = "личный кабинет · В2", color = AssistColors.TextMuted, fontSize = 10.sp)
            }
        }
    }
}

@Composable
private fun MessageBanner(
    text: String,
    modifier: Modifier = Modifier,
    borderColor: Color = AssistColors.Accent.copy(alpha = 0.45f),
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(AssistColors.PanelElevated.copy(alpha = 0.96f))
            .border(1.dp, borderColor, RoundedCornerShape(16.dp))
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
            .clip(RoundedCornerShape(50))
            .background(AssistColors.Panel.copy(alpha = 0.92f))
            .border(1.dp, color.copy(alpha = 0.6f), RoundedCornerShape(50))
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
            .clip(RoundedCornerShape(50))
            .background(AssistColors.Panel.copy(alpha = 0.9f))
            .border(1.dp, AssistColors.Border, RoundedCornerShape(50))
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(modifier = Modifier.size(15.dp), color = AssistColors.Accent, strokeWidth = 2.dp)
        Spacer(Modifier.width(9.dp))
        Text(text = "ЗАГРУЗКА КАРТЫ…", color = AssistColors.TextSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.9.sp)
    }
}
