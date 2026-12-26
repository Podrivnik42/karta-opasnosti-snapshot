package ru.kartaopasnosti.ui.map

import android.content.res.AssetManager
import java.util.Locale
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

const val CITY_MARKER_LEGEND_TEXT = "точка — город, по которому пришло событие"

/** Город из справочника маркеров; координаты заданы полями lat/lon, не GeoJSON-парой. */
data class CityHotPoint(
    val name: String,
    val aliases: List<String>,
    val regionCode: String,
    val lat: Double,
    val lon: Double,
)

/**
 * Справочник точек городских событий.
 *
 * Поиск place: сначала точное совпадение с каноническим name без учёта регистра,
 * затем совпадение с любым alias. Неизвестный place возвращает null — событие
 * просто остаётся без маркера.
 */
class CityHotPoints(
    val all: List<CityHotPoint>,
    private val byName: Map<String, CityHotPoint>,
    private val byAlias: Map<String, CityHotPoint>,
) {
    fun find(place: String?): CityHotPoint? {
        val key = normalizePlaceKey(place) ?: return null
        return byName[key] ?: byAlias[key]
    }

    companion object {
        fun from(cities: List<CityHotPoint>): CityHotPoints {
            val byName = LinkedHashMap<String, CityHotPoint>()
            cities.forEach { city ->
                normalizePlaceKey(city.name)?.let { key -> byName.putIfAbsent(key, city) }
            }
            val byAlias = LinkedHashMap<String, CityHotPoint>()
            cities.forEach { city ->
                city.aliases.forEach { alias ->
                    normalizePlaceKey(alias)?.let { key -> byAlias.putIfAbsent(key, city) }
                }
            }
            return CityHotPoints(cities, byName, byAlias)
        }
    }
}

private fun normalizePlaceKey(place: String?): String? =
    place?.trim()?.takeIf { it.isNotEmpty() }?.lowercase(Locale.ROOT)

@Serializable
private data class RawCityHotPoints(val cities: List<RawCityHotPoint>)

@Serializable
private data class RawCityHotPoint(
    val name: String,
    val aliases: List<String> = emptyList(),
    @SerialName("region_code") val regionCode: String,
    val lat: Double,
    val lon: Double,
)

object CityHotPointsCodec {
    private val json = Json { ignoreUnknownKeys = true }

    fun decode(text: String): CityHotPoints {
        val raw = try {
            json.decodeFromString(RawCityHotPoints.serializer(), text)
        } catch (error: Exception) {
            throw IllegalArgumentException("Не удалось прочитать cities-hot-points.json: ${error.message}", error)
        }
        require(raw.cities.isNotEmpty()) { "Справочник городов пуст" }
        val cities = raw.cities.mapIndexed { index, city ->
            val name = city.name.trim()
            require(name.isNotEmpty()) { "Город №${index + 1}: пустое name" }
            require(city.regionCode.isNotBlank()) { "Город $name: пустой region_code" }
            require(city.lat.isFinite() && city.lat in -90.0..90.0) { "Город $name: lat вне диапазона" }
            require(city.lon.isFinite() && city.lon in -180.0..180.0) { "Город $name: lon вне диапазона" }
            CityHotPoint(
                name = name,
                aliases = city.aliases.map { it.trim() }.filter { it.isNotEmpty() },
                regionCode = city.regionCode.trim(),
                lat = city.lat,
                lon = city.lon,
            )
        }
        return CityHotPoints.from(cities)
    }
}

object CityHotPointsLoader {
    const val ASSET_NAME = "cities-hot-points.json"

    fun load(assets: AssetManager): CityHotPoints {
        val text = assets.open(ASSET_NAME).bufferedReader(Charsets.UTF_8).use { it.readText() }
        return CityHotPointsCodec.decode(text)
    }
}
