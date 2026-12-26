package ru.kartaopasnosti.data.source

import java.io.IOException
import kotlin.random.Random
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.kartaopasnosti.data.model.DangerLevel
import ru.kartaopasnosti.data.model.DangerStatus
import ru.kartaopasnosti.data.model.DangerType
import ru.kartaopasnosti.data.model.DangerUpdate
import ru.kartaopasnosti.data.model.RegionCatalog

@OptIn(ExperimentalCoroutinesApi::class)
class DangerSourcesTest {
    @Test
    fun demoFirstAlarmWithinThirtySecondsThenRandomTwentyToFortySecondEvents() = runTest {
        val source = DemoDangerDataSource(
            random = Random(42),
            clock = { testScheduler.currentTime },
        )
        val updates = mutableListOf<DangerUpdate>()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            source.observe().toList(updates)
        }
        runCurrent()
        assertEquals(2, updates.size)
        assertEquals(DangerUpdate.Connecting, updates[0])
        assertTrue((updates[1] as DangerUpdate.Snapshot).records.isEmpty())

        var previousSnapshotTime = 0L
        repeat(8) { index ->
            var waited = 0L
            while (updates.filterIsInstance<DangerUpdate.Snapshot>().count { it.receivedAt > 0L } <= index) {
                advanceTimeBy(500L)
                runCurrent()
                waited += 500L
                assertTrue("Событие DEMO не наступило за отведённое время", waited <= 45_000L)
            }
            val snapshot = updates.filterIsInstance<DangerUpdate.Snapshot>().filter { it.receivedAt > 0L }[index]
            val gap = snapshot.receivedAt - previousSnapshotTime
            if (index == 0) {
                assertTrue("Первая тревога должна случиться в пределах 24–29 с, а не $gap", gap in 24_000L..29_000L)
                assertTrue(snapshot.records.any { it.active })
                assertTrue("Первое событие обязано быть тревогой", snapshot.records.all { it.active })
                assertTrue("DEMO заполняет activated_at для активного объявления", snapshot.records.all { it.activatedAt != null })
            } else {
                assertTrue("Интервал между событиями DEMO $gap мс вне 20–40 с", gap in 20_000L..40_000L)
            }
            assertTrue(snapshot.records.all { it.dangerType in DangerType.entries })
            assertTrue(snapshot.records.all { it.level in DangerLevel.entries })
            assertTrue(snapshot.records.all { it.status == DangerStatus.ACTIVE || it.status == DangerStatus.CANCEL })
            assertTrue(snapshot.records.all { RegionCatalog.find(it.regionCode) != null })
            previousSnapshotTime = snapshot.receivedAt
        }

