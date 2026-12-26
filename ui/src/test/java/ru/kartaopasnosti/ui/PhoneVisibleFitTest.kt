package ru.kartaopasnosti.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.kartaopasnosti.ui.map.MapBounds
import ru.kartaopasnosti.ui.map.MapCameraModel
import ru.kartaopasnosti.ui.map.ScreenRect

class PhoneVisibleFitTest {
    private val world = MapBounds(-0.7099696369879719, -0.1477649506779687, 0.5727510965654764, 0.5430744504392565)
    private fun src(path: String) = listOf(File("../$path"), File(path)).first { it.exists() }.readText()
    private fun fit(width: Float, height: Float, cls: ScreenClass, landscape: Boolean, feedTop: Int): MapCameraModel {
        val r = overviewRectForFeed(cls, landscape, width, height, feedTop)
        return MapCameraModel(world, width, height, r, r)
    }

    @Test fun phoneLandscapeUsesActualFeedTopAndSouthStaysAboveFeed() {
        val feedTop = 928
        val m = fit(2400f, 1080f, ScreenClass.PHONE, true, feedTop)
        val expected = minOf(2400f / world.width.toFloat(), feedTop / world.height.toFloat()) * 0.96f
        assertEquals(expected, m.overviewScale.toFloat(), 0.01f)
        assertEquals(ScreenRect(0f, 0f, 2400f, 928f), overviewRectForFeed(ScreenClass.PHONE, true, 2400f, 1080f, feedTop))
        val south = m.worldToScreen(ru.kartaopasnosti.ui.map.MapPoint(world.centerX, world.minY), m.overview).y
        assertTrue("Нижняя граница проекции $south < фактического верха ленты $feedTop", south < feedTop)
        assertEquals("Центр обзора — центр видимой области 0..Hvis", feedTop / 2f, (south - world.height.toFloat() * m.overviewScale / 2f).toFloat(), 0.02f)
    }

    @Test fun phonePortraitKeepsFullScreenFitRegardlessOfFeedTop() {
        val full = fit(1080f, 2400f, ScreenClass.PHONE, false, 2200)
        assertEquals(808.28f, full.overviewScale.toFloat(), 0.02f)
        assertEquals(ScreenRect(0f, 0f, 1080f, 2400f), overviewRectForFeed(ScreenClass.PHONE, false, 1080f, 2400f, 2200))
        val south = full.worldToScreen(ru.kartaopasnosti.ui.map.MapPoint(world.centerX, world.minY), full.overview).y
        assertEquals("Как v52: portrait по полной площади", 1479.196f, south, 0.1f)
    }

    @Test fun tabletLandscapeIsUnchangedFullScreen() {
        val m = fit(2400f, 1600f, ScreenClass.TABLET, true, 1447)
        assertEquals(1796.17f, m.overviewScale.toFloat(), 0.05f)
        assertEquals(ScreenRect(0f, 0f, 2400f, 1600f), overviewRectForFeed(ScreenClass.TABLET, true, 2400f, 1600f, 1447))
        assertEquals("logZoom overview", 0f, m.overview.logZoom)
    }

    @Test fun phoneRotationBetweenLandscapeAndPortraitRecalculatesModels() {
        val land = fit(2400f, 1080f, ScreenClass.PHONE, true, 928)
        val port = fit(1080f, 2400f, ScreenClass.PHONE, false, 2250)
        assertEquals(1289.56f, land.overviewScale.toFloat(), 0.05f)
        assertEquals(808.28f, port.overviewScale.toFloat(), 0.02f)
        assertTrue(land.overviewScale > port.overviewScale)
        val southLand = land.worldToScreen(ru.kartaopasnosti.ui.map.MapPoint(world.centerX, world.minY), land.overview).y
        val southPort = port.worldToScreen(ru.kartaopasnosti.ui.map.MapPoint(world.centerX, world.minY), port.overview).y
        assertTrue(southLand < 928f && southPort < 2400f)
    }

    @Test fun feedStateChangeUpdatesHvisAndOverview() {
        val collapsed = overviewRectForFeed(ScreenClass.PHONE, true, 2400f, 1080f, 928)
        val expanded = overviewRectForFeed(ScreenClass.PHONE, true, 2400f, 1080f, 700)
        assertEquals(928f, collapsed.bottom)
        assertEquals(700f, expanded.bottom)
        assertTrue(expanded.height < collapsed.height)
        val mCollapsed = fit(2400f, 1080f, ScreenClass.PHONE, true, 928)
        val mExpanded = fit(2400f, 1080f, ScreenClass.PHONE, true, 700)
        assertTrue(mExpanded.overviewScale < mCollapsed.overviewScale)
        val src = src("ui/src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt")
        assertTrue("overview пересчитывается по feedTopPx", src.contains("overviewRectForFeed(screenProfile.screenClass, isLandscape, width, height, feedTopPx)") && src.contains("feedTopPx"))
        assertTrue("onFeedTopChanged передаётся из EventFeedPanel", src.contains("onFeedTopChanged = { top -> if (top != feedTopPx) feedTopPx = top }"))
        val feed = src("ui/src/main/java/ru/kartaopasnosti/ui/components/EventFeed.kt")
        assertTrue("фактический верх измеряется onGloballyPositioned/positionInRoot", feed.contains("onGloballyPositioned") && feed.contains("positionInRoot().y.roundToInt()"))
    }

    @Test fun bannerWidthEqualsPhoneBlockNotScreenOnAllProfiles() {
        val phone = screenProfileFor(800f, 360f)
        val tablet = screenProfileFor(1164f, 777f)
        assertEquals(ScreenClass.PHONE, phone.screenClass)
        assertEquals(184f, phone.chipWidthDp)
        assertEquals(208f, tablet.chipWidthDp)
        assertTrue("PHONE banner 184dp, не ширина экрана 800dp", phone.chipWidthDp < 800f * 0.4f)
        val src = src("ui/src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt")
        assertTrue("внешний блок получает фактическую ширину профиля", src.contains("modifier = Modifier.width(screenProfile.chipWidthDp.dp)"))
        val dcc = src("ui/src/main/java/ru/kartaopasnosti/ui/components/DangerControlColumn.kt")
        assertTrue("зона плашки внутри Column блока fillMaxWidth = ширина блока", dcc.contains("AlertBannerHost(") && dcc.contains(".fillMaxWidth()"))
        assertFalse("на PHONE нет фиксированной высоты зоны, только по контенту", dcc.contains("if (compact) Modifier.height(BANNER_ZONE"))
        val banner = src("ui/src/main/java/ru/kartaopasnosti/ui/components/AlertBanner.kt")
        assertTrue("текст Чувашия полный, без maxLines/Ellipsis", !banner.contains("maxLines") && !banner.contains("TextOverflow.Ellipsis"))
    }
}
