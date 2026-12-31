package ru.kartaopasnosti.ui.map

import kotlin.math.floor
import kotlin.math.pow

/** Debounce after gesture/animation stop before tiles are requested. */
const val TILE_IDLE_DEBOUNCE_MS: Long = 180L
/** Every currently visible tile goes before any ring (+1) tile. */
const val TILE_RING_PRIORITY_OFFSET: Long = 50_000_000L
/** Makes every PROGRESSIVE task (visible+ring) run before the first EXACT pass. */
const val TILE_EXACT_PRIORITY_OFFSET: Long = 100_000_000L
/** Grace before recycling an evicted bitmap: the UI/render thread may still draw it. */
const val TILE_RECYCLE_GRACE_MS: Long = 250L
/** Redraw pulse while tiles are arriving (cache publication is not Compose state). */
const val TILE_REFRESH_INTERVAL_MS: Long = 50L

/** F14F: one tile shape with the minimum log-zoom at which it becomes visible. */
data class TileSceneShape(
    val shape: TileShape,
    val minLogZoom: Float = 0f,
)

/**
 * Immutable static geometry snapshot for the BASE tile layer. Fills (regions, city
 * boundaries) are drawn from exact rings; outlines, roads and borders go through
 * bounds-culling + Douglas-Peucker in buildTileCommands.
 *
 * Rivers and the pulsing active/early highlights stay in their existing dynamic
 * Compose layers; they are intentionally not baked into static tiles.
 */
data class TileScene(
    val worldBounds: MapBounds,
    /** Regions (fill+outline), always rendered in BASE. */
    val baseShapes: List<TileShape>,
    val cityShapes: List<TileSceneShape>,
    /** Roads are kept separately: they are requested only at extreme zoom (2Б-27). */
    val roadShapes: List<TileShape> = emptyList(),
    val borderShapes: List<TileShape> = emptyList(),
    /** Rivers join BASE tiles only at/above the 70% zoom threshold (2Б-30). */
    val riverShapes: List<TileShape> = emptyList(),
) {
    /** City boundaries join the tile only at/above their directory tier threshold. */
    fun shapesFor(
        bucketLogZoom: Float,
        includeRoads: Boolean = true,
        includeRivers: Boolean = true,
    ): List<TileShape> {
        val roads = if (includeRoads) roadShapes else emptyList()
        val rivers = if (includeRivers) riverShapes else emptyList()
        if (cityShapes.isEmpty() && roads.isEmpty() && rivers.isEmpty() && borderShapes.isEmpty()) return baseShapes
        val out = ArrayList<TileShape>(baseShapes.size + rivers.size + roads.size + borderShapes.size + cityShapes.size)
        out.addAll(baseShapes)
        out.addAll(rivers)
        out.addAll(roads)
        out.addAll(borderShapes)
        for (item in cityShapes) {
            if (bucketLogZoom + 1e-4f >= item.minLogZoom) out.add(item.shape)
        }
        return out
    }
}

/**
 * Pure BASE-scene builder. Colours/widths mirror StaticMapRasterRenderer so the tile
 * layer reproduces the original static map without Compose Paths.
 */
