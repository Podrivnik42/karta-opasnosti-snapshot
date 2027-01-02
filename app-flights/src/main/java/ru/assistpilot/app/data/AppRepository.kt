package ru.assistpilot.app.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import ru.assistpilot.app.config.CalibrationConfig
import ru.assistpilot.app.geo.GeoBounds
import ru.assistpilot.app.layers.GeoJsonValidator
import ru.assistpilot.app.layers.GeoTiffReader
import ru.assistpilot.app.layers.HgtReader
import ru.assistpilot.app.layers.HgtZipReader
import ru.assistpilot.app.layers.ImportedLayer
import ru.assistpilot.app.layers.LayerBounds
import ru.assistpilot.app.layers.LayerFormat
import ru.assistpilot.app.layers.LayerType
import ru.assistpilot.app.layers.MbTilesStore
import ru.assistpilot.app.layers.MbTilesValidator
import ru.assistpilot.app.layers.ValidationResult
import ru.assistpilot.app.layers.ZoneCategory
import ru.assistpilot.app.layers.ZoneImportParser
import ru.assistpilot.app.logging.AppLog
import ru.assistpilot.app.offline.DemSample
import ru.assistpilot.app.offline.DemRegistry
import ru.assistpilot.app.offline.OfflinePolicy
import ru.assistpilot.app.offline.OfflineRegionRecord
import ru.assistpilot.app.offline.RegionDemRecord
import ru.assistpilot.app.settings.AppPreferences
import ru.assistpilot.app.security.PinManager
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.zip.ZipInputStream

@Serializable
data class FlightRegion(
    val code: String,
    val name: String,
    val center: String = "",
    val lat: Double,
    val lon: Double,
    /** Границы региона (bbox) для DEM-снапшота региона; null — границы неизвестны. */
    val south: Double? = null,
    val west: Double? = null,
    val north: Double? = null,
    val east: Double? = null,
)

fun FlightRegion.boundsOrNull(): GeoBounds? {
    val s = south ?: return null
    val w = west ?: return null
    val n = north ?: return null
    val e = east ?: return null
    return GeoBounds(south = s, west = w, north = n, east = e)
}

data class ImportOutcome(val layer: ImportedLayer? = null, val error: String? = null)

/** Центральный репозиторий АП: настройки, регионы, офлайн-карты, импортированные слои. */
class AppRepository(val context: Context) {
    val prefs = AppPreferences(context)
    val pinManager = PinManager(context)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val lock = Any()

    val calibration: CalibrationConfig by lazy {
        val text = context.assets.open("calibration_config_v01_2027-01-01.json")
            .bufferedReader(Charsets.UTF_8).use { it.readText() }
        CalibrationConfig.parse(text)
    }

