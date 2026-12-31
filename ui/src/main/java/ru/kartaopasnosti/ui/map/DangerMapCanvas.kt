package ru.kartaopasnosti.ui.map

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.pow
import kotlin.math.ceil
import ru.kartaopasnosti.ui.components.earlyWarningVisualStyle
import ru.kartaopasnosti.ui.theme.DangerColors
import ru.kartaopasnosti.ui.regions.selectedRegionHighlightCodes

private data class RasterRequest(
    val key: MapRasterKey,
    val basePose: CameraPose,
    val marginPx: Int,
    val model: MapCameraModel,
    val width: Int,
    val height: Int,
)

private data class TileScheduleInput(
    val model: MapCameraModel?,
    val pose: CameraPose?,
    val busy: Boolean,
)

/** 2Б-29 D4: отдельный кадр dynamic-оверлеев; старый держится до готовности нового. */
private data class OverlayFrame(
    val active: VectorOverlayLayer?,
    val early: VectorOverlayLayer?,
    val selection: VectorOverlayLayer?,
) {
    fun recycle() {
        active?.recycle()
        early?.recycle()
        selection?.recycle()
    }
}

/** Оверлеи рендерятся в 1/3 разрешении; запас — 50% viewport на сторону (100% суммарно). */
private const val OVERLAY_DOWNSAMPLE: Int = 3
/** Лёгкий слой трасс: 1/4 разрешения даёт запас по времени D3 при 1–3 выбранных трассах. */
private const val ROUTE_HIGHLIGHT_DOWNSAMPLE: Int = 4

/**
 * Регионы, которым положена тревожная заливка/пульс. monitored относится только
 * к базовому мониторингу и исходной заливке; активная тревога подсвечивает
 * геометрию любого региона из regions.json, включая ДНР, ЛНР, Херсонскую и Запорожскую.
 */
internal fun activeHighlightRegionCodes(
    activeRegionCodes: List<String>,
    knownRegionCodes: Collection<String>,
): List<String> {
    val known = knownRegionCodes.toHashSet()
    return activeRegionCodes.distinct().filter { it in known }
}

/**
 * Интерактивная офлайн-карта: полигоны регионов, сетка параллелей и меридианов,
 * пульсирующая красная заливка активных регионов и подписи-маячки.
 *
 * Отрисовка полностью локальная: координаты уже спроецированы в [WorldMap],
 * пути кэшируются в мировых координатах и переиспользуются при каждом кадре.
 */
