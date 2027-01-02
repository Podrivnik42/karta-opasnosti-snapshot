package ru.assistpilot.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.assistpilot.app.geo.LatLon
import ru.assistpilot.app.offline.RadioHorizonMath
import ru.assistpilot.app.route.RouteCalc
import ru.assistpilot.app.route.RouteCalcInputs
import ru.assistpilot.app.route.RoutePlanCodec
import ru.assistpilot.app.route.RouteWaypoint
import ru.assistpilot.app.route.RouteWeather
import ru.assistpilot.app.route.SavedRoute

class RouteCalcTest {
    private data class TimeVector(
        val cMah: Double,
        val v: Double,
        val eta: Double,
        val kT: Double,
        val kH: Double,
        val pBase: Double,
        val wind: Double,
        val expectedMin: Double,
    )

    private fun inputs(
        c: Double, v: Double, eta: Double, kT: Double, kH: Double,
        pBase: Double, wind: Double,
    ) = RouteCalcInputs(
        batteryCapacityMah = c, nominalV = v, eta = eta, kT = kT, kH = kH,
        pBaseW = pBase, weather = RouteWeather(windMs = wind),
    )

    @Test
    fun timeFormulaMatchesTwentyVectors() {
        val vectors = listOf(
            TimeVector(3000.0, 11.1, 0.85, 0.8, 0.7, 150.0, 0.0, 6.3403),
            TimeVector(3000.0, 11.1, 0.85, 0.8, 0.7, 150.0, 5.0, 6.0384),
            TimeVector(3000.0, 11.1, 0.85, 0.8, 0.7, 150.0, 10.0, 5.2836),
            TimeVector(3000.0, 11.1, 0.85, 0.8, 0.7, 200.0, 0.0, 4.7552),
            TimeVector(3000.0, 11.1, 0.85, 0.8, 0.7, 200.0, 5.0, 4.5288),
            TimeVector(3000.0, 11.1, 0.85, 0.8, 0.7, 200.0, 10.0, 3.9627),
            TimeVector(3000.0, 11.1, 0.85, 0.8, 0.7, 300.0, 0.0, 3.1702),
            TimeVector(3000.0, 11.1, 0.85, 0.8, 0.7, 300.0, 5.0, 3.0192),
            TimeVector(3000.0, 11.1, 0.85, 0.8, 0.7, 300.0, 10.0, 2.6418),
            TimeVector(3000.0, 11.1, 0.85, 0.8, 0.8, 150.0, 0.0, 7.2461),
            TimeVector(3000.0, 11.1, 0.85, 0.8, 0.8, 150.0, 5.0, 6.9010),
            TimeVector(3000.0, 11.1, 0.85, 0.8, 0.8, 150.0, 10.0, 6.0384),
            TimeVector(3000.0, 11.1, 0.85, 0.8, 0.8, 200.0, 0.0, 5.4346),
            TimeVector(3000.0, 11.1, 0.85, 0.8, 0.8, 200.0, 5.0, 5.1758),
            TimeVector(3000.0, 11.1, 0.85, 0.8, 0.8, 200.0, 10.0, 4.5288),
            TimeVector(3000.0, 11.1, 0.85, 0.8, 0.8, 300.0, 0.0, 3.6230),
            TimeVector(3000.0, 11.1, 0.85, 0.8, 0.8, 300.0, 5.0, 3.4505),
            TimeVector(3000.0, 11.1, 0.85, 0.8, 0.8, 300.0, 10.0, 3.0192),
            TimeVector(3000.0, 11.1, 0.85, 0.8, 0.9, 150.0, 0.0, 8.1518),
            TimeVector(3000.0, 11.1, 0.85, 0.8, 0.9, 150.0, 5.0, 7.7637),
        )
        for ((i, t) in vectors.withIndex()) {
            val got = RouteCalc.flightTimeMinutes(inputs(t.cMah, t.v, t.eta, t.kT, t.kH, t.pBase, t.wind))
            assertEquals("vector $i", t.expectedMin, got, 0.0005)
        }
    }

    @Test
    fun airDensityStartsAt1225AndFallsMonotonically() {
        assertEquals(1.225, RouteCalc.airDensity(0.0), 1e-12)
        var prev = RouteCalc.airDensity(0.0)
        for (h in 1..100) {
            val d = RouteCalc.airDensity(h / 10.0)
            assertTrue(d < prev)
            prev = d
        }
    }

    @Test
    fun corridorIsMinSufficientAcrossSegmentsAndHasSegmentRows() {
        val start = LatLon(55.0, 82.0)
        val mid = RadioHorizonMath.destination(start, 90.0, 5_000.0)
        val end = RadioHorizonMath.destination(mid, 90.0, 5_000.0)
        val inputs = RouteCalcInputs(
            mode = "AB",
            waypoints = listOf(
                RouteWaypoint(start.lat, start.lon, "А"),
                RouteWaypoint(mid.lat, mid.lon, "Б"),
                RouteWaypoint(end.lat, end.lon, "В"),
            ),
        )
        val result = RouteCalc.calculate(inputs) { 100.0 }
        assertEquals(2, result.segments.size)
        assertEquals("А", result.segments[0].fromName)
        assertEquals("Б", result.segments[1].fromName)
        assertEquals(10.0, result.totalDistanceKm, 0.05)
        val maxSeg = result.segments.maxOf { it.requiredAltitudeM }
        assertEquals(maxSeg, result.corridorAltitudeM, 1e-9)
        assertTrue(result.segments.all { it.requiredAboveStartM.isFinite() })
    }