        val snapshots = updates.filterIsInstance<DangerUpdate.Snapshot>().filter { it.receivedAt > 0L }
        assertTrue("DEMO должен выдавать и тревоги, и отбои", snapshots.any { s -> s.records.any { it.active } })
        assertTrue("DEMO должен выдавать и тревоги, и отбои", snapshots.any { s -> s.records.any { !it.active } })
        assertTrue("Одновременно активно не более трёх угроз", snapshots.all { s -> s.records.count { it.active } <= 3 })
        job.cancel()
    }

    @Test
    fun remotePollsAtIntervalAndKeepsGoingAfterMalformedAndNetworkErrors() = runTest {
        val bodies = ArrayDeque(
            listOf(
                """[{"region_code":"RU-MOW","danger_type":"drone","level":"warning","status":"active","activated_at":"17:30","updated_at":"2026-12-21T17:30:05Z"}]""",
                "не json",
                "__NETWORK__",
                """[{"region_code":"RU-MOW","danger_type":"drone","level":"warning","status":"cancel","activated_at":"17:30","updated_at":"2026-12-21T17:31:05Z"}]""",
            ),
        )
        var calls = 0
        val source = RemoteDangerDataSource(
            urlProvider = { "https://example.com/feed.json" },
            pollIntervalMillis = 30_000L,
            clock = { testScheduler.currentTime },
            fetchBody = {
                calls++
                val next = bodies.removeFirst()
                if (next == "__NETWORK__") throw IOException("соединение сброшено")
                next
            },
        )
        val updates = mutableListOf<DangerUpdate>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            source.observe().toList(updates)
        }
        runCurrent()
        assertEquals(DangerUpdate.Connecting, updates.first())
        assertEquals(1, calls)
        val first = updates.filterIsInstance<DangerUpdate.Snapshot>().single()
        assertTrue(first.records.single().active)
        assertEquals(DangerType.DRONE, first.records.single().dangerType)
        assertEquals(DangerLevel.WARNING, first.records.single().level)
        assertEquals(DangerStatus.ACTIVE, first.records.single().status)
        assertEquals("17:30", first.records.single().activatedAt)
        assertEquals(0L, first.receivedAt)

        advanceTimeBy(30_000L)
        runCurrent()
        assertEquals(2, calls)
        val formatError = updates.filterIsInstance<DangerUpdate.Failure>().single()
        assertTrue(formatError.message.orEmpty().startsWith("Некорректная лента"))

        advanceTimeBy(30_000L)
        runCurrent()
        assertEquals(3, calls)
        assertEquals(2, updates.count { it is DangerUpdate.Failure })
        assertTrue(updates.filterIsInstance<DangerUpdate.Failure>().last().message.orEmpty().contains("Сетевая ошибка"))

        advanceTimeBy(30_000L)
        runCurrent()
        assertEquals(4, calls)
        assertEquals(2, updates.count { it is DangerUpdate.Snapshot })
        assertTrue(updates.last() is DangerUpdate.Snapshot)
        val cancelled = (updates.last() as DangerUpdate.Snapshot).records.single()
        assertTrue(!cancelled.active)
        assertEquals(DangerStatus.CANCEL, cancelled.status)
        assertEquals(DangerLevel.WARNING, cancelled.level)
        assertEquals("17:30", cancelled.activatedAt)

        // До следующего опроса новых обращений нет.
        advanceTimeBy(29_000L)
        runCurrent()
        assertEquals(4, calls)
    }

    @Test
    fun remoteReportsInvalidUrlWithoutCallingNetwork() = runTest {
        var called = false
        val source = RemoteDangerDataSource(
            urlProvider = { "ftp://bad.example/feed.json" },
            pollIntervalMillis = 30_000L,
            fetchBody = { called = true; "[]" },
        )
        val updates = mutableListOf<DangerUpdate>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            source.observe().toList(updates)
        }
        runCurrent()
        assertTrue(!called)
        val failure = updates.filterIsInstance<DangerUpdate.Failure>().single()
        assertTrue(failure.message.orEmpty().contains("http://"))
    }

    @Test
    fun manualRefreshBypassesPollDelayAndAddsCacheBustingTimestamp() = runTest {
        var requested = ""
        val source = RemoteDangerDataSource(
            urlProvider = { "https://example.com/feed.json" },
            pollIntervalMillis = 30_000L,
            clock = { 1_767_000_000_123L },
            fetchBody = { url ->
                requested = url
                "[]"
            },
        )
        val update = source.refreshNow()
        assertTrue(update is DangerUpdate.Snapshot)
        assertEquals("https://example.com/feed.json?v=1767000000123", requested)
    }

    @Test
    fun cacheBusterPreservesExistingQueryAndFragment() {
        assertEquals(
            "https://example.com/feed.json?token=abc&v=42",
            withCacheBuster("https://example.com/feed.json?token=abc", 42L),
        )
        assertEquals(
            "https://example.com/feed.json?token=abc&v=42#section",
            withCacheBuster("https://example.com/feed.json?token=abc#section", 42L),
        )
        assertEquals(
            "https://example.com/feed.json?v=42",
            withCacheBuster("https://example.com/feed.json?token=abc", 42L).replace("token=abc&", ""),
        )
    }

}