@Composable
fun DangerMapCanvas(
    world: WorldMap,
    camera: MapCameraState,
    activeRegionCodes: List<String>,
    selectedRegionCodes: List<String> = emptyList(),
    cityMarkers: List<CityHotPoint>,
    onUserGesture: () -> Unit,
    modifier: Modifier = Modifier,
    earlyRegionCodes: List<String> = emptyList(),
    onMapTouchStart: () -> Unit = {},
    onMapTouchEnd: () -> Unit = {},
    roads: FederalRoads? = null,
    selectedRouteRefs: List<String> = emptyList(),
    routeFocusRef: String? = null,
    onRoadTap: (String) -> Unit = {},
    onRoadLineTap: (String) -> Unit = {},
    onMapEmptyTap: () -> Unit = {},
    settlements: CityDirectory? = null,
    cityBoundaries: CityBoundaries? = null,
    rivers: Rivers? = null,
    onCityTap: (CityTapTarget) -> Unit = {},
    onRiverTap: (String) -> Unit = {},
    onRegionTap: (String) -> Unit = {},
    regionCardHighlightCode: String? = null,
    uiExclusionRects: List<LabelRect> = emptyList(),
    roadsLayerEnabled: Boolean = true,
    riversLayerEnabled: Boolean = true,
    highlightedCityId: String? = null,
    highlightedCityUntilElapsed: Long = 0L,
) {
    val regionPaths = remember(world) {
        world.regions.associate { region -> region.code to buildRegionPath(region) }
    }
    val activeHighlightCodes = remember(activeRegionCodes, world) {
        activeHighlightRegionCodes(activeRegionCodes, world.regions.map { it.code })
    }
    val activeShapes = remember(activeHighlightCodes, world) {
        activeHighlightCodes.mapNotNull { world.region(it) }
    }
    val earlyHighlightCodes = remember(earlyRegionCodes, world) {
        activeHighlightRegionCodes(earlyRegionCodes, world.regions.map { it.code })
    }
    val earlyWarningStyle = remember { earlyWarningVisualStyle() }
    val partLabels = remember(activeShapes) {
        activeShapes.flatMap { region -> polygonPartLabels(region) }
    }
    val selectedHighlightCodes = remember(selectedRegionCodes, regionPaths) {
        selectedRegionHighlightCodes(selectedRegionCodes, regionPaths.keys)
    }
    val projectedRoads = remember(roads, roadsLayerEnabled) {
        if (roadsLayerEnabled) roads?.let(RoadGeometry::project) else null
    }
    // 2Б-29: base-растр больше не содержит dynamic-оверлеев и не зависит от событий/выбора,
    // поэтому пересобирается только при смене базовых данных/слоёв.
    val staticRasterEpoch = remember(world, cityBoundaries, rivers, roads, roadsLayerEnabled, riversLayerEnabled) {
        listOf(world, cityBoundaries, rivers, roads, roadsLayerEnabled, riversLayerEnabled)
            .fold(17) { acc, value -> 31 * acc + (value?.hashCode() ?: 0) }
    }
    val roadBadgeHits = remember { RoadBadgeHitRegistry() }
    // Отметка времени тапа по линии — только для замера D3 (не состояние Compose).
    val routeTapClock = remember { longArrayOf(0L) }
    val routeScope = rememberCoroutineScope()
    val routeRenderDispatcher = remember {
        Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "KartaRouteRender").apply {
                isDaemon = true
                priority = Thread.NORM_PRIORITY + 2
            }
        }.asCoroutineDispatcher()
    }
    DisposableEffect(routeRenderDispatcher) {
        onDispose { routeRenderDispatcher.close() }
    }
    val cityLabelHits = remember { CityLabelHitRegistry() }
    val regionLabelHits = remember { RegionLabelHitRegistry() }
    val landFills = remember {
        listOf(
            Color(0xFF122A3E),
            Color(0xFF10273A),
            Color(0xFF142D42),
            Color(0xFF11293D),
        )
    }

    val infiniteTransition = rememberInfiniteTransition(label = "Пульс активных регионов")
    val pulseState = infiniteTransition.animateFloat(
        initialValue = 0.12f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "Яркость красной заливки",
    )
    val markerPulseState = infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "Пульс городских маркеров",
    )
    val currentOnUserGesture by rememberUpdatedState(onUserGesture)
    val currentOnMapTouchStart by rememberUpdatedState(onMapTouchStart)
    val currentOnMapTouchEnd by rememberUpdatedState(onMapTouchEnd)
    val currentRoads by rememberUpdatedState(projectedRoads)
    val currentOnRoadTap by rememberUpdatedState(onRoadTap)
    val currentOnRoadLineTap by rememberUpdatedState(onRoadLineTap)
    val currentOnMapEmptyTap by rememberUpdatedState(onMapEmptyTap)
    val currentOnCityTap by rememberUpdatedState(onCityTap)
    val currentSelectedRouteRefs by rememberUpdatedState(selectedRouteRefs)
    val currentRivers by rememberUpdatedState(if (riversLayerEnabled) rivers else null)
    val currentOnRiverTap by rememberUpdatedState(onRiverTap)
    val currentOnRegionTap by rememberUpdatedState(onRegionTap)
    val rasterDensity = LocalDensity.current.density
    // Правка 24: рендер статического bitmap — только в фоне (Dispatchers.Default).
    // В draw-фазе читаются лишь эти два state-слоя; во время фонового рендера
    // продолжает рисоваться прежний слой, трансформированный в текущую позу.
    var rasterLayer by remember { mutableStateOf<RasterLayer?>(null) }
    var shownRasterRequest by remember { mutableStateOf<RasterRequest?>(null) }
    // Правка 25 / Д-23: фоновый рендер и кроссфейд подмены (≤120 мс).
    val renderDispatcher = remember { Dispatchers.Default.limitedParallelism(1) }
    var outgoingRaster by remember { mutableStateOf<RasterLayer?>(null) }
    // Этап 2а: буфер рек живёт отдельно от базового растра. Его владение
    // привязано к тумблеру: OFF сразу recycle()+null (никакой маски/Path в памяти),
    // ON восстанавливает буфер лениво для уже показанного base-pose.
    var riverMask by remember { mutableStateOf<RiverMask?>(null) }
    var riverMaskSource by remember { mutableStateOf<Rivers?>(null) }
    var outgoingRiver by remember { mutableStateOf<RiverMask?>(null) }
    val rasterFade = remember { Animatable(1f) }
    // 2Б-30: реки перенесены в тайловый слой с порогом 70%; старый полноэкранный
    // RiverMask больше не рендерится и не рисуется (иначе реки были бы видны ниже порога).
    val riverOverlayEnabled = false
    // F14F: тайловый слой статической базы. Один кеш и один фоновый воркер на Canvas.
    // Постановка задач — только после остановки жеста/анимации (+180 мс); во время
    // жеста отображаемый бакет/LOD заморожен, прежний растр остаётся fallback'ом.
    var mapTouching by remember { mutableStateOf(false) }
    var displayedTileBucket by remember { mutableStateOf<Int?>(null) }
    var tileRefreshTick by remember { mutableStateOf(0) }
    val tileLandFillArgb = remember(landFills) { landFills.map { it.toArgb() } }
    val tileSnapshotEpoch = remember(staticRasterEpoch, settlements) {
        31 * staticRasterEpoch + (settlements?.hashCode() ?: 0)
    }
    val tileScene = remember(
        world, projectedRoads, cityBoundaries, settlements, rasterDensity,
        roadsLayerEnabled, rivers, riversLayerEnabled, tileLandFillArgb,
    ) {
        buildTileScene(
            world = world,
            projectedRoads = projectedRoads,
            cityBoundaries = cityBoundaries,
            settlements = settlements,
            landFillColors = tileLandFillArgb,
            monitoredOutlineColor = DangerColors.LandOutline.copy(alpha = 0.78f).toArgb(),
            unmonitoredFillColor = DangerColors.UnmonitoredFill.copy(alpha = 0.10f).toArgb(),
            unmonitoredOutlineColor = DangerColors.UnmonitoredOutline.copy(alpha = 0.86f).toArgb(),
            density = rasterDensity,
            roadColor = android.graphics.Color.argb(122, 0x8F, 0xA8, 0xBC),
            cityFillColor = android.graphics.Color.argb(20, 0x8F, 0xA8, 0xBC),
            cityOutlineColor = android.graphics.Color.argb(148, 0x8F, 0xA8, 0xBC),
            borderShadowColor = DangerColors.StateBorderShadow.toArgb(),
            borderColor = DangerColors.StateBorder.toArgb(),
            roadsLayerEnabled = roadsLayerEnabled,
            rivers = rivers,
            riversLayerEnabled = riversLayerEnabled,
        )
    }
    val tileMoscowBounds = remember(world) { moscowDenseBounds(world) }
    val tileModelState = rememberUpdatedState(camera.model)
    val tileSceneState = rememberUpdatedState(tileScene)
    val tileMoscowState = rememberUpdatedState(tileMoscowBounds)
    val tileCache = remember {
        val mainHandler = Handler(Looper.getMainLooper())
        TileCache<Bitmap>(
            budgetBytes = TILE_CACHE_BUDGET_BYTES,
            sizeOf = { bitmap -> bitmap.allocationByteCount.toLong() },
            onEvict = { bitmap ->
                // Кадр/рендер-поток могли ещё читать вытесненный bitmap: отложенный recycle.
                mainHandler.postDelayed(
                    { if (!bitmap.isRecycled) bitmap.recycle() },
                    TILE_RECYCLE_GRACE_MS,
                )
            },
        )
    }
    val tileRenderWorker = remember(tileCache) {
        TileRenderWorker(
            queue = TileRenderQueue(),
            cache = tileCache,
            // Production-seam: фоновый поток вызывает боевой renderTile (512×512 ARGB,
            // culling + DP) по канонической позе бакета; ключ тайла не содержит позу камеры.
            render = { task ->
                val model = tileModelState.value
                    ?: throw IllegalStateException("tile model is not configured")
                val scene = tileSceneState.value
                val bucket = task.key.zoomBucket
                val downsample = task.key.level.downsample
                val canonicalPose = tileCanonicalPose(scene.worldBounds, bucket)
                val projection = TileProjection { x, y ->
                    val screen = model.worldToScreen(MapPoint(x.toDouble(), y.toDouble()), canonicalPose)
                    floatArrayOf(screen.x / downsample, screen.y / downsample)
                }
                val startedAt = SystemClock.elapsedRealtime()
                val rendered = renderTile(
                    shapes = scene.shapesFor(
                        bucketLogZoom = rasterBaseLogZoom(bucket),
                        // 2Б-27: дороги попадают в тайл только на крайнем зуме.
                        includeRoads = roadsVisibleForTileBucket(bucket),
                        includeRivers = riversVisibleForTileBucket(bucket),
                    ),
                    originX = task.originX,
                    originY = task.originY,
                    level = task.key.level,
                    projection = projection,
                    backgroundColor = android.graphics.Color.BLACK,
                    config = Bitmap.Config.RGB_565,
                )
                val elapsed = SystemClock.elapsedRealtime() - startedAt
                val center = model.screenToWorld(
                    (task.originX + TILE_SIZE_PX / 2f) * downsample,
                    (task.originY + TILE_SIZE_PX / 2f) * downsample,
                    canonicalPose,
                )
                val dense = tileMoscowState.value?.let { bounds ->
                    center.x in bounds.minX..bounds.maxX && center.y in bounds.minY..bounds.maxY
                } == true
                TilePerfLog.tile(
                    task = task,
                    zone = if (dense) "MSK" else "RARE",
                    elapsedMs = elapsed,
                    stats = rendered.second,
                    bitmapBytes = rendered.first.allocationByteCount.toLong(),
                )
                rendered.first
            },
            onUnpublished = { _, bitmap -> if (!bitmap.isRecycled) bitmap.recycle() },
        )
    }
    LaunchedEffect(tileRenderWorker) {
        tileRenderWorker.start()
    }
    LaunchedEffect(tileRenderWorker) {
        while (true) {
            delay(TILE_REFRESH_INTERVAL_MS)
            if (displayedTileBucket != null) tileRefreshTick++
        }
    }
    LaunchedEffect(tileRenderWorker) {
        while (true) {
            delay(1_000L)
            TilePerfLog.cache(tileCache.size, tileCache.bytes, displayedTileBucket)
        }
    }
    LaunchedEffect(camera, world, tileScene, tileSnapshotEpoch) {
        snapshotFlow {
            TileScheduleInput(
                model = camera.model,
                pose = camera.pose,
                // 2Б-29 D2: gating только по касанию. Анимация камеры НЕ блокирует
                // дотачку: поток поз меняет collectLatest, и через 180 мс после
                // последнего кадра анимации автоматически ставятся PROGRESSIVE+EXACT.
                busy = mapTouching,
            )
        }.collectLatest { input ->
            val model = input.model
            val pose = input.pose
            if (model == null || pose == null) return@collectLatest
            if (input.busy) {
                // Касание: новые задания не ставим. Уже поставленные задачи
                // доигрываются (текущий тайл не прерываем); устаревшие отменит
                // планировщик после остановки, когда станет известен новый бакет/окно.
                return@collectLatest
            }
            delay(TILE_IDLE_DEBOUNCE_MS)
            val bucket = rasterZoomBucket(pose.logZoom)
            // B5: смена отображаемого бакета/LOD — только после остановки жеста/анимации.
            displayedTileBucket = bucket
            TilePerfLog.pose(pose.logZoom, pose.centerX, pose.centerY, model.width, model.height, bucket)
            val roadsVisible = roadsVisibleForTileBucket(bucket)
            if (!roadsVisible) {
                // Ниже порога дорожные тайлы (бакеты ≥ порога) выгружаются из кеша.
                tileCache.removeWhere { key -> rasterBaseLogZoom(key.zoomBucket) >= ROADS_VISIBLE_LOG_ZOOM }
            }
            TilePerfLog.roads(bucket, roadsVisible, if (roadsVisible) tileScene.roadShapes.size else 0)
            val riversVisible = riversVisibleForTileBucket(bucket)
            if (!riversVisible) {
                // 2Б-30: ниже 70% речные тайлы (бакеты ≥ порога рек) выгружаются из кеша.
                tileCache.removeWhere { key -> rasterBaseLogZoom(key.zoomBucket) >= RIVERS_VISIBLE_LOG_ZOOM }
            }
            TilePerfLog.rivers(bucket, riversVisible, if (riversVisible) tileScene.riverShapes.size else 0)
            val window = visibleTileWindow(model, pose, world.bounds, bucket)
            val visible = window.coords(0)
            val withRing = window.coords(1)
            val centerCol = (window.minCol + window.maxCol) / 2
            val centerRow = (window.minRow + window.maxRow) / 2
            val allowed = HashSet<TileKey>(withRing.size * 2)
            for (coord in withRing) {
                allowed += tileKeyFor(tileSnapshotEpoch, TileLayerKind.BASE, bucket, GfxQuality.PROGRESSIVE, coord)
            }
            for (coord in visible) {
                allowed += tileKeyFor(tileSnapshotEpoch, TileLayerKind.BASE, bucket, GfxQuality.EXACT, coord)
            }
            tileRenderWorker.cancelStale(allowed)
            tileCache.retainWindow(withRing, ring = 0)
            val visibleSet = visible.toHashSet()
            // B2/B4: PROGRESSIVE на видимые +1 кольцо; готовые ключи не перерендериваются.
            for (coord in withRing) {
                val progressiveKey = tileKeyFor(tileSnapshotEpoch, TileLayerKind.BASE, bucket, GfxQuality.PROGRESSIVE, coord)
                val exactKey = tileKeyFor(tileSnapshotEpoch, TileLayerKind.BASE, bucket, GfxQuality.EXACT, coord)
                if (tileCache.peek(progressiveKey) == null && tileCache.peek(exactKey) == null) {
                    tileRenderWorker.submit(
                        TileTask(
                            key = progressiveKey,
                            // 2Б-28 A2: видимые сейчас тайлы строго раньше кольца (+1).
                            priorityDistance = tilePriorityDistance(
                                centerCol, centerRow, coord, coord in visibleSet,
                            ),
                            originX = coord.col * TILE_SIZE_PX,
                            originY = coord.row * TILE_SIZE_PX,
                        ),
                    )
                }
            }
            // B4: EXACT для видимых тайлов; offset гарантирует, что сначала пройдёт весь
            // PROGRESSIVE-проход, затем точный. Готовый EXACT заменяет PROGRESSIVE в кадре
            // атомарно (draw выбирает EXACT-ключ, если он уже опубликован).
            for (coord in visible) {
                val exactKey = tileKeyFor(tileSnapshotEpoch, TileLayerKind.BASE, bucket, GfxQuality.EXACT, coord)
                if (tileCache.peek(exactKey) == null) {
                    tileRenderWorker.submit(
                        TileTask(
                            key = exactKey,
                            priorityDistance = tileDistanceToViewport(centerCol, centerRow, coord.col, coord.row) +
                                TILE_EXACT_PRIORITY_OFFSET,
                            originX = coord.col * TILE_SIZE_PX,
                            originY = coord.row * TILE_SIZE_PX,
                        ),
                    )
                }
            }
        }
    }
    DisposableEffect(tileRenderWorker, tileCache) {
        onDispose {
            tileRenderWorker.stop()
            tileCache.clear().forEach { bitmap -> if (!bitmap.isRecycled) bitmap.recycle() }
        }
    }
    // 2Б-29 D2/D4: dynamic-оверлеи (active/early/selection) больше не привязаны к base-растру.
    // Старый кадр оверлеев держится и рисуется под текущей матрицей камеры до готовности
    // нового; перерисовка запускается автоматически через 180 мс после остановки
    // анимации/жеста или смены zoomBucket, без ожидания тапа.
    var overlayFrame by remember { mutableStateOf<OverlayFrame?>(null) }
    var routeHighlightLayer by remember { mutableStateOf<VectorOverlayLayer?>(null) }
    var routeHighlightSelection by remember { mutableStateOf<List<String>>(emptyList()) }
    val dynamicOverlayHandler = remember { Handler(Looper.getMainLooper()) }
    fun recycleOverlayLater(layer: VectorOverlayLayer?) {
        if (layer == null) return
        dynamicOverlayHandler.postDelayed(
            { if (!layer.bitmap.isRecycled) layer.recycle() },
            TILE_RECYCLE_GRACE_MS,
        )
    }
    LaunchedEffect(
        camera, world, projectedRoads, activeHighlightCodes, earlyHighlightCodes,
        selectedHighlightCodes, regionCardHighlightCode,
    ) {
        snapshotFlow { Triple(camera.model, camera.pose, mapTouching) }
            .collectLatest { (model, pose, touching) ->
                if (model == null || pose == null || touching) return@collectLatest
                delay(TILE_IDLE_DEBOUNCE_MS)
                val bucket = rasterZoomBucket(pose.logZoom)
                val basePose = rasterBasePose(
                    bucket, pose.centerX, pose.centerY, model.overviewScale, world.bounds,
                )
                // Запас 50% viewport на сторону (100% суммарно) + downsample 1/3:
                // обратный зум не выходит за край заливки, память остаётся в бюджете.
                val overlayMargin = maxOf(model.width, model.height).toInt() / 2
                val next = withContext(Dispatchers.Default) {
                    OverlayFrame(
                        active = StaticMapRasterRenderer.renderVectorOverlay(
                            width = model.width.toInt(),
                            height = model.height.toInt(),
                            density = rasterDensity,
                            model = model,
                            pose = basePose,
                            world = world,
                            regionCodes = activeHighlightCodes,
                            fillColor = DangerColors.Danger.copy(alpha = 1f).toArgb(),
                            strokeColor = DangerColors.DangerBright.copy(alpha = 1f).toArgb(),
                            strokeDp = 1.8f,
                            marginPx = overlayMargin,
                            downsample = OVERLAY_DOWNSAMPLE,
                        ),
                        early = StaticMapRasterRenderer.renderVectorOverlay(
                            width = model.width.toInt(),
                            height = model.height.toInt(),
                            density = rasterDensity,
                            model = model,
                            pose = basePose,
                            world = world,
                            regionCodes = earlyHighlightCodes,
                            fillColor = earlyWarningStyle.accent.copy(alpha = 1f).toArgb(),
                            strokeColor = earlyWarningStyle.gradientStart.copy(alpha = 1f).toArgb(),
                            strokeDp = 1.5f,
                            marginPx = overlayMargin,
                            downsample = OVERLAY_DOWNSAMPLE,
                        ),
                        selection = StaticMapRasterRenderer.renderSelectionOverlay(
                            width = model.width.toInt(),
                            height = model.height.toInt(),
                            density = rasterDensity,
                            model = model,
                            pose = basePose,
                            world = world,
                            selectedRegionCodes = selectedHighlightCodes,
                            regionCardHighlightCode = regionCardHighlightCode,
                            selectedOutlineColor = DangerColors.SelectedRegionOutline.toArgb(),
                            cardShadowColor = android.graphics.Color.argb(235, 6, 16, 26),
                            cardColor = RegionCardBoundaryYellow.toArgb(),
                            marginPx = overlayMargin,
                            downsample = OVERLAY_DOWNSAMPLE,
                        ),
                    )
                }
                val old = overlayFrame
                overlayFrame = next
                old?.let { frame ->
                    dynamicOverlayHandler.postDelayed(
                        { frame.recycle() },
                        TILE_RECYCLE_GRACE_MS,
                    )
                }
            }
    }
    // 2Б-29 D3 / мультивыбор: выбранные трассы — отдельный лёгкий слой вне тайловой
    // очереди и вне пересборки base/active/early overlay. Рендерятся только выбранные
    // полилинии; обычные дороги остаются в тайлах по порогу 80%.
    suspend fun publishRouteHighlight(
        model: MapCameraModel,
        pose: CameraPose,
        fitRoutePose: Boolean,
        refsOverride: List<String>? = null,
    ) {
        val selected = (refsOverride ?: selectedRouteRefs).filter { it.isNotBlank() }.distinct()
        if (selected.isEmpty()) {
            val old = routeHighlightLayer
            routeHighlightLayer = null
            routeHighlightSelection = emptyList()
            recycleOverlayLater(old)
            return
        }
        // D3: при выборе из списка с анимацией камеры сразу рендерим в целевой позе;
        // тап по линии на карте (routeFocusRef=null) рендерится в текущей позе и не ждёт Zoom.
        val focusRef = routeFocusRef?.takeIf { it in selected }
        val routeBounds = if (fitRoutePose) {
            (focusRef ?: selected.firstOrNull())?.let { roads?.find(it)?.worldBounds() }
        } else null
        val basePose = if (routeBounds != null) model.fitRegion(routeBounds) else pose
        val overlayMargin = maxOf(model.width, model.height).toInt() / 2
        val currentLayer = routeHighlightLayer
        if (currentLayer != null && routeHighlightSelection == selected && currentLayer.basePose == basePose) {
            // Первый проход уже был в этой же позе/составе (fit-pose выбора из списка или
            // только что отрисованный тап). Повторная тяжёлая перерисовка не нужна: 0 мс.
            TilePerfLog.route(
                selected, focusRef, 0L, currentLayer.bitmap.allocationByteCount.toLong(), reused = true,
            )
            return
        }
        val startedAt = SystemClock.elapsedRealtime()
        val tapAt = routeTapClock[0]
        withContext(routeRenderDispatcher) {
            val rendered = StaticMapRasterRenderer.renderRouteHighlightOverlay(
                width = model.width.toInt(),
                height = model.height.toInt(),
                density = rasterDensity,
                model = model,
                pose = basePose,
                roads = projectedRoads,
                selectedRouteRefs = selected,
                roadShadowColor = android.graphics.Color.argb(235, 6, 19, 31),
                selectedRoadColor = SELECTED_ROAD_COLOR_ARGB.toInt(),
                marginPx = overlayMargin,
                downsample = ROUTE_HIGHLIGHT_DOWNSAMPLE,
            )
            val finishedAt = SystemClock.elapsedRealtime()
            // D3 финал: публикуем bitmap и снимаем метрику прямо в фоновом потоке.
            // Раньше ожидание возврата на main добавляло 350+ мс к видимой синей линии.
            val old = routeHighlightLayer
            routeHighlightLayer = rendered
            routeHighlightSelection = if (rendered != null) selected else emptyList()
            TilePerfLog.route(
                selected, focusRef,
                finishedAt - startedAt,
                rendered?.bitmap?.allocationByteCount?.toLong() ?: 0L,
                sinceTapMs = if (tapAt > 0L) SystemClock.uptimeMillis() - tapAt else null,
            )
            if (tapAt > 0L && routeTapClock[0] == tapAt) routeTapClock[0] = 0L
            if (old != null && old !== rendered) recycleOverlayLater(old)
        }
    }
    LaunchedEffect(selectedRouteRefs, routeFocusRef, projectedRoads, roads, camera.model, world) {
        val model = camera.model ?: return@LaunchedEffect
        val pose = camera.pose ?: return@LaunchedEffect
        // Немедленный отклик на выбор/снятие трассы (без ожидания анимации камеры).
        publishRouteHighlight(model, pose, fitRoutePose = routeFocusRef != null)
    }
    LaunchedEffect(selectedRouteRefs, routeFocusRef, projectedRoads, roads, camera.model, world) {
        val model = camera.model ?: return@LaunchedEffect
        // D3: без 180-мс debounce. Пока идёт касание/анимация — не рендерим; на первом
        // же кадре остановки перерисовываем crisp-слой сразу под текущую позу.
        snapshotFlow { Triple(camera.pose, mapTouching, camera.animationInProgress) }
            .drop(1)
            .collectLatest { (pose, touching, animating) ->
                if (pose == null || touching || animating) return@collectLatest
                publishRouteHighlight(model, pose, fitRoutePose = false)
            }
    }
    LaunchedEffect(
        camera, world, projectedRoads, rivers, cityBoundaries, settlements,
        rasterDensity, staticRasterEpoch, riversLayerEnabled,
    ) {
        // Отменённый на середине кроссфейд не должен навсегда оставить старый
        // bitmap в памяти/полупрозрачности (например, при быстром OFF→ON).
        outgoingRaster?.takeIf { it !== rasterLayer }?.recycle()
        outgoingRaster = null
        outgoingRiver?.takeIf { it !== riverMask }?.recycle()
        outgoingRiver = null
        rasterFade.snapTo(1f)
        snapshotFlow {
            val model = camera.model
            val pose = camera.pose
            if (model == null || pose == null) return@snapshotFlow null
            val zoomBucket = rasterZoomBucket(pose.logZoom)
            val (gridX, gridY) = rasterGridFor(
                zoomBucket, pose.centerX, pose.centerY, model.overviewScale,
            )
            val key = MapRasterKey(staticRasterEpoch, zoomBucket, gridX, gridY)
            // Р-26.1/догоняющий: 15% viewport X/Y — компромисс; 25% давал
            // непомерный ARGB bitmap. 15% перекрывает средний свайп и шаг сетки.
            val marginPx = if (zoomBucket <= 0) 0 else maxOf(
                RASTER_OVERSCAN_PX, ceil(model.width * 0.15).toInt(), ceil(model.height * 0.15).toInt(),
            )
            RasterRequest(
                key = key,
                basePose = rasterBasePose(
                    zoomBucket, pose.centerX, pose.centerY, model.overviewScale, world.bounds,
                ),
                marginPx = marginPx,
                model = model,
                width = model.width.toInt(),
                height = model.height.toInt(),
            )
        }.distinctUntilChanged().collect { request ->
            if (request == null) return@collect
            val sameShown = request.key == shownRasterRequest?.key
            if (!riversLayerEnabled) {
                // «Слой рек» ВЫКЛ: ни буфер, ни его Path-композит не хранятся.
                outgoingRiver?.recycle()
                outgoingRiver = null
                riverMask?.recycle()
                riverMask = null
                riverMaskSource = null
            }
            if (sameShown) {
                val base = rasterLayer
                val shown = shownRasterRequest
                if (riverOverlayEnabled && riversLayerEnabled && rivers != null && base != null && shown != null &&
                    (riverMask == null || riverMaskSource !== rivers)
                ) {
                    // Ленивое ON: base-растр не пересобираем, только буфер рек.
                    val restored = withContext(renderDispatcher) {
                        SoftwareRiverOverlayRenderer.render(
                            width = shown.width,
                            height = shown.height,
                            density = rasterDensity,
                            model = shown.model,
                            basePose = base.basePose,
                            rivers = rivers,
                            marginPx = base.marginPx,
                        )
                    }
                    riverMask?.recycle()
                    riverMask = restored
                    riverMaskSource = restored?.let { rivers }
                }
                return@collect
            }
            // F14F: первый растр эпохи остаётся замороженным fallback'ом; смена бакета
            // внутри той же эпохи обслуживается тайлами, без пересборки полного растра.
            if (shownRasterRequest?.key?.snapshotEpoch == request.key.snapshotEpoch) return@collect
            val landFillsArgb = landFills.map { it.toArgb() }
            fun renderLayer(target: RasterPrefetchTarget? = null, source: RasterRequest = request): RasterLayer? {
                val pose = target?.basePose ?: source.basePose
                val margin = target?.marginPx ?: source.marginPx
                val base = StaticMapRasterRenderer.render(
                    source.width, source.height, rasterDensity, source.model, pose, world,
                    landFillsArgb,
                    DangerColors.LandOutline.copy(alpha = 0.78f).toArgb(),
                    DangerColors.UnmonitoredFill.copy(alpha = 0.10f).toArgb(),
                    DangerColors.UnmonitoredOutline.copy(alpha = 0.86f).toArgb(),
                    projectedRoads, cityBoundaries, settlements,
                    false, // 2Б-27: дороги — только в тайлах при zoom ≥ порога; base-растр их не содержит
                    android.graphics.Color.argb(122, 0x8F, 0xA8, 0xBC),
                    DangerColors.StateBorderShadow.toArgb(),
                    DangerColors.StateBorder.toArgb(),
                    marginPx = margin,
                ) ?: return null
                // F12 (2Б-27): все динамические vector-слои — в прозрачные offscreen Bitmap.
                // В основном Canvas для них остаётся только drawImage.
                // 2Б-29: base-растр без dynamic-оверлеев; они живут в отдельном OverlayFrame
                // и перерисовываются автоматически после остановки камеры/жеста.
                return RasterLayer(
                    bitmap = base,
                    basePose = pose,
                    marginPx = margin,
                    downsample = RASTER_STATIC_DOWNSAMPLE,
                )
            }
            // A-4.1: рендер только на фоновом однопоточном диспетчере; UI-поток не ждёт.
            val readyBase = withContext(renderDispatcher) { renderLayer() } ?: return@collect
            // Реки — отдельный прозрачный SOFTWARE-буфер, генерируется тем же
            // фоновым worker'ом до публикации новой пары base-pose. При OFF
            // рендер рек не запускается вообще.
            val nextRiver = if (riverOverlayEnabled && riversLayerEnabled && rivers != null) {
                withContext(renderDispatcher) {
                    SoftwareRiverOverlayRenderer.render(
                        width = request.width,
                        height = request.height,
                        density = rasterDensity,
                        model = request.model,
                        basePose = readyBase.basePose,
                        rivers = rivers,
                        marginPx = readyBase.marginPx,
                    )
                }
            } else null
            val previous = rasterLayer
            // Подмена без мгновенного перерисовывания: старый слой под новым, alpha 0→1 за 120мс.
            outgoingRaster?.recycle()
            outgoingRaster = previous
            outgoingRiver?.recycle()
            outgoingRiver = riverMask
            rasterLayer = readyBase
            riverMask = nextRiver
            riverMaskSource = nextRiver?.let { rivers }
            shownRasterRequest = request
            rasterFade.snapTo(0f)
            rasterFade.animateTo(1f, tween(durationMillis = 120))
            if (outgoingRaster === previous) outgoingRaster = null
            if (previous !== readyBase) previous?.recycle()
            if (outgoingRiver !== nextRiver) outgoingRiver?.recycle()
            outgoingRiver = null
            rasterFade.snapTo(1f)
        }
    }

    Box(modifier = modifier) {
    Canvas(
        modifier = Modifier.matchParentSize().pointerInput(camera) {
            detectTransformGestures { centroid, pan, zoom, _ ->
                camera.stopAnimation()
                camera.applyGesture(centroid, pan, zoom)
                currentOnUserGesture()
            }
        }.pointerInput(Unit) {
            // Наблюдатель касаний карты: не потребляет события transform-жеста,
            // только сообщает о начале/отпускании для таймера автовозврата.
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                mapTouching = true
                currentOnMapTouchStart()
                var maxDistance = 0f
                try {
                    do {
                        val event = awaitPointerEvent()
                        event.changes.forEach { change ->
                            val distance = (change.position - down.position).getDistance()
                            if (distance > maxDistance) maxDistance = distance
                        }
                    } while (event.changes.any { it.pressed })
                    if (maxDistance <= viewConfiguration.touchSlop) {
                        val cityHit = cityLabelHits.hit(down.position.x, down.position.y)
                        if (cityHit != null) {
                            currentOnCityTap(CityTapTarget(cityHit.name, cityHit.lat, cityHit.lon, cityHit.id))
                        } else {
                            // Приоритет: город (выше) → подпись региона → река/трасса →
                            // пустое место внутри контура региона → пустой тап карты.
                            // Подпись региона важнее линии реки/трассы под ней.
                            val labelRegion = regionLabelHits.hit(down.position.x, down.position.y)
                                ?.let { world.region(it.code) }
                            if (labelRegion != null) {
                                currentOnRegionTap(labelRegion.code)
                            } else {
                            val riverHit = hitTestRiver(
                                currentRivers, camera.model, camera.pose, down.position.x, down.position.y,
                            )
                            if (riverHit != null) {
                                currentOnRiverTap(riverHit.name)
                            } else when (val target = resolveRoadTap(
                                x = down.position.x,
                                y = down.position.y,
                                badgeHits = roadBadgeHits.hits,
                                roads = currentRoads,
                                model = camera.model,
                                pose = camera.pose,
                                selectedRefs = currentSelectedRouteRefs.toSet(),
                                roadsLayerVisible = camera.pose?.let { roadLayerVisibleAtZoom(it.logZoom) } == true,
                            )) {
                                is RoadTapTarget.Badge -> currentOnRoadTap(target.ref)
                                is RoadTapTarget.Line -> {
                                    routeTapClock[0] = SystemClock.uptimeMillis()
                                    val current = currentSelectedRouteRefs
                                        .filter { it.isNotBlank() }.distinct()
                                    val next = if (target.ref in current) {
                                        current.filterNot { it == target.ref }
                                    } else {
                                        current + target.ref
                                    }
                                    // D3: не ждём DataStore/рекомпозицию — сразу рисуем
                                    // синий слой для нового состава в текущей позе.
                                    routeScope.launch {
                                        val modelNow = camera.model
                                        val poseNow = camera.pose
                                        if (modelNow != null && poseNow != null) {
                                            publishRouteHighlight(
                                                modelNow, poseNow,
                                                fitRoutePose = false,
                                                refsOverride = next,
                                            )
                                        }
                                        currentOnRoadLineTap(target.ref)
                                    }
                                }
                                RoadTapTarget.Empty -> {
                                    val hitModel = camera.model
                                    val hitPose = camera.pose
                                    val region = if (hitModel != null && hitPose != null) {
                                        hitTestRegion(
                                            down.position.x, down.position.y, world, hitModel, hitPose,
                                            emptyList(),
                                        )
                                    } else null
                                    if (region != null) currentOnRegionTap(region.code)
                                    else currentOnMapEmptyTap()
                                }
                            }
                            }
                        }
                    }
                } finally {
                    mapTouching = false
                    currentOnMapTouchEnd()
                }
            }
        },
    ) {
        drawMapBackdrop()
        val currentModel = camera.model ?: return@Canvas
        val currentPose = camera.pose ?: return@Canvas
        val scale = currentModel.scale(currentPose).toFloat()
        if (scale <= 0f) return@Canvas

        // Д-20.1/Д-20.6: статические слои (включая госграницу) — готовый bitmap
        // в канонической base-pose бакета. Промежуточный зум/панорамирование и
        // переиспользование прежнего слоя до готовности нового — только аффинная
        // трансформация в draw-фазе; state композиции на каждый сдвиг не меняется.
        val zoomBucket = rasterZoomBucket(currentPose.logZoom)
        val primaryLayer = rasterLayer?.takeIf { currentPose.logZoom + 1e-4f >= it.basePose.logZoom }
        val layerToDraw = primaryLayer ?: rasterLayer
        fun drawRasterStatic(layer: RasterLayer, alpha: Float) {
            val rasterTransform = rasterFrameTransform(
                basePose = layer.basePose,
                currentPose = currentPose,
                overviewScale = currentModel.overviewScale,
                width = size.width,
                height = size.height,
            )
            val pixelScale = layer.downsample.toFloat()
            val rasterScale = rasterTransform.scale * pixelScale
            val rasterMargin = layer.marginPx / pixelScale
            withTransform({
                translate(left = rasterTransform.translationX, top = rasterTransform.translationY)
                scale(scaleX = rasterScale, scaleY = rasterScale, pivot = Offset.Zero)
            }) {
                drawImage(
                    image = layer.bitmap.asImageBitmap(),
                    topLeft = Offset(-rasterMargin, -rasterMargin),
                    alpha = alpha.coerceIn(0f, 1f),
                )
            }
        }
        // Этап 2а: SOFTWARE-буфер рек — отдельный владелец [RiverMask].
        // Тот же base-pose -> scale/translate, в кадре только один drawImage.
        fun drawRasterOverlay(mask: RiverMask, alpha: Float) {
            val overlay = mask.bitmap
            if (overlay.isRecycled) return
            val rasterTransform = rasterFrameTransform(
                basePose = mask.basePose,
                currentPose = currentPose,
                overviewScale = currentModel.overviewScale,
                width = size.width,
                height = size.height,
            )
            val pixelScale = mask.downsample.toFloat()
            val overlayScale = rasterTransform.scale * pixelScale
            val overlayMargin = mask.marginPx / pixelScale
            withTransform({
                translate(left = rasterTransform.translationX, top = rasterTransform.translationY)
                scale(scaleX = overlayScale, scaleY = overlayScale, pivot = Offset.Zero)
            }) {
                drawImage(
                    image = overlay.asImageBitmap(),
                    topLeft = Offset(-overlayMargin, -overlayMargin),
                    alpha = alpha.coerceIn(0f, 1f),
                )
            }
        }
        // F12 (2Б-27): динамические vector-слои — только готовые offscreen Bitmap.
        fun drawVectorOverlay(layer: VectorOverlayLayer, alpha: Float) {
            val bitmap = layer.bitmap
            if (bitmap.isRecycled) return
            val rasterTransform = rasterFrameTransform(
                basePose = layer.basePose,
                currentPose = currentPose,
                overviewScale = currentModel.overviewScale,
                width = size.width,
                height = size.height,
            )
            val pixelScale = layer.downsample.toFloat()
            val overlayScale = rasterTransform.scale * pixelScale
            val overlayMargin = layer.marginPx / pixelScale
            withTransform({
                translate(left = rasterTransform.translationX, top = rasterTransform.translationY)
                scale(scaleX = overlayScale, scaleY = overlayScale, pivot = Offset.Zero)
            }) {
                drawImage(
                    image = bitmap.asImageBitmap(),
                    topLeft = Offset(-overlayMargin, -overlayMargin),
                    alpha = alpha.coerceIn(0f, 1f),
                )
            }
        }
        val pulseOverlay = pulseState.value
        fun drawVectorOverlays(layer: RasterLayer?, fade: Float) {
            if (layer == null) return
            layer.earlyOverlay?.let { drawVectorOverlay(it, (0.25f + 0.60f * pulseOverlay) * fade) }
            layer.activeOverlay?.let { drawVectorOverlay(it, (0.30f + 0.70f * pulseOverlay) * fade) }
            layer.selectionOverlay?.let { drawVectorOverlay(it, fade) }
        }
        // F14F B3: кадр рисует готовые тайлы отображаемого бакета (заморожен на время
        // жеста/анимации). Недостающий тайл не обнуляет слой: под тайлами остаётся
        // прежний полный растр, поэтому пустот/просвета до фона нет. Как только все
        // видимые тайлы готовы, тяжёлый fallback-растр в этом кадре не рисуется.
        val tileBucket = displayedTileBucket
        val tileBitmaps = HashMap<TileCoord, Bitmap>()
        val tileVisibleCoords: List<TileCoord>
        if (tileBucket != null) {
            val tileWindow = visibleTileWindow(currentModel, currentPose, world.bounds, tileBucket)
            for (coord in tileWindow.coords(1)) {
                val exact = tileCache.peek(
                    tileKeyFor(tileSnapshotEpoch, TileLayerKind.BASE, tileBucket, GfxQuality.EXACT, coord),
                )?.takeIf { !it.isRecycled }
                val bitmap = exact ?: tileCache.peek(
                    tileKeyFor(tileSnapshotEpoch, TileLayerKind.BASE, tileBucket, GfxQuality.PROGRESSIVE, coord),
                )?.takeIf { !it.isRecycled }
                if (bitmap != null) tileBitmaps[coord] = bitmap
            }
            tileVisibleCoords = tileWindow.coords(0)
        } else {
            tileVisibleCoords = emptyList()
        }
        val tilesCoverViewport = tileBucket != null && tileVisibleCoords.isNotEmpty() &&
            tileVisibleCoords.all { tileBitmaps.containsKey(it) }
        val outgoing = outgoingRaster
        // Кроссфейд без «просвета» до фона: новый непрозрачный RGB565-слой кладётся
        // ПЕРВЫМ с alpha=1, старый поверх него плавно гаснет 1→0 за 120 мс.
        if (!tilesCoverViewport) {
            if (layerToDraw != null) {
                drawRasterStatic(layerToDraw, 1f)
            }
            if (outgoing != null && outgoing !== layerToDraw) {
                drawRasterStatic(outgoing, 1f - rasterFade.value)
            }
        }
        if (tileBucket != null && tileBitmaps.isNotEmpty()) {
            // Канонический base-pixel бакета -> текущий экран: аффинная трансформация,
            // аналогичная rasterFrameTransform, но для 512-сетки с origin = col/row * 512.
            val baseScale = currentModel.overviewScale * 2.0.pow(rasterBaseLogZoom(tileBucket).toDouble())
            val currentScale = currentModel.scale(currentPose)
            val baseRatio = (currentScale / baseScale).toFloat()
            val tileScale = baseRatio * tileDownsampleForBucket(tileBucket)
            val tileTranslateX = (
                currentModel.width / 2.0 +
                    (world.bounds.centerX - currentPose.centerX) * currentScale -
                    currentModel.width / 2.0 * baseRatio
                ).toFloat()
            val tileTranslateY = (
                currentModel.height / 2.0 -
                    (world.bounds.centerY - currentPose.centerY) * currentScale -
                    currentModel.height / 2.0 * baseRatio
                ).toFloat()
            withTransform({
                translate(left = tileTranslateX, top = tileTranslateY)
                scale(scaleX = tileScale, scaleY = tileScale, pivot = Offset.Zero)
            }) {
                for ((coord, bitmap) in tileBitmaps) {
                    if (bitmap.isRecycled) continue
                    drawImage(
                        image = bitmap.asImageBitmap(),
                        topLeft = Offset(
                            (coord.col * TILE_SIZE_PX).toFloat(),
                            (coord.row * TILE_SIZE_PX).toFloat(),
                        ),
                    )
                }
            }
        }
        // F12: active/early/selection рисуются поверх тайлов и fallback-растра как Bitmap.
        drawVectorOverlays(rasterLayer, 1f)
        if (outgoing != null && outgoing !== rasterLayer) {
            drawVectorOverlays(outgoing, 1f - rasterFade.value)
        }
        // 2Б-29: отдельный кадр dynamic-оверлеев (старый держится до готовности нового)
        // и отдельный лёгкий слой выделенной/временной трассы.
        val currentOverlay = overlayFrame
        currentOverlay?.early?.let { drawVectorOverlay(it, 0.25f + 0.60f * pulseOverlay) }
        currentOverlay?.active?.let { drawVectorOverlay(it, 0.30f + 0.70f * pulseOverlay) }
        currentOverlay?.selection?.let { drawVectorOverlay(it, 1f) }
        routeHighlightLayer?.let { drawVectorOverlay(it, 1f) }
        // Публикация тайла в кеш — не Compose state; этот tick регистрирует draw-зависимость,
        // чтобы Canvas перерисовывался по мере поступления PROGRESSIVE/EXACT.
        if (tileRefreshTick < 0) return@Canvas
        withTransform({
            translate(
                left = size.width / 2f - currentPose.centerX.toFloat() * scale,
                top = size.height / 2f + currentPose.centerY.toFloat() * scale,
            )
            scale(scaleX = scale, scaleY = -scale, pivot = Offset.Zero)
        }) {
            // Этап 2в: стартовый векторный fallback (сетка/заливки/контуры регионов/
            // админграницы городов) УДАЛЁН. Пока первый software-растр готовится
            // в фоне, виден только фон; статика не рисуется Compose Path на HWUI
            // и не создаёт долгоживущий SW Path Mask. Динамика ниже — hardware-слой.

            // Этап 2б: невыбранные трассы больше НЕ рисуются вектором на основном
            // Canvas даже в стартовом fallback. Они уже в едином software-слое
            // (состав управляется тумблером «Слой дорог»). Здесь остаётся только
            // динамическая подсветка выбранной/временной трассы ниже по коду.

            // F12 (2Б-27): active/early/road/selected/card vector-слои уже наложены
            // выше как offscreen Bitmap. drawPath на основном Canvas в кадре НЕТ.

            // Городские маркеры: красный кружок с белой обводкой и пульсом ~2 с.
            // Размеры делятся на scale, поэтому маркер читается и на всей карте,
            // и при zoom на одну область. Слой — поверх границы, под зелёным контуром.
            if (cityMarkers.isNotEmpty()) {
                val markerPulse = markerPulseState.value
                cityMarkers.forEach { city ->
                    val point = AlbersRussia.project(city.lon, city.lat)
                    val center = Offset(point.x.toFloat(), point.y.toFloat())
                    val coreRadius = 4.8.dp.toPx() / scale
                    val haloRadius = coreRadius + (2f + 10f * markerPulse).dp.toPx() / scale
                    drawCircle(
                        color = DangerColors.DangerBright.copy(alpha = 0.48f * (1f - markerPulse)),
                        radius = haloRadius,
                        center = center,
                    )
                    drawCircle(
                        color = Color.White.copy(alpha = 0.96f),
                        radius = coreRadius + 1.6.dp.toPx() / scale,
                        center = center,
                    )
                    drawCircle(
                        color = DangerColors.Danger,
                        radius = coreRadius,
                        center = center,
                    )
                }
            }

        }

        // Этап 2а: SOFTWARE-OVERLAY рек рисуется ПОСЛЕ заливок/активных регионов,
        // но ДО подписей, бейджей и чипов. При OFF не рисуется и не читается.
        if (riverOverlayEnabled && riversLayerEnabled) {
            val outRiver = outgoingRiver
            // Новые реки уже полностью видны под гаснущим старым буфером: тонкие
            // линии не мерцают полупрозрачностью на ведущем крае панорамирования.
            riverMask?.let { mask -> drawRasterOverlay(mask, 1f) }
            if (outRiver != null && outRiver !== riverMask) {
                drawRasterOverlay(outRiver, 1f - rasterFade.value)
            }
        }

        // Общий список занятых прямоугольников: областные плашки, подписи городов
        // и подписи островных частей сдвигаются при наложении друг на друга.
        // Д-17 (правка 5): зоны UI (колонка/лента/правый верх) заняты до отрисовки любых
        // подписей карты — подписи регионов/НП/рек сдвигаются или скрываются, но не лезут под UI.
        val placedLabels = ArrayList<LabelRect>().apply { addAll(uiExclusionRects) }
        val collectedCityHits = ArrayList<CityLabelHit>()
        val collectedRegionHits = ArrayList<RegionLabelHit>()
        // Правка 12: маркеры — занятые области; подписи городов/регионов и бейджи их не перекрывают.
        cityMarkers.forEach { city ->
            val screen = currentModel.worldToScreen(AlbersRussia.project(city.lon, city.lat), currentPose)
            val markerRadius = 6.dp.toPx()
            placedLabels += LabelRect(
                screen.x - markerRadius,
                screen.y - markerRadius,
                screen.x + markerRadius,
                screen.y + markerRadius,
            )
        }

        // Маячки и областные подписи рисуются в экранных координатах.
        if (activeShapes.isNotEmpty()) {
            val pulse = pulseState.value
            activeShapes.forEach { region ->
                val rect = drawActiveBeacon(
                    model = currentModel,
                    pose = currentPose,
                    region = region,
                    pulse = pulse,
                    collisionAware = true,
                    placedLabels = placedLabels,
                )
                if (rect != null) collectedRegionHits += RegionLabelHit(region.code, rect)
            }
        }

        val fillPaint = mapLabelFillPaint()
        val strokePaint = mapLabelStrokePaint(fillPaint)
        val metrics = fillPaint.fontMetrics

        // 1. Подписи островных частей — «Название части (Область)».
        partLabels.forEach { part ->
            val screen = currentModel.worldToScreen(part.anchor, currentPose)
            drawOutlinedMapLabel(screen, part.text, fillPaint, strokePaint, metrics, placedLabels, skipOnCollision = true)
        }
        // Р-27.2: подписи регионов по эшелонам зума. Крупнейшие 8 — с logZoom 1.0,
        // следующие 30 — с 1.5, остальные — с 2.0; подписи не лезут под UI/маркеры.
        val regionLabelPaint = Paint(fillPaint).apply {
            color = Color(0xFFC7DDF0).toArgb()
            textSize = 12.sp.toPx()
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        }
        val regionLabelMetrics = regionLabelPaint.fontMetrics
        world.regions.asSequence().filter { it.monitored }
            .sortedByDescending { r -> r.polygons.sumOf { it.area } }
            .forEachIndexed { index, region ->
                val minLog = when { index < 8 -> 1.0f; index < 30 -> 1.5f; else -> 2.0f }
                if (currentPose.logZoom + 1e-4f >= minLog) {
                    val screen = currentModel.worldToScreen(region.labelPoint, currentPose)
                    val placed = drawOutlinedMapLabel(
                        screen, region.name, regionLabelPaint, strokePaint, regionLabelMetrics,
                        placedLabels, skipOnCollision = true,
                    )
                    if (placed != null) collectedRegionHits += RegionLabelHit(region.code, placed)
                }
            }
        regionLabelHits.hits = collectedRegionHits

        // Д-1: номера трасс — компактные бейджи в узлах полилиний, не чаще N пикселей
        // и только в свободных местах (регионы/маркеры уже заняли placedLabels → без наложений).
        if (projectedRoads != null && roadLayerVisibleAtZoom(currentPose.logZoom)) {
            drawRoadBadges(
                projectedRoads = projectedRoads,
                model = currentModel,
                pose = currentPose,
                selectedRouteRefs = selectedRouteRefs,
                logZoom = currentPose.logZoom,
                placedLabels = placedLabels,
                badgeHits = roadBadgeHits,
                settlements = settlements,
                uiExclusionRects = uiExclusionRects,
            )
        } else {
            // F1/F3: ниже порога слой дорог (линии и бейджи) отсутствует.
            // Не оставляем hit-регистр от кадра выше порога — иначе скрытый
            // бейдж мог бы перехватить тап и выбрать дорогу ниже 80 %.
            roadBadgeHits.hits = emptyList()
        }

        // Правка 12: подписи НП — двухступенчатый зум-слой и collision-skip.
        // До первого порога не рисуются вовсе (никакого alpha); на 1.0 — центры/крупные,
        // на 2.0 — все; место занимают только в свободных от регионов/маркеров/бейджей местах.
        val visibleEventCityList = if (cityMarkers.isNotEmpty()) {
            visibleCityLabels(cityMarkers, currentPose.logZoom)
        } else emptyList()
        if (visibleEventCityList.isNotEmpty()) {
            visibleEventCityList.forEach { city ->
                val screen = currentModel.worldToScreen(
                    AlbersRussia.project(city.lon, city.lat),
                    currentPose,
                )
                val placed = drawOutlinedMapLabel(
                    screen, city.name, fillPaint, strokePaint, metrics, placedLabels,
                    skipOnCollision = true,
                )
                if (placed != null) {
                    collectedCityHits += CityLabelHit("", city.name, city.lat, city.lon, placed, city.regionCode)
                }
            }
        }

        // Д-12: полный справочник НП России. Viewport-фильтр до отрисовки, пять эшелонов,
        // дедупликация с событийными НП и collision-skip после регионов/трасс/событийных городов.
        if (settlements != null) {
            val visibleDirectoryCities = visibleDirectoryCityLabels(
                directory = settlements,
                eventCities = cityMarkers,
                model = currentModel,
                pose = currentPose,
                canvasWidth = size.width,
                canvasHeight = size.height,
            )
            // 1.9: суффикс региона — только для одноимённых подписей, реально попавших в окно/эшелон.
            val collisionCounts = cityNameCollisionCounts(
                visibleEventCityList.map { it.name } + visibleDirectoryCities.map { it.name },
            )
            visibleDirectoryCities.forEach { city ->
                val screen = currentModel.worldToScreen(
                    AlbersRussia.project(city.lon, city.lat),
                    currentPose,
                )
                val placed = drawOutlinedMapLabel(
                    screen, directoryCityLabelText(city, collisionCounts, world), fillPaint, strokePaint, metrics, placedLabels,
                    skipOnCollision = true,
                )
                if (placed != null) {
                    collectedCityHits += CityLabelHit(city.id, city.name, city.lat, city.lon, placed, city.regionCode)
                }
            }
        }
        cityLabelHits.hits = collectedCityHits

        // Д-18: подписи рек по эшелонам; после городов — общий collision-skip.
        if (riversLayerEnabled && rivers != null && riverLayerVisibleAtZoom(currentPose.logZoom)) {
            visibleRiverFeatures(rivers, currentModel, currentPose, size.width, size.height)
                .filter { it.name.isNotBlank() && riverLabelVisibleAtZoom(it.major, currentPose.logZoom) }
                .forEach { river ->
                    val screen = currentModel.worldToScreen(river.labelPoint, currentPose)
                    drawOutlinedMapLabel(
                        screen, river.name, fillPaint, strokePaint, metrics, placedLabels,
                        skipOnCollision = true,
                    )
                }
        }

        // 3. Контуры всех «Моих регионов» — одинаково зелёные, поверх всех подписей.
        // Ширина делится на scale, поэтому контур одинаково заметен в любом зуме.
        if (highlightedCityId != null && settlements != null &&
            SystemClock.uptimeMillis() <= highlightedCityUntilElapsed && currentPose.logZoom >= 1f
        ) {
            val found = settlements.findById(highlightedCityId)
            if (found != null) {
                val screen = currentModel.worldToScreen(AlbersRussia.project(found.lon, found.lat), currentPose)
                if (screen.x in -80f..(size.width + 80f) && screen.y in -40f..(size.height + 40f)) {
                    val gp = Paint(fillPaint).apply {
                        color = Color(0xFFFFE2A6).toArgb()
                        textSize = 13.sp.toPx()
                        typeface = Typeface.create("sans-serif", Typeface.BOLD)
                    }
                    val sp = Paint(strokePaint).apply {
                        color = Color(0xFF07111D).toArgb()
                        strokeWidth = 4.dp.toPx()
                    }
                    // П-8: найденный город нельзя не заметить — золотая подпись 45с.
                    drawOutlinedMapLabel(
                        ScreenPoint(screen.x + 8f, screen.y - 2f), found.name, gp, sp, gp.fontMetrics,
                        mutableListOf(), skipOnCollision = false,
                    )
                }
            }
        }
        // F12 (2Б-27): «мои регионы» и жёлтая граница карточки — в selectionOverlay
        // (offscreen Bitmap, drawImage выше), здесь drawPath не выполняется.
    }
    }
}

