package ru.kartaopasnosti.ui.map

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun tapDialogHasNoSearchAndKeepsIntersections() {
        val file = listOf(
            File("src/main/java/ru/kartaopasnosti/ui/components/RoutePickerDialog.kt"),
            File("ui/src/main/java/ru/kartaopasnosti/ui/components/RoutePickerDialog.kt"),
        ).first { it.exists() }
        val source = file.readText(Charsets.UTF_8)
        assertFalse(source.contains("OutlinedTextField"))
        assertFalse(source.contains("Поиск по номеру или названию"))
        assertFalse(source.contains("filterRoadRoutes"))
        assertFalse(source.contains("Найдено:"))
        assertTrue(source.contains("ТРАССА: "))
        assertTrue(source.contains("Пересечения с другими трассами:"))
        assertTrue(source.contains("items(routes, key"))
    }

    @Test
    fun settingsSectionHasSearchAboveListResetOptionCountAndEmptyText() {
        val file = listOf(
            File("src/main/java/ru/kartaopasnosti/ui/settings/SettingsSheet.kt"),
            File("ui/src/main/java/ru/kartaopasnosti/ui/settings/SettingsSheet.kt"),
        ).first { it.exists() }
        val source = file.readText(Charsets.UTF_8)
        val selector = source.substring(source.indexOf("private fun RouteSelector("))
        val field = selector.indexOf("OutlinedTextField(")
        val count = selector.indexOf("roadSearchCountLabel(routes.size)")
        val list = selector.indexOf("LazyColumn(")
        val none = selector.indexOf("\"Трасса не выбрана\"", list)
        assertTrue(field >= 0 && count > field && list > count)
        assertTrue("первой опцией списка остаётся «Трасса не выбрана»", none > list)
        assertTrue(selector.contains("filterRoadRoutes(it, query)"))
        assertTrue(selector.contains("ROAD_SEARCH_EMPTY_TEXT"))
        assertTrue(selector.contains("onValueChange = { query = it }"))
    }

    @Test
    fun headerSearchButtonOpensSettingsWithRouteSearchFocus() {
        val column = listOf(
            File("src/main/java/ru/kartaopasnosti/ui/components/DangerControlColumn.kt"),
            File("ui/src/main/java/ru/kartaopasnosti/ui/components/DangerControlColumn.kt"),
        ).first { it.exists() }.readText(Charsets.UTF_8)
        val screen = listOf(
            File("src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt"),
            File("ui/src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt"),
        ).first { it.exists() }.readText(Charsets.UTF_8)
        val settings = listOf(
            File("src/main/java/ru/kartaopasnosti/ui/settings/SettingsSheet.kt"),
            File("ui/src/main/java/ru/kartaopasnosti/ui/settings/SettingsSheet.kt"),
        ).first { it.exists() }.readText(Charsets.UTF_8)
        assertTrue(column.contains("contentDescription = \"Поиск трассы\""))
        assertTrue(column.contains("onRouteSearchClick"))
        assertTrue(screen.contains("autoFocusRouteSearch = true"))
        assertTrue(screen.contains("onRouteSearchClick = {"))
        assertTrue(screen.contains("autoFocusRouteSearch = autoFocusRouteSearch"))
        assertTrue(settings.contains("focusRequester.requestFocus()"))
        assertTrue(settings.contains("bringIntoViewRequester.bringIntoView()"))
    }
}
