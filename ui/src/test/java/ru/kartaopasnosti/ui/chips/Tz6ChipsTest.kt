package ru.kartaopasnosti.ui.chips

import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.kartaopasnosti.ui.map.DirectoryCity
import ru.kartaopasnosti.ui.tz5.Tz5Repository

class Tz6ChipsTest {

    // ---------- B3: срезы 06:00/18:00 по времени региона ----------

    private fun utc(iso: String): Long = OffsetDateTime.parse(iso).toInstant().toEpochMilli()

    @Test
    fun sliceUsesRegionTimezoneForSameInstant() {
        val now = utc("2026-12-30T17:30:00Z") // 00:30 31.12 НСК
        val nvs = astronomicalSliceAt(now, "RU-NVS")
        assertEquals("Asia/Novosibirsk", nvs.zoneId)
        assertEquals("18:00", nvs.label)
        assertEquals(utc("2026-12-30T18:00:00+07:00"), nvs.sliceAtEpochMillis)
        assertEquals("по состоянию на 18:00", nvs.stateLabel)

        val mow = astronomicalSliceAt(now, "RU-MOW") // 20:30 МСК 30.12
        assertEquals("Europe/Moscow", mow.zoneId)
        assertEquals("18:00", mow.label)
        assertEquals(utc("2026-12-30T18:00:00+03:00"), mow.sliceAtEpochMillis)

        val kgd = astronomicalSliceAt(now, "RU-KGD") // 19:30 30.12
        assertEquals("Europe/Kaliningrad", kgd.zoneId)
        assertEquals("18:00", kgd.label)
        assertEquals(utc("2026-12-30T18:00:00+02:00"), kgd.sliceAtEpochMillis)

        val kam = astronomicalSliceAt(now, "RU-KAM") // 05:30 31.12
        assertEquals("Asia/Kamchatka", kam.zoneId)
        assertEquals("18:00", kam.label)
        assertEquals(utc("2026-12-30T18:00:00+12:00"), kam.sliceAtEpochMillis)

        val chuk = astronomicalSliceAt(now, "RU-CHU")
        assertEquals("Asia/Anadyr", chuk.zoneId)
        assertEquals("18:00", chuk.label)

        val sve = astronomicalSliceAt(now, "RU-SVE") // 22:30 30.12
        assertEquals("Asia/Yekaterinburg", sve.zoneId)
        assertEquals("18:00", sve.label)
        assertEquals(utc("2026-12-30T18:00:00+05:00"), sve.sliceAtEpochMillis)
    }

    @Test
    fun sliceBoundariesAreExactAt0600And1800() {
        fun localNvs(hhmmss: String): Long =
            OffsetDateTime.parse("2026-12-31T$hhmmss+07:00").toInstant().toEpochMilli()
        assertEquals("18:00", astronomicalSliceAt(localNvs("05:59:59"), "RU-NVS").label)
        assertEquals("06:00", astronomicalSliceAt(localNvs("06:00:00"), "RU-NVS").label)
        assertEquals("06:00", astronomicalSliceAt(localNvs("17:59:59"), "RU-NVS").label)
        assertEquals("18:00", astronomicalSliceAt(localNvs("18:00:00"), "RU-NVS").label)
        assertEquals("18:00", astronomicalSliceAt(localNvs("23:59:59"), "RU-NVS").label)
        // До 06:00 — ВЧЕРАШНИЕ 18:00.
        val before = astronomicalSliceAt(localNvs("05:00:00"), "RU-NVS")
        assertEquals(utc("2026-12-30T18:00:00+07:00"), before.sliceAtEpochMillis)
    }

    @Test
    fun unknownRegionFallsBackToNovosibirsk() {
        assertEquals("Asia/Novosibirsk", RegionTimeZones.zoneId("RU-XXX"))
        assertEquals("Asia/Novosibirsk", RegionTimeZones.zoneId(null))
        assertEquals("Europe/Moscow", RegionTimeZones.zoneId("ru-mow"))
        assertEquals("Asia/Anadyr", RegionTimeZones.zoneId("RU-CHU"))
    }

    // ---------- DEMO-фикстуры ----------

    @Test
    fun demoFixtureHasSlicesInSeveralZonesAndRhbData() {
        val demo = ChipDemoFixture.load()
        val rhb = demo.rhb
        assertNotNull("DEMO-фикстура РХБ должна разбираться", rhb)
        assertEquals("нормальная", rhb!!.status)
        assertEquals(3, rhb.history.size)
        assertEquals("ДЕМО-сводка", rhb.sourceName)
        assertTrue(demo.slicesByRegion.containsKey("RU-NVS"))
        assertTrue(demo.slicesByRegion.containsKey("RU-MOW"))
        assertTrue(demo.slicesByRegion.containsKey("RU-KGD"))
        assertTrue(demo.slicesByRegion.containsKey("RU-KAM"))
        assertEquals("06:00", demo.sliceFor("RU-NVS", 0L).label)
        assertEquals("18:00", demo.sliceFor("RU-KAM", 0L).label)
    }

