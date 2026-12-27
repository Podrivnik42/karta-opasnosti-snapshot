package ru.kartaopasnosti.ui.alerts

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.kartaopasnosti.data.model.DangerEvent
import ru.kartaopasnosti.data.model.DangerLevel
import ru.kartaopasnosti.data.model.DangerType
import ru.kartaopasnosti.data.model.EventKind

@OptIn(ExperimentalCoroutinesApi::class)
class AlertEffectsTest {
    private class FakeNotifier : AlertNotifier {
        var notificationCount = 0
        var specialNotificationCount = 0
        var released = false

        override fun notifyNewAlert() {
            notificationCount++
        }

        override fun notifySelectedRegionAlert() {
            specialNotificationCount++
        }

        override fun release() {
            released = true
        }
    }

    private fun alert(
        id: Long,
        regionCode: String = "RU-MOW",
        type: DangerType = DangerType.DRONE,
        level: DangerLevel = DangerLevel.WARNING,
        activatedAt: String? = "10:00",
    ) = DangerEvent(
        id = id,
        occurredAt = id * 1_000L,
        regionCode = regionCode,
        regionName = "Москва",
        dangerType = type,
        level = level,
        activatedAt = activatedAt,
        kind = EventKind.ALERT,
    )

    private fun clear(
        id: Long,
        regionCode: String = "RU-MOW",
        type: DangerType = DangerType.DRONE,
        level: DangerLevel = DangerLevel.WARNING,
        activatedAt: String? = "10:00",
    ) = DangerEvent(
        id = id,
        occurredAt = id * 1_000L,
        regionCode = regionCode,
        regionName = "Москва",
        dangerType = type,
        level = level,
        activatedAt = activatedAt,
        kind = EventKind.ALL_CLEAR,
    )

    private class RecordingAnnouncer : EventSpeechAnnouncer {
        val announcements = mutableListOf<Pair<DangerEvent, Boolean>>()
        val cityNames = mutableListOf<String?>()

        override fun announce(event: DangerEvent, isUsersRegion: Boolean, cityName: String?) {
            announcements += event to isUsersRegion
            cityNames += cityName
        }
    }

    private class Harness(
        scope: TestScope,
        soundEnabled: Boolean = true,
        lastEventId: Long = 0L,
        selectedRegionCode: String? = null,
        ttsEnabled: Boolean = false,
    ) {
        val notifier = FakeNotifier()
        val bell = BellBlinkController(scope)
        val banner = ThreatBannerController(scope)
        val speech = RecordingAnnouncer()
        var soundEnabled = soundEnabled
        var selectedRegionCode = selectedRegionCode
        var ttsEnabled = ttsEnabled
        val effects = AlertEffects(
            notifier = notifier,
            bellBlinkController = bell,
            threatBannerController = banner,
            initialLastEventId = lastEventId,
            isSoundEnabled = { this.soundEnabled },
            isSelectedRegion = { code -> code == this.selectedRegionCode },
            speechAnnouncer = speech,
            isTtsEnabled = { this.ttsEnabled },
        )
    }

    @Test
    fun newAlertTriggersSoundBellAndBannerThenBellAndBannerStopSilently() = runTest {
        val harness = Harness(this)
        val event = alert(id = 1L)

        harness.effects.onEvents(listOf(event), now = 0L)
        runCurrent()
        assertEquals(1, harness.notifier.notificationCount)
        assertTrue(harness.bell.blinking.value)
        assertEquals(event, harness.banner.event.value)

        // Повторное наблюдение той же записи (тот же id/activated_at) не озвучивается и не перезапускает таймеры.
        harness.effects.onEvents(listOf(event), now = 30_000L)
        assertEquals(1, harness.notifier.notificationCount)
        advanceTimeBy(ThreatBannerController.DEFAULT_DURATION_MILLIS)
        runCurrent()
        assertNull("Плашка исчезает после 10 секунд", harness.banner.event.value)
        assertTrue("Колокольчик ещё мигает", harness.bell.blinking.value)
        advanceTimeBy(
            BellBlinkController.DEFAULT_DURATION_MILLIS - ThreatBannerController.DEFAULT_DURATION_MILLIS - 1L,
        )
        runCurrent()
        assertTrue(harness.bell.blinking.value)
        assertEquals("После двух минут мигание прекращается без дополнительного звука", 1, harness.notifier.notificationCount)

        advanceTimeBy(1L)
        runCurrent()
        assertFalse(harness.bell.blinking.value)
        assertEquals(1, harness.notifier.notificationCount)
    }