    val regions: List<FlightRegion> by lazy {
        val text = context.assets.open("regions_flights.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
        json.decodeFromString<List<FlightRegion>>(text).sortedBy { it.name }
    }

    private val _offlineRegions = MutableStateFlow(loadRegions())
    val offlineRegions: StateFlow<List<OfflineRegionRecord>> = _offlineRegions

    private val _layers = MutableStateFlow(loadLayers())
    val layers: StateFlow<List<ImportedLayer>> = _layers

    private val _regionDemRecords = MutableStateFlow(loadRegionDemRecords())
    val regionDemRecords: StateFlow<List<RegionDemRecord>> = _regionDemRecords

    val demRegistry = DemRegistry(context)

    private fun loadRegions(): List<OfflineRegionRecord> = try {
        json.decodeFromString<List<OfflineRegionRecord>>(prefs.offlineRegionsJson)
    } catch (_: Throwable) {
        emptyList()
    }

    private fun loadLayers(): List<ImportedLayer> = try {
        json.decodeFromString<List<ImportedLayer>>(prefs.layersJson)
    } catch (_: Throwable) {
        emptyList()
    }

    private fun loadRegionDemRecords(): List<RegionDemRecord> = try {
        json.decodeFromString<List<RegionDemRecord>>(prefs.regionDemJson)
    } catch (_: Throwable) {
        emptyList()
    }

    private fun saveRegions(list: List<OfflineRegionRecord>) {
        _offlineRegions.value = list
        prefs.offlineRegionsJson = json.encodeToString(list)
    }

    private fun saveLayers(list: List<ImportedLayer>) {
        _layers.value = list
        prefs.layersJson = json.encodeToString(list)
    }

    private fun saveRegionDemRecords(list: List<RegionDemRecord>) {
        _regionDemRecords.value = list
        prefs.regionDemJson = json.encodeToString(list)
    }

    fun addRegion(record: OfflineRegionRecord) {
        synchronized(lock) {
            saveRegions(_offlineRegions.value.filterNot { it.id == record.id } + record)
        }
        AppLog.i("OFFLINE", "region added id=${record.id} name=${record.name} radius=${record.radiusKm}")
    }

    fun updateRegion(id: String, transform: (OfflineRegionRecord) -> OfflineRegionRecord) {
        synchronized(lock) {
            saveRegions(_offlineRegions.value.map { if (it.id == id) transform(it) else it })
        }
    }

    fun removeRegionRecord(id: String) {
        synchronized(lock) {
            saveRegions(_offlineRegions.value.filterNot { it.id == id })
        }
        AppLog.i("OFFLINE", "region removed id=$id")
    }

    fun addRegionDem(record: RegionDemRecord) {
        synchronized(lock) {
            saveRegionDemRecords(_regionDemRecords.value.filterNot { it.regionCode == record.regionCode } + record)
        }
        AppLog.i("DEM", "region DEM added code=${record.regionCode} name=${record.regionName} tiles=${record.tilesTotal}")
    }

    fun updateRegionDem(code: String, transform: (RegionDemRecord) -> RegionDemRecord) {
        synchronized(lock) {
            saveRegionDemRecords(_regionDemRecords.value.map { if (it.regionCode == code) transform(it) else it })
        }
    }

    fun removeRegionDemRecord(code: String) {
        synchronized(lock) {
            saveRegionDemRecords(_regionDemRecords.value.filterNot { it.regionCode == code })
        }
        AppLog.i("DEM", "region DEM removed code=$code")
    }

    fun regionDemFor(code: String?): RegionDemRecord? =
        if (code == null) null else _regionDemRecords.value.firstOrNull { it.regionCode == code }

    fun addLayer(layer: ImportedLayer) {
        synchronized(lock) {
            saveLayers(_layers.value.filterNot { it.id == layer.id } + layer)
        }
        AppLog.i("LAYERS", "layer added id=${layer.id} name=${layer.name} type=${layer.type} format=${layer.format} size=${layer.sizeBytes}")
    }

    fun updateLayer(id: String, transform: (ImportedLayer) -> ImportedLayer) {
        synchronized(lock) {
            saveLayers(_layers.value.map { if (it.id == id) transform(it) else it })
        }
    }

    fun removeLayerRecord(id: String) {
        val layer = _layers.value.firstOrNull { it.id == id } ?: return
        try {
            val file = File(layer.path)
            if (file.isDirectory) file.deleteRecursively() else file.delete()
        } catch (t: Throwable) {
            AppLog.w("LAYERS", "delete layer file failed id=$id", t)
        }
        synchronized(lock) {
            saveLayers(_layers.value.filterNot { it.id == id })
        }
        AppLog.i("LAYERS", "layer removed id=$id")
    }

    fun elevationAt(
        lat: Double,
        lon: Double,
        regionCode: String?,
        regionDemReady: Boolean,
        online: Boolean,
    ): DemSample = demRegistry.elevationAt(lat, lon, _layers.value, regionCode, regionDemReady, online)

    fun elevationLocalAt(lat: Double, lon: Double, regionCode: String?): DemSample =
        demRegistry.elevationLocalAt(lat, lon, _layers.value, regionCode)

    private fun dirSize(dir: File): Long {
        if (!dir.exists()) return 0L
        var sum = 0L
        dir.walkTopDown().forEach { f -> if (f.isFile) sum += f.length() }
        return sum
    }

    fun layersStorageBytes(): Long =
        dirSize(File(context.filesDir, "imports")) + dirSize(File(context.filesDir, "zones"))

    fun demStorageBytes(): Long =
        dirSize(File(context.filesDir, "dem")) +
            dirSize(File(context.filesDir, "dem_region")) +
            dirSize(File(context.filesDir, "dem_auto"))

    fun regionDemStorageBytes(): Long = dirSize(File(context.filesDir, "dem_region"))

    fun autoDemStorageBytes(): Long = dirSize(File(context.filesDir, "dem_auto"))

    /** Занято приложением (карты MapLibre + DEM-кэш + импортированные слои), без логов. */
    fun totalStorageBytes(): Long {
        val root = context.filesDir
        return (dirSize(root) - dirSize(File(root, "logs"))).coerceAtLeast(0L)
    }

    fun mapsStorageBytes(): Long =
        (totalStorageBytes() - layersStorageBytes() - demStorageBytes()).coerceAtLeast(0L)

    /**
     * Импорт файла через системный диалог: файл копируется в приватную директорию приложения
     * и не покидает устройство. Валидация — до регистрации слоя, битые файлы отбраковываются.
     */
    fun importFromUri(uri: Uri, displayName: String): ImportOutcome {
        val format = LayerFormat.detect(displayName)
            ?: return ImportOutcome(error = "Формат не поддерживается первой очередью: $displayName " +
                "(поддерживаются MBTiles, GeoTIFF/COG, HGT, ZIP HGT, GeoJSON, KML; KMZ/PMTiles/.sqlitedb/GeoPackage — во второй очереди)")
        val importsDir = File(context.filesDir, "imports").apply { mkdirs() }
        val id = UUID.randomUUID().toString().substring(0, 8)
        val safeName = displayName.replace(Regex("[^A-Za-z0-9._\\-А-Яа-яЁё]"), "_").take(80)
        val target = File(importsDir, "${id}_$safeName")
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(target).use { out -> input.copyTo(out) }
            } ?: return ImportOutcome(error = "Не удалось открыть файл $displayName")
            val size = target.length()
            if (size <= 0L) {
                target.delete()
                return ImportOutcome(error = "$displayName: файл пустой")
            }
            val now = System.currentTimeMillis()
            when (format) {
                LayerFormat.MBTILES -> importMbTiles(target, displayName, id, now)
                LayerFormat.GEOJSON, LayerFormat.KML -> importZoneLayer(target, displayName, id, now, format)
                LayerFormat.HGT -> {
                    val res = HgtReader.validate(displayName, target.readBytes())
                    if (!res.ok) { target.delete(); ImportOutcome(error = "${displayName}: ${res.error}") }
                    else register(target, displayName, id, now, res)
                }
                "hgt_zip" -> importHgtZip(target, displayName, id, now, importsDir)
                LayerFormat.GEOTIFF -> {
                    val res = GeoTiffReader(target).validate()
                    if (!res.ok) { target.delete(); ImportOutcome(error = "${displayName}: ${res.error}") }
                    else register(target, displayName, id, now, res)
                }
                else -> { target.delete(); ImportOutcome(error = "$displayName: формат не поддерживается") }
            }
        } catch (t: Throwable) {
            AppLog.e("LAYERS", "import failed: $displayName", t)
            try { target.delete() } catch (_: Throwable) {}
            ImportOutcome(error = "$displayName: ошибка импорта — ${t.message}")
        }
    }

    private fun importMbTiles(target: File, displayName: String, id: String, now: Long): ImportOutcome {
        val store = try { MbTilesStore(target) } catch (t: Throwable) {
            target.delete()
            return ImportOutcome(error = "$displayName: не удалось открыть MBTiles (${t.message})")
        }
        var result: ValidationResult = ValidationResult.fail("MBTiles: ошибка чтения")
        try {
            val meta = store.metadata()
            val count = store.tileCount()
            val minZ = store.minZoom() ?: meta["minzoom"]?.toIntOrNull()
            val maxZ = store.maxZoom() ?: meta["maxzoom"]?.toIntOrNull()
            result = MbTilesValidator.validateMetadata(meta, count).let { r ->
                if (r.ok) r.copy(minZoom = minZ ?: r.minZoom, maxZoom = maxZ ?: r.maxZoom) else r
            }
        } catch (t: Throwable) {
            result = ValidationResult.fail("MBTiles: ошибка чтения — ${t.message}")
        } finally {
            store.close()
        }
        if (!result.ok) { target.delete(); return ImportOutcome(error = "${displayName}: ${result.error}") }
        return register(target, displayName, id, now, result)
    }

    private fun importZoneLayer(target: File, displayName: String, id: String, now: Long, format: String): ImportOutcome {
        val text = try { target.readText(Charsets.UTF_8) } catch (t: Throwable) {
            target.delete()
            return ImportOutcome(error = "$displayName: не удалось прочитать файл — ${t.message}")
        }
        val parsed = ZoneImportParser.parse(text, format)
        if (!parsed.ok) {
            target.delete()
            return ImportOutcome(error = "$displayName: ${parsed.error ?: "ошибка разбора зон"}")
        }
        val rawName = parsed.meta.layerName?.trim()?.takeIf { it.isNotEmpty() }
            ?: displayName.substringBeforeLast('.').ifBlank { displayName }
        val ext = if (format == LayerFormat.KML) "kml" else "geojson"
        val (layerName, zoneFile) = uniqueZoneTarget(rawName, ext, excludeId = null)
        return try {
            zoneFile.writeBytes(target.readBytes())
            target.delete()
            val layer = ImportedLayer(
                id = id,
                name = layerName,
                type = LayerType.ZONES,
                format = format,
                path = zoneFile.absolutePath,
                sizeBytes = zoneFile.length(),
                addedAt = now,
                visible = true,
                bounds = parsed.bounds,
                message = parsed.info,
                zoneCategory = parsed.meta.category,
                actualDate = parsed.meta.actualDate,
                source = parsed.meta.source.ifBlank { displayName },
            )
            addLayer(layer)
            AppLog.i("ZONES", "zone layer added name=$layerName polygons=${parsed.featureCount} category=${layer.zoneCategory}")
            ImportOutcome(layer = layer)
        } catch (t: Throwable) {
            try { if (zoneFile.exists()) zoneFile.delete() } catch (_: Throwable) {}
            target.delete()
            ImportOutcome(error = "$displayName: не удалось сохранить слой зон — ${t.message}")
        }
    }

    private fun sanitizeZoneName(raw: String): String =
        raw.trim()
            .replace(Regex("[^A-Za-z0-9._\\-А-Яа-яЁё ]"), "_")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(80)
            .ifBlank { "zones" }

    private fun uniqueZoneTarget(rawName: String, ext: String, excludeId: String?): Pair<String, File> {
        val dir = File(context.filesDir, "zones").apply { mkdirs() }
        val base = sanitizeZoneName(rawName)
        var candidate = base
        var n = 2
        while (true) {
            val file = File(dir, "$candidate.$ext")
            val conflict = file.exists() || _layers.value.any {
                it.id != excludeId && it.type == LayerType.ZONES && it.name.equals(candidate, ignoreCase = true)
            }
            if (!conflict) return candidate to file
            candidate = "$base ($n)"
            n++
        }
    }

    /** Правка названия/типа/даты/источника слоя зон; имя файла = имя слоя. Возвращает текст ошибки или null. */
    fun updateZoneAttributes(id: String, name: String, category: String, actualDate: String, source: String): String? {
        val layer = _layers.value.firstOrNull { it.id == id } ?: return "Слой не найден"
        if (layer.type != LayerType.ZONES) return "Это не слой зон"
        val clean = sanitizeZoneName(name)
        if (name.isBlank()) return "Название слоя не может быть пустым"
        val ext = if (layer.format == LayerFormat.KML) "kml" else "geojson"
        val (finalName, target) = uniqueZoneTarget(clean, ext, excludeId = id)
        val old = File(layer.path)
        var newPath = layer.path
        if (old.exists() && old.absolutePath != target.absolutePath) {
            return try {
                if (!old.renameTo(target)) {
                    target.writeBytes(old.readBytes())
                    old.delete()
                }
                newPath = target.absolutePath
                updateLayer(id) {
                    it.copy(
                        name = finalName,
                        zoneCategory = if (category in ZoneCategory.all) category else ZoneCategory.default(),
                        actualDate = actualDate.trim(),
                        source = source.trim(),
                        path = newPath,
                        sizeBytes = target.length(),
                    )
                }
                AppLog.i("ZONES", "zone layer updated name=$finalName category=$category")
                null
            } catch (t: Throwable) {
                "Не удалось переименовать файл слоя: ${t.message}"
            }
        } else {
            updateLayer(id) {
                it.copy(
                    name = finalName,
                    zoneCategory = if (category in ZoneCategory.all) category else ZoneCategory.default(),
                    actualDate = actualDate.trim(),
                    source = source.trim(),
                )
            }
            AppLog.i("ZONES", "zone layer updated name=$finalName category=$category")
            return null
        }
    }

    private fun importHgtZip(target: File, displayName: String, id: String, now: Long, importsDir: File): ImportOutcome {
        val bytes = target.readBytes()
        val res = HgtZipReader.validate(bytes)
        if (!res.ok) { target.delete(); return ImportOutcome(error = "${displayName}: ${res.error}") }
        val dir = File(importsDir, "${id}_hgt").apply { mkdirs() }
        var extracted = 0
        try {
            ZipInputStream(bytes.inputStream()).use { zis ->
                var e = zis.nextEntry
                while (e != null) {
                    if (!e.isDirectory && e.name.lowercase().endsWith(".hgt")) {
                        val outFile = File(dir, e.name.substringAfterLast('/'))
                        FileOutputStream(outFile).use { out -> zis.copyTo(out) }
                        extracted++
                    }
                    e = zis.nextEntry
                }
            }
        } catch (t: Throwable) {
            dir.deleteRecursively(); target.delete()
            return ImportOutcome(error = "$displayName: ошибка распаковки ZIP — ${t.message}")
        }
        target.delete()
        if (extracted == 0) { dir.deleteRecursively(); return ImportOutcome(error = "$displayName: в ZIP нет .hgt") }
        val layer = ImportedLayer(
            id = id, name = displayName, type = LayerType.HEIGHTS, format = LayerFormat.HGT,
            path = dir.absolutePath, sizeBytes = dir.walkTopDown().filter { it.isFile }.sumOf { it.length() },
            addedAt = now, visible = true, bounds = res.bounds, message = res.info,
        )
        addLayer(layer)
        return ImportOutcome(layer = layer)
    }

    private fun register(target: File, displayName: String, id: String, now: Long, res: ValidationResult): ImportOutcome {
        val layer = ImportedLayer(
            id = id,
            name = displayName,
            type = res.type ?: LayerType.BASE,
            format = res.format ?: LayerFormat.MBTILES,
            path = target.absolutePath,
            sizeBytes = target.length(),
            addedAt = now,
            visible = true,
            bounds = res.bounds,
            minZoom = res.minZoom,
            maxZoom = res.maxZoom,
            raster = res.raster,
            message = res.info,
        )
        addLayer(layer)
        return ImportOutcome(layer = layer)
    }

    /**
     * «Сборка карты из кэша тайлов»: накопленные DEM-тайлы (Terrarium, скачанные при офлайн-загрузках)
     * упаковываются в MBTiles-слой высот, который сохраняется в общем списке слоёв.
     */
    fun assembleDemCacheLayer(): ImportOutcome {
        val demRoot = File(context.filesDir, "dem")
        val tiles = mutableListOf<Triple<Int, Int, Int>>()
        if (demRoot.exists()) {
            demRoot.walkTopDown().forEach { f ->
                if (f.isFile && f.name.endsWith(".png")) {
                    val y = f.nameWithoutExtension.toIntOrNull() ?: return@forEach
                    val x = f.parentFile?.name?.toIntOrNull() ?: return@forEach
                    val z = f.parentFile?.parentFile?.name?.toIntOrNull() ?: return@forEach
                    tiles += Triple(z, x, y)
                }
            }
        }
        if (tiles.isEmpty()) {
            return ImportOutcome(error = "Кэш DEM пуст: скачайте участок офлайн-карты (DEM входит в комплект) или импортируйте HGT")
        }
        val importsDir = File(context.filesDir, "imports").apply { mkdirs() }
        val id = UUID.randomUUID().toString().substring(0, 8)
        val file = File(importsDir, "${id}_dem_cache.mbtiles")
        var minLat = Double.POSITIVE_INFINITY; var maxLat = Double.NEGATIVE_INFINITY
        var minLon = Double.POSITIVE_INFINITY; var maxLon = Double.NEGATIVE_INFINITY
        val minZ = tiles.minOf { it.first }; val maxZ = tiles.maxOf { it.first }
        try {
            SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
                db.execSQL("CREATE TABLE metadata (name TEXT, value TEXT)")
                db.execSQL("CREATE TABLE tiles (zoom_level INTEGER, tile_column INTEGER, tile_row INTEGER, tile_data BLOB, UNIQUE(zoom_level, tile_column, tile_row))")
                db.beginTransaction()
                var inserted = 0
                for ((z, x, y) in tiles) {
                    val f = File(demRoot, "$z/$x/$y.png")
                    val data = try { f.readBytes() } catch (_: Throwable) { continue }
                    val tmsY = (1 shl z) - 1 - y
                    db.execSQL("INSERT OR REPLACE INTO tiles(zoom_level, tile_column, tile_row, tile_data) VALUES(?,?,?,?)", arrayOf(z, x, tmsY, data))
                    val n = 1 shl z
                    val west = x.toDouble() / n * 360.0 - 180.0
                    val east = (x + 1.0) / n * 360.0 - 180.0
                    val north = Math.toDegrees(kotlin.math.atan(kotlin.math.sinh(Math.PI * (1.0 - 2.0 * y / n))))
                    val south = Math.toDegrees(kotlin.math.atan(kotlin.math.sinh(Math.PI * (1.0 - 2.0 * (y + 1) / n))))
                    minLon = minOf(minLon, west); maxLon = maxOf(maxLon, east)
                    minLat = minOf(minLat, south); maxLat = maxOf(maxLat, north)
                    inserted++
                }
                db.setTransactionSuccessful()
                db.endTransaction()
                val meta = mapOf(
                    "name" to "DEM из кэша тайлов",
                    "format" to "png",
                    "bounds" to "$minLon,$minLat,$maxLon,$maxLat",
                    "minzoom" to minZ.toString(),
                    "maxzoom" to maxZ.toString(),
                    "description" to "Terrarium DEM, собранный из кэша тайлов",
                )
                for ((k, v) in meta) db.execSQL("INSERT INTO metadata(name, value) VALUES(?,?)", arrayOf(k, v))
                AppLog.i("CACHE", "assembled DEM cache layer tiles=$inserted")
            }
        } catch (t: Throwable) {
            try { file.delete() } catch (_: Throwable) {}
            return ImportOutcome(error = "Сборка из кэша не удалась: ${t.message}")
        }
        val bounds = if (minLat.isFinite()) LayerBounds(south = minLat, west = minLon, north = maxLat, east = maxLon) else null
        val layer = ImportedLayer(
            id = id, name = "DEM из кэша тайлов (${tiles.size} тайлов)", type = LayerType.HEIGHTS,
            format = "dem_cache", path = file.absolutePath, sizeBytes = file.length(), addedAt = System.currentTimeMillis(),
            visible = true, bounds = bounds, minZoom = minZ, maxZoom = maxZ, raster = true,
            message = "Terrarium DEM, собран из кэша тайлов",
        )
        addLayer(layer)
        return ImportOutcome(layer = layer)
    }

    /** Проверка, что MBTiles — растровый (для оверлея) и декодируется. */
    fun decodeRasterTile(layer: ImportedLayer, z: Int, x: Int, y: Int): android.graphics.Bitmap? {
        return try {
            val store = MbTilesStore(File(layer.path))
            try {
                val n = 1 shl z
                val data = store.tile(z, x, n - 1 - y) ?: store.tile(z, x, y) ?: return null
                BitmapFactory.decodeByteArray(data, 0, data.size)
            } finally { store.close() }
        } catch (_: Throwable) { null }
    }
}
