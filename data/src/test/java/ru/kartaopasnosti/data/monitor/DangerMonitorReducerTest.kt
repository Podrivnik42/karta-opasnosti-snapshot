package ru.kartaopasnosti.data.monitor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.kartaopasnosti.data.model.ActiveDanger
import ru.kartaopasnosti.data.model.ConnectionStatus
import ru.kartaopasnosti.data.model.DangerEvent
import ru.kartaopasnosti.data.model.DangerKey
import ru.kartaopasnosti.data.model.DangerLevel
import ru.kartaopasnosti.data.model.DangerMonitorState
import ru.kartaopasnosti.data.model.DangerRecord
import ru.kartaopasnosti.data.model.DangerStatus
import ru.kartaopasnosti.data.model.DangerType
import ru.kartaopasnosti.data.model.DangerUpdate
import ru.kartaopasnosti.data.model.EventKind
import ru.kartaopasnosti.data.model.RegionCatalog

class DangerMonitorReducerTest {
    private val moscow = RegionCatalog.require("RU-MOW")
    private val spb = RegionCatalog.require("RU-SPE")
    private val kazan = RegionCatalog.require("RU-TA")

    private fun record(
        code: String,
        type: DangerType,
        level: DangerLevel = DangerLevel.WARNING,
        status: DangerStatus = DangerStatus.ACTIVE,
        activatedAt: String? = "10:00",
        updatedAt: String = "2026-12-21T17:00:00Z",
        place: String? = null,
    ): DangerRecord {
        val region = RegionCatalog.findForFeed(code)
            ?: error("Неизвестный тестовый регион: $code")
        return DangerRecord(region.code, region.name, type, level, status, activatedAt, updatedAt, place)
    }

    private fun alerts(events: List<DangerEvent>): List<DangerEvent> =
        events.filter { it.kind == EventKind.ALERT }

    @Test
    fun firstAppearanceCreatesAlertsAndSameActivatedAtDoesNotRepeat() {
        val first = DangerMonitorReducer.reduce(
            DangerMonitorState(),
            DangerUpdate.Snapshot(
                listOf(
                    record(moscow.code, DangerType.DRONE, DangerLevel.WARNING, activatedAt = "10:00"),
                    record(spb.code, DangerType.MISSILE, DangerLevel.ATTACK, activatedAt = "10:00"),
                ),
                receivedAt = 1_000L,
            ),
        )

        assertEquals(listOf(moscow.code, spb.code), first.active.map { it.regionCode })
        assertEquals(listOf(spb.code, moscow.code), first.events.map { it.regionCode })
        assertTrue(first.events.all { it.kind == EventKind.ALERT })
        assertEquals(listOf("10:00", "10:00"), first.events.map { it.activatedAt })
        assertEquals(listOf(DangerLevel.ATTACK, DangerLevel.WARNING), first.events.map { it.level })
        assertEquals(ConnectionStatus.ONLINE, first.connection)
        assertEquals(1_000L, first.lastSuccessAt)
        assertEquals("Москва: Беспилотная опасность", first.active.first().bannerText)
        assertEquals("Санкт-Петербург: Угроза ракетной атаки", first.active.last().bannerText)
        assertEquals(DangerKey(moscow.code, DangerType.DRONE), first.active.first().key)

        // Такой же снимок с тем же activated_at — не новое событие, звук и лента не должны повторяться.
        val repeated = DangerMonitorReducer.reduce(
            first,
            DangerUpdate.Snapshot(
                listOf(
                    record(spb.code, DangerType.MISSILE, DangerLevel.ATTACK, activatedAt = "10:00", updatedAt = "2026-12-21T17:00:05Z"),
                    record(moscow.code, DangerType.DRONE, DangerLevel.WARNING, activatedAt = "10:00", updatedAt = "2026-12-21T17:00:05Z"),
                ),
                receivedAt = 2_000L,
            ),
        )
        assertEquals(first.events, repeated.events)
        assertEquals(listOf(moscow.code, spb.code), repeated.active.map { it.regionCode })
        assertEquals(1_000L, repeated.active.first().since)
        assertEquals("2026-12-21T17:00:05Z", repeated.active.first().sourceUpdatedAt)
        assertEquals("10:00", repeated.active.first().activatedAt)
    }

