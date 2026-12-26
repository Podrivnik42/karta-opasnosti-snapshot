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

/**
 * Единый конвейер v0.9.9: FIFO плашек, TTS только для показанной плашки.
 * Один активный элемент; следующая плашка показывается после onDone текущей
 * и не раньше planned=10 с. Watchdog 20 с освобождает зависший TTS.
 */
class ThreatBannerController(
    private val scope: CoroutineScope,
    private val durationMillis: Long = PipelineConstants.BANNER_PLANNED_MILLIS,
    private val eventLog: EventLog = NoOpEventLog,
) {
    private val _event = MutableStateFlow<DangerEvent?>(null)
    val event: StateFlow<DangerEvent?> = _event.asStateFlow()

    /** Возвращает true, если TTS принял фразу и пришлёт onDone/onError/watchdog. */
    var onBannerShown: (DangerEvent) -> Boolean = { false }
    var onAllClear: () -> Unit = {}

    private val lock = Any()
    private val queue = ArrayDeque<DangerEvent>()
    private val handledActiveKeys = mutableSetOf<DangerKey>()
    private var hideJob: Job? = null
    private var watchdogJob: Job? = null
    private var minimumElapsed = false
    private var speechAwaiting = false
    private var speechTerminal = true

    internal val pendingCountForTest: Int get() = synchronized(lock) { queue.size }
    internal val totalCountForTest: Int get() = synchronized(lock) {
        queue.size + if (_event.value != null) 1 else 0
    }

    init {
        require(durationMillis > 0L) { "Длительность показа плашки должна быть положительной" }
    }

    fun onEvent(event: DangerEvent, activeKeys: Set<DangerKey> = emptySet()) {
        synchronized(lock) {
            when (event.kind) {
                EventKind.ALERT -> enqueueAlertLocked(event, activeKeys)
                EventKind.ALL_CLEAR -> clearAllLocked(event)
            }
        }
    }

    private fun enqueueAlertLocked(event: DangerEvent, activeKeys: Set<DangerKey>) {
        val key = event.key
        if (key in activeKeys && key in handledActiveKeys) {
            eventLog.log(TAG, "очередь дедуп: id=${event.id}")
            return
        }
        handledActiveKeys += key
        queue.addLast(event)
        eventLog.log(TAG, "очередь push: id=${event.id}, глубина=${queue.size}")
        if (_event.value == null) {
            showNextLocked()
            return
        }
        // Текущая плашка с озвучкой не прерывается: вытесняется старейшая ожидающая.
        while (queue.size > MAX_BANNERS - 1) {
            val dropped = queue.removeFirstOrNull() ?: break
            eventLog.log(TAG, "очередь вытеснена: id=${dropped.id}")
        }
    }

    private fun showNextLocked(replacedId: Long? = null) {
        val next = queue.removeFirstOrNull() ?: return
        hideJob?.cancel()
        watchdogJob?.cancel()
        watchdogJob = null
        minimumElapsed = false
        speechTerminal = false
        speechAwaiting = false
        if (replacedId != null) eventLog.log(TAG, "плашка сменена: id=${next.id}")
        _event.value = next
        eventLog.log(
            TAG,
            "плашка показана: id=${next.id}, kind=${next.kind}, region=${next.regionCode}, " +
                "place=${next.place ?: "нет"}, planned=$durationMillis",
        )
        // Callback может синхронно завершить TTS (mute/unavailable) — поля уже готовы.
        val awaits = onBannerShown(next)
        speechAwaiting = awaits && !speechTerminal
        hideJob = scope.launch {
            delay(durationMillis)
            synchronized(lock) { onMinimumElapsedLocked(next.id) }
        }
        if (speechAwaiting) {
            watchdogJob = scope.launch {
                delay(PipelineConstants.TTS_WATCHDOG_MILLIS)
                synchronized(lock) { onWatchdogLocked(next.id) }
            }
        }
    }

    private fun onMinimumElapsedLocked(id: Long) {
        if (_event.value?.id != id) return
        minimumElapsed = true
        hideJob = null
        if (speechTerminal || !speechAwaiting) finishCurrentLocked(id)
    }

    /** Вызывается AlertEffects по onDone/onError; поздний id игнорируется. */
    fun onSpeechFinished(eventId: Long) {
        synchronized(lock) {
            if (_event.value?.id != eventId || speechTerminal) return
            speechTerminal = true
            speechAwaiting = false
            watchdogJob?.cancel()
            watchdogJob = null
            if (minimumElapsed) finishCurrentLocked(eventId)
        }
    }

    private fun onWatchdogLocked(id: Long) {
        if (_event.value?.id != id || !speechAwaiting) return
        eventLog.log(TAG, "TTS watchdog: id=$id")
        speechAwaiting = false
        speechTerminal = true
        watchdogJob = null
        if (minimumElapsed) finishCurrentLocked(id)
    }

    private fun finishCurrentLocked(id: Long) {
        if (_event.value?.id != id) return
        hideJob?.cancel()
        hideJob = null
        watchdogJob?.cancel()
        watchdogJob = null
        _event.value = null
        eventLog.log(TAG, "плашка скрыта: id=$id")
        showNextLocked(replacedId = id)
    }

    private fun clearAllLocked(clearEvent: DangerEvent) {
        handledActiveKeys -= clearEvent.key
        hideJob?.cancel()
        hideJob = null
        watchdogJob?.cancel()
        watchdogJob = null
        val current = _event.value
        val waiting = queue.size
        _event.value = null
        queue.clear()
        speechAwaiting = false
        speechTerminal = true
        onAllClear()
        if (current != null) eventLog.log(TAG, "плашка скрыта: id=${current.id}")
        eventLog.log(TAG, "ALL_CLEAR: очередь очищена, ожидающих было=$waiting")
    }

    companion object {
        const val DEFAULT_DURATION_MILLIS = PipelineConstants.BANNER_PLANNED_MILLIS
        const val MAX_BANNERS = 5
        private const val TAG = "Banner"
    }
}
