package ru.kartaopasnosti.data.source

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.kartaopasnosti.data.model.ActiveDanger
import ru.kartaopasnosti.data.model.DangerLevel
import ru.kartaopasnosti.data.model.DangerStatus
import ru.kartaopasnosti.data.model.DangerType
import ru.kartaopasnosti.data.model.RegionCatalog

class DangerFeedParserTest {
    private val timestamp = "2026-12-21T17:30:05Z"

    @Test
    fun parsesAllFourTypesBothLevelsActiveAndCancel() {
        val records = DangerFeedParser.parse(
            """
            [
              {
                "region_code": " ru-mow ",
                "danger_type": "DRONE",
                "level": "warning",
                "status": "ACTIVE",
                "updated_at": "2026-12-21T17:30:05+03:00",
                "activated_at": "17:30",
                "comment": "лишнее поле игнорируется"
              },
              {"region_code":"RU-SPE","danger_type":"drone","level":"attack","status":"active","updated_at":"$timestamp"},
              {"region_code":"RU-TA","danger_type":"missile","level":"warning","status":"active","updated_at":"$timestamp","activated_at":null},
              {"region_code":"RU-SEV","danger_type":"missile","level":"attack","status":"active","updated_at":1797864605000,"activated_at":"18:05"},
              {"region_code":"RU-KDA","danger_type":"air","level":"warning","status":"active","updated_at":"$timestamp"},
              {"region_code":"RU-SVE","danger_type":"air","level":"attack","status":"active","updated_at":"$timestamp"},
              {"region_code":"RU-NVS","danger_type":"aviation","level":"warning","status":"active","updated_at":"$timestamp"},
              {"region_code":"RU-KAM","danger_type":"aviation","level":"attack","status":"active","updated_at":"$timestamp"},
              {"region_code":"RU-RYA","danger_type":"drone","level":"WARNING","status":"Cancel","updated_at":"$timestamp"}
            ]
            """.trimIndent(),
        )

        assertEquals(9, records.size)
        val expected = listOf(
            Triple(DangerType.DRONE, DangerLevel.WARNING, DangerStatus.ACTIVE),
            Triple(DangerType.DRONE, DangerLevel.ATTACK, DangerStatus.ACTIVE),
            Triple(DangerType.MISSILE, DangerLevel.WARNING, DangerStatus.ACTIVE),
            Triple(DangerType.MISSILE, DangerLevel.ATTACK, DangerStatus.ACTIVE),
            Triple(DangerType.AIR, DangerLevel.WARNING, DangerStatus.ACTIVE),
            Triple(DangerType.AIR, DangerLevel.ATTACK, DangerStatus.ACTIVE),
            Triple(DangerType.AVIATION, DangerLevel.WARNING, DangerStatus.ACTIVE),
            Triple(DangerType.AVIATION, DangerLevel.ATTACK, DangerStatus.ACTIVE),
            Triple(DangerType.DRONE, DangerLevel.WARNING, DangerStatus.CANCEL),
        )
        assertEquals(expected, records.map { Triple(it.dangerType, it.level, it.status) })
        assertEquals(
            listOf("RU-MOW", "RU-SPE", "RU-TA", "RU-SEV", "RU-KDA", "RU-SVE", "RU-NVS", "RU-KAM", "RU-RYA"),
            records.map { it.regionCode },
        )
        assertEquals("Москва", records.first().regionName)
        assertTrue(records.first().active)
        assertFalse(records.last().active)
        assertEquals("2026-12-21T17:30:05+03:00", records.first().updatedAt)
        assertEquals("1797864605000", records[3].updatedAt)
        assertEquals("17:30", records[0].activatedAt)
        assertNull("Отсутствующее activated_at совместимо со старым снапшотом", records[1].activatedAt)
        assertNull("Явный null допустим", records[2].activatedAt)
        assertEquals("18:05", records[3].activatedAt)
    }

