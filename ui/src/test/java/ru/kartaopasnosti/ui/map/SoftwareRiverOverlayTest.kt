package ru.kartaopasnosti.ui.map

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.kartaopasnosti.data.settings.AppSettings

/** Р-26.3 / SOFT-OVERLAY: реки — программный буфер и отдельный тумблер «Слой рек». */
class SoftwareRiverOverlayTest {
    private fun src(path: String): String =
        listOf(File(path), File("../$path"), File("ui/$path")).first { it.exists() }.readText(Charsets.UTF_8)

    @Test
    fun riversUseOneMergedSoftwarePathCompositeInOwnBitmap() {
        val overlay = src("src/main/java/ru/kartaopasnosti/ui/map/SoftwareRiverOverlayRenderer.kt")
        assertTrue(overlay.contains("android.graphics.Canvas"))
        assertTrue(overlay.contains("Canvas(bitmap)"))
        assertTrue(overlay.contains("Bitmap.Config.ARGB_8888"))
        assertTrue(overlay.contains("private class MergedRiverPaths"))
        assertTrue(overlay.contains("val major = Path()"))
        assertTrue(overlay.contains("val minor = Path()"))
        assertTrue(overlay.contains("target.moveTo(flat[0], flat[1])"))
        assertTrue(overlay.contains("target.lineTo(flat[i], flat[i + 1])"))
        // Ни Compose Path на реку, ни Path внутри горячего кадра, ни GL Offscreen.
        assertFalse(overlay.contains("asAndroidPath()"))
        assertFalse(overlay.contains("riverPaths"))
        assertFalse(overlay.contains("graphicsLayer"))
        assertFalse(overlay.contains("RenderEffect"))
        assertTrue(overlay.contains("data class RiverMask"))
        // Единственный общий композит из двух стилевых под-Path (28 магистралей/123 притока),
        // а не 151 отдельный Path и не 151 drawPath на буфер.
        assertEquals(2, Regex("canvas\\.drawPath").findAll(overlay).count())
        assertTrue(overlay.contains("if (merged.minorSubpaths > 0)"))
        assertTrue(overlay.contains("if (merged.majorSubpaths > 0)"))
    }

    @Test
    fun mainRasterIsRgb565WithFifteenPercentOverscan() {
        val renderer = src("src/main/java/ru/kartaopasnosti/ui/map/StaticMapRasterRenderer.kt")
        val canvas = src("src/main/java/ru/kartaopasnosti/ui/map/DangerMapCanvas.kt")
        assertTrue(renderer.contains("Bitmap.Config.RGB_565"))
        assertTrue(canvas.contains("model.width * 0.15"))
        assertTrue(canvas.contains("model.height * 0.15"))
        assertTrue(canvas.contains("SoftwareRiverOverlayRenderer.render("))
        // Векторного прохода по рекам в горячем Canvas больше нет.
        assertFalse(canvas.contains("visibleRiverFeatures(rivers, currentModel, currentPose, size.width, size.height).forEach"))
        assertFalse(canvas.contains("buildRiverPath"))
    }

    @Test
    fun separateRiverMaskIsDrawnWithBasePoseTransformAndCrossfade() {
        val canvas = src("src/main/java/ru/kartaopasnosti/ui/map/DangerMapCanvas.kt")
        val overlayBlock = canvas.substring(canvas.indexOf("fun drawRasterOverlay"), canvas.indexOf("val outgoing = outgoingRaster"))
        assertTrue(overlayBlock.contains("mask: RiverMask"))
        assertTrue(overlayBlock.contains("rasterFrameTransform("))
        assertTrue(overlayBlock.contains("mask.downsample"))
        assertTrue(overlayBlock.contains("mask.marginPx"))
        assertTrue(overlayBlock.contains("if (overlay.isRecycled) return"))
        assertTrue(overlayBlock.contains("drawImage("))
        assertTrue(!overlayBlock.contains("Path()"))
        assertTrue(canvas.contains("tween(durationMillis = 120)"))
        assertTrue(canvas.contains("drawRasterOverlay(outRiver, 1f - rasterFade.value)"))
        assertTrue(canvas.contains("drawRasterOverlay(mask, 1f)"))
        // Новый базовый слой непрозрачен под гаснущим старым: без тёмного просвета на краю.
        assertTrue(canvas.contains("drawRasterStatic(layerToDraw, 1f)"))
        assertTrue(canvas.contains("drawRasterStatic(outgoing, 1f - rasterFade.value)"))
        assertTrue(canvas.indexOf("drawRasterStatic(layerToDraw, 1f)") < canvas.indexOf("drawRasterStatic(outgoing, 1f - rasterFade.value)"))
        // Реки вынесены из RasterLayer: отдельное владение и отдельное освобождение.
        val raster = src("src/main/java/ru/kartaopasnosti/ui/map/StaticMapRasterRenderer.kt")
        assertFalse(raster.contains("riverOverlay: Bitmap?"))
        val riverRenderer = src("src/main/java/ru/kartaopasnosti/ui/map/SoftwareRiverOverlayRenderer.kt")
        assertTrue(riverRenderer.contains("data class RiverMask"))
        assertTrue(canvas.contains("var riverMask by remember"))
        assertTrue(canvas.contains("var outgoingRiver by remember"))
    }

