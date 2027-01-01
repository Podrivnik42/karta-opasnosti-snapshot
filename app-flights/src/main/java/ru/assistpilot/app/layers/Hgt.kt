package ru.assistpilot.app.layers

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipInputStream
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** Информация о HGT: сетка (3601/1201) и географические границы тайла. */
data class HgtInfo(val cells: Int, val bounds: LayerBounds)

object HgtReader {
    // Стандартные имена: N55E037.hgt (градусы) или N55E037? с минутами: N55E037 → lat=55°, lon=37°.
    private val nameRegex = Regex("([NS])(\\d{2})(\\d{2})?([EW])(\\d{3})(\\d{2})?", RegexOption.IGNORE_CASE)

    /** Границы тайла из имени файла вида N55E037.hgt. */
    fun boundsFromName(fileName: String): LayerBounds? {
        val base = fileName.substringAfterLast('/').substringAfterLast('\\')
        val m = nameRegex.find(base) ?: return null
        val ns = m.groupValues[1].uppercase()
        val latMin = m.groupValues[3].ifBlank { "0" }.toInt()
        val latDeg = m.groupValues[2].toInt() + latMin / 60.0
        val ew = m.groupValues[4].uppercase()
        val lonMin = m.groupValues[6].ifBlank { "0" }.toInt()
        val lonDeg = m.groupValues[5].toInt() + lonMin / 60.0
        val south = if (ns == "N") latDeg else -(latDeg + 1.0)
        val north = if (ns == "N") latDeg + 1.0 else -latDeg
        val west = if (ew == "E") lonDeg else -(lonDeg + 1.0)
        val east = if (ew == "E") lonDeg + 1.0 else -lonDeg
        return LayerBounds(south = south, west = west, north = north, east = east)
    }

    fun cellsFromSize(sizeBytes: Long): Int? {
        if (sizeBytes <= 0 || sizeBytes % 2 != 0L) return null
        val cells = kotlin.math.sqrt((sizeBytes / 2).toDouble()).toInt()
        if (cells * cells * 2L != sizeBytes) return null
        return if (cells == 3601 || cells == 1201) cells else null
    }

    /** Валидация HGT: размер сетки, имя/границы, выборка значений (диапазон высот). */
    fun validate(fileName: String, bytes: ByteArray): ValidationResult {
        val cells = cellsFromSize(bytes.size.toLong())
            ?: return ValidationResult.fail("HGT: размер файла ${bytes.size} Б не соответствует сетке 3601×3601 или 1201×1201")
        val bounds = boundsFromName(fileName)
            ?: return ValidationResult.fail("HGT: имя '$fileName' не содержит координат (ожидается вид N55E037.hgt)")
        // Проверка выборки значений: int16 big-endian, допустимые высоты или void -32768.
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        val sampleOffsets = listOf(0, (cells - 1), (cells * (cells - 1)), (cells * cells - 1))
        var minVal = Int.MAX_VALUE
        var maxVal = Int.MIN_VALUE
        for (pos in sampleOffsets) {
            val v = buf.getShort(pos * 2).toInt()
            if (v == -32768) continue
            if (v < -1000 || v > 9000) {
                return ValidationResult.fail("HGT: значение высоты $v в точке выборки вне разумного диапазона")
            }
            minVal = min(minVal, v)
            maxVal = max(maxVal, v)
        }
        return ValidationResult(
            ok = true,
            type = LayerType.HEIGHTS,
            format = LayerFormat.HGT,
            bounds = bounds,
            info = "HGT ${cells}×${cells}, высоты ${if (minVal == Int.MAX_VALUE) "void" else "$minVal…$maxVal м"}",
        )
    }

