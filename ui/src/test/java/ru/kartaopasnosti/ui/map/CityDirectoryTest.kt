package ru.kartaopasnosti.ui.map

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CityDirectoryTest {
    private fun assetFile(): File =
        listOf(File("../app/src/main/assets/cities_russia.json"), File("app/src/main/assets/cities_russia.json"))
            .first { it.exists() }

    private fun directory(): CityDirectory = CityDirectoryCodec.decode(assetFile().readText(Charsets.UTF_8))
    private fun src(path: String): String =
        listOf(File(path), File("ui/$path")).first { it.exists() }.readText(Charsets.UTF_8)

    private fun camera(): MapCameraModel = MapCameraModel(
        worldBounds = MapBounds(-2.5, -2.5, 2.5, 2.5),
        width = 1000f,
        height = 700f,
        overviewRect = ScreenRect(0f, 0f, 1000f, 700f),
        zoomRect = ScreenRect(0f, 0f, 1000f, 700f),
    )

    @Test
    fun assetContainsFullOsmDirectoryAndFiveTierPopulationDistribution() {
        val file = assetFile()
        assertTrue("cities_russia.json с id, аудитом Белгородчины и расширенным national-слоем (включая minor<5000) должен оставаться компактным (≤3 МБ)", file.length() <= 3_000_000)
        val dir = directory()
        // 29.12.2026, рабочее дерево: 8109 строк 0.10.45 неприкосновенны + 13497 новых строк
        // из 61 закэшированного региона (61/89; 47 недостающих + 3 skipped не выдуманы).
        // Критерий новых строк: population≥5000 видимо; <5000/неизвестно — minor=1.
        assertEquals(21606, dir.size)
        assertEquals("major-флаг по имени сохраняется; новые видимые города с именами из CITY_LABEL_MAJOR_NAMES добавляют major, скрытые minor-тёзки — нет", 122, dir.majorCount)
        assertTrue(dir.cities.all { it.name.isNotBlank() && it.lat.isFinite() && it.lon.isFinite() })
        assertTrue(dir.cities.all { it.tier in 1..5 })
        assertEquals(mapOf(1 to 18, 2 to 72, 3 to 95, 4 to 953, 5 to 20468), dir.cities.groupingBy { it.tier }.eachCount())
        val tavolzhanka = dir.findByName("Новая Таволжанка")!!
        assertEquals(50.354, tavolzhanka.lat, 0.0001)
        assertEquals(36.8279, tavolzhanka.lon, 0.0001)
        assertEquals(5268, tavolzhanka.population)
        assertEquals(5, tavolzhanka.tier)
        assertEquals(3, tavolzhanka.typeCode)

        // population-пороги (OSM population): Москва/СПб/Новосибирск — 1; областные/500k+ — 2;
        // 100–500k — 3; малые города — 4; ПГТ/прочие НП — 5.
        assertEquals(1, dir.cities.first { it.name == "Москва" }.tier)
        assertEquals(1, dir.cities.first { it.name == "Санкт-Петербург" }.tier)
        assertEquals(1, dir.cities.first { it.name == "Новосибирск" }.tier)
        assertEquals(2, dir.cities.first { it.name == "Белгород" }.tier)
        assertEquals(2, dir.cities.first { it.name == "Курск" }.tier)
        assertEquals(3, dir.cities.first { it.name == "Старый Оскол" }.tier)
        assertEquals(4, dir.cities.first { it.name == "Шебекино" }.tier)
        assertEquals(5, dir.cities.first { it.name == "Калевала" }.tier)
        // major-флаг объединён с CITY_LABEL_MAJOR_NAMES (Керчь/Губкин — true, Шебекино — false).
        assertTrue(dir.cities.first { it.name == "Керчь" }.major)
        assertTrue(dir.cities.first { it.name == "Губкин" }.major)
        assertFalse(dir.cities.first { it.name == "Шебекино" }.major)
    }

    @Test
    fun fallbackWithoutPopulationUsesStatus() {
        // Эти НП в OSM без тега population: город → tier4, ПГТ/село → tier5.
        val dir = directory()
        assertEquals(4, dir.cities.first { it.name == "Можга" }.tier)
        assertEquals(4, dir.cities.first { it.name == "Новоульяновск" }.tier)
        assertEquals(5, dir.cities.first { it.name == "Усть-Баргузин" }.tier)
        assertEquals(5, dir.cities.first { it.name == "Мулловка" }.tier)
    }

    @Test
    fun fiveTiersAppearAndDisappearInReverseZoomOrder() {
        val cityByTier = (1..5).associateWith { tier -> DirectoryCity("Город-$tier", 55.0, 37.0, tier = tier) }
        val thresholds = listOf(1.0f, 1.5f, 2.5f, 3.5f, 4.5f)
        for (tier in 1..5) {
            val threshold = thresholds[tier - 1]
            assertTrue("tier $tier скрыт до порога", !directoryCityLabelVisibleAtZoom(cityByTier.getValue(tier), threshold - 0.01f))
            assertTrue("tier $tier виден на пороге", directoryCityLabelVisibleAtZoom(cityByTier.getValue(tier), threshold))
            assertTrue(directoryCityLabelVisibleAtZoom(cityByTier.getValue(tier), 6f))
        }
        // На каждом пороге видны все эшелоны не выше текущего, следующие — ещё скрыты.
        for (index in thresholds.indices) {
            val zoom = thresholds[index]
            for (tier in 1..5) {
                val expected = tier <= index + 1
                assertEquals("zoom=$zoom tier=$tier", expected, directoryCityLabelVisibleAtZoom(cityByTier.getValue(tier), zoom))
            }
        }
        // Обратный зум: от 4.5 к 1.0 эшелоны 5→4→3→2→1 гасятся.
        val descending = listOf(4.5f, 3.5f, 2.5f, 1.5f, 1.0f, 0.99f)
        val visibleCounts = descending.map { z -> cityByTier.values.count { directoryCityLabelVisibleAtZoom(it, z) } }
        assertEquals(listOf(5, 4, 3, 2, 1, 0), visibleCounts)
    }

    @Test
    fun eventCitiesAreNotDuplicatedByTheDirectory() {
        val dir = CityDirectory(
            listOf(
                DirectoryCity("Белгород", 50.5956, 36.5873, tier = 2, id = "n-belgorod"),
                DirectoryCity("Курск", 51.7309, 36.1923, tier = 2, id = "n-kursk"),
                DirectoryCity("Шебекино", 50.4049, 36.8797, tier = 4, id = "n-shebekino"),
            ),
        )
        val events = listOf(
            CityHotPoint("Белгород", aliases = listOf("Белгородский"), regionCode = "RU-BEL", lat = 50.6, lon = 36.6),
            CityHotPoint("Шебекино", aliases = emptyList(), regionCode = "RU-BEL", lat = 50.4, lon = 36.9),
        )
        val rest = directoryCitiesWithoutEventCities(dir, events)
        assertEquals(listOf("Курск"), rest.map { it.name })
        assertEquals("без событийных НП справочник полный", 3, directoryCitiesWithoutEventCities(dir, emptyList()).size)
    }

    @Test
    fun viewportFilterKeepsOnlyVisibleDirectoryPointsOnEveryTier() {
        val model = camera()
        val moscowWorld = AlbersRussia.project(37.6175, 55.7505)
        val near = DirectoryCity("Москва-тест", 55.7505, 37.6175, tier = 1)
        val far = DirectoryCity("Далёкий-тест", -89.0, 100.0, tier = 1)
        val thresholds = listOf(1.0f, 1.5f, 2.5f, 3.5f, 4.5f)
        for (tier in 1..5) {
            val zoom = thresholds[tier - 1]
            val pose = model.overview.copy(centerX = moscowWorld.x, centerY = moscowWorld.y, logZoom = zoom)
            val visible = visibleDirectoryCityLabels(
                CityDirectory(listOf(near.copy(tier = tier), far.copy(tier = tier))),
                emptyList(), model, pose, 1000f, 700f,
            )
            assertEquals("tier $tier: видна только точка в viewport", listOf("Москва-тест"), visible.map { it.name })
            val farScreen = model.worldToScreen(AlbersRussia.project(far.lon, far.lat), pose)
            assertTrue("Далёкий-тест действительно вне viewport", farScreen.x < -24f || farScreen.x > 1024f || farScreen.y < -24f || farScreen.y > 724f)
        }
        // До порога 1.0 viewport-функция не возвращает ничего даже для видимой Москвы.
        assertTrue(visibleDirectoryCityLabels(CityDirectory(listOf(near)), emptyList(), model, model.overview, 1000f, 700f).isEmpty())
    }

    @Test
    fun collisionSkipAndAttributionAreWired() {
        val canvas = src("src/main/java/ru/kartaopasnosti/ui/map/DangerMapCanvas.kt")
        assertTrue(canvas.contains("settlements: CityDirectory? = null"))
        assertTrue(canvas.contains("visibleDirectoryCityLabels("))
        assertTrue(canvas.contains("skipOnCollision = true"))
        assertTrue(canvas.contains("placedLabels += LabelRect("))
        assertTrue("маркеры и регионы/трассы идут до справочника", canvas.indexOf("drawRoadBadges(") < canvas.indexOf("visibleDirectoryCityLabels("))
        val legal = src("src/main/java/ru/kartaopasnosti/ui/settings/LegalInfoBottomSheet.kt")
        val settings = src("src/main/java/ru/kartaopasnosti/ui/settings/SettingsSheet.kt")
        val attribution = "Справочник населённых пунктов © участники OpenStreetMap (лицензия ODbL)"
        assertTrue(legal.contains(attribution))
        assertTrue(legal.contains("SETTLEMENT_DATA_ATTRIBUTION"))
        assertTrue(settings.contains("SETTLEMENT_DATA_ATTRIBUTION"))
        val raw = assetFile().readText(Charsets.UTF_8)
        assertTrue(raw.contains("OpenStreetMap"))
        assertTrue(raw.contains("ODbL"))
    }
}
