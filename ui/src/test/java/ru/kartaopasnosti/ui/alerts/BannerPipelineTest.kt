package ru.kartaopasnosti.ui.alerts

import java.time.ZoneId
import java.time.OffsetDateTime
import java.time.ZonedDateTime
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.kartaopasnosti.data.model.DangerEvent
import ru.kartaopasnosti.data.model.DangerLevel
import ru.kartaopasnosti.data.model.DangerType
import ru.kartaopasnosti.data.model.EventKind
import ru.kartaopasnosti.ui.logging.EventLog

@OptIn(ExperimentalCoroutinesApi::class)
class BannerPipelineTest {
    private class Log : EventLog {
        val lines = mutableListOf<String>()
        override fun log(tag: String, message: String) { lines += "$tag | $message" }
    }

    private class FakeSpeech : CompletionAwareSpeechAnnouncer {
        data class Call(val event: DangerEvent, val onFinished: (SpeechCompletion) -> Unit)
        val calls = mutableListOf<Call>()
        var stops = 0
        override fun announce(event: DangerEvent, isUsersRegion: Boolean, cityName: String?) {
            calls += Call(event) { }
        }
        override fun announceWithCompletion(
            event: DangerEvent,
            isUsersRegion: Boolean,
            cityName: String?,
            onFinished: (SpeechCompletion) -> Unit,
        ) { calls += Call(event, onFinished) }
        override fun stopSpeech() { stops++; calls.map { it.onFinished }.toList() }
        fun done(index: Int, success: Boolean = true) {
            calls[index].onFinished(SpeechCompletion(success, if (success) null else "error"))
        }
    }

    private class NoopNotifier : AlertNotifier {
        override fun notifyNewAlert() = Unit
        override fun notifySelectedRegionAlert() = Unit
        override fun release() = Unit
    }

    private fun event(
        id: Long,
        region: String,
        kind: EventKind = EventKind.ALERT,
        activatedAt: String = "10:0$id",
    ) = DangerEvent(
        id = id,
        occurredAt = id,
        regionCode = region,
        regionName = region,
        dangerType = DangerType.DRONE,
        level = DangerLevel.ATTACK,
        activatedAt = activatedAt,
        kind = kind,
    )

    @Test
    fun nextBannerWaitsForBothOnDoneAndTenSeconds() = runTest {
        val log = Log()
        val speech = FakeSpeech()
        val banner = ThreatBannerController(this, eventLog = log)
        val effects = AlertEffects(NoopNotifier(), BellBlinkController(this), banner, 0L, speechAnnouncer = speech, eventLog = log)
        effects.onEvents(listOf(event(1, "RU-MOW"), event(2, "RU-SPE")), now = 0L)
        runCurrent()
        assertEquals(1L, banner.event.value?.id)
        assertEquals("Следующая фраза не отправлена в TTS заранее", 1, speech.calls.size)

        advanceTimeBy(3_000L); runCurrent()
        speech.done(0); runCurrent()
        assertEquals("onDone раньше 10 с не переключает плашку", 1L, banner.event.value?.id)
        advanceTimeBy(6_999L); runCurrent()
        assertEquals(1L, banner.event.value?.id)
        advanceTimeBy(1L); runCurrent()
        assertEquals("После 10 с и onDone показана следующая", 2L, banner.event.value?.id)
        // Часть E: вторая плашка того же типа (DRONE) в коротком окне — без повторного произношения.
        assertEquals(1, speech.calls.size)
        advanceTimeBy(10_000L); runCurrent()
        assertNull(banner.event.value)
    }

    @Test
    fun watchdogAtTwentySecondsReleasesQueueWithTelemetry() = runTest {
        val log = Log()
        val speech = FakeSpeech()
        val banner = ThreatBannerController(this, eventLog = log)
        val effects = AlertEffects(NoopNotifier(), BellBlinkController(this), banner, 0L, speechAnnouncer = speech, eventLog = log)
        effects.onEvents(listOf(event(1, "RU-MOW"), event(2, "RU-SPE")), now = 0L)
        runCurrent()
        advanceTimeBy(10_000L); runCurrent()
        assertEquals("Без onDone плашка ещё ждёт", 1L, banner.event.value?.id)
        advanceTimeBy(10_000L); runCurrent()
        assertEquals(2L, banner.event.value?.id)
        // Часть E: пачка одного типа — одно произношение; вторая плашка без TTS.
        assertEquals(1, speech.calls.size)
        assertTrue(log.lines.contains("Banner | TTS watchdog: id=1"))
    }

    @Test
    fun allClearStopsSpeechClearsQueueAndIgnoresLateDone() = runTest {
        val log = Log()
        val speech = FakeSpeech()
        val banner = ThreatBannerController(this, eventLog = log)
        val effects = AlertEffects(NoopNotifier(), BellBlinkController(this), banner, 0L, speechAnnouncer = speech, eventLog = log)
        effects.onEvents(listOf(event(1, "RU-MOW"), event(2, "RU-SPE")), now = 0L)
        runCurrent()
        effects.onEvents(listOf(event(3, "RU-KHER", kind = EventKind.ALL_CLEAR)), now = 1_000L)
        runCurrent()
        assertNull(banner.event.value)
        assertEquals(1, speech.stops)
        assertEquals("Вторая фраза не отправлялась", 1, speech.calls.size)
        speech.done(0); runCurrent()
        assertNull("Поздний onDone старого поколения проигнорирован", banner.event.value)
    }

