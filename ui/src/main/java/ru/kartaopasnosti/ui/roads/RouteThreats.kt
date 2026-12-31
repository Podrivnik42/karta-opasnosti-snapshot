package ru.kartaopasnosti.ui.roads

import ru.kartaopasnosti.data.model.EarlySignal
import ru.kartaopasnosti.data.model.ActiveDanger
import ru.kartaopasnosti.ui.map.CityHotPoints
import ru.kartaopasnosti.ui.map.FederalRoads
import ru.kartaopasnosti.ui.map.ROAD_BUFFER_RADIUS_KM
import ru.kartaopasnosti.ui.map.RoadGeometry
import ru.kartaopasnosti.ui.map.RoadRoute

enum class RouteThreatKind { ON_ROUTE, ON_ROUTE_REGION }

/** Событие «на трассе»: exact — в 50 км от полилинии, region — без геопривязки, но регион пересекается. */
data class RouteThreatMatch(
    val routeRef: String,
    val kind: RouteThreatKind,
    val distanceKm: Double? = null,
) {
    val weakRegion: Boolean get() = kind == RouteThreatKind.ON_ROUTE_REGION
    val markerText: String
        get() = if (weakRegion) "🛣 на трассе (регион)" else "🛣 на трассе"
}

object RouteThreatPolicy {
    fun match(
        place: String?,
        regionCode: String,
        cities: CityHotPoints?,
        route: RoadRoute?,
    ): RouteThreatMatch? {
        if (route == null) return null
        val city = cities?.find(place)
        if (city != null) {
            val distance = RoadGeometry.distanceKmToRoute(city.lat, city.lon, route)
            return if (distance <= ROAD_BUFFER_RADIUS_KM + 1e-9) {
                RouteThreatMatch(route.ref, RouteThreatKind.ON_ROUTE, distance)
            } else {
                null
            }
        }
        return if (regionCode in route.regions) {
            RouteThreatMatch(route.ref, RouteThreatKind.ON_ROUTE_REGION)
        } else {
            null
        }
    }

    fun match(signal: EarlySignal, cities: CityHotPoints?, route: RoadRoute?): RouteThreatMatch? =
        match(signal.place, signal.regionCode, cities, route)

    /** Мультивыбор: событие считается «на трассах», если совпала хотя бы одна выбранная. */
    fun matchAny(
        place: String?,
        regionCode: String,
        cities: CityHotPoints?,
        routes: List<RoadRoute>,
    ): RouteThreatMatch? = routes.firstNotNullOfOrNull { match(place, regionCode, cities, it) }

    fun matchAny(signal: EarlySignal, cities: CityHotPoints?, routes: List<RoadRoute>): RouteThreatMatch? =
        matchAny(signal.place, signal.regionCode, cities, routes)
}

/** Д-15: при наличии привязанного НП — «..., город Домодедово»; иначе прежний регион. */
fun routeThreatSpeechText(routeRef: String, regionName: String, cityName: String? = null): String =
    if (!cityName.isNullOrBlank()) "Угроза на выбранной трассе $routeRef, город $cityName"
    else "Угроза на выбранной трассе $routeRef, $regionName"

fun selectedRouteChipText(routeRef: String): String = "ТРАССА: $routeRef"

/** Активное событие на выбранной трассе; id/timestamp нужны для выбора самого нового. */
data class RouteAlertTarget(
    val id: String,
    val isEarly: Boolean,
    val timestamp: Long,
    val place: String?,
    val regionCode: String,
)

fun routeAlertTargets(
    activeBattle: List<ActiveDanger>,
    activeEarly: List<EarlySignal>,
    cities: CityHotPoints?,
    route: RoadRoute?,
): List<RouteAlertTarget> {
    if (route == null) return emptyList()
    val result = ArrayList<RouteAlertTarget>()
    activeBattle.forEach { danger ->
        if (RouteThreatPolicy.match(danger.place, danger.regionCode, cities, route) != null) {
            result += RouteAlertTarget(
                id = "battle:${danger.regionCode}:${danger.dangerType.wireValue}:${danger.place ?: ""}:${danger.since}",
                isEarly = false,
                timestamp = danger.since,
                place = danger.place,
                regionCode = danger.regionCode,
            )
        }
    }
    activeEarly.forEach { signal ->
        if (RouteThreatPolicy.match(signal, cities, route) != null) {
            result += RouteAlertTarget(
                id = "early:${signal.id}",
                isEarly = true,
                timestamp = signal.lastAt,
                place = signal.place,
                regionCode = signal.regionCode,
            )
        }
    }
    return result
}

fun routeAlertTargets(
    activeBattle: List<ActiveDanger>,
    activeEarly: List<EarlySignal>,
    cities: CityHotPoints?,
    routes: List<RoadRoute>,
): List<RouteAlertTarget> {
    if (routes.isEmpty()) return emptyList()
    val result = ArrayList<RouteAlertTarget>()
    activeBattle.forEach { danger ->
        if (RouteThreatPolicy.matchAny(danger.place, danger.regionCode, cities, routes) != null) {
            result += RouteAlertTarget(
                id = "battle:${danger.regionCode}:${danger.dangerType.wireValue}:${danger.place ?: ""}:${danger.since}",
                isEarly = false,
                timestamp = danger.since,
                place = danger.place,
                regionCode = danger.regionCode,
            )
        }
    }
    activeEarly.forEach { signal ->
        if (RouteThreatPolicy.matchAny(signal, cities, routes) != null) {
            result += RouteAlertTarget(
                id = "early:${signal.id}",
                isEarly = true,
                timestamp = signal.lastAt,
                place = signal.place,
                regionCode = signal.regionCode,
            )
        }
    }
    return result
}