    @Test
    fun daringVector2to4Battery35ShowsShortage() {
        val c = RouteCalc.daringComparison(2.0, 4.0, 3.5)
        assertEquals(2.0, c.bypassDetourKm, 1e-9)
        assertEquals(0.5, c.daringShortageKm, 1e-9)
        assertTrue(c.daringWarning.contains("20–50"))
    }

    @Test
    fun weatherManualInputAndHonestPrompt() {
        val cold = RouteCalcInputs(weather = RouteWeather(temperatureC = -10.0, windMs = 0.0, observedAtMs = 1_700_000_000_000L))
        val result = RouteCalc.calculate(cold) { 100.0 }
        assertTrue(result.weatherLine.contains("данные погоды от"))
        assertNotNull(result.weatherHint)
        assertNotNull(RouteCalc.weatherConfirmText(cold))
        assertNull(RouteCalc.weatherHint(cold.copy(useWeatherCorrection = true)))
        val manual = RouteCalc.calculate(RouteCalcInputs()) { 100.0 }
        assertEquals("данные погоды: ручной ввод", manual.weatherLine)
        assertNull(manual.weatherHint)
    }

    @Test
    fun legalStringsInBothZoneStates() {
        assertEquals(
            "в связи с тем, что слой бесполётных зон не подключён, полёт может нарушать действующее законодательство РФ",
            RouteCalc.legalLine(false, false),
        )
        assertEquals("расчёт может измениться за счёт увеличения расстояния", RouteCalc.legalLine(true, true))
    }

    @Test
    fun sectorZoneReasonOnlyWhenZonesEnabled() {
        assertEquals("радио", RouteCalc.sectorReason(false, false, true, true))
        assertEquals("батарея", RouteCalc.sectorReason(false, true, true, false))
        assertNull(RouteCalc.sectorReason(false, true, true, true))
        assertEquals("зона", RouteCalc.sectorReason(true, true, true, true))
    }

    @Test
    fun radiusSectorsReturnReasonsAndZoneOnlyWhenEnabled() {
        val center = RouteWaypoint(55.0, 82.0, "Центр")
        val disabled = RouteCalc.radiusSectors(center, 2.0, sectors = 8, terrainAt = { 100.0 }, zonesEnabled = false, zoneHit = { true }, batteryRangeKm = 3.5)
        assertEquals(8, disabled.size)
        assertTrue(disabled.all { it.reason == null })
        val enabled = RouteCalc.radiusSectors(center, 2.0, sectors = 8, terrainAt = { 100.0 }, zonesEnabled = true, zoneHit = { true }, batteryRangeKm = 3.5)
        assertTrue(enabled.all { it.reason == "зона" })
        val shortBattery = RouteCalc.radiusSectors(center, 5.0, sectors = 4, terrainAt = { 100.0 }, zonesEnabled = true, zoneHit = { false }, batteryRangeKm = 3.5)
        assertTrue(shortBattery.all { it.reason == "батарея" })
    }

    @Test
    fun zonesGeometryDetectsHitAndFindsBypass() {
        val start = ru.assistpilot.app.route.RouteWaypoint(55.0, 82.0, "A")
        val end = ru.assistpilot.app.route.RouteWaypoint(55.0, 82.05, "Б")
        val midLat = 55.0
        val midLon = 82.025
        val d = 0.003
        val poly = listOf(
            listOf(
                ru.assistpilot.app.geo.LatLon(midLat - d, midLon - d),
                ru.assistpilot.app.geo.LatLon(midLat - d, midLon + d),
                ru.assistpilot.app.geo.LatLon(midLat + d, midLon + d),
                ru.assistpilot.app.geo.LatLon(midLat + d, midLon - d),
            ),
        )
        val polygons = listOf(poly)
        assertTrue(RouteCalc.pointInZones(midLat, midLon, polygons))
        assertTrue(RouteCalc.segmentHitsZones(start, end, polygons))
        val via = RouteCalc.bypassWaypoint(start, end, polygons, offsetKm = 1.5)
        assertNotNull(via)
        assertTrue(!RouteCalc.segmentHitsZones(start, via!!, polygons))
        assertTrue(!RouteCalc.segmentHitsZones(via, end, polygons))
    }

    @Test
    fun savedRouteRoundTripUpsertAndRecalculate() {
        val input = RouteCalcInputs(
            mode = "AB",
            waypoints = listOf(RouteWaypoint(55.0, 82.0, "А"), RouteWaypoint(55.0, 82.05, "Б")),
        )
        val result = RouteCalc.calculate(input) { 100.0 }
        val route = SavedRoute("r1", "Плановый маршрут", input, result, 1_700_000_000_000L)
        val list = RoutePlanCodec.upsert(emptyList(), route)
        assertEquals(1, list.size)
        val decoded = RoutePlanCodec.decode(RoutePlanCodec.encode(list))
        assertEquals("Плановый маршрут", decoded[0].name)
        assertEquals(result.corridorAltitudeM, decoded[0].result.corridorAltitudeM, 1e-9)
        val again = RouteCalc.calculate(decoded[0].inputs) { 100.0 }
        assertEquals(decoded[0].result.totalDistanceKm, again.totalDistanceKm, 1e-9)
        assertEquals(1, RoutePlanCodec.upsert(list, route.copy(name = "Новое имя")).size)
    }
}
