package ru.kartaopasnosti.data.source

import kotlin.random.Random
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.kartaopasnosti.data.model.DangerLevel
import ru.kartaopasnosti.data.model.DangerStatus
import ru.kartaopasnosti.data.model.DangerType
import ru.kartaopasnosti.data.model.DangerUpdate
import ru.kartaopasnosti.data.model.RegionCatalog

class DemoAlternationTest {
    @Test fun oddRandomEvenHomeParity() {
        assertEquals(DemoAlternationKind.RANDOM, demoKindForOrdinal(1))
        assertEquals(DemoAlternationKind.HOME, demoKindForOrdinal(2))
        assertEquals(DemoAlternationKind.RANDOM, demoKindForOrdinal(3))
        assertEquals(DemoAlternationKind.HOME, demoKindForOrdinal(4))
    }

    @Test fun homeEventHasFixedParametersAndNovosibirskIsInDemoRegionCatalog() = runTest {
        val base = 1_800_000_000_000L
        val store = InMemoryDemoAlternationStore()
        val source = DemoDangerDataSource(
            random = Random(42), clock = { base + testScheduler.currentTime },
            firstDelayRangeMillis = 1L..1L, delayRangeMillis = 1L..1L, alternationStore = store,
            myRegionCode = { "RU-NVS" },
        )
        val updates = source.observe().take(4).toList()
        val snapshots = updates.filterIsInstance<DangerUpdate.Snapshot>()
        assertTrue("Первый случайный снимок не является домашним выбранным регионом", snapshots[1].records.none { it.place == "Новосибирская область" && it.dangerType == DangerType.DRONE && it.level == DangerLevel.ATTACK })
        val home = snapshots[2].records.single { it.regionCode == "RU-NVS" && it.place == "Новосибирская область" && it.dangerType == DangerType.DRONE && it.level == DangerLevel.ATTACK }
        assertEquals("RU-NVS", home.regionCode)
        assertEquals("Новосибирская область", home.regionName)
        assertEquals(DangerType.DRONE, home.dangerType)
        assertEquals(DangerLevel.ATTACK, home.level)
        assertEquals(DangerStatus.ACTIVE, home.status)
        assertEquals(2, store.count)
        assertEquals("RU-NVS", RegionCatalog.find("RU-NVS")?.code)
        assertEquals("Новосибирская область", RegionCatalog.find("RU-NVS")?.name)
    }

    @Test fun counterSurvivesSourceRecreationAndNextOrdinalIsRandomAgain() = runTest {
        val base = 1_800_000_000_000L
        val shared = InMemoryDemoAlternationStore(initial = 2)
        val recreated = DemoDangerDataSource(
            random = Random(42), clock = { base + testScheduler.currentTime },
            firstDelayRangeMillis = 1L..1L, delayRangeMillis = 1L..1L, alternationStore = shared,
            myRegionCode = { "RU-NVS" },
        )
        val updates = recreated.observe().take(3).toList()
        val firstEvent = updates.filterIsInstance<DangerUpdate.Snapshot>().last()
        assertEquals("После смены источника счётчик=2 сохранён, следующее событие №3 — случайное", 3, shared.count)
        assertEquals(3, shared.count)
        assertFalse(demoKindForOrdinal(shared.count) == DemoAlternationKind.HOME)
    }

    @Test fun emptyMyRegionFallsBackToRandomOnEvenAndChangingSettingChangesNextHome() = runTest {
        val base = 1_800_000_000_000L
        val emptyStore = InMemoryDemoAlternationStore(initial = 1) // следующий ordinal=2 (чётный)
        val noHome = DemoDangerDataSource(
            random = Random(42), clock = { base + testScheduler.currentTime },
            firstDelayRangeMillis = 1L..1L, delayRangeMillis = 1L..1L, alternationStore = emptyStore,
            myRegionCode = { null },
        )
        val randomEven = noHome.observe().take(3).toList().filterIsInstance<DangerUpdate.Snapshot>().last()
        assertTrue("Без настройки чётное событие не падает и идёт случайной веткой", randomEven.records.isNotEmpty())
        assertEquals(2, emptyStore.count)
        val changedStore = InMemoryDemoAlternationStore(initial = 1)
        var selected = "RU-MOW"
        val changing = DemoDangerDataSource(
            random = Random(7), clock = { base + testScheduler.currentTime },
            firstDelayRangeMillis = 1L..1L, delayRangeMillis = 1L..1L, alternationStore = changedStore,
            myRegionCode = { selected },
        )
        val moscow = changing.observe().take(3).toList().filterIsInstance<DangerUpdate.Snapshot>().last()
        val home = moscow.records.single { it.place == "Москва" }
        assertEquals("RU-MOW", home.regionCode)
        assertEquals(DangerType.DRONE, home.dangerType)
        assertEquals(DangerLevel.ATTACK, home.level)
        assertEquals(DangerStatus.ACTIVE, home.status)
        // Настройка прочитана в момент события: смена значения влияет на следующее чётное.
        selected = "RU-NVS"
        val nextStore = InMemoryDemoAlternationStore(initial = 3) // ordinal=4 чётный
        val next = DemoDangerDataSource(
            random = Random(7), clock = { base + testScheduler.currentTime },
            firstDelayRangeMillis = 1L..1L, delayRangeMillis = 1L..1L, alternationStore = nextStore,
            myRegionCode = { selected },
        ).observe().take(3).toList().filterIsInstance<DangerUpdate.Snapshot>().last()
        assertTrue(next.records.any { it.regionCode == "RU-NVS" && it.place == "Новосибирская область" })
    }
}
