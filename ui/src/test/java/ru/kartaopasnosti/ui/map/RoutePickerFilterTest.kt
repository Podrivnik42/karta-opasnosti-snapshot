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
    fun brandChipHasNoSearchIconAndSettingsSearchStillWorks() {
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
        assertFalse(column.contains("contentDescription = \"Поиск трассы\""))
        assertFalse(column.contains("onRouteSearchClick"))
        assertFalse(column.contains("RouteSearchButton"))
        val headerBlock = column.substring(column.indexOf("MapHeader("), column.indexOf("MapControls("))
        assertFalse("Д-13: поиск города не внутри логотипа", headerBlock.contains("Icons.Filled.Search"))
        assertFalse("чип ИНФОРМ БЮРО без кликов", headerBlock.contains(".clickable"))
        assertFalse(headerBlock.contains("IconButton"))
        assertFalse(headerBlock.contains("onClick"))
        assertFalse(screen.contains("onRouteSearchClick"))
        assertFalse(screen.contains("autoFocusRouteSearch = true"))
        // Поиск трасс доступен только из настроек и работает как прежде.
        assertTrue(settings.contains("OutlinedTextField("))
        assertTrue(settings.contains("filterRoadRoutes(it, query)"))
        assertTrue(settings.contains("roadSearchCountLabel(routes.size)"))
        assertTrue(settings.contains("ROAD_SEARCH_EMPTY_TEXT"))
        assertTrue("фокус вызывается после компоновки с защитой", settings.contains("withFrameNanos { }"))
        assertTrue(settings.contains("runCatching { bringIntoViewRequester.bringIntoView() }"))
        assertTrue(settings.contains("runCatching { focusRequester.requestFocus() }"))
    }
}
