package ru.assistpilot.app.geo

import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Географическая точка WGS-84 (десятичные градусы). */
data class LatLon(val lat: Double, val lon: Double) {
    init {
        require(lat in -90.0..90.0) { "Широта вне диапазона: $lat" }
        require(lon in -180.0..180.0) { "Долгота вне диапазона: $lon" }
    }

    /** WGS-84, 6 знаков после запятой (ТЗ-1 §6). */
    fun formatWgs84(): String = String.format(Locale.US, "%.6f, %.6f", lat, lon)
}

/** Зональная СК-42 (Гаусс-Крюгер, эллипсоид Красовского, зона 6°). */
data class Sk42Point(val zone: Int, val xMeters: Double, val yMeters: Double)

object Sk42Converter {
    // WGS-84
    private const val A_WGS84 = 6_378_137.0
    private const val F_WGS84 = 1.0 / 298.257223563
    // СК-42 / Красовский
    private const val A_KRASOVSKY = 6_378_245.0
    private const val F_KRASOVSKY = 1.0 / 298.3
    // ГОСТ 51794-2001 (СК-42 → WGS-84), метры; обратный переход — со знаком минус.
    private const val DX = 23.92
    private const val DY = -141.27
    private const val DZ = -80.9

    /** Номер шестиградусной зоны по долготе (зона 1: 0°–6°, центральный меридиан 3°). */
    fun zoneForLon(lon: Double): Int {
        // Зональная СК-42: зона = долгота/6 + 1 (Москва 37.6° → зона 7, центральный меридиан 39°).
        val z = floor(lon / 6.0).toInt() + 1
        return z.coerceIn(1, 60)
    }

    fun centralMeridianDeg(zone: Int): Double = zone * 6.0 - 3.0

    /** WGS-84 (геодезические) → зональная СК-42 (X — север, Y — восток с номером зоны). */
    fun toSk42(point: LatLon): Sk42Point {
        val (b, l) = wgs84ToSk42Geodetic(point.lat, point.lon)
        val zone = zoneForLon(point.lon)
        val lon0 = centralMeridianDeg(zone)
        val (x, y) = gaussKrugerForward(b, l, lon0)
        return Sk42Point(zone = zone, xMeters = x, yMeters = zone * 1_000_000.0 + 500_000.0 + y)
    }

    fun formatSk42(point: LatLon): String {
        val p = toSk42(point)
        return String.format(
            Locale.US,
            "зона %d · X %.1f м · Y %.1f м",
            p.zone,
            p.xMeters,
            p.yMeters,
        )
    }

    private fun wgs84ToSk42Geodetic(latDeg: Double, lonDeg: Double): Pair<Double, Double> {
        val e2W = F_WGS84 * (2.0 - F_WGS84)
        val lat = Math.toRadians(latDeg)
        val lon = Math.toRadians(lonDeg)
        val n = A_WGS84 / sqrt(1.0 - e2W * sin(lat) * sin(lat))
        val xW = n * cos(lat) * cos(lon)
        val yW = n * cos(lat) * sin(lon)
        val zW = n * (1.0 - e2W) * sin(lat)
        // Обратный переход к СК-42 (параметры ГОСТ в ТЗ заданы для СК-42 → WGS-84).
        val xK = xW - DX
        val yK = yW - DY
        val zK = zW - DZ
        val e2K = F_KRASOVSKY * (2.0 - F_KRASOVSKY)
        val p = sqrt(xK * xK + yK * yK)
        var b = atan2(zK, p * (1.0 - e2K))
        repeat(12) {
            val nK = A_KRASOVSKY / sqrt(1.0 - e2K * sin(b) * sin(b))
            val h = p / cos(b) - nK
            b = atan2(zK, p * (1.0 - e2K * nK / (nK + h)))
        }
        val l = atan2(yK, xK)
        return Math.toDegrees(b) to Math.toDegrees(l)
    }