fun newestRouteAlertTarget(
    activeBattle: List<ActiveDanger>,
    activeEarly: List<EarlySignal>,
    cities: CityHotPoints?,
    route: RoadRoute?,
): RouteAlertTarget? = routeAlertTargets(activeBattle, activeEarly, cities, route).maxByOrNull { it.timestamp }

fun newestRouteAlertTarget(
    activeBattle: List<ActiveDanger>,
    activeEarly: List<EarlySignal>,
    cities: CityHotPoints?,
    routes: List<RoadRoute>,
): RouteAlertTarget? = routeAlertTargets(activeBattle, activeEarly, cities, routes).maxByOrNull { it.timestamp }

enum class SelectedRouteChipAction { FOCUS_ALERT_EVENT, CLEAR_SELECTION }

/** Тап по alert-чипу фокусирует, по обычному — снимает выбор. */
fun selectedRouteChipAction(alert: Boolean): SelectedRouteChipAction =
    if (alert) SelectedRouteChipAction.FOCUS_ALERT_EVENT else SelectedRouteChipAction.CLEAR_SELECTION

fun normalizeSelectedRouteRef(ref: String?, roads: FederalRoads?): String? =
    ref?.trim()?.takeIf { it.isNotEmpty() && roads?.find(it) != null }

fun normalizeSelectedRouteRefs(refs: Collection<String>, roads: FederalRoads?): List<String> =
    refs.mapNotNull { normalizeSelectedRouteRef(it, roads) }.distinct()

/** Мультивыбор: тап по выбранной трассе снимает её, по видимой невыбранной — добавляет. */
fun toggleSelectedRouteRef(
    selectedRefs: Collection<String>,
    ref: String,
    roads: FederalRoads?,
): List<String> {
    val normalized = normalizeSelectedRouteRefs(selectedRefs, roads)
    val target = normalizeSelectedRouteRef(ref, roads) ?: return normalized
    return if (target in normalized) normalized.filterNot { it == target } else normalized + target
}

const val ROUTE_NOT_SELECTED_TEXT = "Трасса не выбрана"

/** Правка 8: подзаголовок карточки «Выбранная трасса» — «<номер> — <название>». */
fun selectedRouteCardSubtitle(route: RoadRoute?): String = when {
    route == null -> ROUTE_NOT_SELECTED_TEXT
    route.name.isBlank() || route.name == route.ref -> route.ref
    else -> "${route.ref} — ${route.name}"
}

fun selectedRoutesCardSubtitle(routes: List<RoadRoute>): String = when (routes.size) {
    0 -> ROUTE_NOT_SELECTED_TEXT
    1 -> selectedRouteCardSubtitle(routes.first())
    else -> "Выбрано трасс: ${routes.size} — " +
        routes.take(3).joinToString(", ") { it.ref } +
        if (routes.size > 3) "…" else ""
}

/**
 * Правка 8: чисто UI-состояние раскрытия редактора (не DataStore).
 * open() раскрывает и запрашивает автофокус; collapse() сворачивает и сбрасывает запрос.
 */
data class RouteEditorUiState(
    val expanded: Boolean = false,
    val focusPending: Boolean = false,
) {
    fun open(): RouteEditorUiState = RouteEditorUiState(expanded = true, focusPending = true)

    fun collapse(): RouteEditorUiState = RouteEditorUiState()
}

/** Порядок уведомлений: боевые > трасса > обычные. */
enum class RouteNotificationPriority(val rank: Int) { BATTLE(0), ROUTE(1), ORDINARY(2) }

fun routeNotificationPriority(isBattle: Boolean, onRoute: Boolean): RouteNotificationPriority = when {
    isBattle -> RouteNotificationPriority.BATTLE
    onRoute -> RouteNotificationPriority.ROUTE
    else -> RouteNotificationPriority.ORDINARY
}

data class RouteTtsDecision(val allowed: Boolean, val text: String?)

/** TTS только для боевых и confident-ранних; weak-ранние без TTS даже на трассе. */
fun routeTtsDecision(
    isBattle: Boolean,
    earlyConfident: Boolean,
    onRoute: Boolean,
    routeRef: String?,
    regionName: String,
    cityName: String? = null,
): RouteTtsDecision {
    if (!onRoute || routeRef.isNullOrBlank()) return RouteTtsDecision(false, null)
    if (isBattle || earlyConfident) {
        return RouteTtsDecision(true, routeThreatSpeechText(routeRef, regionName, cityName))
    }
    return RouteTtsDecision(false, null)
}

/** Стабильная очередь ранних: confident-на-трассе раньше слабых/обычных. */
fun orderEarlySignalsForRoute(signals: List<EarlySignal>, isOnRoute: (EarlySignal) -> Boolean): List<EarlySignal> =
    signals.withIndex().sortedWith(
        compareBy<IndexedValue<EarlySignal>>({ if (isOnRoute(it.value)) 0 else 1 }, { it.index }),
    ).map { it.value }
