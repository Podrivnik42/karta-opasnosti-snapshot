package ru.kartaopasnosti.data.source

import java.io.IOException
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URI
import java.net.UnknownHostException
import java.nio.charset.Charset
import javax.net.ssl.SSLException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import ru.kartaopasnosti.data.model.DataSourceMode
import ru.kartaopasnosti.data.model.DangerUpdate

/**
 * Загружает JSON-ленту по настраиваемому URL и опрашивает её с заданным интервалом.
 *
 * При сетевой ошибке или ошибке формата публикуется [DangerUpdate.Failure];
 * последние успешные активные угрозы при этом не сбрасываются. Интервал
 * отсчитывается от начала запроса, поэтому медленный сервер не приводит
 * к наложению запросов.
 */
class RemoteDangerDataSource(
    private val urlProvider: () -> String,
    private val pollIntervalMillis: Long,
    private val clock: () -> Long = System::currentTimeMillis,
    private val fetchBody: suspend (String) -> String = ::fetchFeedBody,
    private val onPoll: (String) -> Unit = {},
    private val earlyEnabled: () -> Boolean = { false },
    private val onEarly: (EarlyUpdate) -> Unit = {},
    /** ТЗ-6: сырое тело успешного снапшота для чипов (rhb_report/chip_slices/tz5_reports). */
    private val onSnapshotBody: (String) -> Unit = {},
) : RefreshableDangerDataSource {

    override val mode: DataSourceMode = DataSourceMode.REMOTE

    init {
        require(pollIntervalMillis > 0) { "Интервал опроса должен быть положительным" }
    }

    override fun observe(): Flow<DangerUpdate> = flow {
        emit(DangerUpdate.Connecting)
        while (true) {
            val startedAt = clock()
            val url = urlProvider().trim()
            emit(loadUpdate(url))
            loadEarlyUpdate(url)
            val elapsed = (clock() - startedAt).coerceAtLeast(0L)
            delay((pollIntervalMillis - elapsed).coerceAtLeast(0L))
        }
    }

    /** Немедленный запрос вне таймера опроса; URL получает ?v=<timestamp> (или &v=). */
    override suspend fun refreshNow(): DangerUpdate {
        val url = urlProvider().trim()
        val update = loadUpdate(withCacheBuster(url, clock()))
        loadEarlyUpdate(url)
        return update
    }

    /** Слой 2 читается отдельным запросом после боевого снапшота и не влияет на его задержку. */
    private suspend fun loadEarlyUpdate(snapshotUrl: String) {
        if (!earlyEnabled()) return
        val earlyUrl = siblingUrl(snapshotUrl, "r_signals.json")
        if (earlyUrl == null) {
            onEarly(EarlyUpdate.Failure("Не удалось вычислить URL r_signals.json", clock()))
            return
        }
        try {
            val body = fetchBody(withCacheBuster(earlyUrl, clock()))
            val at = clock()
            onEarly(EarlyUpdate.Snapshot(EarlySignalParser.parse(body, at), at))
        } catch (error: CancellationException) {
            throw error
        } catch (error: EarlySignalFormatException) {
            onEarly(EarlyUpdate.Failure("Некорректный r_signals.json: ${error.message}", clock()))
        } catch (error: Throwable) {
            onEarly(EarlyUpdate.Failure(describeFailure(error), clock()))
        }
    }

    private suspend fun loadUpdate(url: String): DangerUpdate {
        onPoll("Poll: попытка")
        val invalid = validateRemoteUrl(url)
        if (invalid != null) {
            onPoll("Poll: ошибка $invalid")
            return DangerUpdate.Failure(invalid, clock())
        }
        return try {
            val body = fetchBody(url)
            val receivedAt = clock()
            val records = try {
                DangerFeedParser.parse(body)
            } catch (error: DangerFeedFormatException) {
                val message = "Некорректная лента: ${error.message}"
                onPoll("Poll: ошибка $message")
                return DangerUpdate.Failure(message, receivedAt)
            }
            runCatching { onSnapshotBody(body) }
            onPoll("Poll: успех, записей=${records.size}")
            DangerUpdate.Snapshot(records, receivedAt)
        } catch (error: CancellationException) {
            onPoll("Poll: ошибка запрос отменён")
            throw error
        } catch (error: Throwable) {
            val message = describeFailure(error)
            onPoll("Poll: ошибка $message")
            DangerUpdate.Failure(message, clock())
        }
    }
}

/** Добавляет cache-busting параметр v=<timestamp>, сохраняя существующие параметры и fragment. */
fun withCacheBuster(rawUrl: String, timestamp: Long): String {
    val fragmentIndex = rawUrl.indexOf('#')
    val beforeFragment = if (fragmentIndex >= 0) rawUrl.substring(0, fragmentIndex) else rawUrl
    val fragment = if (fragmentIndex >= 0) rawUrl.substring(fragmentIndex) else ""
    val base = beforeFragment.trimEnd('?', '&')
    val separator = if (base.contains('?')) '&' else '?'
    return "$base${separator}v=$timestamp$fragment"
}

