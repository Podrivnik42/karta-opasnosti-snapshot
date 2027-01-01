package ru.assistpilot.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.assistpilot.app.layers.GeoJsonValidator
import ru.assistpilot.app.layers.GeoTiffReader
import ru.assistpilot.app.layers.HgtReader
import ru.assistpilot.app.layers.HgtZipReader
import ru.assistpilot.app.layers.LayerFormat
import ru.assistpilot.app.layers.LayerType
import ru.assistpilot.app.layers.MbTilesValidator
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** JVM-тесты валидаторов импорта слоёв (MBTiles/GeoTIFF/HGT/zip/GeoJSON). */
class ImportValidatorsTest {

    private fun tempFile(name: String): File {
        val dir = File("build/test-tmp").apply { mkdirs() }
        val f = File(dir, "${System.nanoTime()}_$name")
        f.deleteOnExit()
        return f
    }

    private fun hgtBytes(cells: Int, value: Short = 100): ByteArray {
        val bytes = ByteArray(cells * cells * 2)
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        repeat(cells * cells) { bb.putShort(value) }
        return bytes
    }

    @Test
    fun hgtSizeAndNameParsing() {
        assertEquals(3601, HgtReader.cellsFromSize(3601L * 3601L * 2L))
        assertEquals(1201, HgtReader.cellsFromSize(1201L * 1201L * 2L))
        assertNull(HgtReader.cellsFromSize(1000L))
        val b = HgtReader.boundsFromName("N55E037.hgt")!!
        assertEquals(55.0, b.south, 0.0)
        assertEquals(56.0, b.north, 0.0)
        assertEquals(37.0, b.west, 0.0)
        assertEquals(38.0, b.east, 0.0)
        val sw = HgtReader.boundsFromName("S10W020.hgt")!!
        assertEquals(-11.0, sw.south, 0.0)
        assertEquals(-10.0, sw.north, 0.0)
        assertEquals(-21.0, sw.west, 0.0)
        assertEquals(-20.0, sw.east, 0.0)
        assertNull(HgtReader.boundsFromName("badname.hgt"))
    }

    @Test
    fun hgtValidationAndSampling() {
        val bytes = hgtBytes(1201)
        val res = HgtReader.validate("N55E037.hgt", bytes)
        assertTrue(res.ok)
        assertEquals(LayerType.HEIGHTS, res.type)
        assertEquals(LayerFormat.HGT, res.format)
        assertNotNull(res.bounds)
        assertFalse(HgtReader.validate("bad.hgt", bytes).ok)
        assertFalse(HgtReader.validate("N55E037.hgt", ByteArray(100)).ok)

        // Синтетический DEM: значение = номер строки + номер столбца.
        val cells = 1201
        val grid = ByteArray(cells * cells * 2)
        val bb = ByteBuffer.wrap(grid).order(ByteOrder.BIG_ENDIAN)
        for (r in 0 until cells) for (c in 0 until cells) bb.putShort((r + c).toShort())
        val tmp = tempFile("test.hgt")
        tmp.writeBytes(grid)
        try {
            val bounds = HgtReader.boundsFromName("N55E037.hgt")!!
            val dem = HgtReader.Dem(tmp, bounds, cells)
            val v = dem.elevationAt(55.5, 37.5)!!
            assertEquals(1200.0, v, 1.5)
            assertNull(dem.elevationAt(54.0, 37.5))
        } finally {
            tmp.delete()
        }
    }

    @Test
    fun hgtVoidValuesReturnNull() {
        val cells = 1201
        val grid = ByteArray(cells * cells * 2)
        val bb = ByteBuffer.wrap(grid).order(ByteOrder.BIG_ENDIAN)
        repeat(cells * cells) { bb.putShort((-32768).toShort()) }
        val tmp = tempFile("void.hgt")
        tmp.writeBytes(grid)
        try {
            val dem = HgtReader.Dem(tmp, HgtReader.boundsFromName("N55E037.hgt")!!, cells)
            assertNull(dem.elevationAt(55.5, 37.5))
        } finally {
            tmp.delete()
        }
    }