    /** Прямая проекция Гаусса-Крюгера: возвращает (X север, Y восток) в метрах. */
    private fun gaussKrugerForward(latDeg: Double, lonDeg: Double, lon0Deg: Double): Pair<Double, Double> {
        val e2 = F_KRASOVSKY * (2.0 - F_KRASOVSKY)
        val ep2 = e2 / (1.0 - e2)
        val b = Math.toRadians(latDeg)
        val l = Math.toRadians(lonDeg - lon0Deg)
        val sinB = sin(b)
        val cosB = cos(b)
        val t = sinB / cosB
        val t2 = t * t
        val n = A_KRASOVSKY / sqrt(1.0 - e2 * sinB * sinB)
        val eta2 = ep2 * cosB * cosB
        val e4 = e2 * e2
        val e6 = e4 * e2
        val m = A_KRASOVSKY * (
            (1.0 - e2 / 4.0 - 3.0 * e4 / 64.0 - 5.0 * e6 / 256.0) * b -
                (3.0 * e2 / 8.0 + 3.0 * e4 / 32.0 + 45.0 * e6 / 1024.0) * sin(2.0 * b) +
                (15.0 * e4 / 256.0 + 45.0 * e6 / 1024.0) * sin(4.0 * b) -
                (35.0 * e6 / 3072.0) * sin(6.0 * b)
            )
        val l2 = l * l
        // Гаусс-Крюгер с множителями cosB (l — разность долгот в радианах).
        val lc = l * cosB
        val lc2 = lc * lc
        val lc4 = lc2 * lc2
        val lc6 = lc4 * lc2
        val x = m + n * t * (
            lc2 / 2.0 +
                (5.0 - t2 + 9.0 * eta2 + 4.0 * eta2 * eta2) * lc4 / 24.0 +
                (61.0 - 58.0 * t2 + t2 * t2 + 270.0 * eta2 - 330.0 * eta2 * t2) * lc6 / 720.0
            )
        val y = n * cosB * l * (
            1.0 +
                (1.0 - t2 + eta2) * lc2 / 6.0 +
                (5.0 - 18.0 * t2 + t2 * t2 + 14.0 * eta2 - 58.0 * eta2 * t2) * lc4 / 120.0
            )
        return x to y
    }
}

/** Большой круг по сфере; для радиуса участка и оценок. */
fun haversineKm(a: LatLon, b: LatLon): Double {
    val r = 6371.0088
    val dLat = Math.toRadians(b.lat - a.lat)
    val dLon = Math.toRadians(b.lon - a.lon)
    val lat1 = Math.toRadians(a.lat)
    val lat2 = Math.toRadians(b.lat)
    val h = sin(dLat / 2).pow(2) + cos(lat1) * cos(lat2) * sin(dLon / 2).pow(2)
    return 2 * r * Math.asin(sqrt(h))
}

data class GeoBounds(val south: Double, val west: Double, val north: Double, val east: Double) {
    fun contains(p: LatLon): Boolean =
        p.lat in south..north && (if (west <= east) p.lon in west..east else (p.lon >= west || p.lon <= east))

    /** Квадрат вокруг точки по радиусу в км (достаточно для участка ≤ 30 км). */
    companion object {
        fun around(center: LatLon, radiusKm: Double): GeoBounds {
            val dLat = radiusKm / 111.32
            val cosLat = cos(Math.toRadians(center.lat)).coerceAtLeast(0.01)
            val dLon = radiusKm / (111.32 * cosLat)
            return GeoBounds(
                south = (center.lat - dLat).coerceIn(-85.0, 85.0),
                west = (center.lon - dLon).coerceIn(-180.0, 180.0),
                north = (center.lat + dLat).coerceIn(-85.0, 85.0),
                east = (center.lon + dLon).coerceIn(-180.0, 180.0),
            )
        }
    }
}

/** Проверка порядка lon/lat и конечности координат (валидация входящих данных, ТЗ-1 §6). */
fun isValidLonLat(lon: Double, lat: Double): Boolean =
    lon.isFinite() && lat.isFinite() && abs(lon) <= 180.0 && abs(lat) <= 90.0
