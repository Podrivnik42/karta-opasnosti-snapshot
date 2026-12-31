package ru.kartaopasnosti.ui.components

import java.io.File
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 0.10.44 задача 3: ресничка ленты — тап открыть/закрыть, не более трёх строк, обе ориентации/режима. */
class FeedRibbonV01044Test {
    private fun src(path: String) = listOf(File("../$path"), File(path)).first { it.exists() }.readText()
    private val feed = src("ui/src/main/java/ru/kartaopasnosti/ui/components/EventFeed.kt")
    private val screen = src("ui/src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt")
    private val motion = src("ui/src/main/java/ru/kartaopasnosti/ui/components/FeedMotion.kt")

    private data class Profile(val name: String, val widthDp: Float, val heightDp: Float, val compact: Boolean, val landscape: Boolean)
    private val profiles = listOf(
        Profile("телефон портрет", 390f, 844f, compact = true, landscape = false),
        Profile("телефон ландшафт", 844f, 390f, compact = true, landscape = true),
        Profile("планшет портрет", 800f, 1280f, compact = false, landscape = false),
        Profile("планшет ландшафт", 1280f, 800f, compact = false, landscape = true),
    )

    @Test
    fun tapOpensAndSecondTapClosesInBothModesAndOrientations() {
        for (p in profiles) {
            assertEquals(p.name, p.landscape, p.widthDp > p.heightDp)
            var expanded = false
            // Первый тап: Collapsed -> Expanded.
            assertTrue(p.name, feedTapTogglesExpanded(expanded)); expanded = true
            // Второй тап: Expanded -> Collapsed.
            assertFalse(p.name, feedTapTogglesExpanded(expanded)); expanded = false
            assertFalse(p.name, expanded)
        }
        assertTrue(feed.contains("val toggleExpanded: () -> Unit"))
        assertTrue(feed.contains("dragState.animateTo(target)"))
        assertEquals("тап назначен и на чёрточку-ручку, и на весь заголовок/бар",
            2, Regex("clickable\\(role = Role\\.Button, onClick = toggleExpanded\\)").findAll(feed).count())
        assertTrue("драг остаётся дополнением", feed.contains(".anchoredDraggable(state = dragState, orientation = Orientation.Vertical)"))
        assertTrue(screen.contains("feedPanelMaxHeightDp(windowWidthDp.value, windowHeightDp.value)"))
    }

    @Test
    fun openBodyNeverExceedsThreeRowsAndFitsWithoutOverlapOrFullscreen() {
        val measuredRows = listOf(72, 78, 84, 120, 110) // px/dp-единицы для чистой геометрии; строки разной высоты
        for (p in profiles) {
            val maxPanel = feedPanelMaxHeightDp(p.widthDp, p.heightDp)
            assertTrue("${p.name}: потолок не равен экрану", maxPanel < p.heightDp)
            val handle = if (p.compact) 21 else 26
            val header = if (p.compact) 64 else 48 // консервативная оценка бара со статистикой
            val inset = if (p.landscape) 0 else 24
            val body = feedLashHeightPx(measuredRows.take(3), maxPanel.roundToInt(), fallbackHeightPx = 216, expectedRows = 3)
            val budget = (maxPanel.roundToInt() - handle - header - inset).coerceAtLeast(0)
            val visibleBody = minOf(body, budget)
            assertEquals("${p.name}: ровно три измеренные строки, не больше", measuredRows.take(3).sum(), body)
            assertTrue("${p.name}: тело ≤ суммы трёх строк", visibleBody <= measuredRows.take(3).sum())
            assertTrue("${p.name}: тело положительное — ресничка открывается", visibleBody > 0)
            assertTrue("${p.name}: панель не перекрывает экран/заголовок", handle + header + visibleBody + inset <= maxPanel.roundToInt())
            assertTrue("${p.name}: контент выше окна → внутренний скролл нужен", measuredRows.sum() > visibleBody)
        }
        // Даже до измерения fallback ограничен тремя базовыми строками, а не высотой экрана.
        assertEquals(216, feedLashHeightPx(emptyList(), 10_000, 216, expectedRows = 3))
        assertEquals(204, feedLashHeightPx(listOf(68, 68, 68), 10_000, 216, expectedRows = 3))
        assertFalse(feed.contains("else maxPanelHeight"))
    }

    @Test
    fun bodyIsScrollableLazyColumnAndStatsStayOutsideCollapsingBody() {
        assertTrue(feed.contains("LazyColumn("))
        assertTrue(feed.contains(".heightIn(max = lashHeight)"))
        assertTrue(feed.contains(".weight(1f, fill = false)"))
        assertTrue("заголовок со статистикой остаётся вне скрываемого тела", feed.indexOf("eventHistoryCounterText(events.size)") < feed.indexOf("LazyColumn("))
        assertTrue(feed.contains("text = \"Лента событий\""))
        assertTrue(feed.contains("eventHistoryCounterText(events.size)"))
        assertTrue(feed.contains("EarlyCounterChip("))
        assertTrue(feed.contains("ConfirmedEarlyCounterChip("))
        assertTrue(feed.contains("activeThreatCounter(activeCount)"))
        // Всё тело — один LazyColumn, а не вертикальный scroll снаружи.
        assertFalse(feed.contains("verticalScroll("))
        assertTrue(motion.contains("fun feedPanelMaxHeightDp(widthDp: Float, heightDp: Float)"))
    }

    @Test
    fun earlyNotificationsShareTheSameThreeRowBudgetInsteadOfAddingExtraRows() {
        // Живой кадр 0.10.44 показал 4 короткие ранние строки при лимите по events.take(3).
        assertTrue(feed.contains("val earlyHeadRows = earlyNotifications.take(3)"))
        assertTrue(feed.contains("events.take((3 - earlyHeadRows.size).coerceAtLeast(0))"))
        assertTrue(feed.contains("displayedRowHeights"))
        assertTrue(feed.contains("onHeightMeasured = { h -> earlyRowHeights[signal.id] = h }"))
        assertTrue(feed.contains("earlyHeaderHeightPx"))
    }
}
