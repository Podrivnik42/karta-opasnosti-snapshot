package ru.kartaopasnosti.ui.map

import java.util.Locale
import ru.kartaopasnosti.data.model.RegionCatalog

const val CITY_SEARCH_MAX_SUGGESTIONS = 8

/** Д-13: финальные зум-ориентиры поиска города по tier (выше порога видимости подписи). */
fun citySearchZoomForTier(tier: Int): Float = when (tier.coerceIn(1, 5)) {
    1 -> 1.2f
    2 -> 1.7f
    3 -> 2.7f
    4 -> 3.7f
    else -> 4.7f
}

data class CitySearchSuggestion(
    val city: DirectoryCity,
    val regionCode: String?,
    val regionName: String,
)

internal fun ringContains(ring: FloatArray, x: Double, y: Double): Boolean {
    if (ring.size < 6) return false
    var inside = false
    var j = ring.size - 2
    var i = 0
    while (i + 1 < ring.size) {
        val xi = ring[i].toDouble()
        val yi = ring[i + 1].toDouble()
        val xj = ring[j].toDouble()
        val yj = ring[j + 1].toDouble()
        if (((yi > y) != (yj > y)) && (x < (xj - xi) * (y - yi) / (yj - yi) + xi)) inside = !inside
        j = i
        i += 2
    }
    return inside
}

internal fun regionContainsPoint(region: RegionShape, x: Double, y: Double): Boolean {
    if (x < region.bounds.minX || x > region.bounds.maxX || y < region.bounds.minY || y > region.bounds.maxY) return false
    return region.polygons.any { polygon ->
        val rings = polygon.rings
        rings.isNotEmpty() && ringContains(rings[0], x, y) &&
            rings.drop(1).none { hole -> ringContains(hole, x, y) }
    }
}

/** Регион по координатам города через point-in-polygon по полигонам карты (с обходом dateline). */
fun regionCodeForCity(city: DirectoryCity, world: WorldMap): String? {
    // 0.10.44: для точек на упрощённой береговой/пограничной линии регион хранится в строке справочника.
    city.regionCode?.let { return it }
    for (lon in listOf(city.lon, city.lon + 360.0, city.lon - 360.0)) {
        val point = AlbersRussia.project(lon, city.lat)
        val matches = world.regions.filter { regionContainsPoint(it, point.x, point.y) }
        // Анклавы (Москва внутри Московской области) — выбираем наименьший по площади регион.
        matches.minByOrNull { region -> region.polygons.sumOf { it.area } }?.let { return it.code }
    }
    return null
}

fun regionNameForCity(city: DirectoryCity, world: WorldMap?): Pair<String?, String> {
    val code = world?.let { regionCodeForCity(city, it) }
    val name = code?.let { RegionCatalog.findForFeed(it)?.name ?: world?.region(it)?.name } ?: "Регион не определён"
    return code to name
}

/**
 * Д-13: до 8 подсказок; сначала совпадения с начала названия, затем содержащие;
 * внутри группы — меньше tier выше. Пустой запрос → пустой список.
 */
fun searchCityDirectory(
    directory: CityDirectory?,
    query: String,
    world: WorldMap?,
    limit: Int = CITY_SEARCH_MAX_SUGGESTIONS,
): List<CitySearchSuggestion> {
    val needle = query.trim().lowercase(Locale.ROOT)
    if (needle.isEmpty() || directory == null) return emptyList()
    val matches = directory.cities.mapNotNull { city ->
        val name = city.name.lowercase(Locale.ROOT)
        if (!name.contains(needle)) return@mapNotNull null
        val group = if (name.startsWith(needle)) 0 else 1
        Triple(city, group, name)
    }.sortedWith(
        compareBy<Triple<DirectoryCity, Int, String>> { it.second }
            .thenBy { it.first.tier }
            .thenBy { it.third }
            .thenBy { it.first.lat }
            .thenBy { it.first.lon },
    ).take(limit.coerceAtLeast(0))
    return matches.map { (city, _, _) ->
        val (code, name) = regionNameForCity(city, world)
        CitySearchSuggestion(city, code, name)
    }
}