    @Test
    fun bannerTextDependsOnTypeAndLevelAndCoversAllEightCombinations() {
        val warning = DangerType.entries.associateWith { it.alertPhrase(DangerLevel.WARNING) }
        val attack = DangerType.entries.associateWith { it.alertPhrase(DangerLevel.ATTACK) }
        assertEquals(
            mapOf(
                DangerType.DRONE to "Беспилотная опасность",
                DangerType.MISSILE to "Ракетная опасность",
                DangerType.AIR to "Воздушная опасность",
                DangerType.AVIATION to "Авиационная опасность",
            ),
            warning,
        )
        assertEquals(
            mapOf(
                DangerType.DRONE to "Угроза атаки БПЛА",
                DangerType.MISSILE to "Угроза ракетной атаки",
                DangerType.AIR to "Угроза воздушной атаки",
                DangerType.AVIATION to "Угроза авиационной атаки",
            ),
            attack,
        )
        listOf(
            Triple(DangerType.DRONE, DangerLevel.WARNING, "Москва: Беспилотная опасность"),
            Triple(DangerType.DRONE, DangerLevel.ATTACK, "Москва: Угроза атаки БПЛА"),
            Triple(DangerType.MISSILE, DangerLevel.ATTACK, "Москва: Угроза ракетной атаки"),
            Triple(DangerType.AIR, DangerLevel.WARNING, "Москва: Воздушная опасность"),
            Triple(DangerType.AVIATION, DangerLevel.ATTACK, "Москва: Угроза авиационной атаки"),
        ).forEach { (type, level, expectedText) ->
            val active = ActiveDanger(
                regionCode = "RU-MOW",
                regionName = "Москва",
                dangerType = type,
                level = level,
                activatedAt = "18:00",
                since = 1L,
                sourceUpdatedAt = timestamp,
            )
            assertEquals(expectedText, active.bannerText)
        }
    }

    @Test
    fun acceptsBomAndEmptyArray() {
        assertEquals(emptyList<Any>(), DangerFeedParser.parse("\uFEFF  [ ]  "))
    }

    @Test
    fun rejectsMalformedJsonAndWrongRoot() {
        assertFormatError("не JSON", "JSON")
        assertFormatError("{\"region_code\":\"RU-MOW\"}", "Ожидался JSON-массив")
        assertFormatError("   ", "пустой")
    }

    @Test
    fun rejectsMissingOrWrongTypedFieldsIncludingLegacyActive() {
        val type = "\"danger_type\":\"drone\""
        val level = "\"level\":\"warning\""
        val status = "\"status\":\"active\""
        val updated = "\"updated_at\":\"$timestamp\""
        assertFormatError("[{$type,$level,$status,$updated}]", "region_code")
        assertFormatError("[{\"region_code\":\"RU-MOW\",$level,$status,$updated}]", "danger_type")
        assertFormatError("[{\"region_code\":\"RU-MOW\",$type,$status,$updated}]", "level")
        assertFormatError("[{\"region_code\":\"RU-MOW\",$type,$level,$updated}]", "status")
        assertFormatError("[{\"region_code\":\"RU-MOW\",$type,$level,$status}]", "updated_at")
        assertFormatError("[{\"region_code\":\"RU-MOW\",$type,\"level\":true,$status,$updated}]", "строкой")
        assertFormatError("[{\"region_code\":\"RU-MOW\",$type,$level,\"status\":1,$updated}]", "строкой")
        // Старый формат active без level/status больше не принимается.
        assertFormatError(
            "[{\"region_code\":\"RU-MOW\",\"danger_type\":\"air\",\"active\":true,\"updated_at\":\"$timestamp\"}]",
            "level",
        )
        assertFormatError(
            "[{\"region_code\":\"RU-MOW\",\"danger_type\":\"air\",\"level\":\"warning\",\"active\":true,\"updated_at\":\"$timestamp\"}]",
            "status",
        )
        assertFormatError("[{\"region_code\":\"RU-MOW\",$type,$level,$status,\"updated_at\":\"вчера\"}]", "ISO-8601")
        assertFormatError("[{\"region_code\":\"RU-MOW\",$type,$level,$status,\"updated_at\":-10}]", "положительным")
        assertFormatError("[{\"region_code\":\"RU-MOW\",$type,$level,$status,$updated,\"activated_at\":\"25:00\"}]", "HH:MM")
        assertFormatError("[{\"region_code\":\"RU-MOW\",$type,$level,$status,$updated,\"activated_at\":\"9:05\"}]", "HH:MM")
        assertFormatError("[{\"region_code\":\"RU-MOW\",$type,$level,$status,$updated,\"activated_at\":\"18:60\"}]", "HH:MM")
        assertFormatError("[{\"region_code\":\"RU-MOW\",$type,$level,$status,$updated,\"activated_at\":\"вчера\"}]", "HH:MM")
        assertFormatError("[{\"region_code\":\"RU-MOW\",$type,$level,$status,$updated,\"activated_at\":123}]", "HH:MM")
        assertFormatError("[{\"region_code\":\"RU-MOW\",$type,$level,$status,$updated,\"activated_at\":true}]", "HH:MM")
    }

