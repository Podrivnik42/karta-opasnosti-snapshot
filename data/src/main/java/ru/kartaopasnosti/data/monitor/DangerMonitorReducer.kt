package ru.kartaopasnosti.data.monitor

import ru.kartaopasnosti.data.model.ActiveDanger
import ru.kartaopasnosti.data.model.ConnectionStatus
import ru.kartaopasnosti.data.model.DangerEvent
import ru.kartaopasnosti.data.model.DangerKey
import ru.kartaopasnosti.data.model.DangerMonitorState
import ru.kartaopasnosti.data.model.DangerRecord
import ru.kartaopasnosti.data.model.DangerUpdate
import ru.kartaopasnosti.data.model.EventKind

/**
 * Чистое преобразование обновлений источника в состояние экрана по событийной модели v0.7.
 *
 * Два ключа:
 * - логический ключ тревоги [DangerKey] = region_code + danger_type + place
 *   (используется отбой-логикой и BellBlinkController);
 * - ключ активной записи = логический ключ + activated_at. По нему активные записи
 *   разных источников с разными activated_at НЕ сворачиваются в одну.
 *
 * ALERT создаётся для каждой пары (логический ключ + activated_at), отсутствовавшей
 * в старом активном наборе. Смена activated_at не создаёт ALL_CLEAR. ALL_CLEAR
 * создаётся один раз по логическому ключу, только если в новом снапшоте по нему
 * не осталось ни одной активной записи.
 *
 * Если activated_at отсутствует (null) у обоих снимков, повтор не создаётся:
 * старые снапшоты дают событие только при первом появлении пары.
 * Запись status=cancel или исчезновение пары из полного снимка создаёт отдельное
 * событие ALL_CLEAR. История только накапливается (до [MAX_EVENTS] записей)
 * и не очищается при отбое или смене источника; явная очистка — ClearHistory.
 */
object DangerMonitorReducer {
    /** Д-6: 1000 лёгких записей (текст+мета) — кольцевой буфер, старые вытесняются. */
    const val MAX_EVENTS = 1000

    /** Ключ активной записи: логический ключ + activated_at (без учёта пустых значений). */
    private data class ActiveRecordKey(
        val logical: DangerKey,
        val activatedAt: String?,
    )

    private fun DangerRecord.activeRecordKey(): ActiveRecordKey =
        ActiveRecordKey(key, activatedAt?.trim()?.takeIf { it.isNotEmpty() })

    private fun ActiveDanger.activeRecordKey(): ActiveRecordKey =
        ActiveRecordKey(key, activatedAt?.trim()?.takeIf { it.isNotEmpty() })

    fun reduce(state: DangerMonitorState, update: DangerUpdate): DangerMonitorState =
        when (update) {
            // История ленты и счётчик id переживают смену источника и перезапуск данных.
            DangerUpdate.Reset -> state.copy(
                active = emptyList(),
                connection = ConnectionStatus.CONNECTING,
                errorMessage = null,
                lastSuccessAt = null,
            )

            DangerUpdate.Connecting -> state.copy(
                connection = ConnectionStatus.CONNECTING,
                errorMessage = null,
            )

            is DangerUpdate.Failure -> state.copy(
                connection = ConnectionStatus.ERROR,
                errorMessage = update.message,
            )

            // Д-6: очищаем только историю ленты; активные угрозы, источник и id сохраняются.
            DangerUpdate.ClearHistory -> state.copy(events = emptyList())

            is DangerUpdate.Snapshot -> applySnapshot(state, update.records, update.receivedAt)
        }

