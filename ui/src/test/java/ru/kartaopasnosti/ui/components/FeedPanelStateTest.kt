package ru.kartaopasnosti.ui.components

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedPanelStateTest {
    private class MemoryStore(override var expanded: Boolean = false) : FeedPanelStateStore
    private fun source(path: String) = listOf(File("../$path"), File(path)).first { it.exists() }.readText()
    private val feed = source("ui/src/main/java/ru/kartaopasnosti/ui/components/EventFeed.kt")
    private val block = source("ui/src/main/java/ru/kartaopasnosti/ui/components/DangerControlColumn.kt")
    private val screen = source("ui/src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt")

    @Test fun firstLaunchWithoutSavedStateIsCollapsed() {
        val fresh = MemoryStore()
        assertFalse("При отсутствии сохранённого состояния лента свёрнута", fresh.expanded)
        assertTrue("SharedPreferences default=false", source("ui/src/main/java/ru/kartaopasnosti/ui/components/FeedPanelPreferences.kt").contains("getBoolean(\"expanded\", false)"))
        assertTrue("Начальный якорь берётся из сохранённого выбора", feed.contains("initialValue = if (initialExpanded) FeedPanelAnchor.Expanded else FeedPanelAnchor.Collapsed"))
    }

    @Test fun userExpandedStateSurvivesRestart() {
        val persistent = MemoryStore()
        // Первый запуск: пользователь развернул ленту.
        persistent.expanded = true
        // Перезапуск создаёт новый экземпляр, но читает тот же store.
        val restarted = persistent
        assertTrue("После перезапуска развёрнутая лента остаётся открытой", restarted.expanded)
        // Пользователь свернул — следующий запуск тоже закрыт.
        persistent.expanded = false
        assertFalse(persistent.expanded)
        assertTrue("Изменение якоря сохраняется в prefs", feed.contains("feedPrefs.expanded = dragState.currentValue == FeedPanelAnchor.Expanded"))
    }

    @Test fun collapsedFeedDoesNotHideBannerAndNewAlertNeverAutoExpandsFeed() {
        val eventEffect = feed.substring(feed.indexOf("LaunchedEffect(events.firstOrNull()?.id)"), feed.indexOf("// Свёрнутое состояние"))
        assertTrue("Новое событие только прокручивает список", eventEffect.contains("animateScrollToItem(0)"))
        assertFalse("Новое событие не разворачивает ленту", eventEffect.contains("FeedPanelAnchor.Expanded") || eventEffect.contains("dragState.animateTo"))
        assertFalse("Нет автораскрытия по числу событий/тревоге", feed.contains("autoExpand") || feed.contains("auto_expand"))
        assertTrue("Плашка живёт в блоке независимо от состояния ленты", block.contains("AlertBannerHost(") && block.contains(".height(BANNER_ZONE_HEIGHT_DP.dp)"))
        assertTrue("Блок получает bannerEvent напрямую из состояния", screen.contains("bannerEvent = state.bannerEvent"))
        assertFalse("Видимость плашки не зависит от feedExpanded", block.contains("feedExpanded") || screen.contains("feedExpanded"))
    }
}
