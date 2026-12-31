package ru.kartaopasnosti.ui.map

import java.io.File
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        assertTrue("у каждой записи трассы есть стабильный ref (атрибут трассы)", network.routes.all { it.ref.isNotBlank() })
        assertEquals("ref уникален и покрывает все 128 записей", network.routes.size, refs.size)
        assertTrue(network.routes.all { it.lines.isNotEmpty() && it.regions.isNotEmpty() })
    }

    @Test
    fun layerHierarchyIsRoadBelowEarlyBattleAndChips() {
        assertTrue(MapLayer.ROAD.rank < MapLayer.EARLY.rank)
        assertTrue(MapLayer.EARLY.rank < MapLayer.BATTLE.rank)
        assertTrue(MapLayer.BATTLE.rank < MapLayer.ROAD_HIGHLIGHT.rank)
        assertTrue(MapLayer.ROAD_HIGHLIGHT.rank < MapLayer.CHIPS_AND_PLANKS.rank)
        val canvas = File("src/main/java/ru/kartaopasnosti/ui/map/DangerMapCanvas.kt")
            .takeIf { it.exists() }
            ?: File("ui/src/main/java/ru/kartaopasnosti/ui/map/DangerMapCanvas.kt")
        val source = canvas.readText()
        val renderer = listOf(
            File("src/main/java/ru/kartaopasnosti/ui/map/StaticMapRasterRenderer.kt"),
            File("ui/src/main/java/ru/kartaopasnosti/ui/map/StaticMapRasterRenderer.kt"),
        ).first { it.exists() }.readText()
        // 13б/2б–2в: невыбранные дороги — единый software Path-композит в base-растре,
        // который рисуется ПОД динамикой; на основном Canvas остаются early/battle,
        // динамическая подсветка выбранной трассы и collision-safe бейджи.
        val roadDraw = renderer.indexOf("Этап 2б:")
        val earlyDraw = source.indexOf("layer.earlyOverlay?.let")
        val battleDraw = source.indexOf("layer.activeOverlay?.let")
        assertTrue(roadDraw >= 0 && renderer.indexOf("val roadsPath = Path()") > roadDraw)
        assertTrue(earlyDraw >= 0 && battleDraw > earlyDraw)
        assertTrue(renderer.contains("canvas.drawPath(roadsPath"))
        val selectionDraw = source.indexOf("layer.selectionOverlay?.let")
        assertTrue("выбранная/временная трасса должна быть после боя", selectionDraw > battleDraw)
        assertTrue(renderer.contains("renderSelectionOverlay"))
        assertTrue(renderer.contains("roadHighlights(selectedRouteRefs)"))
        // Госграница — статика base-растра (под динамической подсветкой), не HW graphicsLayer.
        assertTrue(renderer.contains("Этап 2в: госграница"))
        assertTrue(!source.contains("graphicsLayer"))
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
            // 2Б-27: z0 и zoomed=2.0 ниже порога 90 % диапазона — слой дорог скрыт.
            assertTrue(!roadLayerVisibleAtZoom(pose.logZoom))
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

    @Test
    fun badgesAreMutedAndVisibleOnlyAtRoadThresholdEvenForSelectedRoute() {
        assertEquals(280f, ROAD_LABEL_MIN_SPACING_PX)
        assertTrue(ROAD_BADGE_BG_ALPHA in 0.35f..0.40f)
        assertTrue(ROAD_BADGE_FONT_SP < 8.5f)
        assertFalse(shouldShowRoadBadge("Р-158", "М-4", 0f))
        assertFalse(shouldShowRoadBadge("Р-158", null, 0f))
        assertFalse("выбранная трасса не поднимает бейдж ниже 80 %",
            shouldShowRoadBadge("М-4", "М-4", 4.0f))
        assertFalse(shouldShowRoadBadge("М-4", listOf("М-4"), 4.79f))
        assertFalse(shouldShowRoadBadge("Р-158", "М-4", ROAD_BADGE_MIN_ZOOM))
        assertTrue(shouldShowRoadBadge("М-4", "М-4", 4.8f))
        assertTrue(shouldShowRoadBadge("М-4", listOf("М-4"), 4.8f))
    }

    @Test
    fun tapTargetIsBadgeOrLineElseEmptyAndHighlightsCoverAllRouteSegments() {
        val model = camera()
        val route = RoadRoute(
            ref = "Р-158",
            name = "тест",
            lines = listOf(
                listOf(LonLat(99.0, 55.0), LonLat(100.0, 55.2)),
                listOf(LonLat(101.0, 55.4), LonLat(102.0, 55.6)),
            ),
        )
        val projected = RoadGeometry.project(FederalRoads(listOf(route)))
        assertEquals("подсветка должна охватывать все линии ref", 2, projected.find("Р-158")!!.paths.size)
        val world = AlbersRussia.project(99.5, 55.1)
        val screen = model.worldToScreen(MapPoint(world.x, world.y), model.overview)
        assertEquals(
            RoadTapTarget.Line("Р-158"),
            resolveRoadTap(screen.x, screen.y, emptyList(), projected, model, model.overview),
        )
        val badge = RoadBadgeHit("Р-158", LabelRect(screen.x - 20f, screen.y - 10f, screen.x + 20f, screen.y + 10f))
        assertEquals(
            "тап по бейджу важнее линии",
            RoadTapTarget.Badge("Р-158"),
            resolveRoadTap(screen.x, screen.y, listOf(badge), projected, model, model.overview),
        )
        assertEquals(
            RoadTapTarget.Empty,
            resolveRoadTap(999f, 699f, emptyList(), projected, model, model.overview),
        )
        assertEquals(
            listOf(RoadHighlight("Р-158", RoadHighlightKind.SELECTED)),
            roadHighlights("Р-158", null),
        )
        assertEquals(
            listOf(
                RoadHighlight("Р-158", RoadHighlightKind.SELECTED),
                RoadHighlight("М-4", RoadHighlightKind.TRANSIENT),
            ),
            roadHighlights("Р-158", "М-4"),
        )
        assertEquals(
            "временная подсветка той же трассы не дублирует выбранную",
            listOf(RoadHighlight("Р-158", RoadHighlightKind.SELECTED)),
            roadHighlights("Р-158", "Р-158"),
        )
        assertEquals(
            "мультивыбор подсвечивает все выбранные трассы",
            listOf(
                RoadHighlight("Р-158", RoadHighlightKind.SELECTED),
                RoadHighlight("М-4", RoadHighlightKind.SELECTED),
            ),
            roadHighlights(listOf("Р-158", "М-4")),
        )
    }

    @Test
    fun multiRouteTapSeesSelectedAnywhereAndUnselectedOnlyAbove80Percent() {
        val model = camera()
        val a = RoadRoute("А-1", "Первая", listOf(listOf(LonLat(80.0, 55.0), LonLat(81.0, 55.2))))
        val b = RoadRoute("Б-2", "Вторая", listOf(listOf(LonLat(110.0, 55.4), LonLat(111.0, 55.6))))
        val projected = RoadGeometry.project(FederalRoads(listOf(a, b)))
        val zoomed = model.overview.copy(logZoom = 6.0f)
        fun screenMid(route: RoadRoute): ScreenPoint {
            val p0 = AlbersRussia.project(route.lines[0][0].lon, route.lines[0][0].lat)
            val p1 = AlbersRussia.project(route.lines[0][1].lon, route.lines[0][1].lat)
            return model.worldToScreen(MapPoint((p0.x + p1.x) / 2.0, (p0.y + p1.y) / 2.0), zoomed)
        }
        val sa = screenMid(a)
        val sb = screenMid(b)

        // Ниже 80% невыбранная дорога не отрисована и не ловит тап.
        assertEquals(
            RoadTapTarget.Empty,
            resolveRoadTap(sa.x, sa.y, emptyList(), projected, model, zoomed,
                selectedRefs = emptySet(), roadsLayerVisible = false),
        )
        // Выбранная синяя трасса доступна тапом на любом зуме.
        assertEquals(
            RoadTapTarget.Line("А-1"),
            resolveRoadTap(sa.x, sa.y, emptyList(), projected, model, zoomed,
                selectedRefs = listOf("А-1"), roadsLayerVisible = false),
        )
        // Другая невыбранная дорога ниже порога всё ещё недоступна.
        assertEquals(
            RoadTapTarget.Empty,
            resolveRoadTap(sb.x, sb.y, emptyList(), projected, model, zoomed,
                selectedRefs = listOf("А-1"), roadsLayerVisible = false),
        )
        // На зуме ≥80% видимая невыбранная дорога добавляется тапом.
        assertEquals(
            RoadTapTarget.Line("Б-2"),
            resolveRoadTap(sb.x, sb.y, emptyList(), projected, model, zoomed,
                selectedRefs = listOf("А-1"), roadsLayerVisible = true),
        )
    }

    @Test
    fun roadsVisibleAt80PercentZoomAndTileBucketThreshold() {
        assertTrue(!roadLayerVisibleAtZoom(0f))
        assertTrue(!roadLayerVisibleAtZoom(2.0f))
        assertTrue(!roadLayerVisibleAtZoom(4.79f))
        assertTrue(roadLayerVisibleAtZoom(4.8f))
        assertTrue(roadLayerVisibleAtZoom(6.0f))
        // 0.8 * 6.0 = 4.8; бакеты: 9 → baseLogZoom 4.5 (скрыт), 10 → 5.0 (виден).
        assertTrue(!roadsVisibleForTileBucket(9))
        assertTrue(roadsVisibleForTileBucket(10))
        assertTrue(roadsVisibleForTileBucket(11))
    }

    @Test
    fun riversVisibleAt70PercentZoomAndTileBucketThreshold() {
        assertTrue(!riverLayerVisibleAtZoom(0f))
        assertTrue(!riverLayerVisibleAtZoom(4.19f))
        assertTrue(riverLayerVisibleAtZoom(4.2f))
        assertTrue(riverLayerVisibleAtZoom(6.0f))
        assertTrue(!riversVisibleForTileBucket(8))
        assertTrue(riversVisibleForTileBucket(9))
        assertTrue(riversVisibleForTileBucket(10))
    }
}
