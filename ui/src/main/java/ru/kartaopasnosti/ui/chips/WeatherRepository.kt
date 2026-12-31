package ru.kartaopasnosti.ui.chips

import java.net.HttpURLConnection
import java.net.URI
import java.nio.charset.Charset
import java.util.Locale
import kotlin.math.abs
import kotlin.math.round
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
import ru.kartaopasnosti.ui.map.DirectoryCity
import ru.kartaopasnosti.ui.map.WorldMap
import ru.kartaopasnosti.ui.map.regionCodeForCity

/** Город для метео-запроса (координаты из уже загруженного справочника). */
data class WeatherCity(
    val id: String,
    val name: String,
    val lat: Double,
    val lon: Double,
    val regionCode: String?,
)

data class WeatherNow(
    val cityId: String,
    val name: String,
    val lat: Double,
    val lon: Double,
    val temperature: Double?,
    val apparent: Double?,
    val humidity: Double?,
    val windSpeed: Double?,
    val windDirection: Double?,
    val precipitation: Double?,
    val weatherCode: Int?,
    val sunrise: String?,
    val sunset: String?,
    val timezone: String,
    val elevation: Double?,
)

data class WeatherCache(
    val regionCode: String,
    val fetchedAtMillis: Long,
    val timezone: String,
    val cities: List<WeatherNow>,
)

/** Состояние метео-чипа для Compose. */
data class WeatherUiState(
    val loading: Boolean = false,
    val cache: WeatherCache? = null,
    val error: String? = null,
    val updatedAtMillis: Long? = null,
)

sealed interface WeatherLoadOutcome {
    data class Fresh(val cache: WeatherCache, val fromNetwork: Boolean) : WeatherLoadOutcome
    data class Cached(val cache: WeatherCache, val error: String) : WeatherLoadOutcome
    data class Failed(val error: String) : WeatherLoadOutcome
}

/** Список городов региона: только с координатами и регионом, не более 15, крупные первыми. */
fun weatherCitiesForRegion(
    cities: List<DirectoryCity>,
    regionCode: String,
    world: WorldMap? = null,
    max: Int = WEATHER_CITIES_MAX,
): List<WeatherCity> {
    val code = regionCode.trim().uppercase(Locale.ROOT)
    return cities.asSequence()
        .filter { !it.minor && it.lat != 0.0 && it.lon != 0.0 }
        .filter { c ->
            val cityRegion = c.regionCode?.uppercase(Locale.ROOT)
                ?: world?.let { w -> regionCodeForCity(c, w)?.uppercase(Locale.ROOT) }
            cityRegion == code
        }
        .sortedWith(compareByDescending<DirectoryCity> { it.population ?: 0 }.thenBy { it.name })
        .take(max)
        .map { c ->
            WeatherCity(
                id = c.id.ifBlank { "${c.name}@${c.lat},${c.lon}" },
                name = c.name,
                lat = c.lat,
                lon = c.lon,
                regionCode = c.regionCode,
            )
        }
        .toList()
}

/** URL пакетного запроса Open-Meteo (тот же набор полей, что в веб v02.11). */
fun openMeteoUrl(cities: List<WeatherCity>): String {
    val lat = cities.joinToString(",") { formatCoord(it.lat) }
    val lon = cities.joinToString(",") { formatCoord(it.lon) }
    return "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
        "&current=temperature_2m,apparent_temperature,relative_humidity_2m,wind_speed_10m,wind_direction_10m,precipitation,weather_code" +
        "&wind_speed_unit=ms&daily=sunrise,sunset&forecast_days=1&timezone=auto"
}

private fun formatCoord(value: Double): String =
    if (value == value.toLong().toDouble()) value.toLong().toString() else value.toString()