    @Test
    fun changedActivatedAtOnExistingPairCreatesRepeatAlertWithoutCancel() {
        val first = DangerMonitorReducer.reduce(
            DangerMonitorState(),
            DangerUpdate.Snapshot(
                listOf(record(moscow.code, DangerType.DRONE, DangerLevel.WARNING, activatedAt = "10:00")),
                1_000L,
            ),
        )
        assertEquals(1, first.events.size)

        // Повторное объявление без отбоя: пара та же, но activated_at сменился.
        val repeated = DangerMonitorReducer.reduce(
            first,
            DangerUpdate.Snapshot(
                listOf(record(moscow.code, DangerType.DRONE, DangerLevel.ATTACK, activatedAt = "10:05")),
                2_000L,
            ),
        )
        assertEquals(1, repeated.active.size)
        assertEquals(DangerLevel.ATTACK, repeated.active.single().level)
        assertEquals("10:05", repeated.active.single().activatedAt)
        // Активная запись с новым activated_at — новый ключ активной записи, поэтому since=now.
        assertEquals(2_000L, repeated.active.single().since)
        assertEquals(listOf(2L, 1L), repeated.events.map { it.id })
        assertEquals(listOf(EventKind.ALERT, EventKind.ALERT), repeated.events.map { it.kind })
        assertEquals("10:05", repeated.events.first().activatedAt)
        assertEquals(DangerLevel.ATTACK, repeated.events.first().level)
        assertEquals("Угроза атаки БПЛА", DangerType.DRONE.alertPhrase(repeated.events.first().level))

        // Тот же новый activated_at в следующем опросе больше не повторяется.
        val sameAgain = DangerMonitorReducer.reduce(
            repeated,
            DangerUpdate.Snapshot(
                listOf(record(moscow.code, DangerType.DRONE, DangerLevel.ATTACK, activatedAt = "10:05")),
                3_000L,
            ),
        )
        assertEquals(2, sameAgain.events.size)
        assertEquals(listOf(2L, 1L), alerts(sameAgain.events).map { it.id })

        // Смена значения на null тоже является изменением activated_at.
        val nowNull = DangerMonitorReducer.reduce(
            sameAgain,
            DangerUpdate.Snapshot(
                listOf(record(moscow.code, DangerType.DRONE, DangerLevel.ATTACK, activatedAt = null)),
                4_000L,
            ),
        )
        assertEquals(3, nowNull.events.size)
        assertNull(nowNull.events.first().activatedAt)
        assertEquals(EventKind.ALERT, nowNull.events.first().kind)
    }

    @Test
    fun missingActivatedAtSupportsLegacySnapshotsWithoutRepeats() {
        val legacyRecord = record(
            moscow.code,
            DangerType.AIR,
            DangerLevel.WARNING,
            activatedAt = null,
            updatedAt = "2026-12-21T17:00:00Z",
        )
        val first = DangerMonitorReducer.reduce(
            DangerMonitorState(),
            DangerUpdate.Snapshot(listOf(legacyRecord), 1_000L),
        )
        assertEquals(1, first.events.size)
        assertEquals(EventKind.ALERT, first.events.single().kind)
        assertNull(first.events.single().activatedAt)

        val repeated = DangerMonitorReducer.reduce(
            first,
            DangerUpdate.Snapshot(
                listOf(legacyRecord.copy(updatedAt = "2026-12-21T17:00:30Z")),
                2_000L,
            ),
        )
        assertEquals(first.events, repeated.events)
        assertEquals(1, repeated.active.size)
        assertNull(repeated.active.single().activatedAt)

        // Появление значения после старого снимка — изменение activated_at.
        val nowAnnounced = DangerMonitorReducer.reduce(
            repeated,
            DangerUpdate.Snapshot(
                listOf(legacyRecord.copy(activatedAt = "10:10")),
                3_000L,
            ),
        )
        assertEquals(2, nowAnnounced.events.size)
        assertEquals("10:10", nowAnnounced.events.first().activatedAt)
    }

