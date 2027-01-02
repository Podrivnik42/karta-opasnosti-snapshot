package ru.assistpilot.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.assistpilot.app.geo.LatLon
import ru.assistpilot.app.layers.LayerFormat
import ru.assistpilot.app.layers.ZONES_LAYER_DISCLAIMER
import ru.assistpilot.app.layers.ZoneCategory
import ru.assistpilot.app.layers.ZoneImportParser
import ru.assistpilot.app.offline.RadioHorizonMath
import java.io.File
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow

class B25WaveTest {
    private fun file(path: String): File =
        listOf(File(path), File("app-flights/$path"), File("../app-flights/$path")).firstOrNull { it.exists() }
            ?: error("Файл не найден: $path")

    private fun ibFile(path: String): File =
        listOf(File(path), File("../$path")).firstOrNull { it.exists() }
            ?: error("Файл не найден: $path")

    @Test
    fun bearingRumbAndAzimuth() {
        val start = LatLon(55.0, 82.0)
        val northEast = RadioHorizonMath.destination(start, 45.0, 5000.0)
        assertEquals(45.0, RadioHorizonMath.bearingDeg(start, northEast), 0.05)
        val nw = RadioHorizonMath.formatBearing(315.0)
        assertEquals("СЗ", nw.rumb)
        assertEquals("СЗ 45°", nw.display)
        assertEquals(315, nw.trueAzimuthDeg)
        assertEquals("азимут 315°", nw.azimuthDisplay)
        assertEquals("СВ 45°", RadioHorizonMath.formatBearing(45.0).display)
        assertEquals("В 90°", RadioHorizonMath.formatBearing(90.0).display)
        assertEquals("Ю 0°", RadioHorizonMath.formatBearing(180.0).display)
        assertEquals("З 90°", RadioHorizonMath.formatBearing(270.0).display)
        assertEquals("С 0°", RadioHorizonMath.formatBearing(0.0).display)
    }

    @Test
    fun earthCurvatureAndRefractionK4Over3() {
        val d = 10_000.0
        val x = 5_000.0
        val sagGeometric = RadioHorizonMath.earthSagMeters(x, d, k = 1.0)
        val sagRefracted = RadioHorizonMath.earthSagMeters(x, d, k = 4.0 / 3.0)
        assertEquals(0.75, sagRefracted / sagGeometric, 0.0001)
        assertEquals(100.0 - sagRefracted, RadioHorizonMath.losHeightMeters(100.0, 100.0, x, d), 1e-6)
        // плоская местность: линия рельефа прямая (все высоты равны)
        assertEquals(100.0, RadioHorizonMath.linearTerrainHeight(100.0, 100.0, 2500.0, 5000.0), 1e-9)
        assertEquals(150.0, RadioHorizonMath.linearTerrainHeight(100.0, 200.0, 2500.0, 5000.0), 1e-9)
    }

    @Test
    fun bilinearAndProfileInterpolation() {
        assertEquals(15.0, RadioHorizonMath.bilinear(0.0, 10.0, 20.0, 30.0, 0.5, 0.5), 1e-9)
        val start = LatLon(55.0, 82.0)
        val end = RadioHorizonMath.destination(start, 90.0, 5000.0)
        // линейный склон 10 м/км: 100 м на старте → 150 м на конце
        val slopeSampler: (LatLon) -> Double? = { p -> 100.0 + 0.01 * RadioHorizonMath.distanceMeters(start, p) }
        val profile = RadioHorizonMath.buildProfile(start, end, slopeSampler, sampleCount = 180)
        assertEquals(180, profile.samples.size)
        assertEquals(100.0, profile.startAltM ?: -1.0, 0.01)
        for (i in 1 until profile.samples.size) {
            val expected = 100.0 + 0.01 * profile.samples[i].distanceM
            assertEquals(expected, profile.samples[i].terrainM ?: -1.0, 0.02)
        }
        // плоская местность: рельеф прямой, гребней нет
        val flat = RadioHorizonMath.buildProfile(start, end, { 100.0 }, sampleCount = 180)
        assertTrue(flat.samples.all { abs((it.terrainM ?: -1.0) - 100.0) < 1e-6 })
        assertTrue(flat.peaks.isEmpty())
        assertNotNull(flat.requiredFlightAboveStartM)
        assertTrue((flat.requiredFlightAboveStartM ?: -1.0) >= 0.0)
    }

