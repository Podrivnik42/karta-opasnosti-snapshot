package ru.assistpilot.app.offline

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.assistpilot.app.geo.GeoBounds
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
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.tan

/** Результат определения высоты DEM в точке: значение или честная причина отсутствия. */
sealed class DemSample {
    data class Height(val meters: Double, val source: String) : DemSample()
    data class NoData(val reason: String) : DemSample()
}

/** Скачивание DEM-тайлов (Terrarium): участок (зумы 10–13) и регион целиком (зум 11). */
class DemDownloader(private val context: Context) {
    private val root: File get() = File(context.filesDir, "dem")
    private val regionRoot: File get() = File(context.filesDir, "dem_region")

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
        downloadTiles(tiles, root) { done, total, _ -> onProgress(done, total) }
    }

    /** DEM региона одним снапшотом: весь bbox региона на зуме 11. */
    suspend fun downloadRegionSnapshot(
        regionCode: String,
        bounds: GeoBounds,
        onProgress: (done: Int, total: Int, bytes: Long) -> Unit,
    ): DemResult = withContext(Dispatchers.IO) {
        val z = OfflinePolicy.REGION_DEM_ZOOM
        val r = OfflinePolicy.tileRange(bounds, z)
        val tiles = mutableListOf<Triple<Int, Int, Int>>()
        for (x in r[0]..r[1]) for (y in r[2]..r[3]) tiles += Triple(z, x, y)
        downloadTiles(tiles, File(regionRoot, regionCode), onProgress)
    }

    private fun downloadTiles(
        tiles: List<Triple<Int, Int, Int>>,
        baseDir: File,
        onProgress: (done: Int, total: Int, bytes: Long) -> Unit,
    ): DemResult {
        var done = 0
        var bytes = 0L
        var errors = 0
        for ((z, x, y) in tiles) {
            val target = File(baseDir, "$z/$x/$y.png")
            if (target.exists() && target.length() > 0) {
                bytes += target.length(); done++; onProgress(done, tiles.size, bytes); continue
            }
            try {
                val data = httpGet(
                    OfflinePolicy.DEM_TILE_URL
                        .replace("{z}", z.toString()).replace("{x}", x.toString()).replace("{y}", y.toString()),
                )
                if (data != null && data.isNotEmpty()) {
                    target.parentFile?.mkdirs()
                    target.writeBytes(data)
                    bytes += data.size
                } else errors++
            } catch (_: Throwable) {
                errors++
            }
            done++
            onProgress(done, tiles.size, bytes)
        }
        return DemResult(tiles = tiles.size, bytes = bytes, errors = errors)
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

/**
 * Реестр DEM. Приоритет источников (ТЗ-1 §7 + решение владельца 00:29):
 * 1) пользовательский DEM (HGT/GeoTIFF/слой из кэша) — замещает/дополняет;
 * 2) загруженный DEM региона (снапшот, зум 11) — приоритет над участками;
 * 3) авто-кэш онлайн (Terrarium z11, кэшируется на лету при наличии сети);
 * 4) DEM офлайн-участков (зумы 10–13);
 * 5) если сети нет и DEM региона не загружен — честная причина 5.5.
 */
class DemRegistry(private val context: Context) {
    private val tileCache = object : LinkedHashMap<String, Bitmap>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?): Boolean = size > 12
    }
    private val regionRoot: File get() = File(context.filesDir, "dem_region")
    private val autoRoot: File get() = File(context.filesDir, "dem_auto")
    private val участкиRoot: File get() = File(context.filesDir, "dem")

    fun elevationAt(
        lat: Double,
        lon: Double,
        layers: List<ImportedLayer>,
        regionCode: String?,
        regionDemReady: Boolean,
        online: Boolean,
    ): DemSample {
        // 1) Пользовательский DEM имеет приоритет (замещает/дополняет региональный).
        for (layer in layers.filter { it.type == LayerType.HEIGHTS && it.visible }.sortedByDescending { it.addedAt }) {
            val value = sampleUserLayer(layer, lat, lon)
            if (value != null) return DemSample.Height(value, "пользовательский DEM")
        }
        val z = OfflinePolicy.REGION_DEM_ZOOM
        val (x, y) = tileXY(lat, lon, z)

        // 2) DEM региона (снапшот, приоритет над участками).
        if (regionCode != null) {
            val file = File(regionRoot, "$regionCode/$z/$x/$y.png")
            samplePngFile(file, z, x, y, lat, lon)?.let { return DemSample.Height(it, "DEM региона") }
        }

        // 3) Авто-кэш онлайн (z11).
        samplePngFile(File(autoRoot, "$z/$x/$y.png"), z, x, y, lat, lon)?.let {
            return DemSample.Height(it, "авто-кэш DEM")
        }

        // 4) DEM офлайн-участков (зумы 10–13; сначала 12, затем остальные).
        for (zPart in listOf(12, 11, 13, 10)) {
            val (px, py) = tileXY(lat, lon, zPart)
            samplePngFile(File(участкиRoot, "$zPart/$px/$py.png"), zPart, px, py, lat, lon)?.let {
                return DemSample.Height(it, "DEM участка")
            }
        }

        // 5) Сеть есть: DEM-тайл, через который проходит работа, кэшируется на лету.
        if (online) {
            val data = fetchTerrariumTile(z, x, y)
            if (data != null && data.isNotEmpty()) {
                try {
                    val target = File(autoRoot, "$z/$x/$y.png")
                    target.parentFile?.mkdirs()
                    target.writeBytes(data)
                } catch (_: Throwable) {
                }
                samplePngBytes(data, z, x, y, lat, lon)?.let {
                    return DemSample.Height(it, "авто-кэш DEM")
                }
            }
        }

        // 6) Честная причина отсутствия данных.
        return when {
            regionCode == null -> DemSample.NoData("регион не выбран")
            !online && !regionDemReady ->
                DemSample.NoData("DEM региона не загружен · доступен офлайн после загрузки по Wi-Fi")
            else -> DemSample.NoData("вне кэша DEM")
        }
    }

    /**
     * Только локальный DEM-кэш (без сети) с билинейной выборкой — для профиля радиогоризонта.
     * Возвращает Height или NoData("вне кэша DEM").
     */
    fun elevationLocalAt(
        lat: Double,
        lon: Double,
        layers: List<ImportedLayer>,
        regionCode: String?,
    ): DemSample {
        for (layer in layers.filter { it.type == LayerType.HEIGHTS && it.visible }.sortedByDescending { it.addedAt }) {
            val value = sampleUserLayer(layer, lat, lon)
            if (value != null) return DemSample.Height(value, "пользовательский DEM")
        }
        val z = OfflinePolicy.REGION_DEM_ZOOM
        val (x, y) = tileXY(lat, lon, z)
        if (regionCode != null) {
            samplePngFileBilinear(File(regionRoot, "$regionCode/$z/$x/$y.png"), z, x, y, lat, lon)?.let {
                return DemSample.Height(it, "DEM региона")
            }
        }
        samplePngFileBilinear(File(autoRoot, "$z/$x/$y.png"), z, x, y, lat, lon)?.let {
            return DemSample.Height(it, "авто-кэш DEM")
        }
        for (zPart in listOf(12, 11, 13, 10)) {
            val (px, py) = tileXY(lat, lon, zPart)
            samplePngFileBilinear(File(участкиRoot, "$zPart/$px/$py.png"), zPart, px, py, lat, lon)?.let {
                return DemSample.Height(it, "DEM участка")
            }
        }
        return DemSample.NoData("вне кэша DEM")
    }

    private fun tileXY(lat: Double, lon: Double, z: Int): Pair<Int, Int> {
        val n = 1 shl z
        val x = ((lon + 180.0) / 360.0 * n).toInt().coerceIn(0, n - 1)
        val rad = Math.toRadians(lat.coerceIn(-85.0511, 85.0511))
        val y = ((1.0 - ln(tan(rad) + 1.0 / cos(rad)) / PI) / 2.0 * n).toInt().coerceIn(0, n - 1)
        return x to y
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
            return terrariumElevationBilinearAt(bmp, lon, lat, x, y, z)
        } finally {
            store.close()
        }
    }

    private fun samplePngFile(file: File, z: Int, x: Int, y: Int, lat: Double, lon: Double): Double? {
        if (!file.exists()) return null
        val bmp = decodeCached(file.absolutePath) ?: return null
        return terrariumElevationAt(bmp, lon, lat, x, y, z)
    }

    private fun samplePngBytes(data: ByteArray, z: Int, x: Int, y: Int, lat: Double, lon: Double): Double? {
        val bmp = BitmapFactory.decodeByteArray(data, 0, data.size) ?: return null
        return terrariumElevationAt(bmp, lon, lat, x, y, z)
    }

    private fun samplePngFileBilinear(file: File, z: Int, x: Int, y: Int, lat: Double, lon: Double): Double? {
        if (!file.exists()) return null
        val bmp = decodeCached(file.absolutePath) ?: return null
        return terrariumElevationBilinearAt(bmp, lon, lat, x, y, z)
    }

    private fun fetchTerrariumTile(z: Int, x: Int, y: Int): ByteArray? {
        val url = OfflinePolicy.DEM_TILE_URL
            .replace("{z}", z.toString()).replace("{x}", x.toString()).replace("{y}", y.toString())
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8_000
                readTimeout = 12_000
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

    private fun terrariumElevationBilinearAt(bmp: Bitmap, lon: Double, lat: Double, x: Int, y: Int, z: Int): Double? {
        val n = 1 shl z
        val fx = (lon + 180.0) / 360.0 * n - x
        val rad = Math.toRadians(lat)
        val fy = (1.0 - ln(tan(rad) + 1.0 / cos(rad)) / PI) / 2.0 * n - y
        val gx = fx * bmp.width - 0.5
        val gy = fy * bmp.height - 0.5
        val x0 = floor(gx).toInt()
        val y0 = floor(gy).toInt()
        val tx = gx - x0
        val ty = gy - y0
        fun at(px: Int, py: Int): Double {
            val xx = px.coerceIn(0, bmp.width - 1)
            val yy = py.coerceIn(0, bmp.height - 1)
            val c = bmp.getPixel(xx, yy)
            return terrariumElevation((c shr 16) and 0xFF, (c shr 8) and 0xFF, c and 0xFF)
        }
        val a = at(x0, y0)
        val b = at(x0 + 1, y0)
        val c = at(x0, y0 + 1)
        val d = at(x0 + 1, y0 + 1)
        val top = a + (b - a) * tx
        val bottom = c + (d - c) * tx
        return top + (bottom - top) * ty
    }

    private fun decodeCached(path: String): Bitmap? {
        synchronized(tileCache) { tileCache[path]?.let { return it } }
        val bmp = BitmapFactory.decodeFile(path) ?: return null
        synchronized(tileCache) { tileCache[path] = bmp }
        return bmp
    }
}
