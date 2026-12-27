package ru.kartaopasnosti.ui.map

import android.content.res.AssetManager
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Д-16: административный полигон города (кольца x,y,x,y в проекции Альбера). */
data class CityBoundary(
    val name: String,
    val rings: List<FloatArray>,
    val minX: Double = 0.0,
    val minY: Double = 0.0,
    val maxX: Double = 0.0,
    val maxY: Double = 0.0,
)

class CityBoundaries(val polygons: List<CityBoundary>) {
    val size: Int get() = polygons.size
    private val byName: Map<String, CityBoundary> = polygons.associateBy { it.name.lowercase() }
    fun find(name: String): CityBoundary? = byName[name.lowercase()]
}

@Serializable
private data class RawCityBoundary(val n: String, val rings: List<List<List<Double>>>)

@Serializable
private data class RawCityBoundaries(val polygons: List<RawCityBoundary>)

object CityBoundaryAssetLoader {
    const val ASSET_NAME = "city_boundaries.json"
    private val json = Json { ignoreUnknownKeys = true }

    fun decode(text: String): CityBoundaries {
        val raw = json.decodeFromString(RawCityBoundaries.serializer(), text)
        val rows = raw.polygons.mapNotNull { p ->
            val name = p.n.trim()
            if (name.isEmpty()) return@mapNotNull null
            val rings = ArrayList<FloatArray>()
            for (ring in p.rings) {
                if (ring.size < 3) continue
                val flat = FloatArray(ring.size * 2)
                var minX = Double.POSITIVE_INFINITY; var minY = Double.POSITIVE_INFINITY
                var maxX = Double.NEGATIVE_INFINITY; var maxY = Double.NEGATIVE_INFINITY
                ring.forEachIndexed { index, pair ->
                    if (pair.size < 2) return@forEachIndexed
                    val point = AlbersRussia.project(pair[0], pair[1])
                    flat[index * 2] = point.x.toFloat(); flat[index * 2 + 1] = point.y.toFloat()
                    minX = minOf(minX, point.x); maxX = maxOf(maxX, point.x)
                    minY = minOf(minY, point.y); maxY = maxOf(maxY, point.y)
                }
                if (minX.isFinite()) rings += flat
            }
            if (rings.isEmpty()) return@mapNotNull null
            val allX = rings.flatMap { r -> (0 until r.size step 2).map { r[it].toDouble() } }
            val allY = rings.flatMap { r -> (1 until r.size step 2).map { r[it].toDouble() } }
            CityBoundary(name, rings, allX.min(), allY.min(), allX.max(), allY.max())
        }
        return CityBoundaries(rows)
    }

    fun load(assets: AssetManager): CityBoundaries =
        decode(assets.open(ASSET_NAME).bufferedReader(Charsets.UTF_8).use { it.readText() })
}

/**
 * Д-16: полигон появляется/гаснет по тому же tier-порогу, что подпись справочника;
 * viewport-фильтр по bbox полигона; collision для полигонов не требуется.
 */
fun visibleCityBoundaries(
    boundaries: CityBoundaries?,
    directory: CityDirectory?,
    model: MapCameraModel,
    pose: CameraPose,
    canvasWidth: Float,
    canvasHeight: Float,
    marginPx: Float = 24f,
): List<CityBoundary> {
    if (boundaries == null || directory == null) return emptyList()
    return boundaries.polygons.filter { boundary ->
        val city = directory.findByName(boundary.name) ?: return@filter false
        if (!directoryCityLabelVisibleAtZoom(city, pose.logZoom)) return@filter false
        val minScreen = model.worldToScreen(MapPoint(boundary.minX, boundary.minY), pose)
        val maxScreen = model.worldToScreen(MapPoint(boundary.maxX, boundary.maxY), pose)
        maxScreen.x >= -marginPx && minScreen.x <= canvasWidth + marginPx &&
            maxScreen.y >= -marginPx && minScreen.y <= canvasHeight + marginPx
    }
}
