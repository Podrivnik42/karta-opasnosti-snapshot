package ru.assistpilot.app.layers

/** Чистая валидация метаданных MBTiles (без Android SQLite) — тестируется на JVM. */
object MbTilesValidator {
    private val rasterFormats = setOf("png", "jpg", "jpeg", "webp")
    private val vectorFormats = setOf("pbf", "mvt")

    fun validateMetadata(metadata: Map<String, String>, tileCount: Long): ValidationResult {
        val format = metadata["format"]?.trim()?.lowercase()
            ?: return ValidationResult.fail("MBTiles: в metadata нет format")
        val name = metadata["name"]?.trim().orEmpty()
        if (name.isEmpty()) return ValidationResult.fail("MBTiles: в metadata нет name")
        val isVector = format in vectorFormats
        val isRaster = format in rasterFormats
        if (!isVector && !isRaster) {
            return ValidationResult.fail("MBTiles: формат '$format' не поддерживается (ожидается pbf/png/jpg/webp)")
        }
        if (tileCount <= 0) return ValidationResult.fail("MBTiles: нет тайлов")
        val bounds = metadata["bounds"]?.let { parseBounds(it) }
            ?: return ValidationResult.fail("MBTiles: поле bounds отсутствует или некорректно")
        val minZoom = metadata["minzoom"]?.toIntOrNull()
        val maxZoom = metadata["maxzoom"]?.toIntOrNull()
        if (minZoom != null && maxZoom != null && (minZoom > maxZoom || minZoom < 0 || maxZoom > 24)) {
            return ValidationResult.fail("MBTiles: некорректный диапазон зумов $minZoom–$maxZoom")
        }
        return ValidationResult(
            ok = true,
            type = LayerType.BASE,
            format = if (isVector) "mbtiles_vector" else "mbtiles_raster",
            bounds = bounds,
            minZoom = minZoom,
            maxZoom = maxZoom,
            raster = isRaster,
            info = "MBTiles: $name, ${if (isVector) "вектор" else "растр"} $format, тайлов $tileCount",
            featureCount = tileCount.toInt(),
        )
    }

    /** bounds MBTiles: "minlon,minlat,maxlon,maxlat" (west,south,east,north). */
    fun parseBounds(text: String): LayerBounds? {
        val parts = text.split(',').map { it.trim().toDoubleOrNull() ?: return null }
        if (parts.size != 4) return null
        val (west, south, east, north) = parts
        if (west !in -180.0..180.0 || east !in -180.0..180.0) return null
        if (south !in -90.0..90.0 || north !in -90.0..90.0) return null
        if (south > north) return null
        return LayerBounds(south = south, west = west, north = north, east = east)
    }
}
