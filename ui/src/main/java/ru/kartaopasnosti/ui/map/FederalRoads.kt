package ru.kartaopasnosti.ui.map

import android.content.res.AssetManager
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import java.util.Locale
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

const val FEDERAL_ROADS_ASSET_NAME = "federal_roads.json"
const val MAX_FEDERAL_ROADS_ASSET_BYTES = 500 * 1024
const val ROAD_LABEL_MIN_SPACING_PX = 280f
const val ROAD_BADGE_MIN_ZOOM = 1f
const val ROAD_BADGE_BG_ALPHA = 0.36f
const val ROAD_BADGE_FONT_SP = 7.5f
const val ROAD_BADGE_HEIGHT_DP = 15f
const val ROAD_BADGE_TEXT_ARGB = 0xFFA9BCCB
const val ROAD_BUFFER_RADIUS_KM = 50.0
const val ROAD_COLOR_ARGB = 0xFF8FA8BC
const val SELECTED_ROAD_COLOR_ARGB = 0xFF4CDDF7

/** Одна федеральная трасса: номер, название, генерализованные линии и пересекаемые регионы. */
data class RoadRoute(
    val ref: String,
    val name: String,
    val lines: List<List<LonLat>>,
    val regions: Set<String> = emptySet(),
    val intersects: Set<String> = emptySet(),
    /** Д-15: НП справочника вдоль маршрута (в порядке следования). */
    val cities: List<String> = emptyList(),
) {
    val title: String get() = if (name.isBlank() || name == ref) ref else "$ref $name"

    /** A-2 v0.10.40: мировые границы трассы для зума до маршрута. */
    fun worldBounds(): MapBounds? {
        var minX = Double.POSITIVE_INFINITY; var minY = Double.POSITIVE_INFINITY
        var maxX = Double.NEGATIVE_INFINITY; var maxY = Double.NEGATIVE_INFINITY
        lines.forEach { line -> line.forEach { p ->
            val q = AlbersRussia.project(p.lon, p.lat)
            if (q.x < minX) minX = q.x; if (q.x > maxX) maxX = q.x
            if (q.y < minY) minY = q.y; if (q.y > maxY) maxY = q.y
        } }
        if (!minX.isFinite() || !minY.isFinite() || !maxX.isFinite() || !maxY.isFinite()) return null
        return MapBounds(minX, minY, maxX, maxY)
    }
}

/** Локальный офлайн-реестр федеральных трасс (без сетевой загрузки). */
class FederalRoads(val routes: List<RoadRoute>) {
    private val byRef: Map<String, RoadRoute> = routes.associateBy { it.ref }
    fun find(ref: String?): RoadRoute? = ref?.let { byRef[it] }
    fun title(ref: String): String = find(ref)?.title ?: ref
}

@Serializable
private data class RawRoads(
    val schema_version: Int = 1,
    val source: String? = null,
    val generated_at: String? = null,
    val TOLERANCE: Double? = null,
    val routes: List<RawRoad>,
)

@Serializable
private data class RawRoad(
    val ref: String,
    val name: String = "",
    val lines: List<List<List<Double>>>,
    val regions: List<String> = emptyList(),
    val intersects: List<String> = emptyList(),
    val cities: List<String> = emptyList(),
)

object FederalRoadsCodec {
    private val json = Json { ignoreUnknownKeys = true }