private fun DrawScope.mapLabelFillPaint(): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = Color.White.toArgb()
    textSize = 10.5.sp.toPx()
    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    textAlign = Paint.Align.LEFT
}

private fun DrawScope.mapLabelStrokePaint(fillPaint: Paint): Paint =
    Paint(fillPaint).apply {
        color = Color(0xFF06111D).toArgb()
        style = Paint.Style.STROKE
        strokeWidth = 2.6.dp.toPx()
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }

/** Рисует подпись у экранного якоря; при наложении на занятые места — сдвигает. */
private fun DrawScope.drawOutlinedMapLabel(
    anchor: ScreenPoint,
    text: String,
    fillPaint: Paint,
    strokePaint: Paint,
    metrics: Paint.FontMetrics,
    placedLabels: MutableList<LabelRect>,
    skipOnCollision: Boolean = false,
): LabelRect? {
    if (anchor.x < -40f || anchor.x > size.width + 40f ||
        anchor.y < -40f || anchor.y > size.height + 40f
    ) {
        return null
    }
    val textWidth = fillPaint.measureText(text)
    val textHeight = metrics.descent - metrics.ascent
    val edge = 8.dp.toPx()
    val placed = LabelPlacement.placeLabel(
        centerX = anchor.x,
        centerY = anchor.y,
        pillWidth = textWidth,
        pillHeight = textHeight,
        canvasWidth = size.width,
        canvasHeight = size.height,
        edgeMargin = edge,
        beaconOffset = 12.dp.toPx(),
        gap = 3.dp.toPx(),
        occupied = placedLabels,
    ) ?: run {
        if (skipOnCollision) return null
        val maxLeft = (size.width - edge - textWidth).coerceAtLeast(edge)
        val maxTop = (size.height - edge - textHeight).coerceAtLeast(edge)
        val left = (anchor.x + 12.dp.toPx()).coerceIn(edge, maxLeft)
        val top = (anchor.y - textHeight / 2f).coerceIn(edge, maxTop)
        LabelRect(left, top, left + textWidth, top + textHeight)
    }
    placedLabels += placed
    val baseline = placed.top - metrics.ascent
    val nativeCanvas = drawContext.canvas.nativeCanvas
    nativeCanvas.drawText(text, placed.left, baseline, strokePaint)
    nativeCanvas.drawText(text, placed.left, baseline, fillPaint)
    return placed
}

