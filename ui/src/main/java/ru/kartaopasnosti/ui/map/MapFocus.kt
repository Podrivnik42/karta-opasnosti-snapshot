package ru.kartaopasnosti.ui.map

import ru.kartaopasnosti.data.model.DangerEvent
import ru.kartaopasnosti.data.model.EarlySignal
import ru.kartaopasnosti.ui.roads.RouteAlertTarget

/** Цель явного клика по записи ленты: городская точка или bounding box региона. */
sealed interface MapFocusTarget {
    data class City(val point: MapPoint, val logZoom: Float? = null) : MapFocusTarget
    data class Region(val bounds: MapBounds) : MapFocusTarget
}

/**
 * Сопоставляет событие ленты с целью фокуса.
 *
 * place != null: сначала город из справочника (name/alias, без учёта регистра).
 * Если город не найден — мягкий fallback на полигон региона. place=null — регион.
 * Нет ни города, ни полигона — null: клик ничего не делает.
 */
fun focusTargetForEvent(
    event: DangerEvent,
    cities: CityHotPoints,
    world: WorldMap,
): MapFocusTarget? = focusTargetForPlace(event.place, event.regionCode, cities, world)

/** Тот же выбор цели (город/регион), что у боевой записи; для ранней строки ленты. */
fun focusTargetForEarlySignal(
    signal: EarlySignal,
    cities: CityHotPoints,
    world: WorldMap,
): MapFocusTarget? = focusTargetForPlace(signal.place, signal.regionCode, cities, world)

/** Фокус по тапу на alert-чип трассы: тот же city→region fallback, что у строки ленты. */
fun focusTargetForRouteAlertTarget(
    target: RouteAlertTarget,
    cities: CityHotPoints,
    world: WorldMap,
): MapFocusTarget? = focusTargetForPlace(target.place, target.regionCode, cities, world)

/** Общий city→region fallback для строк ленты и строк статистики. */
fun focusTargetForPlace(
    place: String?,
    regionCode: String,
    cities: CityHotPoints,
    world: WorldMap,
): MapFocusTarget? {
    if (!place.isNullOrBlank()) {
        val city = cities.find(place)
        if (city != null) {
            return MapFocusTarget.City(AlbersRussia.project(city.lon, city.lat))
        }
    }
    val region = world.region(regionCode) ?: return null
    return MapFocusTarget.Region(region.bounds)
}

const val CITY_FOCUS_ZOOM_FACTOR = 10.0

/**
 * Поза камеры для цели фокуса. Город центрируется в безопасной зоне карты с
 * десятикратным увеличением относительно обзора России; регион вписывается
 * целиком по центру своего bounding box (fitRegion).
 */
fun MapCameraModel.poseForFocus(target: MapFocusTarget): CameraPose = when (target) {
    is MapFocusTarget.City -> target.logZoom?.let { focusOnPointAtLogZoom(target.point, it) } ?: focusOnPoint(target.point)
    is MapFocusTarget.Region -> fitRegion(target.bounds)
}
