package ru.kartaopasnosti.ui.map

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.kartaopasnosti.ui.roads.routeTtsDecision
import ru.kartaopasnosti.ui.roads.routeThreatSpeechText

class RouteCityBindingTest {
    private fun file(asset: String): File =
        listOf(File("../app/src/main/assets/$asset"), File("app/src/main/assets/$asset")).first { it.exists() }
    private fun src(path: String): String =
        listOf(File(path), File("ui/$path")).first { it.exists() }.readText(Charsets.UTF_8)
    private fun directory() = CityDirectoryCodec.decode(file("cities_russia.json").readText(Charsets.UTF_8))
    private fun roads() = FederalRoadsCodec.decode(file("federal_roads.json").readText(Charsets.UTF_8))

    @Test
    fun knownRoutesContainRequiredCitiesInRouteOrder() {
        val roads = roads(); val dir = directory()
        val m4 = roads.find("М-4")!!
        assertTrue(m4.cities.contains("Кашира"))
        assertTrue(m4.cities.contains("Домодедово"))
        assertTrue("М-4 идёт с юга на север: Кашира раньше Домодедово", m4.cities.indexOf("Кашира") < m4.cities.indexOf("Домодедово"))
        val r22 = roads.find("Р-22")!!
        assertTrue(r22.cities.contains("Борисоглебск"))
        assertEquals(r22.cities.size, r22.cities.toSet().size)
        assertTrue("ассет трасс остаётся компактным", file("federal_roads.json").length() < 500 * 1024)
        assertEquals("Кашира", nearestBoundRouteCity(m4, dir.findByName("Кашира")!!.lat, dir.findByName("Кашира")!!.lon, dir))
        assertTrue(routesForCity("Домодедово", roads).contains("М-4"))
    }

    @Test
    fun speechUsesBoundCityButKeepsLegacyFallback() {
        assertEquals(
            "Угроза на выбранной трассе М-4, город Домодедово",
            routeThreatSpeechText("М-4", "Московская область", "Домодедово"),
        )
        assertEquals(
            "Угроза на выбранной трассе Р-158, Белгородская область",
            routeThreatSpeechText("Р-158", "Белгородская область"),
        )
        val decision = routeTtsDecision(true, false, true, "М-4", "Московская область", "Домодедово")
        assertTrue(decision.allowed)
        assertEquals("Угроза на выбранной трассе М-4, город Домодедово", decision.text)
    }

    @Test
    fun eventBindingAndBadgeText() {
        val roads = roads(); val dir = directory()
        val m4 = roads.find("М-4")!!
        assertEquals("Домодедово", routeCityForEvent(m4, "Домодедово", null, dir))
        assertEquals("Домодедово", routeCityForEvent(m4, "домодедово", null, dir))
        assertEquals("М-4 · Кашира", routeBadgeText("М-4", "Кашира"))
        assertEquals("М-4", routeBadgeText("М-4", null))
    }

    @Test
    fun sourcesWireBadgeCityAndSpeechCityWithoutDuplicatingLabels() {
        val canvas = src("src/main/java/ru/kartaopasnosti/ui/map/DangerMapCanvas.kt")
        val bell = src("src/main/java/ru/kartaopasnosti/ui/alerts/BellBlinkController.kt")
        val early = src("src/main/java/ru/kartaopasnosti/ui/alerts/EarlySignalEffects.kt")
        val engine = src("src/main/java/ru/kartaopasnosti/ui/monitoring/MonitoringEngine.kt")
        val card = src("src/main/java/ru/kartaopasnosti/ui/map/CityCard.kt")
        assertTrue(canvas.contains("routeBadgeText(route.ref, nearestCity?.name)"))
        assertTrue(canvas.indexOf("drawRoadBadges(") < canvas.indexOf("visibleCityLabels(cityMarkers"))
        assertTrue(canvas.contains("placedLabels = placedLabels"))
        assertTrue(bell.contains("routeCityForEvent(event)"))
        assertTrue(early.contains("routeCityForSignal"))
        assertTrue(engine.contains("routeCityForEvent = { event ->"))
        assertTrue(engine.contains("routeCityForSignal = { signal ->"))
        assertTrue(card.contains("routesForCity(name, roads, lat, lon)"))
    }
}
