package ru.assistpilot.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.assistpilot.app.geo.LatLon
import ru.assistpilot.app.geo.Sk42Converter
import ru.assistpilot.app.layers.LayerFormat
import ru.assistpilot.app.layers.ZONES_LAYER_DISCLAIMER
import ru.assistpilot.app.layers.ZoneCategory
import ru.assistpilot.app.layers.ZoneImportParser
import ru.assistpilot.app.offline.RadioHorizonMath
import ru.assistpilot.app.offline.RadioHorizonPalette
import java.io.File
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt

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
        assertTrue(profile.startPeaks.isNotEmpty())
        assertTrue(profile.startPeaks.all { it.altitudeM > (profile.startAltM ?: 0.0) })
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
    fun startLineIsDemOfPositioningPointConstantAndOnlyCrossingPeaksAreLabeled() {
        val start = LatLon(55.0, 82.0)
        val end1 = RadioHorizonMath.destination(start, 90.0, 10_000.0)
        val end2 = RadioHorizonMath.destination(start, 45.0, 8_000.0)
        val hillSampler: (LatLon) -> Double? = { p -> 100.0 + 250.0 * exp(-((RadioHorizonMath.distanceMeters(start, p) - 5000.0) / 700.0).pow(2)) }
        val p1 = RadioHorizonMath.buildProfile(start, end1, hillSampler, sampleCount = 180)
        val p2 = RadioHorizonMath.buildProfile(start, end2, hillSampler, sampleCount = 180)
        assertEquals(hillSampler(start) ?: -1.0, p1.startAltM ?: -1.0, 1e-9)
        assertEquals(p1.startAltM ?: -1.0, p2.startAltM ?: -1.0, 1e-9)
        assertTrue(p1.startPeaks.isNotEmpty())
        assertTrue(p1.startPeaks.all { it.altitudeM > (p1.startAltM ?: 0.0) })
        // Набор пунктира = абсолютная требуемая высота − высота старта.
        assertEquals((p1.requiredAbsoluteAltM ?: 0.0) - (p1.startAltM ?: 0.0), p1.requiredFlightAboveStartM ?: -1.0, 0.02)
        // Рельеф ниже стартовой линии: ни одной подписи «пробивающей» вершины.
        val belowSampler: (LatLon) -> Double? = { p ->
            val d = RadioHorizonMath.distanceMeters(start, p)
            if (d < 1.0) 300.0 else 200.0 + 50.0 * exp(-((d - 2500.0) / 500.0).pow(2))
        }
        val below = RadioHorizonMath.buildProfile(start, end1, belowSampler, sampleCount = 180)
        assertEquals(300.0, below.startAltM ?: -1.0, 1e-9)
        assertTrue(below.startPeaks.isEmpty())
        assertEquals("5,0 км", RadioHorizonMath.formatDistance(5000.0))
        assertEquals("985 м", RadioHorizonMath.formatDistance(985.0))
    }

    @Test
    fun sk42InverseRoundTrip() {
        val p = LatLon(55.255478, 84.299774)
        val sk = Sk42Converter.toSk42(p)
        val back = Sk42Converter.fromSk42(sk.zone, sk.xMeters, sk.yMeters)
        assertEquals(p.lat, back.lat, 2e-4)
        assertEquals(p.lon, back.lon, 2e-4)
    }

    @Test
    fun graphPaletteContrastsOnLightAndDarkMap() {
        fun luminance(argb: Long): Double {
            val r = ((argb shr 16) and 0xFF) / 255.0
            val g = ((argb shr 8) and 0xFF) / 255.0
            val b = (argb and 0xFF) / 255.0
            fun lin(c: Double) = if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
            return 0.2126 * lin(r) + 0.7152 * lin(g) + 0.0722 * lin(b)
        }
        fun contrast(a: Long, b: Long): Double {
            val la = luminance(a); val lb = luminance(b)
            val hi = maxOf(la, lb); val lo = minOf(la, lb)
            return (hi + 0.05) / (lo + 0.05)
        }
        assertTrue(contrast(RadioHorizonPalette.AXIS_BLACK, RadioHorizonPalette.TEXT_HALO) >= 10.0)
        assertTrue(contrast(RadioHorizonPalette.TEXT_HALO, RadioHorizonPalette.DARK_BG) >= 10.0)
        for (c in listOf(
            RadioHorizonPalette.AXIS_H_RED,
            RadioHorizonPalette.START_ORANGE,
            RadioHorizonPalette.HREQ_GREEN,
            RadioHorizonPalette.TERRAIN_BROWN,
        )) {
            assertTrue(contrast(c, RadioHorizonPalette.LIGHT_BG) >= 2.5)
            assertTrue(contrast(c, RadioHorizonPalette.DARK_BG) >= 2.5)
        }
        assertEquals(0xFF000000L, RadioHorizonPalette.AXIS_BLACK)
        assertEquals(0xFFE67E22L, RadioHorizonPalette.START_ORANGE)
        assertEquals(0xFF27AE60L, RadioHorizonPalette.HREQ_GREEN)
        assertEquals(0xFF8B5E3CL, RadioHorizonPalette.TERRAIN_BROWN)
        assertEquals(0xFFE53935L, RadioHorizonPalette.AXIS_H_RED)
        val backingAlpha = ((RadioHorizonPalette.PANEL_BACKING shr 24) and 0xFF).toInt()
        assertTrue(backingAlpha in 13..26) // 5–10% по ДОП-5
    }

    @Test
    fun graphColorMapFollowsAdd7Protocol() {
        // Ось L и её цифры/блок удаления — чёрные.
        assertEquals(RadioHorizonPalette.AXIS_BLACK, RadioHorizonPalette.AXIS_L_COLOR)
        assertEquals(RadioHorizonPalette.AXIS_BLACK, RadioHorizonPalette.END_LABEL_COLOR)
        // Ось H — красная.
        assertEquals(0xFFE53935L, RadioHorizonPalette.AXIS_H_COLOR)
        // Стартовая линия и цифра старта — оранжевые.
        assertEquals(RadioHorizonPalette.START_ORANGE, RadioHorizonPalette.START_LINE_COLOR)
        assertEquals(RadioHorizonPalette.START_ORANGE, RadioHorizonPalette.START_LABEL_COLOR)
        // Рельеф и подписи вершин — коричневые.
        assertEquals(RadioHorizonPalette.TERRAIN_BROWN, RadioHorizonPalette.TERRAIN_COLOR)
        assertEquals(RadioHorizonPalette.TERRAIN_BROWN, RadioHorizonPalette.PEAK_LABEL_COLOR)
        // Пунктир и высотная часть связки — зелёные.
        assertEquals(RadioHorizonPalette.HREQ_GREEN, RadioHorizonPalette.REQ_LINE_COLOR)
        assertEquals(RadioHorizonPalette.HREQ_GREEN, RadioHorizonPalette.REQ_HEIGHT_LABEL_COLOR)
        // Все цвета — из палитры, без посторонних оттенков.
        val protocol = setOf(
            RadioHorizonPalette.AXIS_L_COLOR,
            RadioHorizonPalette.AXIS_H_COLOR,
            RadioHorizonPalette.START_LINE_COLOR,
            RadioHorizonPalette.START_LABEL_COLOR,
            RadioHorizonPalette.TERRAIN_COLOR,
            RadioHorizonPalette.PEAK_LABEL_COLOR,
            RadioHorizonPalette.REQ_LINE_COLOR,
            RadioHorizonPalette.REQ_HEIGHT_LABEL_COLOR,
            RadioHorizonPalette.END_LABEL_COLOR,
            RadioHorizonPalette.TEXT_HALO,
        )
        assertEquals(6, protocol.size)
    }

    @Test
    fun pairAnnotationMatchesIndependentHorizonLimitAndVectorFixture() {
        fun independentPair(p: ru.assistpilot.app.offline.RadioHorizonResult): Pair<Double, Double> {
            val startAlt = p.startAltM!!
            val endAlt = p.endAltM!!
            val d = p.distanceM
            val terrain = p.samples.filter { it.terrainM != null }
            fun visible(droneAlt: Double): Boolean = terrain.all { s ->
                RadioHorizonMath.losHeightMeters(droneAlt, endAlt, s.distanceM, d) >= (s.terrainM ?: 0.0) - 0.001
            }
            var lo = -10_000.0
            var hi = maxOf(terrain.maxOf { it.terrainM ?: 0.0 }, endAlt) + 100.0
            var guard = 0
            while (!visible(hi) && guard < 80) {
                hi += 1000.0 * (guard + 1)
                guard++
            }
            repeat(80) {
                val mid = (lo + hi) / 2.0
                if (visible(mid)) hi = mid else lo = mid
            }
            val n = (hi - startAlt).coerceAtLeast(0.0)
            val hReq = startAlt + n
            var m = d
            for (i in 1 until p.samples.size) {
                val tCur = p.samples[i].terrainM ?: continue
                if (tCur > hReq + 0.001) {
                    val tPrev = p.samples[i - 1].terrainM
                    val xPrev = p.samples[i - 1].distanceM
                    val xCur = p.samples[i].distanceM
                    m = if (tPrev != null && tCur > tPrev) {
                        val frac = ((hReq - tPrev) / (tCur - tPrev)).coerceIn(0.0, 1.0)
                        xPrev + (xCur - xPrev) * frac
                    } else xCur
                    break
                }
            }
            return n to m
        }

        val start = LatLon(55.0, 82.0)
        val d = 1_000.0
        val end = RadioHorizonMath.destination(start, 90.0, d)
        // Высокий прицел за промежуточной вершиной: пунктир ниже вершины, M < удаления прицела.
        val sampler: (LatLon) -> Double? = { p ->
            val x = RadioHorizonMath.distanceMeters(start, p)
            if (x < 0.5) 100.0
            else 40.0 + 60.0 * exp(-(x / 120.0).pow(2)) + 460.0 * (x / d).pow(2) +
                260.0 * exp(-((x - 500.0) / 150.0).pow(2))
        }
        val profile = RadioHorizonMath.buildProfile(start, end, sampler, sampleCount = 180)
        val n = profile.requiredFlightAboveStartM
        val m = profile.requiredHorizonDistanceM
        assertNotNull(n)
        assertNotNull(m)
        assertFalse(profile.hasMissing)
        val (nInd, mInd) = independentPair(profile)
        assertEquals(nInd, n!!, 0.05)
        assertEquals(mInd, m!!, 0.001)
        assertTrue(m < d)
        val parts = RadioHorizonMath.formatRequiredPairParts(profile)
        assertNotNull(parts)
        assertEquals("+${n.roundToInt()} м", parts!!.first)
        assertEquals(" → ${RadioHorizonMath.formatDistance(m)}", parts.second)
        assertEquals(parts.first + parts.second, RadioHorizonMath.formatRequiredPair(profile))

        // Контроль по test_vectors_v01.json: берём radio_horizon_001 как эталонную дальность.
        val vectorText = file("src/test/resources/fixtures/test_vectors_v01_2027-01-01.json").readText()
        val rangeMatch = Regex("\"id\"\\s*:\\s*\"radio_horizon_001\"[\\s\\S]*?\"range_km\"\\s*:\\s*([0-9.]+)")
            .find(vectorText)
        assertNotNull(rangeMatch)
        val vectorD = rangeMatch!!.groupValues[1].toDouble() * 1000.0
        val vectorProfile = RadioHorizonMath.buildProfile(
            start,
            RadioHorizonMath.destination(start, 90.0, vectorD),
            { 100.0 },
            sampleCount = 180,
        )
        val (vnInd, vmInd) = independentPair(vectorProfile)
        assertEquals(vnInd, vectorProfile.requiredFlightAboveStartM!!, 0.05)
        assertEquals(vmInd, vectorProfile.requiredHorizonDistanceM!!, 0.001)
        assertEquals(vectorProfile.distanceM, vectorD, 1.0)
        assertEquals(
            RadioHorizonMath.formatRequiredPair(vectorProfile),
            RadioHorizonMath.formatRequiredPairParts(vectorProfile)!!.let { it.first + it.second },
        )
    }

    @Test
    fun verticalScaleIsRoundedLinearAndKeepsStartAtQuarterHeight() {
        assertEquals(1600.0, RadioHorizonMath.niceCeil(1558.0), 1e-9)
        assertEquals(600.0, RadioHorizonMath.niceCeil(575.0), 1e-9)
        assertEquals(450.0, RadioHorizonMath.niceCeil(450.0), 1e-9)
        val start = LatLon(55.0, 82.0)
        val end = RadioHorizonMath.destination(start, 90.0, 10_000.0)
        val sampler: (LatLon) -> Double? = { p ->
            100.0 + 250.0 * exp(-((RadioHorizonMath.distanceMeters(start, p) - 5000.0) / 700.0).pow(2))
        }
        val profile = RadioHorizonMath.buildProfile(start, end, sampler, sampleCount = 180)
        val scale = RadioHorizonMath.verticalScale(profile)
        assertNotNull(scale)
        val s = scale!!
        val peak = maxOf(
            profile.startAltM ?: 0.0,
            profile.startPeaks.maxOfOrNull { it.altitudeM } ?: Double.NEGATIVE_INFINITY,
            profile.requiredAbsoluteAltM ?: Double.NEGATIVE_INFINITY,
        )
        assertTrue(s.top >= peak * 1.15 - 1e-6)
        assertEquals(s.startFraction(profile.startAltM ?: 0.0), 0.25, 1e-9)
        assertEquals((profile.startAltM ?: 0.0) - (s.top - (profile.startAltM ?: 0.0)) / 3.0, s.bottom, 1e-9)
        assertTrue(s.top > s.bottom)
        // Линейность: середина диапазона ровно посередине между top и bottom.
        val mid = (s.top + s.bottom) / 2.0
        val frac = (mid - s.bottom) / (s.top - s.bottom)
        assertEquals(0.5, frac, 1e-9)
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
        assertEquals("0.1.5", BuildConfig.VERSION_NAME)
        assertEquals(6, BuildConfig.VERSION_CODE)
    }
}
