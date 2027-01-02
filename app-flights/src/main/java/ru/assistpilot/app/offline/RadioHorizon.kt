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
    /** ДОП-8/14/17: подложка графика — тон палитры чипов, alpha 64/255 ≈ 25,1%. */
    const val PANEL_BACKING = 0x40A7BCD1L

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

/** ДОП-12: точка кривой требуемой высоты h_треб(d) — набор от старта и абсолютная H. */
data class RadioHorizonCurvePoint(
    val distanceM: Double,
    val aboveStartM: Double,
    val absoluteAltM: Double,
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
    /** ДОП-16: работающие вершины — исправленная высота строго выше предыдущего потолка. */
    val significantPeaks: List<RadioHorizonPeak> = emptyList(),
    /** ДОП-20: первая вершина, в которую врезается луч из точки взлёта; null — открыто. */
    val blockingPeak: RadioHorizonPeak? = null,
    val hasShadow: Boolean,
    val hasMissing: Boolean,
    val samePoint: Boolean = false,
    /** ДОП-12: кривая h_треб(d) по всей трассе; h_треб(0)=0, не убывает. */
    val requiredCurve: List<RadioHorizonCurvePoint> = emptyList(),
    /** ДОП-12: N — значение кривой в конце трассы (у прицела), набор от старта. */
    val requiredFlightAboveStartM: Double? = null,
    /** Абсолютная H кривой в конце трассы. */
    val requiredAbsoluteAltM: Double? = null,
    /** ДОП-12: M — дистанция до прицела, в конце кривой (равна удалению прицела). */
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

    /** ДОП-12: зелёная цифра набора высоты от старта. */
    fun formatClimb(m: Double): String = "+${m.roundToInt()} м"

    /** ДОП-23: красная траектория — старт → значимые пики → продолжение по наклону. */
    fun redTrajectory(profile: RadioHorizonResult): List<RadioHorizonCurvePoint> {
        val start = profile.startAltM ?: return emptyList()
        val sig = profile.significantPeaks
        if (sig.isEmpty()) return listOf(RadioHorizonCurvePoint(0.0, start, start))
        val points = ArrayList<RadioHorizonCurvePoint>()
        points += RadioHorizonCurvePoint(0.0, start, start)
        var prevAlt = start
        for (p in sig.sortedBy { it.distanceM }) {
            val alt = maxOf(prevAlt, p.altitudeM)
            points += RadioHorizonCurvePoint(p.distanceM, alt, alt)
            prevAlt = alt
        }
        val last = points.last()
        val before = points.getOrNull(points.size - 2) ?: points[0]
        if (profile.distanceM > last.distanceM) {
            val slope = if (last.distanceM > before.distanceM) {
                (last.absoluteAltM - before.absoluteAltM) / (last.distanceM - before.distanceM)
            } else 0.0
            val alt = maxOf(last.absoluteAltM, last.absoluteAltM + slope * (profile.distanceM - last.distanceM))
            points += RadioHorizonCurvePoint(profile.distanceM, alt, alt)
        }
        return points
    }

    /** ДОП-23: зелёная = красная + 20 м; без значимых вершин — горизонталь старт+20. */
    fun greenTrajectory(profile: RadioHorizonResult): List<RadioHorizonCurvePoint> {
        val start = profile.startAltM ?: return emptyList()
        val red = redTrajectory(profile)
        if (profile.significantPeaks.isEmpty()) {
            val alt = start + 20.0
            return listOf(
                RadioHorizonCurvePoint(0.0, alt, alt),
                RadioHorizonCurvePoint(profile.distanceM, alt, alt),
            )
        }
        return red.map { it.copy(aboveStartM = it.absoluteAltM + 20.0 - start, absoluteAltM = it.absoluteAltM + 20.0) }
    }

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
        val allPeaksRaw = mutableListOf<RadioHorizonPeak>()
        for (i in 1 until count - 1) {
            val h = terrain[i] ?: continue
            val prev = terrain[i - 1]
            val next = terrain[i + 1]
            val localMax = (prev == null || h > prev) && (next == null || h > next)
            if (localMax) {
                val peak = RadioHorizonPeak(sampleIndex = i, distanceM = distances[i], altitudeM = h)
                allPeaksRaw += peak
                if (h > startAlt + 0.001) startPeaksRaw += peak
            }
        }
        val startPeaks = startPeaksRaw.sortedByDescending { it.altitudeM }.take(6).sortedBy { it.sampleIndex }
        // ДОП-16: работающая вершина — исправленная высота DEM(x)+sag(x, M) строго выше
        // потолка всех предыдущих вершин; потолок стартует от высоты старта (h_треб(0)=0).
        var ceiling = startAlt!!
        val significantPeaks = mutableListOf<RadioHorizonPeak>()
        for (peak in allPeaksRaw.sortedBy { it.sampleIndex }) {
            val corrected = peak.altitudeM + earthSagMeters(peak.distanceM, distance, k)
            if (corrected > ceiling + 0.001) {
                significantPeaks += peak
                ceiling = corrected
            }
        }
        // ДОП-17/18: h_треб(d) — полная бисекция луча из старта к ТЕКУЩЕМУ прицелу
        // (endAlt, M=distance) по накопленному отрезку [0, d]. При d=M получается N.
        val requiredCurve = ArrayList<RadioHorizonCurvePoint>(count)
        val baseAlt = startAlt!!
        var previousAbove = 0.0
        for (i in 0 until count) {
            val d = distances[i]
            val above = if (d <= 0.0) 0.0 else {
                fun visiblePrefix(startAltAbs: Double): Boolean {
                    for (j in 0..i) {
                        val t = terrain[j] ?: continue
                        val los = losHeightMeters(startAltAbs, endAlt, distances[j], distance, k)
                        if (los < t - 0.001) return false
                    }
                    return true
                }
                var lo = baseAlt
                var hi = maxOf(terrain.take(i + 1).maxOfOrNull { it ?: 0.0 } ?: 0.0, endAlt) + 100.0
                var guard = 0
                while (!visiblePrefix(hi) && guard < 80) {
                    hi += 1000.0 * (guard + 1)
                    guard++
                }
                repeat(60) {
                    val mid = (lo + hi) / 2.0
                    if (visiblePrefix(mid)) hi = mid else lo = mid
                }
                (hi - baseAlt).coerceAtLeast(0.0)
            }
            val monotone = maxOf(above, previousAbove)
            previousAbove = monotone
            requiredCurve += RadioHorizonCurvePoint(
                distanceM = d,
                aboveStartM = monotone,
                absoluteAltM = baseAlt + monotone,
            )
        }
        val rawRequired = requiredStartAltitudeMeters(samples, endAlt, k)
        val requiredAbove = rawRequired?.let { (it - startAlt).coerceAtLeast(0.0) }
        val requiredAbsolute = requiredAbove?.let { startAlt + it }
        // M — прицел/конец кривой; при полном профиле он совпадает с чипом «УДАЛЕНИЕ».
        val requiredHorizon = if (requiredAbove != null) distance else null
        // ДОП-21: обычное состояние всегда, если расчёт дал N. Закрытое состояние —
        // только при отсутствии решения (несходимость/дефект данных); тогда зелёный
        // участок обрывается на ближайшей вершине выше старта.
        val blockingPeak = if (requiredAbove == null) {
            allPeaksRaw.sortedBy { it.sampleIndex }.firstOrNull { it.altitudeM > startAlt + 0.001 }
                ?: samples.indexOfFirst { (it.terrainM ?: Double.NEGATIVE_INFINITY) > startAlt + 0.001 }
                    .takeIf { it >= 0 }?.let { idx ->
                        RadioHorizonPeak(
                            sampleIndex = idx,
                            distanceM = samples[idx].distanceM,
                            altitudeM = samples[idx].terrainM ?: startAlt,
                        )
                    }
        } else {
            null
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
            significantPeaks = significantPeaks,
            blockingPeak = blockingPeak,
            hasShadow = samples.any { it.shadow },
            hasMissing = samples.any { it.missing },
            requiredCurve = requiredCurve,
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
        return formatClimb(n) to " → ${formatDistance(m)}"
    }

    /** Полная строка связки для тестов/совместимости. */
    fun formatRequiredPair(profile: RadioHorizonResult): String? =
        formatRequiredPairParts(profile)?.let { it.first + it.second }

    /** ДОП-6/10: единый блок у конца оси L — «M · румб N° · азимут A°». */
    fun formatEndBlock(profile: RadioHorizonResult): String =
        "${formatDistance(profile.distanceM)} · ${profile.bearing.display} · ${profile.bearing.azimuthDisplay}"

    /**
     * ДОП-9: точка привязки старта в момент включения РГ.
     * С GPS — только GPS-фикс (до фикса null); без GPS — текущий прицел.
     */
    fun bindingPointForHorizonOpen(gpsEnabled: Boolean, gpsFix: LatLon?, crosshair: LatLon): LatLon? =
        if (gpsEnabled) gpsFix else crosshair

    /** ДОП-13: жизненный цикл — РГ включён → точка есть (по п.2), РГ выключен → точки нет. */
    fun startPointWhileHorizonOpen(
        open: Boolean,
        gpsEnabled: Boolean,
        gpsFix: LatLon?,
        crosshair: LatLon,
    ): LatLon? = if (!open) null else bindingPointForHorizonOpen(gpsEnabled, gpsFix, crosshair)

    /** Округление верхней границы вверх до круглого деления (м). */
    fun niceCeil(value: Double): Double {
        if (!value.isFinite()) return 0.0
        val a = abs(value)
        if (a == 0.0) return 0.0
        val step = when {
            a < 100.0 -> 10.0
            a < 200.0 -> 50.0
            a < 500.0 -> 100.0
            a < 1000.0 -> 200.0
            a < 2000.0 -> 500.0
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
            profile.requiredCurve.maxOfOrNull { it.absoluteAltM } ?: Double.NEGATIVE_INFINITY,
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
