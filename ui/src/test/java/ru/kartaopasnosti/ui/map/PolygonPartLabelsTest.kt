package ru.kartaopasnosti.ui.map

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PolygonPartLabelsTest {
    private val world: WorldMap by lazy {
        val file = listOf(
            File("../app/src/main/assets/regions.json"),
            File("app/src/main/assets/regions.json"),
        ).first { it.exists() }
        RegionGeometry.project(RegionGeoJsonCodec.decode(file.readText(Charsets.UTF_8)))
    }

    @Test
    fun arkhangelskIslandPartsHaveNamedLabelsAtNonContinentalAnchors() {
        val region = world.region("RU-ARK")!!
        val labels = polygonPartLabels(region)
        assertEquals(
            listOf(
                "Новая Земля (Архангельская область)",
                "Земля Франца-Иосифа (Архангельская область)",
            ),
            labels.map { it.text },
        )
        labels.forEach { label ->
            assertTrue(label.anchor.x in region.bounds.minX..region.bounds.maxX)
            assertTrue(label.anchor.y in region.bounds.minY..region.bounds.maxY)
            val dx = region.labelPoint.x - label.anchor.x
            val dy = region.labelPoint.y - label.anchor.y
            assertTrue("Якорь подписи не должен совпадать с континентальным", kotlin.math.hypot(dx, dy) > 1e-6)
        }
        assertTrue(labels[0].anchor.x != labels[1].anchor.x || labels[0].anchor.y != labels[1].anchor.y)
    }

    @Test
    fun otherLargeIslandPartsAreConfiguredAndResolve() {
        val expected = mapOf(
            "RU-SA" to listOf("Новосибирские острова (Республика Саха (Якутия))"),
            "RU-KYA" to listOf("Северная Земля (Красноярский край)", "Большой Бегичев (Красноярский край)"),
            "RU-CHU" to listOf("Остров Врангеля (Чукотский автономный округ)", "Айон (Чукотский автономный округ)"),
            "RU-KAM" to listOf("Карагинский остров (Камчатский край)", "Командорские острова (Камчатский край)"),
            "RU-NEN" to listOf("Колгуев (Ненецкий автономный округ)", "Вайгач (Ненецкий автономный округ)"),
            "RU-SAK" to listOf("Итуруп (Сахалинская область)", "Парамушир (Сахалинская область)", "Кунашир (Сахалинская область)", "Уруп (Сахалинская область)"),
            "RU-KHA" to listOf("Большой Шантар (Хабаровский край)"),
        )
        expected.forEach { (code, titles) ->
            val region = world.region(code)!!
            val labels = polygonPartLabels(region)
            assertEquals(titles, labels.map { it.text })
            labels.forEach { label ->
                assertTrue("${label.text} вне границ региона", label.anchor.x in region.bounds.minX..region.bounds.maxX)
                assertTrue("${label.text} вне границ региона", label.anchor.y in region.bounds.minY..region.bounds.maxY)
            }
        }
    }

    @Test
    fun regionWithoutConfiguredIslandsHasNoPartLabels() {
        assertEquals(emptyList<PolygonPartLabel>(), polygonPartLabels(world.region("RU-MOW")!!))
    }
}
