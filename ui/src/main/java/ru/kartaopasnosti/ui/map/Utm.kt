package ru.kartaopasnosti.ui.map

import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** WGS84 → UTM (северное полушарие для РФ), локальный стандартный алгоритм. */
data class UtmCoordinate(
    val zone: Int,
    val hemisphere: String,
    val easting: Double,
    val northing: Double,
) {
    fun text(): String = "UTM $zone$hemisphere · E ${Math.round(easting)} · N ${Math.round(northing)}"
}

fun wgs84ToUtm(lat: Double, lon: Double): UtmCoordinate {
    val a = 6378137.0
    val f = 1.0 / 298.257223563
    val e2 = f * (2.0 - f)
    val k0 = 0.9996
    val zone = (floor((lon + 180.0) / 6.0).toInt() + 1).coerceIn(1, 60)
    val lon0 = Math.toRadians(((zone - 1) * 6 - 180 + 3).toDouble())
    val phi = Math.toRadians(lat)
    val lam = Math.toRadians(lon)
    val sinPhi = sin(phi)
    val cosPhi = cos(phi)
    val tanPhi = tan(phi)
    val n = a / sqrt(1.0 - e2 * sinPhi * sinPhi)
    val t = tanPhi * tanPhi
    val c = e2 / (1.0 - e2) * cosPhi * cosPhi
    val aTerm = cosPhi * (lam - lon0)
    val e4 = e2 * e2
    val e6 = e4 * e2
    val m = a * (
        (1.0 - e2 / 4.0 - 3.0 * e4 / 64.0 - 5.0 * e6 / 256.0) * phi -
            (3.0 * e2 / 8.0 + 3.0 * e4 / 32.0 + 45.0 * e6 / 1024.0) * sin(2.0 * phi) +
            (15.0 * e4 / 256.0 + 45.0 * e6 / 1024.0) * sin(4.0 * phi) -
            (35.0 * e6 / 3072.0) * sin(6.0 * phi)
        )
    val easting = 500000.0 + k0 * n * (
        aTerm + (1.0 - t + c) * aTerm.pow(3) / 6.0 +
            (5.0 - 18.0 * t + t * t + 72.0 * c - 58.0 * e2) * aTerm.pow(5) / 120.0
        )
    val northing = k0 * (
        m + n * tanPhi * (
            aTerm * aTerm / 2.0 +
                (5.0 - t + 9.0 * c + 4.0 * c * c) * aTerm.pow(4) / 24.0 +
                (61.0 - 58.0 * t + t * t + 600.0 * c - 330.0 * e2) * aTerm.pow(6) / 720.0
            )
        )
    return UtmCoordinate(
        zone = zone,
        hemisphere = if (lat >= 0.0) "N" else "S",
        easting = easting,
        northing = northing + if (lat < 0.0) 10_000_000.0 else 0.0,
    )
}
