package ru.assistpilot.app.route

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import ru.assistpilot.app.geo.LatLon
import ru.assistpilot.app.offline.RadioHorizonMath
import kotlin.math.pow

@Serializable
data class RouteWaypoint(
    val lat: Double,
    val lon: Double,
    val name: String = "",
)

@Serializable
data class RouteWeather(
    val temperatureC: Double = 15.0,
    val windMs: Double = 0.0,
    val windDirectionDeg: Double = 0.0,
    val humidityPct: Double = 50.0,
    val pressureHpa: Double = 1013.25,
    val source: String = "manual",
    val observedAtMs: Long = 0L,
    val fresh: Boolean = false,
)

@Serializable
data class RouteCalcInputs(
    val mode: String = "AB",
    val waypoints: List<RouteWaypoint> = emptyList(),
    val batteryCapacityMah: Double = 5000.0,
    val cellsS: Int = 6,
    val nominalV: Double = 22.2,
    val eta: Double = 0.9,
    val kT: Double = 1.0,
    val kH: Double = 0.8,
    val kW: Double = 0.8,
    val pBaseW: Double = 200.0,
    val vMaxMs: Double = 20.0,
    val reserveFraction: Double = 0.2,
    val linkRangeKm: Double = 5.0,
    val zonesEnabled: Boolean = false,
    val useWeatherCorrection: Boolean = false,
    val weather: RouteWeather = RouteWeather(),
)

@Serializable
data class SegmentCorridor(
    val index: Int,
    val fromName: String,
    val toName: String,
    val distanceKm: Double,
    val requiredAboveStartM: Double,
    val requiredAltitudeM: Double,
)

@Serializable
data class RouteCalcResult(
    val mode: String,
    val totalDistanceKm: Double,
    val corridorAltitudeM: Double,
    val timeMinutes: Double,
    val energyWh: Double,
    val reserveWh: Double,
    val avgPowerW: Double,
    val windAtCorridorMs: Double,
    val segments: List<SegmentCorridor>,
    val weatherLine: String,
    val legalZoneLine: String,
    val weatherHint: String?,
)

@Serializable
data class SavedRoute(
    val id: String,
    val name: String,
    val inputs: RouteCalcInputs,
    val result: RouteCalcResult,
    val savedAtMs: Long,
)

data class DaringComparison(
    val directKm: Double,
    val bypassKm: Double,
    val batteryRangeKm: Double,
    val bypassDetourKm: Double,
    val daringRouteKm: Double,
    val daringShortageKm: Double,
    val daringWarning: String,
)

data class RadiusSector(
    val index: Int,
    val azimuthDeg: Double,
    val endpoint: RouteWaypoint,
    val requiredAltitudeM: Double,
    val reason: String?,
)

object RouteCalc {
    const val DEFAULT_WIND_ALPHA = 0.14

    /** 3.2: плотность воздуха, h — высота над уровнем моря в км. */
    fun airDensity(heightKm: Double): Double {
        val f = (1.0 - 0.0225 * heightKm).coerceAtLeast(0.0)
        return 1.225 * f.pow(4.256)
    }

    /** 3.5: профиль ветра V(h)=V10*(h/10)^a, h — метры. */
    fun windAtHeight(v10Ms: Double, heightM: Double, alpha: Double = DEFAULT_WIND_ALPHA): Double {
        if (heightM <= 0.0) return 0.0
        return v10Ms * (heightM / 10.0).pow(alpha)
    }

    /** 3.1: время полёта, часы. */
    fun flightTimeHours(inputs: RouteCalcInputs, windMs: Double = inputs.weather.windMs): Double {
        val capacityAh = inputs.batteryCapacityMah / 1000.0
        val energyWh = capacityAh * inputs.nominalV * inputs.eta * inputs.kT * inputs.kH
        val windFactor = 1.0 + inputs.kW * (windMs / inputs.vMaxMs.coerceAtLeast(0.001)).pow(2)
        val powerW = inputs.pBaseW.coerceAtLeast(0.001) * windFactor
        return energyWh / powerW
    }

