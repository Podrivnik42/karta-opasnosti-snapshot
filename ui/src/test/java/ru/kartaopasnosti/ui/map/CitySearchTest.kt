package ru.kartaopasnosti.ui.map

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CitySearchTest {
    private fun src(path: String): String =
        listOf(File(path), File("ui/$path")).first { it.exists() }.readText(Charsets.UTF_8)

    private fun file(asset: String): File =
        listOf(File("../app/src/main/assets/$asset"), File("app/src/main/assets/$asset")).first { it.exists() }

    private fun directory() = CityDirectoryCodec.decode(file("cities_russia.json").readText(Charsets.UTF_8))
    private fun world(): WorldMap = RegionGeometry.project(RegionGeoJsonCodec.decode(file("regions.json").readText(Charsets.UTF_8)))

    @Test
    fun emptyQueryGivesNoSuggestionsAndSubstringSearchIsCaseInsensitive() {
        val dir = directory(); val world = world()
        assertTrue(searchCityDirectory(dir, "", world).isEmpty())
        assertTrue(searchCityDirectory(dir, "   ", world).isEmpty())
        assertTrue(searchCityDirectory(dir, "старый оскол", world).any { it.city.name == "Старый Оскол" })
        assertTrue(searchCityDirectory(dir, "ОСКОЛ", world).any { it.city.name == "Старый Оскол" })
        assertTrue(searchCityDirectory(dir, "неттакого", world).isEmpty())
    }

    @Test
    fun suggestionsLimitEightPrefixBeforeContainsAndTierOrder() {
        val dir = directory(); val world = world()
        val broad = searchCityDirectory(dir, "ов", world)
        assertEquals(8, broad.size)
        val prefix = searchCityDirectory(dir, "Старый", world)
        assertTrue(prefix.isNotEmpty())
        assertTrue(prefix.all { it.city.name.lowercase().startsWith("старый") })
        val mixed = searchCityDirectory(dir, "Бел", world)
        val prefixCount = mixed.indexOfFirst { !it.city.name.lowercase().startsWith("бел") }
        if (prefixCount >= 0) assertTrue("сначала prefix, потом contains", mixed.drop(prefixCount).all { !it.city.name.lowercase().startsWith("бел") })
        val sameGroup = searchCityDirectory(dir, "Старый", world)
        assertEquals(sameGroup.map { it.city.tier }.sorted(), sameGroup.map { it.city.tier })
        assertTrue(searchCityDirectory(dir, "ов", world, limit = 20).size > 8)
        assertEquals(3, searchCityDirectory(dir, "ов", world, limit = 3).size)
    }

    @Test
    fun regionIsResolvedByPointInPolygonForKnownCity() {
        val world = world()
        val suggestion = searchCityDirectory(directory(), "Старый Оскол", world).first { it.city.name == "Старый Оскол" }
        assertEquals("RU-BEL", suggestion.regionCode)
        assertTrue(suggestion.regionName.contains("Белгородская"))
        assertEquals("RU-BEL", regionCodeForCity(suggestion.city, world))
    }

    @Test
    fun zoomPerTierGuaranteesDirectoryLabelVisibility() {
        assertEquals(listOf(1.2f, 1.7f, 2.7f, 3.7f, 4.7f), (1..5).map { citySearchZoomForTier(it) })
        for (tier in 1..5) {
            val city = DirectoryCity("Тест-$tier", 55.0, 37.0, tier = tier)
            assertTrue("зум поиска tier $tier выше порога подписи", directoryCityLabelVisibleAtZoom(city, citySearchZoomForTier(tier)))
        }
    }

    @Test
    fun searchPanelUsesProtectedFocusBackAndMapDismissAndDoesNotChangeSelections() {
        val panel = src("src/main/java/ru/kartaopasnosti/ui/components/CitySearchPanel.kt")
        val column = src("src/main/java/ru/kartaopasnosti/ui/components/DangerControlColumn.kt")
        val screen = src("src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt")
        val search = src("src/main/java/ru/kartaopasnosti/ui/map/CitySearch.kt")
        assertTrue(panel.contains("withFrameNanos { }"))
        assertTrue(panel.contains("runCatching { bringIntoViewRequester.bringIntoView() }"))
        assertTrue(panel.contains("runCatching { focusRequester.requestFocus() }"))
        assertTrue(panel.contains("BackHandler(enabled = expanded) { onDismiss() }"))
        assertTrue(panel.contains("onClick = onToggle"))
        assertTrue(panel.contains("onCitySelected(suggestion.city, suggestion.regionCode)"))
        assertTrue(panel.contains("onDismiss()"))
        assertTrue(panel.contains("searchCityDirectory(directory, query, world)"))
        assertTrue(panel.contains("Ничего не найдено"))
        assertTrue(panel.contains("ПОИСК ГОРОДА"))
        assertTrue(column.indexOf("MapControls(") < column.indexOf("CitySearchSection("))
        assertTrue(screen.contains("var citySearchOpen by remember { mutableStateOf(false) }"))
        assertTrue(screen.contains("citySearchExpanded = citySearchOpen"))
        assertTrue(screen.contains("onCitySearchToggle = { citySearchOpen = !citySearchOpen }"))
        assertTrue(screen.contains("citySearchOpen = false"))
        assertTrue(screen.contains("logZoom = citySearchZoomForTier(city.tier)"))
        assertTrue(screen.contains("focusMapTarget("))
        assertTrue(search.contains("CITY_SEARCH_MAX_SUGGESTIONS = 8"))
        assertTrue(search.contains("startsWith(needle)"))
        assertTrue(search.contains("thenBy { it.first.tier }"))
        // Поиск — чистая навигация: в редакторе нет изменения регионов/трассы.
        assertTrue(!panel.contains("onSelectedRegion") && !panel.contains("onSelectedRoute"))
    }
}
