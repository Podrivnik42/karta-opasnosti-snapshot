package ru.kartaopasnosti.ui.map

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sin

class TileRasterCoreTest {
    private val level = GfxLevel.exact(TileLod.MID, downsample = 2)
    private fun key(col: Int, row: Int = 0, epoch: Int = 1, layer: TileLayerKind = TileLayerKind.BASE) =
        TileKey(epoch, layer, level, zoomBucket = 4, col = col, row = row)

    @Test fun tileKeyEqualityIsValueKeyOnly() {
        assertEquals(key(2, 3), key(2, 3))
        assertEquals(key(2, 3).hashCode(), key(2, 3).hashCode())
        assertFalse(key(2, 3) == key(2, 4))
        assertFalse(key(2, 3) == key(2, 3, layer = TileLayerKind.ACTIVE))
        assertFalse(key(2, 3) == key(2, 3, epoch = 2))
        assertFalse(key(2, 3) == key(2, 3).copy(level = GfxLevel.progressive(TileLod.MID, 2)))
    }

    @Test fun globalGridIndexHandlesZeroPositiveNegativeBoundaries() {
        assertEquals(0, tileIndexOf(0.0)); assertEquals(0, tileIndexOf(511.99)); assertEquals(1, tileIndexOf(512.0))
        assertEquals(-1, tileIndexOf(-0.01)); assertEquals(-1, tileIndexOf(-512.0)); assertEquals(-2, tileIndexOf(-512.01))
    }

    @Test fun lruEvictsLeastRecentlyUsedAndReusesAccessed() {
        val cache = TileCache<String>(budgetBytes = 30, sizeOf = { 10L })
        val a = key(0); val b = key(1); val c = key(2); val d = key(3)
        assertTrue(cache.put(a, "a")); assertTrue(cache.put(b, "b")); assertTrue(cache.put(c, "c"))
        assertSame("a", cache.get(a)) // touch: now b is LRU
        assertTrue(cache.put(d, "d"))
        assertNull(cache.peek(b)); assertSame("a", cache.peek(a)); assertSame("c", cache.peek(c)); assertSame("d", cache.peek(d))
        assertEquals(30L, cache.bytes)
    }

    @Test fun incrementalShiftKeepsValidNeighbourTilesAndDropsOnlyOutsideWindow() {
        val cache = TileCache<String>(budgetBytes = 1000, sizeOf = { 10L })
        val k0 = key(0); val k1 = key(1); val k2 = key(2); val k3 = key(3)
        for ((k, v) in listOf(k0 to "0", k1 to "1", k2 to "2")) assertTrue(cache.put(k, v))
        // Camera shifted by half a viewport: visible columns changed 0,1 -> 1,2.
        cache.retainWindow(listOf(TileCoord(1, 0), TileCoord(2, 0)), ring = 0)
        assertNull(cache.peek(k0)); assertNotNull(cache.get(k1)); assertNotNull(cache.get(k2))
        assertTrue(cache.put(k3, "3"))
        assertSame("1", cache.get(k1)); assertSame("2", cache.get(k2)); assertSame("3", cache.get(k3))
    }

    @Test fun oneRingAroundVisibleKeptFarLRUDropped() {
        val cache = TileCache<String>(budgetBytes = 10000, sizeOf = { 1L })
        for (col in 0..4) for (row in 0..4) assertTrue(cache.put(key(col, row), "$col,$row"))
        cache.retainWindow(listOf(TileCoord(2, 2)), ring = 1)
        for (col in 1..3) for (row in 1..3) assertNotNull(cache.peek(key(col, row)))
        assertNull(cache.peek(key(0, 0))); assertNull(cache.peek(key(4, 4)))
        assertEquals(9, cache.size)
    }

    @Test fun budgetEvictsBeforeInsertAndNeverEvictsProtected() {
        val cache = TileCache<String>(budgetBytes = 20, sizeOf = { 10L })
        val a = key(0); val b = key(1); val c = key(2)
        assertTrue(cache.put(a, "a")); assertTrue(cache.put(b, "b"))
        cache.retainWindow(listOf(TileCoord(1, 0)), ring = 0) // protects b, drops a outside
        assertEquals(10L, cache.bytes); assertNotNull(cache.peek(b)); assertNull(cache.peek(a))
        assertTrue(cache.put(c, "c")); assertNotNull(cache.peek(b)); assertNotNull(cache.peek(c)); assertEquals(20L, cache.bytes)
        // Both resident tiles are now protected by the same window; another tile cannot fit.
        cache.retainWindow(listOf(TileCoord(1, 0), TileCoord(2, 0)), ring = 0)
        assertFalse(cache.put(key(3), "d")); assertEquals(20L, cache.bytes); assertNull(cache.peek(key(3)))
    }

    @Test fun oversizedValueIsRejectedBeforeEviction() {
        val cache = TileCache<String>(budgetBytes = 20, sizeOf = { 10L })
        assertTrue(cache.put(key(0), "a"))
        val huge = TileCache<String>(budgetBytes = 5, sizeOf = { 10L })
        assertFalse(huge.put(key(0), "huge")); assertEquals(0, huge.size)
        assertNotNull(cache.peek(key(0)))
    }

    @Test fun dpMonotonicVertexCountWithTolerance() {
        val n = 400
        val pts = FloatArray(n * 2)
        for (i in 0 until n) { pts[i * 2] = i.toFloat(); pts[i * 2 + 1] = (100 * sin(i * 0.11)).toFloat() + (i % 7).toFloat() }
        val counts = listOf(0.0, 1.0, 3.0, 8.0, 20.0).map { simplifyPolyline(pts, it).size / 2 }
        println("DP tolerance->vertices $counts")
        assertTrue(counts.first() == n)
        for (i in 1 until counts.size) assertTrue("counts must be non-increasing: $counts", counts[i] <= counts[i - 1])
        assertTrue(counts.last() < counts.first() / 2)
    }

    @Test fun dpKeepsEndpointsAndRemovesCollinearPoints() {
        val collinear = floatArrayOf(0f, 0f, 1f, 1f, 2f, 2f, 3f, 3f, 10f, 10f)
        assertArrayEquals(floatArrayOf(0f, 0f, 10f, 10f), simplifyPolyline(collinear, 0.5), 0f)
        val two = floatArrayOf(5f, 7f, 9f, 11f)
        assertArrayEquals(two, simplifyPolyline(two, 100.0), 0f)
        val dup = floatArrayOf(5f, 7f, 5f, 7f, 5f, 7f)
        assertArrayEquals(floatArrayOf(5f, 7f, 5f, 7f), simplifyPolyline(dup, 0.1), 0f)
        val sharp = floatArrayOf(0f, 0f, 5f, 5f, 10f, 0f)
        assertArrayEquals(sharp, simplifyPolyline(sharp, 0.1), 0f)
    }

    @Test fun closedContourKeepsClosureAndReducesWithTolerance() {
        val ring = FloatArray(2 * 361)
        for (i in 0..360) {
            val a = Math.toRadians(i.toDouble()); ring[i * 2] = (500 * Math.cos(a)).toFloat(); ring[i * 2 + 1] = (500 * Math.sin(a)).toFloat()
        }
        val small = simplifyContour(ring, 0.1); val large = simplifyContour(ring, 8.0)
        assertTrue(large.size <= small.size)
        assertEquals(ring[0], large[0], 0f); assertEquals(ring[0], large[large.size - 2], 0f)
        assertEquals(ring[1], large[1], 0f); assertEquals(ring[1], large[large.size - 1], 0f)
        assertTrue(large.size < ring.size / 2)
    }
}
