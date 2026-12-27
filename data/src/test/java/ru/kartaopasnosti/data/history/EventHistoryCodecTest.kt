package ru.kartaopasnosti.data.history

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.kartaopasnosti.data.model.DangerEvent
import ru.kartaopasnosti.data.model.DangerLevel
import ru.kartaopasnosti.data.model.DangerType
import ru.kartaopasnosti.data.model.EventKind
import ru.kartaopasnosti.data.model.historyDedupKey

class EventHistoryCodecTest {
    @Test
    fun roundTripKeepsAlertClearTypeLevelActivatedAtAndIds() {
        val events = listOf(
            DangerEvent(
                id = 2L,
                occurredAt = 2_000L,
                regionCode = "RU-SPE",
                regionName = "Санкт-Петербург",
                dangerType = DangerType.DRONE,
                level = DangerLevel.ATTACK,
                activatedAt = "18:05",
                kind = EventKind.ALERT,
            ),
            DangerEvent(
                id = 1L,
                occurredAt = 1_000L,
                regionCode = "RU-MOW",
                regionName = "Москва",
                dangerType = DangerType.AIR,
                level = DangerLevel.WARNING,
                activatedAt = null,
                kind = EventKind.ALL_CLEAR,
            ),
        )

        val decoded = EventHistoryCodec.decode(EventHistoryCodec.encode(events))
        assertEquals(events, decoded)
    }

    @Test
    fun historyIsLimitedTo1000NewestAndClearRowsAreRetained() {
        val ascending = (1L..1005L).map { id ->
            DangerEvent(
                id = id,
                occurredAt = id * 1_000L,
                regionCode = "RU-MOW",
                regionName = "Москва",
                dangerType = DangerType.MISSILE,
                level = DangerLevel.WARNING,
                activatedAt = "%02d:%02d".format(id / 60, id % 60),
                kind = if (id % 2L == 0L) EventKind.ALL_CLEAR else EventKind.ALERT,
            )
        }

        val decoded = EventHistoryCodec.decode(EventHistoryCodec.encode(ascending))
        assertEquals(1000, decoded.size)
        assertEquals(1005L, decoded.first().id)
        assertEquals(6L, decoded.last().id)
        assertTrue(decoded.zipWithNext().all { (newer, older) -> newer.id > older.id })
        assertTrue(decoded.any { it.kind == EventKind.ALL_CLEAR })
        assertTrue(decoded.any { it.kind == EventKind.ALERT })
    }

    @Test
    fun corruptOrEmptyStorageReturnsEmptyListInsteadOfCrashing() {
        assertTrue(EventHistoryCodec.decode(null).isEmpty())
        assertTrue(EventHistoryCodec.decode("").isEmpty())
        assertTrue(EventHistoryCodec.decode("{не массив").isEmpty())
        assertTrue(EventHistoryCodec.decode("""[{"id":1,"kind":"ALERT"}]""").isEmpty())
    }

    @Test
    fun legacyStoredRecordsWithoutActivatedAtDecodeWithNull() {
        val raw = """
            [
              {
                "id": 7,
                "occurredAt": 7000,
                "regionCode": "RU-TA",
                "regionName": "Республика Татарстан",
                "dangerType": "aviation",
                "level": "attack",
                "kind": "ALERT"
              }
            ]
        """.trimIndent()
        val decoded = EventHistoryCodec.decode(raw)
        assertEquals(1, decoded.size)
        assertEquals(7L, decoded.single().id)
        assertEquals(null, decoded.single().activatedAt)
    }

    @Test
    fun existingHistoryOf200EntriesMigratesWithoutReset() {
        val existing = (1L..200L).map { id ->
            DangerEvent(
                id = id,
                occurredAt = id * 1_000L,
                regionCode = "RU-MOW",
                regionName = "Москва",
                dangerType = DangerType.AIR,
                level = DangerLevel.WARNING,
                activatedAt = "legacy-%03d".format(id),
                kind = EventKind.ALERT,
            )
        }
        val decoded = EventHistoryCodec.decode(EventHistoryCodec.encode(existing))
        assertEquals(200, decoded.size)
        assertEquals(200L, decoded.first().id)
        assertEquals(1L, decoded.last().id)
        assertEquals(existing.map { it.id }.toSet(), decoded.map { it.id }.toSet())
    }

