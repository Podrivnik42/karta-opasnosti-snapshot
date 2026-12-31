package ru.kartaopasnosti.ui.map

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 0.10.44 Task 0: identity is OSM id, never a display name. */
class CityIdentityTest {
    private fun file(asset: String): File =
        listOf(File("../app/src/main/assets/$asset"), File("app/src/main/assets/$asset")).first { it.exists() }
    private fun src(path: String): String =
        listOf(File(path), File("ui/$path")).first { it.exists() }.readText(Charsets.UTF_8)
    private fun directory() = CityDirectoryCodec.decode(file("cities_russia.json").readText(Charsets.UTF_8))
    private fun world() = RegionGeometry.project(RegionGeoJsonCodec.decode(file("regions.json").readText(Charsets.UTF_8)))
    private fun roads() = FederalRoadsCodec.decode(file("federal_roads.json").readText(Charsets.UTF_8))

    @Test
    fun decoderKeepsSameNameRowsAndCollapsesOnlyDuplicateIds() {
        val text = """
            {"cities":[
              {"id":"n1","n":"Одноимённый","lat":50.0,"lon":36.0,"p":100},
              {"id":"n2","n":"Одноимённый","lat":55.0,"lon":55.0,"p":200},
              {"id":"n1","n":"Подменная строка","lat":1.0,"lon":2.0},
              {"id":"","n":"Без id","lat":3.0,"lon":4.0}
            ]}
        """.trimIndent()
        val dir = CityDirectoryCodec.decode(text)
        assertEquals("дедуп только по id; одинаковые имена — разные строки", 2, dir.size)
        assertEquals(listOf("n1", "n2"), dir.cities.map { it.id })
        assertEquals(listOf(100, 200), dir.cities.map { it.population })
        assertNull("строка без id не принимается", dir.findById(""))
    }

    @Test
    fun existingDirectoryRowsAllHaveUniqueOsmIds() {
        val dir = directory()
        assertTrue("базовый справочник и аудит Белгородчины не потеряны", dir.size >= 4151)
        assertTrue(dir.cities.all { it.id.isNotBlank() })
        assertEquals("дублей id нет", dir.size, dir.cities.map { it.id }.toSet().size)
        assertEquals(dir.size, dir.cities.map { it.id }.toSet().size)
    }

    @Test
    fun blagoveshchenskCardsAreDifferentAndBelongToTheirOwnPoints() {
        val dir = directory(); val world = world(); val roads = roads()
        val amur = dir.findById("n1643102325")!!
        val bashkir = dir.findById("n250622613")!!
        assertEquals("Благовещенск", amur.name)
        assertEquals("Благовещенск", bashkir.name)
        assertNotEquals(amur.id, bashkir.id)
        assertEquals(239932, amur.population)
        assertEquals(34988, bashkir.population)

        val amurCard = buildCityCard(amur.name, amur.lat, amur.lon, dir, world, roads, null, emptyList(), emptyList(), cityId = amur.id)
        val bashkirCard = buildCityCard(bashkir.name, bashkir.lat, bashkir.lon, dir, world, roads, null, emptyList(), emptyList(), cityId = bashkir.id)
        assertTrue(amurCard.regionName!!.contains("Амурская"))
        assertTrue(bashkirCard.regionName!!.contains("Башкортостан"))
        assertEquals(50.26, amurCard.lat, 0.0001); assertEquals(127.5337, amurCard.lon, 0.0001)
        assertEquals(55.0462, bashkirCard.lat, 0.0001); assertEquals(55.9612, bashkirCard.lon, 0.0001)
        assertNotEquals(amurCard.population, bashkirCard.population)
        assertTrue("амурский Благовещенск на Р-297", amurCard.routes.contains("Р-297"))
        assertFalse("башкирский Благовещенск не должен получать Р-297 по имени", bashkirCard.routes.contains("Р-297"))
    }

    @Test
    fun explicitIdNeverFallsBackToAnotherSameNameRow() {
        val dir = directory(); val world = world()
        val card = buildCityCard("Благовещенск", 55.0462, 55.9612, dir, world, null, null, emptyList(), emptyList(), cityId = "n-no-such-id")
        assertNull("чужой id не должен разрешаться в первую строку с тем же именем", card.population)
        assertNull(card.tier)
    }

