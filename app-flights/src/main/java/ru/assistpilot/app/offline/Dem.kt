package ru.assistpilot.app.offline

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.assistpilot.app.layers.GeoTiffReader
import ru.assistpilot.app.layers.HgtReader
import ru.assistpilot.app.layers.ImportedLayer
import ru.assistpilot.app.layers.LayerFormat
import ru.assistpilot.app.layers.LayerType
import ru.assistpilot.app.layers.MbTilesStore
import ru.assistpilot.app.layers.terrariumElevation
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.tan
import kotlin.math.PI

/** Скачивание DEM-тайлов (Terrarium) для участка: входит в комплект первой загрузки региона ОБЯЗАТЕЛЬНО. */
class DemDownloader(private val context: Context) {
    private val root: File get() = File(context.filesDir, "dem")

    suspend fun downloadRegion(
        centerLat: Double,
        centerLon: Double,
        radiusKm: Double,
        onProgress: (done: Int, total: Int) -> Unit,
    ): DemResult = withContext(Dispatchers.IO) {
        val bounds = OfflinePolicy.bounds(ru.assistpilot.app.geo.LatLon(centerLat, centerLon), radiusKm)
        val tiles = mutableListOf<Triple<Int, Int, Int>>()
        for (z in OfflinePolicy.DEM_ZOOM_RANGE) {
            val r = OfflinePolicy.tileRange(bounds, z)
            for (x in r[0]..r[1]) for (y in r[2]..r[3]) tiles += Triple(z, x, y)
        }
        var done = 0
        var bytes = 0L
        var errors = 0
        for ((z, x, y) in tiles) {
            val target = File(root, "$z/$x/$y.png")
            if (target.exists() && target.length() > 0) {
                bytes += target.length(); done++; onProgress(done, tiles.size); continue
            }
            try {
                val data = httpGet(OfflinePolicy.DEM_TILE_URL.replace("{z}", z.toString()).replace("{x}", x.toString()).replace("{y}", y.toString()))
                if (data != null && data.isNotEmpty()) {
                    target.parentFile?.mkdirs()
                    target.writeBytes(data)
                    bytes += data.size
                } else errors++
            } catch (_: Throwable) {
                errors++
            }
            done++
            onProgress(done, tiles.size)
        }
        DemResult(tiles = tiles.size, bytes = bytes, errors = errors)
    }

    private fun httpGet(url: String): ByteArray? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 20_000
                requestMethod = "GET"
                setRequestProperty("User-Agent", "AssistPilot/0.1.0")
            }
            if (conn.responseCode != 200) return null
            conn.inputStream.use { it.readBytes() }
        } catch (_: Throwable) {
            null
        } finally {
            conn?.disconnect()
        }
    }
}

data class DemResult(val tiles: Int, val bytes: Long, val errors: Int)

/** Реестр DEM: пользовательские слои замещают/дополняют региональный DEM в своей области. */
class DemRegistry(private val context: Context) {
    private val tileCache = object : LinkedHashMap<String, Bitmap>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?): Boolean = size > 12
    }

    fun elevationAt(lat: Double, lon: Double, layers: List<ImportedLayer>): Double? {
        // Пользовательский DEM имеет приоритет (замещает/дополняет региональный).
        for (layer in layers.filter { it.type == LayerType.HEIGHTS && it.visible }.sortedByDescending { it.addedAt }) {
            val value = sampleUserLayer(layer, lat, lon)
            if (value != null) return value
        }
        return sampleRegional(lat, lon)
    }

    private fun sampleUserLayer(layer: ImportedLayer, lat: Double, lon: Double): Double? {
        return try {
            when (layer.format) {
                LayerFormat.HGT -> {
                    val file = File(layer.path)
                    val files: List<File> = if (file.isDirectory) {
                        file.listFiles { f -> f.isFile && f.name.lowercase().endsWith(".hgt") }?.toList().orEmpty()
                    } else listOf(file)
                    for (hgt in files) {
                        val bounds = HgtReader.boundsFromName(hgt.name) ?: continue
                        val cells = HgtReader.cellsFromSize(hgt.length()) ?: continue
                        val v = HgtReader.Dem(hgt, bounds, cells).elevationAt(lat, lon)
                        if (v != null) return v
                    }
                    null
                }
                LayerFormat.GEOTIFF -> {
                    val bounds = layer.bounds
                    if (bounds != null && !bounds.contains(lat, lon)) null
                    else GeoTiffReader(File(layer.path)).elevationAt(lat, lon)
                }
                "dem_cache" -> sampleMbTilesTerrarium(layer.path, lat, lon)
                else -> null
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun sampleRegional(lat: Double, lon: Double): Double? {
        val z = 12
        val n = 1 shl z
        val rad = Math.toRadians(lat.coerceIn(-85.0511, 85.0511))
        val x = ((lon + 180.0) / 360.0 * n).toInt().coerceIn(0, n - 1)
        val y = ((1.0 - ln(tan(rad) + 1.0 / cos(rad)) / PI) / 2.0 * n).toInt().coerceIn(0, n - 1)
        val file = File(context.filesDir, "dem/$z/$x/$y.png")
        if (!file.exists()) return null
        val bmp = decodeCached(file.absolutePath) ?: return null
        return terrariumElevationAt(bmp, lon, lat, x, y, z)
    }

    private fun sampleMbTilesTerrarium(path: String, lat: Double, lon: Double): Double? {
        val store = MbTilesStore(File(path))
        try {
            val z = 12
            val n = 1 shl z
            val rad = Math.toRadians(lat.coerceIn(-85.0511, 85.0511))
            val x = ((lon + 180.0) / 360.0 * n).toInt().coerceIn(0, n - 1)
            val y = ((1.0 - ln(tan(rad) + 1.0 / cos(rad)) / PI) / 2.0 * n).toInt().coerceIn(0, n - 1)
            val tmsY = n - 1 - y
            val data = store.tile(z, x, tmsY) ?: return null
            val bmp = BitmapFactory.decodeByteArray(data, 0, data.size) ?: return null
            return terrariumElevationAt(bmp, lon, lat, x, y, z)
        } finally {
            store.close()
        }
    }

    private fun terrariumElevationAt(bmp: Bitmap, lon: Double, lat: Double, x: Int, y: Int, z: Int): Double? {
        val n = 1 shl z
        val fx = (lon + 180.0) / 360.0 * n - x
        val rad = Math.toRadians(lat)
        val fy = (1.0 - ln(tan(rad) + 1.0 / cos(rad)) / PI) / 2.0 * n - y
        val px = (fx * bmp.width).toInt().coerceIn(0, bmp.width - 1)
        val py = (fy * bmp.height).toInt().coerceIn(0, bmp.height - 1)
        val c = bmp.getPixel(px, py)
        return terrariumElevation((c shr 16) and 0xFF, (c shr 8) and 0xFF, c and 0xFF)
    }

    private fun decodeCached(path: String): Bitmap? {
        synchronized(tileCache) { tileCache[path]?.let { return it } }
        val bmp = BitmapFactory.decodeFile(path) ?: return null
        synchronized(tileCache) { tileCache[path] = bmp }
        return bmp
    }
}
