package ru.kartaopasnosti.ui.map

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UtmElevationTest {
    private fun file(asset: String): File =
        listOf(File("../app/src/main/assets/$asset"), File("app/src/main/assets/$asset")).first { it.exists() }
    private fun src(path: String): String =
        listOf(File(path), File("ui/$path")).first { it.exists() }.readText(Charsets.UTF_8)

    @Test
    fun utmControlPointsUseStandardWgs84ZonesAndFormat() {
        val moscow = wgs84ToUtm(55.7505, 37.6175)
        // Стандартная WGS84/UTM: Москва 37N (не 38N), Новосибирск 44N (не 55N).
        assertEquals(37, moscow.zone)
        assertEquals("N", moscow.hemisphere)
        assertEquals(413225.0, moscow.easting, 1.0)
        assertEquals(6179177.0, moscow.northing, 1.0)
        assertEquals("UTM 37N · E 413225 · N 6179177", moscow.text())

        val novosibirsk = wgs84ToUtm(55.0288, 82.9227)
        assertEquals(44, novosibirsk.zone)
        assertEquals(622896.0, novosibirsk.easting, 1.0)
        assertEquals(6099686.0, novosibirsk.northing, 1.0)
        val oskol = wgs84ToUtm(51.298, 37.8332)
        assertEquals(37, oskol.zone)
        assertEquals(418653.0, oskol.easting, 1.0)
        assertEquals(5683611.0, oskol.northing, 1.0)
    }

    @Test
    fun cityAssetContainsOfflineElevationForBase2673AndNewTavolzhankaAndCardShowsBothRows() {
        val dir = CityDirectoryCodec.decode(file("cities_russia.json").readText(Charsets.UTF_8))
        assertEquals(21606, dir.size)
        // Р-27.4: база 2673/2673 с высотой; у новых сёл высота только если тег ele был в OSM-кэше
        // (честный null → «—»); 3448 = прежние 3366 + 82 новых строк с ele. Новая Таволжанка — 123 м.
        assertEquals(3448, dir.cities.count { it.elevation != null })
        assertEquals(123, dir.findByName("Новая Таволжанка")!!.elevation)
        assertEquals(156, dir.findByName("Москва")!!.elevation)
        assertEquals(149, dir.findByName("Новосибирск")!!.elevation)
        assertEquals(107, dir.findByName("Калевала")!!.elevation)
        assertNotNull(dir.findByName("Можга")!!.elevation)
        val source = src("src/main/java/ru/kartaopasnosti/ui/map/CityCard.kt")
        assertTrue(source.contains("CardRow(\"Плоские координаты (UTM)\", data.utmText)"))
        assertTrue(source.contains("CardRow(\"Высота\""))
        assertTrue(source.contains("?: \"—\""))
        assertTrue(source.contains("elevation = dir?.elevation"))
        assertTrue(source.contains("wgs84ToUtm(lat, lon).text()"))
        // Карточка использует локальные данные; сетевых вызовов в городской карточке нет.
        assertTrue(!source.contains("open-meteo") && !source.contains("HTTP"))
    }
}
