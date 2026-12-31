package ru.kartaopasnosti.ui.map

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.cos
import kotlin.math.hypot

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
    fun assetCoversAll2673WithActualAndConditionalPolygonsAndRadiiByTier() {
        val raw = file("city_boundaries.json").readText(Charsets.UTF_8)
        val boundaries = CityBoundaryAssetLoader.decode(raw)
        val dir = CityDirectoryCodec.decode(file("cities_russia.json").readText(Charsets.UTF_8))
        assertEquals(2673, boundaries.size)
        assertEquals(516, boundaries.polygons.count { !it.conditional })
        assertEquals(2157, boundaries.polygons.count { it.conditional })
        assertEquals(2673, boundaries.polygons.count { !it.conditional } + boundaries.polygons.count { it.conditional })
        assertTrue(file("city_boundaries.json").length() <= 2_500_000)
        assertTrue(boundaries.polygons.all { b -> dir.cities.any { it.name == b.name && kotlin.math.abs(it.lat - b.lat) < 1e-4 && kotlin.math.abs(it.lon - b.lon) < 1e-4 } })
        assertTrue(boundaries.polygons.all { it.rings.isNotEmpty() })
        val json = Json.parseToJsonElement(raw).jsonObject
        val radii = json["conditional_radius_km"]!!.jsonObject.mapValues { it.value.jsonPrimitive.content.toDouble() }
        assertEquals(mapOf("1" to 8.0, "2" to 5.0, "3" to 3.0, "4" to 1.5, "5" to 0.8), radii)
        for (tier in 1..5) {
            val sample = json["polygons"]!!.jsonArray.first { element ->
                val o = element.jsonObject
                val cVal = o["c"]?.jsonPrimitive?.content
                val name = o["n"]!!.jsonPrimitive.content
                val lat = o["lat"]!!.jsonPrimitive.content.toDouble()
                val lon = o["lon"]!!.jsonPrimitive.content.toDouble()
                cVal == "1" && dir.cities.any {
                    it.name == name && kotlin.math.abs(it.lat - lat) < 1e-4 &&
                        kotlin.math.abs(it.lon - lon) < 1e-4 && it.tier == tier
                }
            }.jsonObject
            val ring = sample["rings"]!!.jsonArray.first().jsonArray
            val lat = sample["lat"]!!.jsonPrimitive.content.toDouble()
            val lon = sample["lon"]!!.jsonPrimitive.content.toDouble()
            val maxKm = ring.maxOf { point ->
                val pair = point.jsonArray
                val dlat = pair[1].jsonPrimitive.content.toDouble() - lat
                val dlon = (pair[0].jsonPrimitive.content.toDouble() - lon) * cos(Math.toRadians(lat))
                hypot(dlat, dlon) * 111.195
            }
            assertEquals(radii.getValue(tier.toString()), maxKm, 0.25)
        }
        // Пустой источник не ломает слой (без полигона — просто нет границы).
        assertTrue(visibleCityBoundaries(CityBoundaries(emptyList()), dir, camera(), camera().overview.copy(logZoom = 5f), 1000f, 700f).isEmpty())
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
            return CityBoundary(name = name, lat = lat, lon = lon, rings = listOf(flat), minX = minX, minY = minY, maxX = maxX, maxY = maxY)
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
        // 13б/2в: админграницы городов — в едином software base-растре; динамические
        // подсветка трасс/бейджи/подписи остаются выше на основном Canvas.
        val renderer = src("src/main/java/ru/kartaopasnosti/ui/map/StaticMapRasterRenderer.kt")
        assertTrue(renderer.contains("visibleCityBoundaries("))
        assertTrue(renderer.contains("paint(android.graphics.Color.argb(20, 0x8F, 0xA8, 0xBC), Paint.Style.FILL)"))
        assertTrue(renderer.contains("paint(android.graphics.Color.argb(148, 0x8F, 0xA8, 0xBC), Paint.Style.STROKE, 1.4f)"))
        assertTrue(!canvas.contains("visibleCityBoundaries("))
        // 2Б-27: подсветка трасс перенесена в offscreen selection-overlay.
        assertTrue(renderer.contains("roadHighlights(selectedRouteRefs)"))
        assertTrue(canvas.contains("drawRoadBadges("))
        assertTrue(canvas.contains("skipOnCollision = true"))
        assertTrue(renderer.contains("Paint.Style.FILL"))
        val card = src("src/main/java/ru/kartaopasnosti/ui/map/CityCard.kt")
        assertTrue(card.contains("Граница условная (в OSM не нанесена)"))
        assertTrue(screen.contains("cityBoundaries = boundaries"))
        assertTrue(screen.contains("CityBoundaryAssetLoader.load(assets)"))
    }
}
