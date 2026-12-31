package ru.kartaopasnosti.ui.map

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RiversTest {
    private fun file(asset: String): File =
        listOf(File("../app/src/main/assets/$asset"), File("app/src/main/assets/$asset")).first { it.exists() }
    private fun src(path: String): String =
        listOf(File(path), File("ui/$path")).first { it.exists() }.readText(Charsets.UTF_8)
    private fun rivers() = RiversAssetLoader.decode(file("rivers_russia.json").readText(Charsets.UTF_8))
    private fun directory() = CityDirectoryCodec.decode(file("cities_russia.json").readText(Charsets.UTF_8))

    @Test
    fun assetIsFilteredToRussiaAndHasMajorAndTributaryClasses() {
        val asset = rivers()
        assertEquals(151, asset.size)
        assertEquals(28, asset.rivers.count { it.major })
        val names = asset.rivers.map { it.name }.toSet()
        assertTrue(names.containsAll(listOf("Волга", "Обь", "Енисей", "Лена", "Амур")))
        assertTrue(asset.rivers.all { it.paths.isNotEmpty() })
        assertTrue("Natural Earth public domain", file("rivers_russia.json").readText(Charsets.UTF_8).contains("Public domain"))
        assertEquals(1.8f, riverLineWidthDp(true))
        assertEquals(0.9f, riverLineWidthDp(false))
    }

    @Test
    fun labelsFollowEchelonsAndReverseZoom() {
        assertTrue(riverLabelVisibleAtZoom(true, 1.0f))
        assertTrue(!riverLabelVisibleAtZoom(true, 0.99f))
        assertTrue(!riverLabelVisibleAtZoom(false, 1.0f))
        assertTrue(!riverLabelVisibleAtZoom(false, 2.99f))
        assertTrue(riverLabelVisibleAtZoom(false, 3.0f))
        assertTrue(!riverLabelVisibleAtZoom(false, 2.5f))
        // обратный зум: притоки гаснут раньше столбовых
        assertTrue(riverLabelVisibleAtZoom(true, 2.0f) && !riverLabelVisibleAtZoom(false, 2.0f))
    }

    @Test
    fun cardShowsNearestNamedRiverOnlyWithinThreshold() {
        val dir = directory(); val rs = rivers()
        fun card(name: String): CityCardData {
            val c = dir.findByName(name)!!
            return buildCityCard(name, c.lat, c.lon, dir, null, null, null, emptyList(), emptyList(), rivers = rs)
        }
        assertEquals("Волга", card("Волгоград").riverName)
        assertEquals("Обь", card("Новосибирск").riverName)
        assertEquals("Кама", card("Пермь").riverName)
        assertEquals(null, card("Москва").riverName)
        assertEquals("Волга", riverForCity(rs, dir.findByName("Казань")!!.lat, dir.findByName("Казань")!!.lon))
        assertEquals(null, riverForCity(rs, 0.0, 0.0))
        val source = src("src/main/java/ru/kartaopasnosti/ui/map/CityCard.kt")
        assertTrue(source.contains("CardRow(\"Река\""))
        assertTrue(source.contains("riverForCity(rivers, lat, lon)"))
    }

    @Test
    fun riverLayerIsBelowCitiesRoadsAndUsesCollisionSkippedLabels() {
        val canvas = src("src/main/java/ru/kartaopasnosti/ui/map/DangerMapCanvas.kt")
        val overlay = src("src/main/java/ru/kartaopasnosti/ui/map/SoftwareRiverOverlayRenderer.kt")
        val rivers = canvas.indexOf("SOFTWARE-OVERLAY рек")
        val labels = canvas.indexOf("Д-18: подписи рек")
        val cityLabels = canvas.indexOf("cityLabelHits.hits = collectedCityHits")
        val selected = canvas.indexOf("Контуры всех «Моих регионов»")
        assertTrue(rivers >= 0 && rivers < labels)
        assertTrue(cityLabels < labels && labels < selected)
        assertTrue(overlay.contains("riverLineWidthDp(false)"))
        assertTrue(overlay.contains("riverLineWidthDp(true)"))
        assertTrue(overlay.contains("0x5D, 0x8F, 0xBA"))
        assertEquals("не более двух стилевых drawPath на весь композит", 2, Regex("canvas\\.drawPath").findAll(overlay).count())
        assertTrue(canvas.contains("riverLabelVisibleAtZoom(it.major, currentPose.logZoom)"))
        assertTrue(canvas.contains("skipOnCollision = true"))
        val screen = src("src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt")
        assertTrue(screen.contains("rivers = rivers"))
        assertTrue(screen.contains("RiversAssetLoader.load(assets)"))
    }

    @Test
    fun viewportFilterKeepsOnlyVisibleRiverBBoxes() {
        val model = MapCameraModel(
            worldBounds = MapBounds(-2.5, -2.5, 2.5, 2.5), width = 1000f, height = 700f,
            overviewRect = ScreenRect(0f, 0f, 1000f, 700f), zoomRect = ScreenRect(0f, 0f, 1000f, 700f),
        )
        val near = AlbersRussia.project(37.6175, 55.7505)
        val far = AlbersRussia.project(100.0, -89.0)
        val a = RiverFeature("Близкая", true, 1, listOf(floatArrayOf(near.x.toFloat(), near.y.toFloat(), near.x.toFloat() + 0.01f, near.y.toFloat())), near, near.x, near.y, near.x + 0.01, near.y)
        val b = RiverFeature("Далёкая", true, 1, listOf(floatArrayOf(far.x.toFloat(), far.y.toFloat(), far.x.toFloat() + 0.01f, far.y.toFloat())), far, far.x, far.y, far.x + 0.01, far.y)
        val visible = visibleRiverFeatures(Rivers(listOf(a, b)), model, model.overview.copy(centerX = near.x, centerY = near.y, logZoom = 2f), 1000f, 700f)
        assertEquals(listOf("Близкая"), visible.map { it.name })
    }
}
