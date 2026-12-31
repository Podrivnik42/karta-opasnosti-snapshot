package ru.kartaopasnosti.ui.map

import kotlin.math.abs
import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Правка 24 / Д-20.6: растр запекается в base-pose зум-бакета, а промежуточный
 * зум/сдвиг внутри ячейки выполняются одной аффинной трансформацией вместе с динамикой.
 */
class MapRasterTransformTest {
    private val world = MapBounds(-0.7099696, -0.1477649, 0.5727511, 0.5430745)
    private val overviewScale = 2394.9094449341383
    private val width = 3200f
    private val height = 2136f

    @Test
    fun basePoseIsCanonicalLowerBoundOfBucketAndStableInsideCell() {
        assertEquals(0f, rasterBaseLogZoom(0))
        assertEquals(0.5f, rasterBaseLogZoom(1))
        assertEquals(1.0f, rasterBaseLogZoom(2))
        val bucket = 2
        val cell = rasterCellWorld(bucket, overviewScale)
        val anchor = rasterBasePose(bucket, 0.2, 0.25, overviewScale, world)
        assertEquals(1.0f, anchor.logZoom)
        val indexX = kotlin.math.floor(0.2 / cell)
        val indexY = kotlin.math.floor(0.25 / cell)
        assertEquals((indexX + 0.5) * cell, anchor.centerX, 1e-12)
        assertEquals((indexY + 0.5) * cell, anchor.centerY, 1e-12)

        val nearLeft = rasterBasePose(bucket, anchor.centerX - cell * 0.49, anchor.centerY, overviewScale, world)
        val nearRight = rasterBasePose(bucket, anchor.centerX + cell * 0.49, anchor.centerY, overviewScale, world)
        assertEquals(anchor, nearLeft)
        assertEquals(anchor, nearRight)
        val crossed = rasterBasePose(bucket, anchor.centerX + cell * 0.51, anchor.centerY, overviewScale, world)
        assertNotEquals(anchor, crossed)
        assertTrue(abs(crossed.centerX - anchor.centerX) == cell)
    }

    @Test
    fun overviewBucketKeepsOneGridKeyAcrossPan() {
        assertEquals(0 to 0, rasterGridFor(0, -1.0, 0.4, overviewScale))
        assertEquals(0 to 0, rasterGridFor(0, 1.2, -0.1, overviewScale))
        val left = rasterBasePose(0, -1.0, 0.4, overviewScale, world)
        val right = rasterBasePose(0, 1.2, -0.1, overviewScale, world)
        assertEquals(left, right)
        assertEquals(world.centerX, left.centerX, 1e-12)
        assertEquals(world.centerY, left.centerY, 1e-12)
    }

    @Test
    fun transformMatchesWorldToScreenForIntermediateZoomAndPan() {
        val base = rasterBasePose(1, 0.1, 0.2, overviewScale, world)
        val current = CameraPose(base.centerX + 0.012, base.centerY - 0.021, 0.82f)
        val baseScale = overviewScale * 2.0.pow(base.logZoom.toDouble())
        val currentScale = overviewScale * 2.0.pow(current.logZoom.toDouble())
        val t = rasterFrameTransform(base, current, overviewScale, width, height)
        assertEquals((currentScale / baseScale).toFloat(), t.scale, 1e-6f)
        val points = listOf(
            MapPoint(base.centerX, base.centerY),
            MapPoint(base.centerX + 0.2, base.centerY + 0.1),
            MapPoint(base.centerX - 0.31, base.centerY + 0.07),
        )
        points.forEach { point ->
            val expectedX = width / 2f + ((point.x - current.centerX) * currentScale).toFloat()
            val expectedY = height / 2f - ((point.y - current.centerY) * currentScale).toFloat()
            val baseX = width / 2f + ((point.x - base.centerX) * baseScale).toFloat()
            val baseY = height / 2f - ((point.y - base.centerY) * baseScale).toFloat()
            assertEquals(expectedX, baseX * t.scale + t.translationX, 0.05f)
            assertEquals(expectedY, baseY * t.scale + t.translationY, 0.05f)
        }
        assertEquals(1f, rasterFrameTransform(base, base, overviewScale, width, height).scale, 0f)
        val identity = rasterFrameTransform(base, base, overviewScale, width, height)
        assertEquals(0f, identity.translationX, 0f)
        assertEquals(0f, identity.translationY, 0f)
    }

    @Test
    fun overscannedBaseBitmapCoversViewportForEveryPoseInsideBucketCell() {
        for (bucket in 1..12) {
            val cell = rasterCellWorld(bucket, overviewScale)
            val baseZoom = rasterBaseLogZoom(bucket)
            val baseScale = overviewScale * 2.0.pow(baseZoom.toDouble())
            val base = rasterBasePose(bucket, 0.13, 0.21, overviewScale, world)
            val xAnchors = listOf(
                base.centerX - cell * 0.5,
                base.centerX + cell * 0.5,
            )
            val yAnchors = listOf(
                base.centerY - cell * 0.5,
                base.centerY + cell * 0.5,
            )
            for (zoom in listOf(baseZoom, baseZoom + 0.25f, baseZoom + 0.499f)) {
                for (x in xAnchors) for (y in yAnchors) {
                    val current = CameraPose(x, y, zoom)
                    val t = rasterFrameTransform(base, current, overviewScale, width, height)
                    val corners = listOf(0f to 0f, width to 0f, 0f to height, width to height)
                    corners.forEach { (sx, sy) ->
                        val baseX = (sx - t.translationX) / t.scale
                        val baseY = (sy - t.translationY) / t.scale
                        assertTrue("bucket=$bucket zoom=$zoom x=$baseX", baseX >= -RASTER_OVERSCAN_PX - 0.1f)
                        assertTrue("bucket=$bucket zoom=$zoom x=$baseX", baseX <= width + RASTER_OVERSCAN_PX + 0.1f)
                        assertTrue("bucket=$bucket zoom=$zoom y=$baseY", baseY >= -RASTER_OVERSCAN_PX - 0.1f)
                        assertTrue("bucket=$bucket zoom=$zoom y=$baseY", baseY <= height + RASTER_OVERSCAN_PX + 0.1f)
                    }
                }
            }
            assertTrue(baseScale > 0.0)
        }
    }
}