    @Test
    fun riverToggleDefaultsOnPersistsAndDoesNotRestartConnection() {
        val defaults = AppSettings()
        assertTrue("слой рек по умолчанию ВКЛ", defaults.riversLayerEnabled)
        assertEquals(defaults.connectionKey, defaults.copy(riversLayerEnabled = false).connectionKey)
        val repo = src("data/src/main/java/ru/kartaopasnosti/data/settings/SharedPreferencesSettingsRepository.kt")
        assertTrue(repo.contains("KEY_RIVERS_ENABLED = \"rivers_layer_enabled\""))
        assertTrue(repo.contains("getBoolean(KEY_RIVERS_ENABLED, true)"))
        assertTrue(repo.contains("putBoolean(KEY_RIVERS_ENABLED, next.riversLayerEnabled)"))
        val settings = src("src/main/java/ru/kartaopasnosti/ui/settings/SettingsSheet.kt")
        assertTrue(settings.contains("SectionLabel(\"СЛОИ\")"))
        assertTrue(settings.contains("title = \"Слой рек\""))
        assertTrue(settings.contains("checked = settings.riversLayerEnabled"))
        assertTrue(settings.contains("onCheckedChange = onRiversLayerChange"))
        val screen = src("src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt")
        assertTrue(screen.contains("riversLayerEnabled = state.settings.riversLayerEnabled"))
        assertTrue(screen.contains("onRiversLayerChange = viewModel::setRiversLayerEnabled"))
    }

    @Test
    fun offFullyRecyclesRiverMaskAndOnRestoresLazilyWithoutBaseRebuild() {
        val canvas = src("src/main/java/ru/kartaopasnosti/ui/map/DangerMapCanvas.kt")
        val offBlock = canvas.substring(canvas.indexOf("if (!riversLayerEnabled) {"), canvas.indexOf("if (sameShown)"))
        assertTrue(offBlock.contains("outgoingRiver?.recycle()"))
        assertTrue(offBlock.contains("riverMask?.recycle()"))
        assertTrue(offBlock.contains("riverMask = null"))
        assertTrue(offBlock.contains("riverMaskSource = null"))
        val lazyBlock = canvas.substring(canvas.indexOf("if (sameShown) {"), canvas.indexOf("val landFillsArgb"))
        assertTrue("ON после OFF не пересобирает базовый растр", !lazyBlock.contains("StaticMapRasterRenderer.render"))
        assertTrue(lazyBlock.contains("riverMask == null || riverMaskSource !== rivers"))
        assertTrue(lazyBlock.contains("SoftwareRiverOverlayRenderer.render("))
        assertTrue(lazyBlock.contains("riverMaskSource = restored?.let { rivers }"))
        // OFF: ни рисования, ни подписей/хит-теста рек; госграница/города не зависят от тумблера.
        assertTrue(canvas.contains("val outRiver = outgoingRiver"))
        // 2Б-30: старый полноэкранный RiverMask отключён; реки — в тайлах с порогом 70%.
        assertTrue(canvas.contains("val riverOverlayEnabled = false"))
        assertTrue(canvas.contains("if (riverOverlayEnabled && riversLayerEnabled) {"))
        assertTrue(canvas.contains("if (riversLayerEnabled && rivers != null && riverLayerVisibleAtZoom(currentPose.logZoom)) {"))
        assertTrue(canvas.contains("val currentRivers by rememberUpdatedState(if (riversLayerEnabled) rivers else null)"))
        // Сам Path-композит живёт только внутри render(): при OFF на него нет ссылок из состояния.
        assertTrue(!canvas.contains("val riverPaths"))
    }

    @Test
    fun overlayDownsampleCutsBufferMemoryButPreservesCoverage() {
        assertEquals(4, RIVER_OVERLAY_DOWNSAMPLE)
        // 3200x2136 viewport + 15% полей -> half-res RGB565 ≈5.51 МиБ; overlay ARGB/4 ≈2.76 МиБ.
        val w = 3200 + 2 * kotlin.math.ceil(3200 * 0.15).toInt()
        val h = 2136 + 2 * kotlin.math.ceil(2136 * 0.15).toInt()
        assertEquals(2, RASTER_STATIC_DOWNSAMPLE)
        val rgb565 = ((w + 1) / 2).toLong() * ((h + 1) / 2) * 2L
        val overlayHalf = ((w + 3) / 4).toLong() * ((h + 3) / 4) * 4L
        assertEquals(5_778_240L, rgb565)
        assertEquals(2_891_200L, overlayHalf)
    }
}