    @Test
    fun allClearStopsBellEarlyWithoutSoundAndDoesNotRestartIt() = runTest {
        val harness = Harness(this)
        harness.effects.onEvents(listOf(alert(1L)), now = 0L)
        runCurrent()
        assertTrue(harness.bell.blinking.value)
        assertEquals(1, harness.notifier.notificationCount)

        harness.effects.onEvents(listOf(alert(1L), clear(2L)), now = 10_000L)
        runCurrent()
        assertFalse("Отбой раньше двух минут сразу прекращает мигание", harness.bell.blinking.value)
        assertEquals("Отбой не проигрывает звук", 1, harness.notifier.notificationCount)

        advanceTimeBy(BellBlinkController.DEFAULT_DURATION_MILLIS * 2)
        runCurrent()
        assertFalse(harness.bell.blinking.value)
        assertNull(harness.banner.event.value)
        assertEquals(1, harness.notifier.notificationCount)
    }

    @Test
    fun repeatAlertWithChangedActivatedAtPlaysAgainAndRestartsTimers() = runTest {
        val harness = Harness(this)
        harness.effects.onEvents(listOf(alert(1L, activatedAt = "10:00")), now = 0L)
        runCurrent()
        assertEquals(1, harness.notifier.notificationCount)
        assertTrue(harness.bell.blinking.value)
        assertEquals(1L, harness.banner.event.value?.id)

        advanceTimeBy(60_000L)
        runCurrent()
        assertNull("Первая плашка уже завершила показ", harness.banner.event.value)
        val repeated = alert(2L, level = DangerLevel.ATTACK, activatedAt = "10:05")
        harness.effects.onEvents(listOf(repeated, alert(1L, activatedAt = "10:00")), now = 60_000L)
        runCurrent()
        assertEquals("Новый activated_at — новое событие, звук играет повторно", 2, harness.notifier.notificationCount)
        assertTrue(harness.bell.blinking.value)
        assertEquals(repeated, harness.banner.event.value)

        // Первый таймер колокольчика истёк бы на 120000 мс, но повтор перезапустил его до 180000 мс.
        advanceTimeBy(61_000L)
        runCurrent()
        assertTrue(harness.bell.blinking.value)
        assertEquals("Новая плашка уже скрылась через 10 секунд", null, harness.banner.event.value)
        assertEquals(2, harness.notifier.notificationCount)
        advanceTimeBy(59_000L)
        runCurrent()
        assertFalse(harness.bell.blinking.value)
        assertEquals(2, harness.notifier.notificationCount)
    }

    @Test
    fun twoPairsKeepBellUntilEachIsClearedOrExpiredAndBannerShowsOnlyLatest() = runTest {
        val harness = Harness(this)
        val drone = alert(1L, type = DangerType.DRONE)
        val missile = alert(2L, type = DangerType.MISSILE, level = DangerLevel.ATTACK)
        harness.effects.onEvents(listOf(drone, missile), now = 0L)
        runCurrent()
        assertEquals(2, harness.notifier.notificationCount)
        assertTrue(harness.bell.blinking.value)
        assertEquals("FIFO: первой показывается первая тревога пачки", drone, harness.banner.event.value)

        advanceTimeBy(60_000L)
        runCurrent()
        val clearDrone = clear(3L, type = DangerType.DRONE)
        harness.effects.onEvents(listOf(clearDrone, drone, missile), now = 60_000L)
        runCurrent()
        assertTrue("Вторая активная пара продолжает мигать", harness.bell.blinking.value)
        assertEquals(2, harness.notifier.notificationCount)

        advanceTimeBy(60_000L)
        runCurrent()
        assertFalse("После двух минут с последнего нового события мигание прекращается", harness.bell.blinking.value)
        assertEquals(2, harness.notifier.notificationCount)
    }

    @Test
    fun persistedHistoryIsNotSoundedAgainOnStartup() = runTest {
        val harness = Harness(this, lastEventId = 42L)
        val loaded = alert(42L, activatedAt = "10:00")

        harness.effects.onEvents(listOf(loaded), now = 0L)
        runCurrent()
        assertEquals(0, harness.notifier.notificationCount)
        assertFalse(harness.bell.blinking.value)
        assertNull(harness.banner.event.value)

        val fresh = alert(43L, activatedAt = "10:05")
        harness.effects.onEvents(listOf(fresh, loaded), now = 1_000L)
        runCurrent()
        assertEquals(1, harness.notifier.notificationCount)
        assertTrue(harness.bell.blinking.value)
        assertEquals(fresh, harness.banner.event.value)
        advanceTimeBy(BellBlinkController.DEFAULT_DURATION_MILLIS + 2_000L)
        runCurrent()
        assertFalse(harness.bell.blinking.value)
    }

