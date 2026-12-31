package ru.kartaopasnosti.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.kartaopasnosti.data.model.DangerType

class FeedMotionTest {
    @Test
    fun periodAndPhaseAreDeterministicFromIdAndDifferBetweenIds() {
        val a = feedMotionSpec(101L, DangerType.DRONE)
        assertEquals(a, feedMotionSpec(101L, DangerType.DRONE))
        assertNotEquals(a.phase, feedMotionSpec(102L, DangerType.DRONE).phase)
        assertTrue(a.periodMillis in 3_000..6_000)
        val rocket = feedMotionSpec(101L, DangerType.MISSILE)
        assertTrue(rocket.periodMillis in 2_500..3_500)
        assertTrue(rocket.amplitudeFraction * 2f == a.amplitudeFraction)
        assertTrue(rocket.periodMillis < a.periodMillis || a.periodMillis == 3_000)
        assertEquals(DangerType.AIR.name, "AIR")
        assertTrue(!feedMotionSpec(7L, DangerType.AIR).rocket)
    }

    @Test
    fun pauseFreezesPhaseAndResumeContinuesRestartCycle() {
        val spec = feedMotionSpec(55L, DangerType.DRONE)
        val t = 1_234L
        val paused = feedFrameMillis(false, t, 5_000L)
        assertEquals(t, paused)
        val resumed = feedFrameMillis(true, paused, 500L)
        assertEquals(t + 500L, resumed)
        assertEquals(feedHorizontalProgress(t, spec), feedHorizontalProgress(paused, spec))
        assertTrue(feedHorizontalProgress(0L, spec) in 0f..1f)
        assertEquals(feedHorizontalProgress(0L, spec), feedHorizontalProgress(spec.periodMillis.toLong(), spec))
    }

    @Test
    fun lashHeightEqualsExactlyThreeMeasuredRowsAndRespectsCap() {
        assertEquals(204, feedLashHeightPx(listOf(68, 68, 68, 92, 92), 10_000))
        assertEquals(230, feedLashHeightPx(listOf(90, 70, 80, 120), 230))
        // 0.10.44: одна/две реально имеющиеся строки не растягиваются на весь экран.
        assertEquals(216, feedLashHeightPx(listOf(100, 100), 500))
        assertEquals(200, feedLashHeightPx(listOf(100, 100), 500, expectedRows = 2))
        assertEquals(216, feedLashHeightPx(emptyList(), 500, fallbackHeightPx = 216, expectedRows = 0))
        assertEquals(240, feedLashHeightPx(listOf(80, 80, 80), 240))
    }

    @Test
    fun trailIsDeterministicAndHalfPlaneThirdRocketWithFadingAlpha() {
        val plane = feedMotionSpec(900L, DangerType.DRONE)
        val rocket = feedMotionSpec(900L, DangerType.MISSILE)
        assertEquals(0.5f, feedTrailFraction(plane))
        assertEquals(1f / 3f, feedTrailFraction(rocket))
        val p = feedTrailPoints(0.8f, plane)
        assertEquals(p, feedTrailPoints(0.8f, plane))
        assertTrue(p.first().alpha == 0f)
        assertEquals(0.72f, p.last().alpha, 0.0001f)
        assertTrue(p.zipWithNext().all { (a, b) -> b.progress > a.progress && b.alpha > a.alpha })
        assertTrue(p.all { it.progress in 0f..0.8f })
        val start = feedTrailPoints(0.05f, plane)
        assertTrue(start.all { it.progress >= 0f })
        assertTrue(start.size < p.size)
        assertTrue(feedTrailPoints(0f, plane).isEmpty())
    }

    @Test
    fun curtainClosedNeverLeavesRowTailAndRemeasuredBodyIsAuthoritative() {
        val body = 204
        val header = 42
        assertEquals(body.toFloat(), feedPanelOffset(body.toFloat(), body, header, collapsed = true))
        assertEquals(body.toFloat(), feedPanelOffset(1_950f, body, header, collapsed = true))
        assertEquals(body.toFloat(), feedPanelOffset(body - 10f, body, header, collapsed = false))
        assertEquals((body - 100).toFloat(), feedPanelOffset(body - 100f, body, header, collapsed = false))
        // Fixture контейнера с паддингами/интервалами: строки дают 204 px, но короб тела 276 px.
        val rowsHeight = feedLashHeightPx(listOf(68, 68, 68), 10_000)
        val containerHeight = rowsHeight + 72 // padding, dividers, интервалы и нижний отступ
        val collapsedOffset = feedPanelOffset(rowsHeight.toFloat(), containerHeight, header, collapsed = true)
        assertTrue("Кромка не видна: offset ≥ фактической высоты контейнера", collapsedOffset >= containerHeight.toFloat())
        val navInset = 48
        val withSystemInset = feedPanelOffset(0f, containerHeight, header, collapsed = true, bottomInsetPx = navInset)
        assertEquals("Сдвиг включает нижний системный inset панели", (containerHeight + navInset).toFloat(), withSystemInset)
        assertTrue("Вся геометрия Column уходит за нижний край", withSystemInset >= (containerHeight + navInset).toFloat())
        // После сворачивания/уменьшения высоты старый offset больше не выставляет строки.
        assertEquals(240f, feedPanelOffset(220f, 240, 42, collapsed = true))
    }
}