    @Test
    fun levelChangeWithoutActivatedAtChangeUpdatesActiveButCreatesNoNewEvent() {
        val first = DangerMonitorReducer.reduce(
            DangerMonitorState(),
            DangerUpdate.Snapshot(
                listOf(record(moscow.code, DangerType.AIR, DangerLevel.WARNING, activatedAt = "10:00")),
                1_000L,
            ),
        )
        val raised = DangerMonitorReducer.reduce(
            first,
            DangerUpdate.Snapshot(
                listOf(record(moscow.code, DangerType.AIR, DangerLevel.ATTACK, activatedAt = "10:00")),
                2_000L,
            ),
        )
        assertEquals(first.events, raised.events)
        assertEquals(DangerLevel.ATTACK, raised.active.single().level)
        assertEquals("Москва: Угроза воздушной атаки", raised.active.single().bannerText)
        assertEquals(1_000L, raised.active.single().since)

        val cancelled = DangerMonitorReducer.reduce(
            raised,
            DangerUpdate.Snapshot(
                listOf(record(moscow.code, DangerType.AIR, DangerLevel.ATTACK, status = DangerStatus.CANCEL, activatedAt = "10:00")),
                3_000L,
            ),
        )
        assertEquals(EventKind.ALL_CLEAR, cancelled.events.first().kind)
        assertEquals(DangerLevel.ATTACK, cancelled.events.first().level)
        assertTrue(cancelled.active.isEmpty())
    }

    @Test
    fun explicitCancelAndMissingPairCreateSeparateClearEventsAndHistoryIsKept() {
        val first = DangerMonitorReducer.reduce(
            DangerMonitorState(),
            DangerUpdate.Snapshot(
                listOf(
                    record(moscow.code, DangerType.DRONE, DangerLevel.WARNING, activatedAt = "10:00"),
                    record(spb.code, DangerType.AIR, DangerLevel.ATTACK, activatedAt = "10:00"),
                ),
                1_000L,
            ),
        )

        // Москва: явный status=cancel. Петербург остаётся активным.
        val afterCancel = DangerMonitorReducer.reduce(
            first,
            DangerUpdate.Snapshot(
                listOf(
                    record(moscow.code, DangerType.DRONE, DangerLevel.WARNING, status = DangerStatus.CANCEL, activatedAt = "10:00"),
                    record(spb.code, DangerType.AIR, DangerLevel.ATTACK, activatedAt = "10:00"),
                ),
                2_000L,
            ),
        )
        assertEquals(listOf(spb.code), afterCancel.active.map { it.regionCode })
        assertEquals(3, afterCancel.events.size)
        val moscowClear = afterCancel.events.first()
        assertEquals(EventKind.ALL_CLEAR, moscowClear.kind)
        assertEquals(moscow.code, moscowClear.regionCode)
        assertEquals(DangerType.DRONE, moscowClear.dangerType)
        assertEquals(DangerLevel.WARNING, moscowClear.level)
        assertEquals("10:00", moscowClear.activatedAt)
        assertEquals(2, afterCancel.events.count { it.kind == EventKind.ALERT })
        assertTrue("Прежние тревоги остаются в истории после отбоя", afterCancel.events.any { it.id == 1L })

        // Петербург исчез из полного снимка без явной записи cancel — это тоже отбой.
        val afterMissing = DangerMonitorReducer.reduce(
            afterCancel,
            DangerUpdate.Snapshot(emptyList(), 3_000L),
        )
        assertTrue(afterMissing.active.isEmpty())
        assertEquals(4, afterMissing.events.size)
        assertEquals(EventKind.ALL_CLEAR, afterMissing.events.first().kind)
        assertEquals(spb.code, afterMissing.events.first().regionCode)
        assertEquals(DangerType.AIR, afterMissing.events.first().dangerType)
        assertEquals(DangerLevel.ATTACK, afterMissing.events.first().level)
        assertEquals(listOf(EventKind.ALL_CLEAR, EventKind.ALL_CLEAR, EventKind.ALERT, EventKind.ALERT), afterMissing.events.map { it.kind })
    }

