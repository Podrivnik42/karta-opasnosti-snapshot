package ru.kartaopasnosti.ui.map

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CityLabelZoomTest {
    private fun city(name: String) = CityHotPoint(name, emptyList(), "RU-BEL", 50.0, 36.0)
    private fun src(path: String): String =
        listOf(File(path), File("ui/$path")).first { it.exists() }.readText(Charsets.UTF_8)

    @Test
    fun cityLabelsAreFullyHiddenBeforeFirstThresholdAndAppearInTwoTiers() {
        val major = city("Белгород")
        val other = city("Шебекино")
        assertEquals(1.0f, CITY_LABEL_MAJOR_MIN_LOG_ZOOM)
        assertEquals(2.0f, CITY_LABEL_ALL_MIN_LOG_ZOOM)
        for (z in listOf(0f, 0.5f, 0.99f)) {
            assertFalse(cityLabelVisibleAtZoom(major, z))
            assertFalse(cityLabelVisibleAtZoom(other, z))
        }
        assertTrue("на первом пороге — областной центр/крупный город", cityLabelVisibleAtZoom(major, 1f))
        assertFalse("на первом пороге остальные НП ещё скрыты", cityLabelVisibleAtZoom(other, 1f))
        assertFalse(cityLabelVisibleAtZoom(other, 1.99f))
        assertTrue("на втором пороге — все НП", cityLabelVisibleAtZoom(other, 2f))
        assertTrue(cityLabelVisibleAtZoom(major, 2f))
    }

    @Test
    fun visibleLabelsAtZoomAndZoomBackAndForth() {
        val cities = listOf(city("Шебекино"), city("Белгород"), city("Курск"))
        assertTrue("Z0 — подписей НП нет вовсе", visibleCityLabels(cities, 0f).isEmpty())
        assertEquals(setOf("Белгород", "Курск"), visibleCityLabels(cities, 1f).map { it.name }.toSet())
        assertEquals(3, visibleCityLabels(cities, 2f).size)
        assertTrue("зум обратно на Z0 снова скрывает все", visibleCityLabels(cities, 0f).isEmpty())
        assertTrue("зум обратно на 1.0 оставляет только первый tier", visibleCityLabels(cities, 1f).none { it.name == "Шебекино" })
    }

    @Test
    fun cityLabelsUseCollisionSkipAndAreDrawnAfterRegionLabelsAndRoadBadges() {
        val canvas = src("src/main/java/ru/kartaopasnosti/ui/map/DangerMapCanvas.kt")
        assertTrue(canvas.contains("visibleCityLabels(cityMarkers, currentPose.logZoom)"))
        assertTrue(canvas.contains("skipOnCollision = true"))
        assertTrue("маркеры добавляются в занятые области", canvas.contains("placedLabels += LabelRect("))
        assertTrue(canvas.contains("if (skipOnCollision) return"))
        val part = canvas.indexOf("partLabels.forEach")
        val road = canvas.indexOf("drawRoadBadges(")
        val cityDraw = canvas.indexOf("visibleCityLabels(cityMarkers, currentPose.logZoom)")
        assertTrue("сначала регионы/части, затем трассовые бейджи, затем города", part in 0 until road && road < cityDraw)
        assertTrue("никакого alpha-приглушения для городов", !canvas.contains("city.name, fillPaint.copy"))
    }
}
