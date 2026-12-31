package ru.kartaopasnosti.ui.alerts

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import ru.kartaopasnosti.data.model.DangerEvent
import ru.kartaopasnosti.data.model.DangerKey
import ru.kartaopasnosti.data.model.EventKind
import ru.kartaopasnosti.ui.logging.EventLog
import ru.kartaopasnosti.ui.logging.NoOpEventLog
import ru.kartaopasnosti.ui.statistics.StatisticsSession

/**
 * Управляет миганием иконки колокольчика у заголовка ленты.
 *
 * Новое событие ALERT запускает мигание для пары регион + тип на [durationMillis]
 * (по умолчанию 2 минуты). Повторное объявление той же пары перезапускает её таймер.
 * Событие ALL_CLEAR (отбой или снятие записи) сразу убирает пару из мигающих.
 * Когда не осталось ни одной активной пары, мигание прекращается само, без звука.
 */
class BellBlinkController(
    private val scope: CoroutineScope,
    private val durationMillis: Long = DEFAULT_DURATION_MILLIS,
    private val eventLog: EventLog = NoOpEventLog,
) {
    private val jobs = mutableMapOf<DangerKey, Job>()
    private val deadlines = mutableMapOf<DangerKey, Long>()
    private val _blinking = MutableStateFlow(false)

    /** true, пока хотя бы одна пара ожидает конца двухминутного мигания и не отменена. */
    val blinking: StateFlow<Boolean> = _blinking.asStateFlow()

    init {
        require(durationMillis > 0L) { "Длительность мигания колокольчика должна быть положительной" }
    }

    fun onEvent(event: DangerEvent, now: Long) {
        when (event.kind) {
            EventKind.ALERT -> startOrRestart(event.key, now)
            EventKind.ALL_CLEAR -> stop(event.key)
        }
    }

    private fun startOrRestart(key: DangerKey, now: Long) {
        val alreadyActive = jobs.containsKey(key)
        jobs.remove(key)?.cancel()
        val deadline = now + durationMillis
        deadlines[key] = deadline
        if (!alreadyActive) {
            _blinking.value = true
            eventLog.log(TAG, "мигание старт: region=${key.regionCode}")
        }
        jobs[key] = scope.launch {
            delay(durationMillis)
            // Старый таймер не должен погасить мигание, перезапущенное более новым событием.
            if (deadlines[key] == deadline) {
                deadlines.remove(key)
                jobs.remove(key)
                _blinking.value = deadlines.isNotEmpty()
                eventLog.log(TAG, "мигание стоп: region=${key.regionCode}")
            }
        }
    }

    private fun stop(key: DangerKey) {
        val timer = jobs.remove(key)
        deadlines.remove(key)
        _blinking.value = deadlines.isNotEmpty()
        if (timer != null) {
            timer.cancel()
            eventLog.log(TAG, "мигание стоп: region=${key.regionCode}")
        }
    }

    companion object {
        const val DEFAULT_DURATION_MILLIS = 120_000L
        private const val TAG = "Blink"
    }
}

/**
 * Преобразует новые записи журнала в побочные эффекты ровно один раз.
 *
 * При старте приложения [initialLastEventId] равен id последней сохранённой записи,
 * поэтому загруженная история не вызывает звук повторно. Для каждого нового ALERT
 * при включённом звуке проигрывается обычный сигнал либо особый пятисекундный сигнал
 * для выбранного «Моего региона», запускается/перезапускается мигание
 * колокольчика и ставится в FIFO-очередь верхняя плашка события;
 * дополнительно при включённой озвучке произносится каноническая TTS-фраза;
 * ALL_CLEAR только останавливает мигание соответствующей пары и звук не запускает.
 */
