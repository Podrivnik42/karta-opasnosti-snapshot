package ru.kartaopasnosti.ui.settings

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.kartaopasnosti.ui.map.LonLat
import ru.kartaopasnosti.ui.map.RoadRoute
import ru.kartaopasnosti.ui.roads.RouteEditorUiState
import ru.kartaopasnosti.ui.roads.selectedRouteCardSubtitle
import ru.kartaopasnosti.ui.roads.selectedRoutesCardSubtitle

class RouteCardUiTest {
    private fun src(path: String): String =
        listOf(File(path), File("ui/$path")).first { it.exists() }.readText(Charsets.UTF_8)

    private val settings = src("src/main/java/ru/kartaopasnosti/ui/settings/SettingsSheet.kt")

    @Test
    fun cardIsCollapsedByDefaultAndSubtitleShowsCurrentState() {
        assertFalse(RouteEditorUiState().expanded)
        assertFalse(RouteEditorUiState().focusPending)
        assertEquals("Трасса не выбрана", selectedRouteCardSubtitle(null))
        val m4 = RoadRoute("М-4", "«Дон»", listOf(listOf(LonLat(37.0, 55.0), LonLat(38.0, 56.0))))
        assertEquals("М-4 — «Дон»", selectedRouteCardSubtitle(m4))
        assertEquals("Р-158", selectedRouteCardSubtitle(RoadRoute("Р-158", "Р-158", emptyList())))

        assertTrue(settings.contains("var editor by remember { mutableStateOf(RouteEditorUiState()) }"))
        assertTrue(settings.contains("if (editor.expanded) {"))
        assertTrue(settings.contains("selectedRoutesCardSubtitle(selectedRoutes)"))
        assertTrue(settings.contains("\"Выбранные трассы\""))
        assertTrue(settings.contains("\"ВЫБРАТЬ\""))
        assertTrue(settings.contains("onSelectedRoutesChange(emptyList())"))
    }

    @Test
    fun cardTapAndHeaderAutoFocusOpenEditorAndRequestFocus() {
        val opened = RouteEditorUiState().open()
        assertTrue(opened.expanded)
        assertTrue("тап должен запрашивать автофокус", opened.focusPending)
        assertTrue(settings.contains(".clickable(role = Role.Button) { editor = editor.open() }"))
        assertTrue(settings.contains("if (autoFocusSearch) editor = editor.open()"))
        assertTrue(settings.contains("if (editor.expanded && editor.focusPending)"))
        assertTrue(settings.contains("bringIntoViewRequester.bringIntoView()"))
        assertTrue(settings.contains("focusRequester.requestFocus()"))
    }

    @Test
    fun resetCollapsesEditorAndListChoiceKeepsItOpenForMultiSelect() {
        val opened = RouteEditorUiState().open()
        val closed = opened.collapse()
        assertFalse(closed.expanded)
        assertFalse(closed.focusPending)
        assertTrue("выбор из списка остаётся открытым для мультивыбора",
            Regex("onSelectedRoutesChange\\(\\s*toggleSelectedRouteRef\\(selectedRefs, route\\.ref, roads\\),\\s*\\)").containsMatchIn(settings))
        assertFalse("маршрутный выбор больше не закрывает редактор",
            Regex("toggleSelectedRouteRef\\(selectedRefs, route\\.ref, roads\\),\\s*\\)\\s*closeEditor\\(\\)").containsMatchIn(settings))
        assertTrue("сброс списка сворачивает редактор",
            Regex("onSelectedRoutesChange\\(emptyList\\(\\)\\)\\s*closeEditor\\(\\)").containsMatchIn(settings))
        assertTrue(settings.contains("editor = editor.collapse()"))
        assertTrue(settings.contains("query = \"\""))
        assertEquals("М-4 — «Дон»", selectedRouteCardSubtitle(RoadRoute("М-4", "«Дон»", emptyList())))
        assertEquals(
            "Выбрано трасс: 2 — М-4, Р-158",
            selectedRoutesCardSubtitle(
                listOf(
                    RoadRoute("М-4", "«Дон»", emptyList()),
                    RoadRoute("Р-158", "Р-158", emptyList()),
                ),
            ),
        )
    }

    @Test
    fun editorExpansionIsUiOnlyAndProjectionStillSingleSource() {
        val prefs = src("../data/src/main/java/ru/kartaopasnosti/data/settings/UserPreferencesRepository.kt")
        assertFalse(prefs.contains("RouteEditorUiState"))
        assertFalse(prefs.contains("autoFocusRouteSearch"))
        assertFalse(prefs.contains("editor.expanded"))
        assertFalse(settings.contains("rememberSaveable { mutableStateOf(RouteEditorUiState()) }"))
        val screen = src("src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt")
        assertTrue(screen.contains("val selectedRoutes = state.selectedRouteRefs.mapNotNull"))
        assertTrue(screen.contains("selectedRouteRefs = state.selectedRouteRefs"))
        assertTrue(screen.contains("toggleSelectedRouteRef(state.selectedRouteRefs, ref, roads)"))
    }
}
