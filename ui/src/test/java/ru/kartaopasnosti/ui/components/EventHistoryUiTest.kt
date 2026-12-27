package ru.kartaopasnosti.ui.components

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EventHistoryUiTest {
    private fun src(path: String): String =
        listOf(File(path), File("ui/$path")).first { it.exists() }.readText(Charsets.UTF_8)

    @Test
    fun counterShowsActualHistorySizeIncludingZero() {
        assertEquals("ЗАПИСЕЙ: 0", eventHistoryCounterText(0))
        assertEquals("ЗАПИСЕЙ: 200", eventHistoryCounterText(200))
        assertEquals("ЗАПИСЕЙ: 1000", eventHistoryCounterText(1000))
        val feed = src("src/main/java/ru/kartaopasnosti/ui/components/EventFeed.kt")
        assertTrue(feed.contains("eventHistoryCounterText(events.size)"))
        assertTrue("счётчик показывается и при пустой истории", !feed.contains("if (events.isNotEmpty()) {\n                Box("))
    }

    @Test
    fun clearButtonOpensConfirmationAndOnlyConfirmCallsClear() {
        val feed = src("src/main/java/ru/kartaopasnosti/ui/components/EventFeed.kt")
        assertTrue(feed.contains("contentDescription = \"Очистить ленту\""))
        assertTrue(feed.contains("onClick = { showClearConfirm = true }"))
        assertTrue(feed.contains("if (showClearConfirm)"))
        assertTrue(feed.contains("\"Очистить ленту событий?\""))
        assertTrue(feed.contains("onDismissRequest = { showClearConfirm = false }"))
        assertTrue(feed.contains("Text(\"Очистить\""))
        assertTrue(feed.contains("Text(\"Отмена\""))
        val confirm = feed.indexOf("onClick = { showClearConfirm = false; onClearHistory() }")
        val confirmBlock = feed.indexOf("showClearConfirm = false\n                        onClearHistory()")
        assertTrue("очистка вызывается только в подтверждении", confirm >= 0 || confirmBlock >= 0)
        assertTrue(feed.indexOf("if (showClearConfirm)") < feed.indexOf("onClearHistory()"))
    }

    @Test
    fun clearIsWiredOnlyToEventHistoryNotToSnapshotOrPreferences() {
        val screen = src("src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt")
        val vm = src("src/main/java/ru/kartaopasnosti/ui/DangerViewModel.kt")
        val engine = src("src/main/java/ru/kartaopasnosti/ui/monitoring/MonitoringEngine.kt")
        assertTrue(screen.contains("onClearHistory = viewModel::clearEventHistory"))
        assertTrue(screen.contains("onClearHistory = onClearHistory"))
        assertTrue(vm.contains("fun clearEventHistory() = engine.clearEventHistory()"))
        assertTrue(engine.contains("DangerUpdate.ClearHistory"))
        assertTrue(engine.contains("fun clearEventHistory()"))
        assertTrue(engine.contains("manualUpdates.tryEmit(DangerUpdate.ClearHistory)"))
    }
}