    @Test
    fun rejectsUnknownValuesOutsideCanonicalDictionary() {
        assertFormatError(
            "[{\"region_code\":\"RU-XXX\",\"danger_type\":\"drone\",\"level\":\"warning\",\"status\":\"active\",\"updated_at\":\"$timestamp\"}]",
            "№1",
        )
        assertFormatError(
            "[{\"region_code\":\"RU-MOW\",\"danger_type\":\"rocket\",\"level\":\"attack\",\"status\":\"active\",\"updated_at\":\"$timestamp\"}]",
            "rocket",
        )
        assertFormatError(
            "[{\"region_code\":\"RU-MOW\",\"danger_type\":\"laser\",\"level\":\"attack\",\"status\":\"active\",\"updated_at\":\"$timestamp\"}]",
            "laser",
        )
        assertFormatError(
            "[{\"region_code\":\"RU-MOW\",\"danger_type\":\"drone\",\"level\":\"critical\",\"status\":\"active\",\"updated_at\":\"$timestamp\"}]",
            "critical",
        )
        assertFormatError(
            "[{\"region_code\":\"RU-MOW\",\"danger_type\":\"drone\",\"level\":\"warning\",\"status\":\"paused\",\"updated_at\":\"$timestamp\"}]",
            "paused",
        )
    }

    @Test
    fun acceptsLazurnoyeWithDifferentActivatedAtAndIgnoresExactDuplicate() {
        val first = """{"region_code":"RU-KHER","danger_type":"drone","level":"attack","status":"active","updated_at":"$timestamp","activated_at":"10:00","place":"Лазурное"}"""
        val second = """{"region_code":"RU-KHER","danger_type":"drone","level":"attack","status":"active","updated_at":"2026-12-21T17:30:06Z","activated_at":"10:05","place":"Лазурное"}"""
        val feed = """
            [
              $first,
              $second,
              $first
            ]
        """.trimIndent()
        val records = DangerFeedParser.parse(feed)
        assertEquals("Обе записи с разным activated_at приняты, точный дубль пропущен", 2, records.size)
        assertEquals(listOf("10:00", "10:05"), records.map { it.activatedAt })
        assertEquals(listOf("Лазурное", "Лазурное"), records.map { it.place })
        assertEquals(listOf("active", "active"), records.map { it.status.wireValue })
        assertEquals("Первая запись из пары дублей сохраняется", timestamp, records.first().updatedAt)

        val twoTypes = """
            [
              {"region_code":"RU-MOW","danger_type":"drone","level":"warning","status":"active","updated_at":"$timestamp","activated_at":"18:00"},
              {"region_code":"RU-MOW","danger_type":"missile","level":"attack","status":"active","updated_at":"$timestamp","activated_at":"18:00"}
            ]
        """.trimIndent()
        val twoTypeRecords = DangerFeedParser.parse(twoTypes)
        assertEquals(2, twoTypeRecords.size)
        assertEquals(setOf(DangerType.DRONE, DangerType.MISSILE), twoTypeRecords.map { it.dangerType }.toSet())
    }

    @Test
    fun acceptsAllFourNewTerritoryCodesAndReportsUnknownCodeVerbatim() {
        val records = DangerFeedParser.parse(
            """
            [
              {"region_code":"RU-DNR","danger_type":"drone","level":"attack","status":"active","updated_at":"$timestamp"},
              {"region_code":"RU-LNR","danger_type":"drone","level":"attack","status":"active","updated_at":"$timestamp"},
              {"region_code":"RU-KHER","danger_type":"drone","level":"attack","status":"active","updated_at":"$timestamp"},
              {"region_code":"RU-ZAP","danger_type":"drone","level":"attack","status":"active","updated_at":"$timestamp"}
            ]
            """.trimIndent(),
        )
        assertEquals(listOf("RU-DNR", "RU-LNR", "RU-KHER", "RU-ZAP"), records.map { it.regionCode })
        assertEquals("Донецкая Народная Республика", records.first().regionName)
        assertEquals("Запорожская область", records.last().regionName)
        assertTrue(RegionCatalog.find("RU-DNR") == null)
        assertNotNull(RegionCatalog.findForFeed("RU-DNR"))

        assertFormatError(
            "[{\"region_code\":\"RU-ZZZ\",\"danger_type\":\"drone\",\"level\":\"warning\",\"status\":\"active\",\"updated_at\":\"$timestamp\"}]",
            "region_code=RU-ZZZ",
        )
    }

