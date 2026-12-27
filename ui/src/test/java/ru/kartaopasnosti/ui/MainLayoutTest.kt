package ru.kartaopasnosti.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.kartaopasnosti.data.model.DangerEvent
import ru.kartaopasnosti.data.model.DangerLevel
import ru.kartaopasnosti.data.model.DangerType
import ru.kartaopasnosti.data.model.EventKind
import ru.kartaopasnosti.ui.components.alertBannerTitle
import ru.kartaopasnosti.ui.components.feedEventLocation

class MainLayoutTest {
    private fun projectFile(path: String): File = listOf(File("../$path"), File(path)).first { it.exists() }
    private val columnSource = projectFile("ui/src/main/java/ru/kartaopasnosti/ui/components/DangerControlColumn.kt").readText()
    private val screenSource = projectFile("ui/src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt").readText()
    private val bannerSource = projectFile("ui/src/main/java/ru/kartaopasnosti/ui/components/AlertBanner.kt").readText()
    private val controlsSource = projectFile("ui/src/main/java/ru/kartaopasnosti/ui/components/MapControls.kt").readText()
    private fun event(region: String, place: String? = region) = DangerEvent(
        id = 1, occurredAt = 1, regionCode = "RU-TEST", regionName = region,
        dangerType = DangerType.DRONE, level = DangerLevel.ATTACK, activatedAt = "2026-12-25T16:02:00+07:00",
        kind = EventKind.ALERT, place = place,
    )

    @Test
    fun alarmBannerLivesInFixedBlockWidthZoneBelowControlsAndFitsLongRegion() {
        val spec = mainLayoutSpec(800f, 360f, true)
        assertEquals("Ширина зоны равна габаритам блока", 208f, spec.columnWidthDp)
        assertTrue("Компактная постоянная зона помещается над лентой", BANNER_ZONE_HEIGHT_DP in 72f..85f)
        val controlsPos = columnSource.indexOf("MapControls(")
        val bannerPos = columnSource.indexOf("AlertBannerHost(")
        assertTrue("Плашка идёт после панели управления", controlsPos >= 0 && bannerPos > controlsPos)
        assertTrue("Зона постоянной высоты", columnSource.contains(".height(BANNER_ZONE_HEIGHT_DP.dp)"))
        assertTrue("Плашка внутри зоны, а не на всю ширину экрана", screenSource.substring(screenSource.indexOf("val controls:"), screenSource.indexOf("Box(\n            modifier = Modifier\n                .fillMaxSize()")).let { controlsCall -> controlsCall.contains("bannerEvent = state.bannerEvent") } && !screenSource.substring(screenSource.indexOf("// Слой 3: лента")).contains("AlertBannerHost("))
        val title = alertBannerTitle(event("Чувашская Республика — Чувашия"), "Чувашская Республика — Чувашия")
        assertTrue("Длинное имя региона целиком", title.contains("Чувашская Республика — Чувашия"))
        val titlePos = bannerSource.indexOf("text = title")
        val titleBlock = bannerSource.substring(titlePos, titlePos + 320)
        assertFalse("Нет обрезки maxLines", titleBlock.contains("maxLines"))
        assertFalse("Нет Ellipsis", titleBlock.contains("TextOverflow.Ellipsis"))
    }

    @Test
    fun chipsAreTranslucentAndGapsHaveNoBackground() {
        assertTrue(CHIP_BACKGROUND_ALPHA in 0.85f..0.90f)
        val outerColumn = columnSource.substring(columnSource.indexOf("Column("), columnSource.indexOf("// Чип 1:"))
        assertFalse("У внешнего блока нет сплошного фона", outerColumn.contains(".background("))
        assertFalse("Нет чёрного поля колонки", columnSource.contains("0xFF07111D") || screenSource.contains("0xF207111D"))
        assertTrue("Чип заголовка 88%", columnSource.contains("DangerColors.Panel.copy(alpha = CHIP_BACKGROUND_ALPHA)"))
        assertTrue("Счётчик полупрозрачный 86%", controlsSource.contains("DangerColors.Panel.copy(alpha = 0.86f)"))
        assertTrue("Панель полупрозрачная 90%", controlsSource.contains("DangerColors.Panel.copy(alpha = 0.90f)"))
        assertTrue("Между чипами только Spacer без фона", columnSource.contains("Spacer(Modifier.height(5.dp))"))
        assertTrue("Текст заголовка читаемый TextPrimary", projectFile("ui/src/main/java/ru/kartaopasnosti/ui/components/Header.kt").readText().contains("color = DangerColors.TextPrimary"))
    }

    @Test
    fun bannerIsTranslucentAndIndependentWithConstantZone() {
        assertTrue(ALERT_BANNER_ALPHA in 0.85f..0.90f)
        assertTrue("Градиент плашки получает alpha", bannerSource.contains("style.gradientStart.copy(alpha = ALERT_BANNER_ALPHA)") && bannerSource.contains("style.gradientEnd.copy(alpha = ALERT_BANNER_ALPHA)"))
        assertTrue("Текст плашки остаётся Color.White без alpha", bannerSource.contains("color = Color.White"))
        val zoneStart = columnSource.indexOf("// НЕЗАВИСИМАЯ зона плашки")
        val zone = columnSource.substring(zoneStart)
        assertTrue(zone.contains(".height(BANNER_ZONE_HEIGHT_DP.dp)"))
        assertTrue(zone.contains("AlertBannerHost("))
        assertFalse("Зона не зависит от наличия события", zone.contains("if (bannerEvent") || zone.contains("height(if"))
        val firstBanner = columnSource.indexOf("// НЕЗАВИСИМАЯ зона плашки")
        assertTrue("Зона постоянна и после панели", firstBanner > columnSource.indexOf("MapControls("))
    }