private fun buildRoadPath(route: ProjectedRoadRoute): Path {
    val path = Path()
    route.paths.forEach { points ->
        var i = 0
        var first = true
        while (i + 1 < points.size) {
            if (first) {
                path.moveTo(points[i], points[i + 1])
                first = false
            } else {
                path.lineTo(points[i], points[i + 1])
            }
            i += 2
        }
    }
    return path
}

private fun DrawScope.drawRoadBadges(
    projectedRoads: ProjectedRoads,
    model: MapCameraModel,
    pose: CameraPose,
    selectedRouteRefs: Collection<String>,
    logZoom: Float,
    placedLabels: MutableList<LabelRect>,
    badgeHits: RoadBadgeHitRegistry,
    settlements: CityDirectory? = null,
    uiExclusionRects: List<LabelRect> = emptyList(),
) {
    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = ROAD_BADGE_FONT_SP.sp.toPx()
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        textAlign = Paint.Align.LEFT
    }
    val padH = 4.5.dp.toPx()
    val badgeHeight = ROAD_BADGE_HEIGHT_DP.dp.toPx()
    val edgeMargin = 8.dp.toPx()
    val gap = 3.dp.toPx()
    val collectedHits = ArrayList<RoadBadgeHit>()
    val selectedSet = selectedRouteRefs.toSet()
    val ordered = projectedRoads.routes.sortedBy { if (it.ref in selectedSet) 0 else 1 }
    ordered.forEach { route ->
        if (!shouldShowRoadBadge(route.ref, selectedSet, logZoom)) return@forEach
        val selected = route.ref in selectedSet
        var candidates = RoadGeometry.labelCandidates(
            route = route,
            model = model,
            pose = pose,
            canvasWidth = size.width,
            canvasHeight = size.height,
            minSpacingPx = ROAD_LABEL_MIN_SPACING_PX,
            edgeMargin = edgeMargin,
        )
        if (selected && candidates.isEmpty()) {
            val first = route.paths.firstOrNull()
            if (first != null && first.size >= 2) {
                val screen = model.worldToScreen(MapPoint(first[0].toDouble(), first[1].toDouble()), pose)
                candidates = listOf(
                    RoadLabelCandidate(
                        route.ref,
                        ScreenPoint(
                            screen.x.coerceIn(edgeMargin, size.width - edgeMargin),
                            screen.y.coerceIn(edgeMargin, size.height - edgeMargin),
                        ),
                    ),
                )
            }
        }
        for (candidate in candidates) {
            val boundNames = route.cities.map { it.trim().lowercase() }.toSet()
            val nearestCity = settlements?.cities?.asSequence()
                ?.filter { it.name.trim().lowercase() in boundNames }
                ?.minByOrNull { city ->
                    val screen = model.worldToScreen(AlbersRussia.project(city.lon, city.lat), pose)
                    kotlin.math.hypot(screen.x - candidate.point.x, screen.y - candidate.point.y)
                }
            val badgeText = routeBadgeText(route.ref, nearestCity?.name)
            val textWidth = textPaint.measureText(badgeText)
            val badgeWidth = textWidth + padH * 2f
            var placed = LabelPlacement.placeLabel(
                centerX = candidate.point.x,
                centerY = candidate.point.y,
                pillWidth = badgeWidth,
                pillHeight = badgeHeight,
                canvasWidth = size.width,
                canvasHeight = size.height,
                edgeMargin = edgeMargin,
                beaconOffset = 0f,
                gap = gap,
                occupied = placedLabels,
            )
            if (placed == null) {
                if (!selected) continue
                // Бейдж выбранной трассы — всегда, включая Z0: при коллизии показываем
                // его в ближайшей допустимой позиции (остальные бейджи не перекрываются).
                val left = (candidate.point.x - badgeWidth / 2f)
                    .coerceIn(edgeMargin, (size.width - edgeMargin - badgeWidth).coerceAtLeast(edgeMargin))
                val top = (candidate.point.y - badgeHeight / 2f)
                    .coerceIn(edgeMargin, (size.height - edgeMargin - badgeHeight).coerceAtLeast(edgeMargin))
                placed = LabelRect(left, top, left + badgeWidth, top + badgeHeight)
                if (uiExclusionRects.any { it.intersects(placed!!, 0f) }) continue
            }
            placedLabels += placed
            collectedHits += RoadBadgeHit(route.ref, placed)
            val corner = badgeHeight / 2f
            drawRoundRect(
                color = Color(0xFF08131E).copy(alpha = if (selected) 0.40f else ROAD_BADGE_BG_ALPHA),
                topLeft = Offset(placed.left, placed.top),
                size = Size(badgeWidth, badgeHeight),
                cornerRadius = CornerRadius(corner, corner),
            )
            drawRoundRect(
                color = if (selected) {
                    Color(SELECTED_ROAD_COLOR_ARGB).copy(alpha = 0.62f)
                } else {
                    Color(ROAD_COLOR_ARGB).copy(alpha = 0.32f)
                },
                topLeft = Offset(placed.left, placed.top),
                size = Size(badgeWidth, badgeHeight),
                cornerRadius = CornerRadius(corner, corner),
                style = Stroke(width = if (selected) 0.9.dp.toPx() else 0.6.dp.toPx()),
            )
            textPaint.color = if (selected) {
                Color(SELECTED_ROAD_COLOR_ARGB).copy(alpha = 0.90f).toArgb()
            } else {
                Color(ROAD_BADGE_TEXT_ARGB).toArgb()
            }
            val baseline = placed.top + badgeHeight / 2f - (textPaint.ascent() + textPaint.descent()) / 2f
            drawContext.canvas.nativeCanvas.drawText(badgeText, placed.left + padH, baseline, textPaint)
            if (selected) break
        }
    }
    badgeHits.hits = collectedHits
}