    /** Сэмплер DEM по HGT-файлу (билинейная интерполяция, ТЗ-1 §6). */
    class Dem(private val file: File, private val bounds: LayerBounds, private val cells: Int) {
        /** Высота над уровнем моря (MSL), метры; null — вне тайла/void. */
        fun elevationAt(lat: Double, lon: Double): Double? {
            if (!bounds.contains(lat, lon)) return null
            val rowF = (bounds.north - lat) / (bounds.north - bounds.south) * (cells - 1)
            val colF = (lon - bounds.west) / (bounds.east - bounds.west) * (cells - 1)
            val r0 = floor(rowF).toInt().coerceIn(0, cells - 1)
            val c0 = floor(colF).toInt().coerceIn(0, cells - 1)
            val r1 = (r0 + 1).coerceAtMost(cells - 1)
            val c1 = (c0 + 1).coerceAtMost(cells - 1)
            val fr = rowF - r0
            val fc = colF - c0
            val v00 = read(r0, c0) ?: return null
            val v10 = read(r1, c0) ?: v00
            val v01 = read(r0, c1) ?: v00
            val v11 = read(r1, c1) ?: v00
            return (v00 * (1 - fr) * (1 - fc) + v10 * fr * (1 - fc) + v01 * (1 - fr) * fc + v11 * fr * fc)
        }

        private fun read(row: Int, col: Int): Double? {
            return try {
                RandomAccessFile(file, "r").use { raf ->
                    raf.seek(((row.toLong() * cells) + col) * 2L)
                    val b0 = raf.read()
                    val b1 = raf.read()
                    if (b0 < 0 || b1 < 0) return null
                    val v = ((b0 shl 8) or b1).toShort().toInt()
                    if (v == -32768) null else v.toDouble()
                }
            } catch (_: Throwable) {
                null
            }
        }
    }
}

/** Проверка zip-массива HGT: внутри только .hgt допустимых сеток. */
object HgtZipReader {
    data class Entry(val name: String, val sizeBytes: Long)

    fun listEntries(bytes: ByteArray): Pair<List<Entry>, List<String>> {
        val entries = mutableListOf<Entry>()
        val errors = mutableListOf<String>()
        try {
            ZipInputStream(bytes.inputStream()).use { zis ->
                var e = zis.nextEntry
                while (e != null) {
                    if (!e.isDirectory && e.name.lowercase().endsWith(".hgt")) {
                        // читаем поток, чтобы узнать фактический размер
                        var total = 0L
                        val tmp = ByteArray(64 * 1024)
                        while (true) {
                            val n = zis.read(tmp)
                            if (n < 0) break
                            total += n
                        }
                        val cells = HgtReader.cellsFromSize(total)
                        if (cells == null) {
                            errors += "${e.name}: размер $total Б не сетка HGT"
                        } else if (HgtReader.boundsFromName(e.name) == null) {
                            errors += "${e.name}: имя без координат"
                        } else {
                            entries += Entry(e.name, total)
                        }
                    }
                    e = zis.nextEntry
                }
            }
        } catch (t: Throwable) {
            errors += "ZIP повреждён: ${t.message}"
        }
        if (entries.isEmpty() && errors.isEmpty()) errors += "ZIP: не найдено ни одного .hgt"
        return entries to errors
    }

    fun validate(bytes: ByteArray): ValidationResult {
        val (entries, errors) = listEntries(bytes)
        if (entries.isEmpty()) return ValidationResult.fail(errors.firstOrNull() ?: "ZIP: нет файлов HGT")
        if (errors.isNotEmpty()) return ValidationResult.fail(errors.first())
        val bounds = entries.mapNotNull { HgtReader.boundsFromName(it.name) }.reduceOrNull { a, b ->
            LayerBounds(
                south = min(a.south, b.south), west = min(a.west, b.west),
                north = max(a.north, b.north), east = max(a.east, b.east),
            )
        }
        return ValidationResult(
            ok = true,
            type = LayerType.HEIGHTS,
            format = LayerFormat.HGT,
            bounds = bounds,
            info = "ZIP HGT: файлов ${entries.size}, суммарно ${entries.sumOf { it.sizeBytes }} Б",
            featureCount = entries.size,
        )
    }
}

/** Terrarium-кодировка DEM-тайлов (Regional DEM): высота = R*256 + G + B/256 − 32768. */
fun terrariumElevation(r: Int, g: Int, b: Int): Double = r * 256.0 + g + b / 256.0 - 32768.0
