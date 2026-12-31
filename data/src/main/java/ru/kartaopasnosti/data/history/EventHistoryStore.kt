package ru.kartaopasnosti.data.history

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import ru.kartaopasnosti.data.model.DangerEvent
import ru.kartaopasnosti.data.model.Corroboration
import ru.kartaopasnosti.data.model.DangerLevel
import ru.kartaopasnosti.data.model.DangerType
import ru.kartaopasnosti.data.model.EventKind
import ru.kartaopasnosti.data.model.historyDedupKey
import ru.kartaopasnosti.data.monitor.DangerMonitorReducer

/** Локальный журнал событий: накапливается между запусками и хранит не более 1000 записей. */
interface EventHistoryStore {
    /** Синхронно читает сохранённую историю; при отсутствии или повреждении данных возвращает пустой список. */
    fun load(): List<DangerEvent>

    /** Асинхронно сохраняет переданную историю (уже ограниченную 1000 последними записями). */
    suspend fun save(events: List<DangerEvent>)
}

@Serializable
private data class StoredEvent(
    val id: Long,
    val occurredAt: Long,
    val regionCode: String,
    val regionName: String,
    val dangerType: String,
    val level: String,
    val activatedAt: String? = null,
    val kind: String,
    val place: String? = null,
    val dedupKey: String? = null,
    val corroboration: Corroboration? = null,
    val borderDistanceKm: Double? = null,
    val borderZone: String? = null,
    val sourceText: String? = null,
)

/** Чистое JSON-кодирование журнала; вынесено отдельно, чтобы проверять его JVM-тестами. */
object EventHistoryCodec {
    private val json = Json { ignoreUnknownKeys = true }
    private val storedListSerializer = ListSerializer(StoredEvent.serializer())

    fun encode(events: List<DangerEvent>): String {
        val stored = normalize(events).map { event ->
            StoredEvent(
                id = event.id,
                occurredAt = event.occurredAt,
                regionCode = event.regionCode,
                regionName = event.regionName,
                dangerType = event.dangerType.wireValue,
                level = event.level.wireValue,
                activatedAt = event.activatedAt,
                kind = event.kind.name,
                place = event.place,
                dedupKey = event.dedupKey,
                corroboration = event.corroboration,
                borderDistanceKm = event.borderDistanceKm,
                borderZone = event.borderZone,
                sourceText = event.sourceText,
            )
        }
        return json.encodeToString(storedListSerializer, stored)
    }

    fun decode(raw: String?): List<DangerEvent> {
        if (raw.isNullOrBlank()) return emptyList()
        val stored = runCatching { json.decodeFromString(storedListSerializer, raw) }
            .getOrElse { return emptyList() }
        val mapped = stored.mapNotNull { event ->
            val type = DangerType.fromWire(event.dangerType) ?: return@mapNotNull null
            val level = DangerLevel.fromWire(event.level) ?: return@mapNotNull null
            val kind = runCatching { EventKind.valueOf(event.kind) }.getOrNull() ?: return@mapNotNull null
            DangerEvent(
                id = event.id,
                occurredAt = event.occurredAt,
                regionCode = event.regionCode,
                regionName = event.regionName,
                dangerType = type,
                level = level,
                activatedAt = event.activatedAt,
                kind = kind,
                place = event.place,
                dedupKey = event.dedupKey?.takeIf { it.isNotBlank() }
                    ?: historyDedupKey(
                        event.regionCode,
                        type,
                        event.activatedAt,
                        event.occurredAt,
                        event.place,
                    ),
                corroboration = event.corroboration,
                borderDistanceKm = event.borderDistanceKm,
                borderZone = event.borderZone,
                sourceText = event.sourceText,
            )
        }
        return normalize(mapped)
    }

    /**
     * Сортирует историю от новых к старым, схлопывает дубликаты тревог по dedupKey
     * (оставляя первое вхождение — самое свежее) и ограничивает журнал 1000 записями.
     * Отбой (ALL_CLEAR) не участвует в дедупликации тревог и сохраняется отдельно.
     * Этот же проход мигрирует старую историю без сохранённого ключа при первом чтении.
     */
    fun normalize(events: List<DangerEvent>): List<DangerEvent> {
        val seenAlertKeys = HashSet<String>()
        return events
            .sortedWith(compareByDescending<DangerEvent> { it.occurredAt }.thenByDescending { it.id })
            .filter { event ->
                event.kind != EventKind.ALERT || seenAlertKeys.add(event.dedupKey)
            }
            .take(DangerMonitorReducer.MAX_EVENTS)
    }
}

/** Хранит журнал в приватном SharedPreferences отдельно от настроек и активного состояния источника. */
class SharedPreferencesEventHistoryStore(context: Context) : EventHistoryStore {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun load(): List<DangerEvent> = EventHistoryCodec.decode(prefs.getString(KEY_EVENTS, null))

    override suspend fun save(events: List<DangerEvent>) {
        withContext(Dispatchers.IO) {
            val payload = EventHistoryCodec.encode(events)
            // commit() на IO-потоке гарантирует запись до следующего события и не блокирует UI.
            prefs.edit().putString(KEY_EVENTS, payload).commit()
        }
    }

    private companion object {
        const val PREFS_NAME = "karta_opasnosti_event_history"
        const val KEY_EVENTS = "events_json_v1"
    }
}
