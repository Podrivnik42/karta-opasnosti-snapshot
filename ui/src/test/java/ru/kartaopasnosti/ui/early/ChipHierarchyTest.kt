package ru.kartaopasnosti.ui.early

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.kartaopasnosti.data.model.earlyCounterShouldShow
import ru.kartaopasnosti.ui.components.StatusTone
import ru.kartaopasnosti.ui.components.activeThreatCounter

/** FIX-CHIP-HIERARCHY: боевой чип тяжелее, ранний тише, зум нейтральный; ранний тап = боевой тап. */
class ChipHierarchyTest {
    private fun source(path: String) = listOf(File("../$path"), File(path)).first { it.exists() }.readText()
    private val mapControls = source("ui/src/main/java/ru/kartaopasnosti/ui/components/MapControls.kt")
    private val column = source("ui/src/main/java/ru/kartaopasnosti/ui/components/DangerControlColumn.kt")
    private val earlyChip = source("ui/src/main/java/ru/kartaopasnosti/ui/components/EarlyCounterChip.kt")
    private val feed = source("ui/src/main/java/ru/kartaopasnosti/ui/components/EventFeed.kt")
    private val screen = source("ui/src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt")
    private val focus = source("ui/src/main/java/ru/kartaopasnosti/ui/map/MapFocus.kt")

    @Test
    fun battleChipHasWhiteBoldTextSignalRedDotAndThinRedBorderOnlyAtPositiveCount() {
        assertTrue(mapControls.contains("activeThreats: Boolean = false"))
        assertTrue(mapControls.contains("val dotColor = if (activeThreats) DangerColors.Danger else toneDotColor"))
        assertTrue(mapControls.contains("val textColor = if (activeThreats) Color.White else DangerColors.TextSecondary"))
        assertTrue(mapControls.contains("val textWeight = if (activeThreats) FontWeight.Bold else FontWeight.SemiBold"))
        assertTrue(mapControls.contains("val redBorder = activeThreats && status.pulsing"))
        assertTrue(mapControls.contains("DangerColors.Danger.copy(alpha = 0.70f)"))
        assertTrue(mapControls.contains("borderWidth = 1.dp"))
        assertTrue(mapControls.contains("DangerColors.Panel.copy(alpha = 0.86f)"))
        assertTrue(mapControls.contains("color = textColor"))
        assertTrue(mapControls.contains("fontWeight = textWeight"))
        assertTrue(feed.contains("activeThreats = true"))
    }

    @Test
    fun earlyChipHasThinYellowBorderTranslucentBackgroundMutedWarningTextAndGoldDot() {
        assertTrue(earlyChip.contains("val accent = earlyWarningVisualStyle().accent"))
        assertTrue(earlyChip.contains("dotColor = accent"))
        assertTrue(earlyChip.contains("backgroundColor = DangerColors.Panel.copy(alpha = 0.42f)"))
        assertTrue(earlyChip.contains("borderColor = accent.copy(alpha = 0.55f)"))
        assertTrue(earlyChip.contains("borderWidth = 0.5.dp"))
        assertTrue(earlyChip.contains("color = accent.copy(alpha = 0.72f)"))
        assertTrue(earlyChip.contains("⚡ РАННИХ: \$count"))
        val earlyOnly = earlyChip.substring(earlyChip.indexOf("fun EarlyCounterChip("), earlyChip.indexOf("fun ConfirmedEarlyCounterChip("))
        assertFalse("Кликабельность чипа РАННИХ отложена", earlyOnly.contains("clickable"))
        assertTrue("Ранний чип сохраняет общий MapChip", earlyChip.contains("MapChip("))
    }

    @Test
    fun zeroCountHidesOnlyEarlyChipWhileBattleChipStaysVisible() {
        val zero = activeThreatCounter(0)
        assertEquals("Активных угроз: 0", zero.text)
        assertEquals(StatusTone.SAFE, zero.tone)
        assertFalse("При N=0 нет красной активной рамки", zero.pulsing)
        val one = activeThreatCounter(1)
        assertEquals("Активных угроз: 1", one.text)
        assertEquals(StatusTone.DANGER, one.tone)
        assertTrue(one.pulsing)
        assertFalse("Ранний чип скрыт при N=0", earlyCounterShouldShow(enabled = true, visibleCount = 0))
        assertTrue("Ранний чип виден при N=1", earlyCounterShouldShow(enabled = true, visibleCount = 1))
        assertFalse("При «Только официальные» ранний чип скрыт", earlyCounterShouldShow(enabled = false, visibleCount = 1))
        assertTrue(feed.contains("if (earlyCounterShouldShow(earlyEnabled, earlyCount))"))
    }

    @Test
    fun earlyFeedRowTapUsesSameFocusMapTargetNavigationAsBattleRow() {
        assertTrue(feed.contains("onEarlyNotificationClick: (EarlySignal) -> Unit = {}"))
        assertTrue(feed.contains("onClick = { onEarlyNotificationClick(signal) }"))
        assertTrue(feed.contains(".clickable(role = Role.Button, onClick = onClick)"))
        assertTrue(feed.contains("private fun EarlyNotificationRow(signal: EarlySignal, onClick: () -> Unit)"))

        assertTrue(screen.contains("val focusMapTarget: (MapFocusTarget) -> Unit = { target ->"))
        assertTrue(screen.contains("val pose = model.poseForFocus(target)"))
        assertTrue(screen.contains("scope.launch { camera.animateTo(pose, durationMillis = 800) }"))
        assertTrue(screen.contains("focusTargetForEvent(event, cityDirectory, world)?.let(focusMapTarget)"))
        assertTrue(screen.contains("focusTargetForEarlySignal(signal, cityDirectory, world)?.let(focusMapTarget)"))

        assertTrue(focus.contains("fun focusTargetForEarlySignal("))
        assertTrue(focus.contains("fun focusTargetForPlace("))
        assertTrue(focus.contains("focusTargetForPlace(signal.place, signal.regionCode, cities, world)"))
        assertTrue(focus.contains("focusTargetForPlace(event.place, event.regionCode, cities, world)"))
    }
}