    fun decode(text: String): FederalRoads {
        val raw = try {
            json.decodeFromString(RawRoads.serializer(), text)
        } catch (error: Exception) {
            throw IllegalArgumentException("Не удалось прочитать federal_roads.json: ${error.message}", error)
        }
        require(raw.schema_version == 1) { "federal_roads.json: ожидался schema_version=1" }
        require(raw.routes.isNotEmpty()) { "federal_roads.json не содержит трасс" }
        val seen = HashSet<String>()
        val routes = raw.routes.map { road ->
            val ref = road.ref.trim()
            require(ref.isNotEmpty()) { "Трасса без номера" }
            require(seen.add(ref)) { "Номер трассы $ref повторяется" }
            require(road.lines.isNotEmpty()) { "Трасса $ref не содержит линий" }
            val lines = road.lines.mapIndexed { index, line ->
                require(line.size >= 2) { "Трасса $ref, линия ${index + 1}: нужно ≥2 точек" }
                line.map { pair ->
                    require(pair.size == 2) { "Трасса $ref: координата должна быть [lon,lat]" }
                    val lon = pair[0]
                    val lat = pair[1]
                    require(lon.isFinite() && lat.isFinite()) { "Трасса $ref: нечисловая координата" }
                    require(lat in -90.0..90.0) { "Трасса $ref: широта вне диапазона" }
                    require(lon in -180.0..360.0) { "Трасса $ref: долгота вне диапазона" }
                    LonLat(lon, lat)
                }
            }
            RoadRoute(
                ref, road.name.trim(), lines,
                road.regions.map { it.trim() }.filter { it.isNotEmpty() }.toSet(),
                road.intersects.map { it.trim() }.filter { it.isNotEmpty() }.toSet(),
                road.cities.map { it.trim() }.filter { it.isNotEmpty() },
            )
        }
        return FederalRoads(routes)
    }
}

object FederalRoadsAssetLoader {
    fun load(assets: AssetManager): FederalRoads {
        val text = assets.open(FEDERAL_ROADS_ASSET_NAME).bufferedReader(Charsets.UTF_8).use { it.readText() }
        return FederalRoadsCodec.decode(text)
    }
}

/** Готовая к отрисовке трасса: плоские массивы x,y,x,y в проекции Альбера. */
data class ProjectedRoadRoute(
    val ref: String,
    val name: String,
    val paths: List<FloatArray>,
    val regions: Set<String>,
    val cities: List<String> = emptyList(),
) {
    val title: String get() = if (name.isBlank() || name == ref) ref else "$ref $name"
}

data class ProjectedRoads(val routes: List<ProjectedRoadRoute>) {
    private val byRef = routes.associateBy { it.ref }
    fun find(ref: String?): ProjectedRoadRoute? = ref?.let { byRef[it] }
}

data class RoadLabelCandidate(val ref: String, val point: ScreenPoint)

data class RoadBadgeHit(val ref: String, val rect: LabelRect)

/** Геометрия бейджей последнего кадра: нужна тапу, чтобы отличить бейдж от линии. */
class RoadBadgeHitRegistry {
    var hits: List<RoadBadgeHit> = emptyList()

    fun hit(x: Float, y: Float): String? = hits.lastOrNull { hit ->
        x >= hit.rect.left && x <= hit.rect.right && y >= hit.rect.top && y <= hit.rect.bottom
    }?.ref
}

sealed interface RoadTapTarget {
    data class Badge(val ref: String) : RoadTapTarget
    data class Line(val ref: String) : RoadTapTarget
    data object Empty : RoadTapTarget
}

fun resolveRoadTap(
    x: Float,
    y: Float,
    badgeHits: List<RoadBadgeHit>,
    roads: ProjectedRoads?,
    model: MapCameraModel?,
    pose: CameraPose?,
    tolerancePx: Float = 14f,
    selectedRefs: Collection<String> = emptyList(),
    roadsLayerVisible: Boolean = true,
): RoadTapTarget {
    badgeHits.lastOrNull { hit ->
        x >= hit.rect.left && x <= hit.rect.right && y >= hit.rect.top && y <= hit.rect.bottom
    }?.let { return RoadTapTarget.Badge(it.ref) }
    if (roads == null || model == null || pose == null) return RoadTapTarget.Empty
    val line = RoadGeometry.hitTest(
        roads, model, pose, x, y, tolerancePx,
        selectedRefs = selectedRefs,
        roadsLayerVisible = roadsLayerVisible,
    )
    return if (line != null) RoadTapTarget.Line(line) else RoadTapTarget.Empty
}

enum class RoadHighlightKind { SELECTED, TRANSIENT }

data class RoadHighlight(val ref: String, val kind: RoadHighlightKind)

/** Все выбранные трассы подсвечиваются синим; их полилинии рисуются только в лёгком overlay. */
fun roadHighlights(selectedRefs: Collection<String>): List<RoadHighlight> =
    selectedRefs.mapNotNull { ref -> ref.trim().takeIf { it.isNotEmpty() } }
        .distinct()
        .map { RoadHighlight(it, RoadHighlightKind.SELECTED) }

