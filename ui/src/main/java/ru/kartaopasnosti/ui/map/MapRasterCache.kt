package ru.kartaopasnosti.ui.map

import kotlin.math.floor

/** Ключ растрового слоя: снимок × уровень зума (бакет 0.5) × позиция сетки. */
data class MapRasterKey(
    val snapshotEpoch: Int,
    val zoomBucket: Int,
    val gridX: Int,
    val gridY: Int,
)

fun rasterZoomBucket(logZoom: Float): Int = floor(logZoom * 2f).toInt()

fun rasterGridKey(centerX: Double, centerY: Double, cellWorld: Double = 0.5): Pair<Int, Int> =
    floor(centerX / cellWorld).toInt() to floor(centerY / cellWorld).toInt()

/**
 * Д-20.1: ограниченный LRU-кэш растровых слоёв. Единица хранения — байты готового
 * bitmap/слоя; при смене снапшота/зум-бакета/выходе из сетки ключ перестаёт совпадать,
 * а квота вытесняет самые старые записи (по умолчанию 32 МБ).
 */
class MapRasterCache(private val maxBytes: Long = 32L * 1024L * 1024L) {
    private val entries = object : LinkedHashMap<MapRasterKey, ByteArray>(16, 0.75f, true) {}
    var currentSnapshotEpoch: Int = 0
        private set

    val sizeBytes: Long get() = entries.values.sumOf { it.size.toLong() }
    val size: Int get() = entries.size

    fun put(key: MapRasterKey, bytes: ByteArray) {
        if (bytes.size.toLong() > maxBytes) return
        entries[key] = bytes
        while (sizeBytes > maxBytes) {
            val oldest = entries.entries.iterator().next()
            entries.remove(oldest.key)
        }
    }

    fun get(key: MapRasterKey): ByteArray? = entries[key]

    /** Смена снапшота/ассетов: все растры становятся недействительны. */
    fun invalidateSnapshot(newEpoch: Int) {
        currentSnapshotEpoch = newEpoch
        entries.clear()
    }

    /** Выход из видимой области сетки: удаляем записи, не попадающие в текущий бакет/сетку. */
    fun retainViewport(epoch: Int, zoomBucket: Int, gridX: Int, gridY: Int) {
        currentSnapshotEpoch = epoch
        entries.keys.removeAll { it.snapshotEpoch != epoch || it.zoomBucket != zoomBucket || it.gridX != gridX || it.gridY != gridY }
    }

    fun clear() = entries.clear()
}
