package ru.assistpilot.app.layers

import kotlinx.serialization.Serializable

@Serializable
data class LayerBounds(
    val south: Double,
    val west: Double,
    val north: Double,
    val east: Double,
) {
    fun contains(lat: Double, lon: Double): Boolean =
        lat in south..north && (if (west <= east) lon in west..east else (lon >= west || lon <= east))
}

@Serializable
data class ImportedLayer(
    val id: String,
    val name: String,
    /** base — база, heights — высоты (DEM), zones — зоны/объекты. */
    val type: String,
    /** mbtiles_vector, mbtiles_raster, geotiff, hgt, geojson. */
    val format: String,
    val path: String,
    val sizeBytes: Long,
    val addedAt: Long,
    val visible: Boolean = true,
    val bounds: LayerBounds? = null,
    val minZoom: Int? = null,
    val maxZoom: Int? = null,
    val raster: Boolean = false,
    val message: String = "",
    /** Для слоёв зон: тип (forbidden/restricted/allowed), дата актуальности и источник. */
    val zoneCategory: String = ZoneCategory.RESTRICTED,
    val actualDate: String = "",
    val source: String = "",
)

object LayerType {
    const val BASE = "base"
    const val HEIGHTS = "heights"
    const val ZONES = "zones"

    fun label(type: String): String = when (type) {
        BASE -> "база"
        HEIGHTS -> "высоты"
        ZONES -> "зоны"
        else -> type
    }

    fun order(type: String): Int = when (type) {
        BASE -> 0
        HEIGHTS -> 1
        ZONES -> 2
        else -> 3
    }
}

object LayerFormat {
    const val MBTILES = "mbtiles"
    const val GEOTIFF = "geotiff"
    const val HGT = "hgt"
    const val GEOJSON = "geojson"
    const val KML = "kml"

    fun label(format: String): String = when (format) {
        "mbtiles_vector" -> "MBTiles (вектор)"
        "mbtiles_raster" -> "MBTiles (растр)"
        "geotiff" -> "GeoTIFF/COG"
        "hgt" -> "HGT/zip (DEM)"
        "dem_cache" -> "DEM из кэша (Terrarium)"
        "geojson" -> "GeoJSON (зоны)"
        "kml" -> "KML (зоны)"
        else -> format
    }

    /** Формат по расширению файла; null — формат не поддерживается первой очередью. */
    fun detect(fileName: String): String? {
        val lower = fileName.lowercase()
        return when {
            lower.endsWith(".mbtiles") -> MBTILES
            lower.endsWith(".tif") || lower.endsWith(".tiff") -> GEOTIFF
            lower.endsWith(".hgt") -> HGT
            lower.endsWith(".zip") -> "hgt_zip"
            lower.endsWith(".geojson") || lower.endsWith(".json") -> GEOJSON
            lower.endsWith(".kml") -> KML
            else -> null
        }
    }
}

/** Наслоение строго база → высоты → зоны (ТЗ-1 §7). */
fun orderedLayers(layers: List<ImportedLayer>): List<ImportedLayer> =
    layers.sortedWith(compareBy<ImportedLayer> { LayerType.order(it.type) }.thenBy { it.addedAt })

data class ValidationResult(
    val ok: Boolean,
    val error: String? = null,
    val info: String = "",
    val type: String? = null,
    val format: String? = null,
    val bounds: LayerBounds? = null,
    val minZoom: Int? = null,
    val maxZoom: Int? = null,
    val raster: Boolean = false,
    val featureCount: Int = 0,
) {
    companion object {
        fun fail(message: String) = ValidationResult(ok = false, error = message)
    }
}
