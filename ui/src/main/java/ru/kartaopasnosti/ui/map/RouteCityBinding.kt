package ru.kartaopasnosti.ui.map

import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import ru.kartaopasnosti.ui.map.CityHotPoints

private fun routeKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val kx = cos(Math.toRadians((lat1 + lat2) / 2.0))
    return hypot((lon2 - lon1) * kx, lat2 - lat1) * 111.195
}

/** Д-15: ближайший к точке НП из привязки трассы (справочник координат). */
fun nearestBoundRouteCity(
    route: RoadRoute,
    lat: Double,
    lon: Double,
    directory: CityDirectory?,
): String? {
    if (directory == null || route.cities.isEmpty()) return null
    val names = route.cities.map { it.trim().lowercase() }.toSet()
    return directory.cities
        .asSequence()
        .filter { it.name.trim().lowercase() in names }
        .minByOrNull { routeKm(lat, lon, it.lat, it.lon) }
        ?.name
}

/**
 * Имя НП для TTS/уведомления: приоритет — привязка трассы; ближайший к точке события
 * привязанный город, иначе точное имя события, если оно есть в привязке.
 */
fun routeCityForEvent(
    route: RoadRoute?,
    place: String?,
    citiesHotPoints: CityHotPoints?,
    directory: CityDirectory?,
): String? {
    if (route == null) return null
    val canonical = place?.trim()?.takeIf { it.isNotEmpty() }?.let { name ->
        route.cities.firstOrNull { it.equals(name, ignoreCase = true) }
    }
    if (canonical != null) return canonical
    val hot = citiesHotPoints?.find(place)
    val dir = hot?.let { directory?.findByName(it.name) } ?: directory?.findByName(place)
    val lat = hot?.lat ?: dir?.lat
    val lon = hot?.lon ?: dir?.lon
    if (lat != null && lon != null) return nearestBoundRouteCity(route, lat, lon, directory)
    return null
}

fun routesForCity(cityName: String, roads: FederalRoads?): List<String> =
    roads?.routes?.asSequence()
        ?.filter { route -> route.cities.any { it.equals(cityName, ignoreCase = true) } }
        ?.map { it.ref }
        ?.sorted()
        ?.toList()
        .orEmpty()

fun routeBadgeText(ref: String, cityName: String?): String =
    if (cityName.isNullOrBlank()) ref else "$ref · $cityName"