/** Проверяет URL удалённой ленты. Возвращает null, если адрес корректен, иначе текст ошибки. */
fun validateRemoteUrl(raw: String): String? {
    val value = raw.trim()
    if (value.isEmpty()) return "Укажите URL JSON-ленты"
    val uri = try {
        URI(value)
    } catch (_: Exception) {
        return "Некорректный URL: проверьте адрес и порт"
    }
    val scheme = uri.scheme?.lowercase()
    if (scheme != "http" && scheme != "https") {
        return "URL должен начинаться с http:// или https://"
    }
    if (uri.host.isNullOrBlank()) return "В URL не указан адрес сервера"
    return null
}

private class RemoteRequestException(message: String, cause: Throwable? = null) : IOException(message, cause)

internal fun describeFailure(error: Throwable): String = when (error) {
    is RemoteRequestException -> error.message ?: "Не удалось загрузить ленту"
    is SocketTimeoutException -> "Сервер не ответил вовремя. Проверьте URL и подключение к сети."
    is UnknownHostException -> "Не удалось найти сервер. Проверьте URL и подключение к сети."
    is ConnectException -> "Не удалось подключиться к серверу. Проверьте URL и доступность сети."
    is SSLException -> "Ошибка защищённого соединения (TLS)."
    is IOException -> "Сетевая ошибка: ${error.message ?: "не удалось выполнить запрос"}."
    else -> "Не удалось загрузить данные: ${error.message ?: "неизвестная ошибка"}."
}

private const val CONNECT_TIMEOUT_MS = 10_000
private const val READ_TIMEOUT_MS = 15_000
private const val MAX_RESPONSE_CHARS = 2_000_000
private const val USER_AGENT = "KartaOpasnosti/1.0 (Android)"

/** HTTP GET без сторонних библиотек: используется только стандартный HttpURLConnection. */
internal suspend fun fetchFeedBody(rawUrl: String): String = withContext(Dispatchers.IO) {
    val validation = validateRemoteUrl(rawUrl)
    if (validation != null) throw RemoteRequestException(validation)

    val uri = try {
        URI(rawUrl)
    } catch (error: Exception) {
        throw RemoteRequestException("Некорректный URL", error)
    }
    val scheme = uri.scheme?.lowercase()
    if (scheme != "http" && scheme != "https") {
        throw RemoteRequestException("Поддерживаются только http:// и https://")
    }

    var connection: HttpURLConnection? = null
    try {
        connection = (uri.toURL().openConnection() as? HttpURLConnection)
            ?: throw RemoteRequestException("URL не указывает на HTTP-ресурс")
        connection.requestMethod = "GET"
        connection.connectTimeout = CONNECT_TIMEOUT_MS
        connection.readTimeout = READ_TIMEOUT_MS
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("Accept", "application/json")
        connection.setRequestProperty("Cache-Control", "no-cache")
        connection.setRequestProperty("User-Agent", USER_AGENT)

        val status = connection.responseCode
        if (status !in 200..299) {
            throw RemoteRequestException("Сервер вернул HTTP $status вместо JSON-ленты")
        }
        val charset = resolveCharset(connection.contentType)
        connection.inputStream.bufferedReader(charset).use { reader ->
            val builder = StringBuilder()
            val buffer = CharArray(8_192)
            while (true) {
                val count = reader.read(buffer)
                if (count < 0) break
                builder.append(buffer, 0, count)
                if (builder.length > MAX_RESPONSE_CHARS) {
                    throw RemoteRequestException("Ответ больше допустимых ${MAX_RESPONSE_CHARS / 1_000_000} млн символов")
                }
            }
            builder.toString()
        }
    } catch (error: RemoteRequestException) {
        throw error
    } catch (error: SocketTimeoutException) {
        throw error
    } catch (error: UnknownHostException) {
        throw error
    } catch (error: SSLException) {
        throw error
    } catch (error: ConnectException) {
        throw error
    } catch (error: IOException) {
        throw error
    } catch (error: IllegalArgumentException) {
        throw RemoteRequestException("Некорректный URL", error)
    } finally {
        connection?.disconnect()
    }
}

private fun resolveCharset(contentType: String?): Charset {
    val name = contentType
        ?.split(';')
        ?.map { it.trim() }
        ?.firstOrNull { it.startsWith("charset=", ignoreCase = true) }
        ?.substringAfter('=')
        ?.trim('"', ' ')
        ?.takeIf { it.isNotBlank() }
    return if (name != null) {
        runCatching { Charset.forName(name) }.getOrDefault(Charsets.UTF_8)
    } else {
        Charsets.UTF_8
    }
}
