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
        val d = profile.distanceM
        val startAlt = profile.startAltM!!
        val endAlt = profile.endAltM!!
        val curve = profile.requiredCurve
        assertEquals(startAlt, curve.first().absoluteAltM, 1e-9)
        assertTrue(curve.all { abs(it.absoluteAltM - (startAlt + it.aboveStartM)) < 1e-9 })
        for (i in 1 until curve.size) {
            assertTrue(curve[i].aboveStartM + 1e-9 >= curve[i - 1].aboveStartM)
        }
        for (s in profile.samples) {
            val t = s.terrainM ?: continue
            // ДОП-17: луч из старта (start + H) к прицелу (endAlt), полная бисекция.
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
        assertTrue(backingAlpha in 56..72) // ~25% по ДОП-17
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
    fun curveOnFlatTerrainGrowsWithCurvatureAndMatchesVectorDistance() {
        val start = LatLon(55.0, 82.0)
        val vectorText = file("src/test/resources/fixtures/test_vectors_v01_2027-01-01.json").readText()
        val rangeMatch = Regex("\"id\"\\s*:\\s*\"radio_horizon_001\"[\\s\\S]*?\"range_km\"\\s*:\\s*([0-9.]+)")
            .find(vectorText)
        assertNotNull(rangeMatch)
        val vectorD = rangeMatch!!.groupValues[1].toDouble() * 1000.0
        val profile = RadioHorizonMath.buildProfile(
            start,
            RadioHorizonMath.destination(start, 90.0, vectorD),
            { 100.0 },
            sampleCount = 180,
        )
        assertFalse(profile.hasMissing)
        val curve = profile.requiredCurve
        assertEquals(180, curve.size)
        assertEquals(0.0, curve.first().aboveStartM, 1e-9)
        assertTrue(curve.all { abs(it.absoluteAltM - (100.0 + it.aboveStartM)) < 1e-9 })
        for (i in 1 until curve.size) {
            assertTrue("Кривая h_треб(d) не должна убывать", curve[i].aboveStartM + 1e-9 >= curve[i - 1].aboveStartM)
        }
        assertEquals(profile.requiredFlightAboveStartM ?: -1.0, curve.last().aboveStartM, 0.02)
        // Вектор radio_horizon_001 (82,4 км, 100 м): на плоском рельефе наклонный
        // луч к цели 100 м требует подъёма около 397 м (полная бисекция, не 78/100).
        assertEquals(397.2, curve.last().aboveStartM, 3.0)
        assertEquals(vectorD, profile.distanceM, 1.0)
        val n = profile.requiredFlightAboveStartM
        val m = profile.requiredHorizonDistanceM
        assertNotNull(n)
        assertNotNull(m)
        assertEquals(curve.last().aboveStartM, n!!, 1e-9)
        assertEquals(profile.distanceM, m!!, 1e-9)
        val parts = RadioHorizonMath.formatRequiredPairParts(profile)
        assertNotNull(parts)
        assertEquals(RadioHorizonMath.formatClimb(n), parts!!.first)
        assertEquals(" → ${RadioHorizonMath.formatDistance(m)}", parts.second)
        assertEquals(parts.first + parts.second, RadioHorizonMath.formatRequiredPair(profile))
    }

    @Test
    fun canonicalNMatchesFullSlopedBisectionForLowAndHighTarget() {
        val start = LatLon(55.0, 82.0)
        val dMax = 10_700.0
        val end = RadioHorizonMath.destination(start, 90.0, dMax)
        val lowSampler: (LatLon) -> Double? = { p ->
            val x = RadioHorizonMath.distanceMeters(start, p)
            150.0 + 10.0 * exp(-(x / 500.0).pow(2)) +
                86.0 * exp(-((x - 6800.0) / 800.0).pow(2))
        }
        val highSampler: (LatLon) -> Double? = { p ->
            val x = RadioHorizonMath.distanceMeters(start, p)
            val base = 150.0 + 10.0 * exp(-(x / 500.0).pow(2)) +
                86.0 * exp(-((x - 6800.0) / 800.0).pow(2))
            if (x > 9_500.0) base + 90.0 * (x - 9_500.0) / (dMax - 9_500.0) else base
        }
        fun independent(profile: ru.assistpilot.app.offline.RadioHorizonResult): Double {
            val startAlt = profile.startAltM!!
            val endAlt = profile.endAltM!!
            val d = profile.distanceM
            val terrain = profile.samples.filter { it.terrainM != null }
            fun visible(hAbove: Double): Boolean {
                val s0 = startAlt + hAbove
                return terrain.all { s ->
                    RadioHorizonMath.losHeightMeters(s0, endAlt, s.distanceM, d) >= (s.terrainM ?: 0.0) - 0.001
                }
            }
            var lo = -10_000.0
            var hi = terrain.maxOf { it.terrainM ?: 0.0 } + 100.0
            var guard = 0
            while (!visible(hi) && guard < 80) {
                hi += 1000.0 * (guard + 1)
                guard++
            }
            repeat(80) {
                val mid = (lo + hi) / 2.0
                if (visible(mid)) hi = mid else lo = mid
            }
            // hi — это H над стартом (visible принимает H, а не абсолютную высоту).
            return hi.coerceAtLeast(0.0)
        }
        val low = RadioHorizonMath.buildProfile(start, end, lowSampler, sampleCount = 180)
        val high = RadioHorizonMath.buildProfile(start, end, highSampler, sampleCount = 180)
        val nLow = low.requiredFlightAboveStartM!!
        val nHigh = high.requiredFlightAboveStartM!!
        // ДОП-17: N — полная бисекция наклонного луча, а не «вершина − старт».
        assertEquals(independent(low), nLow, 0.05)
        assertEquals(independent(high), nHigh, 0.05)
        assertTrue("N низкого прицела должен быть ~215–235 м, а не ~78", nLow in 215.0..235.0)
        assertTrue(abs(nLow - 78.0) > 100.0)
        assertTrue(nHigh < nLow)
        for (profile in listOf(low, high)) {
            val curve = profile.requiredCurve
            assertEquals(profile.requiredFlightAboveStartM ?: -1.0, curve.last().aboveStartM, 0.02)
            for (i in 1 until curve.size) {
                assertTrue(curve[i].aboveStartM + 1e-9 >= curve[i - 1].aboveStartM)
            }
        }
        // Кривая на [0, 6,8] у работающей вершины выше «вершина − старт + Δ(d)».
        val peak = low.startPeaks.first()
        val peakCurve = low.requiredCurve[peak.sampleIndex].aboveStartM
        val d = peak.distanceM
        val delta = d * d / (2.0 * RadioHorizonMath.K_FACTOR * RadioHorizonMath.EARTH_RADIUS_M)
        assertTrue(peakCurve >= peak.altitudeM - (low.startAltM ?: 0.0) + delta - 0.01)
        assertTrue(peakCurve <= (low.requiredFlightAboveStartM ?: 0.0) + 0.05)
    }

    @Test
    fun curveIsMonotoneAtTwoPeaksAndSecondGreenValueNotLower() {
        val start = LatLon(55.0, 82.0)
        val d = 9_000.0
        val end = RadioHorizonMath.destination(start, 90.0, d)
        val sampler: (LatLon) -> Double? = { p ->
            val x = RadioHorizonMath.distanceMeters(start, p)
            100.0 + 220.0 * exp(-((x - 3000.0) / 500.0).pow(2)) +
                150.0 * exp(-((x - 6000.0) / 500.0).pow(2))
        }
        val profile = RadioHorizonMath.buildProfile(start, end, sampler, sampleCount = 180)
        val curve = profile.requiredCurve
        for (i in 1 until curve.size) {
            assertTrue("Кривая h_треб(d) не должна убывать", curve[i].aboveStartM + 1e-9 >= curve[i - 1].aboveStartM)
        }
        val peaks = profile.startPeaks.sortedBy { it.sampleIndex }
        assertTrue(peaks.size >= 2)
        val first = peaks[0]
        val second = peaks[1]
        assertTrue(first.altitudeM > second.altitudeM)
        val firstCurve = curve[first.sampleIndex]
        val secondCurve = curve[second.sampleIndex]
        // Вторая вершина ниже первой, но кумулятивная требуемая высота — не ниже.
        assertTrue(secondCurve.aboveStartM + 1e-9 >= firstCurve.aboveStartM)
        // ДОП-16: вторая (более низкая) вершина не подписывается.
        assertEquals(1, profile.significantPeaks.size)
        assertEquals(first.sampleIndex, profile.significantPeaks[0].sampleIndex)
        assertEquals(profile.requiredFlightAboveStartM ?: -1.0, curve.last().aboveStartM, 0.02)
        // Коричневая высота вершины и зелёная цифра кривой — разные числа.
        assertTrue(abs(secondCurve.absoluteAltM - second.altitudeM) > 0.5)
        assertTrue(RadioHorizonMath.formatClimb(secondCurve.aboveStartM).startsWith("+"))
    }

    @Test
    fun significantPeaksFollowCorrectedHeightCeiling() {
        fun sequence(vararg pairs: Pair<Double, Double>): (LatLon) -> Double? {
            val start = LatLon(55.0, 82.0)
            return { p ->
                val d = RadioHorizonMath.distanceMeters(start, p)
                var h = 100.0
                for ((center, top) in pairs) {
                    val delta = abs(d - center)
                    if (delta < 400.0) h = maxOf(h, 100.0 + (top - 100.0) * (1.0 - delta / 400.0))
                }
                h
            }
        }
        val start = LatLon(55.0, 82.0)
        val end = RadioHorizonMath.destination(start, 90.0, 7_000.0)
        // «141 → 133 → 134 → 135 → 150»: работают только 141 и 150.
        val rising = RadioHorizonMath.buildProfile(
            start,
            end,
            sequence(
                2_000.0 to 141.0,
                3_000.0 to 133.0,
                4_000.0 to 134.0,
                5_000.0 to 135.0,
                6_000.0 to 150.0,
            ),
            sampleCount = 180,
        )
        val risingSig = rising.significantPeaks
        assertEquals(2, risingSig.size)
        assertEquals(141.0, risingSig[0].altitudeM, 2.5)
        assertEquals(150.0, risingSig[1].altitudeM, 2.5)
        // Инверсный случай «150 → 141»: работает только 150.
        val falling = RadioHorizonMath.buildProfile(
            start,
            end,
            sequence(2_000.0 to 150.0, 6_000.0 to 141.0),
            sampleCount = 180,
        )
        assertEquals(1, falling.significantPeaks.size)
        assertEquals(150.0, falling.significantPeaks[0].altitudeM, 2.5)
    }

    @Test
    fun rhStartBindsToCrosshairStaysConstantOnMoveAndRebindsOnReopen() {
        // ДОП-9: при включении РГ без GPS старт = DEM в текущем прицеле.
        val sampler: (LatLon) -> Double? = { p ->
            100.0 + 1000.0 * (p.lat - 55.0) + 500.0 * (p.lon - 82.0)
        }
        val crosshair1 = LatLon(55.0, 82.0)
        assertNull(RadioHorizonMath.bindingPointForHorizonOpen(true, null, crosshair1))
        assertEquals(crosshair1, RadioHorizonMath.bindingPointForHorizonOpen(false, null, crosshair1))
        val gpsFix = LatLon(54.9, 82.2)
        assertEquals(gpsFix, RadioHorizonMath.bindingPointForHorizonOpen(true, gpsFix, crosshair1))
        // ДОП-13: РГ выключен → точки нет; РГ включён → точка по правилу GPS/прицела.
        assertNull(RadioHorizonMath.startPointWhileHorizonOpen(false, false, null, crosshair1))
        assertEquals(crosshair1, RadioHorizonMath.startPointWhileHorizonOpen(true, false, null, crosshair1))
        assertNull(RadioHorizonMath.startPointWhileHorizonOpen(true, true, null, crosshair1))
        assertEquals(gpsFix, RadioHorizonMath.startPointWhileHorizonOpen(true, true, gpsFix, crosshair1))
        val targetA = RadioHorizonMath.destination(crosshair1, 90.0, 5_000.0)
        val targetB = RadioHorizonMath.destination(crosshair1, 45.0, 7_000.0)
        val pA = RadioHorizonMath.buildProfile(crosshair1, targetA, sampler, sampleCount = 180)
        assertEquals(sampler(crosshair1) ?: -1.0, pA.startAltM ?: -1.0, 1e-9)
        // Прицел движется — стартовая линия остаётся на месте.
        val pB = RadioHorizonMath.buildProfile(crosshair1, targetB, sampler, sampleCount = 180)
        assertEquals(pA.startAltM ?: -1.0, pB.startAltM ?: -1.0, 1e-9)
        // Перепривязка выкл/вкл: новый старт = DEM в новом прицеле.
        val crosshair2 = targetA
        val targetC = RadioHorizonMath.destination(crosshair2, 200.0, 6_000.0)
        val pRebind = RadioHorizonMath.buildProfile(crosshair2, targetC, sampler, sampleCount = 180)
        assertEquals(sampler(crosshair2) ?: -1.0, pRebind.startAltM ?: -1.0, 1e-9)
        assertTrue(abs((pRebind.startAltM ?: 0.0) - (pA.startAltM ?: 0.0)) > 1.0)
    }

    @Test
    fun endBlockHasDistanceRumbAndAzimuthInOrder() {
        // ДОП-10: «M км · румб N° · азимут A°».
        val start = LatLon(55.0, 82.0)
        val end = RadioHorizonMath.destination(start, 45.0, 5_000.0)
        val profile = RadioHorizonMath.buildProfile(start, end, { 100.0 }, sampleCount = 180)
        val block = RadioHorizonMath.formatEndBlock(profile)
        assertEquals("5,0 км · СВ 45° · азимут 45°", block)
        val parts = block.split(" · ")
        assertEquals(3, parts.size)
        assertEquals(RadioHorizonMath.formatDistance(profile.distanceM), parts[0])
        assertEquals(profile.bearing.display, parts[1])
        assertEquals(profile.bearing.azimuthDisplay, parts[2])
    }

    @Test
    fun curveBetweenVerticesMatchesIndependentPrefixBisection() {
        val start = LatLon(55.0, 82.0)
        val end = RadioHorizonMath.destination(start, 90.0, 9_000.0)
        val sampler: (LatLon) -> Double? = { p ->
            val x = RadioHorizonMath.distanceMeters(start, p)
            100.0 + 220.0 * exp(-((x - 3000.0) / 500.0).pow(2)) +
                150.0 * exp(-((x - 6000.0) / 500.0).pow(2))
        }
        val profile = RadioHorizonMath.buildProfile(start, end, sampler, sampleCount = 180)
        val startAlt = profile.startAltM!!
        val endAlt = profile.endAltM!!
        val M = profile.distanceM
        fun independentPrefix(index: Int): Double {
            val terrain = profile.samples.take(index + 1)
            fun visible(sAbs: Double): Boolean = terrain.all { s ->
                RadioHorizonMath.losHeightMeters(sAbs, endAlt, s.distanceM, M) >= (s.terrainM ?: 0.0) - 0.001
            }
            var lo = startAlt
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
            return (hi - startAlt).coerceAtLeast(0.0)
        }
        for (index in listOf(10, 30, 60, 90, 120, 150, 179)) {
            assertEquals(
                "Точка кривой $index должна совпадать с точной бисекцией",
                independentPrefix(index),
                profile.requiredCurve[index].aboveStartM,
                2.0,
            )
        }
    }

    @Test
    fun onMountainCurveAtPeakEqualsNAndDecompositionBalances() {
        val start = LatLon(55.0, 82.0)
        val end = RadioHorizonMath.destination(start, 90.0, 6_900.0)
        val sampler: (LatLon) -> Double? = { p ->
            val x = RadioHorizonMath.distanceMeters(start, p)
            150.0 + 10.0 * exp(-(x / 500.0).pow(2)) +
                86.0 * exp(-((x - 6800.0) / 800.0).pow(2))
        }
        val profile = RadioHorizonMath.buildProfile(start, end, sampler, sampleCount = 180)
        val n = profile.requiredFlightAboveStartM!!
        val peak = profile.startPeaks.first()
        // ДОП-18 D2a: конец кривой и N совпадают; текущий потолок — последняя работающая вершина.
        assertEquals(n, profile.requiredCurve.last().aboveStartM, 0.1)
        assertEquals(peak.sampleIndex, profile.significantPeaks.last().sampleIndex)
        val startAlt = profile.startAltM!!
        val endAlt = profile.endAltM!!
        val M = profile.distanceM
        var bestStart = Double.NEGATIVE_INFINITY
        var bestIndex = -1
        for ((i, s) in profile.samples.withIndex()) {
            val t = s.terrainM ?: continue
            val frac = s.distanceM / M
            if (frac >= 1.0 - 1e-9) continue
            val sReq = (t - endAlt * frac + RadioHorizonMath.earthSagMeters(s.distanceM, M)) / (1.0 - frac)
            if (sReq > bestStart) {
                bestStart = sReq
                bestIndex = i
            }
        }
        assertTrue(bestIndex >= 0)
        assertEquals(n, bestStart - startAlt, 0.5)
        val limiting = profile.samples[bestIndex]
        val frac = limiting.distanceM / M
        val termStart = -startAlt
        val termPeak = (limiting.terrainM ?: 0.0) / (1.0 - frac)
        val termTarget = -endAlt * frac / (1.0 - frac)
        val termCurvature = RadioHorizonMath.earthSagMeters(limiting.distanceM, M) / (1.0 - frac)
        assertEquals(n, termStart + termPeak + termTarget + termCurvature, 0.5)
    }

    @Test
    fun verticalScaleIsRoundedLinearAndKeepsStartAtQuarterHeight() {
        assertEquals(2000.0, RadioHorizonMath.niceCeil(1558.0), 1e-9)
        assertEquals(600.0, RadioHorizonMath.niceCeil(575.0), 1e-9)
        assertEquals(500.0, RadioHorizonMath.niceCeil(450.0), 1e-9)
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
    fun horizonRayStartsAtTakeoffAndClearsFrame1504() {
        // ДОП-20 финал, кадр 15:04: старт 159, вершина ~211 на 2,6 км, M=3,2 км.
        // Луч идёт из точки взлёта (159) в (M, старт+N), а не из бегунка H.
        val start = LatLon(55.0, 82.0)
        val distance = 3_200.0
        val end = RadioHorizonMath.destination(start, 90.0, distance)
        val sampler: (LatLon) -> Double? = { p ->
            val x = RadioHorizonMath.distanceMeters(start, p)
            159.0 + (180.0 - 159.0) * (x / distance) +
                35.0 * exp(-((x - 2_600.0) / 300.0).pow(2))
        }
        val profile = RadioHorizonMath.buildProfile(start, end, sampler, sampleCount = 180)
        val startAlt = profile.startAltM!!
        val n = profile.requiredFlightAboveStartM!!
        val peak = profile.startPeaks.maxByOrNull { it.altitudeM }!!
        assertTrue(abs(peak.altitudeM - 211.0) < 2.0)
        assertTrue(abs(peak.distanceM - 2_600.0) < 250.0)
        assertTrue("N кадра 15:04 должен быть около 189–200 м", n in 180.0..210.0)
        // Луч: startAlt + N * x / M; в начале — стартовая линия, в конце — старт+N.
        val atStart = startAlt + n * 0.0
        val atEnd = startAlt + n * (profile.distanceM / profile.distanceM)
        assertEquals(startAlt, atStart, 1e-9)
        assertEquals(startAlt + n, atEnd, 1e-9)
        val atPeak = startAlt + n * (peak.distanceM / profile.distanceM)
        assertTrue("Луч обязан пройти над вершиной с запасом", atPeak > peak.altitudeM + 50.0)
        // Уровень бегунка H = верхняя точка луча, но луч из неё не выходит.
        assertEquals(profile.requiredAbsoluteAltM ?: -1.0, atEnd, 1e-9)
        assertNull(profile.blockingPeak)
    }

    @Test
    fun ordinaryStateForFrame1523IgnoresNearHillIntersection() {
        // ДОП-21: кадр 15:23 — обычное состояние: пересечение луча с бугром не закрывает РГ,
        // если расчёт нашёл N (кривая учитывает все высоты до прицела).
        val start = LatLon(55.0, 82.0)
        val distance = 20_800.0
        val end = RadioHorizonMath.destination(start, 90.0, distance)
        val sampler: (LatLon) -> Double? = { p ->
            val x = RadioHorizonMath.distanceMeters(start, p)
            val base = 183.0 + (200.0 - 183.0) * (x / distance)
            base + 22.0 * exp(-((x - 2_900.0) / 300.0).pow(2)) +
                28.0 * exp(-((x - 12_000.0) / 1_000.0).pow(2))
        }
        val profile = RadioHorizonMath.buildProfile(start, end, sampler, sampleCount = 180)
        assertNotNull(profile.requiredFlightAboveStartM)
        assertNull(profile.blockingPeak)
        assertTrue(profile.startPeaks.any { it.altitudeM > 215.0 })
    }

    @Test
    fun solverFailureActivatesClosedBranchAtNearestPeak() {
        // ДОП-21: красная ветка — только при отсутствии решения (дефект/несходимость).
        val start = LatLon(55.0, 82.0)
        val end = RadioHorizonMath.destination(start, 90.0, 10_000.0)
        val sampler: (LatLon) -> Double? = { p ->
            val x = RadioHorizonMath.distanceMeters(start, p)
            if (abs(x - 3_000.0) < 500.0) 100_000_000.0 else 100.0
        }
        val profile = RadioHorizonMath.buildProfile(start, end, sampler, sampleCount = 180)
        assertNull(profile.requiredFlightAboveStartM)
        assertNotNull(profile.blockingPeak)
        assertTrue(profile.blockingPeak!!.altitudeM > 90_000_000.0)
    }

    @Test
    fun redTrajectoryGoesThroughSignificantPeaksOnlyUp() {
        val start = LatLon(55.0, 82.0)
        val end = RadioHorizonMath.destination(start, 90.0, 9_000.0)
        val sampler: (LatLon) -> Double? = { p ->
            val x = RadioHorizonMath.distanceMeters(start, p)
            100.0 + 220.0 * exp(-((x - 3000.0) / 500.0).pow(2)) +
                150.0 * exp(-((x - 6000.0) / 500.0).pow(2))
        }
        val profile = RadioHorizonMath.buildProfile(start, end, sampler, sampleCount = 180)
        val red = RadioHorizonMath.redTrajectory(profile)
        assertTrue(red.size >= 2)
        assertEquals(profile.startAltM ?: -1.0, red.first().absoluteAltM, 1e-9)
        assertEquals(profile.distanceM, red.last().distanceM, 1e-6)
        for (i in 1 until red.size) {
            assertTrue("Красная траектория не должна идти вниз", red[i].absoluteAltM + 1e-9 >= red[i - 1].absoluteAltM)
        }
        for (peak in profile.significantPeaks) {
            assertTrue(red.any { abs(it.distanceM - peak.distanceM) < 1e-6 && it.absoluteAltM >= peak.altitudeM - 1e-6 })
        }
        val green = RadioHorizonMath.greenTrajectory(profile)
        assertEquals(red.size, green.size)
        for (i in red.indices) {
            assertEquals(red[i].absoluteAltM + 20.0, green[i].absoluteAltM, 1e-9)
            assertEquals(red[i].distanceM, green[i].distanceM, 1e-9)
        }
        // Чистое поле: зелёная горизонтальна старт+20, красной траектории нет.
        val flat = RadioHorizonMath.buildProfile(start, end, { 100.0 }, sampleCount = 180)
        assertTrue(flat.significantPeaks.isEmpty())
        val flatGreen = RadioHorizonMath.greenTrajectory(flat)
        assertEquals(2, flatGreen.size)
        assertTrue(flatGreen.all { abs(it.absoluteAltM - 120.0) < 1e-9 })
    }

    @Test
    fun redTrajectoryFrame1716UsesRaySlope() {
        // ДОП-24, кадр 17:16: старт 160, пик 216 на 3,8 км, M=10,8.
        val start = LatLon(55.0, 82.0)
        val distance = 10_800.0
        val end = RadioHorizonMath.destination(start, 90.0, distance)
        val sampler: (LatLon) -> Double? = { p ->
            val x = RadioHorizonMath.distanceMeters(start, p)
            160.0 + 56.0 * exp(-((x - 3_800.0) / 400.0).pow(2))
        }
        val profile = RadioHorizonMath.buildProfile(start, end, sampler, sampleCount = 180)
        val red = RadioHorizonMath.redTrajectory(profile)
        val expected = 160.0 + (216.0 - 160.0) / 3_800.0 * 10_800.0
        assertEquals(expected, red.last().absoluteAltM, 1.0)
        val green = RadioHorizonMath.greenTrajectory(profile)
        assertEquals(red.last().absoluteAltM + 20.0, green.last().absoluteAltM, 1e-6)
        for (i in 1 until red.size) {
            assertTrue(red[i].absoluteAltM + 1e-9 >= red[i - 1].absoluteAltM)
        }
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
        assertEquals("0.1.14", BuildConfig.VERSION_NAME)
        assertEquals(15, BuildConfig.VERSION_CODE)
    }
}
