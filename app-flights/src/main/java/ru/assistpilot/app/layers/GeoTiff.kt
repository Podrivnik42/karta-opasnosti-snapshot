package ru.assistpilot.app.layers

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.Inflater
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.sqrt

/**
 * Минимальный офлайн-ридер GeoTIFF/COG для DEM (ТЗ-1 §7):
 * - классический TIFF (II/MM, magic 42), 1-я IFD;
 * - полосы (strips) и тайлы (tiles), сжатие none/DEFLATE (8, 32946);
 * - predictor 1 или 2 (целочисленные), sampleFormat uint/int/float, 8/16/32/64 бит;
 * - геопривязка ModelPixelScale+ModelTiepoint или ModelTransformation;
 * - поддерживается географическая СК WGS-84 (EPSG:4326); проективные СК отбраковываются
 *   с понятной ошибкой (честная строка валидации).
 * BigTIFF и LZW/JPEG-сжатие не поддерживаются — отбраковка с сообщением.
 */
data class GeoTiffInfo(
    val width: Int,
    val height: Int,
    val bitsPerSample: Int,
    val samplesPerPixel: Int,
    val compression: Int,
    val predictor: Int,
    val sampleFormat: Int,
    val tileWidth: Int?,
    val tileLength: Int?,
    val rowsPerStrip: Int,
    val stripOffsets: LongArray,
    val stripByteCounts: LongArray,
    val tileOffsets: LongArray,
    val tileByteCounts: LongArray,
    val west: Double,
    val north: Double,
    val scaleX: Double,
    val scaleY: Double,
    val nodata: Double?,
)

class GeoTiffReader(private val file: File) {
    private var cached: GeoTiffInfo? = null

    fun info(): GeoTiffInfo {
        cached?.let { return it }
        val parsed = parse()
        cached = parsed
        return parsed
    }

    fun validate(): ValidationResult {
        return try {
            val i = info()
            val bounds = LayerBounds(
                south = i.north - i.height * i.scaleY,
                west = i.west,
                north = i.north,
                east = i.west + i.width * i.scaleX,
            )
            if (bounds.south < -90.0 || bounds.north > 90.0 || bounds.west < -180.0 || bounds.east > 180.0) {
                return ValidationResult.fail("GeoTIFF: границы вне WGS-84 (${bounds.west}, ${bounds.south}) — вероятно, проективная СК")
            }
            val dem = i.samplesPerPixel == 1 && (i.sampleFormat == 2 || i.sampleFormat == 3 || i.bitsPerSample >= 16)
            ValidationResult(
                ok = true,
                type = if (dem) LayerType.HEIGHTS else LayerType.BASE,
                format = LayerFormat.GEOTIFF,
                bounds = bounds,
                raster = !dem,
                info = "GeoTIFF ${i.width}×${i.height}, ${i.bitsPerSample} бит, " +
                    "сжатие ${if (i.compression == 1) "нет" else "DEFLATE"}, " +
                    (if (i.tileWidth != null) "тайлы ${i.tileWidth}×${i.tileLength}" else "полосы"),
            )
        } catch (t: Throwable) {
            ValidationResult.fail("GeoTIFF: ${t.message ?: "ошибка чтения"}")
        }
    }

    /** Высота MSL в точке (билинейная интерполяция по 4 пикселям), метры. */
    fun elevationAt(lat: Double, lon: Double): Double? {
        val i = try { info() } catch (_: Throwable) { return null }
        val bounds = LayerBounds(
            south = i.north - i.height * i.scaleY, west = i.west,
            north = i.north, east = i.west + i.width * i.scaleX,
        )
        if (!bounds.contains(lat, lon)) return null
        val px = (lon - i.west) / i.scaleX - 0.5
        val py = (i.north - lat) / i.scaleY - 0.5
        val x0 = floor(px).toInt().coerceIn(0, i.width - 1)
        val y0 = floor(py).toInt().coerceIn(0, i.height - 1)
        val x1 = (x0 + 1).coerceAtMost(i.width - 1)
        val y1 = (y0 + 1).coerceAtMost(i.height - 1)
        val fx = (px - x0).coerceIn(0.0, 1.0)
        val fy = (py - y0).coerceIn(0.0, 1.0)
        val v00 = sampleAt(i, x0, y0) ?: return null
        val v10 = sampleAt(i, x1, y0) ?: v00
        val v01 = sampleAt(i, x0, y1) ?: v00
        val v11 = sampleAt(i, x1, y1) ?: v00
        return v00 * (1 - fx) * (1 - fy) + v10 * fx * (1 - fy) + v01 * (1 - fx) * fy + v11 * fx * fy
    }

