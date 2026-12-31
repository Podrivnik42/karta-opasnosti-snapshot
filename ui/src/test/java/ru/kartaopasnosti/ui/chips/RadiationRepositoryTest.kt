package ru.kartaopasnosti.ui.chips

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RadiationRepositoryTest {
    private fun fixture(): String =
        listOf(File("../tests/fixtures/feerc_getdata_2026-12-31_24h.json"), File("tests/fixtures/feerc_getdata_2026-12-31_24h.json"))
            .first { it.exists() }.readText()

    @Test
    fun parsesRealFeercSampleAndFreshnessIsLastMeasurement() {
        val bg = RadiationParser.parse(fixture(), 1000L)
        assertNotNull(bg)
        bg!!
        assertEquals("31.12.2026 09:00", bg.measuredAt)
        assertEquals("Росгидромет (ФИАЦ)", bg.source)
        assertTrue(bg.stats.count >= 300)
        assertEquals(5.0, bg.stats.minMkr, 0.001)
        assertEquals(19.0, bg.stats.maxMkr, 0.001)
        assertEquals(12.0, bg.stats.medianMkr, 0.001)
        assertEquals(0, bg.stats.aboveNorm)
        assertEquals(0.30, bg.normalLimitUsvH, 0.001)
        val adler = bg.posts.first { it.name == "Адлер" }
        assertEquals(9.0, adler.valueMkrH, 0.001)
        assertEquals(0.09, adler.valueUsvH, 0.001)
    }

    @Test
    fun emptyOrBrokenSourceDoesNotInventData() {
        assertNull(RadiationParser.parse("{\"status\":1,\"data\":[]}", 1L))
        assertNull(RadiationParser.parse("not json", 1L))
        assertNull(RadiationParser.parse("{\"status\":-1}", 1L))
    }

    @Test
    fun cityRadiusUsesCoordinatesAndHonestNearestFallback() {
        val bg = RadiationParser.parse(fixture(), 1L)!!
        val city = WeatherCity("n54", "Новосибирск", 55.03, 82.92, "RU-NVS")
        val near = nearbyRadiation(city, bg)
        assertTrue(near.isNotEmpty())
        assertTrue(near.all { it.distanceKm <= RADIATION_DEFAULT_RADIUS_KM })
        assertEquals("Огурцово", nearestRadiation(city, bg)?.post?.name)
        val far = WeatherCity("far", "Крайний Север", 80.0, 100.0, "RU-KYA")
        assertTrue(nearbyRadiation(far, bg).isEmpty())
        assertNotNull(nearestRadiation(far, bg))
        assertTrue(haversineKm(55.03, 82.92, 55.03, 82.92) == 0.0)
    }
}
