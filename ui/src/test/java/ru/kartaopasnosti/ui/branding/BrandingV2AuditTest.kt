package ru.kartaopasnosti.ui.branding

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.File
import java.util.zip.Inflater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Минимальный PNG-декодер для unit-тестов (Android JVM не содержит javax.imageio). */
private class PngImage(val width: Int, val height: Int, private val channels: Int, private val pixels: ByteArray) {
    private fun at(x: Int, y: Int, channel: Int): Int = pixels[(y * width + x) * channels + channel].toInt() and 0xFF
    fun rgb(x: Int, y: Int): Int = (at(x, y, 0) shl 16) or (at(x, y, 1) shl 8) or at(x, y, 2)
    fun alpha(x: Int, y: Int): Int = if (channels == 4) at(x, y, 3) else 255
}

private fun readPng(file: File): PngImage {
    val bytes = file.readBytes()
    val signature = byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10)
    assertTrue("${file.name}: PNG signature", bytes.copyOfRange(0, 8).contentEquals(signature))
    val input = DataInputStream(ByteArrayInputStream(bytes))
    input.skipBytes(8)
    var width = 0
    var height = 0
    var bitDepth = 0
    var colorType = 0
    var interlace = 0
    val idat = ByteArrayOutputStream()
    while (true) {
        val length = input.readInt()
        val type = String(input.readNBytes(4), Charsets.US_ASCII)
        val data = input.readNBytes(length)
        input.readInt()
        when (type) {
            "IHDR" -> {
                width = ((data[0].toInt() and 0xFF) shl 24) or ((data[1].toInt() and 0xFF) shl 16) or
                    ((data[2].toInt() and 0xFF) shl 8) or (data[3].toInt() and 0xFF)
                height = ((data[4].toInt() and 0xFF) shl 24) or ((data[5].toInt() and 0xFF) shl 16) or
                    ((data[6].toInt() and 0xFF) shl 8) or (data[7].toInt() and 0xFF)
                bitDepth = data[8].toInt() and 0xFF
                colorType = data[9].toInt() and 0xFF
                interlace = data[12].toInt() and 0xFF
            }
            "IDAT" -> idat.write(data)
            "IEND" -> break
        }
    }
    assertEquals("bitDepth", 8, bitDepth)
    assertEquals("interlace", 0, interlace)
    val channels = when (colorType) {
        2 -> 3
        6 -> 4
        else -> error("unsupported PNG colorType=$colorType")
    }
    val raw = ByteArray(width * height * channels + height)
    val inflater = Inflater()
    inflater.setInput(idat.toByteArray())
    var produced = 0
    while (!inflater.finished() && produced < raw.size) {
        val n = inflater.inflate(raw, produced, raw.size - produced)
        if (n == 0 && inflater.needsInput()) break
        produced += n
    }
    inflater.end()
    assertEquals("inflated bytes ${file.name}", raw.size, produced)
    val stride = width * channels
    val pixels = ByteArray(width * height * channels)
    var inPos = 0
    for (y in 0 until height) {
        val filter = raw[inPos++].toInt() and 0xFF
        val row = raw.copyOfRange(inPos, inPos + stride)
        inPos += stride
        val prevOffset = (y - 1) * stride
        for (x in 0 until stride) {
            val a = if (x >= channels) (pixels[y * stride + x - channels].toInt() and 0xFF) else 0
            val b = if (y > 0) (pixels[prevOffset + x].toInt() and 0xFF) else 0
            val c = if (y > 0 && x >= channels) (pixels[prevOffset + x - channels].toInt() and 0xFF) else 0
            val value = when (filter) {
                0 -> row[x].toInt() and 0xFF
                1 -> ((row[x].toInt() and 0xFF) + a) and 0xFF
                2 -> ((row[x].toInt() and 0xFF) + b) and 0xFF
                3 -> ((row[x].toInt() and 0xFF) + ((a + b) / 2)) and 0xFF
                4 -> {
                    val p = a + b - c
                    val pa = kotlin.math.abs(p - a)
                    val pb = kotlin.math.abs(p - b)
                    val pc = kotlin.math.abs(p - c)
                    val predictor = if (pa <= pb && pa <= pc) a else if (pb <= pc) b else c
                    ((row[x].toInt() and 0xFF) + predictor) and 0xFF
                }
                else -> error("unsupported PNG filter=$filter")
            }
            pixels[y * stride + x] = value.toByte()
        }
    }
    return PngImage(width, height, channels, pixels)
}

