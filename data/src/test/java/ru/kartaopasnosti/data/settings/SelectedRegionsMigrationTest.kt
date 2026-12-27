package ru.kartaopasnosti.data.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class SelectedRegionsMigrationTest {
    @Test
    fun legacySingleSelectionBecomesFirstElementWithoutLoss() {
        assertEquals(listOf("RU-NVS"), resolveSelectedRegionCodes(null, "RU-NVS", hasMultiKey = false))
        assertEquals(emptyList<String>(), resolveSelectedRegionCodes(null, null, hasMultiKey = false))
        assertEquals(emptyList<String>(), resolveSelectedRegionCodes(null, "UNKNOWN", hasMultiKey = false))
    }

    @Test
    fun newListPersistsOrderDeduplicatesAndEmptyListStaysEmpty() {
        val encoded = encodeSelectedRegionCodes(listOf("RU-NVS", "RU-MOW", "RU-NVS", "RU-SPE"))
        assertEquals("RU-NVS,RU-MOW,RU-SPE", encoded)
        assertEquals(
            listOf("RU-NVS", "RU-MOW", "RU-SPE"),
            resolveSelectedRegionCodes(encoded, "RU-MOW", hasMultiKey = true),
        )
        // Новый ключ существует и пуст — это осознанный сброс, старый одиночный ключ не воскрешает выбор.
        assertEquals(emptyList<String>(), resolveSelectedRegionCodes("", "RU-NVS", hasMultiKey = true))
        assertEquals(listOf("RU-NVS"), parseSelectedRegionCodes("UNKNOWN,RU-NVS"))
    }

    @Test
    fun invalidCodesAreIgnoredAndFirstRegionStaysPriority() {
        assertEquals(
            listOf("RU-NVS", "RU-MOW"),
            resolveSelectedRegionCodes("RU-NVS,invalid,RU-MOW", null, hasMultiKey = true),
        )
        val codes = parseSelectedRegionCodes("RU-NVS,RU-MOW")
        assertEquals("RU-NVS", codes.firstOrNull())
    }
}
