package ru.kartaopasnosti.ui.map

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.kartaopasnosti.ui.alerts.PipelineConstants

class MapIdleReturnTest {
    private val idle = PipelineConstants.MAP_IDLE_RETURN_MILLIS
    private val t0 = 100_000L

    private fun source(path: String) = listOf(File("../$path"), File(path)).first { it.exists() }.readText()

    @Test
    fun fixedTimerIsTenSecondsInPipelineConstants() {
        assertEquals(10_000L, PipelineConstants.MAP_IDLE_RETURN_MILLIS)
        assertEquals(10_000L, MapIdleReturnPolicy.IDLE_MILLIS)
        val constants = source("ui/src/main/java/ru/kartaopasnosti/ui/alerts/PipelineConstants.kt")
        assertTrue(constants.contains("const val MAP_IDLE_RETURN_MILLIS = 10_000L"))
    }

    @Test
    fun returnFiresExactlyAfterTenSecondsOfIdle() {
        assertFalse(MapIdleReturnPolicy.shouldReturn(t0, t0 + idle - 1, interacting = false, animating = false))
        assertEquals(1L, MapIdleReturnPolicy.remainingMillis(t0, t0 + idle - 1, false, false))
        assertTrue(MapIdleReturnPolicy.shouldReturn(t0, t0 + idle, interacting = false, animating = false))
        assertEquals(0L, MapIdleReturnPolicy.remainingMillis(t0, t0 + idle, false, false))
        assertTrue(MapIdleReturnPolicy.shouldReturn(t0, t0 + idle + 50, false, false))
    }

    @Test
    fun newGestureResetsCountdownFromRelease() {
        // После первого отпускания прошло 9.9 с — возврат ещё не сработал.
        assertFalse(MapIdleReturnPolicy.shouldReturn(t0, t0 + 9_900, false, false))
        // Новый жест отпущен в t0+9900: таймер сброшен и стартует заново.
        val releasedAgain = t0 + 9_900
        assertFalse(MapIdleReturnPolicy.shouldReturn(releasedAgain, t0 + 10_000, false, false))
        assertFalse(MapIdleReturnPolicy.shouldReturn(releasedAgain, releasedAgain + idle - 1, false, false))
        assertTrue(MapIdleReturnPolicy.shouldReturn(releasedAgain, releasedAgain + idle, false, false))
    }

    @Test
    fun activeGestureAndZoomAnimationPauseTimer() {
        assertFalse("Во время жеста таймер не тикает", MapIdleReturnPolicy.shouldReturn(t0, t0 + idle * 3, interacting = true, animating = false))
        assertNull(MapIdleReturnPolicy.remainingMillis(t0, t0 + idle, interacting = true, animating = false))
        assertFalse("Во время анимации зума таймер не тикает", MapIdleReturnPolicy.shouldReturn(t0, t0 + idle * 3, interacting = false, animating = true))
        assertNull(MapIdleReturnPolicy.remainingMillis(t0, t0 + idle, interacting = false, animating = true))
        assertNull(MapIdleReturnPolicy.remainingMillis(null, t0 + idle, false, false))
        assertFalse(MapIdleReturnPolicy.shouldReturn(null, t0 + idle, false, false))
    }

    @Test
    fun returnAnimationIsAtMost500MsAndTargetIsAlwaysZ0Overview() {
        assertTrue(MapIdleReturnPolicy.RETURN_ANIMATION_MILLIS in 1..500)
        assertEquals(500L, PipelineConstants.MAP_RETURN_ANIMATION_MILLIS)
        val world = MapBounds(19.64252, 41.18886, 190.33842, 81.85732)
        val configs = listOf(
            1080f to 2400f,
            2400f to 1080f,
            1600f to 2560f,
            2560f to 1600f,
        )
        for ((w, h) in configs) {
            val rect = ScreenRect(24f, 96f, w - 24f, h - 96f)
            val model = MapCameraModel(world, w, h, rect, rect)
            val target = MapIdleReturnPolicy.returnTarget(model)
            assertEquals("Возврат в стартовый overview/Z0 при ${w}x$h", model.overview, target)
            assertEquals(0f, target.logZoom, 0f)
            assertEquals(MapCameraModel.MIN_LOG_ZOOM, target.logZoom, 0f)
        }
    }