/** TZ-BRANDING-V2-5501, Шаг A: «Страж» во всех mipmap/adaptive/brand_logo/512. */
class BrandingV2AuditTest {
    private fun projectFile(relative: String): File =
        listOf(File("../$relative"), File(relative)).firstOrNull { it.exists() }
            ?: error("Не найден $relative")

    private val densities = mapOf(
        "mdpi" to (48 to 108),
        "hdpi" to (72 to 162),
        "xhdpi" to (96 to 216),
        "xxhdpi" to (144 to 324),
        "xxxhdpi" to (192 to 432),
    )

    @Test
    fun fullLauncherIconSetGeneratedFromStrazhSource() {
        for (module in listOf("app", "bootstrap")) {
            for ((density, sizes) in densities) {
                val (legacy, adaptive) = sizes
                val base = "$module/src/main/res/mipmap-$density"
                val legacyImage = readPng(projectFile("$base/ic_launcher.png"))
                val fg = readPng(projectFile("$base/ic_launcher_foreground.png"))
                val bg = readPng(projectFile("$base/ic_launcher_background.png"))
                assertEquals("$base ic_launcher", legacy, legacyImage.width)
                assertEquals(legacy, legacyImage.height)
                assertEquals("$base foreground", adaptive, fg.width)
                assertEquals(adaptive, fg.height)
                assertEquals("$base background", adaptive, bg.width)
                assertEquals(adaptive, bg.height)
                assertEquals(0x0B1121, bg.rgb(0, 0))
                assertEquals(0x0B1121, bg.rgb(adaptive - 1, adaptive - 1))
                assertEquals(0, fg.alpha(0, 0))
                var minX = adaptive
                var maxX = -1
                var redVisorPixels = 0
                for (y in 0 until adaptive) for (x in 0 until adaptive) {
                    if (fg.alpha(x, y) > 0) {
                        if (x < minX) minX = x
                        if (x > maxX) maxX = x
                    }
                    val pixel = fg.rgb(x, y)
                    val red = (pixel shr 16) and 0xFF
                    val green = (pixel shr 8) and 0xFF
                    if (red > green + 30) redVisorPixels++
                }
                assertTrue("$base foreground must contain red visor pixels", redVisorPixels > 0)
                val expectedInner = Math.round(adaptive * 0.80).toInt()
                assertEquals("$base 80% safe zone width", expectedInner, maxX - minX + 1)
                assertEquals("$base 80% safe zone left", (adaptive - expectedInner) / 2, minX)
            }
        }
        for (module in listOf("ui", "bootstrap")) {
            val logo = readPng(projectFile("$module/src/main/res/drawable-nodpi/brand_logo.png"))
            assertEquals("$module brand_logo 256", 256, logo.width)
            assertEquals(256, logo.height)
            val logoCenter = logo.rgb(128, 128)
            assertTrue(((logoCenter shr 16) and 0xFF) > ((logoCenter shr 8) and 0xFF))
        }
    }

    @Test
    fun appAndBootstrapBrandingBytesAreIdentical() {
        for ((density, _) in densities) {
            for (name in listOf("ic_launcher.png", "ic_launcher_foreground.png", "ic_launcher_background.png")) {
                val app = projectFile("app/src/main/res/mipmap-$density/$name").readBytes()
                val bootstrap = projectFile("bootstrap/src/main/res/mipmap-$density/$name").readBytes()
                assertTrue("$density/$name app == bootstrap", app.contentEquals(bootstrap))
            }
        }
        assertTrue(
            projectFile("ui/src/main/res/drawable-nodpi/brand_logo.png").readBytes()
                .contentEquals(projectFile("bootstrap/src/main/res/drawable-nodpi/brand_logo.png").readBytes()),
        )
    }

    @Test
    fun marketing512IconIsMaskable80WithBrandBackground() {
        val image = readPng(projectFile("app/src/main/res/drawable-nodpi/ic_launcher_playstore.png"))
        assertEquals(512, image.width)
        assertEquals(512, image.height)
        assertEquals(0x0B1121, image.rgb(0, 0))
        assertEquals(0x0B1121, image.rgb(511, 511))
        val center = image.rgb(256, 256)
        assertTrue(((center shr 16) and 0xFF) > ((center shr 8) and 0xFF))
    }
}
