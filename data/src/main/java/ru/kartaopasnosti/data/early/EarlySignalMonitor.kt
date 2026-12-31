package ru.kartaopasnosti.data.early

import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import ru.kartaopasnosti.data.model.DangerEvent
import ru.kartaopasnosti.data.model.EarlySignal
import ru.kartaopasnosti.data.model.EarlySignalConfidence
import ru.kartaopasnosti.data.model.EarlySignalStats
import ru.kartaopasnosti.data.model.EarlySignalStatus
import ru.kartaopasnosti.data.model.EventKind

/** Наблюдаемое состояние раннего слоя (отдельно от боевого DangerMonitorState). */
data class EarlySignalState(
    val signals: List<EarlySignal> = emptyList(),
    val lastSuccessAt: Long? = null,
    val lastError: String? = null,
    val lastErrorAt: Long? = null,
    val revision: Long = 0L,
)

data class EarlyStatusChange(
    val id: String,
    val from: EarlySignalStatus,
    val to: EarlySignalStatus,
)

data class EarlyApplyResult(
    val added: List<EarlySignal> = emptyList(),
    val newlyActive: List<EarlySignal> = emptyList(),
    val changes: List<EarlyStatusChange> = emptyList(),
    val linked: List<EarlySignal> = emptyList(),
)

/**
 * Чистый монитор слоя 2 для APK: слияние опубликованного r_signals.json,
 * TTL отображения 15 минут, окно связки 3 часа, локальная связка с официальным
 * потоком, метрики 24/48 часов. Не трогает боевые события/очереди/звук.
 */
class EarlySignalMonitor(private val clock: () -> Long = System::currentTimeMillis) {
    private val _state = MutableStateFlow(EarlySignalState())
    val state: StateFlow<EarlySignalState> = _state.asStateFlow()

    private val seenIds = HashSet<String>()
    private var hasSnapshot = false
    private var revision = 0L

    @Synchronized
    fun reset() {
        seenIds.clear()
        hasSnapshot = false
        _state.value = EarlySignalState(revision = ++revision)
    }

    @Synchronized
    fun onFailure(message: String, at: Long) {
        _state.value = _state.value.copy(lastError = message, lastErrorAt = at)
    }

    /**
     * Применить очередной опубликованный r_signals.json.
     * Первый снимок после reset() — первичная инициализация: все id попадают в seen,
     * но [EarlyApplyResult.newlyActive] пуст (звук на первичной загрузке запрещён).
     */
    @Synchronized
    fun apply(signals: List<EarlySignal>, now: Long): EarlyApplyResult {
        val prevById = _state.value.signals.associateBy { it.id }
        // Сервер может прислать один и тот же id дважды (наблюдалось в snapshot_v2:
        // RU-KHER:drone:1798455831 ×2). LazyColumn требует уникальные ключи, поэтому
        // схлопываем дубли на входе монитора, а не маскируем ключом по индексу.
        val uniqueSignals = signals.groupBy { it.id }.values.map { sameId ->
            sameId.reduce { acc, next -> merge(acc, next) }
        }
        val merged = uniqueSignals.mapNotNull { incoming ->
            val prev = prevById[incoming.id]
            val chosen = if (prev != null) merge(prev, incoming) else incoming
            advance(chosen, now) ?: chosen
        }
        val changes = ArrayList<EarlyStatusChange>()
        merged.forEach { signal ->
            val prev = prevById[signal.id]
            if (prev != null && prev.status != signal.status) {
                changes += EarlyStatusChange(signal.id, prev.status, signal.status)
            }
        }
        val added = merged.filter { it.id !in prevById }
        val newlyActive = if (hasSnapshot) {
            merged.filter { it.status == EarlySignalStatus.ACTIVE && it.id !in seenIds }
        } else {
            emptyList()
        }
        seenIds.addAll(merged.map { it.id })
        hasSnapshot = true
        _state.value = EarlySignalState(
            signals = merged.sortedByDescending { it.firstAt },
            lastSuccessAt = now,
            lastError = null,
            lastErrorAt = null,
            revision = ++revision,
        )
        return EarlyApplyResult(added = added, newlyActive = newlyActive, changes = changes)
    }

    /** Тик часов: ранний сигнал живёт на карте до 120 минут, затем -> expired_unconfirmed. */
    @Synchronized
    fun tick(now: Long): List<EarlyStatusChange> {
        val current = _state.value.signals
        val changes = ArrayList<EarlyStatusChange>()
        val updated = current.map { signal ->
            val next = advance(signal, now)
            if (next != null) {
                changes += EarlyStatusChange(signal.id, signal.status, next.status)
                next
            } else {
                signal
            }
        }
        if (changes.isNotEmpty()) {
            _state.value = _state.value.copy(signals = updated, revision = ++revision)
        }
        return changes
    }

