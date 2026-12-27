package ru.kartaopasnosti.ui.regions

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RegionSelectionTest {
    private fun src(path: String): String =
        listOf(File(path), File("ui/$path")).first { it.exists() }.readText(Charsets.UTF_8)

    @Test
    fun searchIsCaseInsensitiveAndFullCatalogHas85Subjects() {
        assertEquals(85, filterRegions("").size)
        assertEquals(listOf("RU-NVS"), filterRegions("новосибир").map { it.code })
        assertEquals(listOf("RU-NVS"), filterRegions("НОВОСИБИРСКАЯ ОБЛАСТЬ").map { it.code })
        assertTrue(filterRegions("нет-такого-региона").isEmpty())
    }

    @Test
    fun toggleKeepsOrderAndAllowsMultipleRegions() {
        var selected = toggleSelectedRegion(emptyList(), "RU-NVS")
        selected = toggleSelectedRegion(selected, "RU-MOW")
        selected = toggleSelectedRegion(selected, "RU-SPE")
        assertEquals(listOf("RU-NVS", "RU-MOW", "RU-SPE"), selected)
        selected = toggleSelectedRegion(selected, "RU-MOW")
        assertEquals(listOf("RU-NVS", "RU-SPE"), selected)
        assertEquals(
            listOf("RU-NVS", "RU-MOW"),
            toggleSelectedRegion(listOf("RU-NVS", "RU-NVS", "bad"), "RU-MOW"),
        )
    }

    @Test
    fun subtitleAndSelectedCounterShowState() {
        assertEquals("не выбраны", selectedRegionsSubtitle(emptyList()))
        assertEquals("Новосибирская область", selectedRegionsSubtitle(listOf("RU-NVS")))
        assertEquals(
            "Новосибирская область + 2",
            selectedRegionsSubtitle(listOf("RU-NVS", "RU-MOW", "RU-SPE")),
        )
        assertEquals("Выбрано: 0", selectedRegionsCounter(emptyList()))
        assertEquals("Выбрано: 3", selectedRegionsCounter(listOf("RU-NVS", "RU-MOW", "RU-SPE")))
    }

    @Test
    fun emptySelectionMeansNoFilterAndSelectedListFilters() {
        assertTrue(regionMatchesSelection(emptyList(), "RU-MOW"))
        assertTrue(regionMatchesSelection(emptyList(), "RU-SPE"))
        assertTrue(regionMatchesSelection(listOf("RU-MOW", "RU-NVS"), "RU-MOW"))
        assertTrue(regionMatchesSelection(listOf("RU-MOW", "RU-NVS"), "RU-NVS"))
        assertFalse(regionMatchesSelection(listOf("RU-MOW", "RU-NVS"), "RU-SPE"))
    }

    @Test
    fun settingsCardIsCollapsedByDefaultWithSearchCheckboxesAndSelectedCounter() {
        val source = src("src/main/java/ru/kartaopasnosti/ui/settings/SettingsSheet.kt")
        val start = source.indexOf("private fun RegionSelector(")
        val end = source.indexOf("private fun SettingsLinkRow(", start)
        val selector = source.substring(start, end)
        assertTrue(source.contains("SectionLabel(\"МОИ РЕГИОНЫ\")"))
        assertTrue(selector.contains("var expanded by remember { mutableStateOf(false) }"))
        assertTrue(selector.contains("text = \"Мои регионы\""))
        assertTrue(selector.contains("selectedRegionsSubtitle(selectedCodes)"))
        assertTrue(selector.contains("text = \"ВЫБРАТЬ\""))
        assertTrue(selector.contains("OutlinedTextField("))
        assertTrue(selector.contains("Поиск по названию"))
        assertTrue(selector.contains("selectedRegionsCounter(selectedCodes)"))
        assertTrue(selector.contains("Checkbox("))
        assertTrue(selector.contains("toggleSelectedRegion(selectedCodes, region.code)"))
        assertTrue(selector.contains("onSelectedRegionsChange(toggleSelectedRegion(selectedCodes, region.code))"))
    }

    @Test
    fun multiselectIsWiredThroughStateEngineAndSettings() {
        val screen = src("src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt")
        val vm = src("src/main/java/ru/kartaopasnosti/ui/DangerViewModel.kt")
        val engine = src("src/main/java/ru/kartaopasnosti/ui/monitoring/MonitoringEngine.kt")
        val prefs = src("../data/src/main/java/ru/kartaopasnosti/data/settings/UserPreferencesRepository.kt")
        assertTrue(screen.contains("onSelectedRegionsChange = viewModel::setSelectedRegionCodes"))
        assertTrue(screen.contains("onSelectedRegionsChange = onSelectedRegionsChange"))
        assertTrue(vm.contains("selectedRegionCodes = preferences.selectedRegionCodes"))
        assertTrue(vm.contains("fun setSelectedRegionCodes(codes: List<String>) = engine.setSelectedRegionCodes(codes)"))
        assertTrue(engine.contains("fun setSelectedRegionCodes(codes: List<String>)"))
        assertTrue(engine.contains("selectedRegionCode = normalized.firstOrNull()"))
        assertTrue(prefs.contains("SELECTED_REGION_CODES_KEY"))
        assertTrue(prefs.contains("setSelectedRegionCodes(codes: List<String>)"))
    }
}
