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
        assertTrue(screen.contains("selectedRouteRef = state.selectedRouteRef"))
        assertTrue(screen.contains("onRoadTap = { ref -> routePickerRef = ref }"))
        assertTrue(screen.contains("onSelectedRouteChange = onSelectedRouteChange"))
        assertTrue(screen.contains("RoutePickerDialog("))
        val column = src("ui/src/main/java/ru/kartaopasnosti/ui/components/DangerControlColumn.kt")
        assertTrue(column.contains("selectedRouteChipText(selectedRouteRef)"))
        assertTrue(column.contains("onClearSelectedRoute"))
        val settings = src("ui/src/main/java/ru/kartaopasnosti/ui/settings/SettingsSheet.kt")
        assertTrue(settings.contains("ВЫБРАННАЯ ТРАССА"))
        assertTrue(settings.contains("Сбросить"))
        assertTrue(settings.contains("Трасса не выбрана"))
        val picker = src("ui/src/main/java/ru/kartaopasnosti/ui/components/RoutePickerDialog.kt")
        assertTrue(picker.contains("ТРАССА: "))
    }
}