class AlertEffects(
    private val notifier: AlertNotifier,
    private val bellBlinkController: BellBlinkController,
    private val threatBannerController: ThreatBannerController,
    initialLastEventId: Long,
    private val isSoundEnabled: () -> Boolean = { true },
    private val isSelectedRegion: (String) -> Boolean = { false },
    private val speechAnnouncer: EventSpeechAnnouncer = EventSpeechAnnouncer { _, _, _ -> },
    private val isTtsEnabled: () -> Boolean = { true },
    private val cityNameForEvent: (DangerEvent) -> String? = { null },
    private val eventLog: EventLog = NoOpEventLog,
    private val onEventRecorded: (DangerEvent, Long, Boolean) -> Unit = { _, _, _ -> },
    /** Номер выбранной трассы, если событие попадает на неё; иначе null. */
    private val routeRefForEvent: (DangerEvent) -> String? = { null },
    /** Д-15: имя НП из привязки трассы (ближайший к событию). */
    private val routeCityForEvent: (DangerEvent) -> String? = { null },
    /** Часть E: пачка событий одного типа за короткое окно — ОДНО произношение. */
    private val speechDedupWindowMs: Long = 5_000L,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private var lastProcessedEventId: Long = initialLastEventId
    private val suppressedSpeechIds = mutableSetOf<Long>()
    private val lastSpokenTypeAt = mutableMapOf<ru.kartaopasnosti.data.model.DangerType, Long>()

    init {
        val completion = speechAnnouncer as? CompletionAwareSpeechAnnouncer
        if (completion != null) {
            threatBannerController.onBannerShown = { event -> onBannerShown(event, completion) }
            threatBannerController.onAllClear = { completion.stopSpeech() }
        }
    }

    internal val lastProcessedIdForTest: Long get() = lastProcessedEventId

    fun onEvents(events: List<DangerEvent>, now: Long, activeKeys: Set<DangerKey> = emptySet()) {
        eventLog.log(TAG, "onEvents: размер пачки=${events.size}")
        val freshEvents = events.filter { it.id > lastProcessedEventId }.sortedBy { it.id }
        val skippedIds = events.map { it.id }.filter { it <= lastProcessedEventId }
        if (skippedIds.isNotEmpty()) {
            eventLog.log(
                TAG,
                "пропущено ${skippedIds.size} (id ${skippedIds.minOrNull()}–${skippedIds.maxOrNull()}), " +
                    "fresh=${freshEvents.size}",
            )
        }
        val staleEvents = freshEvents.filter { it.kind == EventKind.ALERT && isReplayStale(it, now) }
        val staleIds = staleEvents.map { it.id }
        if (staleIds.isNotEmpty()) {
            val activated = staleEvents.joinToString(",") { it.activatedAt ?: "null" }
            val reasons = staleEvents.map { replayStaleReason(it, now) ?: "UNKNOWN" }.distinct().joinToString(",")
            eventLog.log(
                "Banner",
                "пропущено по свежести: ${staleIds.size} " +
                    "(id ${staleIds.minOrNull()}–${staleIds.maxOrNull()}), " +
                    "activated_at=$activated, причина=$reasons",
            )
        }
        // Часть E: дедуп TTS — в пачке оставляем произношение только для первого события каждого типа.
        val speechTypesInBatch = mutableSetOf<ru.kartaopasnosti.data.model.DangerType>()
        for (event in freshEvents) {
            if (event.kind == EventKind.ALERT && !isReplayStale(event, now)) {
                if (!speechTypesInBatch.add(event.dangerType)) suppressedSpeechIds.add(event.id)
            }
        }
        freshEvents.forEach { event ->
            if (event.id <= lastProcessedEventId) return@forEach
            eventLog.log(
                TAG,
                "событие id=${event.id} kind=${event.kind} place=${event.place ?: "null"} " +
                    "activated_at=${event.activatedAt ?: "null"}",
            )
            val stale = isReplayStale(event, now)
            onEventRecorded(event, now, stale)
            StatisticsSession.onAccepted()
            try {
                process(event, now, activeKeys)
                StatisticsSession.onProcessed()
                eventLog.log(TAG, "решение id=${event.id}: обработано")
            } catch (error: Exception) {
                eventLog.log(TAG, "решение id=${event.id}: исключение\n${error.stackTraceToString()}")
            } finally {
                // Сдвиг после каждой попытки: битое событие не зациклит обработку,
                // а последующие события пачки всё равно будут обработаны.
                lastProcessedEventId = maxOf(lastProcessedEventId, event.id)
            }
        }
    }

    private fun process(event: DangerEvent, now: Long, activeKeys: Set<DangerKey>) {
        bellBlinkController.onEvent(event, now)
        if (event.kind == EventKind.ALERT && isReplayStale(event, now)) return
        // Очередь плашек получает и ALL_CLEAR (глобальная очистка текущей и ожидающих).
        threatBannerController.onEvent(event, activeKeys)
        if (speechAnnouncer is CompletionAwareSpeechAnnouncer) return
        if (event.kind == EventKind.ALERT) {
            if (isSoundEnabled()) {
                val isUsersRegion = isSelectedRegion(event.regionCode)
                val routeRef = routeRefForEvent(event)
                if (routeRef != null) {
                    notifier.notifyRouteAlert()
                } else if (isUsersRegion) {
                    notifier.notifySelectedRegionAlert()
                } else {
                    notifier.notifyNewAlert()
                }
                // Озвучка подчиняется mute (внешний if) и отдельному тогглу TTS.
                // При недоступном движке announcer молчит, а обычный сигнал уже проигран.
                if (isTtsEnabled() && shouldSpeak(event, now)) {
                    if (routeRef != null) {
                        speechAnnouncer.announceRouteThreat(
                            event, routeRef, event.regionName, routeCityForEvent(event),
                        )
                    } else {
                        speechAnnouncer.announce(event, isUsersRegion, cityNameForEvent(event))
                    }
                }
            }
        }
    }

    private fun onBannerShown(
        event: DangerEvent,
        completion: CompletionAwareSpeechAnnouncer,
    ): Boolean {
        if (!isSoundEnabled()) return false
        val isUsersRegion = isSelectedRegion(event.regionCode)
        val routeRef = routeRefForEvent(event)
        if (routeRef != null) notifier.notifyRouteAlert()
        else if (isUsersRegion) notifier.notifySelectedRegionAlert() else notifier.notifyNewAlert()
        if (!isTtsEnabled()) return false
        if (!shouldSpeak(event, clock())) return false
        if (routeRef != null) {
            completion.announceRouteThreatWithCompletion(
                event = event,
                routeRef = routeRef,
                regionName = event.regionName,
                cityName = routeCityForEvent(event),
            ) { threatBannerController.onSpeechFinished(event.id) }
        } else {
            completion.announceWithCompletion(
                event = event,
                isUsersRegion = isUsersRegion,
                cityName = cityNameForEvent(event),
            ) { threatBannerController.onSpeechFinished(event.id) }
        }
        return true
    }

    /** Дедуп произношения: одно событие каждого типа на пачку/окно; подавленные id поглощаются. */
    private fun shouldSpeak(event: DangerEvent, now: Long): Boolean {
        if (suppressedSpeechIds.remove(event.id)) return false
        val last = lastSpokenTypeAt[event.dangerType]
        if (last != null && now - last < speechDedupWindowMs) return false
        lastSpokenTypeAt[event.dangerType] = now
        return true
    }

    private companion object {
        const val TAG = "AlertEffects"
    }
}