    fun flightTimeMinutes(inputs: RouteCalcInputs, windMs: Double = inputs.weather.windMs): Double =
        flightTimeHours(inputs, windMs) * 60.0

    fun energyWh(inputs: RouteCalcInputs): Double =
        (inputs.batteryCapacityMah / 1000.0) * inputs.nominalV * inputs.eta * inputs.kT * inputs.kH

    fun avgPowerW(inputs: RouteCalcInputs, windMs: Double = inputs.weather.windMs): Double {
        val windFactor = 1.0 + inputs.kW * (windMs / inputs.vMaxMs.coerceAtLeast(0.001)).pow(2)
        return inputs.pBaseW.coerceAtLeast(0.001) * windFactor
    }

    /**
     * 5/11.3: коридор — максимум требуемой абсолютной высоты по сегментам;
     * расчёт сегмента тем же РГ-ядром (DEM → бисекция, k=4/3).
     */
    fun calculate(
        inputs: RouteCalcInputs,
        terrainAt: (LatLon) -> Double?,
    ): RouteCalcResult {
        val points = inputs.waypoints.map { LatLon(it.lat, it.lon) }
        val segments = mutableListOf<SegmentCorridor>()
        var totalKm = 0.0
        var corridor = Double.NEGATIVE_INFINITY
        for (i in 0 until points.size - 1) {
            val profile = RadioHorizonMath.buildProfile(points[i], points[i + 1], { p -> terrainAt(p) })
            val distanceKm = RadioHorizonMath.distanceMeters(points[i], points[i + 1]) / 1000.0
            totalKm += distanceKm
            val startAlt = profile.startAltM ?: 0.0
            val req = profile.requiredFlightAboveStartM
            val requiredAlt = if (req != null) startAlt + req else Double.NaN
            if (requiredAlt.isFinite()) corridor = maxOf(corridor, requiredAlt)
            segments += SegmentCorridor(
                index = i + 1,
                fromName = inputs.waypoints[i].name.ifBlank { "Т${i + 1}" },
                toName = inputs.waypoints[i + 1].name.ifBlank { "Т${i + 2}" },
                distanceKm = distanceKm,
                requiredAboveStartM = req ?: Double.NaN,
                requiredAltitudeM = requiredAlt,
            )
        }
        val corridorM = if (corridor.isFinite()) corridor else 0.0
        val windAtCorridor = windAtHeight(inputs.weather.windMs, corridorM)
        val weatherLine = when {
            inputs.weather.fresh -> "погода: онлайн-срез от ${formatTime(inputs.weather.observedAtMs)}"
            inputs.weather.observedAtMs > 0 -> "данные погоды от ${formatTime(inputs.weather.observedAtMs)}"
            else -> "данные погоды: ручной ввод"
        }
        val legal = legalLine(inputs.zonesEnabled, inputs.zonesEnabled)
        return RouteCalcResult(
            mode = inputs.mode,
            totalDistanceKm = totalKm,
            corridorAltitudeM = corridorM,
            timeMinutes = flightTimeMinutes(inputs, windAtCorridor),
            energyWh = energyWh(inputs),
            reserveWh = energyWh(inputs) * inputs.reserveFraction,
            avgPowerW = avgPowerW(inputs, windAtCorridor),
            windAtCorridorMs = windAtCorridor,
            segments = segments,
            weatherLine = weatherLine,
            legalZoneLine = legal,
            weatherHint = weatherHint(inputs),
        )
    }

    fun weatherHint(inputs: RouteCalcInputs): String? {
        val cold = inputs.weather.temperatureC <= -5.0
        val windy = inputs.weather.windMs >= 8.0
        if (!(cold || windy) || inputs.useWeatherCorrection) return null
        return if (cold) "на улице холодно — не забудь включить поправку на метеоусловия"
        else "на улице ветрено — не забудь включить поправку на метеоусловия"
    }

