package ru.assistpilot.app.route

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.HttpURLConnection
import java.net.URL

/** TZ-AP-V3A: онлайн-метео (Open-Meteo) и кэш последнего среза. */
object WeatherOnline {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    suspend fun fetch(lat: Double, lon: Double): RouteWeather? = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            val url = URL(
                "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                    "&current=temperature_2m,relative_humidity_2m,surface_pressure,wind_speed_10m,wind_direction_10m" +
                    "&wind_speed_unit=ms&timezone=auto",
            )
            conn = url.openConnection() as HttpURLConnection
            conn.connectTimeout = 6000
            conn.readTimeout = 6000
            conn.requestMethod = "GET"
            if (conn.responseCode !in 200..299) return@withContext null
            val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val root = json.parseToJsonElement(text).jsonObject
            val cur: JsonObject = root["current"]?.jsonObject ?: root
            val temp = cur["temperature_2m"]?.jsonPrimitive?.double ?: return@withContext null
            val wind = cur["wind_speed_10m"]?.jsonPrimitive?.double ?: 0.0
            val dir = cur["wind_direction_10m"]?.jsonPrimitive?.double ?: 0.0
            val hum = cur["relative_humidity_2m"]?.jsonPrimitive?.double ?: 50.0
            val press = cur["surface_pressure"]?.jsonPrimitive?.double ?: 1013.25
            RouteWeather(
                temperatureC = temp,
                windMs = wind,
                windDirectionDeg = dir,
                humidityPct = hum,
                pressureHpa = press,
                source = "open-meteo",
                observedAtMs = System.currentTimeMillis(),
                fresh = true,
            )
        } catch (_: Throwable) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    fun encodeCache(weather: RouteWeather): String = runCatching { json.encodeToString(weather) }.getOrDefault("")
    fun decodeCache(text: String): RouteWeather? =
        if (text.isBlank()) null else runCatching { json.decodeFromString<RouteWeather>(text) }.getOrNull()
}
