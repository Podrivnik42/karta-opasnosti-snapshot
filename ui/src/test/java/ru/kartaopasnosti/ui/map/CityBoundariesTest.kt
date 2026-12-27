package ru.kartaopasnosti.ui.map

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CityBoundariesTest {
    private fun file(asset: String): File =
        listOf(File("../app/src/main/assets/$asset"), File("app/src/main/assets/$asset")).first { it.exists() }
    private fun src(path: String): String =
        listOf(File(path), File("ui/$path")).first { it.exists() }.readText(Charsets.UTF_8)
    private fun camera(): MapCameraModel = MapCameraModel(
        worldBounds = MapBounds(-2.5, -2.5, 2.5, 2.5), width = 1000f, height = 700f,
        overviewRect = ScreenRect(0f, 0f, 1000f, 700f), zoomRect = ScreenRect(0f, 0f, 1000f, 700f),
    )

    @Test
    fun assetContainsSimplifiedPolygonsForSubsetOfDirectoryAndFitsWeightBudget() {
        val raw = file("city_boundaries.json").readText(Charsets.UTF_8)
        val boundaries = CityBoundaryAssetLoader.decode(raw)
        val dir = CityDirectoryCodec.decode(file("cities_russia.json").readText(Charsets.UTF_8))
        assertEquals(506, boundaries.size)
        assertTrue(file("city_boundaries.json").length() in 500_000..1_500_000)
        assertTrue(boundaries.polygons.all { dir.findByName(it.name) != null })
        assertTrue(boundaries.polygons.all { it.rings.isNotEmpty() })
        // Города без полигона в OSM не ломают слой: их просто нет в списке.
        assertTrue(dir.size > boundaries.size)
        val noPolygon = dir.cities.first { boundaries.find(it.name) == null }
        assertFalse(visibleCityBoundaries(
            boundaries, CityDirectory(listOf(noPolygon)), camera(), camera().overview.copy(logZoom = 5f), 1000f, 700f,
        ).any { it.name == noPolygon.name })
    }

    @Test
    fun polygonsAppearAndDisappearByTierAndViewportFilter() {
        val near = DirectoryCity("Тест-Москва", 55.7505, 37.6175, tier = 1)
        val far = DirectoryCity("Тест-Дальний", -89.0, 100.0, tier = 1)
        fun boundary(name: String, lat: Double, lon: Double): CityBoundary {
            val pts = listOf(lat to lon, lat to lon + 0.2, lat + 0.2 to lon + 0.2, lat + 0.2 to lon, lat to lon)
            val flat = FloatArray(pts.size * 2)
            var minX = Double.MAX_VALUE; var minY = Double.MAX_VALUE
            var maxX = -Double.MAX_VALUE; var maxY = -Double.MAX_VALUE
            pts.forEachIndexed { i, (la, lo) ->
                val p = AlbersRussia.project(lo, la)
                flat[i * 2] = p.x.toFloat(); flat[i * 2 + 1] = p.y.toFloat()
                minX = minOf(minX, p.x); maxX = maxOf(maxX, p.x); minY = minOf(minY, p.y); maxY = maxOf(maxY, p.y)
            }
            return CityBoundary(name, listOf(flat), minX, minY, maxX, maxY)
        }
        val nearBoundary = boundary("Тест-Москва", 55.7505, 37.6175)
        val farBoundary = boundary("Тест-Дальний", -89.0, 100.0)
        val all = CityBoundaries(listOf(nearBoundary, farBoundary))
        val dir = CityDirectory(listOf(near, far))
        val model = camera()
        val moscowWorld = AlbersRussia.project(37.6175, 55.7505)
        val poseAt = { zoom: Float -> model.overview.copy(centerX = moscowWorld.x, centerY = moscowWorld.y, logZoom = zoom) }
        assertTrue(visibleCityBoundaries(all, dir, model, poseAt(0.99f), 1000f, 700f).isEmpty())
        assertEquals(listOf("Тест-Москва"), visibleCityBoundaries(all, dir, model, poseAt(1.0f), 1000f, 700f).map { it.name })
        // tier 5 ещё скрыт на 1.0, появляется на 4.5; обратный зум снова гасит.
        val dirTier5 = CityDirectory(listOf(near.copy(tier = 5), far))
        assertTrue(visibleCityBoundaries(all, dirTier5, model, poseAt(1.0f), 1000f, 700f).none { it.name == "Тест-Москва" })
        assertEquals(listOf("Тест-Москва"), visibleCityBoundaries(all, dirTier5, model, poseAt(4.5f), 1000f, 700f).map { it.name })
        assertTrue(visibleCityBoundaries(all, dirTier5, model, poseAt(4.4f), 1000f, 700f).isEmpty())
    }

    @Test
    fun layerIsBelowRoadsMarkersLabelsAndKeepsExistingCollisionSkip() {
        val canvas = src("src/main/java/ru/kartaopasnosti/ui/map/DangerMapCanvas.kt")
        val screen = src("src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt")
        assertTrue(canvas.contains("visibleCityBoundaries("))
        assertTrue(canvas.indexOf("visibleCityBoundaries(") < canvas.indexOf("roadHighlights(selectedRouteRef"))
        assertTrue(canvas.indexOf("visibleCityBoundaries(") < canvas.indexOf("drawRoadBadges("))
        assertTrue(canvas.contains("skipOnCollision = true"))
        assertTrue(screen.contains("cityBoundaries = boundaries"))
        assertTrue(screen.contains("CityBoundaryAssetLoader.load(assets)"))
    }
}
