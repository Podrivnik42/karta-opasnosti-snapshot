package ru.kartaopasnosti.ui.map

import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.kartaopasnosti.data.model.RegionCatalog

class MapGeometryTest {
    @Test
    fun embeddedAssetContains85MonitoredRegionsAndFourUnmonitoredTerritories() {
        val file = listOf(
            File("../app/src/main/assets/regions.json"),
            File("app/src/main/assets/regions.json"),
        ).firstOrNull { it.exists() } ?: error("Не найден assets/regions.json")
        val map = RegionGeoJsonCodec.decode(file.readText(Charsets.UTF_8))

        assertEquals(89, map.regions.size)
        val monitored = map.regions.filter { it.monitored }
        val unmonitored = map.regions.filterNot { it.monitored }
        assertEquals(85, monitored.size)
        assertEquals(RegionCatalog.all.map { it.code }.toSet(), monitored.map { it.code }.toSet())
        assertEquals(
            setOf("RU-DNR", "RU-LNR", "RU-KHER", "RU-ZAP"),
            unmonitored.map { it.code }.toSet(),
        )
        assertEquals(
            setOf(
                "Донецкая Народная Республика",
                "Луганская Народная Республика",
                "Херсонская область",
                "Запорожская область",
            ),
            unmonitored.map { it.name }.toSet(),
        )
        RegionCatalog.all.forEach { info ->
            val region = map.regions.single { it.code == info.code }
            assertEquals(info.name, region.name)
            assertTrue("Регион ${info.code} без геометрии", region.polygons.isNotEmpty())
            assertTrue("Регион ${info.code} без внешнего кольца", region.polygons.all { it.isNotEmpty() && it.first().size >= 4 })
        }
        unmonitored.forEach { region ->
            assertTrue("Территория ${region.code} без геометрии", region.polygons.isNotEmpty())
            val points = region.polygons.flatMap { it.flatMap { ring -> ring } }
            assertTrue(points.all { it.lon in 30.0..41.0 && it.lat in 45.0..51.0 })
        }
    }

    @Test
    fun projectionPreservesEastWestAndNorthSouthOrder() {
        val center = AlbersRussia.project(100.0, 56.0)
        val west = AlbersRussia.project(30.0, 56.0)
        val east = AlbersRussia.project(170.0, 56.0)
        val north = AlbersRussia.project(100.0, 75.0)
        val south = AlbersRussia.project(100.0, 45.0)

        assertTrue("Запад должен быть левее центра", west.x < center.x)
        assertTrue("Восток должен быть правее центра", east.x > center.x)
        assertTrue("Север должен быть выше центра", north.y > center.y)
        assertTrue("Юг должен быть ниже центра", south.y < center.y)
        assertTrue(abs(center.x) < 1e-12)
        assertTrue(abs(center.y) < 1e-12)
    }

    @Test
    fun projectedWorldIsFiniteAndHasExpectedGeographicExtent() {
        val map = RegionGeoJsonCodec.decode(File(assetPath()).readText(Charsets.UTF_8))
        val world = RegionGeometry.project(map)

        assertEquals(89, world.regions.size)
        assertTrue(world.bounds.width > 0.5)
        assertTrue(world.bounds.height > 0.2)
        world.regions.forEach { region ->
            assertTrue(region.bounds.width.isFinite() && region.bounds.height.isFinite())
            assertTrue(region.labelPoint.x in region.bounds.minX..region.bounds.maxX)
            assertTrue(region.labelPoint.y in region.bounds.minY..region.bounds.maxY)
            assertTrue(region.polygons.all { polygon -> polygon.rings.all { it.size % 2 == 0 && it.size >= 8 } })
        }
        assertNotNull(world.region("RU-MOW"))
        assertNotNull(world.region("RU-CHU"))
        assertNotNull(world.region("RU-SEV"))
        assertEquals(1, world.region("RU-DNR")?.polygons?.size)
        assertEquals(false, world.region("RU-DNR")?.monitored)
        assertEquals(true, world.region("RU-MOW")?.monitored)
    }

    @Test
    fun stateBorderAssetDecodesUnionOfAllSubjectPerimeters() {
        val file = listOf(
            File("../app/src/main/assets/rf-border-line.json"),
            File("app/src/main/assets/rf-border-line.json"),
        ).firstOrNull { it.exists() } ?: error("Не найден assets/rf-border-line.json")
        val border = RfBorderCodec.decode(file.readText(Charsets.UTF_8))
        assertEquals("ГД-1: весь внешний периметр объединения субъектов", 1648, border.partCount)
        assertEquals(1648, border.rings.size)
        border.rings.forEach { ring ->
            assertTrue(ring.size >= 8 && ring.size % 2 == 0)
            assertTrue(ring.all { it.isFinite() })
        }
    }

    private fun assetPath(): String =
        listOf("../app/src/main/assets/regions.json", "app/src/main/assets/regions.json")
            .firstOrNull { File(it).exists() } ?: error("Не найден assets/regions.json")
}