/** Разбор ответа Open-Meteo: массив (пакет) или одиночный объект. */
fun parseOpenMeteo(body: String, regionCode: String, cities: List<WeatherCity>, fetchedAtMillis: Long): WeatherCache {
    val root = Json.parseToJsonElement(body)
    val arr: List<JsonObject> = when (root) {
        is JsonArray -> root.mapNotNull { it as? JsonObject }
        is JsonObject -> listOf(root)
        else -> emptyList()
    }
    if (arr.size != cities.size) throw IllegalArgumentException("Неполный пакет погоды")
    val tz = arr.firstOrNull()?.str("timezone")?.takeIf { it.isNotBlank() } ?: "Asia/Novosibirsk"
    val nows = arr.mapIndexed { i, obj ->
        val city = cities[i]
        val current = obj["current"] as? JsonObject ?: JsonObject(emptyMap())
        val daily = obj["daily"] as? JsonObject
        WeatherNow(
            cityId = city.id,
            name = city.name,
            lat = city.lat,
            lon = city.lon,
            temperature = current.dbl("temperature_2m"),
            apparent = current.dbl("apparent_temperature"),
            humidity = current.dbl("relative_humidity_2m"),
            windSpeed = current.dbl("wind_speed_10m"),
            windDirection = current.dbl("wind_direction_10m"),
            precipitation = current.dbl("precipitation"),
            weatherCode = current.int("weather_code"),
            sunrise = (daily?.get("sunrise") as? JsonArray)?.firstOrNull()?.let { (it as? JsonPrimitive)?.contentOrNull },
            sunset = (daily?.get("sunset") as? JsonArray)?.firstOrNull()?.let { (it as? JsonPrimitive)?.contentOrNull },
            timezone = obj.str("timezone")?.takeIf { it.isNotBlank() } ?: tz,
            elevation = obj.dbl("elevation"),
        )
    }
    return WeatherCache(regionCode = regionCode, fetchedAtMillis = fetchedAtMillis, timezone = tz, cities = nows)
}

fun weatherWmoLabel(code: Int?): String = when (code) {
    0 -> "Ясно"; 1 -> "Малооблачно"; 2 -> "Облачно"; 3 -> "Пасмурно"
    45 -> "Туман"; 48 -> "Туман с изморозью"
    51 -> "Лёгкая морось"; 53 -> "Морось"; 55 -> "Сильная морось"
    56 -> "Ледяная морось"; 57 -> "Сильная ледяная морось"
    61 -> "Дождь"; 63 -> "Сильный дождь"; 65 -> "Очень сильный дождь"
    66 -> "Ледяной дождь"; 67 -> "Сильный ледяной дождь"
    71 -> "Снег"; 73 -> "Снег"; 75 -> "Сильный снег"; 77 -> "Снежные зёрна"
    80 -> "Ливень"; 81 -> "Сильный ливень"; 82 -> "Очень сильный ливень"
    85 -> "Снегопад"; 86 -> "Сильный снегопад"
    95 -> "Гроза"; 96 -> "Гроза с градом"; 99 -> "Сильная гроза с градом"
    else -> "Погодные данные"
}

fun weatherWindDirection(deg: Double?): String {
    val dirs = listOf("С", "СВ", "В", "ЮВ", "Ю", "ЮЗ", "З", "СЗ")
    val normalized = ((abs(deg ?: 0.0)) % 360.0) / 45.0
    return dirs[(round(normalized).toInt()) % 8]
}

fun formatTemp(v: Double?): String = if (v == null) "—" else "${round(v).toInt()}°"

fun formatWind(v: Double?): String =
    if (v == null) "—" else String.format(Locale.ROOT, "%.1f", round(v * 10.0) / 10.0).replace('.', ',') + " м/с"

fun formatPrecip(v: Double?): String {
    if (v == null) return "—"
    val s = if (v > 0 && v < 0.1) String.format(Locale.ROOT, "%.2f", v) else String.format(Locale.ROOT, "%.1f", round(v * 10.0) / 10.0)
    return s.replace('.', ',') + " мм/ч"
}

