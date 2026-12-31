package ru.kartaopasnosti.ui.chips

import java.net.HttpURLConnection
import java.net.URI
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull

/** R4-1: пост Росгидромета. Единица источника — мкР/ч, вторая величина — мкЗв/ч. */
data class RadiationPost(
    val id: String,
    val name: String,
    val lat: Double,
    val lon: Double,
    val valueMkrH: Double,
    val valueUsvH: Double,
    val measuredAt: String,
)

data class RadiationStats(
    val count: Int,
    val minMkr: Double,
    val maxMkr: Double,
    val medianMkr: Double,
    val aboveNorm: Int,
)

data class RadiationBackground(
    val source: String,
    val measuredAt: String,
    val fetchedAtMillis: Long,
    val normalLimitMkr: Double,
    val normalLimitUsvH: Double,
    val posts: List<RadiationPost>,
    val stats: RadiationStats,
)

sealed interface RadiationLoadOutcome {
    data class Fresh(val background: RadiationBackground, val fromNetwork: Boolean) : RadiationLoadOutcome
    data class Cached(val background: RadiationBackground, val error: String) : RadiationLoadOutcome
    data class Failed(val error: String) : RadiationLoadOutcome
}

const val RADIATION_DATA_URL =
    "https://feerc.ru/radiationmonitoring/application/services/getData.php?lang=ru&source=1&type=1&tind=0&valid=24"
const val RADIATION_REFRESH_MILLIS = 15 * 60 * 1000L
const val RADIATION_DEFAULT_RADIUS_KM = 50.0
const val RADIATION_NORMAL_LIMIT_MKR = 35.0
const val RADIATION_NORMAL_LIMIT_USV_H = 0.30

object RadiationParser {
    private val formatter = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm", Locale.ROOT)

    fun parse(text: String, fetchedAtMillis: Long): RadiationBackground? {
        val cleaned = text.trimStart('\uFEFF').trim()
        val root = runCatching { Json.parseToJsonElement(cleaned) as? JsonObject }.getOrNull() ?: return null
        if (root.int("status") != 1) return null
        val raw = root["data"] as? JsonArray ?: return null
        val posts = raw.mapNotNull { item ->
            val o = item as? JsonObject ?: return@mapNotNull null
            val name = o.str("name")?.trim().orEmpty()
            val date = o.str("date").orEmpty()
            val time = o.str("time").orEmpty()
            val measured = runCatching { LocalDateTime.parse("$date $time", formatter).format(formatter) }.getOrNull()
                ?: return@mapNotNull null
            val value = o.dbl("value") ?: return@mapNotNull null
            val lat = o.dbl("lat") ?: return@mapNotNull null
            val lon = o.dbl("lng") ?: return@mapNotNull null
            if (name.isBlank() || lat !in -90.0..90.0 || lon !in -180.0..180.0) return@mapNotNull null
            RadiationPost(
                id = o.str("ind")?.takeIf { it.isNotBlank() } ?: "$name@$lat,$lon",
                name = name, lat = lat, lon = lon,
                valueMkrH = value, valueUsvH = value / 100.0,
                measuredAt = measured,
            )
        }
        if (posts.isEmpty()) return null
        val values = posts.map { it.valueMkrH }.sorted()
        val n = values.size
        val median = if (n % 2 == 1) values[n / 2] else (values[n / 2 - 1] + values[n / 2]) / 2.0
        return RadiationBackground(
            source = "Росгидромет (ФИАЦ)",
            measuredAt = posts.maxByOrNull { it.measuredAt }!!.measuredAt,
            fetchedAtMillis = fetchedAtMillis,
            normalLimitMkr = RADIATION_NORMAL_LIMIT_MKR,
            normalLimitUsvH = RADIATION_NORMAL_LIMIT_USV_H,
            posts = posts,
            stats = RadiationStats(
                count = n, minMkr = values.first(), maxMkr = values.last(),
                medianMkr = median, aboveNorm = values.count { it > RADIATION_NORMAL_LIMIT_MKR },
            ),
        )
    }
}

class RadiationRepository(
    private val fetch: suspend (String) -> String = ::fetchFeercBody,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private var cache: RadiationBackground? = null

    @Synchronized
    fun cached(): RadiationBackground? = cache

    suspend fun load(allowNetwork: Boolean = true): RadiationLoadOutcome {
        val existing = cached()
        if (existing != null && clock() - existing.fetchedAtMillis < RADIATION_REFRESH_MILLIS) {
            return RadiationLoadOutcome.Fresh(existing, fromNetwork = false)
        }
        if (!allowNetwork) {
            return if (existing != null) RadiationLoadOutcome.Cached(existing, "Сеть недоступна")
            else RadiationLoadOutcome.Failed("Данные Росгидромета недоступны")
        }
        return try {
            val parsed = RadiationParser.parse(fetch(RADIATION_DATA_URL), clock())
                ?: throw IllegalStateException("пустой список постов")
            cache = parsed
            RadiationLoadOutcome.Fresh(parsed, fromNetwork = true)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            val message = "Данные Росгидромета недоступны" +
                (error.message?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: "")
            if (existing != null) RadiationLoadOutcome.Cached(existing, message) else RadiationLoadOutcome.Failed(message)
        }
    }

    fun putForTest(background: RadiationBackground) { cache = background }
}

suspend fun fetchFeercBody(rawUrl: String): String = withContext(Dispatchers.IO) {
    val uri = URI(rawUrl)
    require(uri.scheme == "https") { "Разрешён только https" }
    var connection: HttpURLConnection? = null
    try {
        connection = uri.toURL().openConnection() as HttpURLConnection
        connection.requestMethod = "GET"
        connection.connectTimeout = 10_000
        connection.readTimeout = 20_000
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("Accept", "application/json, text/plain, */*")
        connection.setRequestProperty("User-Agent", "KartaOpasnosti/1.0 (Android)")
        val status = connection.responseCode
        if (status !in 200..299) throw IllegalStateException("HTTP $status")
        connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText().trimStart('\uFEFF') }
    } finally {
        connection?.disconnect()
    }
}

fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val r = 6371.0088
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = sin(dLat / 2) * sin(dLat / 2) +
        cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2) * sin(dLon / 2)
    return 2 * r * asin(sqrt(a.coerceIn(0.0, 1.0)))
}

data class RadiationNearby(val post: RadiationPost, val distanceKm: Double)

fun nearbyRadiation(
    city: WeatherCity,
    background: RadiationBackground?,
    radiusKm: Double = RADIATION_DEFAULT_RADIUS_KM,
): List<RadiationNearby> {
    if (background == null) return emptyList()
    return background.posts.map { RadiationNearby(it, haversineKm(city.lat, city.lon, it.lat, it.lon)) }
        .sortedBy { it.distanceKm }
        .filter { it.distanceKm <= radiusKm }
}

fun nearestRadiation(city: WeatherCity, background: RadiationBackground?): RadiationNearby? {
    if (background == null) return null
    return background.posts.minByOrNull { haversineKm(city.lat, city.lon, it.lat, it.lon) }
        ?.let { RadiationNearby(it, haversineKm(city.lat, city.lon, it.lat, it.lon)) }
}

private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.let { if (it is JsonNull) null else it.contentOrNull }
private fun JsonObject.dbl(key: String): Double? =
    (this[key] as? JsonPrimitive)?.contentOrNull?.trim()?.replace(',', '.')?.toDoubleOrNull()

private fun JsonObject.int(key: String): Int? =
    (this[key] as? JsonPrimitive)?.contentOrNull?.trim()?.toIntOrNull()