    @Test
    fun explicitCancelForUnknownPairDoesNotCreateEvent() {
        val state = DangerMonitorReducer.reduce(
            DangerMonitorState(),
            DangerUpdate.Snapshot(
                listOf(
                    record(
                        moscow.code,
                        DangerType.AVIATION,
                        DangerLevel.WARNING,
                        status = DangerStatus.CANCEL,
                        activatedAt = "10:00",
                    ),
                ),
                100L,
            ),
        )
        assertTrue(state.active.isEmpty())
        assertTrue(state.events.isEmpty())
        assertEquals(ConnectionStatus.ONLINE, state.connection)
    }

    @Test
    fun differentTypesInOneRegionAreIndependentPairs() {
        val state = DangerMonitorReducer.reduce(
            DangerMonitorState(),
            DangerUpdate.Snapshot(
                listOf(
                    record(moscow.code, DangerType.DRONE, DangerLevel.WARNING, activatedAt = "10:00"),
                    record(moscow.code, DangerType.MISSILE, DangerLevel.WARNING, activatedAt = "10:00"),
                ),
                100L,
            ),
        )
        assertEquals(2, state.active.size)
        assertEquals(
            setOf(DangerKey(moscow.code, DangerType.DRONE), DangerKey(moscow.code, DangerType.MISSILE)),
            state.active.map { it.key }.toSet(),
        )
        assertEquals(2, state.events.size)
    }

    @Test
    fun failureKeepsActiveAndHistoryAndRecoveryWithSameActivatedAtDoesNotDuplicate() {
        val first = DangerMonitorReducer.reduce(
            DangerMonitorState(),
            DangerUpdate.Snapshot(
                listOf(record(moscow.code, DangerType.AIR, DangerLevel.ATTACK, activatedAt = "10:00")),
                100L,
            ),
        )
        val failed = DangerMonitorReducer.reduce(first, DangerUpdate.Failure("Нет сети", 150L))
        assertEquals(first.active, failed.active)
        assertEquals(first.events, failed.events)
        assertEquals(ConnectionStatus.ERROR, failed.connection)
        assertEquals("Нет сети", failed.errorMessage)
        assertEquals(100L, failed.lastSuccessAt)

        val recovered = DangerMonitorReducer.reduce(
            failed,
            DangerUpdate.Snapshot(
                listOf(record(moscow.code, DangerType.AIR, DangerLevel.ATTACK, activatedAt = "10:00")),
                300L,
            ),
        )
        assertEquals(ConnectionStatus.ONLINE, recovered.connection)
        assertNull(recovered.errorMessage)
        assertEquals(300L, recovered.lastSuccessAt)
        assertEquals(1, recovered.events.size)
        assertEquals(first.active.single().since, recovered.active.single().since)
    }

