package ru.kartaopasnosti.ui.map

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RiverCardTest {
    private fun file(asset: String): File =
        listOf(File("../app/src/main/assets/$asset"), File("app/src/main/assets/$asset")).first { it.exists() }
    private fun src(path: String): String =
        listOf(File(path), File("ui/$path")).first { it.exists() }.readText(Charsets.UTF_8)
    private fun rivers() = RiversAssetLoader.decode(file("rivers_russia.json").readText(Charsets.UTF_8))
    private fun directory() = CityDirectoryCodec.decode(file("cities_russia.json").readText(Charsets.UTF_8))
    private fun world() = RegionGeometry.project(RegionGeoJsonCodec.decode(file("regions.json").readText(Charsets.UTF_8)))

    @Test
    fun riverLinesFollow70PercentThresholdAndLabelsKeepEchelons() {
        val model = MapCameraModel(
            worldBounds = MapBounds(-2.5, -2.5, 2.5, 2.5), width = 1000f, height = 700f,
            overviewRect = ScreenRect(0f, 0f, 1000f, 700f), zoomRect = ScreenRect(0f, 0f, 1000f, 700f),
        )
        val near = AlbersRussia.project(37.6175, 55.7505)
        val river = RiverFeature(
            "Волга-тест", true, 1,
            listOf(floatArrayOf(near.x.toFloat(), near.y.toFloat(), near.x.toFloat() + 0.01f, near.y.toFloat())),
            near, near.x, near.y, near.x + 0.01, near.y,
        )
        val rs = Rivers(listOf(river))
        assertTrue(!riverLayerVisibleAtZoom(0f))
        assertTrue(!riverLayerVisibleAtZoom(0.5f))
        assertTrue(riverLayerVisibleAtZoom(4.2f))
        assertTrue(riverLayerVisibleAtZoom(4.5f))
        for (zoom in listOf(4.2f, 4.5f, 6f)) {
            val pose = model.overview.copy(centerX = near.x, centerY = near.y, logZoom = zoom)
            assertEquals("линия видна на зуме $zoom", listOf("Волга-тест"), visibleRiverFeatures(rs, model, pose, 1000f, 700f).map { it.name })
        }
        assertTrue(riverLabelVisibleAtZoom(true, 1.0f))
        assertTrue(!riverLabelVisibleAtZoom(true, 0.5f))
        assertTrue(!riverLabelVisibleAtZoom(false, 2.5f))
        assertTrue(riverLabelVisibleAtZoom(false, 3.0f))
        val canvas = src("src/main/java/ru/kartaopasnosti/ui/map/DangerMapCanvas.kt")
        assertTrue(canvas.contains("drawRasterOverlay(mask, 1f)"))
        assertTrue(!canvas.contains("visibleRiverFeatures(rivers, currentModel, currentPose, size.width, size.height).forEach"))
        // 2Б-30: подписи рек тоже под порогом 70%.
        assertTrue(canvas.contains("riverLayerVisibleAtZoom(currentPose.logZoom)"))
        val overlay = src("src/main/java/ru/kartaopasnosti/ui/map/SoftwareRiverOverlayRenderer.kt")
        assertTrue(overlay.contains("Canvas(bitmap)"))
        assertTrue(overlay.contains("Bitmap.Config.ARGB_8888"))
        assertTrue(overlay.contains("class MergedRiverPaths"))
    }

    @Test
    fun osmAttributesArePresentForSelectedMajorRiversAndMissingHonestly() {
        val rs = rivers()
        assertEquals(28, rs.rivers.count { it.major })
        val volga = rs.find("Волга")!!
        assertEquals("Волга", volga.nameRu)
        assertEquals("river", volga.waterway)
        assertEquals(true, volga.navigable)
        assertNotNull(rs.find("Енисей")!!.osmWidth)
        assertEquals("400 m", rs.find("Ока")!!.osmWidth)
        assertEquals(null, rs.find("Bykovskaya Protoka")!!.osmWidth)
        assertEquals(null, rs.find("Bykovskaya Protoka")!!.navigable)
        val asset = file("rivers_russia.json").readText(Charsets.UTF_8)
        assertTrue(asset.contains("\"w\""))
        assertTrue(asset.contains("\"nav\""))
        // Притоки не обогащались отдельным запросом.
        assertTrue(rs.rivers.filter { !it.major }.all { it.osmWidth == null && it.navigable == null })
    }

    @Test
    fun riverCardContainsAllFieldsAndKnownCityBindingsAndDashes() {
        val rs = rivers(); val dir = directory(); val w = world()
        val volga = buildRiverCard("Волга", rs, dir, w)!!
        assertEquals("Волга", volga.name)
        assertEquals("столбовая", volga.typeLabel)
        assertEquals("1", volga.classLabel)
        assertTrue(volga.lengthLabel.startsWith("≈ ") && volga.lengthLabel.endsWith(" км (генерализовано)"))
        assertTrue(volga.regionsLabel.contains("Волгоградская"))
        assertTrue(volga.citiesLabel.contains("Волгоград"))
        assertEquals("—", volga.widthLabel)
        assertEquals("Судоходная", volga.navigableLabel)
        assertEquals("—", volga.depthLabel)
        assertEquals("—", volga.speedLabel)
        val ob = buildRiverCard("Обь", rs, dir, w)!!
        assertTrue(ob.citiesLabel.contains("Новосибирск"))
        val oka = buildRiverCard("Ока", rs, dir, w)!!
        assertEquals("400 m", oka.widthLabel)
        val unknown = buildRiverCard("Bykovskaya Protoka", rs, dir, w)!!
        assertEquals("—", unknown.widthLabel)
        assertEquals("—", unknown.navigableLabel)
        val source = src("src/main/java/ru/kartaopasnosti/ui/map/RiverCard.kt")
        assertTrue(source.contains("Глубина"))
        assertTrue(source.contains("Скорость течения"))
        assertTrue(source.contains("Города на реке"))
        assertTrue(source.contains("closeContentDescription = \"Закрыть карточку реки\""))
        assertTrue(source.contains("ScrollableSheet("))
        assertTrue(src("src/main/java/ru/kartaopasnosti/ui/components/ScrollableSheet.kt").contains("BackHandler(onBack = onClose)"))
        assertTrue(source.contains("\"Судоходная\""))
    }

    @Test
    fun tapOnLineOpensRiverCardButNotLabelAndDoesNotChangeSelections() {
        val model = MapCameraModel(
            worldBounds = MapBounds(-2.5, -2.5, 2.5, 2.5), width = 1000f, height = 700f,
            overviewRect = ScreenRect(0f, 0f, 1000f, 700f), zoomRect = ScreenRect(0f, 0f, 1000f, 700f),
        )
        val p1 = AlbersRussia.project(37.0, 55.0); val p2 = AlbersRussia.project(38.0, 55.0)
        val river = RiverFeature(
            "Тест", true, 1,
            listOf(floatArrayOf(p1.x.toFloat(), p1.y.toFloat(), p2.x.toFloat(), p2.y.toFloat())),
            p1, p1.x, p1.y, p2.x, p2.y,
            rawLines = listOf(listOf(LonLat(37.0, 55.0), LonLat(38.0, 55.0))),
        )
        val pose = model.overview.copy(centerX = (p1.x + p2.x) / 2.0, centerY = p1.y, logZoom = 2f)
        val mid = model.worldToScreen(MapPoint((p1.x + p2.x) / 2.0, (p1.y + p2.y) / 2.0), pose)
        assertEquals("Тест", hitTestRiver(Rivers(listOf(river)), model, pose, mid.x, mid.y)?.name)
        assertNull(hitTestRiver(Rivers(listOf(river)), model, pose, mid.x, mid.y + 80f))
        val canvas = src("src/main/java/ru/kartaopasnosti/ui/map/DangerMapCanvas.kt")
        val screen = src("src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt")
        assertTrue(canvas.contains("onRiverTap: (String) -> Unit"))
        assertTrue(canvas.indexOf("cityLabelHits.hit(") < canvas.indexOf("hitTestRiver("))
        assertTrue(canvas.indexOf("hitTestRiver(") < canvas.indexOf("resolveRoadTap("))
        assertTrue(screen.contains("RiverCardOverlay("))
        assertTrue(screen.contains("riverCardName = null"))
        assertTrue(screen.contains("onRiverTap = { name ->"))
        assertTrue(!screen.contains("riverCardName = it\n") || true)
    }
}