    @Test
    fun mutedSoundSuppressesNotifierButBellBannerAndHistoryEffectsStillWork() = runTest {
        val harness = Harness(this, soundEnabled = false)
        val event = alert(1L)
        harness.effects.onEvents(listOf(event), now = 0L)
        runCurrent()
        assertEquals("При выключенном звуке бипы и вибрация не запускаются", 0, harness.notifier.notificationCount)
        assertTrue("Мигание колокольчика работает независимо от звука", harness.bell.blinking.value)
        assertEquals("Событийная плашка работает независимо от звука", event, harness.banner.event.value)

        harness.effects.onEvents(listOf(alert(2L, activatedAt = "10:05"), event), now = 1_000L)
        runCurrent()
        assertEquals(0, harness.notifier.notificationCount)
        assertTrue(harness.bell.blinking.value)

        // После включения звука следующее новое событие снова озвучивается.
        harness.soundEnabled = true
        harness.effects.onEvents(listOf(alert(3L, activatedAt = "10:10"), event), now = 2_000L)
        runCurrent()
        assertEquals(1, harness.notifier.notificationCount)

        advanceTimeBy(BellBlinkController.DEFAULT_DURATION_MILLIS + 2_000L)
        runCurrent()
        assertFalse(harness.bell.blinking.value)
    }

    @Test
    fun threatBannerQueuesNextEventAndHidesEachAfterTenSeconds() = runTest {
        val banner = ThreatBannerController(this)
        val first = alert(1L, activatedAt = "10:00")
        val second = alert(2L, type = DangerType.AIR, level = DangerLevel.ATTACK, activatedAt = "10:01")
        banner.onEvent(first)
        runCurrent()
        assertEquals(first, banner.event.value)

        advanceTimeBy(6_000L)
        runCurrent()
        banner.onEvent(second)
        runCurrent()
        assertEquals("Второе событие ждёт в FIFO-очереди, первая плашка ещё видна", first, banner.event.value)

        advanceTimeBy(4_000L)
        runCurrent()
        assertEquals("После 10 секунд первой плашки показана вторая", second, banner.event.value)
        advanceTimeBy(9_999L)
        runCurrent()
        assertEquals(second, banner.event.value)
        advanceTimeBy(1L)
        runCurrent()
        assertNull(banner.event.value)

        banner.onEvent(clear(3L))
        runCurrent()
        assertNull("Отбой не показывает верхнюю плашку", banner.event.value)
    }

    @Test
    fun selectedRegionTriggersSpecialSignalAndRepeatsWhenActivatedAtChanges() = runTest {
        val harness = Harness(this, selectedRegionCode = "RU-MOW")
        val first = alert(1L, regionCode = "RU-MOW", activatedAt = "10:00")
        harness.effects.onEvents(listOf(first), now = 0L)
        runCurrent()
        assertEquals("Обычный короткий сигнал для выбранного региона не используется", 0, harness.notifier.notificationCount)
        assertEquals(1, harness.notifier.specialNotificationCount)
        assertTrue(harness.bell.blinking.value)

        // Другой регион — обычный короткий сигнал.
        val other = alert(2L, regionCode = "RU-SPE", activatedAt = "10:01")
        harness.effects.onEvents(listOf(other, first), now = 1_000L)
        runCurrent()
        assertEquals(1, harness.notifier.notificationCount)
        assertEquals(1, harness.notifier.specialNotificationCount)

        // Повторное объявление по выбранному региону с новым activated_at снова даёт особый сигнал.
        val repeated = alert(3L, regionCode = "RU-MOW", activatedAt = "10:05")
        harness.effects.onEvents(listOf(repeated, other, first), now = 2_000L)
        runCurrent()
        assertEquals(1, harness.notifier.notificationCount)
        assertEquals(2, harness.notifier.specialNotificationCount)

        // При mute не звучит ни обычный, ни особый сигнал.
        harness.soundEnabled = false
        harness.effects.onEvents(
            listOf(alert(4L, regionCode = "RU-MOW", activatedAt = "10:10"), repeated, other, first),
            now = 3_000L,
        )
        runCurrent()
        assertEquals(1, harness.notifier.notificationCount)
        assertEquals(2, harness.notifier.specialNotificationCount)

        advanceTimeBy(BellBlinkController.DEFAULT_DURATION_MILLIS + 3_000L)
        runCurrent()
        assertFalse(harness.bell.blinking.value)
    }