    @Test
    fun snapshotWithoutRhbGivesHonestEmptyState() {
        val snap = ChipSnapshotParser.parse(
            """{"schema_version":2,"generated_at":"2026-12-31T00:00:00Z","events":[],"rhb_report":null}""",
            receivedAtMillis = 123L,
        )
        assertNotNull(snap)
        assertNull("Пустой снапшот → нет данных (пустое состояние чипа)", snap!!.rhb)
        assertNull(snap.rawTz5)
        // Неизвестный статус не принимается как данные.
        val bad = RhbParser.parse(
            Json.parseToJsonElement("""{"status":"что-то","source_time":"31.12.2026 06:00","source_name":"X"}"""),
        )
        assertNull(bad)
        val good = RhbParser.parse(
            Json.parseToJsonElement(
                """{"status":"не нормальная","source_time":"31.12.2026 18:00","source_name":"Официальная сводка","quote":"цитата",
                   "history":[{"slice":"день","source_time":"31.12.2026 18:00","status":"не нормальная","source_name":"Официальная сводка"}]}""",
            ),
        )
        assertNotNull(good)
        assertEquals("не нормальная", good!!.status)
        assertEquals(1, good.history.size)
    }

    @Test
    fun snapshotCarriesTz5ReportsAndRhb() {
        val raw = """
            {"schema_version":2,"generated_at":"2026-12-31T00:00:00Z","events":[],
             "rhb_report":{"status":"нормальная","source_time":"31.12.2026 06:00","source_name":"ИСТОЧНИК"},
             "chip_slices":{"schedule":"06:00/18:00","by_region":{
                "RU-NVS":{"tz":"Asia/Novosibirsk","slice_at":"2026-12-31T06:00:00+07:00","label":"06:00"}}},
             "tz5_reports":{"schema":"tz5.ui.v1","daily_defense_reports":[],"enemy_damage_reports":[],
                "horizons":[],"enemy_context":{"group_losses":[],"liberated_settlements":[]}}}
        """.trimIndent()
        val snap = ChipSnapshotParser.parse(raw, 42L)
        assertNotNull(snap)
        assertEquals("нормальная", snap!!.rhb!!.status)
        assertEquals("06:00", snap.sliceFor("RU-NVS", 0L).label)
        assertNotNull(snap.rawTz5)
        val lex = ru.kartaopasnosti.ui.tz5.Tz5Lexicon.load()
        val parsed = Tz5Repository.parse(snap.rawTz5!!, lex)
        assertEquals(utc("2026-12-31T06:00:00+07:00"), snap.slicesByRegion["RU-NVS"]!!.sliceAtEpochMillis)
        assertTrue(parsed.daily.isEmpty())
    }

    @Test
    fun refreshStateTextIsUpdatingThenUpdatedHHMM() {
        assertEquals("обновляется", ChipRefreshUi(refreshing = true).text())
        val at = OffsetDateTime.parse("2026-12-31T08:41:00+07:00").toInstant().toEpochMilli()
        assertEquals(
            "обновлено 08:41",
            ChipRefreshUi(refreshing = false, updatedAtMillis = at, zoneId = ZoneId.of("Asia/Novosibirsk")).text(),
        )
        assertEquals("", ChipRefreshUi().text())
        assertEquals(
            "10:41",
            formatHHMM(OffsetDateTime.parse("2026-12-31T06:41:00+03:00").toInstant().toEpochMilli(), ZoneId.of("Asia/Novosibirsk")),
        )
    }

    // ---------- Выгрузка статистики ----------

