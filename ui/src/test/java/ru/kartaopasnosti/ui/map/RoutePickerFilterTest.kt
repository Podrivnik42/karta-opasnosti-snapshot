package ru.kartaopasnosti.ui.map

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutePickerFilterTest {
    private fun roads(): FederalRoads {
        val file = listOf(File("../app/src/main/assets/federal_roads.json"), File("app/src/main/assets/federal_roads.json"))
            .first { it.exists() }
        return FederalRoadsCodec.decode(file.readText(Charsets.UTF_8))
    }

    @Test
    fun filterByNumberNameAndCaseInsensitive() {
        val all = roads()
        assertTrue(filterRoadRoutes(all, "255").any { it.ref == "Р-255" })
        assertTrue(filterRoadRoutes(all, "Каспий").any { it.ref == "Р-22" })
        assertTrue(filterRoadRoutes(all, "м-4").any { it.ref == "М-4" })
        assertEquals(filterRoadRoutes(all, "каспий"), filterRoadRoutes(all, "Каспий"))
        assertEquals(
            filterRoadRoutes(all, "м-4").map { it.ref },
            filterRoadRoutes(all, "М-4").map { it.ref },
        )
    }

    @Test
    fun emptyQueryReturnsAllAndUnknownQueryIsEmptyWithCounterTexts() {
        val all = roads()
        assertEquals(all.routes.size, filterRoadRoutes(all, "").size)
        assertEquals(all.routes.size, filterRoadRoutes(all, "   ").size)
        assertTrue(filterRoadRoutes(all, "нет-такого-номера").isEmpty())
        assertEquals("Найдено: ${all.routes.size}", roadSearchCountLabel(all.routes.size))
        assertEquals("Найдено: 0", roadSearchCountLabel(0))
        assertEquals("Трасса не найдена", ROAD_SEARCH_EMPTY_TEXT)
    }

    @Test
    fun dialogHasSearchAboveResultsCountAndEmptyState() {
        val file = listOf(
            File("src/main/java/ru/kartaopasnosti/ui/components/RoutePickerDialog.kt"),
            File("ui/src/main/java/ru/kartaopasnosti/ui/components/RoutePickerDialog.kt"),
        ).first { it.exists() }
        val source = file.readText(Charsets.UTF_8)
        val field = source.indexOf("OutlinedTextField(")
        val count = source.indexOf("roadSearchCountLabel(routes.size)")
        val results = source.indexOf("items(routes, key")
        assertTrue(field >= 0 && count > field && results > count)
        assertTrue(source.contains("onValueChange = { query = it }"))
        assertTrue(source.contains("ROAD_SEARCH_EMPTY_TEXT"))
    }
}
