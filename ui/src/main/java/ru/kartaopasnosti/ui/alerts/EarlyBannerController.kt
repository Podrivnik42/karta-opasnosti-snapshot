package ru.kartaopasnosti.ui.alerts

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import ru.kartaopasnosti.data.model.EarlySignal
import ru.kartaopasnosti.ui.logging.EventLog
import ru.kartaopasnosti.ui.logging.NoOpEventLog

/**
 * Отдельный FIFO ранних on-screen плашек.
 *
 * Показ каждой плашки — чистый таймер planned=10 с, без участия времени поста.
 * Боевой ThreatBannerController не используется и не меняется.
 * При появлении боевой плашки ранняя скрывается с reason=battle_priority
 * и возобновляется после неё; ранние события не могут подменить боевой Banner.
 */
class EarlyBannerController(
    private val scope: CoroutineScope,
    private val durationMillis: Long = PipelineConstants.BANNER_PLANNED_MILLIS,
    private val eventLog: EventLog = NoOpEventLog,
) {
    private val _event = MutableStateFlow<EarlySignal?>(null)
    val event: StateFlow<EarlySignal?> = _event.asStateFlow()

    private val lock = Any()
    private val queue = ArrayDeque<EarlySignal>()
    private val handledIds = HashSet<String>()
    private var hideJob: Job? = null
    private var paused: EarlySignal? = null
    private var battleActive = false

    internal val pendingCountForTest: Int get() = synchronized(lock) { queue.size }
    internal val totalCountForTest: Int get() = synchronized(lock) {
        queue.size + (if (_event.value != null) 1 else 0) + (if (paused != null) 1 else 0)
    }

    init {
        require(durationMillis > 0L) { "Длительность показа ранней плашки должна быть положительной" }
    }

    /** Новые активные ранние сигналы (newlyActive после reset-снимка). */
    fun onNewSignals(signals: List<EarlySignal>) {
        synchronized(lock) {
            signals.forEach { signal ->
                if (!handledIds.add(signal.id)) return@forEach
                queue.addLast(signal)
                eventLog.log(TAG, "banner_queue_push id=${signal.id} depth=${queue.size}")
            }
            while (queue.size + (if (_event.value != null) 1 else 0) > MAX_BANNERS) {
                val dropped = queue.removeFirstOrNull() ?: break
                eventLog.log(TAG, "banner_queue_dropped id=${dropped.id} reason=overflow")
            }
            if (!battleActive && _event.value == null) showNextLocked("queue")
        }
    }

    /**
     * Боевой баннер имеет приоритет: текущая ранняя снимается с reason=battle_priority.
     * После скрытия боевого та же ранняя (или следующая из очереди) продолжает показ.
     */
    fun onBattleBannerVisible(visible: Boolean) {
        synchronized(lock) {
            if (battleActive == visible) return
            battleActive = visible
            if (visible) {
                hideJob?.cancel()
                hideJob = null
                val current = _event.value
                if (current != null) {
                    _event.value = null
                    paused = current
                    eventLog.log(TAG, "banner_hide id=${current.id} reason=battle_priority")
                }
            } else {
                val resumed = paused
                paused = null
                if (resumed != null) {
                    publishAndScheduleLocked(resumed, "battle_resumed")
                } else if (_event.value == null) {
                    showNextLocked("battle_resumed")
                }
            }
        }
    }

    /** Сброс при смене источника/выключении раннего слоя. */
    fun reset(reason: String = "reset") {
        synchronized(lock) {
            hideJob?.cancel()
            hideJob = null
            _event.value?.let { eventLog.log(TAG, "banner_hide id=${it.id} reason=$reason") }
            val dropped = queue.size
            _event.value = null
            paused = null
            queue.clear()
            handledIds.clear()
            if (dropped > 0) eventLog.log(TAG, "banner_queue_cleared count=$dropped reason=$reason")
        }
    }

    private fun showNextLocked(reason: String) {
        val next = queue.removeFirstOrNull() ?: return
        val previous = _event.value?.id
        publishAndScheduleLocked(next, reason, previous)
    }

    private fun publishAndScheduleLocked(
        signal: EarlySignal,
        reason: String,
        previousId: String? = null,
    ) {
        hideJob?.cancel()
        hideJob = null
        _event.value = signal
        eventLog.log(TAG, "banner_show id=${signal.id} planned=$durationMillis reason=$reason")
        if (previousId != null) {
            eventLog.log(TAG, "banner_change from=$previousId to=${signal.id} reason=$reason")
        }
        hideJob = scope.launch {
            delay(durationMillis)
            synchronized(lock) { finishLocked(signal.id) }
        }
    }

    private fun finishLocked(id: String) {
        if (_event.value?.id != id) return
        hideJob = null
        _event.value = null
        eventLog.log(TAG, "banner_hide id=$id reason=planned")
        if (battleActive) return
        val next = queue.removeFirstOrNull()
        if (next != null) {
            publishAndScheduleLocked(next, "planned", previousId = id)
        }
    }

    companion object {
        const val DEFAULT_DURATION_MILLIS = PipelineConstants.BANNER_PLANNED_MILLIS
        const val MAX_BANNERS = 5
        private const val TAG = "R-SIGNAL"
    }
}