    @Test
    fun exportsAreFactsOnlyAndContainPeriodSlicesCountersSources() {
        val data = Tz5Repository.loadBundled()
        val slice = astronomicalSliceAt(utc("2026-12-30T17:30:00Z"), "RU-NVS")
        val defense = ChipExports.defense(data, slice, "RU-NVS")
        assertTrue(defense.contains("УНИЧТОЖЕННЫЕ УГРОЗЫ"))
        assertTrue(defense.contains("Регион: Новосибирская область (RU-NVS)"))
        assertTrue(defense.contains("ПЕРИОД:"))
        assertTrue(defense.contains("СРЕЗЫ: расписание 06:00/18:00 по времени региона (Asia/Novosibirsk)"))
        assertTrue(defense.contains("по состоянию на 18:00"))
        assertTrue(defense.contains("СЧЁТЧИКИ:"))
        assertTrue(defense.contains("сводок daily_defense_report: ${data.daily.size}"))
        assertTrue(defense.contains("ИСТОЧНИКИ:"))
        assertTrue(defense.contains("Минобороны России"))

        val strikes = ChipExports.strikes(data, slice, "RU-NVS")
        assertTrue(strikes.contains("УДАРЫ ПО ПРОТИВНИКУ"))
        assertTrue(strikes.contains("сводок enemy_damage_report: ${data.enemy.size}"))
        assertTrue(strikes.contains("целей в перечне: ${data.enemy.sumOf { it.targets.size }}"))

        val rhbEmpty = ChipExports.rhb(null, slice, "RU-NVS")
        assertTrue(rhbEmpty.contains("РХБ ОБСТАНОВКА"))
        assertTrue(rhbEmpty.contains("- данных: 0"))
        assertTrue(rhbEmpty.contains("нет данных по сводке за период"))

        val report = RhbReport(
            sourceTime = "31.12.2026 18:00",
            sourceName = "Официальная сводка",
            status = "не нормальная",
            quote = "цитата",
            history = listOf(RhbHistoryItem("день", "31.12.2026 18:00", "не нормальная", "Официальная сводка")),
        )
        val rhbData = ChipExports.rhb(report, slice, "RU-MOW")
        assertTrue(rhbData.contains("- статус: не нормальная"))
        assertTrue(rhbData.contains("- срезов в истории: 1"))
        assertTrue(rhbData.contains("Официальная сводка"))
        assertTrue(!rhbData.contains("Внимание!"))
    }

    @Test
    fun weatherExportIsRealTimeAndCitesOpenMeteo() {
        val cache = WeatherCache(
            regionCode = "RU-NVS",
            fetchedAtMillis = utc("2026-12-30T17:30:00Z"),
            timezone = "Asia/Novosibirsk",
            cities = listOf(
                WeatherNow("nsk", "Новосибирск", 55.0, 82.9, -15.2, -21.0, 78.0, 2.5, 210.0, 0.0, 3,
                    "2026-12-31T08:50", "2026-12-31T17:10", "Asia/Novosibirsk", 151.0),
            ),
        )
        val slice = astronomicalSliceAt(utc("2026-12-30T17:30:00Z"), "RU-NVS")
        val text = ChipExports.weather(cache, "nsk", slice, "RU-NVS", utc("2026-12-30T17:35:00Z"))
        assertTrue(text.contains("МЕТЕОДАННЫЕ"))
        assertTrue(text.contains("ПЕРИОД: реальное время"))
        assertTrue(text.contains("СРЕЗЫ: не применяются"))
        assertTrue(text.contains("городов в запросе: 1"))
        assertTrue(text.contains("выбранный город: Новосибирск"))
        assertTrue(text.contains("Open-Meteo"))
        assertTrue(text.contains("Погодные данные: Open-Meteo.com"))
        assertTrue(text.contains("Время запроса:"))
    }

    // ---------- Метео: Open-Meteo, кэш 15 минут, без фоновых запросов ----------

    private val sampleBody = """
        [
          {"latitude":55.0,"longitude":82.9,"timezone":"Asia/Novosibirsk","elevation":151.0,
           "current":{"temperature_2m":-15.2,"apparent_temperature":-21.0,"relative_humidity_2m":78,
             "wind_speed_10m":2.5,"wind_direction_10m":210,"precipitation":0.0,"weather_code":3},
           "daily":{"sunrise":["2026-12-31T08:50"],"sunset":["2026-12-31T17:10"]}},
          {"latitude":54.9,"longitude":83.0,"timezone":"Asia/Novosibirsk","elevation":200.0,
           "current":{"temperature_2m":-12.0,"apparent_temperature":-18.0,"relative_humidity_2m":70,
             "wind_speed_10m":3.0,"wind_direction_10m":90,"precipitation":0.2,"weather_code":61},
           "daily":{"sunrise":["2026-12-31T08:51"],"sunset":["2026-12-31T17:09"]}}
        ]
    """.trimIndent()

