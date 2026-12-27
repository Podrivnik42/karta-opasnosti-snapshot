package ru.kartaopasnosti.ui.map

import java.io.File
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FederalRoadsTest {
    private fun assetFile(): File =
        listOf(File("../app/src/main/assets/federal_roads.json"), File("app/src/main/assets/federal_roads.json"))
            .firstOrNull { it.exists() } ?: error("Не найден assets/federal_roads.json")

    private fun roads(): FederalRoads = FederalRoadsCodec.decode(assetFile().readText(Charsets.UTF_8))

    private fun camera(): MapCameraModel = MapCameraModel(
        worldBounds = MapBounds(-200.0, -200.0, 200.0, 200.0),
        width = 1000f,
        height = 700f,
        overviewRect = ScreenRect(0f, 0f, 1000f, 700f),
        zoomRect = ScreenRect(0f, 0f, 1000f, 700f),
    )

    @Test
    fun assetWithinBudgetAndRegistryCoversFederalNetwork() {
        assertTrue("federal_roads.json должен быть ≤500 КБ", assetFile().length() <= MAX_FEDERAL_ROADS_ASSET_BYTES)
        val network = roads()
        assertTrue("ожидался актуальный перечень федеральных трасс", network.routes.size >= 120)
        val refs = network.routes.map { it.ref }.toSet()
        for (required in listOf(
            "М-1", "М-2", "М-3", "М-4", "М-5", "М-7", "М-8", "М-9", "М-10", "М-11", "М-12",
            "Р-22", "Р-158", "Р-217", "Р-21", "А-108",
        )) {
            assertTrue("нет трассы $required", required in refs)
        }
        assertTrue(network.find("М-4")!!.name.contains("Дон"))
        assertTrue(network.find("Р-22")!!.name.contains("Каспий"))
        assertTrue(network.find("Р-158")!!.name.contains("Саратов"))
        assertTrue(network.find("Р-217")!!.name.contains("Кавказ"))
        assertTrue(network.find("М-12")!!.name.contains("Восток"))
        assertTrue(network.routes.all { it.lines.isNotEmpty() && it.regions.isNotEmpty() })
    }

    @Test
    fun layerHierarchyIsRoadBelowEarlyBattleAndChips() {
        assertTrue(MapLayer.ROAD.rank < MapLayer.EARLY.rank)
        assertTrue(MapLayer.EARLY.rank < MapLayer.BATTLE.rank)
        assertTrue(MapLayer.BATTLE.rank < MapLayer.CHIPS_AND_PLANKS.rank)
        val canvas = File("src/main/java/ru/kartaopasnosti/ui/map/DangerMapCanvas.kt")
            .takeIf { it.exists() }
            ?: File("ui/src/main/java/ru/kartaopasnosti/ui/map/DangerMapCanvas.kt")
        val source = canvas.readText()
        val roadDraw = source.indexOf("федеральные трассы")
        val earlyDraw = source.indexOf("if (earlyPaths.isNotEmpty())")
        val battleDraw = source.indexOf("if (activePaths.isNotEmpty())")
        assertTrue(roadDraw >= 0 && earlyDraw > roadDraw && battleDraw > earlyDraw)
        val screen = listOf(
            File("src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt"),
            File("ui/src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt"),
        ).first { it.exists() }.readText()
        assertTrue(screen.indexOf("DangerMapCanvas(") < screen.indexOf("controls()"))
        assertTrue(screen.indexOf("controls()") < screen.indexOf("EventFeedPanel("))
    }

    @Test
    fun fourRenderConfigurationsAtZ0AndZoomKeepNeutralRoadsAndSelectedAccent() {
        val model = camera()
        val z0 = model.overview
        val zoomed = z0.copy(logZoom = 2.0f)
        val network = FederalRoads(
            listOf(
                RoadRoute(
                    ref = "Р-158",
                    name = "тест",
                    lines = listOf(
                        listOf(
                            LonLat(99.0, 55.0), LonLat(100.0, 55.2), LonLat(101.0, 55.4),
                            LonLat(102.0, 55.6), LonLat(103.0, 55.8),
                        ),
                    ),
                ),
            ),
        )
        val projected = RoadGeometry.project(network)
        val configurations = listOf(
            Triple(z0, null, false),
            Triple(z0, "Р-158", true),
            Triple(zoomed, null, false),
            Triple(zoomed, "Р-158", true),
        )
        configurations.forEach { (pose, selectedRef, selected) ->
            assertTrue(roadLayerVisibleAtZoom(pose.logZoom))
            assertEquals(if (selected) 2.4f else 1.0f, roadLineWidthDp(selected), 0.001f)
            assertTrue(ROAD_COLOR_ARGB == 0xFF8FA8BCL)
            assertTrue(SELECTED_ROAD_COLOR_ARGB == 0xFF4CDDF7L)
            val candidates = RoadGeometry.labelCandidates(projected.routes.single(), model, pose, 1000f, 700f)
            assertTrue(candidates.isNotEmpty())
            assertEquals("Р-158", candidates.first().ref)
            if (selectedRef != null) assertNotNull(projected.find(selectedRef))
        }
    }

    @Test
    fun labelsUsePolylineNodesAndNeverMoreOftenThanNpixelsAtTestZooms() {
        val model = camera()
        val route = RoadRoute(
            ref = "М-4",
            name = "«Дон»",
            lines = listOf((0..30).map { i -> LonLat(95.0 + i * 0.5, 54.0 + i * 0.08) }),
        )
        val projected = RoadGeometry.project(FederalRoads(listOf(route))).routes.single()
        for (zoom in listOf(0f, 1f, 2f, 4f)) {
            val pose = model.overview.copy(logZoom = zoom)
            val candidates = RoadGeometry.labelCandidates(projected, model, pose, 1000f, 700f, ROAD_LABEL_MIN_SPACING_PX)
            for (i in 1 until candidates.size) {
                val d = hypot(
                    candidates[i].point.x - candidates[i - 1].point.x,
                    candidates[i].point.y - candidates[i - 1].point.y,
                )
                assertTrue("zoom=$zoom: подписи чаще N пикселей (d=$d)", d >= ROAD_LABEL_MIN_SPACING_PX - 0.01f)
            }
        }
    }
}
