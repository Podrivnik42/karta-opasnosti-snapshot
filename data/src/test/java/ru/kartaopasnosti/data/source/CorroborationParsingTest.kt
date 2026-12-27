package ru.kartaopasnosti.data.source

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.kartaopasnosti.data.history.EventHistoryCodec
import ru.kartaopasnosti.data.model.Corroboration
import ru.kartaopasnosti.data.model.CorroborationStrength
import ru.kartaopasnosti.data.model.DangerEvent
import ru.kartaopasnosti.data.model.DangerLevel
import ru.kartaopasnosti.data.model.DangerMonitorState
import ru.kartaopasnosti.data.model.DangerRecord
import ru.kartaopasnosti.data.model.DangerType
import ru.kartaopasnosti.data.model.DangerUpdate
import ru.kartaopasnosti.data.model.EventKind
import ru.kartaopasnosti.data.monitor.DangerMonitorReducer

class CorroborationParsingTest {
    private val ts = "2026-12-27T05:21:14+00:00"

    private fun event(region: String, place: String, corr: String): String =
        """{"region_code":"$region","danger_type":"drone","level":"attack","status":"active","updated_at":"$ts","activated_at":"$ts","place":"$place"$corr}"""

    private fun corr(types: String, strength: String): String =
        ",\"corroboration\":{\"types\":[$types],\"strength\":\"$strength\"}"

    private fun snapshotV2(): String = "{\"schema_version\":2,\"generated_at\":\"$ts\",\"events\":[" +
        event("RU-MOW", "Москва", corr("\"official\",\"primary\"", "strong")) + "," +
        event("RU-KDA", "Краснодар", corr("\"primary\",\"aggregator\"", "strong")) + "," +
        event("RU-BEL", "Белгород", corr("\"primary\",\"aggregator\"", "weak")) + "," +
        event("RU-KRS", "Курск", corr("\"aggregator\"", "none")) +
        "],\"r_signals\":[],\"stats\":{}}"

    @Test
    fun parsesSnapshotV2AllFourStrengthsAndBadgeTexts() {
        val records = DangerFeedParser.parse(snapshotV2())
        assertEquals(4, records.size)
        assertEquals(CorroborationStrength.STRONG, records[0].corroboration?.strength)
        assertEquals(listOf("official", "primary"), records[0].corroboration?.types)
        assertEquals("ПОДТВЕРЖДЕНО ОФИЦИАЛЬНО", records[0].corroboration?.badgeText())
        assertEquals("ПОДТВЕРЖДЕНО 2 ИСТОЧНИКАМИ", records[1].corroboration?.badgeText())
        assertEquals("ЧАСТИЧНО ПОДТВЕРЖДЕНО", records[2].corroboration?.badgeText())
        assertNull(records[3].corroboration?.badgeText())
        assertEquals("none", records[3].corroboration?.strength?.wireValue)
    }

    @Test
    fun legacyArrayAndMissingCorroborationWorkWithoutBadges() {
        val legacy = """[{"region_code":"RU-MOW","danger_type":"drone","level":"warning","status":"active","updated_at":"$ts"}]"""
        val records = DangerFeedParser.parse(legacy)
        assertEquals(1, records.size)
        assertNull(records[0].corroboration)
        assertNull(records[0].corroboration?.badgeText())

        val missing = """{"schema_version":2,"generated_at":"$ts","events":[{"region_code":"RU-MOW","danger_type":"drone","level":"warning","status":"active","updated_at":"$ts"}]}"""
        assertNull(DangerFeedParser.parse(missing).single().corroboration)
    }

    @Test
    fun malformedCorroborationIsIgnoredWithoutCrashing() {
        for (bad in listOf(
            ",\"corroboration\":\"strong\"",
            ",\"corroboration\":{\"types\":[\"primary\"],\"strength\":\"mega\"}",
            ",\"corroboration\":{\"types\":[\"primary\",3],\"strength\":\"weak\"}",
            ",\"corroboration\":{\"types\":[],\"strength\":\"none\"}",
            ",\"corroboration\":{\"types\":[\"primary\"]}",
        )) {
            val records = DangerFeedParser.parse("[" + event("RU-MOW", "Москва", bad) + "]")
            assertEquals(1, records.size)
            assertNull(records.single().corroboration)
        }
    }

    @Test
    fun reducerCopiesCorroborationToAlertEventAndActiveDanger() {
        val record = DangerRecord(
            regionCode = "RU-MOW", regionName = "Москва", dangerType = DangerType.DRONE,
            level = DangerLevel.ATTACK, status = ru.kartaopasnosti.data.model.DangerStatus.ACTIVE,
            activatedAt = ts, updatedAt = ts, place = "Москва",
            corroboration = Corroboration(listOf("official", "primary"), CorroborationStrength.STRONG),
        )
        val state = DangerMonitorReducer.reduce(
            DangerMonitorState(),
            DangerUpdate.Snapshot(listOf(record), 1_000L),
        )
        assertEquals(record.corroboration, state.active.single().corroboration)
        val event = state.events.single()
        assertEquals(EventKind.ALERT, event.kind)
        assertEquals(record.corroboration, event.corroboration)
        assertEquals("ПОДТВЕРЖДЕНО ОФИЦИАЛЬНО", event.corroboration?.badgeText())
    }

    @Test
    fun historyCodecPreservesCorroborationAndReadsOldJsonWithoutIt() {
        val event = DangerEvent(
            id = 7L, occurredAt = 1_000L, regionCode = "RU-MOW", regionName = "Москва",
            dangerType = DangerType.DRONE, level = DangerLevel.ATTACK, activatedAt = ts,
            kind = EventKind.ALERT, place = "Москва",
            corroboration = Corroboration(listOf("primary", "aggregator"), CorroborationStrength.WEAK),
        )
        val decoded = EventHistoryCodec.decode(EventHistoryCodec.encode(listOf(event)))
        assertEquals(event.corroboration, decoded.single().corroboration)
        assertEquals("ЧАСТИЧНО ПОДТВЕРЖДЕНО", decoded.single().corroboration?.badgeText())

        val oldJson = """[{"id":1,"occurredAt":1000,"regionCode":"RU-MOW","regionName":"Москва","dangerType":"drone","level":"attack","activatedAt":"$ts","kind":"ALERT","place":"Москва"}]"""
        val old = EventHistoryCodec.decode(oldJson)
        assertEquals(1, old.size)
        assertNull(old.single().corroboration)
        assertTrue(old.single().corroboration?.badgeText() == null)
    }
}