    @Test
    fun zipArrayOfHgtIsValidated() {
        val zipBytes = ByteArrayOutputStream().use { baos ->
            ZipOutputStream(baos).use { zos ->
                zos.putNextEntry(ZipEntry("N55E037.hgt"))
                zos.write(hgtBytes(1201))
                zos.closeEntry()
            }
            baos.toByteArray()
        }
        val res = HgtZipReader.validate(zipBytes)
        assertTrue(res.ok)
        assertEquals(LayerType.HEIGHTS, res.type)
        assertEquals(1, res.featureCount)
        assertEquals(55.0, res.bounds!!.south, 0.0)

        val emptyZip = ByteArrayOutputStream().use { baos ->
            ZipOutputStream(baos).use { zos ->
                zos.putNextEntry(ZipEntry("readme.txt"))
                zos.write("no hgt".toByteArray())
                zos.closeEntry()
            }
            baos.toByteArray()
        }
        assertFalse(HgtZipReader.validate(emptyZip).ok)
    }

    @Test
    fun geoJsonValidationAndZoneParsing() {
        val good = """
            {"type":"FeatureCollection","features":[
              {"type":"Feature","properties":{"name":"зона"},"geometry":{"type":"Polygon","coordinates":[[[37.6,55.7],[37.7,55.7],[37.7,55.8],[37.6,55.7]]]}},
              {"type":"Feature","properties":{},"geometry":{"type":"Point","coordinates":[82.9,55.0]}}
            ]}
        """.trimIndent()
        val res = GeoJsonValidator.validate(good)
        assertTrue(res.ok)
        assertEquals(LayerType.ZONES, res.type)
        assertEquals(LayerFormat.GEOJSON, res.format)
        assertEquals(2, res.featureCount)
        assertEquals(55.0, res.bounds!!.south, 0.0)
        assertEquals(82.9, res.bounds!!.east, 0.0)

        val zones = GeoJsonValidator.parseZones(good)
        assertEquals(1, zones.polygons.size)
        assertEquals(1, zones.points.size)
        assertEquals(55.7, zones.polygons[0][0][0].lat, 0.0)
        assertEquals(37.6, zones.polygons[0][0][0].lon, 0.0)
        assertEquals(55.0, zones.points[0].lat, 0.0)

        // Перепутанный порядок lat/lon должен отбраковываться (долгота 200° вне диапазона).
        val swapped = """{"type":"Feature","geometry":{"type":"Point","coordinates":[200.0,55.0]}}"""
        val bad = GeoJsonValidator.validate(swapped)
        assertFalse(bad.ok)
        assertTrue(bad.error.orEmpty().contains("долгота"))
        // Широта > 90° также отбраковывается.
        val badLat = GeoJsonValidator.validate("""{"type":"Feature","geometry":{"type":"Point","coordinates":[55.7,155.7]}}""")
        assertFalse(badLat.ok)
        assertTrue(badLat.error.orEmpty().contains("широта"))

        assertFalse(GeoJsonValidator.validate("{oops").ok)
        assertFalse(GeoJsonValidator.validate("""{"type":"FeatureCollection","features":[]}""").ok)
        assertFalse(GeoJsonValidator.validate("""{"type":"Bogus"}""").ok)
    }

    @Test
    fun mbTilesMetadataValidationVectorAndRaster() {
        val raster = MbTilesValidator.validateMetadata(
            mapOf("name" to "OSM растр", "format" to "png", "bounds" to "37,55,38,56", "minzoom" to "5", "maxzoom" to "16"),
            1000,
        )
        assertTrue(raster.ok)
        assertEquals("mbtiles_raster", raster.format)
        assertTrue(raster.raster)
        assertEquals(LayerType.BASE, raster.type)
        assertEquals(37.0, raster.bounds!!.west, 0.0)
        assertEquals(56.0, raster.bounds!!.north, 0.0)

        val vector = MbTilesValidator.validateMetadata(
            mapOf("name" to "OpenMapTiles", "format" to "pbf", "bounds" to "37,55,38,56", "minzoom" to "0", "maxzoom" to "14"),
            500,
        )
        assertTrue(vector.ok)
        assertEquals("mbtiles_vector", vector.format)
        assertFalse(vector.raster)

        assertFalse(MbTilesValidator.validateMetadata(mapOf("format" to "png", "bounds" to "37,55,38,56"), 10).ok)
        assertFalse(MbTilesValidator.validateMetadata(mapOf("format" to "gif", "bounds" to "37,55,38,56"), 10).ok)
        assertFalse(MbTilesValidator.validateMetadata(mapOf("format" to "png"), 10).ok)
        assertFalse(MbTilesValidator.validateMetadata(mapOf("format" to "png", "bounds" to "37,55,38,56"), 0).ok)
        assertFalse(MbTilesValidator.validateMetadata(mapOf("format" to "png", "bounds" to "37,56,38,55"), 10).ok)
    }

