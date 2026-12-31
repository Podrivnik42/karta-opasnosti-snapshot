package ru.kartaopasnosti.ui.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class TilePipelineTest {
    private val identity = TileProjection { x, y -> floatArrayOf(x, y) }
    private val outer = floatArrayOf(0f, 0f, 100f, 0f, 100f, 100f, 0f, 100f, 0f, 0f)
    private val hole = floatArrayOf(25f, 25f, 75f, 25f, 75f, 75f, 25f, 75f, 25f, 25f)

    private fun region(code: String, minX: Double, minY: Double, maxX: Double, maxY: Double) = RegionShape(
        code = code,
        name = code,
        polygons = listOf(ProjectedPolygon(listOf(outer, hole), MapPoint(minX, minY), 1.0)),
        bounds = MapBounds(minX, minY, maxX, maxY),
        labelPoint = MapPoint(minX, minY),
    )

    @Test fun baseRectWindowCoversNegativeAndBoundaryTiles() {
        val w = tileWindowForBaseRect(-0.1, -1.0, 512.0, 512.0)
        assertEquals(-1, w.minCol); assertEquals(1, w.maxCol)
        assertEquals(-1, w.minRow); assertEquals(1, w.maxRow)
        assertEquals(9, w.coords(0).size)
        assertEquals(25, w.coords(1).size)
        assertTrue(TileCoord(-2, 0) in w.coords(1))
    }

    @Test fun visibleWindowUsesCanonicalBucketGridAndContainsCenterTile() {
        val bounds = MapBounds(0.0, 0.0, 1000.0, 1000.0)
        val rect = ScreenRect(0f, 0f, 1000f, 1000f)
        val model = MapCameraModel(bounds, 1000f, 1000f, rect, rect)
        val overview = model.overview
        val w0 = visibleTileWindow(model, overview, bounds, bucket = 0)
        val ds = tileDownsampleForBucket(0)
        val centerCol = tileIndexOf(model.width / 2.0 / ds)
        val centerRow = tileIndexOf(model.height / 2.0 / ds)
        assertTrue(TileCoord(centerCol, centerRow) in w0.coords(0))
        // Pan by 1200 world units at overview scale (0.96) with downsample=2: the
        // canonical grid shifts by more than one 1024-base-pixel tile.
        val panned = overview.copy(centerX = overview.centerX + 1200.0)
        val w1 = visibleTileWindow(model, panned, bounds, bucket = 0)
        assertTrue(w1.minCol > w0.minCol)
        assertTrue(TileCoord(tileIndexOf(826.0), tileIndexOf(250.0)) in w1.coords(0))
    }

    @Test fun keyAndLodArePureFunctionsOfBucketNotPose() {
        assertEquals(TileLod.FAR, tileLodForBucket(0))
        assertEquals(TileLod.FAR, tileLodForBucket(1))
        assertEquals(TileLod.MID, tileLodForBucket(2))
        assertEquals(TileLod.NEAR, tileLodForBucket(6))
        assertEquals(TileLod.NEAR, tileLodForBucket(12))
        val k = tileKeyFor(7, TileLayerKind.BASE, 12, GfxQuality.EXACT, TileCoord(3, 4))
        assertEquals(7, k.snapshotEpoch); assertEquals(12, k.zoomBucket)
        assertEquals(3, k.col); assertEquals(4, k.row)
        assertEquals(GfxQuality.EXACT, k.level.quality)
        assertEquals(TileLod.NEAR, k.level.lod)
        val p1 = tileKeyFor(7, TileLayerKind.BASE, 12, GfxQuality.PROGRESSIVE, TileCoord(3, 4))
        val p2 = tileKeyFor(7, TileLayerKind.BASE, 12, GfxQuality.PROGRESSIVE, TileCoord(3, 4))
        assertEquals(p1, p2)
        assertFalse(p1 == k)
    }

    @Test fun sceneBuilderMakesFillWithHolesRoadsAndBorderPasses() {
        val world = WorldMap(
            regions = listOf(region("50", 0.0, 0.0, 100.0, 100.0)),
            bounds = MapBounds(0.0, 0.0, 100.0, 100.0),
            rfBorder = RfBorderShape(listOf(outer)),
        )
        val roads = ProjectedRoads(
            listOf(ProjectedRoadRoute("M1", "M1", listOf(floatArrayOf(0f, 0f, 100f, 100f)), emptySet())),
        )
        val scene = buildTileScene(
            world = world,
            projectedRoads = roads,
            cityBoundaries = null,
            settlements = null,
            landFillColors = listOf(0xFF112233.toInt()),
            monitoredOutlineColor = 0xFF445566.toInt(),
            unmonitoredFillColor = 0xFF000001.toInt(),
            unmonitoredOutlineColor = 0xFF000002.toInt(),
            density = 1f,
            roadColor = 0xFF778899.toInt(),
            cityFillColor = 0xFF000003.toInt(),
            cityOutlineColor = 0xFF000004.toInt(),
            borderShadowColor = 0xFF000005.toInt(),
            borderColor = 0xFF000006.toInt(),
            roadsLayerEnabled = true,
        )
        // Regions are always BASE; roads/border are separate so roads can be dropped by zoom.
        assertEquals(1, scene.baseShapes.size)
        val regionShape = scene.baseShapes[0]
        assertEquals(0xFF112233.toInt(), regionShape.fillColor)
        assertEquals(1, regionShape.holes.size)
        assertSame(outer, regionShape.points)
        assertEquals(1, scene.roadShapes.size)
        val roadShape = scene.roadShapes[0]
        assertFalse(roadShape.closed)
        assertEquals(0xFF778899.toInt(), roadShape.color)
        assertEquals(2, scene.borderShapes.size)
        assertEquals(0xFF000005.toInt(), scene.borderShapes[0].color)
        assertEquals(0xFF000006.toInt(), scene.borderShapes[1].color)
        assertEquals(4, scene.shapesFor(0f, includeRoads = true).size)
        assertEquals(3, scene.shapesFor(0f, includeRoads = false).size)

        val sameRoadsForSelection = buildTileScene(
            world, roads, null, null, listOf(0xFF112233.toInt()), 1, 2, 3, 1f, 4, 5, 6, 7, 8,
            roadsLayerEnabled = true,
        )
        assertEquals("выбор трасс не меняет дорожный набор тайлов; синий слой рисуется отдельно",
            1, sameRoadsForSelection.roadShapes.size)
        assertEquals(4, sameRoadsForSelection.shapesFor(0f, includeRoads = true).size)
        val roadsOff = buildTileScene(
            world, roads, null, null, listOf(0xFF112233.toInt()), 1, 2, 3, 1f, 4, 5, 6, 7, 8,
            roadsLayerEnabled = false,
        )
        assertEquals(1, roadsOff.baseShapes.size)
        assertTrue(roadsOff.roadShapes.isEmpty())
        assertEquals(3, roadsOff.shapesFor(0f, includeRoads = true).size)
    }

    @Test fun cityShapesAppearOnlyAtTheirTierZoom() {
        val bounds = MapBounds(0.0, 0.0, 100.0, 100.0)
        val city = TileSceneShape(TileShape(outer, 1, 1f, closed = true, fillColor = 2), minLogZoom = 2.5f)
        val scene = TileScene(bounds, emptyList(), listOf(city))
        assertTrue(scene.shapesFor(1.0f).isEmpty())
        assertEquals(1, scene.shapesFor(2.5f).size)
        assertEquals(1, scene.shapesFor(6.0f).size)
    }

    @Test fun fillPolygonKeepsExactRingsAndReportsHoleVertices() {
        val shape = TileShape(outer, 0xFF111111.toInt(), 2f, closed = true, fillColor = 0xFF222222.toInt(), holes = listOf(hole))
        val commands = buildTileCommands(
            listOf(shape), 0, 0, 512, GfxLevel.exact(TileLod.MID, 1), identity,
        )
        assertEquals(1, commands.commands.size)
        val command = commands.commands.single()
        assertEquals(0xFF222222.toInt(), command.fillColor)
        assertEquals(1, command.holes.size)
        assertEquals(outer.size, command.points.size) // no DP on fill rings
        assertEquals(10, commands.stats.sourceVertices) // 5 outer + 5 hole
        assertEquals(10, commands.stats.keptVertices)
    }

    @Test fun cacheReportsEvictedReplacedRetainedAndClearedValues() {
        val evicted = ArrayList<String>()
        val cache = TileCache<String>(budgetBytes = 20, sizeOf = { 10L }, onEvict = { evicted += it })
        fun key(col: Int) = TileKey(1, TileLayerKind.BASE, GfxLevel.exact(TileLod.MID, 1), 0, col, 0)
        assertTrue(cache.put(key(0), "a"))
        assertTrue(cache.put(key(1), "b"))
        assertTrue(cache.put(key(2), "c"))
        assertEquals(listOf("a"), evicted)
        assertEquals(20L, cache.bytes)
        cache.retainWindow(listOf(TileCoord(2, 0)), ring = 0)
        assertEquals(listOf("a", "b"), evicted)
        val cleared = cache.clear()
        assertEquals(listOf("c"), cleared)
        assertEquals(listOf("a", "b", "c"), evicted)
        assertEquals(0L, cache.bytes)
        assertEquals(0, cache.size)
    }

    @Test fun moscowDenseBoundsUnionsCityAndOblast() {
        val world = WorldMap(
            regions = listOf(
                region("77", 10.0, 30.0, 20.0, 40.0),
                region("50", 0.0, 20.0, 30.0, 50.0),
                region("03", -100.0, -100.0, 100.0, 100.0),
            ),
            bounds = MapBounds(-100.0, -100.0, 100.0, 100.0),
        )
        val dense = moscowDenseBounds(world)!!
        assertEquals(0.0, dense.minX, 1e-9); assertEquals(20.0, dense.minY, 1e-9)
        assertEquals(30.0, dense.maxX, 1e-9); assertEquals(50.0, dense.maxY, 1e-9)
    }

    @Test fun cacheRemoveWhereEvictsOnlyMatchingKeys() {
        val evicted = ArrayList<String>()
        val cache = TileCache<String>(budgetBytes = 100, sizeOf = { 10L }, onEvict = { evicted += it })
        fun key(col: Int, bucket: Int) =
            TileKey(1, TileLayerKind.BASE, GfxLevel.exact(TileLod.MID, 1), bucket, col, 0)
        cache.put(key(0, bucket = 11), "road-high")
        cache.put(key(1, bucket = 11), "road-high-2")
        cache.put(key(2, bucket = 5), "base-low")
        val removed = cache.removeWhere { rasterBaseLogZoom(it.zoomBucket) >= ROADS_VISIBLE_LOG_ZOOM }
        assertEquals(2, removed)
        assertEquals(setOf("road-high", "road-high-2"), evicted.toSet())
        assertEquals(1, cache.size)
        assertEquals(10L, cache.bytes)
        assertEquals("base-low", cache.peek(key(2, bucket = 5)))
    }

    @Test fun visibleTileAlwaysBeatsRingTileInProgressivePriority() {
        val farVisible = tilePriorityDistance(0, 0, TileCoord(3, 3), visible = true)
        val nearRing = tilePriorityDistance(0, 0, TileCoord(1, 0), visible = false)
        assertTrue(farVisible < nearRing)
        assertTrue(nearRing < TILE_EXACT_PRIORITY_OFFSET)
        assertEquals(tileDistanceToViewport(0, 0, 3, 3), farVisible)
        assertEquals(tileDistanceToViewport(0, 0, 1, 0) + TILE_RING_PRIORITY_OFFSET, nearRing)
    }
}