    @Test
    fun duplicateAlertsAreCollapsedKeepingNewestAndClearRowsStay() {
        val alertNewest = DangerEvent(
            id = 3L,
            occurredAt = 3_000L,
            regionCode = "RU-MOW",
            regionName = "Москва",
            dangerType = DangerType.DRONE,
            level = DangerLevel.WARNING,
            activatedAt = "10:05",
            kind = EventKind.ALERT,
        )
        val alertDuplicate = alertNewest.copy(id = 1L, occurredAt = 1_000L)
        val clear = DangerEvent(
            id = 2L,
            occurredAt = 2_000L,
            regionCode = "RU-MOW",
            regionName = "Москва",
            dangerType = DangerType.DRONE,
            level = DangerLevel.WARNING,
            activatedAt = "10:05",
            kind = EventKind.ALL_CLEAR,
        )

        val normalized = EventHistoryCodec.normalize(listOf(alertDuplicate, clear, alertNewest))
        assertEquals(listOf(alertNewest, clear), normalized)
        assertEquals(listOf(alertNewest, clear), EventHistoryCodec.decode(EventHistoryCodec.encode(normalized)))
    }

    @Test
    fun nullActivatedAtDedupKeyFallsBackToLocalDateOfSuccessfulPoll() {
        val day = 1_797_865_200_000L
        val first = DangerEvent(
            id = 1L,
            occurredAt = day,
            regionCode = "RU-SPE",
            regionName = "Санкт-Петербург",
            dangerType = DangerType.AIR,
            level = DangerLevel.WARNING,
            activatedAt = null,
            kind = EventKind.ALERT,
        )
        val duplicateSameDay = first.copy(
            id = 2L,
            occurredAt = day + 60_000L,
            dedupKey = historyDedupKey(first.regionCode, first.dangerType, null, day + 60_000L),
        )
        val nextDay = first.copy(
            id = 3L,
            occurredAt = day + 86_400_000L,
            dedupKey = historyDedupKey(first.regionCode, first.dangerType, null, day + 86_400_000L),
        )
        assertEquals(first.dedupKey, duplicateSameDay.dedupKey)
        assertTrue(first.dedupKey != nextDay.dedupKey)
        assertEquals(listOf(nextDay, duplicateSameDay), EventHistoryCodec.normalize(listOf(first, duplicateSameDay, nextDay)))
    }

    @Test
    fun cityPlaceIsPersistedAndKeepsCityEventsDistinctFromOblast() {
        val city = DangerEvent(
            id = 1L,
            occurredAt = 1_000L,
            regionCode = "RU-ZAP",
            regionName = "Запорожская область",
            dangerType = DangerType.DRONE,
            level = DangerLevel.ATTACK,
            activatedAt = "10:00",
            kind = EventKind.ALERT,
            place = "Мелитополь",
        )
        val otherCity = city.copy(
            id = 2L,
            place = "Бердянск",
            dedupKey = historyDedupKey("RU-ZAP", DangerType.DRONE, "10:00", 1_000L, "Бердянск"),
        )
        val oblast = city.copy(
            id = 3L,
            place = null,
            dedupKey = historyDedupKey("RU-ZAP", DangerType.DRONE, "10:00", 1_000L, null),
        )
        val decoded = EventHistoryCodec.decode(EventHistoryCodec.encode(listOf(city, otherCity, oblast)))
        assertEquals(3, decoded.size)
        assertEquals(setOf("Мелитополь", "Бердянск", null), decoded.map { it.place }.toSet())
        assertEquals("Мелитополь", decoded.single { it.id == 1L }.place)
    }
}