    @Test
    fun openMeteoUrlHasCurrentFieldsBatchAndAutoTimezone() {
        val cities = listOf(
            WeatherCity("a", "A", 55.0, 82.9, "RU-NVS"),
            WeatherCity("b", "B", 54.9, 83.0, "RU-NVS"),
        )
        val url = openMeteoUrl(cities)
        assertTrue(url.startsWith("https://api.open-meteo.com/v1/forecast?"))
        assertTrue(url.contains("latitude=55,54.9"))
        assertTrue(url.contains("longitude=82.9,83"))
        assertTrue(url.contains("current=temperature_2m,apparent_temperature,relative_humidity_2m,wind_speed_10m,wind_direction_10m,precipitation,weather_code"))
        assertTrue(url.contains("wind_speed_unit=ms"))
        assertTrue(url.contains("daily=sunrise,sunset"))
        assertTrue(url.contains("timezone=auto"))
    }

    @Test
    fun parsesOpenMeteoBatchAndFormatsLikeWeb() {
        val cities = listOf(
            WeatherCity("a", "A", 55.0, 82.9, "RU-NVS"),
            WeatherCity("b", "B", 54.9, 83.0, "RU-NVS"),
        )
        val cache = parseOpenMeteo(sampleBody, "RU-NVS", cities, 1000L)
        assertEquals("Asia/Novosibirsk", cache.timezone)
        assertEquals(2, cache.cities.size)
        assertEquals(-15.2, cache.cities[0].temperature!!, 0.0001)
        assertEquals(3, cache.cities[0].weatherCode)
        assertEquals("08:50", weatherHHMM(cache.cities[0].sunrise))
        assertEquals("Пасмурно", weatherWmoLabel(3))
        assertEquals("-15°", formatTemp(-15.2))
        assertEquals("2,5 м/с", formatWind(2.5))
        assertEquals("0,2 мм/ч", formatPrecip(0.2))
        assertEquals("ЮЗ", weatherWindDirection(210.0))
        assertEquals("С", weatherWindDirection(0.0))
    }

    @Test
    fun cacheRefreshesAtMostOncePer15MinutesAndNeverThrowsOnFailure() = runTest {
        val cities = listOf(
            WeatherCity("a", "A", 55.0, 82.9, "RU-NVS"),
            WeatherCity("b", "B", 54.9, 83.0, "RU-NVS"),
        )
        var now = 1_000_000L
        var fetches = 0
        var fail = false
        val repo = WeatherRepository(
            fetch = {
                fetches++
                if (fail) throw IllegalStateException("Нет сети") else sampleBody
            },
            clock = { now },
        )
        val first = repo.load("RU-NVS", cities)
        assertTrue(first is WeatherLoadOutcome.Fresh && first.fromNetwork)
        assertEquals(1, fetches)
        // Повторный вызов в пределах 15 минут — из кэша, без сети.
        val second = repo.load("RU-NVS", cities)
        assertTrue(second is WeatherLoadOutcome.Fresh && !second.fromNetwork)
        assertEquals(1, fetches)
        now += WEATHER_REFRESH_MILLIS - 1
        repo.load("RU-NVS", cities)
        assertEquals(1, fetches)
        now += 1
        repo.load("RU-NVS", cities)
        assertEquals(2, fetches)
        // Ошибка сети при наличии кэша — показываем кэш, без исключения.
        now += WEATHER_REFRESH_MILLIS
        fail = true
        val cached = repo.load("RU-NVS", cities)
        assertTrue(cached is WeatherLoadOutcome.Cached)
        assertTrue((cached as WeatherLoadOutcome.Cached).error.contains("Нет сети"))
        // Нет города/нет кэша — Failed без исключения.
        val failed = WeatherRepository(fetch = { throw IllegalStateException("Нет сети") }, clock = { 1L })
            .load("RU-NVS", cities)
        assertTrue(failed is WeatherLoadOutcome.Failed)
    }

    @Test
    fun weatherCitiesAreRegionOnlyNotMinorCappedAt15LargestFirst() {
        val cities = (1..20).map { i ->
            DirectoryCity(
                name = "Город$i", lat = 55.0 + i, lon = 82.0, population = i * 100,
                id = "n$i", regionCode = "RU-NVS",
            )
        } + listOf(
            DirectoryCity("Скрытый", 55.0, 82.0, population = 999999, id = "nminor", minor = true, regionCode = "RU-NVS"),
            DirectoryCity("Чужой", 55.0, 82.0, population = 999999, id = "nother", regionCode = "RU-MOW"),
        )
        val out = weatherCitiesForRegion(cities, "RU-NVS")
        assertEquals(15, out.size)
        assertEquals("Город20", out.first().name)
        assertTrue(out.none { it.name == "Скрытый" || it.name == "Чужой" })
        assertTrue(WEATHER_CITIES_MAX == 15)
    }
}
