package ru.kartaopasnosti.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CorroborationBadgeUiTest {
    private fun src(path: String): String =
        listOf(File("../$path"), File(path)).first { it.exists() }.readText()

    @Test
    fun battleRowsUseCorroborationBadgeButEarlyRowsKeepOnlyExistingBadge() {
        val feed = src("ui/src/main/java/ru/kartaopasnosti/ui/components/EventFeed.kt")
        val eventRow = feed.substring(feed.indexOf("private fun EventRow("))
        assertTrue(eventRow.contains("event.corroboration?.badgeText()?.let"))
        assertTrue(eventRow.contains("text = badge"))
        assertTrue(eventRow.contains("routeHit.markerText"))

        val earlyStart = feed.indexOf("private fun EarlyNotificationRowWithRoute(")
        val earlyEnd = feed.indexOf("internal fun feedEventLocation", earlyStart)
        val early = feed.substring(earlyStart, earlyEnd)
        assertFalse("Ранние строки не перегружаем corroboration", early.contains("corroboration"))
        assertTrue("Существующий бейдж раннего не меняется", early.contains("signal.notificationBadge"))
        assertTrue("Ранняя строка получает только маркер трассы", early.contains("routeHit.markerText"))
    }

    @Test
    fun selectedRouteUiIsWiredToChipPickerSettingsAndReset() {
        val screen = src("ui/src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt")
        assertTrue(screen.contains("roads = roads"))
        assertTrue(screen.contains("val selectedRoutes = state.selectedRouteRefs.mapNotNull"))
        assertTrue(screen.contains("selectedRouteRefs = state.selectedRouteRefs"))
        assertTrue(screen.contains("routeFocusRef = routeFocusRef"))
        assertTrue(screen.contains("onRoadTap = { ref -> routePickerRef = ref }"))
        assertTrue(screen.contains("onRoadLineTap = toggleRouteOnMap"))
        assertTrue(screen.contains("onMapEmptyTap = {"))
        assertFalse("временная подсветка удалена: тап по линии меняет persistent-мультивыбор",
            screen.contains("transientRouteRef"))
        assertTrue(screen.contains("onSelectedRoutesChange = updateSelectedRoutesFromList"))
        assertTrue(screen.contains("onSelectedRouteAlertClick = {"))
        assertTrue(screen.contains("focusTargetForRouteAlertTarget(target, cityDirectory, world)"))
        assertTrue(screen.contains("RoutePickerDialog("))
        assertTrue(screen.contains("toggleSelectedRouteRef(state.selectedRouteRefs, ref, roads)"))
        val prefs = src("data/src/main/java/ru/kartaopasnosti/data/settings/UserPreferencesRepository.kt")
        assertTrue(prefs.contains("selectedRouteRefs: List<String>"))
        assertTrue(prefs.contains("resolveSelectedRouteRefs("))
        assertFalse(prefs.contains("transientRoute"))
        val column = src("ui/src/main/java/ru/kartaopasnosti/ui/components/DangerControlColumn.kt")
        assertFalse(column.contains("selectedRouteChipText"))
        assertFalse(column.contains("selectedRouteAlert"))
        val routeChip = src("ui/src/main/java/ru/kartaopasnosti/ui/components/RouteChip.kt")
        assertTrue(routeChip.contains("selectedRouteChipText(selectedRouteRef)"))
        assertTrue(routeChip.contains("alert: Boolean"))
        assertTrue(routeChip.contains("DangerColors.DangerBright"))
        assertTrue(routeChip.contains("clickable(role = Role.Button, onClick = onClick)"))
        val feed = src("ui/src/main/java/ru/kartaopasnosti/ui/components/EventFeed.kt")
        assertTrue(feed.contains("SelectedRouteChip("))
        assertTrue(feed.contains("onSelectedRouteAlertClick"))
        val settings = src("ui/src/main/java/ru/kartaopasnosti/ui/settings/SettingsSheet.kt")
        assertTrue(settings.contains("ВЫБРАННЫЕ ТРАССЫ"))
        assertTrue(settings.contains("selectedRoutesCardSubtitle(selectedRoutes)"))
        assertTrue(settings.contains("Выбранные трассы"))
        assertTrue(settings.contains("ВЫБРАТЬ"))
        assertTrue(settings.contains("toggleSelectedRouteRef(selectedRefs, route.ref, roads)"))
        val picker = src("ui/src/main/java/ru/kartaopasnosti/ui/components/RoutePickerDialog.kt")
        assertTrue(picker.contains("ТРАССА: "))
        assertTrue(picker.contains("selectedRefs: List<String>"))
        assertTrue(picker.contains("onToggle: (String) -> Unit"))
    }
}
