package ru.kartaopasnosti.data.support

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import ru.kartaopasnosti.data.source.validateRemoteUrl

const val DEFAULT_SUPPORT_URL = "https://yoomoney.ru/"
const val DEFAULT_SUPPORT_BUTTON_TEXT = "Поддержать проект"

/** Конфигурация кнопки поддержки, загружаемая с того же домена, что и снапшот. */
data class SupportConfig(
    val supportUrl: String = DEFAULT_SUPPORT_URL,
    val supportText: String? = null,
)

/**
 * Разбор config.json: обязательное поле support_url (http/https) и необязательное
 * строковое support_text. При отсутствии/ошибке любого обязательного поля
 * возвращается встроенная константа https://yoomoney.ru/.
 */
object SupportConfigParser {
    private val json = Json { ignoreUnknownKeys = true }

    fun parse(raw: String): SupportConfig {
        val root = runCatching { json.parseToJsonElement(raw) }.getOrNull() as? JsonObject
            ?: return SupportConfig()
        val urlPrimitive = root["support_url"] as? JsonPrimitive
        if (urlPrimitive == null || urlPrimitive is JsonNull || !urlPrimitive.isString) {
            return SupportConfig()
        }
        val url = urlPrimitive.content.trim()
        if (validateRemoteUrl(url) != null) return SupportConfig()
        val textPrimitive = root["support_text"] as? JsonPrimitive
        val text = textPrimitive
            ?.takeIf { it !is JsonNull && it.isString }
            ?.content
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        return SupportConfig(supportUrl = url, supportText = text)
    }
}

/** Строит URL соседнего config.json относительно URL снапшота (тот же каталог/домен). */
fun supportConfigUrl(snapshotUrl: String): String? {
    val trimmed = snapshotUrl.trim()
    if (validateRemoteUrl(trimmed) != null) return null
    return runCatching { URI(trimmed).resolve("config.json").toString() }.getOrNull()
}

/**
 * Загружает config.json отдельно от APK: при старте приложения и при входе в настройки.
 * Любая сетевая/форматная ошибка даёт безопасную встроенную константу по умолчанию.
 */
class SupportConfigLoader(
    private val fetchBody: suspend (String) -> String = ::fetchSupportConfigBody,
) {
    suspend fun load(snapshotUrl: String): SupportConfig {
        val configUrl = supportConfigUrl(snapshotUrl) ?: return SupportConfig()
        return try {
            SupportConfigParser.parse(fetchBody(configUrl))
        } catch (error: CancellationException) {
            throw error
        } catch (_: Throwable) {
            SupportConfig()
        }
    }
}

private suspend fun fetchSupportConfigBody(url: String): String = withContext(Dispatchers.IO) {
    var connection: HttpURLConnection? = null
    try {
        val uri = URI(url)
        val scheme = uri.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") throw IOException("Неподдерживаемая схема config.json")
        connection = (uri.toURL().openConnection() as? HttpURLConnection)
            ?: throw IOException("URL config.json не указывает на HTTP-ресурс")
        connection.requestMethod = "GET"
        connection.connectTimeout = 5_000
        connection.readTimeout = 5_000
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("Accept", "application/json")
        connection.setRequestProperty("Cache-Control", "no-cache")
        connection.setRequestProperty("User-Agent", "KartaOpasnosti/0.9 (Android)")
        val status = connection.responseCode
        if (status !in 200..299) throw IOException("config.json: HTTP $status")
        val text = connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
            val builder = StringBuilder()
            val buffer = CharArray(4_096)
            while (true) {
                val count = reader.read(buffer)
                if (count < 0) break
                builder.append(buffer, 0, count)
                if (builder.length > 200_000) throw IOException("config.json слишком большой")
            }
            builder.toString()
        }
        text
    } finally {
        connection?.disconnect()
    }
}