    @Test
    fun mountainCastsShadowAndRequiredHeightClearsIt() {
        val start = LatLon(55.0, 82.0)
        val end = RadioHorizonMath.destination(start, 90.0, 10_000.0)
        val sampler: (LatLon) -> Double? = { p ->
            val d = RadioHorizonMath.distanceMeters(start, p)
            100.0 + 250.0 * exp(-((d - 5000.0) / 700.0).pow(2))
        }
        val profile = RadioHorizonMath.buildProfile(start, end, sampler, sampleCount = 180)
        assertTrue(profile.hasShadow)
        assertTrue(profile.peaks.isNotEmpty())
        val peak = profile.peaks.maxByOrNull { it.altitudeM }!!
        assertTrue(peak.altitudeM > 300.0)
        assertTrue(abs(peak.distanceM - 5000.0) < 800.0)
        val reqAbs = profile.requiredAbsoluteAltM
        val reqAbove = profile.requiredFlightAboveStartM
        assertNotNull(reqAbs)
        assertNotNull(reqAbove)
        assertTrue(reqAbove!! > 0.0)
        val endAlt = profile.endAltM!!
        val d = profile.distanceM
        for (s in profile.samples) {
            val t = s.terrainM ?: continue
            val los = RadioHorizonMath.losHeightMeters(reqAbs!!, endAlt, s.distanceM, d)
            assertTrue(los >= t - 0.02)
        }
        val below = reqAbs!! - 2.0
        assertTrue(profile.samples.any { s ->
            val t = s.terrainM
            t != null && RadioHorizonMath.losHeightMeters(below, endAlt, s.distanceM, d) < t - 0.01
        })
    }

    @Test
    fun kmlPolygonAndMultiGeometryParsed() {
        val kml = """<?xml version="1.0" encoding="UTF-8"?>
<kml xmlns="http://www.opengis.net/kml/2.2"><Document>
<name>Тестовая зона</name>
<ExtendedData>
<Data name="type"><value>forbidden</value></Data>
<Data name="date"><value>2027-01-01</value></Data>
<Data name="source"><value>Официальный реестр</value></Data>
</ExtendedData>
<Placemark><name>Участок 1</name><Polygon>
<outerBoundaryIs><LinearRing><coordinates>
37.0,55.0,100 37.1,55.0,110 37.1,55.1,120 37.0,55.1,130 37.0,55.0,140
</coordinates></LinearRing></outerBoundaryIs>
</Polygon></Placemark></Document></kml>"""
        val result = ZoneImportParser.parse(kml, LayerFormat.KML)
        assertTrue(result.error ?: "", result.ok)
        assertEquals(1, result.geometry.polygons.size)
        assertEquals(5, result.geometry.polygons[0][0].size)
        assertEquals(55.0, result.geometry.polygons[0][0][0].lat, 1e-9)
        assertEquals(37.0, result.geometry.polygons[0][0][0].lon, 1e-9)
        assertEquals("Тестовая зона", result.meta.layerName)
        assertEquals(ZoneCategory.FORBIDDEN, result.meta.category)
        assertEquals("2027-01-01", result.meta.actualDate)
        assertEquals("Официальный реестр", result.meta.source)
        assertEquals(55.0, result.bounds!!.south, 1e-9)
        assertEquals(55.1, result.bounds!!.north, 1e-9)

        val multi = """<kml xmlns="http://www.opengis.net/kml/2.2"><Document><name>Две зоны</name><Placemark><MultiGeometry>
<Polygon><outerBoundaryIs><LinearRing><coordinates>37,55 37.1,55 37.1,55.1 37,55.1 37,55</coordinates></LinearRing></outerBoundaryIs></Polygon>
<Polygon><outerBoundaryIs><LinearRing><coordinates>38,55 38.1,55 38.1,55.1 38,55.1 38,55</coordinates></LinearRing></outerBoundaryIs></Polygon>
</MultiGeometry></Placemark></Document></kml>"""
        val multiResult = ZoneImportParser.parse(multi, LayerFormat.KML)
        assertTrue(multiResult.ok)
        assertEquals(2, multiResult.geometry.polygons.size)
        assertEquals(ZoneCategory.RESTRICTED, multiResult.meta.category)
    }

    @Test
    fun brokenKmlIsRejectedWithReason() {
        val bad = """<kml xmlns="http://www.opengis.net/kml/2.2"><Document><Placemark><Polygon><outerBoundaryIs><LinearRing><coordinates>37,abc 37.1,55 37.1,55.1</coordinates></LinearRing></outerBoundaryIs></Polygon></Placemark></Document></kml>"""
        val res = ZoneImportParser.parse(bad, LayerFormat.KML)
        assertFalse(res.ok)
        assertTrue(res.error!!.contains("KML"))
        val noPoly = """<kml xmlns="http://www.opengis.net/kml/2.2"><Document><Placemark><LineString><coordinates>37,55 38,56</coordinates></LineString></Placemark></Document></kml>"""
        val res2 = ZoneImportParser.parse(noPoly, LayerFormat.KML)
        assertFalse(res2.ok)
        assertTrue(res2.error!!.contains("Polygon"))
    }