    @Test
    fun returnStartsTenSecondsAfterBattleAndEarlyFeedFocusAnimation() {
        // Оба тапа идут через один focusMapTarget: он взводит возврат, а таймер
        // стартует в эффекте завершения camera.animationInProgress (после 800мс фокуса).
        val screen = source("ui/src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt")
        val focusBlock = screen.substring(screen.indexOf("val focusMapTarget:"), screen.indexOf("LaunchedEffect(viewportSize)"))
        assertTrue(focusBlock.contains("mapReturnArmed = true"))
        assertTrue(focusBlock.contains("mapIdleSince = SystemClock.uptimeMillis()"))
        assertTrue(focusBlock.contains("camera.animateTo(pose, durationMillis = 800)"))
        assertTrue(screen.contains("focusTargetForEvent(event, cityDirectory, world)?.let(focusMapTarget)"))
        assertTrue(screen.contains("focusTargetForEarlySignal(signal, cityDirectory, world)?.let(focusMapTarget)"))
        assertTrue(screen.contains("if (camera.animationInProgress) {"))
        assertTrue(screen.contains("mapWasAnimating = false"))
        assertTrue(screen.contains("mapIdleSince = SystemClock.uptimeMillis()"))
        // После завершения анимации фокуса — ровно 10с, затем возврат.
        val focusAnimationEnd = 500_000L
        assertFalse(MapIdleReturnPolicy.shouldReturn(focusAnimationEnd, focusAnimationEnd + idle - 1, false, false))
        assertTrue(MapIdleReturnPolicy.shouldReturn(focusAnimationEnd, focusAnimationEnd + idle, false, false))
    }

    @Test
    fun zoomAlreadyAtZ0ButCenterOffsetReturnsCenterOnlyToOverview() {
        val world = MapBounds(19.64252, 41.18886, 190.33842, 81.85732)
        val rect = ScreenRect(24f, 96f, 1056f, 2304f)
        val model = MapCameraModel(world, 1080f, 2400f, rect, rect)
        val pannedAtZ0 = CameraPose(
            centerX = model.overview.centerX + 0.75,
            centerY = model.overview.centerY - 0.5,
            logZoom = 0f,
        )
        val target = MapIdleReturnPolicy.returnTarget(model)
        assertEquals("Зум уже Z0 — остаётся Z0", pannedAtZ0.logZoom, target.logZoom, 0f)
        assertEquals("Возврат только по центру", model.overview.centerX, target.centerX, 0.0)
        assertEquals(model.overview.centerY, target.centerY, 0.0)
        assertTrue(target != pannedAtZ0)
        assertEquals(model.overview, target)
    }

    @Test
    fun uiWiresTouchReleaseTimerAndAnimationPauseToOverviewReturn() {
        val canvas = source("ui/src/main/java/ru/kartaopasnosti/ui/map/DangerMapCanvas.kt")
        assertTrue(canvas.contains("awaitEachGesture"))
        assertTrue(canvas.contains("awaitFirstDown(requireUnconsumed = false)"))
        assertTrue(canvas.contains("onMapTouchStart: () -> Unit = {}"))
        assertTrue(canvas.contains("onMapTouchEnd: () -> Unit = {}"))
        assertTrue(canvas.contains("currentOnMapTouchStart()"))
        assertTrue(canvas.contains("currentOnMapTouchEnd()"))
        val screen = source("ui/src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt")
        assertTrue(screen.contains("onMapTouchStart = onMapTouchStart"))
        assertTrue(screen.contains("onMapTouchEnd = onMapTouchEnd"))
        assertTrue(screen.contains("mapIdleSince = SystemClock.uptimeMillis()"))
        assertTrue(screen.contains("MapIdleReturnPolicy.remainingMillis("))
        assertTrue(screen.contains("if (remaining > 0L) delay(remaining)"))
        assertTrue(screen.contains("camera.animationInProgress"))
        assertTrue(screen.contains("target = model.overview"))
        assertTrue(screen.contains("durationMillis = PipelineConstants.MAP_RETURN_ANIMATION_MILLIS"))
        val cameraState = source("ui/src/main/java/ru/kartaopasnosti/ui/map/MapCameraState.kt")
        assertTrue("Возврат идёт той же кривой animateTo, что фокус", cameraState.contains("FastOutSlowInEasing"))
    }
}