    @Test
    fun resetPreservesAccumulatedHistoryButClearsActiveState() {
        val active = DangerMonitorReducer.reduce(
            DangerMonitorState(),
            DangerUpdate.Snapshot(
                listOf(record(moscow.code, DangerType.AIR, DangerLevel.WARNING, activatedAt = "10:00")),
                100L,
            ),
        )
        val failed = DangerMonitorReducer.reduce(active, DangerUpdate.Failure("Сбой", 110L))
        val reset = DangerMonitorReducer.reduce(failed, DangerUpdate.Reset)

        assertTrue(reset.active.isEmpty())
        assertEquals("Смена источника не удаляет историю ленты", active.events, reset.events)
        assertEquals(active.nextEventId, reset.nextEventId)
        assertEquals(ConnectionStatus.CONNECTING, reset.connection)
        assertNull(reset.errorMessage)
        assertNull(reset.lastSuccessAt)

        val connecting = DangerMonitorReducer.reduce(reset, DangerUpdate.Connecting)
        assertEquals(ConnectionStatus.CONNECTING, connecting.connection)
        assertEquals(active.events, connecting.events)

        // v0.9: после сброса/перезапуска тот же activated_at не дублирует запись в истории.
        val freshSource = DangerMonitorReducer.reduce(
            connecting,
            DangerUpdate.Snapshot(
                listOf(record(moscow.code, DangerType.AIR, DangerLevel.WARNING, activatedAt = "10:00")),
                200L,
            ),
        )
        assertEquals(1, freshSource.events.size)
        assertEquals(1L, freshSource.events.single().id)
        assertEquals(1, freshSource.active.size)
        assertEquals(active.nextEventId, freshSource.nextEventId)

        // А вот новое activated_at — уже новое событие с новым id.
        val newAnnouncement = DangerMonitorReducer.reduce(
            freshSource,
            DangerUpdate.Snapshot(
                listOf(record(moscow.code, DangerType.AIR, DangerLevel.WARNING, activatedAt = "10:05")),
                300L,
            ),
        )
        assertEquals(2, newAnnouncement.events.size)
        assertEquals(setOf(1L, 2L), newAnnouncement.events.map { it.id }.toSet())
    }

    @Test
    fun historyIsBoundedTo1000NewestAndKeepsAlertAndClearRows() {
        var state = DangerMonitorState()
        var now = 1_000L
        val iterations = DangerMonitorReducer.MAX_EVENTS + 15
        repeat(iterations) { index ->
            val status = if (index % 2 == 0) DangerStatus.ACTIVE else DangerStatus.CANCEL
            val activatedAt = "%02d:%02d".format(index / 60, index % 60)
            val record = record(
                moscow.code,
                DangerType.AVIATION,
                DangerLevel.WARNING,
                status = status,
                activatedAt = activatedAt,
            )
            state = DangerMonitorReducer.reduce(state, DangerUpdate.Snapshot(listOf(record), now))
            now += 1_000L
        }

        assertEquals(1000, DangerMonitorReducer.MAX_EVENTS)
        assertEquals(DangerMonitorReducer.MAX_EVENTS, state.events.size)
        assertEquals(iterations.toLong() + 1L, state.nextEventId)
        assertEquals(iterations.toLong(), state.events.first().id)
        assertTrue(state.events.first().id > state.events.last().id)
        assertTrue(state.events.zipWithNext().all { (a, b) -> a.occurredAt >= b.occurredAt })
        assertTrue("В истории сохраняются записи отбоя", state.events.any { it.kind == EventKind.ALL_CLEAR })
        assertTrue("В истории сохраняются записи тревог", state.events.any { it.kind == EventKind.ALERT })
        assertFalse(state.active.isEmpty())
    }