fun buildTileScene(
    world: WorldMap,
    projectedRoads: ProjectedRoads?,
    cityBoundaries: CityBoundaries?,
    settlements: CityDirectory?,
    landFillColors: List<Int>,
    monitoredOutlineColor: Int,
    unmonitoredFillColor: Int,
    unmonitoredOutlineColor: Int,
    density: Float,
    roadColor: Int,
    cityFillColor: Int,
    cityOutlineColor: Int,
    borderShadowColor: Int,
    borderColor: Int,
    roadsLayerEnabled: Boolean,
    rivers: Rivers? = null,
    riversLayerEnabled: Boolean = true,
): TileScene {
    val regions = ArrayList<TileShape>()
    // Regions: fill + outline in one command (fill ring exact, holes EVEN_ODD).
    world.regions.forEachIndexed { index, region ->
        val fill = if (region.monitored) {
            landFillColors.getOrNull(index % landFillColors.size.coerceAtLeast(1)) ?: 0
        } else unmonitoredFillColor
        val outline = if (region.monitored) monitoredOutlineColor else unmonitoredOutlineColor
        val stroke = (if (region.monitored) 0.7f else 0.85f) * density
        for (polygon in region.polygons) {
            val outer = polygon.rings.firstOrNull() ?: continue
            if (outer.size < 6) continue
            val holes = if (polygon.rings.size > 1) polygon.rings.drop(1) else emptyList()
            regions += TileShape(
                points = outer,
                color = outline,
                strokeWidthPx = stroke,
                closed = true,
                fillColor = fill,
                holes = holes,
            )
        }
    }
    // Federal roads: same colour/width as the old static raster. Выбранные трассы
    // не исключаются из базового набора: их синяя подсветка рисуется отдельным
    // лёгким overlay поверх, поэтому смена выбора не инвалидирует дорожные тайлы.
    val roadShapes = ArrayList<TileShape>()
    if (roadsLayerEnabled && projectedRoads != null) {
        for (route in projectedRoads.routes) {
            for (path in route.paths) {
                if (path.size < 4) continue
                roadShapes += TileShape(path, roadColor, 1.0f * density, closed = false)
            }
        }
    }
    // State border: shadow pass then main pass, matching the original ordering.
    val borderShapes = ArrayList<TileShape>()
    world.rfBorder?.rings?.let { rings ->
        for (ring in rings) {
            if (ring.size < 4) continue
            borderShapes += TileShape(ring, borderShadowColor, 4.8f * density, closed = true)
        }
        for (ring in rings) {
            if (ring.size < 4) continue
            borderShapes += TileShape(ring, borderColor, 2.4f * density, closed = true)
        }
    }
    // 2Б-30: реки — отдельные stroke-шейпы; в тайл попадают только по порогу 70%
    // (см. shapesFor(includeRivers)), ниже — riverShapes=0 и выгрузка из кеша.
    val riverShapes = ArrayList<TileShape>()
    if (riversLayerEnabled && rivers != null) {
        val minorColor = 0x6B5D8FBA.toInt() // argb(107, 0x5D, 0x8F, 0xBA)
        val majorColor = 0x945D8FBA.toInt() // argb(148, 0x5D, 0x8F, 0xBA)
        for (river in rivers.rivers) {
            val color = if (river.major) majorColor else minorColor
            val width = riverLineWidthDp(river.major) * density / RASTER_STATIC_DOWNSAMPLE
            for (path in river.paths) {
                if (path.size < 4) continue
                riverShapes += TileShape(path, color, width, closed = false)
            }
        }
    }
    // City boundaries at the same tier zoom thresholds as visibleCityBoundaries.
    val cities = ArrayList<TileSceneShape>()
    if (cityBoundaries != null && settlements != null) {
        for (boundary in cityBoundaries.polygons) {
            val city = settlements.cities.firstOrNull {
                it.name.equals(boundary.name, ignoreCase = true) &&
                    kotlin.math.abs(it.lat - boundary.lat) < 1e-4 &&
                    kotlin.math.abs(it.lon - boundary.lon) < 1e-4
            } ?: settlements.findByName(boundary.name) ?: continue
            if (!directoryCityVisibleOnMap(city)) continue
            val minZoom = directoryCityMinLogZoom(city.tier)
            for (ring in boundary.rings) {
                if (ring.size < 6) continue
                cities += TileSceneShape(
                    TileShape(
                        points = ring,
                        color = cityOutlineColor,
                        strokeWidthPx = 1.4f * density,
                        closed = true,
                        fillColor = cityFillColor,
                    ),
                    minZoom,
                )
            }
        }
    }
    return TileScene(
        worldBounds = world.bounds,
        baseShapes = regions,
        cityShapes = cities,
        roadShapes = roadShapes,
        borderShapes = borderShapes,
        riverShapes = riverShapes,
    )
}

/** LOD is a pure function of the bucket, so a TileKey is stable for the whole bucket. */
fun tileLodForBucket(bucket: Int): TileLod = TileLod.forLogZoom(rasterBaseLogZoom(bucket))

/**
 * Base raster was always rendered at RASTER_STATIC_DOWNSAMPLE=2. Tiles keep the same
 * half-resolution base (512 bitmap pixels cover 1024 canonical base pixels), which also
 * cuts the visible tile count on a 3200×2136 tablet from 35 to 12.
 */
fun tileDownsampleForBucket(bucket: Int): Int = RASTER_STATIC_DOWNSAMPLE

fun tileLevelForBucket(
    bucket: Int,
    quality: GfxQuality,
    downsample: Int = tileDownsampleForBucket(bucket),
): GfxLevel = GfxLevel(tileLodForBucket(bucket), quality, downsample)

fun tileKeyFor(
    snapshotEpoch: Int,
    layer: TileLayerKind,
    bucket: Int,
    quality: GfxQuality,
    coord: TileCoord,
    downsample: Int = tileDownsampleForBucket(bucket),
): TileKey = TileKey(
    snapshotEpoch = snapshotEpoch,
    layer = layer,
    level = tileLevelForBucket(bucket, quality, downsample),
    zoomBucket = bucket,
    col = coord.col,
    row = coord.row,
)