    private fun sampleAt(i: GeoTiffInfo, px: Int, py: Int): Double? {
        val bytesPerSample = i.bitsPerSample / 8
        val rowBytes = i.width * i.samplesPerPixel * bytesPerSample
        val raw: ByteArray
        val indexInChunk: Int
        if (i.tileWidth != null && i.tileLength != null) {
            val tw = i.tileWidth
            val tl = i.tileLength
            val tilesAcross = ceil(i.width / tw.toDouble()).toInt()
            val tx = px / tw
            val ty = py / tl
            val idx = ty * tilesAcross + tx
            if (idx !in i.tileOffsets.indices) return null
            val expected = tw * tl * i.samplesPerPixel * bytesPerSample
            raw = decodeChunk(i, i.tileOffsets[idx], i.tileByteCounts[idx], expected, tw)
            val xIn = px - tx * tw
            val yIn = py - ty * tl
            indexInChunk = (yIn * tw + xIn) * i.samplesPerPixel * bytesPerSample
        } else {
            val rps = i.rowsPerStrip.coerceAtLeast(1)
            val strip = py / rps
            if (strip !in i.stripOffsets.indices) return null
            val rowsInStrip = minOf(rps, i.height - strip * rps)
            val expected = rowsInStrip * rowBytes
            raw = decodeChunk(i, i.stripOffsets[strip], i.stripByteCounts[strip], expected, i.width)
            val yIn = py - strip * rps
            indexInChunk = (yIn * i.width + px) * i.samplesPerPixel * bytesPerSample
        }
        if (indexInChunk + bytesPerSample > raw.size) return null
        val bb = ByteBuffer.wrap(raw).order(byteOrder)
        val value: Double = when {
            i.sampleFormat == 3 && i.bitsPerSample == 32 -> bb.getFloat(indexInChunk).toDouble()
            i.sampleFormat == 3 && i.bitsPerSample == 64 -> bb.getDouble(indexInChunk)
            i.bitsPerSample == 16 && i.sampleFormat == 2 -> bb.getShort(indexInChunk).toDouble()
            i.bitsPerSample == 16 -> (bb.getShort(indexInChunk).toInt() and 0xFFFF).toDouble()
            i.bitsPerSample == 32 && i.sampleFormat == 2 -> bb.getInt(indexInChunk).toDouble()
            i.bitsPerSample == 32 -> (bb.getInt(indexInChunk).toLong() and 0xFFFFFFFFL).toDouble()
            i.bitsPerSample == 8 -> (raw[indexInChunk].toInt() and 0xFF).toDouble()
            else -> return null
        }
        val nodata = i.nodata
        if (nodata != null && value == nodata) return null
        if (!value.isFinite()) return null
        return value
    }

    private fun decodeChunk(info: GeoTiffInfo, offset: Long, count: Long, expected: Int, chunkWidth: Int): ByteArray {
        val compressed = ByteArray(count.toInt())
        RandomAccessFile(file, "r").use { raf ->
            raf.seek(offset)
            raf.readFully(compressed)
        }
        val bytes: ByteArray = if (info.compression == 1) {
            compressed
        } else {
            val inflater = Inflater()
            inflater.setInput(compressed)
            val out = ByteArray(expected)
            var total = 0
            while (!inflater.finished() && total < expected) {
                val n = inflater.inflate(out, total, expected - total)
                if (n == 0) {
                    if (inflater.needsInput() || inflater.needsDictionary()) break
                }
                total += n
            }
            inflater.end()
            if (total < expected) out.copyOf(total) else out
        }
        if (info.predictor == 2) undoHorizontalPredictor(bytes, info, chunkWidth)
        return bytes
    }

    private fun undoHorizontalPredictor(bytes: ByteArray, info: GeoTiffInfo, chunkWidth: Int) {
        val bb = ByteBuffer.wrap(bytes).order(byteOrder)
        val bytesPerSample = info.bitsPerSample / 8
        val rowBytes = chunkWidth * bytesPerSample
        var rowStart = 0
        while (rowStart + rowBytes <= bytes.size) {
            when (info.bitsPerSample) {
                16 -> {
                    for (x in 1 until chunkWidth) {
                        val pos = rowStart + x * 2
                        val prevPos = pos - 2
                        val v = ((bb.getShort(prevPos).toInt() + bb.getShort(pos).toInt()) and 0xFFFF)
                        bb.putShort(pos, v.toShort())
                    }
                }
                32 -> {
                    for (x in 1 until chunkWidth) {
                        val pos = rowStart + x * 4
                        val prevPos = pos - 4
                        bb.putInt(pos, bb.getInt(prevPos) + bb.getInt(pos))
                    }
                }
            }
            rowStart += rowBytes
        }
    }