    @Test
    fun clearHistoryOnlyEmptiesEventsAndKeepsActiveSnapshotAndIds() {
        val withSnapshot = DangerMonitorReducer.reduce(
            DangerMonitorState(),
            DangerUpdate.Snapshot(
                listOf(record(moscow.code, DangerType.AIR, DangerLevel.ATTACK, activatedAt = "10:00")),
                100L,
            ),
        )
        assertTrue(withSnapshot.active.isNotEmpty())
        assertTrue(withSnapshot.events.isNotEmpty())
        val cleared = DangerMonitorReducer.reduce(withSnapshot, DangerUpdate.ClearHistory)
        assertTrue("история ленты пуста", cleared.events.isEmpty())
        assertEquals("активные угрозы/снапшот не тронуты", withSnapshot.active, cleared.active)
        assertEquals(withSnapshot.connection, cleared.connection)
        assertEquals(withSnapshot.lastSuccessAt, cleared.lastSuccessAt)
        assertEquals(withSnapshot.nextEventId, cleared.nextEventId)
        assertEquals(withSnapshot.errorMessage, cleared.errorMessage)
        // Следующий снапшот продолжает нумерацию и снова наполняет ленту.
        val next = DangerMonitorReducer.reduce(
            cleared,
            DangerUpdate.Snapshot(
                listOf(record(moscow.code, DangerType.AIR, DangerLevel.ATTACK, activatedAt = "11:00")),
                200L,
            ),
        )
        assertTrue(next.events.isNotEmpty())
        assertTrue("нумерация продолжается после очистки", next.nextEventId > withSnapshot.nextEventId)
        assertTrue(next.events.first().id > withSnapshot.events.first().id)
    }

    @Test
    fun activeDangerContainsCanonicalTypeAndLevelAndPairKey() {
        val state = DangerMonitorReducer.reduce(
            DangerMonitorState(),
            DangerUpdate.Snapshot(
                listOf(record(moscow.code, DangerType.AVIATION, DangerLevel.ATTACK, activatedAt = "23:59")),
                100L,
            ),
        )
        assertTrue(state.active.single() is ActiveDanger)
        assertEquals(DangerType.AVIATION, state.active.single().dangerType)
        assertEquals(DangerLevel.ATTACK, state.active.single().level)
        assertEquals("23:59", state.active.single().activatedAt)
        assertEquals(DangerKey(moscow.code, DangerType.AVIATION), state.active.single().key)
        assertEquals("Москва: Угроза авиационной атаки", state.active.single().bannerText)
    }

    @Test
    fun sameAlertIsNotAddedAgainAfterRestartWithPersistedHistory() {
        val first = DangerMonitorReducer.reduce(
            DangerMonitorState(),
            DangerUpdate.Snapshot(
                listOf(record(moscow.code, DangerType.DRONE, DangerLevel.WARNING, activatedAt = "10:00")),
                1_000L,
            ),
        )
        assertEquals(1, first.events.size)
        val persistedEvent = first.events.single()
        assertEquals("RU-MOW|drone|10:00", persistedEvent.dedupKey)

        // Имитация нового запуска: активных записей нет, но история загружена из хранилища.
        val afterRestart = DangerMonitorState(
            events = first.events,
            nextEventId = first.nextEventId,
        )
        val reopened = DangerMonitorReducer.reduce(
            afterRestart,
            DangerUpdate.Snapshot(
                listOf(record(moscow.code, DangerType.DRONE, DangerLevel.WARNING, activatedAt = "10:00")),
                2_000L,
            ),
        )
        assertEquals(1, reopened.active.size)
        assertEquals("Дубликат тревоги не добавляется в ленту", listOf(persistedEvent), reopened.events)
        assertEquals(first.nextEventId, reopened.nextEventId)

        // Смена activated_at — новое объявление, его добавляем.
        val repeated = DangerMonitorReducer.reduce(
            reopened,
            DangerUpdate.Snapshot(
                listOf(record(moscow.code, DangerType.DRONE, DangerLevel.WARNING, activatedAt = "10:05")),
                3_000L,
            ),
        )
        assertEquals(2, repeated.events.size)
        assertEquals("10:05", repeated.events.first().activatedAt)
        assertEquals(2L, repeated.events.first().id)
    }

