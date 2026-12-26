package ru.kartaopasnosti.ui.map

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CityHotPointsTest {
    private val directory: CityHotPoints by lazy {
        val file = listOf(
            File("../app/src/main/assets/cities-hot-points.json"),
            File("app/src/main/assets/cities-hot-points.json"),
        ).firstOrNull { it.exists() } ?: error("Не найден assets/cities-hot-points.json")
        CityHotPointsCodec.decode(file.readText(Charsets.UTF_8))
    }

    @Test
    fun assetContainsExpandedCityDirectoryWithLatLonFields() {
        assertEquals(195, directory.all.size)
        directory.all.forEach { city ->
            assertEquals(true, city.lat in 40.0..60.0)
            assertEquals(true, city.lon in 30.0..45.0)
            assertEquals(true, city.regionCode.startsWith("RU-"))
            assertEquals(true, city.name.isNotBlank())
        }
        val melitopol = directory.all.single { it.name == "Мелитополь" }
        assertEquals(46.8467, melitopol.lat, 0.00001)
        assertEquals(35.3827, melitopol.lon, 0.00001)
    }

    @Test
    fun exactNameMatchIgnoresCaseAndWhitespace() {
        assertEquals("Мелитополь", directory.find("  мелитополь  ")?.name)
        assertEquals("Мелитополь", directory.find("МЕЛИТОПОЛЬ")?.name)
    }

    @Test
    fun aliasTorezResolvesToCanonicalChistyakovo() {
        val city = directory.find("Торез")
        assertNotNull(city)
        assertEquals("Чистяково", city?.name)
        assertEquals("RU-DNR", city?.regionCode)
    }

    @Test
    fun aliasShebekinskyGoResolvesToShebekino() {
        val city = directory.find("Шебекинский ГО")
        assertEquals("Шебекино", city?.name)
        assertEquals("RU-BEL", city?.regionCode)
    }

    @Test
    fun aliasStakhanovAndSverdlovskResolveToCanonicalNames() {
        assertEquals("Кадиевка", directory.find("Стаханов")?.name)
        assertEquals("Должанск", directory.find("Свердловск")?.name)
    }

    @Test
    fun canonicalAliasAndCaseInsensitiveAliasMatch() {
        assertEquals("Чистяково", directory.find("Чистяково")?.name)
        assertEquals("Шебекино", directory.find("шебекинский городской округ")?.name)
        assertEquals("Новая Таволжанка", directory.find("таволжанка")?.name)
        assertEquals("Красный Луч", directory.find("Хрустальный")?.name)
    }

    @Test
    fun nullOrUnknownPlaceReturnsNullWithoutError() {
        assertNull(directory.find(null))
        assertNull(directory.find(""))
        assertNull(directory.find("Неизвестный город"))
        assertNull(directory.find("Мелитопольский район"))
    }

    @Test
    fun additionalBatchAddsFiveCitiesAndGengorkaAliases() {
        assertEquals("Тарасовка", directory.find("Тарасовка")?.name)
        assertEquals("RU-LPR", directory.find("Тарасовка")?.regionCode)
        assertEquals("Новотроицкое", directory.find("Новотроицкое")?.name)
        assertEquals("Новоалексеевка", directory.find("Новоалексеевка")?.name)
        assertEquals("Приазовское", directory.find("Приазовское")?.name)
        assertEquals("Геническая Горка", directory.find("Генгорка")?.name)
        assertEquals("Геническая Горка", directory.find("Генгорск")?.name)
        val gorka = directory.find("Геническая Горка")!!
        assertEquals("RU-KHER", gorka.regionCode)
        assertEquals(46.095402, gorka.lat, 0.000001)
        assertEquals(34.827013, gorka.lon, 0.000001)
    }

    @Test
    fun batch2AddsNineConfirmedPlacesAndKirovskAlias() {
        assertEquals("Инзовка", directory.find("Инзовка")?.name)
        assertEquals("Молочанск", directory.find("Молочанск")?.name)
        assertEquals("Терпенье", directory.find("Терпенье")?.name)
        assertEquals("Хорлы", directory.find("Хорлы")?.name)
        assertEquals("Брянка", directory.find("Брянка")?.name)
        assertEquals("Попасная", directory.find("Попасная")?.name)
        assertEquals("Старобельск", directory.find("Старобельск")?.name)
        assertEquals("Урзуф", directory.find("Урзуф")?.name)
        assertEquals("Кировск", directory.find("Голубовка")?.name)
        assertEquals("RU-ZAP", directory.find("Урзуф")?.regionCode)
        assertEquals("RU-LPR", directory.find("Голубовка")?.regionCode)
        assertEquals("Первомайск", directory.find("Первомайск")?.name)
        assertEquals("RU-LNR", directory.find("Первомайск")?.regionCode)
    }

    @Test
    fun novaPoltavkaResolvesByPlaceForDnrMarker() {
        val city = directory.find("Новая Полтавка")
        assertEquals("Новая Полтавка", city?.name)
        assertEquals("RU-DNR", city?.regionCode)
        assertEquals(48.3645151, city!!.lat, 0.0000001)
        assertEquals(37.4890555, city.lon, 0.0000001)
        assertEquals("Новая Полтавка", directory.find("Нова Полтавка")?.name)
    }

    @Test
    fun krasnyLuchIsSingleCityOfLprNotDnrAndKeepsKhrustalnyAlias() {
        val matches = directory.all.filter {
            it.name.contains("Красный Луч", ignoreCase = true) ||
                it.aliases.any { alias -> alias.contains("Красный Луч", ignoreCase = true) }
        }
        assertEquals(1, matches.size)
        val city = matches.single()
        assertEquals("Красный Луч", city.name)
        assertEquals("RU-LPR", city.regionCode)
        assertEquals(48.1351471, city.lat, 0.0000001)
        assertEquals(38.9198948, city.lon, 0.0000001)
        assertEquals("Красный Луч", directory.find("Хрустальный")?.name)
        assertTrue(directory.all.none { it.regionCode == "RU-LPR" && it.lat < 48.0 })
    }
}
