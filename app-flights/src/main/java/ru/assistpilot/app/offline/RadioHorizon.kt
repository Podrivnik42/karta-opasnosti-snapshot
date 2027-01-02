package ru.assistpilot.app.offline

import ru.assistpilot.app.geo.LatLon
import ru.assistpilot.app.geo.haversineKm
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Фиксированная палитра графики РГ REV.3. Цифры всегда чёрные с белой обводкой. */
object RadioHorizonPalette {
    const val AXIS_BLACK = 0xFF000000L
    const val AXIS_H_RED = 0xFFE53935L
    const val START_ORANGE = 0xFFE67E22L
    const val HREQ_GREEN = 0xFF27AE60L
    const val TERRAIN_BROWN = 0xFF8B5E3CL
    const val TEXT_HALO = 0xFFFFFFFFL
    const val LIGHT_BG = 0xFFFFFFFFL
    const val DARK_BG = 0xFF0B1725L
    /** Лёгкая подложка графика: светло-серый тон палитры чипов, alpha ~8%. */
    const val PANEL_BACKING = 0x14A7BCD1L

    // ДОП-7: цветовая карта «элемент → цвет линии → цвет цифры».
    const val AXIS_L_COLOR = AXIS_BLACK
    const val AXIS_H_COLOR = AXIS_H_RED
    const val START_LINE_COLOR = START_ORANGE
    const val START_LABEL_COLOR = START_ORANGE
    const val TERRAIN_COLOR = TERRAIN_BROWN
    const val PEAK_LABEL_COLOR = TERRAIN_BROWN
    const val REQ_LINE_COLOR = HREQ_GREEN
    const val REQ_HEIGHT_LABEL_COLOR = HREQ_GREEN
    const val END_LABEL_COLOR = AXIS_BLACK
}

data class RadioHorizonBearing(
    val azimuthDeg: Double,
    val rumb: String,
    /** Угол в квадранте (0..90): «СЗ 45°» — 45° к западу от севера. */
    val quadrantAngleDeg: Int,
    /** Основная подпись: румб + угол квадранта, например «СЗ 45°». */
    val display: String,
    /** Истинный азимут 0..360 для поясняющей строки. */
    val trueAzimuthDeg: Int,
    val azimuthDisplay: String,
)

data class RadioHorizonSample(
    val distanceM: Double,
    val point: LatLon,
    val terrainM: Double?,
    val losM: Double,
    val shadow: Boolean,
    val missing: Boolean,
)

data class RadioHorizonPeak(
    val sampleIndex: Int,
    val distanceM: Double,
    val altitudeM: Double,
)

data class RadioHorizonResult(
    val start: LatLon,
    val end: LatLon,
    val distanceM: Double,
    val bearing: RadioHorizonBearing,
    val startAltM: Double?,
    val endAltM: Double?,
    val samples: List<RadioHorizonSample>,
    val peaks: List<RadioHorizonPeak>,
    /** Вершины, пробивающие стартовую линию (только они подписываются на графике REV.3). */
    val startPeaks: List<RadioHorizonPeak> = emptyList(),
    val hasShadow: Boolean,
    val hasMissing: Boolean,
    val samePoint: Boolean = false,
    /** Минимальная высота полёта над точкой старта, при которой луч до прицела выше рельефа. */
    val requiredFlightAboveStartM: Double? = null,
    /** Та же требуемая высота как абсолютная H (над уровнем моря). */
    val requiredAbsoluteAltM: Double? = null,
    /** M: дистанция до предела удержания горизонта на высоте пунктира (первое превышение рельефом). */
    val requiredHorizonDistanceM: Double? = null,
)

data class RadioHorizonScale(val top: Double, val bottom: Double) {
    /** Доля стартовой линии снизу (по построению — 25%). */
    fun startFraction(startAltM: Double): Double =
        if (top > bottom) (startAltM - bottom) / (top - bottom) else 0.25
}

object RadioHorizonMath {
    const val EARTH_RADIUS_M = 6_371_000.0
    const val K_FACTOR = 4.0 / 3.0
    const val SAMPLE_COUNT = 180
    private val rumbNames = listOf("С", "СВ", "В", "ЮВ", "Ю", "ЮЗ", "З", "СЗ")

