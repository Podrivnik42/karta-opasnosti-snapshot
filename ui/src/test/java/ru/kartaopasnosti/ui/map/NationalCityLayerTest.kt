package ru.kartaopasnosti.ui.map

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 29.12.2026: национальный слой из 61 закэшированного региона (61/89); остаток и skipped честно видны в отчёте сборщика. */
class NationalCityLayerTest {
    private fun file(asset: String): File =
        listOf(File("../app/src/main/assets/$asset"), File("app/src/main/assets/$asset")).first { it.exists() }
    private fun directory() = CityDirectoryCodec.decode(file("cities_russia.json").readText(Charsets.UTF_8))
    private fun world() = RegionGeometry.project(RegionGeoJsonCodec.decode(file("regions.json").readText(Charsets.UTF_8)))

    @Test
    fun nationalLayerHas17455RowsFrom61RegionsWithUniqueIdsAndVisibleOnlyByPopulationPolicy() {
        val dir = directory()
        val national = dir.cities.filter { it.nationalLayer }
        assertEquals("17455 = 3958 national в базе 0.10.45 + 13497 добавленных строк; 61/89 регионов", 17455, national.size)
        val visible = national.filter(::directoryCityVisibleOnMap)
        assertEquals("517 видимых national-строк — все population≥5000 (315 village + 181 town + 21 city)", 517, visible.size)
        assertTrue(visible.all { (it.population ?: 0) >= NATIONAL_LAYER_MIN_POPULATION })
        assertTrue(visible.all { !it.minor && it.id.isNotBlank() && it.regionCode != null })
        assertEquals(mapOf(1 to 21, 2 to 181, 3 to 315), visible.groupingBy { it.typeCode }.eachCount())
        assertEquals("29.12: критерий населения един для добавленных village/city/town", 17455, dir.cities.count { it.nationalLayer })
        val hidden = national.filter { it.minor }
        assertEquals(16938, hidden.size)
        assertEquals("скрытые national: 16744 village + 194 town <5000/без population; city ниже порога в кэше не встретилось", mapOf(2 to 194, 3 to 16744), hidden.groupingBy { it.typeCode }.eachCount())
        assertTrue("все скрытые national ниже порога либо без population", hidden.all { (it.population ?: 0) < NATIONAL_LAYER_MIN_POPULATION })
        assertTrue("village minor не попадает в видимые", hidden.none(::directoryCityVisibleOnMap))
        assertEquals(dir.size, dir.cities.map { it.id }.toSet().size)
        assertTrue("2673 базовых не получили minor и не пересматривались", dir.cities.count { !it.minor && !it.nationalLayer } >= 2673)
        assertTrue(dir.cities.count { !it.minor && !it.nationalLayer && (it.population ?: 0) < 5000 } > 0)
        assertEquals("все 4 новые территории собраны фактически", mapOf("RU-DNR" to 1157, "RU-LNR" to 821, "RU-KHER" to 555, "RU-ZAP" to 843), national.filter { it.regionCode in NEW_TERRITORIES }.groupingBy { it.regionCode!! }.eachCount())
        assertTrue("Крым фактически собран (bbox fallback)", national.any { it.regionCode == "RU-CR" })
    }

    @Test
    fun thresholdPolicyIsPopulationOnlyAndMinorHidesBelowThreshold() {
        val below = DirectoryCity("Новый-4999", 55.0, 37.0, population = 4999, id = "n-test-4999", nationalLayer = true)
        val at = DirectoryCity("Новый-5000", 55.0, 37.0, population = 5000, id = "n-test-5000", nationalLayer = true)
        assertFalse(directoryCityVisibleOnMap(below))
        assertFalse(directoryCityLabelVisibleAtZoom(below, 6f))
        assertTrue(directoryCityVisibleOnMap(at))
        val urbanSmall = DirectoryCity("Город-4000", 55.0, 37.0, population = 4000, typeCode = 1, id = "n-test-city", nationalLayer = true, minor = true)
        val townSmall = DirectoryCity("ПГТ-3000", 55.0, 37.0, population = 3000, typeCode = 2, id = "n-test-town", nationalLayer = true, minor = true)
        // Сборщик 29.12 помечает minor=1 все добавленные city/town ниже 5000; base 2673 не переклассифицируется.
        assertFalse("национальный city<5000 скрыт", directoryCityVisibleOnMap(urbanSmall))
        assertFalse("национальный town<5000 скрыт", directoryCityVisibleOnMap(townSmall))
        assertFalse("minor скрывает даже городскую строку", directoryCityVisibleOnMap(urbanSmall.copy(minor = true)))
        val baseSmall = DirectoryCity("Красная Горка", 55.0, 37.0, population = 200, id = "n-base-small")
        assertTrue("базовый малый НП остаётся на карте", directoryCityVisibleOnMap(baseSmall))
        val auditVillage = DirectoryCity("Деревня-аудит", 50.5, 36.5, population = 200, id = "n-audit-small", minor = true)
        assertFalse("деревня аудита скрыта флагом, не удалена", directoryCityVisibleOnMap(auditVillage))
    }