    private var byteOrder: ByteOrder = ByteOrder.LITTLE_ENDIAN

    private fun parse(): GeoTiffInfo {
        RandomAccessFile(file, "r").use { raf ->
            val header = ByteArray(8)
            raf.readFully(header)
            byteOrder = when {
                header[0].toInt() == 'I'.code && header[1].toInt() == 'I'.code -> ByteOrder.LITTLE_ENDIAN
                header[0].toInt() == 'M'.code && header[1].toInt() == 'M'.code -> ByteOrder.BIG_ENDIAN
                else -> throw IllegalArgumentException("не TIFF-заголовок (ожидается II/MM)")
            }
            val hb = ByteBuffer.wrap(header).order(byteOrder)
            val magic = hb.getShort(2).toInt() and 0xFFFF
            if (magic == 43) throw IllegalArgumentException("BigTIFF не поддерживается")
            if (magic != 42) throw IllegalArgumentException("некорректный TIFF magic $magic")
            val ifdOffset = hb.getInt(4).toLong() and 0xFFFFFFFFL
            raf.seek(ifdOffset)
            val countBytes = ByteArray(2)
            raf.readFully(countBytes)
            val entryCount = ByteBuffer.wrap(countBytes).order(byteOrder).short.toInt() and 0xFFFF
            val entriesBytes = ByteArray(entryCount * 12)
            raf.readFully(entriesBytes)
            val eb = ByteBuffer.wrap(entriesBytes).order(byteOrder)
            val tags = mutableMapOf<Int, TagValue>()
            repeat(entryCount) {
                val tag = eb.short.toInt() and 0xFFFF
                val type = eb.short.toInt() and 0xFFFF
                val count = eb.int.toLong() and 0xFFFFFFFFL
                val valueOrOffset = eb.int.toLong() and 0xFFFFFFFFL
                tags[tag] = readTagValue(raf, type, count, valueOrOffset)
            }
            fun longs(tag: Int): LongArray = tags[tag]?.longs ?: LongArray(0)
            fun ints(tag: Int): IntArray = longs(tag).map { it.toInt() }.toIntArray()
            fun doubles(tag: Int): DoubleArray = tags[tag]?.doubles ?: DoubleArray(0)
            fun int(tag: Int, default: Int = 0): Int = longs(tag).firstOrNull()?.toInt() ?: default

            val width = int(256)
            val height = int(257)
            if (width <= 0 || height <= 0) throw IllegalArgumentException("нет размеров изображения")
            val bits = ints(258).firstOrNull() ?: 8
            val compression = int(259, 1)
            val samples = int(277, 1)
            val rowsPerStrip = int(278, height)
            val predictor = int(317, 1)
            val sampleFormat = ints(339).firstOrNull() ?: 1
            if (compression != 1 && compression != 8 && compression != 32946) {
                throw IllegalArgumentException("сжатие TIFF $compression не поддерживается (только none/DEFLATE)")
            }
            if (predictor != 1 && predictor != 2) throw IllegalArgumentException("predictor $predictor не поддерживается")
            if (predictor == 2 && sampleFormat == 3) throw IllegalArgumentException("predictor 2 для float не поддерживается")
            if (bits !in setOf(8, 16, 32, 64)) throw IllegalArgumentException("глубина $bits бит не поддерживается")
            if (sampleFormat == 3 && bits == 16) throw IllegalArgumentException("16-битный float не поддерживается")
            val planar = int(284, 1)
            if (planar != 1) throw IllegalArgumentException("planarConfiguration=$planar не поддерживается")

            val tileWidth = ints(322).firstOrNull()
            val tileLength = ints(323).firstOrNull()
            val tileOffsets = longs(324)
            val tileByteCounts = longs(325)
            val stripOffsets = longs(273)
            val stripByteCounts = longs(279)
            if (tileWidth == null && stripOffsets.isEmpty()) throw IllegalArgumentException("нет данных тайлов/полос")

            // Геопривязка
            val scale = doubles(33550)
            val tie = doubles(33922)
            val transform = doubles(34264)
            var west: Double
            var north: Double
            var scaleX: Double
            var scaleY: Double
            if (scale.size >= 2 && tie.size >= 6) {
                scaleX = scale[0]
                scaleY = scale[1]
                west = tie[3] - tie[0] * scaleX
                north = tie[4] + tie[1] * scaleY
            } else if (transform.size >= 16) {
                scaleX = transform[0]
                scaleY = -transform[5]
                west = transform[3]
                north = transform[7]
            } else {
                throw IllegalArgumentException("нет геопривязки (ModelPixelScale/ModelTiepoint или ModelTransformation)")
            }
            if (scaleX == 0.0 || scaleY == 0.0) throw IllegalArgumentException("нулевой шаг пикселя")
            if (scaleY < 0) { scaleY = -scaleY }

            // Проективная СК? GeoKey 1024 GTModelTypeGeoKey: 1=projected, 2=geographic.
            val geoKeys = ints(34735)
            if (geoKeys.size >= 8) {
                val numKeys = geoKeys[3]
                for (k in 0 until numKeys) {
                    val base = 4 + k * 4
                    if (base + 3 >= geoKeys.size) break
                    if (geoKeys[base] == 1024 && geoKeys[base + 3] == 1) {
                        throw IllegalArgumentException("проективная СК не поддерживается — нужен GeoTIFF в WGS-84 (EPSG:4326)")
                    }
                }
            }
            val nodata = tags[42113]?.ascii?.trim()?.toDoubleOrNull()
            return GeoTiffInfo(
                width = width, height = height, bitsPerSample = bits, samplesPerPixel = samples,
                compression = compression, predictor = predictor, sampleFormat = sampleFormat,
                tileWidth = tileWidth, tileLength = tileLength, rowsPerStrip = rowsPerStrip,
                stripOffsets = stripOffsets, stripByteCounts = stripByteCounts,
                tileOffsets = tileOffsets, tileByteCounts = tileByteCounts,
                west = west, north = north, scaleX = scaleX, scaleY = scaleY, nodata = nodata,
            )
        }
    }