    fun weatherConfirmText(inputs: RouteCalcInputs): String? {
        if (weatherHint(inputs) == null) return null
        return "Реальные результаты полёта будут сильно зависеть от погодных условий. Использовать поправку на метеоусловия?"
    }

    /** 11.7: правовые строки Справки в обоих состояниях слоя зон. */
    fun legalLine(zonesLayerConnected: Boolean, trajectoryChanged: Boolean): String = when {
        !zonesLayerConnected ->
            "в связи с тем, что слой бесполётных зон не подключён, полёт может нарушать действующее законодательство РФ"
        trajectoryChanged ->
            "расчёт может измениться за счёт увеличения расстояния"
        else -> "слой бесполётных зон подключён; проверьте маршрут и действующие ограничения"
    }

    /** 11.8: причина мёртвого сектора; зона учитывается только при включённом слое. */
    fun sectorReason(zonesEnabled: Boolean, radioOk: Boolean, zoneHit: Boolean, batteryOk: Boolean): String? = when {
        !radioOk -> "радио"
        zonesEnabled && zoneHit -> "зона"
        !batteryOk -> "батарея"
        else -> null
    }

    /** 1.2: мёртвые сектора радиуса с причиной (радио/зона/батарея). */
    fun radiusSectors(
        center: RouteWaypoint,
        radiusKm: Double,
        sectors: Int = 24,
        terrainAt: (LatLon) -> Double?,
        zonesEnabled: Boolean,
        zoneHit: (LatLon) -> Boolean,
        batteryRangeKm: Double,
    ): List<RadiusSector> {
        val count = sectors.coerceIn(4, 72)
        val start = LatLon(center.lat, center.lon)
        val out = ArrayList<RadiusSector>(count)
        for (i in 0 until count) {
            val az = 360.0 * i / count
            val p = RadioHorizonMath.destination(start, az, radiusKm * 1000.0)
            val profile = RadioHorizonMath.buildProfile(start, p, { q -> terrainAt(q) })
            val startAlt = profile.startAltM
            val req = profile.requiredFlightAboveStartM
            val requiredAlt = if (startAlt != null && req != null) startAlt + req else Double.NaN
            val radioOk = requiredAlt.isFinite()
            val hit = zonesEnabled && zoneHit(p)
            val batteryOk = radiusKm <= batteryRangeKm
            out += RadiusSector(
                index = i,
                azimuthDeg = az,
                endpoint = RouteWaypoint(p.lat, p.lon, "Сектор ${i + 1}"),
                requiredAltitudeM = requiredAlt,
                reason = sectorReason(zonesEnabled, radioOk, hit, batteryOk),
            )
        }
        return out
    }

    /** Точка внутри полигона зон (outer ring, без дыр). */
    fun pointInZones(lat: Double, lon: Double, polygons: List<List<List<LatLon>>>): Boolean {
        for (poly in polygons) {
            val outer = poly.firstOrNull() ?: continue
            if (!pointInRing(lat, lon, outer)) continue
            val inHole = poly.drop(1).any { pointInRing(lat, lon, it) }
            if (!inHole) return true
        }
        return false
    }

    private fun pointInRing(lat: Double, lon: Double, ring: List<LatLon>): Boolean {
        if (ring.size < 3) return false
        var inside = false
        var j = ring.size - 1
        for (i in ring.indices) {
            val xi = ring[i].lon
            val yi = ring[i].lat
            val xj = ring[j].lon
            val yj = ring[j].lat
            if (((yi > lat) != (yj > lat)) &&
                (lon < (xj - xi) * (lat - yi) / ((yj - yi).takeIf { it != 0.0 } ?: 1e-12) + xi)
            ) inside = !inside
            j = i
        }
        return inside
    }