    private fun applySnapshot(
        state: DangerMonitorState,
        records: List<DangerRecord>,
        now: Long,
    ): DangerMonitorState {
        // Активной считается запись со status=active. Map ведётся по полному ключу
        // записи, поэтому Лазурное с 10:00 и 10:05 — две разные активные записи.
        val newActive: Map<ActiveRecordKey, DangerRecord> = buildMap {
            records.forEach { record ->
                if (record.active) putIfAbsent(record.activeRecordKey(), record)
            }
        }
        val oldByRecordKey = state.active.associateBy { it.activeRecordKey() }
        val newLogicalKeys = newActive.values.map { it.key }.toSet()

        // ALL_CLEAR — только если по логическому ключу не осталось НИ ОДНОЙ активной
        // записи. Замена/добавление activated_at при активной тревоге отбоем не является.
        val clearedByLogicalKey = LinkedHashMap<DangerKey, ActiveDanger>()
        state.active.forEach { old ->
            if (old.key !in newLogicalKeys && old.key !in clearedByLogicalKey) {
                clearedByLogicalKey[old.key] = old
            }
        }
        val cleared = clearedByLogicalKey.values.toList()

        // ALERT — для каждой новой пары (логический ключ + activated_at).
        val triggered = newActive.values.filter { fresh ->
            fresh.activeRecordKey() !in oldByRecordKey
        }

        var nextId = state.nextEventId
        val freshEvents = ArrayList<DangerEvent>(cleared.size + triggered.size)

        // Сначала отбои, затем новые объявления и повторы с изменившимся activated_at.
        cleared.forEach { old ->
            freshEvents += DangerEvent(
                id = nextId++,
                occurredAt = now,
                regionCode = old.regionCode,
                regionName = old.regionName,
                dangerType = old.dangerType,
                level = old.level,
                activatedAt = old.activatedAt,
                kind = EventKind.ALL_CLEAR,
                place = old.place,
                corroboration = null,
            )
        }
        // v0.9: не добавляем в историю повтор уже записанного объявления.
        // Ключ: region_code + danger_type + activated_at (или дата опроса) + place.
        val knownAlertKeys = state.events
            .asSequence()
            .filter { it.kind == EventKind.ALERT }
            .map { it.dedupKey }
            .toMutableSet()
        triggered.forEach { record ->
            val candidate = DangerEvent(
                id = nextId,
                occurredAt = now,
                regionCode = record.regionCode,
                regionName = record.regionName,
                dangerType = record.dangerType,
                level = record.level,
                activatedAt = record.activatedAt,
                kind = EventKind.ALERT,
                place = record.place,
                corroboration = record.corroboration,
                borderDistanceKm = record.borderDistanceKm,
                borderZone = record.borderZone,
                sourceText = record.sourceText,
            )
            if (knownAlertKeys.add(candidate.dedupKey)) {
                freshEvents += candidate
                nextId++
            }
        }

        val updatedActive = ArrayList<ActiveDanger>(newActive.size)
        // Ранее активные записи с тем же полным ключом сохраняют позицию в очереди;
        // остальные новые записи (включая тот же логический ключ с новым activated_at)
        // добавляются как отдельные активные записи.
        state.active.forEach { old ->
            val fresh = newActive[old.activeRecordKey()]
            if (fresh != null) {
                updatedActive += old.copy(
                    regionName = fresh.regionName,
                    level = fresh.level,
                    activatedAt = fresh.activatedAt,
                    sourceUpdatedAt = fresh.updatedAt,
                    place = fresh.place,
                    corroboration = fresh.corroboration,
                )
            }
        }
        newActive.forEach { (recordKey, record) ->
            if (recordKey !in oldByRecordKey) {
                updatedActive += ActiveDanger(
                    regionCode = record.regionCode,
                    regionName = record.regionName,
                    dangerType = record.dangerType,
                    level = record.level,
                    activatedAt = record.activatedAt,
                    since = now,
                    sourceUpdatedAt = record.updatedAt,
                    place = record.place,
                    corroboration = record.corroboration,
                )
            }
        }

        // История не удаляется при отбое: старые записи остаются, новые добавляются сверху.
        val mergedEvents = (state.events + freshEvents)
            .sortedWith(compareByDescending<DangerEvent> { it.occurredAt }.thenByDescending { it.id })
            .take(MAX_EVENTS)

        return state.copy(
            active = updatedActive,
            events = mergedEvents,
            connection = ConnectionStatus.ONLINE,
            errorMessage = null,
            lastSuccessAt = now,
            nextEventId = nextId,
        )
    }
}
