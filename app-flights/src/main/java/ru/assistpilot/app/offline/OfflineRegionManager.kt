package ru.assistpilot.app.offline

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.offline.OfflineManager
import org.maplibre.android.offline.OfflineTilePyramidRegionDefinition
import ru.assistpilot.app.logging.AppLog
import java.lang.reflect.Proxy

/**
 * Обёртка MapLibre OfflineManager (BSD, ТЗ-1 §7): создание/обновление/удаление офлайн-участков
 * по стилю OpenFreeMap. Callback-интерфейсы MapLibre подключаются через динамические прокси,
 * чтобы не зависеть от вложенных типов конкретной версии SDK.
 */
class OfflineRegionManager(private val context: Context) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val manager: OfflineManager by lazy { OfflineManager.getInstance(context) }

    private fun definition(record: OfflineRegionRecord): OfflineTilePyramidRegionDefinition {
        val b = OfflinePolicy.bounds(record.center, record.radiusKm)
        val bounds = LatLngBounds.Builder()
            .include(LatLng(b.north, b.west))
            .include(LatLng(b.south, b.east))
            .build()
        val density = context.resources.displayMetrics.density
        return OfflineTilePyramidRegionDefinition(
            record.styleUrl,
            bounds,
            record.minZoom.toDouble(),
            record.maxZoom.toDouble(),
            density,
        )
    }

    private fun proxyFor(iface: Class<*>, handler: (String, Array<Any?>?) -> Any?): Any {
        return Proxy.newProxyInstance(iface.classLoader, arrayOf(iface)) { _, method, args ->
            handler(method.name, args)
        }
    }

    private fun callMethod(target: Any, name: String, vararg args: Any?): Any? {
        val method = target.javaClass.methods.firstOrNull { it.name == name } ?: return null
        return try {
            method.invoke(target, *args)
        } catch (t: Throwable) {
            AppLog.w("OFFLINE", "reflection $name failed: ${t.message}")
            null
        }
    }

    private fun callBool(target: Any, name: String): Boolean =
        try { target.javaClass.getMethod(name).invoke(target) as? Boolean ?: false } catch (_: Throwable) { false }

    private fun callLong(target: Any, name: String): Long =
        try { (target.javaClass.getMethod(name).invoke(target) as? Number)?.toLong() ?: 0L } catch (_: Throwable) { 0L }

    private fun callString(target: Any, name: String): String =
        try { target.javaClass.getMethod(name).invoke(target)?.toString() ?: "" } catch (_: Throwable) { "" }

    private fun regionIdOf(region: Any): String? {
        val metadata = callMethod(region, "getMetadata") as? ByteArray ?: return null
        return try { String(metadata, Charsets.UTF_8) } catch (_: Throwable) { null }
    }

    private fun attachObserver(
        region: Any,
        onStatus: (completed: Long, required: Long, bytes: Long, complete: Boolean) -> Unit,
        onError: (String) -> Unit,
    ) {
        val setObserver = region.javaClass.methods.firstOrNull { it.name == "setObserver" } ?: return
        val iface = setObserver.parameterTypes[0]
        val observer = proxyFor(iface) { name, args ->
            when (name) {
                "onStatusChanged" -> {
                    val st = args?.getOrNull(0) ?: return@proxyFor null
                    val complete = callBool(st, "isComplete")
                    val completed = callLong(st, "getCompletedResourceCount")
                    val required = callLong(st, "getRequiredResourceCount")
                    val bytes = callLong(st, "getCompletedResourceSize")
                    mainHandler.post {
                        onStatus(completed, required, bytes, complete)
                        if (complete) callMethod(region, "setDownloadState", 0) // STATE_INACTIVE
                    }
                }
                "onError" -> {
                    val err = args?.getOrNull(0)
                    val msg = if (err != null) "${callString(err, "getReason")}: ${callString(err, "getMessage")}".trim(':',' ') else "неизвестная ошибка"
                    mainHandler.post { onError(msg) }
                }
                "onDownloadFinished" -> {}
            }
            null
        }
        try {
            setObserver.invoke(region, observer)
        } catch (t: Throwable) {
            AppLog.w("OFFLINE", "setObserver failed: ${t.message}")
        }
    }

    /** Создать офлайн-регион и запустить загрузку. */
    fun createAndDownload(
        record: OfflineRegionRecord,
        onStatus: (Long, Long, Long, Boolean) -> Unit,
        onError: (String) -> Unit,
    ) {
        try {
            val m = OfflineManager::class.java.methods.firstOrNull { it.name == "createOfflineRegion" }
                ?: throw IllegalStateException("createOfflineRegion не найден")
            val callbackIface = m.parameterTypes[2]
            val cb = proxyFor(callbackIface) { name, args ->
                when (name) {
                    "onCreate" -> {
                        val region = args?.getOrNull(0)
                        if (region != null) {
                            attachObserver(region, onStatus, onError)
                            callMethod(region, "setDownloadState", 1) // STATE_ACTIVE
                            AppLog.i("OFFLINE", "MapLibre region created id=${record.id}")
                        }
                    }
                    "onError" -> {
                        val msg = args?.getOrNull(0)?.toString() ?: "ошибка создания региона"
                        mainHandler.post { onError(msg) }
                    }
                }
                null
            }
            m.invoke(manager, definition(record), record.id.toByteArray(Charsets.UTF_8), cb)
        } catch (t: Throwable) {
            AppLog.e("OFFLINE", "createOfflineRegion failed", t)
            onError(t.message ?: "ошибка MapLibre OfflineManager")
        }
    }

    /** Обновить существующий регион (докачать изменившиеся ресурсы) или создать заново. */
    fun updateOrCreate(
        record: OfflineRegionRecord,
        onStatus: (Long, Long, Long, Boolean) -> Unit,
        onError: (String) -> Unit,
    ) {
        try {
            val listMethod = OfflineManager::class.java.methods.firstOrNull { it.name == "listOfflineRegions" }
                ?: throw IllegalStateException("listOfflineRegions не найден")
            val callbackIface = listMethod.parameterTypes[0]
            val cb = proxyFor(callbackIface) { name, args ->
                when (name) {
                    "onList" -> {
                        val regions = (args?.getOrNull(0) as? Array<*>)?.mapNotNull { it } ?: emptyList()
                        val region = regions.firstOrNull { regionIdOf(it) == record.id }
                        if (region == null) {
                            createAndDownload(record, onStatus, onError)
                        } else {
                            attachObserver(region, onStatus, onError)
                            val updateMethod = region.javaClass.methods.firstOrNull { it.name == "update" && it.parameterTypes.size == 3 }
                            if (updateMethod == null) {
                                // Не смогли обновить — пересоздаём.
                                deleteRegion(region, { createAndDownload(record, onStatus, onError) }, onError)
                            } else {
                                val updIface = updateMethod.parameterTypes[2]
                                val updCb = proxyFor(updIface) { uname, uargs ->
                                    when (uname) {
                                        "onUpdate" -> {
                                            callMethod(region, "setDownloadState", 1)
                                            AppLog.i("OFFLINE", "MapLibre region updated id=${record.id}")
                                        }
                                        "onError" -> mainHandler.post { onError(uargs?.getOrNull(0)?.toString() ?: "ошибка обновления региона") }
                                    }
                                    null
                                }
                                try {
                                    updateMethod.invoke(region, definition(record), record.id.toByteArray(Charsets.UTF_8), updCb)
                                } catch (t: Throwable) {
                                    AppLog.w("OFFLINE", "update failed, recreate: ${t.message}")
                                    deleteRegion(region, { createAndDownload(record, onStatus, onError) }, onError)
                                }
                            }
                        }
                    }
                    "onError" -> mainHandler.post { onError(args?.getOrNull(0)?.toString() ?: "ошибка списка регионов") }
                }
                null
            }
            listMethod.invoke(manager, cb)
        } catch (t: Throwable) {
            AppLog.e("OFFLINE", "updateOrCreate failed", t)
            onError(t.message ?: "ошибка MapLibre OfflineManager")
        }
    }

    fun delete(regionId: String, onDone: () -> Unit, onError: (String) -> Unit) {
        try {
            val listMethod = OfflineManager::class.java.methods.firstOrNull { it.name == "listOfflineRegions" }
                ?: throw IllegalStateException("listOfflineRegions не найден")
            val callbackIface = listMethod.parameterTypes[0]
            val cb = proxyFor(callbackIface) { name, args ->
                when (name) {
                    "onList" -> {
                        val regions = (args?.getOrNull(0) as? Array<*>)?.mapNotNull { it } ?: emptyList()
                        val region = regions.firstOrNull { regionIdOf(it) == regionId }
                        if (region == null) mainHandler.post { onDone() }
                        else deleteRegion(region, onDone, onError)
                    }
                    "onError" -> mainHandler.post { onError(args?.getOrNull(0)?.toString() ?: "ошибка списка регионов") }
                }
                null
            }
            listMethod.invoke(manager, cb)
        } catch (t: Throwable) {
            AppLog.w("OFFLINE", "delete list failed: ${t.message}")
            onError(t.message ?: "ошибка удаления региона")
        }
    }

    private fun deleteRegion(region: Any, onDone: () -> Unit, onError: (String) -> Unit) {
        try {
            val deleteMethod = region.javaClass.methods.firstOrNull { it.name == "delete" }
                ?: throw IllegalStateException("delete не найден")
            val iface = deleteMethod.parameterTypes[0]
            val cb = proxyFor(iface) { name, args ->
                when (name) {
                    "onDelete" -> mainHandler.post { onDone() }
                    "onError" -> mainHandler.post { onError(args?.getOrNull(0)?.toString() ?: "ошибка удаления") }
                }
                null
            }
            deleteMethod.invoke(region, cb)
        } catch (t: Throwable) {
            AppLog.w("OFFLINE", "delete failed: ${t.message}")
            onError(t.message ?: "ошибка удаления региона")
        }
    }
}