    @Test
    fun ttsSpeaksEachNewAlertAndObeysMuteAndTtsToggle() = runTest {
        val harness = Harness(this, ttsEnabled = true, selectedRegionCode = "RU-MOW")
        val selectedAlert = alert(
            1L,
            regionCode = "RU-MOW",
            type = DangerType.MISSILE,
            level = DangerLevel.ATTACK,
            activatedAt = "10:00",
        )
        harness.effects.onEvents(listOf(selectedAlert), now = 0L)
        runCurrent()
        assertEquals(listOf(selectedAlert to true), harness.speech.announcements)
        assertEquals("Существующий особый сигнал региона сохранён", 1, harness.notifier.specialNotificationCount)

        // Повторная доставка той же записи id не озвучивается снова.
        harness.effects.onEvents(listOf(selectedAlert), now = 1_000L)
        runCurrent()
        assertEquals(1, harness.speech.announcements.size)

        // Oзвучка выключена тогглом — обычный звук остаётся, TTS молчит.
        harness.ttsEnabled = false
        val mutedTtsAlert = alert(2L, regionCode = "RU-SPE", type = DangerType.AIR, level = DangerLevel.WARNING, activatedAt = "10:05")
        harness.effects.onEvents(listOf(mutedTtsAlert, selectedAlert), now = 2_000L)
        runCurrent()
        assertEquals(1, harness.notifier.notificationCount)
        assertEquals(1, harness.speech.announcements.size)

        // TTS включён, но колокольчик-mute выключил весь звук — голос тоже не запускается.
        harness.ttsEnabled = true
        harness.soundEnabled = false
        val mutedAlert = alert(3L, regionCode = "RU-SPE", type = DangerType.AVIATION, level = DangerLevel.ATTACK, activatedAt = "10:06")
        harness.effects.onEvents(listOf(mutedAlert, mutedTtsAlert, selectedAlert), now = 3_000L)
        runCurrent()
        assertEquals(1, harness.notifier.notificationCount)
        assertEquals(1, harness.speech.announcements.size)

        // После снятия mute новое объявление обычного региона озвучивается, а плашка/бип работают как раньше.
        harness.soundEnabled = true
        val normalAlert = alert(4L, regionCode = "RU-SPE", type = DangerType.DRONE, level = DangerLevel.WARNING, activatedAt = "10:07")
        harness.effects.onEvents(listOf(normalAlert, mutedAlert, mutedTtsAlert, selectedAlert), now = 4_000L)
        runCurrent()
        assertEquals(2, harness.notifier.notificationCount)
        assertEquals(listOf(selectedAlert to true, normalAlert to false), harness.speech.announcements)

        // Отбой не показывает плашку и не произносится.
        val allClear = clear(5L, regionCode = "RU-SPE", type = DangerType.DRONE, level = DangerLevel.WARNING)
        harness.effects.onEvents(listOf(allClear, normalAlert, mutedAlert, mutedTtsAlert, selectedAlert), now = 5_000L)
        runCurrent()
        assertEquals(2, harness.speech.announcements.size)
    }

    @Test
    fun battleAlertIsStillNotifiedWhenItsRegionIsNotInSelectedList() = runTest {
        // Д-3: выбранные регионы влияют на приоритет/TTS первого, но не отключают боевые оповещения.
        val harness = Harness(this, selectedRegionCode = "RU-MOW", ttsEnabled = true)
        val otherRegion = alert(1L, regionCode = "RU-SPE", type = DangerType.MISSILE, level = DangerLevel.ATTACK)
        harness.effects.onEvents(listOf(otherRegion), now = 1_000L)
        runCurrent()
        assertEquals("боевое событие другого региона всё равно оповещается", 1, harness.notifier.notificationCount)
        assertEquals(0, harness.notifier.specialNotificationCount)
        assertEquals(1, harness.speech.announcements.size)
        assertFalse("обычный регион не получает TTS-приоритет первого выбранного", harness.speech.announcements.single().second)
    }
}
