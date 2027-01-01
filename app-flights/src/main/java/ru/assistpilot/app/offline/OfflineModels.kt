package ru.assistpilot.app.offline

import kotlinx.serialization.Serializable
import ru.assistpilot.app.config.OfflineAreaPolicy
import ru.assistpilot.app.geo.GeoBounds
import ru.assistpilot.app.geo.LatLon
import java.util.Locale
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.pow

/** Запись загруженного/загружаемого участка офлайн-карты. */
@Serializable
data class OfflineRegionRecord(
    val id: String,
    val name: String,
    val centerLat: Double,
    val centerLon: Double,
    val radiusKm: Double,
    val minZoom: Int,
    val maxZoom: Int,
    val estimatedBytes: Long = 0L,
    val downloadedBytes: Long = 0L,
    val demBytes: Long = 0L,
    val demTiles: Int = 0,
    val demTilesTotal: Int = 0,
    val status: String = OfflineStatus.PENDING,
    val message: String = "",
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    val demIncluded: Boolean = true,
    val styleUrl: String = OfflinePolicy.STYLE_URL,
) {
    val center: LatLon get() = LatLon(centerLat, centerLon)
    val isReady: Boolean get() = status == OfflineStatus.READY
    val isDownloading: Boolean get() = status == OfflineStatus.DOWNLOADING || status == OfflineStatus.WAITING_WIFI
}

/** DEM-снапшот региона целиком (Terrarium, зум ~11): высоты по всей области региона. */
@Serializable
data class RegionDemRecord(
    val regionCode: String,
    val regionName: String,
    val south: Double,
    val west: Double,
    val north: Double,
    val east: Double,
    val zoom: Int = OfflinePolicy.REGION_DEM_ZOOM,
    val tilesTotal: Int = 0,
    val tilesDone: Int = 0,
    val estimatedBytes: Long = 0L,
    val downloadedBytes: Long = 0L,
    val status: String = OfflineStatus.PENDING,
    val message: String = "",
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
) {
    val bounds: GeoBounds get() = GeoBounds(south = south, west = west, north = north, east = east)
    val isReady: Boolean get() = status == OfflineStatus.READY
    val isDownloading: Boolean get() = status == OfflineStatus.DOWNLOADING || status == OfflineStatus.WAITING_WIFI
    val progress: Float get() = if (tilesTotal > 0) (tilesDone.toFloat() / tilesTotal).coerceIn(0f, 1f) else 0f
}

object OfflineStatus {
    const val PENDING = "pending"
    const val WAITING_WIFI = "waiting_wifi"
    const val DOWNLOADING = "downloading"
    const val READY = "ready"
    const val ERROR = "error"

    fun label(status: String): String = when (status) {
        WAITING_WIFI -> "ОЖИДАЕТ WI-FI"
        DOWNLOADING -> "ЗАГРУЖАЕТСЯ"
        READY -> "ЗАГРУЖЕНО"
        ERROR -> "ОШИБКА"
        else -> "ОЖИДАЕТ"
    }
}

/**
 * Политики офлайн-карт. Численные пределы (радиус, зумы, сеть) — из калибровочного конфига,
 * не из кода (ТЗ-1 §0, §7). Здесь только механика оценки и валидации.
 */
object OfflinePolicy {
    const val STYLE_URL = "https://tiles.openfreemap.org/styles/liberty"
    const val DEM_TILE_URL = "https://s3.amazonaws.com/elevation-tiles-prod/terrarium/{z}/{x}/{y}.png"
    /** Зумы DEM в комплекте первой загрузки региона (внутри диапазона 5–16). */
    val DEM_ZOOM_RANGE = 10..13
    /** DEM региона одним снапшотом: зум 11 (~30 м на широте РФ, качество Copernicus 30 м). */
    const val REGION_DEM_ZOOM = 11
    /** Ориентир веса тайла Terrarium z11 для честной оценки объёма DEM региона. */
    const val REGION_DEM_TILE_BYTES_ESTIMATE = 30_000L
    /** Ориентиры веса тайла (инфраструктурные константы оценки, не методика калькуляции). */
    const val VECTOR_TILE_BYTES = 5_000L
    const val DEM_TILE_BYTES = 40_000L
    private const val EARTH_CIRCUMFERENCE_KM = 40075.016686

    /** Валидация участка: центр + радиус до max + зумы в диапазоне из конфига. */
    fun validateArea(
        center: LatLon,
        radiusKm: Double,
        minZoom: Int,
        maxZoom: Int,
        policy: OfflineAreaPolicy,
    ): List<String> {
        val errors = mutableListOf<String>()
        if (!center.lat.isFinite() || !center.lon.isFinite()) errors += "Некорректный центр участка"
        if (!radiusKm.isFinite() || radiusKm <= 0.0) errors += "Радиус должен быть больше 0 км"
        if (radiusKm > policy.maxRadiusKm) {
            errors += "Радиус ${formatKm(radiusKm)} км превышает предел ${formatKm(policy.maxRadiusKm)} км"
        }
        if (minZoom < policy.zoomMin || maxZoom > policy.zoomMax) {
            errors += "Зумы должны быть в диапазоне ${policy.zoomMin}–${policy.zoomMax}"
        }
        if (minZoom > maxZoom) errors += "Минимальный зум больше максимального"
        return errors
    }

