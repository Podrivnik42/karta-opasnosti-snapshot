package ru.kartaopasnosti.ui.map

import android.content.res.AssetManager
import java.util.Locale
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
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
    /** 0.10.44: канонический OSM id (`n…`/`w…`/`r…`) — единственный ключ привязки точки к карточке. */
    val id: String = "",
    /** Скрыт с карты порогом 0.10.44, но данные строки сохраняются. */
    val minor: Boolean = false,
    /** Строка нового национального слоя ≥5000 (базовые 2673 не пересматриваются). */
    val nationalLayer: Boolean = false,
    /** Код региона для прибрежных/пограничных точек вне упрощённого контура polygons.json. */
    val regionCode: String? = null,
)

class CityDirectory(val cities: List<DirectoryCity>) {
    val size: Int get() = cities.size
    val majorCount: Int get() = cities.count { it.major }
    private val byId: Map<String, DirectoryCity> = cities.associateBy { it.id }

    fun findById(id: String?): DirectoryCity? = id?.takeIf { it.isNotBlank() }?.let { byId[it] }

    /** Поиск по имени — только для не-geographic сценариев (поиск/текст); не для привязки точки к карточке. */
    fun findByName(name: String?): DirectoryCity? {
        val key = name?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() } ?: return null
        val sameName = cities.filter { it.name.lowercase(Locale.ROOT) == key }
        // 0.10.45: новые скрытые деревни-тёзки (например, Брянск в Бурятии) не должны
        // заслонять базовый город в legacy-фолбэках по имени. Карточки по-прежнему только по id.
        return sameName.firstOrNull { !it.minor && !it.nationalLayer }
            ?: sameName.firstOrNull { !it.minor }
            ?: sameName.firstOrNull()
    }

    /** Совместимый fallback для тапа по СОБЫТИЙНОМУ маячку без OSM id: ближайшая одноимённая строка в 2 км. */
    fun findNearestSameName(name: String?, lat: Double, lon: Double, maxKm: Double = 2.0): DirectoryCity? {
        val key = name?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() } ?: return null
        return cities.asSequence()
            .filter { it.name.lowercase(Locale.ROOT) == key }
            .map { it to directoryDistanceKm(lat, lon, it.lat, it.lon) }
            .filter { it.second <= maxKm }
            .minByOrNull { it.second }?.first
    }
}

data class CityLabelHit(
    val id: String,
    val name: String,
    val lat: Double,
    val lon: Double,
    val rect: LabelRect,
    val regionCode: String? = null,
)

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
    val id: String = "",
    val n: String,
    val lat: Double,
    val lon: Double,
    val m: Int = 0,
    val t: Int = 5,
    val p: Int? = null,
    val k: Int = 3,
    val elev: Int? = null,
    val r: String? = null,
    val minor: Int = 0,
    val nat: Int = 0,
)

@Serializable
private data class RawCityDirectory(
    val cities: List<RawDirectoryCity>,
)

object CityDirectoryCodec {
    private val json = Json { ignoreUnknownKeys = true }

    fun decode(text: String): CityDirectory {
        val raw = json.decodeFromString(RawCityDirectory.serializer(), text)
        val seenIds = HashSet<String>()
        val rows = raw.cities.mapNotNull { city ->
            val id = city.id.trim()
            val name = city.n.trim()
            if (id.isEmpty() || name.isEmpty() || !city.lat.isFinite() || !city.lon.isFinite()) return@mapNotNull null
            // Дедупликация СТРОГО по OSM id. Имя и координаты не являются ключом:
            // одноимённые НП в разных регионах обязаны оставаться отдельными строками.
            if (!seenIds.add(id)) return@mapNotNull null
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
                id = id,
                minor = city.minor != 0,
                nationalLayer = city.nat != 0,
                regionCode = city.r?.trim()?.takeIf { it.isNotEmpty() },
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

private fun directoryDistanceKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val p1 = Math.toRadians(lat1); val p2 = Math.toRadians(lat2)
    val dp = Math.toRadians(lat2 - lat1); val dl = Math.toRadians(lon2 - lon1)
    val a = sin(dp / 2).let { it * it } + cos(p1) * cos(p2) * sin(dl / 2).let { it * it }
    return 2.0 * 6371.0088 * asin(min(1.0, sqrt(a)))
}

/**
 * 0.10.44: без ID-дедупликации по имени. Событийный маячок без OSM id сопоставляется
 * со СВОЕЙ строкой справочника по имени и расстоянию ≤2 км; затем исключается только
 * id этой строки. Одноимённые НП в других регионах/на расстоянии остаются на карте.
 */
fun directoryCitiesWithoutEventCities(
    directory: CityDirectory,
    eventCities: List<CityHotPoint>,
): List<DirectoryCity> {
    if (eventCities.isEmpty()) return directory.cities
    val eventIds = HashSet<String>()
    eventCities.forEach { event ->
        val eventName = normalizeCityDirectoryName(event.name)
        directory.cities.asSequence()
            .filter { it.id.isNotEmpty() && normalizeCityDirectoryName(it.name) == eventName }
            .map { it to directoryDistanceKm(event.lat, event.lon, it.lat, it.lon) }
            .filter { it.second <= 2.0 }
            .minByOrNull { it.second }?.first?.let { eventIds += it.id }
    }
    return directory.cities.filter { it.id.isBlank() || it.id !in eventIds }
}

const val NATIONAL_LAYER_MIN_POPULATION = 5000

/**
 * Базовые 2673 не пересматриваются; minor скрывает только помеченные строки.
 * Новый национальный слой: city/town видимы как городские НП, village — только при population≥5000;
 * деревенские строки ниже порога сохранены в справочнике с minor=1.
 */
fun directoryCityVisibleOnMap(city: DirectoryCity): Boolean =
    !city.minor && (
        !city.nationalLayer || city.typeCode != 3 ||
            (city.population ?: 0) >= NATIONAL_LAYER_MIN_POPULATION
        )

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
    directoryCityVisibleOnMap(city) && logZoom >= directoryCityMinLogZoom(city.tier)

/** Число видимых подписей с каждым именем (>=2 → Collision). Только видимое окно, не весь справочник. */
fun cityNameCollisionCounts(names: List<String>): Map<String, Int> =
    names.groupingBy { normalizeCityDirectoryName(it) }.eachCount().filterValues { it > 1 }

/** 1.9: регион в скобках добавляется ТОЛЬКО при одноимённой коллизии в видимом окне. */
fun directoryCityLabelText(city: DirectoryCity, collisionCounts: Map<String, Int>, world: WorldMap?): String {
    if ((collisionCounts[normalizeCityDirectoryName(city.name)] ?: 0) < 2) return city.name
    return "${city.name} (${regionNameForCity(city, world).second})"
}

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