/**
 * 2Б-28 A2: priority for PROGRESSIVE tasks. Visible tiles use pure centre distance;
 * ring-only tiles get a large offset, so no ring tile can overtake a visible one.
 * The offset is below TILE_EXACT_PRIORITY_OFFSET: all PROGRESSIVE still run before EXACT.
 */
fun tilePriorityDistance(
    centerCol: Int,
    centerRow: Int,
    coord: TileCoord,
    visible: Boolean,
): Long = tileDistanceToViewport(centerCol, centerRow, coord.col, coord.row) +
    if (visible) 0L else TILE_RING_PRIORITY_OFFSET

/**
 * Canonical base pose of a bucket: fixed centre = world centre, scale = bucket base.
 * It does not depend on camera pose, therefore col/row tile keys are reusable while
 * panning inside the same zoom bucket.
 */
fun tileCanonicalPose(bounds: MapBounds, bucket: Int): CameraPose =
    CameraPose(bounds.centerX, bounds.centerY, rasterBaseLogZoom(bucket))

/** Inclusive tile index rectangle for a rectangle given in canonical base pixels. */
data class TileViewportWindow(
    val minCol: Int,
    val maxCol: Int,
    val minRow: Int,
    val maxRow: Int,
) {
    fun coords(ring: Int = 0): List<TileCoord> {
        require(ring >= 0)
        val out = ArrayList<TileCoord>((maxCol - minCol + 1 + 2 * ring) * (maxRow - minRow + 1 + 2 * ring))
        for (row in minRow - ring..maxRow + ring) {
            for (col in minCol - ring..maxCol + ring) out += TileCoord(col, row)
        }
        return out
    }
}

fun tileWindowForBaseRect(
    minX: Double,
    minY: Double,
    maxX: Double,
    maxY: Double,
    tileSize: Int = TILE_SIZE_PX,
): TileViewportWindow {
    require(tileSize > 0)
    val loX = minOf(minX, maxX); val hiX = maxOf(minX, maxX)
    val loY = minOf(minY, maxY); val hiY = maxOf(minY, maxY)
    return TileViewportWindow(
        minCol = floor(loX / tileSize.toDouble()).toInt(),
        maxCol = floor(hiX / tileSize.toDouble()).toInt(),
        minRow = floor(loY / tileSize.toDouble()).toInt(),
        maxRow = floor(hiY / tileSize.toDouble()).toInt(),
    )
}

/**
 * Tiles covering the current viewport for [bucket]'s canonical base grid. The camera
 * pose may be inside any part of the bucket; only the window changes, never the keys.
 */
fun visibleTileWindow(
    model: MapCameraModel,
    pose: CameraPose,
    bounds: MapBounds,
    bucket: Int,
): TileViewportWindow {
    val baseScale = model.overviewScale * 2.0.pow(rasterBaseLogZoom(bucket).toDouble())
    val w0 = model.screenToWorld(0f, 0f, pose)
    val w1 = model.screenToWorld(model.width, model.height, pose)
    val minWorldX = minOf(w0.x, w1.x); val maxWorldX = maxOf(w0.x, w1.x)
    val minWorldY = minOf(w0.y, w1.y); val maxWorldY = maxOf(w0.y, w1.y)
    fun baseX(wx: Double) = model.width / 2.0 + (wx - bounds.centerX) * baseScale
    fun baseY(wy: Double) = model.height / 2.0 - (wy - bounds.centerY) * baseScale
    val tileSize = TILE_SIZE_PX * tileDownsampleForBucket(bucket)
    return tileWindowForBaseRect(
        minX = baseX(minWorldX),
        maxX = baseX(maxWorldX),
        // Screen/base Y is inverted relative to world Y.
        minY = baseY(maxWorldY),
        maxY = baseY(minWorldY),
        tileSize = tileSize,
    )
}

/** Dense Moscow agglomeration box (city 77 + oblast 50) for per-zone perf counters. */
fun moscowDenseBounds(world: WorldMap): MapBounds? {
    val dense = world.regions.filter {
        it.code == "77" || it.code == "50" || it.name.contains("Москв", ignoreCase = true)
    }
    if (dense.isEmpty()) return null
    return MapBounds(
        minX = dense.minOf { it.bounds.minX },
        minY = dense.minOf { it.bounds.minY },
        maxX = dense.maxOf { it.bounds.maxX },
        maxY = dense.maxOf { it.bounds.maxY },
    )
}