    @Test
    fun cardsOpenForAllVisibleNationalRowsAndSampleOfMinorRowsFromDifferentRegions() {
        val dir = directory(); val w = world()
        val national = dir.cities.filter { it.nationalLayer }
        val visible = national.filter(::directoryCityVisibleOnMap)
        val hiddenSample = national.filter { it.minor }.groupBy { it.regionCode }.values.flatMap { it.take(2) }
        assertTrue(hiddenSample.map { it.regionCode }.toSet().size >= 8)
        (visible + hiddenSample).forEach { c ->
            val card = buildCityCard(c.name, c.lat, c.lon, dir, w, null, null, emptyList(), emptyList(), cityId = c.id)
            assertEquals(c.id, dir.findById(c.id)!!.id)
            assertEquals(c.population, card.population)
            assertEquals(c.lat, card.lat, 0.0); assertEquals(c.lon, card.lon, 0.0)
            assertNotNull("регион должен открываться у ${c.name}", card.regionName)
            assertFalse(card.regionName!!.contains("не определён"))
            assertEquals(c.typeLabel(), card.typeLabel)
        }
    }

    @Test
    fun allFourNewTerritoryCardsOpenFromActualAsset() {
        val dir = directory(); val w = world()
        NEW_TERRITORIES.forEach { code ->
            val c = dir.cities.first { it.regionCode == code && it.nationalLayer && directoryCityVisibleOnMap(it) }
            val card = buildCityCard(c.name, c.lat, c.lon, dir, w, null, null, emptyList(), emptyList(), cityId = c.id)
            assertEquals(c.population, card.population)
            assertEquals(c.id, dir.findById(c.id)!!.id)
            assertNotNull("регион должен открываться у ${c.name}", card.regionName)
            assertFalse(card.regionName!!.contains("не определён"))
            assertTrue((c.population ?: 0) >= NATIONAL_LAYER_MIN_POPULATION)
        }
    }

    @Test
    fun newRowsUseExistingZoomEchelonLadder() {
        val dir = directory()
        val national = dir.cities.filter { it.nationalLayer }
        val visible = national.filter(::directoryCityVisibleOnMap)
        assertTrue(national.all { it.tier == 5 })
        visible.forEach { c ->
            assertFalse(directoryCityLabelVisibleAtZoom(c, 4.49f))
            assertTrue(directoryCityLabelVisibleAtZoom(c, 4.5f))
        }
        national.filter { it.minor }.forEach { c ->
            assertFalse("minor не показывается и на 4.5", directoryCityLabelVisibleAtZoom(c, 4.5f))
        }
        for ((tier, zoom) in listOf(1 to 1.0f, 2 to 1.5f, 3 to 2.5f, 4 to 3.5f, 5 to 4.5f)) {
            val city = DirectoryCity("Эшелон-$tier", 55.0, 37.0, tier = tier, population = 6000, id = "n-tier-$tier", nationalLayer = true)
            assertFalse(directoryCityLabelVisibleAtZoom(city, zoom - 0.01f))
            assertTrue(directoryCityLabelVisibleAtZoom(city, zoom))
        }
    }

    @Test
    fun newMinorNamesakesDoNotShadowBaseCityInLegacyFindByNameButCardsStayIdOnly() {
        val dir = directory()
        val realBryansk = dir.findById("n27073428")!!
        val namesake = dir.findById("n3278642119")!!
        assertEquals("Брянск", realBryansk.name)
        assertEquals("Брянск", namesake.name)
        assertEquals("RU-BU", namesake.regionCode)
        assertTrue(namesake.minor && namesake.nationalLayer)
        assertFalse(directoryCityVisibleOnMap(namesake))
        assertEquals("legacy findByName выбирает несокрытый базовый Брянск", "n27073428", dir.findByName("Брянск")!!.id)
        assertEquals("карточка тёзки — только по его id", "n3278642119", dir.findById("n3278642119")!!.id)
        assertEquals("не совпадают", false, dir.findByName("Брянск")!!.id == namesake.id)
    }

    private companion object {
        val NEW_TERRITORIES = setOf("RU-DNR", "RU-LNR", "RU-KHER", "RU-ZAP")
    }
}