/** Совместимость со старым одиночным контрактом (используется только устаревшими тестами). */
fun roadHighlights(selectedRef: String?, transientRef: String?): List<RoadHighlight> {
    val result = ArrayList<RoadHighlight>()
    selectedRef?.takeIf { it.isNotBlank() }?.let { result += RoadHighlight(it, RoadHighlightKind.SELECTED) }
    transientRef?.takeIf { it.isNotBlank() && it != selectedRef }
        ?.let { result += RoadHighlight(it, RoadHighlightKind.TRANSIENT) }
    return result
}

/** Видимость дорожных бейджей определяется только порогом зума, не выбором трассы. */
fun shouldShowRoadBadge(ref: String, selectedRefs: Collection<String>, logZoom: Float): Boolean =
    logZoom >= ROAD_BADGE_MIN_ZOOM && roadLayerVisibleAtZoom(logZoom)

fun shouldShowRoadBadge(ref: String, selectedRef: String?, logZoom: Float): Boolean =
    logZoom >= ROAD_BADGE_MIN_ZOOM && roadLayerVisibleAtZoom(logZoom)

const val ROAD_SEARCH_EMPTY_TEXT = "Трасса не найдена"

/** Правка 2: регистронезависимый live-фильтр по номеру (ref) и названию. */
fun filterRoadRoutes(roads: FederalRoads, query: String): List<RoadRoute> {
    val needle = query.trim().lowercase(Locale.ROOT)
    if (needle.isEmpty()) return roads.routes
    return roads.routes.filter { route ->
        route.ref.lowercase(Locale.ROOT).contains(needle) ||
            route.name.lowercase(Locale.ROOT).contains(needle) ||
            route.title.lowercase(Locale.ROOT).contains(needle)
    }
}

fun roadSearchCountLabel(count: Int): String = "Найдено: $count"

object RoadGeometry {
    private const val EARTH_RADIUS_KM = 6371.0088

    fun project(roads: FederalRoads): ProjectedRoads = ProjectedRoads(
        roads.routes.map { route ->
            ProjectedRoadRoute(
                ref = route.ref,
                name = route.name,
                paths = route.lines.map { line ->
                    val flat = FloatArray(line.size * 2)
                    line.forEachIndexed { index, point ->
                        val projected = AlbersRussia.project(point.lon, point.lat)
                        flat[index * 2] = projected.x.toFloat()
                        flat[index * 2 + 1] = projected.y.toFloat()
                    }
                    flat
                },
                regions = route.regions,
                cities = route.cities,
            )
        },
    )

    /** Расстояние от точки до ближайшего отрезка полилинии, км (локальная тангенциальная плоскость). */
    fun distanceKmToRoute(lat: Double, lon: Double, route: RoadRoute): Double {
        var best = Double.POSITIVE_INFINITY
        val kx = EARTH_RADIUS_KM * Math.PI / 180.0 * cos(Math.toRadians(lat))
        val ky = EARTH_RADIUS_KM * Math.PI / 180.0
        route.lines.forEach { line ->
            var previous: LonLat? = null
            line.forEach { point ->
                val px = (point.lon - lon) * kx
                val py = (point.lat - lat) * ky
                val prev = previous
                if (prev != null) {
                    val ax = (prev.lon - lon) * kx
                    val ay = (prev.lat - lat) * ky
                    val dx = px - ax
                    val dy = py - ay
                    val lengthSq = dx * dx + dy * dy
                    val t = if (lengthSq > 0.0) max(0.0, min(1.0, -(ax * dx + ay * dy) / lengthSq)) else 0.0
                    val cx = ax + t * dx
                    val cy = ay + t * dy
                    best = min(best, hypot(cx, cy))
                }
                previous = point
            }
        }
        return best
    }