    @Test
    fun blinkGuardLogsOneStartAndExtendsTimerWithoutRestart() = runTest {
        val log = Log()
        val blink = BellBlinkController(this, eventLog = log)
        blink.onEvent(event(1, "RU-MOW"), now = 0L)
        blink.onEvent(event(2, "RU-MOW"), now = 1_000L)
        blink.onEvent(event(3, "RU-MOW"), now = 2_000L)
        runCurrent()
        assertEquals(1, log.lines.count { it == "Blink | мигание старт: region=RU-MOW" })
        advanceTimeBy(119_000L); runCurrent()
        assertTrue("Повторы продлевают таймер стопа", blink.blinking.value)
        advanceTimeBy(2_000L); runCurrent()
        assertEquals(false, blink.blinking.value)
    }

    @Test
    fun staleReplayAlertSkipsBannerAndSpeechButStartsBlink() = runTest {
        val log = Log()
        val speech = FakeSpeech()
        val bell = BellBlinkController(this, eventLog = log)
        val banner = ThreatBannerController(this, eventLog = log)
        val effects = AlertEffects(NoopNotifier(), bell, banner, 0L, speechAnnouncer = speech, eventLog = log)
        val now = ZonedDateTime.of(2026, 12, 23, 23, 0, 0, 0, ZoneId.systemDefault()).toInstant().toEpochMilli()
        effects.onEvents(
            listOf(
                event(1, "RU-MOW", activatedAt = "15:00"),
                event(2, "RU-SPE", activatedAt = "18:30"),
            ),
            now = now,
        )
        runCurrent()
        assertEquals("Старый ALERT не показан", 2L, banner.event.value?.id)
        assertEquals(1, speech.calls.size)
        assertEquals(2L, speech.calls.single().event.id)
        assertTrue(log.lines.contains("Banner | пропущено по свежести: 1 (id 1–1), activated_at=15:00, причина=TTL_EXCEEDED"))
        assertTrue(bell.blinking.value)
    }

    @Test
    fun moscowOffsetAlertIsFreshForNovosibirskDeviceAndShowsBanner() = runTest {
        val log = Log()
        val speech = FakeSpeech()
        val banner = ThreatBannerController(this, eventLog = log)
        val effects = AlertEffects(NoopNotifier(), BellBlinkController(this), banner, 0L, speechAnnouncer = speech, eventLog = log)
        val now = OffsetDateTime.parse("2026-12-24T23:11:00+07:00").toInstant().toEpochMilli()
        effects.onEvents(
            listOf(event(1, "RU-DNR", activatedAt = "2026-12-24T19:06:00+03:00")),
            now = now,
        )
        runCurrent()
        assertEquals("19:06 МСК = 16:06 UTC, в 16:11 UTC событию 5 минут — плашка показана", 1L, banner.event.value?.id)
        assertEquals(1, speech.calls.size)
        assertTrue(log.lines.none { it.contains("пропущено по свежести") })
    }

    @Test
    fun canonicalAlertOlderThanSixtyMinutesIsStillSilentlySkipped() = runTest {
        val log = Log()
        val speech = FakeSpeech()
        val banner = ThreatBannerController(this, eventLog = log)
        val effects = AlertEffects(NoopNotifier(), BellBlinkController(this), banner, 0L, speechAnnouncer = speech, eventLog = log)
        val now = OffsetDateTime.parse("2026-12-24T23:11:00+07:00").toInstant().toEpochMilli()
        effects.onEvents(
            listOf(event(1, "RU-DNR", activatedAt = "2026-12-24T17:55:00+03:00")),
            now = now,
        )
        runCurrent()
        assertNull("76 минут > порога 60 минут", banner.event.value)
        assertEquals(0, speech.calls.size)
        assertTrue(log.lines.contains("Banner | пропущено по свежести: 1 (id 1–1), activated_at=2026-12-24T17:55:00+03:00, причина=TTL_EXCEEDED"))
    }

    @Test
    fun yesterdayRejectedEventLogsFullActivatedAtAndReason() = runTest {
        val log = Log()
        val speech = FakeSpeech()
        val banner = ThreatBannerController(this, eventLog = log)
        val effects = AlertEffects(NoopNotifier(), BellBlinkController(this), banner, 0L, speechAnnouncer = speech, eventLog = log)
        val now = OffsetDateTime.parse("2026-12-25T14:27:00+07:00").toInstant().toEpochMilli()
        effects.onEvents(
            listOf(event(1, "RU-MOW", activatedAt = "2026-12-24T23:30:00+03:00")),
            now = now,
        )
        runCurrent()
        assertNull(banner.event.value)
        assertEquals(0, speech.calls.size)
        val line = log.lines.single { it.startsWith("Banner | пропущено по свежести") }
        assertTrue(line.contains("activated_at=2026-12-24T23:30:00+03:00"))
        assertTrue(line.contains("причина=TTL_EXCEEDED"))
        assertEquals(
            "Banner | пропущено по свежести: 1 (id 1–1), activated_at=2026-12-24T23:30:00+03:00, причина=TTL_EXCEEDED",
            line,
        )
    }

    @Test
    fun isoWithoutOffsetIsBackwardCompatibleMoscowWallClock() = runTest {
        val log = Log()
        val speech = FakeSpeech()
        val banner = ThreatBannerController(this, eventLog = log)
        val effects = AlertEffects(NoopNotifier(), BellBlinkController(this), banner, 0L, speechAnnouncer = speech, eventLog = log)
        val now = OffsetDateTime.parse("2026-12-24T23:11:00+07:00").toInstant().toEpochMilli()
        effects.onEvents(
            listOf(event(1, "RU-DNR", activatedAt = "2026-12-24T19:06:00")),
            now = now,
        )
        runCurrent()
        assertEquals("ISO без offset трактуется как UTC+3", 1L, banner.event.value?.id)
    }
}
