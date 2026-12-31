package ru.kartaopasnosti.ui.alerts

import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.kartaopasnosti.data.model.DangerMonitorState
import ru.kartaopasnosti.data.model.DangerUpdate
import ru.kartaopasnosti.data.monitor.DangerMonitorReducer
import ru.kartaopasnosti.data.source.DangerFeedParser
import ru.kartaopasnosti.ui.components.alertBannerTitle
import ru.kartaopasnosti.ui.map.CityHotPointsCodec

/**
 * Вариант (а) задачи 2: новая городская и областная записи проходят весь путь
 * парсер → reducer → AlertEffects → ThreatBannerController с боевым резолвером
 * канонического города. Тест должен воспроизводить показ, а не только ALERT.
 */
class BannerChainTest {
    private class NoopNotifier : AlertNotifier {
        var count = 0
        override fun notifyNewAlert() { count++ }
        override fun notifySelectedRegionAlert() { count++ }
        override fun release() = Unit
    }

    private class RecordingAnnouncer : EventSpeechAnnouncer {
        val spoken = mutableListOf<Pair<String?, String>>()
        override fun announce(event: ru.kartaopasnosti.data.model.DangerEvent, isUsersRegion: Boolean, cityName: String?) {
            spoken += cityName to DangerSpeech.utterance(event, isUsersRegion, cityName).text
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun newCityAndOblastRecordsReachVisibleBannerWithCanonicalCity() = runTest {
        val records = DangerFeedParser.parse(
            """
            [
              {"region_code":"RU-MOW","danger_type":"drone","level":"warning","status":"active","updated_at":"2026-12-23T16:10:00Z","activated_at":"16:10"},
              {"region_code":"RU-KHER","danger_type":"drone","level":"attack","status":"active","updated_at":"2026-12-23T16:10:00Z","activated_at":"16:10","place":"Лазурное"}
            ]
            """.trimIndent(),
        )
        val state = DangerMonitorReducer.reduce(
            DangerMonitorState(),
            DangerUpdate.Snapshot(records, receivedAt = 1_000L),
        )
        val alertEvents = state.events.filter { it.kind == ru.kartaopasnosti.data.model.EventKind.ALERT }
        assertEquals("Обе новые записи создали ALERT", 2, alertEvents.size)

        val cityDirectory = CityHotPointsCodec.decode(
            listOf(File("../app/src/main/assets/cities-hot-points.json"), File("app/src/main/assets/cities-hot-points.json"))
                .first { it.exists() }.readText(Charsets.UTF_8),
        )
        val notifier = NoopNotifier()
        val bell = BellBlinkController(this)
        val banner = ThreatBannerController(this)
        val speech = RecordingAnnouncer()
        val effects = AlertEffects(
            notifier = notifier,
            bellBlinkController = bell,
            threatBannerController = banner,
            initialLastEventId = 0L,
            speechAnnouncer = speech,
            cityNameForEvent = { event ->
                val place = event.place
                if (place.isNullOrBlank()) null else cityDirectory.find(place)?.name ?: place
            },
        )
        effects.onEvents(state.events, now = 0L)
        runCurrent()

        assertEquals("Обе новые тревоги получили звук (бипы), дублей нет", 2, notifier.count)
        assertTrue("Колокольчик мигает", bell.blinking.value)
        assertEquals("FIFO: первым выставлен первый ALERT пачки", alertEvents.minBy { it.id }, banner.event.value)
        advanceTimeBy(ThreatBannerController.DEFAULT_DURATION_MILLIS)
        runCurrent()
        assertEquals("FIFO: после первой плашки выставлен городской ALERT", alertEvents.maxBy { it.id }, banner.event.value)
        assertEquals("Лазурное — Херсонская область: Угроза атаки БПЛА", alertBannerTitle(banner.event.value!!, "Лазурное"))
        // Часть E: пачка событий одного типа (DRONE) за короткое окно — ОДНО произношение.
        assertEquals("TTS-дедуп пачки одного типа", 1, speech.spoken.size)
        assertEquals(null, speech.spoken[0].first)
        assertEquals("Москва. Объявлена беспилотная опасность", speech.spoken[0].second)
    }
}