    @Test
    fun cityPlaceIsSeparateEventIdentityAndDoesNotConflictWithOblastOrOtherCity() {
        val records = DangerFeedParser.parse(
            """
            [
              {"region_code":"RU-ZAP","danger_type":"drone","level":"attack","status":"active","updated_at":"$timestamp","activated_at":"10:00","place":"Мелитополь"},
              {"region_code":"RU-ZAP","danger_type":"drone","level":"attack","status":"active","updated_at":"$timestamp","activated_at":"10:00","place":"Бердянск"},
              {"region_code":"RU-ZAP","danger_type":"drone","level":"attack","status":"active","updated_at":"$timestamp","activated_at":"10:00","place":null},
              {"region_code":"RU-ZAP","danger_type":"drone","level":"warning","status":"active","updated_at":"$timestamp","place":"Неизвестный город"}
            ]
            """.trimIndent(),
        )
        assertEquals(4, records.size)
        assertEquals(listOf("Мелитополь", "Бердянск", null, "Неизвестный город"), records.map { it.place })
        assertEquals(3, records.take(3).map { it.key }.toSet().size)
        assertTrue(records[0].key != records[1].key)
        assertTrue(records[0].key != records[2].key)

        val deduped = DangerFeedParser.parse(
            """
            [
              {"region_code":"RU-ZAP","danger_type":"drone","level":"attack","status":"active","updated_at":"$timestamp","place":"Мелитополь"},
              {"region_code":"RU-ZAP","danger_type":"drone","level":"attack","status":"cancel","updated_at":"$timestamp","place":"МЕЛИТОПОЛЬ"}
            ]
            """.trimIndent(),
        )
        assertEquals("Точный дубль по ключу с place не делает ленту некорректной", 1, deduped.size)
        assertEquals("Мелитополь", deduped.single().place)
        assertEquals(DangerStatus.ACTIVE, deduped.single().status)
    }

    @Test
    fun urlValidationAcceptsHttpAndHttpsAndRejectsOtherSchemes() {
        assertNull(validateRemoteUrl("https://example.com/snapshot.json"))
        assertNull(validateRemoteUrl("http://10.0.2.2:8000/snapshot.json?token=abc"))
        assertNotNull(validateRemoteUrl(""))
        assertNotNull(validateRemoteUrl("ftp://example.com/snapshot.json"))
        assertNotNull(validateRemoteUrl("https:///snapshot.json"))
        assertNotNull(validateRemoteUrl("example.com/snapshot.json"))
        assertNotNull(validateRemoteUrl("http://"))
    }

    @Test
    fun activatedAtAcceptsCanonicalIsoOffsetsAndBackwardCompatibleMoscowWallClock() {
        val values = listOf(
            "2026-12-24T19:06:00+03:00",
            "2026-12-24T16:06:00Z",
            "2026-12-24T19:06:00",
            "17:30",
        )
        val json = values.joinToString(",", "[", "]") { value ->
            """{"region_code":"RU-DNR","danger_type":"drone","level":"warning","status":"active","updated_at":"2026-12-24T19:10:34+03:00","activated_at":"$value","place":"Донецк"}"""
        }
        val records = DangerFeedParser.parse(json)
        assertEquals(values, records.map { it.activatedAt })
        val updatedWithoutOffset = DangerFeedParser.parse(
            """[{"region_code":"RU-DNR","danger_type":"drone","level":"warning","status":"active","updated_at":"2026-12-24T19:10:34","activated_at":"2026-12-24T19:06:00"}]""",
        )
        assertEquals("2026-12-24T19:10:34", updatedWithoutOffset.single().updatedAt)
    }

    private fun assertFormatError(text: String, expectedFragment: String?) {
        val error = assertThrows(DangerFeedFormatException::class.java) {
            DangerFeedParser.parse(text)
        }
        if (expectedFragment != null) {
            assertTrue(
                "Ожидался фрагмент «$expectedFragment» в «${error.message}»",
                error.message.orEmpty().contains(expectedFragment),
            )
        }
    }
}
