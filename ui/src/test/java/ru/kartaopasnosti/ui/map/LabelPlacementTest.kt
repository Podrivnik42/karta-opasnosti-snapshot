package ru.kartaopasnosti.ui.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LabelPlacementTest {
    private fun place(
        centerX: Float,
        centerY: Float,
        width: Float = 160f,
        height: Float = 32f,
        occupied: List<LabelRect> = emptyList(),
    ): LabelRect? = LabelPlacement.placeLabel(
        centerX = centerX,
        centerY = centerY,
        pillWidth = width,
        pillHeight = height,
        canvasWidth = 1000f,
        canvasHeight = 500f,
        edgeMargin = 8f,
        beaconOffset = 16f,
        gap = 6f,
        occupied = occupied,
    )

    @Test
    fun firstLandscapeLabelIsPlacedBelowBeaconInsideCanvas() {
        val label = place(centerX = 500f, centerY = 200f)
        assertNotNull(label)
        assertEquals(420f, label!!.left, 0.01f)
        assertEquals(216f, label.top, 0.01f)
        assertEquals(580f, label.right, 0.01f)
        assertTrue(label.bottom <= 500f - 8f)
    }

    @Test
    fun collidingLabelIsMovedToAnotherSideWithMinimumGap() {
        val first = place(centerX = 500f, centerY = 200f)!!
        val second = place(centerX = 500f, centerY = 200f, occupied = listOf(first))
        assertNotNull("Для второй подписи должен найтись свободный вариант", second)
        assertFalse("Подписи не должны пересекаться с учётом зазора", first.intersects(second!!, gap = 6f))
    }

    @Test
    fun severalCloseLabelsDoNotOverlapEachOther() {
        val placed = ArrayList<LabelRect>()
        listOf(300f, 310f, 320f, 330f, 340f, 350f).forEach { x ->
            val label = place(centerX = x, centerY = 220f, occupied = placed)
            if (label != null) {
                assertTrue(placed.none { it.intersects(label, gap = 6f) })
                placed += label
            }
        }
        assertTrue("Хотя бы одна подпись из группы должна быть показана", placed.isNotEmpty())
        assertTrue("Перекрывающиеся подписи должны скрываться, а не накладываться", placed.size < 6)
    }

    @Test
    fun labelIsHiddenWhenAllPositionsAreOccupied() {
        val occupied = listOf(
            LabelRect(0f, 0f, 1000f, 500f),
        )
        assertNull(place(centerX = 500f, centerY = 250f, occupied = occupied))
    }
}
