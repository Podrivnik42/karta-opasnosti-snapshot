package ru.kartaopasnosti.ui.map

import org.junit.Assert.assertEquals
import org.junit.Test

class DangerMapHighlightTest {
    private fun region(code: String, monitored: Boolean) =
        GeoRegion(code = code, name = code, polygons = emptyList(), monitored = monitored)

    @Test
    fun activeAlertHighlightsUnmonitoredNewTerritoryPolygonsByRegionCode() {
        val regions = listOf(
            region("RU-MOW", monitored = true),
            region("RU-DNR", monitored = false),
            region("RU-LNR", monitored = false),
            region("RU-KHER", monitored = false),
            region("RU-ZAP", monitored = false),
        )
        val active = listOf("RU-DNR", "RU-LNR", "RU-KHER", "RU-ZAP", "RU-DNR", "RU-UNKNOWN")
        assertEquals(
            listOf("RU-DNR", "RU-LNR", "RU-KHER", "RU-ZAP"),
            activeHighlightRegionCodes(active, regions.map { it.code }),
        )
    }

    @Test
    fun monitoredFlagDoesNotExcludeExistingRegionFromActiveHighlight() {
        assertEquals(
            listOf("RU-MOW"),
            activeHighlightRegionCodes(listOf("RU-MOW"), listOf("RU-MOW")),
        )
    }
}