/** "HH:mm" из ISO-метки времени Open-Meteo (either "2026-12-31T06:00" or with offset). */
fun weatherHHMM(iso: String?): String {
    if (iso.isNullOrBlank()) return "—"
    val m = Regex("T(\\d{2}:\\d{2})").find(iso)
    return m?.groupValues?.get(1) ?: "—"
}

/** Кэш запроса: рефреш не чаще раза в 15 минут; сеть — только по требованию видимого чипа. */
class WeatherRepository(
    private val fetch: suspend (String) -> String = ::fetchOpenMeteoBody,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val caches = LinkedHashMap<String, WeatherCache>()

    @Synchronized
    fun cached(regionCode: String): WeatherCache? = caches[regionCode.trim().uppercase(Locale.ROOT)]

    @Synchronized
    private fun store(regionCode: String, cache: WeatherCache) {
        caches[regionCode.trim().uppercase(Locale.ROOT)] = cache
    }

    suspend fun load(regionCode: String, cities: List<WeatherCity>, allowNetwork: Boolean = true): WeatherLoadOutcome {
        val key = regionCode.trim().uppercase(Locale.ROOT)
        val now = clock()
        val existing = cached(key)
        if (existing != null && now - existing.fetchedAtMillis < WEATHER_REFRESH_MILLIS) {
            return WeatherLoadOutcome.Fresh(existing, fromNetwork = false)
        }
        if (cities.isEmpty()) {
            return if (existing != null) WeatherLoadOutcome.Cached(existing, "Нет городов региона")
            else WeatherLoadOutcome.Failed("Данные погоды недоступны")
        }
        if (!allowNetwork) {
            return if (existing != null) WeatherLoadOutcome.Cached(existing, "Сеть недоступна")
            else WeatherLoadOutcome.Failed("Данные погоды недоступны")
        }
        return try {
            val body = fetch(openMeteoUrl(cities))
            val cache = parseOpenMeteo(body, key, cities, clock())
            store(key, cache)
            WeatherLoadOutcome.Fresh(cache, fromNetwork = true)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            val message = describeWeatherError(error)
            if (existing != null) WeatherLoadOutcome.Cached(existing, message) else WeatherLoadOutcome.Failed(message)
        }
    }

    /** Только для тестов/DEMO: положить фикстуру в кэш. */
    fun putForTest(regionCode: String, cache: WeatherCache) = store(regionCode, cache)
}

fun describeWeatherError(error: Throwable): String =
    "Данные погоды недоступны" + (error.message?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: "")

/** HTTP GET к Open-Meteo без сторонних библиотек. */
suspend fun fetchOpenMeteoBody(rawUrl: String): String = withContext(Dispatchers.IO) {
    val uri = URI(rawUrl)
    require(uri.scheme == "https") { "Разрешён только https" }
    var connection: HttpURLConnection? = null
    try {
        connection = uri.toURL().openConnection() as HttpURLConnection
        connection.requestMethod = "GET"
        connection.connectTimeout = 10_000
        connection.readTimeout = 15_000
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("Accept", "application/json")
        connection.setRequestProperty("User-Agent", "KartaOpasnosti/1.0 (Android)")
        val status = connection.responseCode
        if (status !in 200..299) throw IllegalStateException("HTTP $status")
        val charset = connection.contentType?.let { ct ->
            Regex("charset=([^;]+)", RegexOption.IGNORE_CASE).find(ct)?.groupValues?.get(1)?.trim()?.trim('"')
        }?.takeIf { it.isNotBlank() } ?: "UTF-8"
        connection.inputStream.bufferedReader(Charset.forName(charset)).use { it.readText() }
    } finally {
        connection?.disconnect()
    }
}

private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.let { if (it is JsonNull) null else it.contentOrNull }
private fun JsonObject.dbl(key: String): Double? = (this[key] as? JsonPrimitive)?.doubleOrNull
private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull
