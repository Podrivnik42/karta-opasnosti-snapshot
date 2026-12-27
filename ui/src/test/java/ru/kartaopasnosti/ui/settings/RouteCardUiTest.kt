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
        assertTrue(settings.contains("selectedRouteCardSubtitle(selectedRoute)"))
        assertTrue(settings.contains("\"Выбранная трасса\""))
        assertTrue(settings.contains("\"ВЫБРАТЬ\""))
        assertTrue(settings.contains("\"Трасса не выбрана\""))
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
    fun choiceAndResetCollapseEditorAndRefreshSubtitle() {
        val opened = RouteEditorUiState().open()
        val closed = opened.collapse()
        assertFalse(closed.expanded)
        assertFalse(closed.focusPending)
        assertTrue("после выбора редактор сворачивается", Regex("onSelectedRouteChange\\(route\\.ref\\)\\s*closeEditor\\(\\)").containsMatchIn(settings))
        assertTrue("после сброса редактор сворачивается", Regex("onSelectedRouteChange\\(null\\)\\s*closeEditor\\(\\)").containsMatchIn(settings))
        assertTrue(settings.contains("editor = editor.collapse()"))
        assertTrue(settings.contains("query = \"\""))
        assertEquals("М-4 — «Дон»", selectedRouteCardSubtitle(RoadRoute("М-4", "«Дон»", emptyList())))
        assertEquals("Трасса не выбрана", selectedRouteCardSubtitle(null))
    }

    @Test
    fun editorExpansionIsUiOnlyAndProjectionStillSingleSource() {
        val prefs = src("../data/src/main/java/ru/kartaopasnosti/data/settings/UserPreferencesRepository.kt")
        assertFalse(prefs.contains("RouteEditorUiState"))
        assertFalse(prefs.contains("autoFocusRouteSearch"))
        assertFalse(prefs.contains("editor.expanded"))
        assertFalse(settings.contains("rememberSaveable { mutableStateOf(RouteEditorUiState()) }"))
        val screen = src("src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt")
        assertTrue(screen.contains("RouteSelectionProjection(state.selectedRouteRef, transientRouteRef)"))
        assertTrue(screen.contains("selectedRouteRef = routeSelection.chipRef"))
        assertTrue(screen.contains("selectedRouteRef = routeSelection.settingsRef"))
    }
}