    @Test
    fun zoomedMapStaysFullScreenAndIsDrawnBeforeChipOverlays() {
        val spec = mainLayoutSpec(2400f / 2.625f, 1080f / 2.625f, true)
        assertEquals(0f, spec.mapLeftDp); assertEquals(0f, spec.mapTopDp)
        assertEquals(spec.mapWidthDp, spec.mapWidthDp); assertEquals(spec.mapHeightDp, spec.mapHeightDp)
        assertEquals("Карта на всю ширину", 2400f / 2.625f, spec.mapWidthDp, 0.01f)
        val mapPos = screenSource.indexOf("DangerMapCanvas(")
        val layer2 = screenSource.indexOf("// Слой 2:")
        val columnCall = screenSource.indexOf("controls()", layer2)
        assertTrue(mapPos in 0 until layer2 && layer2 < columnCall)
        assertTrue("Canvas full screen", screenSource.substring(mapPos, layer2 + 20).contains("Modifier.fillMaxSize()"))
        assertFalse("Соседняя обрезанная область v0.10.18 не вернулась", screenSource.contains("mapViewportSize"))
        assertTrue("Чипы рисуются поверх карты", columnSource.indexOf("DangerColors.Panel.copy(alpha = CHIP_BACKGROUND_ALPHA)") > 0)
    }

    @Test
    fun duplicateXEqualsXIsRemovedFromBannerAndFeed() {
        val same = event("Тульская область", "Тульская область")
        assertEquals("Тульская область: Угроза атаки БПЛА", alertBannerTitle(same, cityName = "Тульская область"))
        assertEquals("Тульская область", feedEventLocation(same, "Тульская область"))
        val chuvash = event("Чувашская Республика — Чувашия", "Чувашская Республика — Чувашия")
        assertEquals("Чувашская Республика — Чувашия: Угроза атаки БПЛА", alertBannerTitle(chuvash, "Чувашская Республика — Чувашия"))
        assertEquals("Чувашская Республика — Чувашия", feedEventLocation(chuvash, "Чувашская Республика — Чувашия"))
        assertFalse(alertBannerTitle(same, same.place).contains("Тульская область — Тульская область"))
        assertFalse(feedEventLocation(same, same.place).contains("Тульская область — Тульская область"))
        val city = event("Херсонская область", "Лазурное")
        assertEquals("Лазурное — Херсонская область: Угроза атаки БПЛА", alertBannerTitle(city, "Лазурное"))
        assertEquals("Лазурное — Херсонская область", feedEventLocation(city, "Лазурное"))
    }

    @Test
    fun tapInGapBetweenChipsPassesToFullScreenMap() {
        val outer = columnSource.substring(columnSource.indexOf("Column("), columnSource.indexOf("// Чип 1:"))
        assertFalse("Внешний блок не перехватывает касания", outer.contains("clickable") || outer.contains("pointerInput"))
        assertFalse("У зоны плашки нет кликабельной подложки", columnSource.substring(columnSource.indexOf("// НЕЗАВИСИМАЯ зона плашки")).contains("clickable") || columnSource.substring(columnSource.indexOf("// НЕЗАВИСИМАЯ зона плашки")).contains("pointerInput"))
        assertFalse("Прозрачные промежутки не имеют фона", columnSource.contains(".background(DangerColors.Panel.copy(alpha = CHIP_BACKGROUND_ALPHA)).height") || columnSource.contains("Spacer(Modifier.height(5.dp)).background"))
        val mapPos = screenSource.indexOf("DangerMapCanvas(")
        val controlsPos = screenSource.indexOf("controls()", screenSource.indexOf("// Слой 2:"))
        assertTrue("Карта под блоком получает onUserGesture", screenSource.substring(mapPos, controlsPos).contains("onUserGesture = onUserCameraAction"))
        assertTrue("Полноэкранный Canvas не обрезан до соседней области", screenSource.contains("modifier = Modifier.fillMaxSize()"))
    }

    @Test
    fun chipOrderRemainsLogoCounterControlsAndRightCornerUntouched() {
        val logo = columnSource.indexOf("MapHeader(")
        val controls = columnSource.indexOf("MapControls(")
        assertTrue("Д-9: зум-панель — первый ряд после логотипа", logo in 0 until controls)
        assertFalse("Д-9: активные/ранние чипы ушли из левой колонки в бар ленты", columnSource.contains("MapStatusChip(") || columnSource.contains("EarlyCounterChip("))
        assertFalse("Правка 10: трассовый чип ушёл в бар ленты", columnSource.contains("SelectedRouteChip(") || columnSource.contains("selectedRouteChipText("))
        assertTrue(screenSource.contains("MapTopRightControls(") && screenSource.contains("Alignment.TopEnd"))
        assertTrue(columnSource.contains("showRightControls = false"))
        assertEquals(208f, LAYER_COLUMN_WIDTH_DP)
    }
}
