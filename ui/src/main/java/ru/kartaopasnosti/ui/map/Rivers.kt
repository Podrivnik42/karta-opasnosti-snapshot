package ru.kartaopasnosti.ui.map

import android.content.res.AssetManager
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

const val RIVER_MAIN_LABEL_MIN_LOG_ZOOM = 1.0f
const val RIVER_TRIBUTARY_LABEL_MIN_LOG_ZOOM = 3.0f
const val RIVER_CARD_MAX_DISTANCE_KM = 10.0

data class RiverFeature(
    val name: String,
    val major: Boolean,
    val rank: Int,
    val paths: List<FloatArray>,
    val labelPoint: MapPoint,
    val minX: Double,
    val minY: Double,
    val maxX: Double,
    val maxY: Double,
    val rawLines: List<List<LonLat>> = emptyList(),
    val nameRu: String? = null,
    val osmWidth: String? = null,
    val navigable: Boolean? = null,
    val waterway: String? = null,
    val lengthKm: Double = 0.0,
)

class Rivers(val rivers: List<RiverFeature>) {
    val size: Int get() = rivers.size
    fun find(name: String?): RiverFeature? = rivers.firstOrNull {
        it.name.equals(name, ignoreCase = true) || it.nameRu?.equals(name, ignoreCase = true) == true
    }
}

@Serializable
private data class RawRiver(
    val n: String,
    val c: Int = 2,
    val rank: Int = 9,
    val label: List<Double> = emptyList(),
    val lines: List<List<List<Double>>> = emptyList(),
    val nr: String? = null,
    val w: String? = null,
    val nav: Boolean? = null,
    val wt: String? = null,
)

@Serializable
private data class RawRivers(val rivers: List<RawRiver>)

object RiversAssetLoader {
    const val ASSET_NAME = "rivers_russia.json"
    private val json = Json { ignoreUnknownKeys = true }

    fun decode(text: String): Rivers {
        val raw = json.decodeFromString(RawRivers.serializer(), text)
        val rows = raw.rivers.mapNotNull { river ->
            val paths = ArrayList<FloatArray>()
            var minX = Double.POSITIVE_INFINITY; var minY = Double.POSITIVE_INFINITY
            var maxX = Double.NEGATIVE_INFINITY; var maxY = Double.NEGATIVE_INFINITY
            for (line in river.lines) {
                if (line.size < 2) continue
                val flat = FloatArray(line.size * 2)
                line.forEachIndexed { i, pair ->
                    if (pair.size < 2) return@forEachIndexed
                    val p = AlbersRussia.project(pair[0], pair[1])
                    flat[i * 2] = p.x.toFloat(); flat[i * 2 + 1] = p.y.toFloat()
                    minX = minOf(minX, p.x); maxX = maxOf(maxX, p.x)
                    minY = minOf(minY, p.y); maxY = maxOf(maxY, p.y)
                }
                paths += flat
            }
            if (paths.isEmpty()) return@mapNotNull null
            val label = if (river.label.size >= 2) AlbersRussia.project(river.label[0], river.label[1])
            else MapPoint((minX + maxX) / 2.0, (minY + maxY) / 2.0)
            val rawLines = river.lines.map { line -> line.mapNotNull { pair ->
                if (pair.size >= 2) LonLat(pair[0], pair[1]) else null
            } }
            var lengthKm = 0.0
            for (line in rawLines) {
                for (i in 0 until line.size - 1) lengthKm += riverKm(line[i].lat, line[i].lon, line[i + 1].lat, line[i + 1].lon)
            }
            RiverFeature(
                river.n.trim(), river.c == 1, river.rank, paths, label, minX, minY, maxX, maxY,
                rawLines, river.nr, river.w, river.nav, river.wt, lengthKm,
            )
        }
        return Rivers(rows)
    }

    fun load(assets: AssetManager): Rivers =
        decode(assets.open(ASSET_NAME).bufferedReader(Charsets.UTF_8).use { it.readText() })
}

fun riverLineWidthDp(major: Boolean): Float = if (major) 1.8f else 0.9f

/**
 * 2Б-30 (решение владельца 00:01): реки рендерятся только в тайлах бакетов ≥ 70 %
 * максимального диапазона (logZoom ≥ 4.2); ниже — riverShapes=0 и речные тайлы
 * выгружаются из кеша. Механика аналога порога дорог.
 */
const val RIVERS_VISIBLE_ZOOM_FRACTION: Float = 0.7f
val RIVERS_VISIBLE_LOG_ZOOM: Float =
    MapCameraModel.MIN_LOG_ZOOM +
        (MapCameraModel.MAX_LOG_ZOOM - MapCameraModel.MIN_LOG_ZOOM) * RIVERS_VISIBLE_ZOOM_FRACTION

fun riverLayerVisibleAtZoom(logZoom: Float): Boolean = logZoom + 1e-4f >= RIVERS_VISIBLE_LOG_ZOOM

fun riversVisibleForTileBucket(bucket: Int): Boolean = riverLayerVisibleAtZoom(rasterBaseLogZoom(bucket))

fun riverLabelVisibleAtZoom(major: Boolean, logZoom: Float): Boolean =
    if (major) logZoom >= RIVER_MAIN_LABEL_MIN_LOG_ZOOM else logZoom >= RIVER_TRIBUTARY_LABEL_MIN_LOG_ZOOM

fun visibleRiverFeatures(
    rivers: Rivers?,
    model: MapCameraModel,
    pose: CameraPose,
    canvasWidth: Float,
    canvasHeight: Float,
    marginPx: Float = 24f,
): List<RiverFeature> {
    if (rivers == null) return emptyList()
    return rivers.rivers.filter { river ->
        val minScreen = model.worldToScreen(MapPoint(river.minX, river.minY), pose)
        val maxScreen = model.worldToScreen(MapPoint(river.maxX, river.maxY), pose)
        maxScreen.x >= -marginPx && minScreen.x <= canvasWidth + marginPx &&
            maxScreen.y >= -marginPx && minScreen.y <= canvasHeight + marginPx
    }
}

private fun riverKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val kx = kotlin.math.cos(Math.toRadians((lat1 + lat2) / 2.0))
    return kotlin.math.hypot((lon2 - lon1) * kx, lat2 - lat1) * 111.195
}

/** Д-18: ближайшая именованная река для строки «Река: …» в карточке (точка в пределах 10 км). */
fun riverForCity(rivers: Rivers?, lat: Double, lon: Double, maxKm: Double = RIVER_CARD_MAX_DISTANCE_KM): String? {
    if (rivers == null) return null
    var bestName: String? = null
    var bestKm = maxKm
    val cosLat = kotlin.math.cos(Math.toRadians(lat)).coerceAtLeast(1e-6)
    for (river in rivers.rivers) {
        if (river.name.isBlank()) continue
        for (path in river.rawLines) {
            var i = 0
            while (i + 1 < path.size) {
                val ax = (path[i].lon - lon) * cosLat; val ay = path[i].lat - lat
                val bx = (path[i + 1].lon - lon) * cosLat; val by = path[i + 1].lat - lat
                val dx = bx - ax; val dy = by - ay
                val l2 = dx * dx + dy * dy
                val t = if (l2 == 0.0) 0.0 else (-(ax * dx + ay * dy) / l2).coerceIn(0.0, 1.0)
                val km = kotlin.math.hypot(ax + t * dx, ay + t * dy) * 111.195
                if (km < bestKm) {
                    bestKm = km
                    bestName = river.name
                }
                i += 1
            }
        }
    }
    return bestName
}
