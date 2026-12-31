package ru.kartaopasnosti.ui.regions

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.kartaopasnosti.data.settings.encodeSelectedRegionCodes
import ru.kartaopasnosti.data.settings.resolveSelectedRegionCodes

class SelectedRegionHighlightTest {
    private fun src(path: String): String =
        listOf(File(path), File("ui/$path")).first { it.exists() }.readText(Charsets.UTF_8)

    @Test
    fun allSelectedRegionsAreHighlightedEquallyAndResetRemovesThemImmediately() {
        val available = setOf("RU-MOW", "RU-NVS", "RU-SPE")
        assertEquals(listOf("RU-NVS"), selectedRegionHighlightCodes(listOf("RU-NVS"), available))
        assertEquals(
            listOf("RU-NVS", "RU-MOW", "RU-SPE"),
            selectedRegionHighlightCodes(listOf("RU-NVS", "RU-MOW", "RU-SPE"), available),
        )
        assertEquals(
            "дубликаты/неизвестные коды не создают лишних контуров",
            listOf("RU-NVS", "RU-MOW"),
            selectedRegionHighlightCodes(listOf("RU-NVS", "RU-MOW", "RU-NVS", "bad"), available),
        )
        assertEquals("сброс всех — пустая подсветка", emptyList<String>(), selectedRegionHighlightCodes(emptyList(), available))
        assertEquals(
            "снятие одного снимает только его контур",
            listOf("RU-MOW"),
            selectedRegionHighlightCodes(listOf("RU-NVS", "RU-MOW") - "RU-NVS", available),
        )
    }

    @Test
    fun restartRestoresAllPersistedHighlightedRegions() {
        val persisted = encodeSelectedRegionCodes(listOf("RU-NVS", "RU-MOW", "RU-SPE"))
        val restored = resolveSelectedRegionCodes(persisted, legacySingle = "RU-MOW", hasMultiKey = true)
        assertEquals(listOf("RU-NVS", "RU-MOW", "RU-SPE"), restored)
        assertEquals(restored, selectedRegionHighlightCodes(restored, restored.toSet()))
        // Старый одиночный выбор после обновления тоже даёт один зелёный контур.
        val legacy = resolveSelectedRegionCodes(null, "RU-NVS", hasMultiKey = false)
        assertEquals(listOf("RU-NVS"), selectedRegionHighlightCodes(legacy, setOf("RU-NVS", "RU-MOW")))
    }

    @Test
    fun mapCanvasDrawsEverySelectedPathWithTheSameGreenOutline() {
        val canvas = src("src/main/java/ru/kartaopasnosti/ui/map/DangerMapCanvas.kt")
        val screen = src("src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt")
        val vm = src("src/main/java/ru/kartaopasnosti/ui/DangerViewModel.kt")
        val renderer = src("src/main/java/ru/kartaopasnosti/ui/map/StaticMapRasterRenderer.kt")
        assertTrue(canvas.contains("selectedRegionCodes: List<String> = emptyList()"))
        assertTrue(canvas.contains("selectedRegionHighlightCodes(selectedRegionCodes, regionPaths.keys)"))
        // 2Б-27: «мои регионы» — в offscreen selection-overlay (renderer), не drawPath в кадре.
        assertTrue(canvas.contains("selectedOutlineColor = DangerColors.SelectedRegionOutline.toArgb()"))
        assertTrue(renderer.contains("renderSelectionOverlay("))
        assertTrue(renderer.contains("stroke(selectedOutlineColor, 2.6f * density)"))
        assertTrue(screen.contains("selectedRegionCodes = state.selectedRegionCodes"))
        assertTrue(vm.contains("selectedRegionCodes = preferences.selectedRegionCodes"))
    }
}