    @Test
    fun nullActivatedAtUsesLastSuccessfulPollDateAsDedupFallback() {
        val dayOne = 1_797_865_200_000L // 2026-12-22 около полудня UTC
        val first = DangerMonitorReducer.reduce(
            DangerMonitorState(),
            DangerUpdate.Snapshot(
                listOf(record(moscow.code, DangerType.AIR, DangerLevel.WARNING, activatedAt = null)),
                dayOne,
            ),
        )
        assertEquals(1, first.events.size)
        val expectedDate = java.time.Instant.ofEpochMilli(dayOne)
            .atZone(java.time.ZoneId.systemDefault())
            .toLocalDate()
            .toString()
        assertEquals("RU-MOW|air|$expectedDate", first.events.single().dedupKey)

        val afterRestart = DangerMonitorState(events = first.events, nextEventId = first.nextEventId)
        val sameDay = DangerMonitorReducer.reduce(
            afterRestart,
            DangerUpdate.Snapshot(
                listOf(record(moscow.code, DangerType.AIR, DangerLevel.WARNING, activatedAt = null)),
                dayOne + 60_000L,
            ),
        )
        assertEquals("Без activated_at повтор в тот же день не дублируется", 1, sameDay.events.size)

        // Новый запуск на следующий день: активных записей ещё нет, история сохранена.
        val nextDay = DangerMonitorReducer.reduce(
            sameDay.copy(active = emptyList()),
            DangerUpdate.Snapshot(
                listOf(record(moscow.code, DangerType.AIR, DangerLevel.WARNING, activatedAt = null)),
                dayOne + 86_400_000L,
            ),
        )
        assertEquals("Дата последнего успешного опроса изменилась — ключ другой", 2, nextDay.events.size)
    }

    @Test
    fun cityAndOblastEventsOfSameRegionAndTypeAreIndependentPlaces() {
        val first = DangerMonitorReducer.reduce(
            DangerMonitorState(),
            DangerUpdate.Snapshot(
                listOf(
                    record(moscow.code, DangerType.DRONE, activatedAt = "10:00", place = "Мелитополь"),
                    record(moscow.code, DangerType.DRONE, activatedAt = "10:00", place = "Бердянск"),
                    record(moscow.code, DangerType.DRONE, activatedAt = "10:00", place = null),
                ),
                1_000L,
            ),
        )
        assertEquals(3, first.active.size)
        assertEquals(setOf("Мелитополь", "Бердянск", null), first.active.map { it.place }.toSet())
        assertEquals(3, alerts(first.events).size)
        assertEquals(3, alerts(first.events).map { it.dedupKey }.toSet().size)

        // Областная запись исчезла: отбой только у неё, города остаются активными.
        val withoutOblast = DangerMonitorReducer.reduce(
            first,
            DangerUpdate.Snapshot(
                listOf(
                    record(moscow.code, DangerType.DRONE, activatedAt = "10:00", place = "Мелитополь"),
                    record(moscow.code, DangerType.DRONE, activatedAt = "10:00", place = "Бердянск"),
                ),
                2_000L,
            ),
        )
        assertEquals(2, withoutOblast.active.size)
        assertEquals(setOf("Мелитополь", "Бердянск"), withoutOblast.active.map { it.place }.toSet())
        assertEquals(EventKind.ALL_CLEAR, withoutOblast.events.first().kind)
        assertNull(withoutOblast.events.first().place)
        assertEquals(3, alerts(withoutOblast.events).size)
    }