    fun bounds(center: LatLon, radiusKm: Double): GeoBounds = GeoBounds.around(center, radiusKm)

    /** Оценка числа тайлов, покрывающих круг участка на зуме z. */
    fun tileCount(centerLat: Double, radiusKm: Double, zoom: Int): Long {
        val tileWidthKm = EARTH_CIRCUMFERENCE_KM * cos(Math.toRadians(centerLat)).coerceAtLeast(0.01) / 2.0.pow(zoom)
        val tileArea = tileWidthKm * tileWidthKm
        val circleArea = PI * radiusKm * radiusKm
        return ceil(circleArea / tileArea).toLong().coerceAtLeast(1L)
    }

    fun estimateVectorBytes(centerLat: Double, radiusKm: Double, policy: OfflineAreaPolicy): Long {
        var tiles = 0L
        for (z in policy.zoomMin..policy.zoomMax) tiles += tileCount(centerLat, radiusKm, z)
        return tiles * VECTOR_TILE_BYTES
    }

    fun estimateDemBytes(centerLat: Double, radiusKm: Double): Long {
        var tiles = 0L
        for (z in DEM_ZOOM_RANGE) tiles += tileCount(centerLat, radiusKm, z)
        return tiles * DEM_TILE_BYTES
    }

    fun estimateTotalBytes(centerLat: Double, radiusKm: Double, policy: OfflineAreaPolicy): Long =
        estimateVectorBytes(centerLat, radiusKm, policy) + estimateDemBytes(centerLat, radiusKm)

    fun demTileCount(centerLat: Double, radiusKm: Double): Int =
        DEM_ZOOM_RANGE.sumOf { tileCount(centerLat, radiusKm, it).toInt() }

    /** Число тайлов, покрывающих прямоугольник региона (bbox) на зуме z. */
    fun tileCountForBounds(bounds: GeoBounds, zoom: Int): Int {
        val r = tileRange(bounds, zoom)
        return (r[1] - r[0] + 1) * (r[3] - r[2] + 1)
    }

    /** Честная оценка объёма DEM региона до загрузки (ТЗ-1 §7: предупреждение об объёме). */
    fun estimateRegionDemBytes(
        bounds: GeoBounds,
        zoom: Int = REGION_DEM_ZOOM,
        bytesPerTile: Long = REGION_DEM_TILE_BYTES_ESTIMATE,
    ): Long = tileCountForBounds(bounds, zoom).toLong() * bytesPerTile

    /** Скачивание ТОЛЬКО по Wi-Fi, если так задано в калибровочном конфиге. */
    fun canDownload(policy: OfflineAreaPolicy, transport: String?): Boolean {
        if (!policy.wifiOnly) return true
        return transport == "wifi"
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 1024) return "$bytes Б"
        val kb = bytes / 1024.0
        if (kb < 1024) return String.format(Locale.US, "%.0f КБ", kb)
        val mb = kb / 1024.0
        if (mb < 1024) return String.format(Locale.US, "%.1f МБ", mb)
        return String.format(Locale.US, "%.2f ГБ", mb / 1024.0)
    }

    fun formatKm(km: Double): String {
        val s = if (km == km.toLong().toDouble()) km.toLong().toString() else String.format(Locale.US, "%.1f", km)
        return s.replace('.', ',')
    }

    /** Диапазоны тайлов [xMin..xMax] × [yMin..yMax] для bbox на зуме z. */
    fun tileRange(bounds: GeoBounds, zoom: Int): IntArray {
        val n = 1 shl zoom
        val xMin = floorLon(bounds.west, zoom).coerceIn(0, n - 1)
        val xMax = floorLon(bounds.east, zoom).coerceIn(0, n - 1)
        val yMin = floorLat(bounds.north, zoom).coerceIn(0, n - 1)
        val yMax = floorLat(bounds.south, zoom).coerceIn(0, n - 1)
        return intArrayOf(xMin, xMax, yMin, yMax)
    }

    private fun floorLon(lon: Double, z: Int): Int {
        val n = 1 shl z
        return kotlin.math.floor((lon + 180.0) / 360.0 * n).toInt()
    }

    private fun floorLat(lat: Double, z: Int): Int {
        val n = 1 shl z
        val rad = Math.toRadians(lat.coerceIn(-85.0511, 85.0511))
        return kotlin.math.floor((1.0 - kotlin.math.ln(kotlin.math.tan(rad) + 1.0 / cos(rad)) / PI) / 2.0 * n).toInt()
    }
}
