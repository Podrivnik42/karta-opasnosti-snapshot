package ru.kartaopasnosti.ui.alerts

import kotlin.random.Random
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.kartaopasnosti.data.model.DangerEvent
import ru.kartaopasnosti.data.model.DangerMonitorState
import ru.kartaopasnosti.data.model.DangerUpdate
import ru.kartaopasnosti.data.model.EventKind
import ru.kartaopasnosti.data.monitor.DangerMonitorReducer
import ru.kartaopasnosti.data.source.DemoDangerDataSource
import ru.kartaopasnosti.ui.logging.EventLog

@OptIn(ExperimentalCoroutinesApi::class)
class DemoEventPipelineTest {
    private class Log : EventLog {
        val lines = mutableListOf<String>()
        override fun log(tag: String, message: String) { lines += "$tag | $message" }
    }

    private class FakeSpeech(private val log: Log) : CompletionAwareSpeechAnnouncer {
        val calls = mutableListOf<Pair<DangerEvent, (SpeechCompletion) -> Unit>>()
        override fun announce(event: DangerEvent, isUsersRegion: Boolean, cityName: String?) = Unit
        override fun announceWithCompletion(
            event: DangerEvent,
            isUsersRegion: Boolean,
            cityName: String?,
            onFinished: (SpeechCompletion) -> Unit,
        ) {
            calls += event to onFinished
            log.log("Banner", "TTS начата: id=${event.id}, chars=${event.bannerText.length}")
        }
        fun complete(index: Int) {
            val event = calls[index].first
            log.log("Banner", "TTS завершена: id=${event.id}, actual=true")
            calls[index].second(SpeechCompletion(true, null))
        }
        override fun stopSpeech() = Unit
    }

    private class NoopNotifier : AlertNotifier {
        override fun notifyNewAlert() = Unit
        override fun notifySelectedRegionAlert() = Unit
        override fun release() = Unit
    }

    @Test
    fun freshDemoAlertWithRegionPlaceGoesThroughBannerAndTtsFullCycle() = runTest {
        val now = java.time.OffsetDateTime.parse("2026-12-25T14:16:00+07:00").toInstant().toEpochMilli()
        val source = DemoDangerDataSource(
            random = Random(7),
            clock = { now },
            firstDelayRangeMillis = 1L..1L,
            delayRangeMillis = 1L..1L,
        )
        val snapshot = source.observe().filterIsInstance<DangerUpdate.Snapshot>().first { update ->
            update.records.any { it.active }
        }
        val record = snapshot.records.first { it.active }
        assertEquals("Демо-событие несёт место региона, а не null", record.regionName, record.place)
        assertTrue("activated_at — полный ISO с датой и offset", record.activatedAt!!.matches(Regex("""\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(?:\.\d+)?[+-]\d{2}:\d{2}""")))
        assertEquals(now, java.time.OffsetDateTime.parse(record.activatedAt).toInstant().toEpochMilli())

        val reduced = DangerMonitorReducer.reduce(DangerMonitorState(), snapshot)
        val event = reduced.events.single { it.kind == EventKind.ALERT }
        assertEquals(record.regionName, event.place)
        assertFalse("Свежее демо-событие не отбраковывается по свежести", isReplayStale(event, now))
        assertNull(replayStaleReason(event, now))

        val log = Log()
        val speech = FakeSpeech(log)
        val banner = ThreatBannerController(this, eventLog = log)
        val effects = AlertEffects(NoopNotifier(), BellBlinkController(this), banner, 0L, speechAnnouncer = speech, eventLog = log)
        effects.onEvents(listOf(event), now = now)
        runCurrent()
        assertEquals("Плашка показана", event.id, banner.event.value?.id)
        assertEquals("TTS получила ровно одну фразу", 1, speech.calls.size)
        assertEquals(event.id, speech.calls.single().first.id)
        assertTrue(log.lines.any { it.startsWith("Banner | очередь push: id=${event.id}") })
        assertTrue(log.lines.any { it.startsWith("Banner | плашка показана: id=${event.id}") })
        assertTrue(log.lines.any { it.startsWith("Banner | TTS начата: id=${event.id}") })
        assertTrue("Свежее демо не должно давать строку отбраковки", log.lines.none { it.contains("пропущено по свежести") })

        advanceTimeBy(1_000L); runCurrent()
        speech.complete(0); runCurrent()
        advanceTimeBy(8_999L); runCurrent()
        assertEquals("До плановых 10 секунд плашка ещё видна", event.id, banner.event.value?.id)
        advanceTimeBy(1L); runCurrent()
        assertNull("После TTS onDone и 10 секунд плашка скрыта", banner.event.value)
        assertTrue(log.lines.any { it.startsWith("Banner | TTS завершена: id=${event.id}") })
        assertTrue(log.lines.any { it.startsWith("Banner | плашка скрыта: id=${event.id}") })
    }
}