    @Test
    fun geoJsonZonesDefaultTypeAndExplicitType() {
        val defaultJson = """{"type":"FeatureCollection","name":"Мой слой","features":[{"type":"Feature","properties":{"name":"Зона 1"},"geometry":{"type":"Polygon","coordinates":[[[37,55],[37.1,55],[37.1,55.1],[37,55.1],[37,55]]]}}]}"""
        val a = ZoneImportParser.parse(defaultJson, LayerFormat.GEOJSON)
        assertTrue(a.ok)
        assertEquals("Мой слой", a.meta.layerName)
        assertEquals(ZoneCategory.RESTRICTED, a.meta.category)
        assertEquals(1, a.geometry.polygons.size)
        val explicit = """{"type":"Feature","properties":{"type":"запретные","actual_date":"2026-12-31","source":"Реестр"},"geometry":{"type":"Polygon","coordinates":[[[37,55],[37.1,55],[37.1,55.1],[37,55.1],[37,55]]]}}"""
        val b = ZoneImportParser.parse(explicit, LayerFormat.GEOJSON)
        assertTrue(b.ok)
        assertEquals(ZoneCategory.FORBIDDEN, b.meta.category)
        assertEquals("2026-12-31", b.meta.actualDate)
        assertEquals("Реестр", b.meta.source)
        val color = """{"type":"Feature","properties":{"fill":"#FFA500"},"geometry":{"type":"Polygon","coordinates":[[[37,55],[37.1,55],[37.1,55.1],[37,55.1],[37,55]]]}}"""
        assertEquals(ZoneCategory.RESTRICTED, ZoneImportParser.parse(color, LayerFormat.GEOJSON).meta.category)
        val noPoly = """{"type":"LineString","coordinates":[[37,55],[38,56]]}"""
        assertFalse(ZoneImportParser.parse(noPoly, LayerFormat.GEOJSON).ok)
    }

    @Test
    fun zoneCategoryLabelsColorsAndDisclaimer() {
        assertEquals(ZoneCategory.RESTRICTED, ZoneCategory.default())
        assertEquals("ЗАПРЕТНЫЕ", ZoneCategory.label(ZoneCategory.FORBIDDEN))
        assertEquals("ОГРАНИЧЕННЫЕ", ZoneCategory.label(ZoneCategory.RESTRICTED))
        assertEquals("РАЗРЕШЁННЫЕ", ZoneCategory.label(ZoneCategory.ALLOWED))
        assertEquals(0xFFFF4756, ZoneCategory.colorArgb(ZoneCategory.FORBIDDEN))
        assertEquals(0xFFFFB45C, ZoneCategory.colorArgb(ZoneCategory.RESTRICTED))
        assertEquals(0xFF43DDA0, ZoneCategory.colorArgb(ZoneCategory.ALLOWED))
        assertEquals(ZoneCategory.FORBIDDEN, ZoneCategory.fromText("запретные"))
        assertEquals(ZoneCategory.ALLOWED, ZoneCategory.fromText("разрешённые"))
        assertEquals(ZoneCategory.RESTRICTED, ZoneCategory.fromText("ограниченные"))
        assertEquals(ZoneCategory.FORBIDDEN, ZoneCategory.fromColorHex("#FF0000"))
        assertEquals(ZoneCategory.ALLOWED, ZoneCategory.fromColorHex("#00AA00"))
        assertEquals(ZoneCategory.FORBIDDEN, ZoneCategory.fromKmlColor("ff0000ff"))
        assertEquals(
            "Слой информационный, НЕ заменяет официальную проверку (АИП РФ, НОТАМ, СППИ/ФСППИ, региональные запреты). Актуальность проверяй перед полётом.",
            ZONES_LAYER_DISCLAIMER,
        )
    }

    @Test
    fun launcherIconAssetsUseIbHelmetAndLabel() {
        val densities = listOf("mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi")
        for (d in densities) {
            for (name in listOf("ic_launcher_foreground.png", "ic_launcher_background.png", "ic_launcher.png", "ic_launcher_round.png")) {
                val ap = file("src/main/res/mipmap-$d/$name")
                assertTrue("нет $name в $d", ap.length() > 0)
            }
            // Правка №97: шлем и подложка АП — эталон ИБ (без встроенной надписи).
            assertTrue(file("src/main/res/mipmap-$d/ic_launcher_foreground.png").readBytes()
                .contentEquals(ibFile("app/src/main/res/mipmap-$d/ic_launcher_foreground.png").readBytes()))
            assertTrue(file("src/main/res/mipmap-$d/ic_launcher_background.png").readBytes()
                .contentEquals(ibFile("app/src/main/res/mipmap-$d/ic_launcher_background.png").readBytes()))
        }
        val adaptive = file("src/main/res/mipmap-anydpi-v26/ic_launcher.xml").readText()
        assertTrue(adaptive.contains("<adaptive-icon"))
        assertTrue(adaptive.contains("@mipmap/ic_launcher_foreground"))
        assertTrue(adaptive.contains("@mipmap/ic_launcher_background"))
        assertTrue(file("src/main/res/mipmap-anydpi-v26/ic_launcher_round.xml").exists())
        val manifest = file("src/main/AndroidManifest.xml").readText()
        assertTrue(manifest.contains("android:icon=\"@mipmap/ic_launcher\""))
        assertTrue(manifest.contains("android:roundIcon=\"@mipmap/ic_launcher_round\""))
        assertTrue(manifest.contains("android:label=\"@string/app_name\""))
        assertEquals("0.1.3", BuildConfig.VERSION_NAME)
        assertEquals(4, BuildConfig.VERSION_CODE)
    }
}