    @Test
    fun tapCarriesIdFromLabelHitToCardBuilder() {
        val registry = CityLabelHitRegistry()
        val rect = LabelRect(10f, 20f, 80f, 52f)
        registry.hits = listOf(
            CityLabelHit("n1643102325", "Благовещенск", 50.26, 127.5337, rect),
            CityLabelHit("n250622613", "Благовещенск", 55.0462, 55.9612, rect),
        )
        assertEquals("n250622613", registry.hit(25f, 30f)!!.id)
        val canvas = src("src/main/java/ru/kartaopasnosti/ui/map/DangerMapCanvas.kt")
        val screen = src("src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt")
        val card = src("src/main/java/ru/kartaopasnosti/ui/map/CityCard.kt")
        assertTrue(canvas.contains("CityTapTarget(cityHit.name, cityHit.lat, cityHit.lon, cityHit.id)"))
        assertTrue(canvas.contains("CityLabelHit(city.id, city.name, city.lat, city.lon, placed"))
        assertTrue(screen.contains("cityId = target.id"))
        assertTrue(card.contains("directory?.findById(cityId)"))
        assertFalse("карточка не ищет справочник по имени, когда id передан", card.contains("directory?.findByName(name)"))
    }

    @Test
    fun minorOnlyHidesFlaggedBelgorodAuditRowsAndKeepsBaseGrandfathered() {
        val dir = directory()
        val hidden = dir.cities.filter { it.minor }
        val base = dir.cities.filter { !it.minor && !it.nationalLayer }
        assertTrue("деревни аудита скрыты флагом, а не удалены", hidden.isNotEmpty())
        assertTrue("данные скрытых НП остаются в справочнике", hidden.all { it.name.isNotBlank() && it.id.isNotBlank() })
        assertTrue("малые базовые НП не пересматриваются", base.any { (it.population ?: 0) < 5000 })
        assertTrue(base.all { directoryCityVisibleOnMap(it) })
        assertTrue(hidden.none { directoryCityVisibleOnMap(it) })
        assertTrue(hidden.none { directoryCityLabelVisibleAtZoom(it, 6f) })
        val tavolzhanka = dir.cities.first { it.name == "Новая Таволжанка" }
        assertEquals(5268, tavolzhanka.population)
        assertFalse(tavolzhanka.minor)
        assertTrue(directoryCityVisibleOnMap(tavolzhanka))
    }

    @Test
    fun collisionSuffixAppearsOnlyForSameNameVisibleInWindow() {
        val dir = directory(); val world = world()
        val amur = dir.findById("n1643102325")!!
        val bashkir = dir.findById("n250622613")!!
        val none = cityNameCollisionCounts(listOf(amur.name))
        assertEquals("Благовещенск", directoryCityLabelText(amur, none, world))
        val collision = cityNameCollisionCounts(listOf(amur.name, bashkir.name))
        val amurText = directoryCityLabelText(amur, collision, world)
        val bashkirText = directoryCityLabelText(bashkir, collision, world)
        assertNotEquals(amurText, bashkirText)
        assertTrue(amurText.startsWith("Благовещенск (")); assertTrue(amurText.contains("Амурская"))
        assertTrue(bashkirText.startsWith("Благовещенск (")); assertTrue(bashkirText.contains("Башкортостан"))
        val canvas = src("src/main/java/ru/kartaopasnosti/ui/map/DangerMapCanvas.kt")
        assertTrue(canvas.contains("cityNameCollisionCounts("))
        assertTrue(canvas.contains("directoryCityLabelText(city, collisionCounts, world)"))
    }

    @Test
    fun allExistingRowsResolveRegionFromOwnPointOrStoredOverride() {
        val dir = directory(); val world = world()
        val missing = dir.cities.filter { regionNameForCity(it, world).first == null }
        assertTrue("без региона осталось: ${missing.take(10).map { it.id + ':' + it.name }}", missing.isEmpty())
        assertEquals("RU-CR", regionNameForCity(dir.findById("n254554018")!!, world).first)
        assertEquals("RU-CHU", regionNameForCity(dir.findById("n1575069719")!!, world).first)
        assertEquals("RU-ROS", regionNameForCity(dir.findById("n356772503")!!, world).first)
        assertNotNull(dir.findById("n1575069719"))
    }
}
