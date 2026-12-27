package ru.kartaopasnosti.ui.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class MapRasterCacheTest {
    private val key = MapRasterKey(1, 2, 3, 4)

    @Test
    fun cacheStoresByZoomBucketAndGridPosition() {
        assertEquals(2, rasterZoomBucket(1.0f))
        assertEquals(3, rasterZoomBucket(1.5f))
        assertEquals(0 to 0, rasterGridKey(1.7, 2.1))
        assertEquals(0 to 0, rasterGridKey(3.9, 3.9))
        assertEquals(1 to 1, rasterGridKey(4.1, 4.1))
        val c = MapRasterCache(1024)
        c.put(key, ByteArray(100))
        assertNotNull(c.get(key))
        assertNull(c.get(key.copy(gridX = 5)))
        assertNull(c.get(key.copy(zoomBucket = 7)))
    }

    @Test
    fun snapshotChangeInvalidatesAllLayers() {
        val c = MapRasterCache(1024)
        c.put(key, ByteArray(100))
        c.invalidateSnapshot(2)
        assertEquals(2, c.currentSnapshotEpoch)
        assertNull(c.get(key))
        assertEquals(0, c.size)
    }

    @Test
    fun leavingViewportAndQuotaEvictOldLayers() {
        val c = MapRasterCache(200)
        c.put(key, ByteArray(100))
        c.put(key.copy(gridX = 5), ByteArray(100))
        c.retainViewport(1, 2, 3, 4)
        assertNotNull(c.get(key))
        assertNull(c.get(key.copy(gridX = 5)))
        c.put(key.copy(gridX = 6), ByteArray(150))
        assertEquals(150L, c.sizeBytes)
        assertNull(c.get(key))
        assertNotNull(c.get(key.copy(gridX = 6)))
        c.put(key.copy(gridX = 7), ByteArray(300))
        assertEquals(150L, c.sizeBytes)
    }

    @Test
    fun clearFreesQuotaAndNoLeakAcrossLongCycle() {
        val c = MapRasterCache(4096)
        repeat(500) { i -> c.put(key.copy(gridX = i % 3), ByteArray(512)) }
        assert(c.sizeBytes <= 4096)
        c.clear()
        assertEquals(0, c.sizeBytes.toLong())
        assertEquals(0, c.size)
    }
}