    fun normalizeDegrees(deg: Double): Double = ((deg % 360.0) + 360.0) % 360.0

    fun bearingDeg(start: LatLon, end: LatLon): Double {
        val lat1 = Math.toRadians(start.lat)
        val lat2 = Math.toRadians(end.lat)
        val dLon = Math.toRadians(end.lon - start.lon)
        val y = sin(dLon) * cos(lat2)
        val x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLon)
        return normalizeDegrees(Math.toDegrees(atan2(y, x)))
    }

    fun destination(start: LatLon, bearingDeg: Double, distanceM: Double): LatLon {
        val radius = EARTH_RADIUS_M
        val delta = distanceM / radius
        val theta = Math.toRadians(bearingDeg)
        val phi1 = Math.toRadians(start.lat)
        val lambda1 = Math.toRadians(start.lon)
        val phi2 = asin(sin(phi1) * cos(delta) + cos(phi1) * sin(delta) * cos(theta))
        val lambda2 = lambda1 + atan2(
            sin(theta) * sin(delta) * cos(phi1),
            cos(delta) - sin(phi1) * sin(phi2),
        )
        val lat = Math.toDegrees(phi2).coerceIn(-90.0, 90.0)
        var lon = Math.toDegrees(lambda2)
        while (lon > 180.0) lon -= 360.0
        while (lon < -180.0) lon += 360.0
        return LatLon(lat, lon)
    }

    fun distanceMeters(start: LatLon, end: LatLon): Double = haversineKm(start, end) * 1000.0

    /** Просадка линии визирования относительно прямой на расстоянии x от старта (эффективный радиус kR). */
    fun earthSagMeters(x: Double, distanceM: Double, k: Double = K_FACTOR): Double {
        if (distanceM <= 0.0) return 0.0
        return x * (distanceM - x) / (2.0 * k * EARTH_RADIUS_M)
    }

    fun losHeightMeters(
        startAltM: Double,
        endAltM: Double,
        x: Double,
        distanceM: Double,
        k: Double = K_FACTOR,
    ): Double {
        if (distanceM <= 0.0) return startAltM
        val frac = (x / distanceM).coerceIn(0.0, 1.0)
        return startAltM + (endAltM - startAltM) * frac - earthSagMeters(x, distanceM, k)
    }

    /** Билинейная интерполяция значения по 4 углам ячейки. */
    fun bilinear(a: Double, b: Double, c: Double, d: Double, fx: Double, fy: Double): Double {
        val top = a + (b - a) * fx
        val bottom = c + (d - c) * fx
        return top + (bottom - top) * fy
    }

    fun formatBearing(azimuthDeg: Double): RadioHorizonBearing {
        val az = normalizeDegrees(azimuthDeg)
        val idx = (((az + 22.5) / 45.0).toInt()) % 8
        val rumb = rumbNames[idx]
        val quadrant = when {
            az <= 90.0 -> az
            az <= 180.0 -> 180.0 - az
            az <= 270.0 -> az - 180.0
            else -> 360.0 - az
        }
        val q = quadrant.roundToInt().coerceIn(0, 90)
        val trueAz = az.roundToInt().coerceIn(0, 359)
        return RadioHorizonBearing(
            azimuthDeg = az,
            rumb = rumb,
            quadrantAngleDeg = q,
            display = "$rumb $q°",
            trueAzimuthDeg = trueAz,
            azimuthDisplay = "азимут $trueAz°",
        )
    }

    fun formatDistance(m: Double): String = if (m >= 1000.0) {
        String.format(java.util.Locale.US, "%.1f км", m / 1000.0).replace('.', ',')
    } else {
        "${m.roundToInt()} м"
    }

    fun formatAltitude(m: Double): String = "${m.roundToInt()} м"

    /**
     * Строит профиль от точки стояния (GPS-фикс) к прицелу. Высота старта — из DEM-кэша;
     * отсутствующие точки честно помечаются (missing), линия визирования считается с k=4/3.
     */
    fun buildProfile(
        start: LatLon,
        end: LatLon,
        sampler: (LatLon) -> Double?,
        sampleCount: Int = SAMPLE_COUNT,
        k: Double = K_FACTOR,
    ): RadioHorizonResult {
        val distance = distanceMeters(start, end)
        val bearing = formatBearing(bearingDeg(start, end))
        val count = sampleCount.coerceIn(2, 400)
        if (distance < 1.0) {
            return RadioHorizonResult(
                start = start, end = end, distanceM = distance, bearing = bearing,
                startAltM = null, endAltM = null, samples = emptyList(), peaks = emptyList(),
                hasShadow = false, hasMissing = true, samePoint = true,
            )
        }
        val startAlt = sampler(start)
        if (startAlt == null) {
            return RadioHorizonResult(
                start = start, end = end, distanceM = distance, bearing = bearing,
                startAltM = null, endAltM = null, samples = emptyList(), peaks = emptyList(),
                hasShadow = false, hasMissing = true,
            )
        }
        val points = ArrayList<LatLon>(count)
        val terrain = ArrayList<Double?>(count)
        for (i in 0 until count) {
            val d = distance * i / (count - 1)
            val p = when (i) {
                0 -> start
                count - 1 -> end
                else -> destination(start, bearing.azimuthDeg, d)
            }
            points += p
            terrain += if (i == 0) startAlt else sampler(p)
        }
        val endAlt = terrain.lastOrNull() ?: startAlt
        val distances = DoubleArray(count) { distance * it / (count - 1) }
        val los = DoubleArray(count) { losHeightMeters(startAlt, endAlt, distances[it], distance, k) }
        val samples = ArrayList<RadioHorizonSample>(count)
        for (i in 0 until count) {
            val t = terrain[i]
            samples += RadioHorizonSample(
                distanceM = distances[i],
                point = points[i],
                terrainM = t,
                losM = los[i],
                shadow = t != null && t > los[i] + 0.001,
                missing = t == null,
            )
        }
        val peaks = mutableListOf<RadioHorizonPeak>()
        for (i in 1 until count - 1) {
            val h = terrain[i] ?: continue
            val prev = terrain[i - 1]
            val next = terrain[i + 1]
            val localMax = (prev == null || h > prev) && (next == null || h > next)
            if (localMax && h > los[i] + 0.001) {
                peaks += RadioHorizonPeak(sampleIndex = i, distanceM = distances[i], altitudeM = h)
            }
        }
        val topPeaks = peaks.sortedByDescending { it.altitudeM }.take(4).sortedBy { it.sampleIndex }
        val startPeaksRaw = mutableListOf<RadioHorizonPeak>()
        for (i in 1 until count - 1) {
            val h = terrain[i] ?: continue
            val prev = terrain[i - 1]
            val next = terrain[i + 1]
            val localMax = (prev == null || h > prev) && (next == null || h > next)
            if (localMax && h > startAlt + 0.001) {
                startPeaksRaw += RadioHorizonPeak(sampleIndex = i, distanceM = distances[i], altitudeM = h)
            }
        }
        val startPeaks = startPeaksRaw.sortedByDescending { it.altitudeM }.take(6).sortedBy { it.sampleIndex }
        val rawRequired = requiredStartAltitudeMeters(samples, endAlt, k)
        val requiredAbove = rawRequired?.let { (it - startAlt).coerceAtLeast(0.0) }
        val requiredAbsolute = requiredAbove?.let { startAlt + it }
        val requiredHorizon = requiredAbsolute?.let { hReq ->
            var crossing: Double? = null
            for (i in 1 until samples.size) {
                val tCur = samples[i].terrainM ?: continue
                if (tCur > hReq + 0.001) {
                    val tPrev = samples[i - 1].terrainM
                    val xPrev = samples[i - 1].distanceM
                    val xCur = samples[i].distanceM
                    crossing = if (tPrev != null && tCur > tPrev) {
                        val frac = ((hReq - tPrev) / (tCur - tPrev)).coerceIn(0.0, 1.0)
                        xPrev + (xCur - xPrev) * frac
                    } else xCur
                    break
                }
            }
            crossing ?: distance
        }
        return RadioHorizonResult(
            start = start,
            end = end,
            distanceM = distance,
            bearing = bearing,
            startAltM = startAlt,
            endAltM = endAlt,
            samples = samples,
            peaks = topPeaks,
            startPeaks = startPeaks,
            hasShadow = samples.any { it.shadow },
            hasMissing = samples.any { it.missing },
            requiredFlightAboveStartM = requiredAbove,
            requiredAbsoluteAltM = requiredAbsolute,
            requiredHorizonDistanceM = requiredHorizon,
        )
    }

    /** Наклон/линейность профиля по двум высотам для тестовых векторов. */
    fun linearTerrainHeight(startAltM: Double, endAltM: Double, x: Double, distanceM: Double): Double {
        if (distanceM <= 0.0) return startAltM
        return startAltM + (endAltM - startAltM) * (x / distanceM)
    }

    /** Аннотация пунктира «+N м → M км» (ДОП-4/7): высотная часть и дальностная часть разделены по цвету. */
    fun formatRequiredPairParts(profile: RadioHorizonResult): Pair<String, String>? {
        if (profile.hasMissing) return null
        val n = profile.requiredFlightAboveStartM ?: return null
        val m = profile.requiredHorizonDistanceM ?: return null
        return "+${n.roundToInt()} м" to " → ${formatDistance(m)}"
    }

    /** Полная строка связки для тестов/совместимости. */
    fun formatRequiredPair(profile: RadioHorizonResult): String? =
        formatRequiredPairParts(profile)?.let { it.first + it.second }

    /** ДОП-6: единый блок у конца оси L — «M · румб градусы». */
    fun formatEndBlock(profile: RadioHorizonResult): String =
        "${formatDistance(profile.distanceM)} · ${profile.bearing.display}"

    /** Округление верхней границы вверх до круглого деления (м). */
    fun niceCeil(value: Double): Double {
        if (!value.isFinite()) return 0.0
        val a = abs(value)
        if (a == 0.0) return 0.0
        val step = when {
            a < 50.0 -> 5.0
            a < 100.0 -> 10.0
            a < 500.0 -> 25.0
            a < 2000.0 -> 100.0
            a < 5000.0 -> 250.0
            a < 10000.0 -> 500.0
            else -> 1000.0
        }
        return kotlin.math.ceil(value / step) * step
    }

    /**
     * Масштаб «для глаза» (ДОП-3): верх = max(пунктир, максимальная пробивающая вершина, старт) × 1,15
     * с округлением вверх до круглого деления; низ = старт − 25% высоты панели (старт на 25% снизу).
     * Шкала линейная и единая на всю трассу.
     */
    fun verticalScale(profile: RadioHorizonResult): RadioHorizonScale? {
        val start = profile.startAltM ?: return null
        val peak = maxOf(
            start,
            profile.startPeaks.maxOfOrNull { it.altitudeM } ?: Double.NEGATIVE_INFINITY,
            profile.requiredAbsoluteAltM ?: Double.NEGATIVE_INFINITY,
        )
        val rawTop = maxOf(peak * 1.15, peak + 10.0)
        val top = niceCeil(rawTop)
        val bottom = start - (top - start) / 3.0
        return RadioHorizonScale(top = top, bottom = bottom)
    }

    /**
     * Минимальная абсолютная высота дрона в точке стояния, при которой прямая
     * «дрон → прицел» (с кривизной/рефракцией k) всюду выше рельефа.
     * Поиск бисекцией по N выборкам профиля.
     */
    fun requiredStartAltitudeMeters(
        samples: List<RadioHorizonSample>,
        endAltM: Double,
        k: Double = K_FACTOR,
    ): Double? {
        val terrain = samples.filter { it.terrainM != null }
        if (terrain.isEmpty()) return null
        val distance = samples.last().distanceM
        if (distance <= 0.0) return null
        fun visible(droneAlt: Double): Boolean = terrain.all { s ->
            val los = losHeightMeters(droneAlt, endAltM, s.distanceM, distance, k)
            los >= (s.terrainM ?: Double.NEGATIVE_INFINITY) - 0.001
        }
        var lo = -10_000.0
        if (visible(lo)) return lo
        var hi = (terrain.maxOf { it.terrainM ?: 0.0 }).coerceAtLeast(endAltM) + 100.0
        var guard = 0
        while (!visible(hi) && guard < 80) {
            hi += 1000.0 * (guard + 1)
            guard++
        }
        if (!visible(hi)) return null
        repeat(70) {
            val mid = (lo + hi) / 2.0
            if (visible(mid)) hi = mid else lo = mid
        }
        return hi
    }
}
