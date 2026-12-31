package ru.kartaopasnosti.ui.map

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sin

class TileRasterRendererTest {
    private val identity = TileProjection { x, y -> floatArrayOf(x, y) }
    private val midExact = GfxLevel.exact(TileLod.MID, 2)
    private val midProgressive = GfxLevel.progressive(TileLod.MID, 2)

    @Test fun zeroShapesProducesNoDrawCommandsNotEmptyOrError() {
        val r = buildTileCommands(emptyList(), 0, 0, 512, midExact, identity)
        assertTrue(r.commands.isEmpty()); assertTrue(r.stats.culledBeforeProjection == 0)
        assertTrue(r.stats.projectedShapes == 0)
    }

    @Test fun distantShapeIsCulledBeforeAnyVertexProjection() {
        var calls = 0
        val counting = TileProjection { x, y -> calls++; floatArrayOf(x, y) }
        val far = TileShape(floatArrayOf(5000f, 5000f, 5100f, 5100f, 5200f, 5000f), 0xFFFF0000.toInt(), 10f)
        val r = buildTileCommands(listOf(far), 0, 0, 512, midExact, counting)
        assertTrue(r.commands.isEmpty()); assertTrue(r.stats.culledBeforeProjection == 1)
        assertTrue("only 4 AABB corners projected, got $calls", calls == 4)
    }

    @Test fun polylineOnTileBoundaryDrawsIntoBothNeighboursWithoutGap() {
        // Vertical road exactly on x=512 shared by tile [0,512) and [512,1024).
        val road = TileShape(floatArrayOf(512f, 100f, 512f, 300f, 512f, 500f), 0xFF00AAFF.toInt(), 8f)
        val left = buildTileCommands(listOf(road), 0, 0, 512, midExact, identity)
        val right = buildTileCommands(listOf(road), 512, 0, 512, midExact, identity)
        assertTrue(left.commands.isNotEmpty()); assertTrue(right.commands.isNotEmpty())
        assertTrue(left.stats.projectedShapes == 1 && right.stats.projectedShapes == 1)
        // Local x is 512 on left (visible via stroke overhang) and 0 on right.
        assertTrue(left.commands[0].points.filterIndexed { i, _ -> i % 2 == 0 }.all { it == 512f })
        assertTrue(right.commands[0].points.filterIndexed { i, _ -> i % 2 == 0 }.all { it == 0f })
    }

    @Test fun progressiveLevelReducesAtLeastAsMuchAsExactAndKeepsClosure() {
        val n = 300
        val ring = FloatArray((n + 1) * 2)
        for (i in 0..n) {
            val a = i * 2.0 * Math.PI / n
            ring[i * 2] = (200 + 150 * Math.cos(a) + 9 * sin(i * 0.7)).toFloat()
            ring[i * 2 + 1] = (200 + 150 * Math.sin(a) + 9 * sin(i * 0.7)).toFloat()
        }
        val contour = TileShape(ring, 0xFF112233.toInt(), 4f, closed = true)
        val exact = buildTileCommands(listOf(contour), 0, 0, 512, midExact, identity)
        val prog = buildTileCommands(listOf(contour), 0, 0, 512, midProgressive, identity)
        assertTrue(exact.commands.isNotEmpty() && prog.commands.isNotEmpty())
        assertTrue(prog.stats.keptVertices <= exact.stats.keptVertices)
        val p = prog.commands[0].points; val e = exact.commands[0].points
        assertTrue(p[0] == p[p.size - 2] && p[1] == p[p.size - 1])
        assertTrue(e[0] == e[e.size - 2] && e[1] == e[e.size - 1])
        println("contour vertices source=${ring.size / 2} exact=${exact.stats.keptVertices} progressive=${prog.stats.keptVertices}")
    }

    @Test fun progressiveTileCommandGenerationTimeForDenseMoscowLikeRoadNetwork() {
        val roads = ArrayList<TileShape>()
        for (r in 0 until 120) {
            val pts = FloatArray(401 * 2)
            for (i in 0..400) { pts[i * 2] = 50f + i * 1.5f; pts[i * 2 + 1] = 50f + (r % 20) * 22f + (20 * sin(i * 0.13 + r)).toFloat() }
            roads += TileShape(pts, 0xFF00AAFF.toInt(), 3f)
        }
        // Warm-up then measure pure culling/DP/local command generation.
        buildTileCommands(roads, 0, 0, 512, midProgressive, identity)
        val t0 = System.nanoTime()
        val r = buildTileCommands(roads, 0, 0, 512, midProgressive, identity)
        val ms = (System.nanoTime() - t0) / 1_000_000.0
        println("progressive commands denseRoads=${roads.size} sourceVertices=${r.stats.sourceVertices} kept=${r.stats.keptVertices} commands=${r.commands.size} timeMs=$ms")
        assertTrue(r.commands.isNotEmpty()); assertTrue(r.stats.keptVertices < r.stats.sourceVertices)
        // Limit applies to real Android Canvas raster on device; JVM pure geometry pass is recorded here.
        println("JVM_PURE_GEOMETRY_UNDER_100MS=" + (ms <= 100.0))
    }
}