    private data class TagValue(
        val longs: LongArray = LongArray(0),
        val doubles: DoubleArray = DoubleArray(0),
        val ascii: String = "",
    )

    private fun readTagValue(raf: RandomAccessFile, type: Int, count: Long, valueOrOffset: Long): TagValue {
        val size = when (type) {
            1, 2 -> 1
            3 -> 2
            4 -> 4
            5 -> 8
            11 -> 4
            12 -> 8
            16 -> 8
            else -> 1
        }
        val total = size * count
        val bytes: ByteArray = if (total <= 4) {
            val b = ByteArray(4)
            ByteBuffer.wrap(b).order(byteOrder).putInt(valueOrOffset.toInt())
            b.copyOf(total.toInt())
        } else {
            val b = ByteArray(total.toInt())
            raf.seek(valueOrOffset)
            raf.readFully(b)
            b
        }
        val bb = ByteBuffer.wrap(bytes).order(byteOrder)
        return when (type) {
            1 -> TagValue(longs = LongArray(count.toInt()) { (bytes[it].toInt() and 0xFF).toLong() })
            2 -> TagValue(ascii = String(bytes, Charsets.US_ASCII))
            3 -> TagValue(longs = LongArray(count.toInt()) { (bb.getShort(it * 2).toInt() and 0xFFFF).toLong() })
            4 -> TagValue(longs = LongArray(count.toInt()) { bb.getInt(it * 4).toLong() and 0xFFFFFFFFL })
            5 -> TagValue(longs = LongArray(count.toInt()) {
                val num = bb.getInt(it * 8).toLong() and 0xFFFFFFFFL
                val den = bb.getInt(it * 8 + 4).toLong() and 0xFFFFFFFFL
                if (den == 0L) 0L else num / den
            })
            11 -> TagValue(doubles = DoubleArray(count.toInt()) { bb.getFloat(it * 4).toDouble() })
            12 -> TagValue(doubles = DoubleArray(count.toInt()) { bb.getDouble(it * 8) })
            16 -> TagValue(longs = LongArray(count.toInt()) { bb.getLong(it * 8) })
            else -> TagValue()
        }
    }
}

/** Заглушка, чтобы не тянуть лишние импорты в JVM-тестах. */
internal fun sqrtSafe(v: Double): Double = sqrt(v)