    @Test
    fun geoTiffMinimalDemIsParsedAndSampled() {
        // Синтетический несжатый GeoTIFF 2x2 int16, WGS-84: west=37, north=56, шаг 0.01°.
        val pixelScaleOffset = 158
        val tiepointOffset = 182
        val dataOffset = 230
        val buf = ByteBuffer.allocate(238).order(ByteOrder.LITTLE_ENDIAN)
        buf.put('I'.code.toByte()); buf.put('I'.code.toByte())
        buf.putShort(42)
        buf.putInt(8)
        // IFD
        buf.putShort(11)
        fun entry(tag: Int, type: Int, count: Long, value: Long) {
            buf.putShort(tag.toShort())
            buf.putShort(type.toShort())
            buf.putInt(count.toInt())
            if (type == 3) { // SHORT inline
                buf.putShort(value.toShort()); buf.putShort(0)
            } else {
                buf.putInt(value.toInt())
            }
        }
        entry(256, 4, 1, 2)          // width
        entry(257, 4, 1, 2)          // height
        entry(258, 3, 1, 16)         // bitsPerSample
        entry(259, 3, 1, 1)          // compression none
        entry(273, 4, 1, dataOffset.toLong()) // stripOffsets
        entry(277, 3, 1, 1)          // samplesPerPixel
        entry(278, 4, 1, 2)          // rowsPerStrip
        entry(279, 4, 1, 8)          // stripByteCounts
        entry(339, 3, 1, 2)          // sampleFormat signed int
        entry(33550, 12, 3, pixelScaleOffset.toLong()) // ModelPixelScale
        entry(33922, 12, 6, tiepointOffset.toLong())   // ModelTiepoint
        buf.putInt(0)                // next IFD
        // ModelPixelScale: 0.01, 0.01, 0
        buf.position(pixelScaleOffset)
        buf.putDouble(0.01); buf.putDouble(0.01); buf.putDouble(0.0)
        // ModelTiepoint: i,j,k,x,y,z
        buf.position(tiepointOffset)
        buf.putDouble(0.0); buf.putDouble(0.0); buf.putDouble(0.0)
        buf.putDouble(37.0); buf.putDouble(56.0); buf.putDouble(0.0)
        // Данные: [100,200;300,400]
        buf.position(dataOffset)
        buf.putShort(100); buf.putShort(200); buf.putShort(300); buf.putShort(400)
        val tmp = tempFile("test.tif")
        tmp.writeBytes(buf.array())
        try {
            val reader = GeoTiffReader(tmp)
            val res = reader.validate()
            assertTrue(res.ok)
            assertEquals(LayerType.HEIGHTS, res.type)
            assertEquals(37.0, res.bounds!!.west, 1e-9)
            assertEquals(56.0, res.bounds!!.north, 1e-9)
            assertEquals(37.02, res.bounds!!.east, 1e-9)
            assertEquals(55.98, res.bounds!!.south, 1e-9)
            val v00 = reader.elevationAt(55.995, 37.005)!!
            assertEquals(100.0, v00, 0.01)
            val v11 = reader.elevationAt(55.985, 37.015)!!
            assertEquals(400.0, v11, 0.01)
            assertNull(reader.elevationAt(50.0, 30.0))
        } finally {
            tmp.delete()
        }

        val broken = tempFile("broken.tif")
        broken.writeBytes(byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8))
        try {
            assertFalse(GeoTiffReader(broken).validate().ok)
        } finally {
            broken.delete()
        }
    }
}