private fun DrawScope.drawMapBackdrop() {
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(
                DangerColors.BackgroundTop,
                DangerColors.BackgroundMiddle,
                DangerColors.BackgroundBottom,
            ),
        ),
    )
    drawRect(
        brush = Brush.radialGradient(
            colors = listOf(
                Color(0xFF184B6B).copy(alpha = 0.42f),
                Color(0xFF0D2A41).copy(alpha = 0.16f),
                Color.Transparent,
            ),
            center = Offset(size.width * 0.5f, size.height * 0.42f),
            radius = size.width * 0.95f,
        ),
    )
}

private fun DrawScope.drawActiveBeacon(
    model: MapCameraModel,
    pose: CameraPose,
    region: RegionShape,
    pulse: Float,
    collisionAware: Boolean,
    placedLabels: MutableList<LabelRect>,
): LabelRect? {
    val screen = model.worldToScreen(region.labelPoint, pose)
    if (screen.x < -80f || screen.x > size.width + 80f || screen.y < -40f || screen.y > size.height + 40f) return null

    val center = Offset(screen.x, screen.y)
    val coreRadius = 4.2.dp.toPx()
    val ringRadius = coreRadius + (3f + 10f * (1f - pulse)).dp.toPx()
    drawCircle(
        color = DangerColors.DangerBright.copy(alpha = 0.48f * (1f - pulse)),
        radius = ringRadius,
        center = center,
    )
    drawCircle(color = Color.White.copy(alpha = 0.95f), radius = coreRadius + 1.8.dp.toPx(), center = center)
    drawCircle(color = DangerColors.Danger, radius = coreRadius, center = center)

    val label = region.name.uppercase(Locale.forLanguageTag("ru-RU"))
    val textSize = 10.sp.toPx()
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = DangerColors.TextPrimary.toArgb()
        this.textSize = textSize
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        textAlign = Paint.Align.LEFT
    }
    val maxTextWidth = (size.width - 44.dp.toPx()).coerceAtLeast(40f)
    val measured = paint.measureText(label)
    val text = if (measured > maxTextWidth) {
        val count = paint.breakText(label, true, maxTextWidth - paint.measureText("…"), null)
        label.take(count) + "…"
    } else {
        label
    }
    val textWidth = paint.measureText(text)
    val padH = 10.dp.toPx()
    val pillHeight = 24.dp.toPx()
    val pillWidth = textWidth + padH * 2f
    val edgeMargin = 8.dp.toPx()
    val labelRect = if (collisionAware) {
        val placed = LabelPlacement.placeLabel(
            centerX = center.x,
            centerY = center.y,
            pillWidth = pillWidth,
            pillHeight = pillHeight,
            canvasWidth = size.width,
            canvasHeight = size.height,
            edgeMargin = edgeMargin,
            beaconOffset = 12.dp.toPx(),
            gap = 4.dp.toPx(),
            occupied = placedLabels,
        ) ?: return null
        placedLabels += placed
        placed
    } else {
        val preferredLeft = center.x - pillWidth / 2f
        val pillLeft = preferredLeft.coerceIn(
            edgeMargin,
            (size.width - edgeMargin - pillWidth).coerceAtLeast(edgeMargin),
        )
        val pillTop = (center.y + 12.dp.toPx()).coerceAtMost(size.height - edgeMargin - pillHeight)
        LabelRect(pillLeft, pillTop, pillLeft + pillWidth, pillTop + pillHeight)
    }
    val pillLeft = labelRect.left
    val pillTop = labelRect.top
    val corner = pillHeight / 2f

    drawRoundRect(
        color = Color(0xFF07111B).copy(alpha = 0.93f),
        topLeft = Offset(pillLeft, pillTop),
        size = Size(pillWidth, pillHeight),
        cornerRadius = CornerRadius(corner, corner),
    )
    drawRoundRect(
        color = DangerColors.DangerBright.copy(alpha = 0.55f + 0.35f * pulse),
        topLeft = Offset(pillLeft, pillTop),
        size = Size(pillWidth, pillHeight),
        cornerRadius = CornerRadius(corner, corner),
        style = Stroke(width = 1.dp.toPx()),
    )
    val baseline = pillTop + pillHeight / 2f - (paint.ascent() + paint.descent()) / 2f
    drawContext.canvas.nativeCanvas.drawText(text, pillLeft + padH, baseline, paint)
    return labelRect
}

private fun buildRegionPath(region: RegionShape): Path {
    val path = Path()
    path.fillType = PathFillType.EvenOdd
    region.polygons.forEach { polygon ->
        polygon.rings.forEach { ring ->
            if (ring.size < 4) return@forEach
            path.moveTo(ring[0], ring[1])
            var index = 2
            while (index + 1 < ring.size) {
                path.lineTo(ring[index], ring[index + 1])
                index += 2
            }
            path.close()
        }
    }
    return path
}
