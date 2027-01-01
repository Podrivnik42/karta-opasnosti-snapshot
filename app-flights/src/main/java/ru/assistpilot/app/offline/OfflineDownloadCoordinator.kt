package ru.assistpilot.app.offline

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import ru.assistpilot.app.data.AppRepository
import ru.assistpilot.app.data.FlightRegion
import ru.assistpilot.app.geo.GeoBounds
import ru.assistpilot.app.logging.AppLog
import java.io.File

/**
 * Координатор офлайн-загрузки участка: карта (MapLibre OfflineManager) + DEM (обязательный комплект).
 * Скачивание — ТОЛЬКО по Wi-Fi (политика из калибровочного конфига).
 */
class OfflineDownloadCoordinator(private val context: Context, private val repo: AppRepository) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val manager = OfflineRegionManager(context)
    private val dem = DemDownloader(context)
    private val jobs = mutableMapOf<String, Job>()
    private val vectorDone = mutableMapOf<String, Boolean>()
    private val demDone = mutableMapOf<String, Boolean>()
    private val vectorBytes = mutableMapOf<String, Long>()
    private val demBytes = mutableMapOf<String, Long>()
    private val demTiles = mutableMapOf<String, Int>()
    private val errors = mutableMapOf<String, String>()
    private val regionDemJobs = mutableMapOf<String, Job>()

    fun networkTransport(): String {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val network = cm.activeNetwork ?: return "none"
            val caps = cm.getNetworkCapabilities(network) ?: return "none"
            when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "cellular"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ethernet"
                else -> "other"
            }
        } catch (_: Throwable) {
            "none"
        }
    }

    fun canDownloadNow(): Boolean = OfflinePolicy.canDownload(repo.calibration.offlineArea, networkTransport())

    /** Старт новой загрузки или обновления по Wi-Fi. */
    fun startDownload(record: OfflineRegionRecord) {
        val policy = repo.calibration.offlineArea
        if (!canDownloadNow()) {
            repo.updateRegion(record.id) {
                it.copy(status = OfflineStatus.WAITING_WIFI, message = "Скачивание только по Wi-Fi", updatedAt = System.currentTimeMillis())
            }
            AppLog.w("OFFLINE", "download blocked: not Wi-Fi (${networkTransport()}) id=${record.id}")
            return
        }
        val validation = OfflinePolicy.validateArea(record.center, record.radiusKm, record.minZoom, record.maxZoom, policy)
        if (validation.isNotEmpty()) {
            repo.updateRegion(record.id) {
                it.copy(status = OfflineStatus.ERROR, message = validation.joinToString("; "), updatedAt = System.currentTimeMillis())
            }
            return
        }
        val id = record.id
        vectorDone[id] = false
        demDone[id] = false
        vectorBytes[id] = 0L
        demBytes[id] = 0L
        demTiles[id] = 0
        errors.remove(id)
        val demTotal = OfflinePolicy.demTileCount(record.centerLat, record.radiusKm)
        repo.updateRegion(id) {
            it.copy(
                status = OfflineStatus.DOWNLOADING,
                message = "Загрузка карты и DEM…",
                demTilesTotal = demTotal,
                demIncluded = true,
                updatedAt = System.currentTimeMillis(),
            )
        }
        AppLog.i("OFFLINE", "download start id=$id name=${record.name} radius=${record.radiusKm} zoom=${record.minZoom}-${record.maxZoom}")

        manager.updateOrCreate(
            record,
            onStatus = { completed, required, bytes, complete ->
                vectorBytes[id] = bytes
                if (complete) vectorDone[id] = true
                val progressText = if (required > 0) "Карта: $completed/$required ресурсов" else "Карта: загрузка…"
                repo.updateRegion(id) {
                    it.copy(downloadedBytes = bytes, message = progressText, updatedAt = System.currentTimeMillis())
                }
                if (complete) checkFinished(id)
            },
            onError = { msg ->
                errors[id] = "Карта: $msg"
                repo.updateRegion(id) {
                    it.copy(status = OfflineStatus.ERROR, message = "Карта: $msg", updatedAt = System.currentTimeMillis())
                }
                AppLog.e("OFFLINE", "vector download error id=$id: $msg")
            },
        )

        jobs[id] = scope.launch {
            val res = dem.downloadRegion(record.centerLat, record.centerLon, record.radiusKm) { done, total ->
                demTiles[id] = done
                repo.updateRegion(id) { it.copy(demTiles = done, demTilesTotal = total, updatedAt = System.currentTimeMillis()) }
            }
            demBytes[id] = res.bytes
            if (res.errors > 0) {
                errors[id] = "DEM загружен не полностью: ошибок ${res.errors} из ${res.tiles} — регион не готов"
                repo.updateRegion(id) {
                    it.copy(
                        status = OfflineStatus.ERROR,
                        demBytes = res.bytes,
                        demTiles = demTiles[id] ?: 0,
                        demTilesTotal = res.tiles,
                        message = "DEM: ошибок ${res.errors} из ${res.tiles} — регион не готов",
                        updatedAt = System.currentTimeMillis(),
                    )
                }
                AppLog.e("OFFLINE", "DEM download incomplete id=$id errors=${res.errors}/${res.tiles}")
            } else {
                demDone[id] = true
                repo.updateRegion(id) {
                    it.copy(demBytes = res.bytes, demTiles = demTiles[id] ?: 0, demTilesTotal = res.tiles, updatedAt = System.currentTimeMillis())
                }
                checkFinished(id)
            }
        }
    }

    private fun checkFinished(id: String) {
        if (vectorDone[id] == true && demDone[id] == true && errors[id] == null) {
            val totalBytes = (vectorBytes[id] ?: 0L) + (demBytes[id] ?: 0L)
            repo.updateRegion(id) {
                it.copy(
                    status = OfflineStatus.READY,
                    downloadedBytes = totalBytes,
                    demBytes = demBytes[id] ?: it.demBytes,
                    demIncluded = true,
                    message = "Готово: карта + DEM",
                    updatedAt = System.currentTimeMillis(),
                )
            }
            AppLog.i("OFFLINE", "download complete id=$id bytes=$totalBytes")
        }
    }

    fun deleteRegion(record: OfflineRegionRecord) {
        jobs[record.id]?.cancel()
        jobs.remove(record.id)
        manager.delete(record.id, onDone = {
            repo.removeRegionRecord(record.id)
            AppLog.i("OFFLINE", "region deleted id=${record.id}")
        }, onError = { msg ->
            repo.removeRegionRecord(record.id)
            AppLog.w("OFFLINE", "MapLibre delete warning id=${record.id}: $msg")
        })
    }

    /** DEM региона одним снапшотом (Terrarium, зум 11) — только по Wi-Fi, приоритет над участками. */
    fun startRegionDem(region: FlightRegion) {
        val south = region.south ?: return
        val west = region.west ?: return
        val north = region.north ?: return
        val east = region.east ?: return
        val bounds = GeoBounds(south = south, west = west, north = north, east = east)
        val z = OfflinePolicy.REGION_DEM_ZOOM
        val tilesTotal = OfflinePolicy.tileCountForBounds(bounds, z)
        val estimate = OfflinePolicy.estimateRegionDemBytes(bounds, z)
        val now = System.currentTimeMillis()
        val existing = repo.regionDemFor(region.code)
        val record = (existing ?: RegionDemRecord(
            regionCode = region.code,
            regionName = region.name,
            south = south, west = west, north = north, east = east,
            zoom = z,
            createdAt = now,
            updatedAt = now,
        )).copy(
            regionName = region.name,
            south = south, west = west, north = north, east = east,
            zoom = z,
            tilesTotal = tilesTotal,
            estimatedBytes = estimate,
            updatedAt = now,
        )
        repo.addRegionDem(record)
        if (!canDownloadNow()) {
            repo.updateRegionDem(region.code) {
                it.copy(status = OfflineStatus.WAITING_WIFI, message = "Скачивание только по Wi-Fi", updatedAt = System.currentTimeMillis())
            }
            AppLog.w("DEM", "region DEM blocked: not Wi-Fi (${networkTransport()}) code=${region.code}")
            return
        }
        repo.updateRegionDem(region.code) {
            it.copy(status = OfflineStatus.DOWNLOADING, message = "Загрузка DEM региона…", updatedAt = System.currentTimeMillis())
        }
        AppLog.i("DEM", "region DEM start code=${region.code} tiles=$tilesTotal estimate=$estimate")
        regionDemJobs[region.code]?.cancel()
        regionDemJobs[region.code] = scope.launch {
            val res = dem.downloadRegionSnapshot(region.code, bounds) { done, total, bytes ->
                repo.updateRegionDem(region.code) {
                    it.copy(tilesDone = done, tilesTotal = total, downloadedBytes = bytes, updatedAt = System.currentTimeMillis())
                }
            }
            if (res.errors > 0) {
                repo.updateRegionDem(region.code) {
                    it.copy(
                        status = OfflineStatus.ERROR,
                        tilesDone = (res.tiles - res.errors).coerceAtLeast(0),
                        tilesTotal = res.tiles,
                        downloadedBytes = res.bytes,
                        message = "DEM региона: ошибок ${res.errors} из ${res.tiles} — нажмите «Повторить»",
                        updatedAt = System.currentTimeMillis(),
                    )
                }
                AppLog.e("DEM", "region DEM incomplete code=${region.code} errors=${res.errors}/${res.tiles}")
            } else {
                repo.updateRegionDem(region.code) {
                    it.copy(
                        status = OfflineStatus.READY,
                        tilesDone = res.tiles,
                        tilesTotal = res.tiles,
                        downloadedBytes = res.bytes,
                        message = "DEM региона загружен: ${res.tiles} тайлов · ${OfflinePolicy.formatBytes(res.bytes)}",
                        updatedAt = System.currentTimeMillis(),
                    )
                }
                AppLog.i("DEM", "region DEM complete code=${region.code} tiles=${res.tiles} bytes=${res.bytes}")
            }
        }
    }

    fun deleteRegionDem(record: RegionDemRecord) {
        regionDemJobs[record.regionCode]?.cancel()
        regionDemJobs.remove(record.regionCode)
        try {
            File(File(context.filesDir, "dem_region"), record.regionCode).deleteRecursively()
        } catch (t: Throwable) {
            AppLog.w("DEM", "delete region DEM files failed code=${record.regionCode}", t)
        }
        repo.removeRegionDemRecord(record.regionCode)
    }
}
