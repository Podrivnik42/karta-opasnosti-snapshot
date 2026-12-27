package ru.kartaopasnosti.ui.map

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import ru.kartaopasnosti.ui.components.earlyWarningVisualStyle
import ru.kartaopasnosti.ui.theme.DangerColors
import ru.kartaopasnosti.ui.regions.selectedRegionHighlightCodes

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
    selectedRouteRef: String? = null,
    transientRouteRef: String? = null,
    onRoadTap: (String) -> Unit = {},
    onRoadLineTap: (String) -> Unit = {},
    onMapEmptyTap: () -> Unit = {},
    settlements: CityDirectory? = null,
    cityBoundaries: CityBoundaries? = null,
    rivers: Rivers? = null,
    onCityTap: (CityTapTarget) -> Unit = {},
    onRiverTap: (String) -> Unit = {},
    uiExclusionRects: List<LabelRect> = emptyList(),
) {
    val regionPaths = remember(world) {
        world.regions.associate { region -> region.code to buildRegionPath(region) }
    }
    val graticulePaths = remember { buildGraticulePaths() }
    val activeHighlightCodes = remember(activeRegionCodes, world) {
        activeHighlightRegionCodes(activeRegionCodes, world.regions.map { it.code })
    }
    val activePaths = remember(activeHighlightCodes, regionPaths) {
        activeHighlightCodes.mapNotNull { code -> regionPaths[code] }
    }
    val activeShapes = remember(activeHighlightCodes, world) {
        activeHighlightCodes.mapNotNull { world.region(it) }
    }
    val earlyHighlightCodes = remember(earlyRegionCodes, world) {
        activeHighlightRegionCodes(earlyRegionCodes, world.regions.map { it.code })
    }
    val earlyPaths = remember(earlyHighlightCodes, regionPaths) {
        earlyHighlightCodes.mapNotNull { code -> regionPaths[code] }
    }
    val earlyWarningStyle = remember { earlyWarningVisualStyle() }
    val partLabels = remember(activeShapes) {
        activeShapes.flatMap { region -> polygonPartLabels(region) }
    }
    val selectedPaths = remember(selectedRegionCodes, regionPaths) {
        selectedRegionHighlightCodes(selectedRegionCodes, regionPaths.keys)
            .mapNotNull { code -> regionPaths[code] }
    }
    val borderPath = remember(world.rfBorder) { world.rfBorder?.let(::buildBorderPath) }
    val projectedRoads = remember(roads) { roads?.let(RoadGeometry::project) }
    val roadPaths = remember(projectedRoads) {
        projectedRoads?.routes?.associate { route -> route.ref to buildRoadPath(route) }
    }
    // Д-20: геометрия городских границ и рек строится один раз на ассет, а не каждый кадр.
    val cityBoundaryPaths = remember(cityBoundaries) {
        cityBoundaries?.polygons?.associateWith { boundary -> buildCityBoundaryPath(boundary) }.orEmpty()
    }
    val riverPaths = remember(rivers) {
        rivers?.rivers?.associateWith { river -> buildRiverPath(river) }.orEmpty()
    }
    val staticRasterCache = remember { AndroidStaticRasterCache() }
    val staticRasterEpoch = remember(world, cityBoundaries, rivers, roads, selectedRouteRef, transientRouteRef) {
        listOf(world, cityBoundaries, rivers, roads, selectedRouteRef, transientRouteRef)
            .fold(17) { acc, value -> 31 * acc + (value?.hashCode() ?: 0) }
    }
    val roadBadgeHits = remember { RoadBadgeHitRegistry() }
    val cityLabelHits = remember { CityLabelHitRegistry() }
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
    val currentRivers by rememberUpdatedState(rivers)
    val currentOnRiverTap by rememberUpdatedState(onRiverTap)

    Canvas(
        modifier = modifier.pointerInput(camera) {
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
                            currentOnCityTap(CityTapTarget(cityHit.name, cityHit.lat, cityHit.lon))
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
                            )) {
                                is RoadTapTarget.Badge -> currentOnRoadTap(target.ref)
                                is RoadTapTarget.Line -> currentOnRoadLineTap(target.ref)
                                RoadTapTarget.Empty -> currentOnMapEmptyTap()
                            }
                        }
                    }
                } finally {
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

        // Д-20.1: четыре статических слоя — из ограниченного bitmap-кэша; сдвиг/зум
        // переиспользует готовый растр, новая сетка/зум/снапшот инвалидирует ключ.
        val rasterKey = MapRasterKey(
            snapshotEpoch = staticRasterEpoch,
            zoomBucket = rasterZoomBucket(currentPose.logZoom),
            gridX = rasterGridKey(currentPose.centerX, currentPose.centerY).first,
            gridY = rasterGridKey(currentPose.centerX, currentPose.centerY).second,
        )
        staticRasterCache.retainViewport(rasterKey.snapshotEpoch, rasterKey.zoomBucket, rasterKey.gridX, rasterKey.gridY)
        var rasterBitmap = staticRasterCache.get(rasterKey)
        if (rasterBitmap == null) {
            rasterBitmap = StaticMapRasterRenderer.render(
                size.width.toInt(), size.height.toInt(), density, currentModel, currentPose, world,
                landFills.map { it.toArgb() },
                DangerColors.LandOutline.copy(alpha = 0.78f).toArgb(),
                DangerColors.UnmonitoredFill.copy(alpha = 0.10f).toArgb(),
                DangerColors.UnmonitoredOutline.copy(alpha = 0.86f).toArgb(),
                projectedRoads, selectedRouteRef, transientRouteRef, rivers, cityBoundaries, settlements,
                roadLayerVisibleAtZoom(currentPose.logZoom), android.graphics.Color.argb(122, 0x8F, 0xA8, 0xBC),
            )
            if (rasterBitmap != null) staticRasterCache.put(rasterKey, rasterBitmap)
        }
        if (rasterBitmap != null) drawImage(rasterBitmap.asImageBitmap(), topLeft = Offset.Zero)

        withTransform({
            translate(
                left = size.width / 2f - currentPose.centerX.toFloat() * scale,
                top = size.height / 2f + currentPose.centerY.toFloat() * scale,
            )
            scale(scaleX = scale, scaleY = -scale, pivot = Offset.Zero)
        }) {
            // Сначала едва заметная координатная сетка, затем заливки и контуры субъектов.
            if (rasterBitmap == null) graticulePaths.forEach { path ->
                drawPath(
                    path = path,
                    color = Color(0xFF6DA9CE).copy(alpha = 0.085f),
                    style = Stroke(width = 0.6.dp.toPx() / scale),
                )
            }
            if (rasterBitmap == null) world.regions.forEachIndexed { index, region ->
                val path = regionPaths[region.code] ?: return@forEachIndexed
                drawPath(
                    path = path,
                    color = if (region.monitored) {
                        landFills[index % landFills.size]
                    } else {
                        // Мониторируемые территории — обычная заливка; новые — сдержанная оливковая 10%.
                        DangerColors.UnmonitoredFill.copy(alpha = 0.10f)
                    },
                    style = Fill,
                )
            }
            if (rasterBitmap == null) world.regions.forEach { region ->
                val path = regionPaths[region.code] ?: return@forEach
                drawPath(
                    path = path,
                    color = if (region.monitored) {
                        DangerColors.LandOutline.copy(alpha = 0.78f)
                    } else {
                        DangerColors.UnmonitoredOutline.copy(alpha = 0.86f)
                    },
                    style = Stroke(
                        width = (if (region.monitored) 0.7f else 0.85f).dp.toPx() / scale,
                        join = StrokeJoin.Round,
                        cap = StrokeCap.Round,
                    ),
                )
            }

            // Д-1/Правка 4: невыбранные федеральные трассы — тонкая нейтральная линия
            // ПОД ранними и боевыми слоями. Выбранная/временная подсветка рисуется выше боя.
            if (rasterBitmap == null && projectedRoads != null && roadLayerVisibleAtZoom(currentPose.logZoom)) {
                projectedRoads.routes.forEach { route ->
                    if (route.ref == selectedRouteRef || route.ref == transientRouteRef) return@forEach
                    val path = roadPaths?.get(route.ref) ?: return@forEach
                    drawPath(
                        path = path,
                        color = Color(ROAD_COLOR_ARGB).copy(alpha = 0.48f),
                        style = Stroke(
                            width = roadLineWidthDp(false).dp.toPx() / scale,
                            join = StrokeJoin.Round,
                            cap = StrokeCap.Round,
                        ),
                    )
                }
            }

            // Ранние неподтверждённые регионы — жёлтое мигание WARNING-палитры.
            // Рисуются раньше боевого красного слоя: при совпадении региона бой поверх.
            if (earlyPaths.isNotEmpty()) {
                val pulse = pulseState.value
                val fillAlpha = 0.12f + 0.52f * pulse
                val glowAlpha = (1f - pulse) * 0.28f
                val glowWidth = (7f + (1f - pulse) * 7f).dp.toPx() / scale
                val borderWidth = (1.1f + pulse * 0.7f).dp.toPx() / scale
                earlyPaths.forEach { path ->
                    drawPath(
                        path = path,
                        color = earlyWarningStyle.gradientStart.copy(alpha = glowAlpha),
                        style = Stroke(width = glowWidth, join = StrokeJoin.Round),
                    )
                    drawPath(
                        path = path,
                        color = earlyWarningStyle.accent.copy(alpha = fillAlpha),
                        style = Fill,
                    )
                    drawPath(
                        path = path,
                        color = earlyWarningStyle.accent.copy(alpha = 0.55f + 0.40f * pulse),
                        style = Stroke(
                            width = borderWidth,
                            join = StrokeJoin.Round,
                            cap = StrokeCap.Round,
                        ),
                    )
                }
            }

            if (activePaths.isNotEmpty()) {
                val pulse = pulseState.value
                val fillAlpha = 0.22f + 0.68f * pulse
                val glowAlpha = (1f - pulse) * 0.34f
                val glowWidth = (8f + (1f - pulse) * 8f).dp.toPx() / scale
                val borderWidth = (1.2f + pulse * 0.8f).dp.toPx() / scale
                activePaths.forEach { path ->
                    drawPath(
                        path = path,
                        color = DangerColors.DangerBright.copy(alpha = glowAlpha),
                        style = Stroke(width = glowWidth, join = StrokeJoin.Round),
                    )
                    drawPath(
                        path = path,
                        color = DangerColors.Danger.copy(alpha = fillAlpha),
                        style = Fill,
                    )
                    drawPath(
                        path = path,
                        color = DangerColors.DangerBright.copy(alpha = 0.58f + 0.42f * pulse),
                        style = Stroke(
                            width = borderWidth,
                            join = StrokeJoin.Round,
                            cap = StrokeCap.Round,
                        ),
                    )
                }
            }

            // Д-18: реки — выше заливки/границ регионов, ниже городов, трасс и подписей.
            if (rasterBitmap == null && rivers != null) {
                visibleRiverFeatures(rivers, currentModel, currentPose, size.width, size.height).forEach { river ->
                    val path = riverPaths[river] ?: return@forEach
                    drawPath(
                        path = path,
                        color = Color(0xFF5D8FBA).copy(alpha = if (river.major) 0.58f else 0.42f),
                        style = Stroke(
                            width = riverLineWidthDp(river.major).dp.toPx() / scale,
                            join = StrokeJoin.Round, cap = StrokeCap.Round,
                        ),
                    )
                }
            }

            // Д-16: административные границы городов — выше заливки регионов, ниже трасс,
            // госграницы, маркеров и подписей; тонкие и приглушённые, по tier и viewport.
            if (rasterBitmap == null && cityBoundaries != null && settlements != null) {
                visibleCityBoundaries(
                    cityBoundaries, settlements, currentModel, currentPose, size.width, size.height,
                ).forEach { boundary ->
                    val path = cityBoundaryPaths[boundary] ?: return@forEach
                    drawPath(
                        path = path,
                        color = Color(0xFF8FA8BC).copy(alpha = 0.08f),
                        style = Fill,
                    )
                    drawPath(
                        path = path,
                        color = Color(0xFF8FA8BC).copy(alpha = 0.58f),
                        style = Stroke(width = 1.4.dp.toPx() / scale, join = StrokeJoin.Round),
                    )
                }
            }

            // Правка 4: выбранная и временная трассы — ПОВЕРХ ранних/боевых регионов,
            // но ниже границы, маркеров, подписей, чипов и плашек.
            if (projectedRoads != null && roadLayerVisibleAtZoom(currentPose.logZoom)) {
                roadHighlights(selectedRouteRef, transientRouteRef).forEach { highlight ->
                    val path = roadPaths?.get(highlight.ref) ?: return@forEach
                    if (highlight.kind == RoadHighlightKind.SELECTED) {
                        drawPath(
                            path = path,
                            color = Color(0xFF06131F).copy(alpha = 0.92f),
                            style = Stroke(
                                width = (roadLineWidthDp(true) + 2.2f).dp.toPx() / scale,
                                join = StrokeJoin.Round,
                                cap = StrokeCap.Round,
                            ),
                        )
                        drawPath(
                            path = path,
                            color = Color(SELECTED_ROAD_COLOR_ARGB),
                            style = Stroke(
                                width = roadLineWidthDp(true).dp.toPx() / scale,
                                join = StrokeJoin.Round,
                                cap = StrokeCap.Round,
                            ),
                        )
                    } else {
                        // Временная — слабее: без тёмной подложки, ниже alpha, чуть тоньше.
                        drawPath(
                            path = path,
                            color = Color(SELECTED_ROAD_COLOR_ARGB).copy(alpha = 0.55f),
                            style = Stroke(
                                width = 1.8f.dp.toPx() / scale,
                                join = StrokeJoin.Round,
                                cap = StrokeCap.Round,
                            ),
                        )
                    }
                }
            }

            // v0.9.4: государственная граница РФ — золотистая линия с тёмной подложкой
            // по внешним кольцам всех 31 частей; не красная, поверх заливок регионов.
            if (borderPath != null) {
                drawPath(
                    path = borderPath,
                    color = DangerColors.StateBorderShadow.copy(alpha = 0.92f),
                    style = Stroke(
                        width = 4.8.dp.toPx() / scale,
                        join = StrokeJoin.Round,
                        cap = StrokeCap.Round,
                    ),
                )
                drawPath(
                    path = borderPath,
                    color = DangerColors.StateBorder,
                    style = Stroke(
                        width = 2.4.dp.toPx() / scale,
                        join = StrokeJoin.Round,
                        cap = StrokeCap.Round,
                    ),
                )
            }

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

        // Общий список занятых прямоугольников: областные плашки, подписи городов
        // и подписи островных частей сдвигаются при наложении друг на друга.
        // Д-17 (правка 5): зоны UI (колонка/лента/правый верх) заняты до отрисовки любых
        // подписей карты — подписи регионов/НП/рек сдвигаются или скрываются, но не лезут под UI.
        val placedLabels = ArrayList<LabelRect>().apply { addAll(uiExclusionRects) }
        val collectedCityHits = ArrayList<CityLabelHit>()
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
                drawActiveBeacon(
                    model = currentModel,
                    pose = currentPose,
                    region = region,
                    pulse = pulse,
                    collisionAware = true,
                    placedLabels = placedLabels,
                )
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

        // Д-1: номера трасс — компактные бейджи в узлах полилиний, не чаще N пикселей
        // и только в свободных местах (регионы/маркеры уже заняли placedLabels → без наложений).
        if (projectedRoads != null && roadLayerVisibleAtZoom(currentPose.logZoom)) {
            drawRoadBadges(
                projectedRoads = projectedRoads,
                model = currentModel,
                pose = currentPose,
                selectedRouteRef = selectedRouteRef,
                logZoom = currentPose.logZoom,
                placedLabels = placedLabels,
                badgeHits = roadBadgeHits,
                settlements = settlements,
                uiExclusionRects = uiExclusionRects,
            )
        }

        // Правка 12: подписи НП — двухступенчатый зум-слой и collision-skip.
        // До первого порога не рисуются вовсе (никакого alpha); на 1.0 — центры/крупные,
        // на 2.0 — все; место занимают только в свободных от регионов/маркеров/бейджей местах.
        if (cityMarkers.isNotEmpty()) {
            visibleCityLabels(cityMarkers, currentPose.logZoom).forEach { city ->
                val screen = currentModel.worldToScreen(
                    AlbersRussia.project(city.lon, city.lat),
                    currentPose,
                )
                val placed = drawOutlinedMapLabel(
                    screen, city.name, fillPaint, strokePaint, metrics, placedLabels,
                    skipOnCollision = true,
                )
                if (placed != null) {
                    collectedCityHits += CityLabelHit(city.name, city.lat, city.lon, placed)
                }
            }
        }

        // Д-12: полный справочник НП России. Viewport-фильтр до отрисовки, пять эшелонов,
        // дедупликация с событийными НП и collision-skip после регионов/трасс/событийных городов.
        if (settlements != null) {
            visibleDirectoryCityLabels(
                directory = settlements,
                eventCities = cityMarkers,
                model = currentModel,
                pose = currentPose,
                canvasWidth = size.width,
                canvasHeight = size.height,
            ).forEach { city ->
                val screen = currentModel.worldToScreen(
                    AlbersRussia.project(city.lon, city.lat),
                    currentPose,
                )
                val placed = drawOutlinedMapLabel(
                    screen, city.name, fillPaint, strokePaint, metrics, placedLabels,
                    skipOnCollision = true,
                )
                if (placed != null) {
                    collectedCityHits += CityLabelHit(city.name, city.lat, city.lon, placed)
                }
            }
        }
        cityLabelHits.hits = collectedCityHits

        // Д-18: подписи рек по эшелонам; после городов — общий collision-skip.
        if (rivers != null) {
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
        if (selectedPaths.isNotEmpty()) {
            withTransform({
                translate(
                    left = size.width / 2f - currentPose.centerX.toFloat() * scale,
                    top = size.height / 2f + currentPose.centerY.toFloat() * scale,
                )
                scale(scaleX = scale, scaleY = -scale, pivot = Offset.Zero)
            }) {
                selectedPaths.forEach { selectedPath ->
                    drawPath(
                        path = selectedPath,
                        color = DangerColors.SelectedRegionOutline,
                        style = Stroke(
                            width = 2.6.dp.toPx() / scale,
                            join = StrokeJoin.Round,
                            cap = StrokeCap.Round,
                        ),
                    )
                }
            }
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

private fun buildCityBoundaryPath(boundary: CityBoundary): Path {
    val path = Path()
    boundary.rings.forEach { ring ->
        if (ring.size < 6) return@forEach
        path.moveTo(ring[0], ring[1])
        var i = 2
        while (i + 1 < ring.size) {
            path.lineTo(ring[i], ring[i + 1]); i += 2
        }
        path.close()
    }
    return path
}

private fun buildRiverPath(river: RiverFeature): Path {
    val path = Path()
    river.paths.forEach { flat ->
        if (flat.size < 4) return@forEach
        path.moveTo(flat[0], flat[1])
        var i = 2
        while (i + 1 < flat.size) {
            path.lineTo(flat[i], flat[i + 1]); i += 2
        }
    }
    return path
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
    selectedRouteRef: String?,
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
    val ordered = projectedRoads.routes.sortedBy { if (it.ref == selectedRouteRef) 0 else 1 }
    ordered.forEach { route ->
        if (!shouldShowRoadBadge(route.ref, selectedRouteRef, logZoom)) return@forEach
        val selected = route.ref == selectedRouteRef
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

private fun buildBorderPath(border: RfBorderShape): Path {
    val path = Path()
    border.rings.forEach { ring ->
        if (ring.size < 4) return@forEach
        path.moveTo(ring[0], ring[1])
        var index = 2
        while (index + 1 < ring.size) {
            path.lineTo(ring[index], ring[index + 1])
            index += 2
        }
        path.close()
    }
    return path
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
) {
    val screen = model.worldToScreen(region.labelPoint, pose)
    if (screen.x < -80f || screen.x > size.width + 80f || screen.y < -40f || screen.y > size.height + 40f) return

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
        ) ?: return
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

/** Строит параллели и меридианы в координатах проекции; на экране они выглядят дугами. */
private fun buildGraticulePaths(): List<Path> {
    val result = ArrayList<Path>()
    for (lon in 15..195 step 15) {
        val path = Path()
        var lat = 34.0
        var first = true
        while (lat <= 84.0) {
            val point = AlbersRussia.project(lon.toDouble(), lat)
            if (first) {
                path.moveTo(point.x.toFloat(), point.y.toFloat())
                first = false
            } else {
                path.lineTo(point.x.toFloat(), point.y.toFloat())
            }
            lat += 1.5
        }
        result += path
    }
    for (lat in 40..80 step 10) {
        val path = Path()
        var lon = 15.0
        var first = true
        while (lon <= 195.0) {
            val point = AlbersRussia.project(lon, lat.toDouble())
            if (first) {
                path.moveTo(point.x.toFloat(), point.y.toFloat())
                first = false
            } else {
                path.lineTo(point.x.toFloat(), point.y.toFloat())
            }
            lon += 1.5
        }
        result += path
    }
    return result
}