    @Test
    fun twoLazurnoeRecordsWithDifferentActivatedAtBothCreateAlerts() {
        val first = DangerMonitorReducer.reduce(
            DangerMonitorState(),
            DangerUpdate.Snapshot(
                listOf(
                    record("RU-KHER", DangerType.DRONE, DangerLevel.ATTACK, activatedAt = "10:00", place = "Лазурное"),
                    record("RU-KHER", DangerType.DRONE, DangerLevel.ATTACK, activatedAt = "10:05", place = "Лазурное"),
                ),
                receivedAt = 1_000L,
            ),
        )
        assertEquals("Обе активные записи сохранены", 2, first.active.size)
        assertEquals(setOf("10:00", "10:05"), first.active.map { it.activatedAt }.toSet())
        assertEquals(setOf("Лазурное"), first.active.map { it.place }.toSet())
        val created = alerts(first.events)
        assertEquals("Обе записи создают отдельные ALERT", 2, created.size)
        assertEquals(setOf("10:00", "10:05"), created.map { it.activatedAt }.toSet())
        assertEquals(2, created.map { it.dedupKey }.toSet().size)
        assertEquals(3L, first.nextEventId)
    }

    @Test
    fun updatingActivatedAtWhileAlertIsActiveDoesNotCreateAllClear() {
        val initial = DangerMonitorReducer.reduce(
            DangerMonitorState(),
            DangerUpdate.Snapshot(
                listOf(
                    record("RU-KHER", DangerType.DRONE, DangerLevel.ATTACK, activatedAt = "10:00", place = "Лазурное"),
                ),
                receivedAt = 1_000L,
            ),
        )
        val updated = DangerMonitorReducer.reduce(
            initial,
            DangerUpdate.Snapshot(
                listOf(
                    record("RU-KHER", DangerType.DRONE, DangerLevel.ATTACK, activatedAt = "10:05", place = "Лазурное"),
                ),
                receivedAt = 2_000L,
            ),
        )
        assertEquals(1, updated.active.size)
        assertEquals("10:05", updated.active.single().activatedAt)
        assertTrue("Смена activated_at не является отбоем", updated.events.none { it.kind == EventKind.ALL_CLEAR })
        assertEquals(2, alerts(updated.events).size)
        assertEquals("10:05", updated.events.first().activatedAt)
        assertEquals(EventKind.ALERT, updated.events.first().kind)
    }

    @Test
    fun disappearanceOfAllRecordsForLogicalKeyCreatesSingleAllClear() {
        val active = DangerMonitorReducer.reduce(
            DangerMonitorState(),
            DangerUpdate.Snapshot(
                listOf(
                    record("RU-KHER", DangerType.DRONE, DangerLevel.ATTACK, activatedAt = "10:00", place = "Лазурное"),
                    record("RU-KHER", DangerType.DRONE, DangerLevel.ATTACK, activatedAt = "10:05", place = "Лазурное"),
                ),
                receivedAt = 1_000L,
            ),
        )
        val cleared = DangerMonitorReducer.reduce(
            active,
            DangerUpdate.Snapshot(emptyList(), receivedAt = 2_000L),
        )
        assertEquals(emptyList<ActiveDanger>(), cleared.active)
        val clearEvents = cleared.events.filter { it.kind == EventKind.ALL_CLEAR }
        assertEquals("Один ALL_CLEAR на логический ключ", 1, clearEvents.size)
        assertEquals("RU-KHER", clearEvents.single().regionCode)
        assertEquals(DangerType.DRONE, clearEvents.single().dangerType)
        assertEquals("Лазурное", clearEvents.single().place)
        assertEquals(3, cleared.events.size)
    }

    @Test
    fun fullDuplicateSnapshotLeavesStateUnchanged() {
        val records = listOf(
            record("RU-KHER", DangerType.DRONE, DangerLevel.ATTACK, activatedAt = "10:00", place = "Лазурное"),
            record("RU-KHER", DangerType.DRONE, DangerLevel.ATTACK, activatedAt = "10:05", place = "Лазурное"),
        )
        val state = DangerMonitorReducer.reduce(
            DangerMonitorState(),
            DangerUpdate.Snapshot(records, receivedAt = 1_000L),
        )
        val duplicate = DangerMonitorReducer.reduce(
            state,
            DangerUpdate.Snapshot(records, receivedAt = 1_000L),
        )
        assertEquals(state, duplicate)
    }
}
