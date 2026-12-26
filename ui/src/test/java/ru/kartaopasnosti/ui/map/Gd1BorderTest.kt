package ru.kartaopasnosti.ui.map

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** ГД-1: жёлтая граница — тот же субъектный слой проекта, без внешнего полигона страны. */
class Gd1BorderTest {
    private fun asset(name: String) =
        listOf(File("../app/src/main/assets/$name"), File("app/src/main/assets/$name"))
            .first { it.exists() }.readText(Charsets.UTF_8)

    private val regionsText by lazy { asset("regions.json") }
    private val borderText by lazy { asset("rf-border-line.json") }
    private val border by lazy { RfBorderCodec.decode(borderText) }

    @Test
    fun subjectLayerStillContainsAll89SubjectsIncludingNewTerritories() {
        assertTrue(regionsText.contains("\"attribution\":\"Границы: victorcheney/russian_regions_map (CC0 1.0), упрощено для офлайн-карты.\""))
        for (code in listOf("RU-CR", "RU-SEV", "RU-DNR", "RU-LNR", "RU-KHER", "RU-ZAP", "RU-KGD", "RU-ARK")) {
            assertTrue("Субъектный слой должен содержать $code", regionsText.contains("\"code\":\"$code\""))
        }
        assertEquals(89, Regex("\"code\":\"RU-").findAll(regionsText).count())
        // Фактические коды субъектного слоя проекта: Крым RU-CR, ЛНР RU-LNR (не переименовываем слой).
        assertFalse(regionsText.contains("\"code\":\"RU-CRIMEA\""))
        assertFalse(regionsText.contains("\"code\":\"RU-LPR\""))
    }

    @Test
    fun yellowBorderIsDerivedOnlyFromSameSubjectSourceAndHasUnionPerimeterShape() {
        assertTrue(borderText.contains("victorcheney/russian_regions_map (CC0 1.0)"))
        assertTrue(borderText.contains("unary_union(make_valid(geometry))"))
        assertTrue(borderText.contains("\"parts\":1648"))
        assertTrue(borderText.contains("\"vertices\":54205"))
        assertTrue(borderText.contains("\"subject_features\":89"))
        assertFalse("Запрещён внешний полигон страны", borderText.contains("Natural Earth"))
        assertFalse(borderText.contains("OpenStreetMap"))
        assertFalse(borderText.contains("OSM-политический"))
        assertEquals(1648, border.partCount)
        assertTrue(border.rings.all { ring -> ring.size >= 8 && ring.size % 2 == 0 && ring.all { it.isFinite() } })
        assertTrue("Новый периметр существенно детальнее старых 31 частей", border.partCount > 100)
    }

    @Test
    fun unwrappedChukotkaLongitudesProjectContinuouslyLikeSubjectLayer() {
        val sample = "{\"geometry\":{\"type\":\"MultiPolygon\",\"coordinates\":[[[[180.0,65.0],[180.1,65.0],[180.1,65.1],[180.0,65.1],[180.0,65.0]]]]}}"
        val decoded = RfBorderCodec.decode(sample)
        assertEquals(1, decoded.partCount)
        assertTrue(decoded.rings.single().all { it.isFinite() })
        assertTrue("В файле региона Чукотка есть lon>180", regionsText.contains("190.33842"))
    }
}
