package ru.kartaopasnosti.ui.map

import kotlin.math.floor
import kotlin.math.pow

/**
 * Правка 24 / Д-20.6: растровый слой — экранный bitmap в базовом масштабе
 * зум-бакета плюс поля [RASTER_OVERSCAN_PX] вокруг viewport. Поля нужны,
 * чтобы сдвиг/зум внутри одной ячейки не открывал край bitmap.
 */
const val RASTER_OVERSCAN_PX: Int = 96

/**
 * Шаг мировой сетки в пикселях базового масштаба бакета. При худшем k = 1
 * (текущий zoom ровно на нижней границе бакета) половина шага (92 px)
 * укладывается в поле 96 px; при k > 1 запас только растёт.
 */
const val RASTER_GRID_STEP_PX: Double = 184.0

/** Ключ растрового слоя: снимок × уровень зума (бакет 0.5) × позиция сетки. */
data class MapRasterKey(
    val snapshotEpoch: Int,
    val zoomBucket: Int,
    val gridX: Int,
    val gridY: Int,
)

fun rasterZoomBucket(logZoom: Float): Int = floor(logZoom * 2f).toInt()

fun rasterGridKey(centerX: Double, centerY: Double, cellWorld: Double = 4.0): Pair<Int, Int> =
    floor(centerX / cellWorld).toInt() to floor(centerY / cellWorld).toInt()

/** Нижняя граница логарифмического зума для бакета [rasterZoomBucket]. */
fun rasterBaseLogZoom(zoomBucket: Int): Float = zoomBucket.coerceAtLeast(0) / 2f

/**
 * Мировой размер ячейки сетки для бакета: шаг в пикселях базового масштаба
 * переводится в мировые единицы через overviewScale * 2^(baseLogZoom).
 */
fun rasterCellWorld(zoomBucket: Int, overviewScale: Double): Double {
    val baseScale = overviewScale * 2.0.pow(rasterBaseLogZoom(zoomBucket).toDouble())
    return RASTER_GRID_STEP_PX / baseScale
}

/**
 * Индекс ячейки для текущего центра. Нулевой бакет — обзор всей страны:
 * его базовый bitmap покрывает весь мир, поэтому ключ сетки фиксирован.
 */
fun rasterGridFor(
    zoomBucket: Int,
    centerX: Double,
    centerY: Double,
    overviewScale: Double,
): Pair<Int, Int> {
    if (zoomBucket <= 0) return 0 to 0
    return rasterGridKey(centerX, centerY, rasterCellWorld(zoomBucket, overviewScale))
}

/**
 * Каноническая base-pose для ключа растра. Бакет 0 центрируется по миру
 * (вся Россия уже в кадре), остальные — по центру своей ячейки.
 */
fun rasterBasePose(
    zoomBucket: Int,
    centerX: Double,
    centerY: Double,
    overviewScale: Double,
    worldBounds: MapBounds,
): CameraPose {
    val baseLogZoom = rasterBaseLogZoom(zoomBucket)
    if (zoomBucket <= 0) {
        return CameraPose(worldBounds.centerX, worldBounds.centerY, baseLogZoom)
    }
    val cellWorld = rasterCellWorld(zoomBucket, overviewScale)
    val (gridX, gridY) = rasterGridKey(centerX, centerY, cellWorld)
    return CameraPose(
        centerX = (gridX + 0.5) * cellWorld,
        centerY = (gridY + 0.5) * cellWorld,
        logZoom = baseLogZoom,
    )
}

/** Аффинная трансформация base-bitmap (с полями) в экран текущей позы. */
data class RasterFrameTransform(
    val scale: Float,
    val translationX: Float,
    val translationY: Float,
)

fun rasterFrameTransform(
    basePose: CameraPose,
    currentPose: CameraPose,
    overviewScale: Double,
    width: Float,
    height: Float,
): RasterFrameTransform {
    val baseScale = overviewScale * 2.0.pow(basePose.logZoom.toDouble())
    val currentScale = overviewScale * 2.0.pow(currentPose.logZoom.toDouble())
    val scale = currentScale / baseScale
    return RasterFrameTransform(
        scale = scale.toFloat(),
        translationX = (width / 2.0 * (1.0 - scale) + (basePose.centerX - currentPose.centerX) * currentScale).toFloat(),
        // Экранная ось Y противоположна мировой: сдвиг камеры вверх двигает карту вниз.
        translationY = (height / 2.0 * (1.0 - scale) + (currentPose.centerY - basePose.centerY) * currentScale).toFloat(),
    )
}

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