    /**
     * Локальная связка: официальный ALERT (тот же регион и тип) в окне
     * [first_at; link_until] переводит ранний сигнал в confirmed_official
     * и проставляет delay_minutes. Сигнал, уже погасший с экрана, данные не теряет.
     */
    @Synchronized
    fun reconcileOfficial(events: List<DangerEvent>, now: Long): List<EarlySignal> {
        val official = events.filter { it.kind == EventKind.ALERT }
        if (official.isEmpty()) return emptyList()
        val linked = ArrayList<EarlySignal>()
        val updated = _state.value.signals.map { signal ->
            if (signal.status == EarlySignalStatus.CONFIRMED_OFFICIAL) return@map signal
            val hit = official.asSequence()
                .filter { it.regionCode == signal.regionCode && it.dangerType.wireValue == signal.type.wireValue }
                .mapNotNull { event -> officialInstant(event, now)?.let { event to it } }
                .filter { (_, instant) -> instant in signal.firstAt..signal.linkUntil }
                .minByOrNull { it.second }
            if (hit == null) {
                signal
            } else {
                val instant = hit.second
                val delay = ((instant - signal.firstAt) / 6000L) / 10.0
                val confirmed = signal.copy(
                    status = EarlySignalStatus.CONFIRMED_OFFICIAL,
                    confirmedBy = signal.confirmedBy ?: "официальный снапшот",
                    confirmedAt = instant,
                    delayMinutes = delay,
                )
                linked += confirmed
                confirmed
            }
        }
        if (linked.isNotEmpty()) {
            _state.value = _state.value.copy(signals = updated, revision = ++revision)
        }
        return linked
    }

    fun statsFor(hours: Int, now: Long): EarlySignalStats {
        return ru.kartaopasnosti.data.model.earlySignalStats(_state.value.signals, hours, now)
    }

    private fun merge(prev: EarlySignal, next: EarlySignal): EarlySignal {
        if (next.status == EarlySignalStatus.CONFIRMED_OFFICIAL) return next
        if (prev.status == EarlySignalStatus.CONFIRMED_OFFICIAL) {
            return next.copy(
                status = prev.status,
                confirmedBy = prev.confirmedBy,
                confirmedAt = prev.confirmedAt,
                delayMinutes = prev.delayMinutes,
            )
        }
        if (rank(next.status) < rank(prev.status)) {
            return next.copy(
                status = prev.status,
                confirmedBy = prev.confirmedBy ?: next.confirmedBy,
                confirmedAt = prev.confirmedAt ?: next.confirmedAt,
                delayMinutes = prev.delayMinutes ?: next.delayMinutes,
                clearedAt = prev.clearedAt ?: next.clearedAt,
            )
        }
        return next
    }

    private fun advance(signal: EarlySignal, now: Long): EarlySignal? {
        var next = signal
        // Д-7: TTL карты — 120 минут (activated_at + EARLY_MAP_TTL_MS, не менее display_until).
        // Уведомления ленты по-прежнему имеют отдельный TTL 15 минут (notificationExpiresAt),
        // а окно связки 3 часа (linkUntil) не меняется.
        if ((next.status == EarlySignalStatus.ACTIVE || next.status == EarlySignalStatus.EXPIRED_DISPLAY) &&
            now >= next.mapExpiresAt
        ) {
            next = next.copy(status = EarlySignalStatus.EXPIRED_UNCONFIRMED)
        }
        return next.takeIf { it.status != signal.status }
    }

    private fun rank(status: EarlySignalStatus): Int = when (status) {
        EarlySignalStatus.ACTIVE -> 0
        EarlySignalStatus.EXPIRED_DISPLAY -> 1
        EarlySignalStatus.EXPIRED_UNCONFIRMED -> 2
        EarlySignalStatus.CLEARED_BY_SOURCE -> 3
        EarlySignalStatus.CONFIRMED_OFFICIAL -> 4
    }

    private fun officialInstant(event: DangerEvent, now: Long): Long? {
        val raw = event.activatedAt?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        try {
            return OffsetDateTime.parse(raw).toInstant().toEpochMilli()
        } catch (_: Exception) {
            // try next
        }
        try {
            return Instant.parse(raw).toEpochMilli()
        } catch (_: Exception) {
            // try HH:MM below
        }
        val match = Regex("""^(\d{1,2}):(\d{2})$""").matchEntire(raw) ?: return null
        val hour = match.groupValues[1].toIntOrNull() ?: return null
        val minute = match.groupValues[2].toIntOrNull() ?: return null
        if (hour !in 0..23 || minute !in 0..59) return null
        val offset = ZoneOffset.ofHours(3)
        val nowInstant = Instant.ofEpochMilli(now)
        val nowMoscow = nowInstant.atOffset(offset)
        var time = nowMoscow.toLocalDate().atTime(hour, minute).atOffset(offset)
        if (time.toInstant() > nowInstant) time = time.minusDays(1)
        return time.toInstant().toEpochMilli()
    }
}
