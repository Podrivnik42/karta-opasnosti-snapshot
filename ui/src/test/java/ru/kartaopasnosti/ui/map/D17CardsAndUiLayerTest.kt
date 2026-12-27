package ru.kartaopasnosti.ui.map

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class D17CardsAndUiLayerTest {
    private fun src(path: String): String =
        listOf(File(path), File("ui/$path")).first { it.exists() }.readText(Charsets.UTF_8)

    @Test
    fun cityAndRiverCardsHaveFixedHeaderScrollableBodyAndGestureIsolation() {
        val sheet = src("src/main/java/ru/kartaopasnosti/ui/components/ScrollableSheet.kt")
        val header = sheet.indexOf("Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically)")
        val body = sheet.indexOf("Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), content = content)")
        assertNotNull("header", header); assertNotNull("body", body); assert(body > header)
        assert(sheet.contains(".heightIn(max = maxHeight)"))
        assert(sheet.contains(".clickable(enabled = true, onClick = {})"))
        assert(sheet.contains("BackHandler(onBack = onClose)"))
        assert(sheet.contains("IconButton(onClick = onClose"))
        assert(sheet.contains("closeContentDescription"))
        val city = src("src/main/java/ru/kartaopasnosti/ui/map/CityCard.kt")
        val river = src("src/main/java/ru/kartaopasnosti/ui/map/RiverCard.kt")
        assert(city.contains("ScrollableSheet(title = data.name"))
        assert(river.contains("ScrollableSheet(title = data.name"))
        assert(city.contains("closeContentDescription = \"Закрыть карточку\""))
        assert(river.contains("closeContentDescription = \"Закрыть карточку реки\""))
        val screen = src("src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt")
        assert(screen.contains("CityCardOverlay("))
        assert(screen.contains("RiverCardOverlay("))
        assert(screen.contains("cityCardTarget = null"))
        assert(screen.contains("riverCardName = null"))
        // Оверлей карточки не полноэкранный clickable: тап вне доходит до карты и закрывает.
        assert(screen.contains("contentAlignment = Alignment.Center"))
    }

    @Test
    fun uiZonesAreReservedBeforeAnyMapLabelsOnPhoneWidth() {
        val screen = src("src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt")
        val canvas = src("src/main/java/ru/kartaopasnosti/ui/map/DangerMapCanvas.kt")
        assert(screen.contains("uiExclusionRects: List<LabelRect> = remember(viewportSize, feedTopPx"))
        assert(screen.contains("LabelRect(0f, 0f, leftWidth, height)"))
        assert(screen.contains("if (feedTopPx > 0) add(LabelRect(0f, feedTopPx.toFloat(), width, height))"))
        assert(screen.contains("uiExclusionRects = uiExclusionRects"))
        assert(screen.contains("screenProfile.chipWidthDp.dp + 10.dp"))
        assert(canvas.contains("uiExclusionRects: List<LabelRect> = emptyList()"))
        assert(canvas.contains("ArrayList<LabelRect>().apply { addAll(uiExclusionRects) }"))
        assert(canvas.indexOf("addAll(uiExclusionRects)") < canvas.indexOf("drawRoadBadges("))
        assert(canvas.indexOf("addAll(uiExclusionRects)") < canvas.indexOf("visibleCityLabels(cityMarkers"))
        // Снапшот-аудит телефонной колонки: подпись, центрированная в левой зоне 220 px,
        // не размещается (null), а за её пределами — размещается.
        val occupied = listOf(LabelRect(0f, 0f, 220f, 700f))
        assertNull(
            LabelPlacement.placeLabel(
                centerX = 180f, centerY = 300f, pillWidth = 100f, pillHeight = 20f,
                canvasWidth = 400f, canvasHeight = 700f, edgeMargin = 8f,
                beaconOffset = 8f, gap = 3f, occupied = occupied,
            ),
        )
        assertNotNull(
            LabelPlacement.placeLabel(
                centerX = 310f, centerY = 300f, pillWidth = 100f, pillHeight = 20f,
                canvasWidth = 400f, canvasHeight = 700f, edgeMargin = 8f,
                beaconOffset = 8f, gap = 3f, occupied = occupied,
            ),
        )
        assertFalse(LabelRect(0f, 0f, 220f, 700f).intersects(LabelRect(230f, 100f, 330f, 120f), 3f))
    }
}
