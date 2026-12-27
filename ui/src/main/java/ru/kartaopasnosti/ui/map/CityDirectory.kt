package ru.kartaopasnosti.ui.map

import android.content.res.AssetManager
import java.util.Locale
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Д-12: точка полного справочника НП России; major — областные центры/миллионники/центры ФО/города-герои. */
data class DirectoryCity(
    val name: String,
    val lat: Double,
    val lon: Double,
    val major: Boolean = false,
    val tier: Int = 5,
    /** OSM population, если тег был; иначе null → в карточке «—». */
    val population: Int? = null,
    /** 1 — город, 2 — ПГТ, 3 — прочий НП (компактный код ассета). */
    val typeCode: Int = 3,
    /** Высота над уровнем моря, м (Open-Meteo; null → «—»). */
    val elevation: Int? = null,
)

class CityDirectory(val cities: List<DirectoryCity>) {
    val size: Int get() = cities.size
    val majorCount: Int get() = cities.count { it.major }
    fun findByName(name: String?): DirectoryCity? {
        val key = name?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() } ?: return null
        return cities.firstOrNull { it.name.lowercase(Locale.ROOT) == key }
    }
}

data class CityLabelHit(val name: String, val lat: Double, val lon: Double, val rect: LabelRect)

class CityLabelHitRegistry {
    var hits: List<CityLabelHit> = emptyList()
    fun hit(x: Float, y: Float): CityLabelHit? = hits.lastOrNull { h ->
        x >= h.rect.left && x <= h.rect.right && y >= h.rect.top && y <= h.rect.bottom
    }
}

fun DirectoryCity.typeLabel(): String = when (typeCode) {
    1 -> "город"
    2 -> "ПГТ"
    else -> "населённый пункт"
}

fun DirectoryCity.echelonLabel(): String = "Эшелон $tier"

@Serializable
private data class RawDirectoryCity(
    val n: String,
    val lat: Double,
    val lon: Double,
    val m: Int = 0,
    val t: Int = 5,
    val p: Int? = null,
    val k: Int = 3,
    val elev: Int? = null,
)

@Serializable
private data class RawCityDirectory(
    val cities: List<RawDirectoryCity>,
)

object CityDirectoryCodec {
    private val json = Json { ignoreUnknownKeys = true }

    fun decode(text: String): CityDirectory {
        val raw = json.decodeFromString(RawCityDirectory.serializer(), text)
        val seen = HashSet<String>()
        val rows = raw.cities.mapNotNull { city ->
            val name = city.n.trim()
            if (name.isEmpty() || !city.lat.isFinite() || !city.lon.isFinite()) return@mapNotNull null
            val key = "${name.lowercase(Locale.ROOT)}|${city.lat}|${city.lon}"
            if (!seen.add(key)) return@mapNotNull null
            // major-список объединяется с существующим CITY_LABEL_MAJOR_NAMES без дублей.
            DirectoryCity(
                name = name,
                lat = city.lat,
                lon = city.lon,
                major = city.m != 0 || name in CITY_LABEL_MAJOR_NAMES,
                tier = city.t.coerceIn(1, 5),
                population = city.p?.takeIf { it > 0 },
                typeCode = city.k.coerceIn(1, 3),
                elevation = city.elev,
            )
        }
        return CityDirectory(rows)
    }
}

object CityDirectoryAssetLoader {
    const val ASSET_NAME = "cities_russia.json"

    fun load(assets: AssetManager): CityDirectory =
        CityDirectoryCodec.decode(assets.open(ASSET_NAME).bufferedReader(Charsets.UTF_8).use { it.readText() })
}

private fun normalizeCityDirectoryName(name: String): String = name.trim().lowercase(Locale.ROOT)

/** Д-12: событийные НП имеют приоритет; их канонические имена и алиасы не дублируются справочником. */
fun directoryCitiesWithoutEventCities(
    directory: CityDirectory,
    eventCities: List<CityHotPoint>,
): List<DirectoryCity> {
    if (eventCities.isEmpty()) return directory.cities
    val eventNames = eventCities.flatMap { city -> listOf(city.name) + city.aliases }
        .mapTo(HashSet()) { normalizeCityDirectoryName(it) }
    return directory.cities.filter { normalizeCityDirectoryName(it.name) !in eventNames }
}

/** Д-12 clarification: эшелоны полного справочника. Событийные НП сохраняют старую лестницу 1.0/2.0. */
const val DIRECTORY_TIER_1_MIN_LOG_ZOOM = 1.0f
const val DIRECTORY_TIER_2_MIN_LOG_ZOOM = 1.5f
const val DIRECTORY_TIER_3_MIN_LOG_ZOOM = 2.5f
const val DIRECTORY_TIER_4_MIN_LOG_ZOOM = 3.5f
const val DIRECTORY_TIER_5_MIN_LOG_ZOOM = 4.5f

fun directoryCityMinLogZoom(tier: Int): Float = when (tier.coerceIn(1, 5)) {
    1 -> DIRECTORY_TIER_1_MIN_LOG_ZOOM
    2 -> DIRECTORY_TIER_2_MIN_LOG_ZOOM
    3 -> DIRECTORY_TIER_3_MIN_LOG_ZOOM
    4 -> DIRECTORY_TIER_4_MIN_LOG_ZOOM
    else -> DIRECTORY_TIER_5_MIN_LOG_ZOOM
}

fun directoryCityLabelVisibleAtZoom(city: DirectoryCity, logZoom: Float): Boolean =
    logZoom >= directoryCityMinLogZoom(city.tier)

/**
 * Д-12: viewport-фильтр до отрисовки. Оставляет только видимые точки, прошедшие зум-лестницу,
 * и исключает НП, уже отрисованные как событийные города (имя/алиас).
 */
fun visibleDirectoryCityLabels(
    directory: CityDirectory,
    eventCities: List<CityHotPoint>,
    model: MapCameraModel,
    pose: CameraPose,
    canvasWidth: Float,
    canvasHeight: Float,
    marginPx: Float = 24f,
): List<DirectoryCity> {
    if (pose.logZoom < CITY_LABEL_MAJOR_MIN_LOG_ZOOM) return emptyList()
    val allowed = directoryCitiesWithoutEventCities(directory, eventCities)
    return allowed.filter { city ->
        if (!directoryCityLabelVisibleAtZoom(city, pose.logZoom)) return@filter false
        val screen = model.worldToScreen(AlbersRussia.project(city.lon, city.lat), pose)
        screen.x >= -marginPx && screen.x <= canvasWidth + marginPx &&
            screen.y >= -marginPx && screen.y <= canvasHeight + marginPx
    }
}