    /** Подписи-номера в узлах полилинии, не чаще чем через [minSpacingPx] пикселей. */
    fun labelCandidates(
        route: ProjectedRoadRoute,
        model: MapCameraModel,
        pose: CameraPose,
        canvasWidth: Float,
        canvasHeight: Float,
        minSpacingPx: Float = ROAD_LABEL_MIN_SPACING_PX,
        edgeMargin: Float = 0f,
    ): List<RoadLabelCandidate> {
        val result = ArrayList<RoadLabelCandidate>()
        var last: ScreenPoint? = null
        route.paths.forEach { path ->
            var i = 0
            while (i + 1 < path.size) {
                val point = MapPoint(path[i].toDouble(), path[i + 1].toDouble())
                val screen = model.worldToScreen(point, pose)
                val inside = screen.x >= edgeMargin && screen.x <= canvasWidth - edgeMargin &&
                    screen.y >= edgeMargin && screen.y <= canvasHeight - edgeMargin
                if (inside && (last == null || hypot(screen.x - last!!.x, screen.y - last!!.y) >= minSpacingPx)) {
                    result += RoadLabelCandidate(route.ref, screen)
                    last = screen
                }
                i += 2
            }
        }
        return result
    }

    /** Ближайшая трасса к экранному тапу; null — вне допуска [tolerancePx]. */
    fun hitTest(
        roads: ProjectedRoads,
        model: MapCameraModel,
        pose: CameraPose,
        screenX: Float,
        screenY: Float,
        tolerancePx: Float = 14f,
        selectedRefs: Collection<String> = emptyList(),
        roadsLayerVisible: Boolean = true,
    ): String? {
        if (!roadsLayerVisible && selectedRefs.isEmpty()) return null
        var bestRef: String? = null
        var best = tolerancePx
        roads.routes.forEach { route ->
            // Ниже порога 80% невыбранные дороги не отрисованы и не должны ловить тап.
            // Выбранные трассы видны синим на любом зуме и снимаются тапом.
            if (!roadsLayerVisible && route.ref !in selectedRefs) return@forEach
            route.paths.forEach { path ->
                var previousX = 0f
                var previousY = 0f
                var i = 0
                while (i + 1 < path.size) {
                    val screen = model.worldToScreen(MapPoint(path[i].toDouble(), path[i + 1].toDouble()), pose)
                    if (i > 0) {
                        val d = pointSegmentDistance(screenX, screenY, previousX, previousY, screen.x, screen.y)
                        if (d <= best) {
                            best = d
                            bestRef = route.ref
                        }
                    }
                    previousX = screen.x
                    previousY = screen.y
                    i += 2
                }
            }
        }
        return bestRef
    }

    private fun pointSegmentDistance(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
        val dx = bx - ax
        val dy = by - ay
        val lengthSq = dx * dx + dy * dy
        val t = if (lengthSq > 0f) ((px - ax) * dx + (py - ay) * dy) / lengthSq else 0f
        val clamped = t.coerceIn(0f, 1f)
        return hypot(px - (ax + clamped * dx), py - (ay + clamped * dy))
    }
}

/** Иерархия: невыбранные дороги → ранние → боевые → выбранная/временная → подписи/чипы. */
enum class MapLayer(val rank: Int, val title: String) {
    ROAD(1, "дороги"),
    EARLY(2, "ранние регионы"),
    BATTLE(3, "боевые регионы"),
    ROAD_HIGHLIGHT(4, "выбранная/временная трасса"),
    CHIPS_AND_PLANKS(5, "чипы и плашки"),
}

/**
 * 2Б-30 (решение владельца 00:01): слой дорог/трасс виден при zoom ≥ 80 %
 * максимального диапазона. Порог задан одной константой.
 * Ниже порога дороги не рендерятся и не попадают в тайлы; выбранные трассы
 * подсвечиваются синим всегда отдельным selection-overlay.
 */
const val ROADS_VISIBLE_ZOOM_FRACTION: Float = 0.8f
val ROADS_VISIBLE_LOG_ZOOM: Float =
    MapCameraModel.MIN_LOG_ZOOM +
        (MapCameraModel.MAX_LOG_ZOOM - MapCameraModel.MIN_LOG_ZOOM) * ROADS_VISIBLE_ZOOM_FRACTION

fun roadLayerVisibleAtZoom(logZoom: Float): Boolean = logZoom + 1e-4f >= ROADS_VISIBLE_LOG_ZOOM

/** Тайлы привязаны к бакету, поэтому порог применяется к baseLogZoom бакета. */
fun roadsVisibleForTileBucket(bucket: Int): Boolean = roadLayerVisibleAtZoom(rasterBaseLogZoom(bucket))
fun roadLineWidthDp(selected: Boolean): Float = if (selected) 2.4f else 1.0f