    /** Трасса пересекает зону (проверка по выборкам). */
    fun segmentHitsZones(start: RouteWaypoint, end: RouteWaypoint, polygons: List<List<List<LatLon>>>): Boolean {
        val a = LatLon(start.lat, start.lon)
        val b = LatLon(end.lat, end.lon)
        val bearing = RadioHorizonMath.bearingDeg(a, b)
        val dist = RadioHorizonMath.distanceMeters(a, b)
        for (i in 0..16) {
            val p = if (i == 0) a else if (i == 16) b else RadioHorizonMath.destination(a, bearing, dist * i / 16.0)
            if (pointInZones(p.lat, p.lon, polygons)) return true
        }
        return false
    }

    /** Простейший обход: одна промежуточная точка в стороне от середины трассы. */
    fun bypassWaypoint(
        start: RouteWaypoint,
        end: RouteWaypoint,
        polygons: List<List<List<LatLon>>>,
        offsetKm: Double = 1.5,
    ): RouteWaypoint? {
        val a = LatLon(start.lat, start.lon)
        val b = LatLon(end.lat, end.lon)
        val bearing = RadioHorizonMath.bearingDeg(a, b)
        val mid = RadioHorizonMath.destination(a, bearing, RadioHorizonMath.distanceMeters(a, b) / 2.0)
        var best: RouteWaypoint? = null
        var bestKm = Double.POSITIVE_INFINITY
        val offsets = listOf(offsetKm, offsetKm * 2.0, offsetKm * 3.3, offsetKm * 5.5)
        for (km in offsets) {
            for (side in listOf(90.0, -90.0)) {
                val p = RadioHorizonMath.destination(mid, bearing + side, km * 1000.0)
                val wp = RouteWaypoint(p.lat, p.lon, "Обход")
                if (!segmentHitsZones(start, wp, polygons) && !segmentHitsZones(wp, end, polygons)) {
                    val total = RadioHorizonMath.distanceMeters(a, p) + RadioHorizonMath.distanceMeters(p, b)
                    if (total < bestKm) {
                        bestKm = total
                        best = wp
                    }
                }
            }
        }
        return best
    }

    /** 11.4: пример-вектор «прямой 2 км → обход 4 км → батарея 3,5 км». */
    fun daringComparison(directKm: Double, bypassKm: Double, batteryRangeKm: Double): DaringComparison {
        val detour = bypassKm - directKm
        val shortage = (bypassKm - batteryRangeKm).coerceAtLeast(0.0)
        return DaringComparison(
            directKm = directKm,
            bypassKm = bypassKm,
            batteryRangeKm = batteryRangeKm,
            bypassDetourKm = detour,
            daringRouteKm = directKm,
            daringShortageKm = shortage,
            daringWarning = "дерзкий маршрут требует высокого профессионализма: по трассе допускаются просадки по связи; штраф за нарушение зон 20–50 тыс. ₽",
        )
    }

    fun formatTime(ms: Long): String {
        if (ms <= 0L) return "—"
        val s = java.text.SimpleDateFormat("dd.MM.yyyy HH:mm", java.util.Locale.US)
        return s.format(java.util.Date(ms))
    }

    fun formatMinutes(minutes: Double): String {
        val total = minutes.coerceAtLeast(0.0)
        val h = (total / 60.0).toInt()
        val m = (total - h * 60.0).toInt()
        return if (h > 0) "${h} ч ${m} мин" else "${m} мин"
    }
}

/** 11.6: сохранение/открытие маршрутов (JSON в prefs; JVM-тестируется кодировщик). */
object RoutePlanCodec {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    fun encode(list: List<SavedRoute>): String = json.encodeToString(list)
    fun decode(text: String): List<SavedRoute> = runCatching { json.decodeFromString<List<SavedRoute>>(text) }.getOrDefault(emptyList())
    fun upsert(list: List<SavedRoute>, route: SavedRoute): List<SavedRoute> = list.filter { it.id != route.id } + route
}
