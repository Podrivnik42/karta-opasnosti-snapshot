package ru.kartaopasnosti.data.source

import java.net.URI
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import ru.kartaopasnosti.data.model.EarlySignal
import ru.kartaopasnosti.data.model.EarlySource

/** Обновление раннего слоя из опубликованного r_signals.json. */
sealed interface EarlyUpdate {
    data class Snapshot(val signals: List<EarlySignal>, val receivedAt: Long) : EarlyUpdate
    data class Failure(val message: String, val at: Long) : EarlyUpdate
}

/**
 * Опрос соседнего r_signals.json рядом с URL официального снапшота.
 * Полностью отдельный поток/состояние; боевой [DangerUpdate] не меняется.
 */
class EarlySignalDataSource(
    private val urlProvider: () -> String,
    private val pollIntervalMillis: Long,
    private val clock: () -> Long = System::currentTimeMillis,
    private val fetchBody: suspend (String) -> String = ::fetchFeedBody,
    private val onPoll: (String) -> Unit = {},
) {
    init {
        require(pollIntervalMillis > 0) { "Интервал опроса должен быть положительным" }
    }

    fun observe(): Flow<EarlyUpdate> = flow {
        while (true) {
            val startedAt = clock()
            emit(load())
            val elapsed = (clock() - startedAt).coerceAtLeast(0L)
            delay((pollIntervalMillis - elapsed).coerceAtLeast(0L))
        }
    }

    suspend fun refreshNow(): EarlyUpdate = load()

    private suspend fun load(): EarlyUpdate {
        val snapshotUrl = urlProvider().trim()
        val invalidBase = validateRemoteUrl(snapshotUrl)
        if (invalidBase != null) return EarlyUpdate.Failure(invalidBase, clock())
        val earlyUrl = siblingUrl(snapshotUrl, "r_signals.json")
            ?: return EarlyUpdate.Failure("Не удалось вычислить URL r_signals.json", clock())
        onPoll("R-SIGNAL Poll: попытка")
        return try {
            val body = fetchBody(withCacheBuster(earlyUrl, clock()))
            val receivedAt = clock()
            val signals = EarlySignalParser.parse(body, receivedAt)
            onPoll("R-SIGNAL Poll: успех, сигналов=${signals.size}")
            EarlyUpdate.Snapshot(signals, receivedAt)
        } catch (error: CancellationException) {
            throw error
        } catch (error: EarlySignalFormatException) {
            val message = "Некорректный r_signals.json: ${error.message}"
            onPoll("R-SIGNAL Poll: ошибка $message")
            EarlyUpdate.Failure(message, clock())
        } catch (error: Throwable) {
            val message = describeFailure(error)
            onPoll("R-SIGNAL Poll: ошибка $message")
            EarlyUpdate.Failure(message, clock())
        }
    }
}

/** Соседний файл рядом с URL снапшота (например, r_signals.json / early_sources.json). */
fun siblingUrl(baseUrl: String, sibling: String): String? = runCatching {
    val base = URI(baseUrl.trim())
    if (base.scheme == null || base.host.isNullOrBlank()) return@runCatching null
    base.resolve(sibling)?.toString()
}.getOrNull()

/** Загрузка публичного early_sources.json рядом со снапшотом (для экрана «Ранние сигналы — источники»). */
suspend fun fetchEarlySources(snapshotUrl: String, now: Long = System.currentTimeMillis()): List<EarlySource> {
    val url = siblingUrl(snapshotUrl, "early_sources.json")
        ?: throw EarlySignalFormatException("Не удалось вычислить URL early_sources.json")
    return EarlySignalParser.parseSources(fetchFeedBody(withCacheBuster(url, now)))
}
