package ru.kartaopasnosti.ui.map

import android.content.res.AssetManager
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Текст легенды для выделенной государственной границы. */
const val RF_BORDER_LEGEND_TEXT =
    "Государственная граница РФ (включая новые территории) — схематично, по открытым геоданным"

/** Спроецированные внешние кольца всех частей составного контура границы РФ. */
data class RfBorderShape(
    val rings: List<FloatArray>,
) {
    val partCount: Int get() = rings.size
}

@Serializable
private data class RawBorderFile(val geometry: RawBorderGeometry)

@Serializable
private data class RawBorderGeometry(
    val type: String,
    val coordinates: List<List<List<List<Double>>>>,
)

/**
 * Декодер rf-border-line.json: MultiPolygon внешних колец объединения субъектов,
 * координаты [lon, lat]. Допускается непрерывная шкала долгот проекта (Чукотка >180°).
 * Для каждой части берётся только внешнее (первое) кольцо; дырки игнорируются.
 */
object RfBorderCodec {
    private val json = Json { ignoreUnknownKeys = true }

    fun decode(text: String): RfBorderShape {
        val raw = try {
            json.decodeFromString(RawBorderFile.serializer(), text)
        } catch (error: Exception) {
            throw IllegalArgumentException("Не удалось прочитать rf-border-line.json: ${error.message}", error)
        }
        require(raw.geometry.type == "MultiPolygon") {
            "Граница РФ: ожидалась геометрия MultiPolygon"
        }
        val parts = raw.geometry.coordinates
        require(parts.isNotEmpty()) { "Граница РФ не содержит частей" }
        val rings = parts.mapIndexed { partIndex, polygon ->
            require(polygon.isNotEmpty()) { "Граница РФ, часть ${partIndex + 1}: нет колец" }
            val outer = polygon.first()
            require(outer.size >= 4) { "Граница РФ, часть ${partIndex + 1}: кольцо короче 4 точек" }
            val coords = FloatArray(outer.size * 2)
            outer.forEachIndexed { index, point ->
                require(point.size == 2) {
                    "Граница РФ, часть ${partIndex + 1}: координата должна быть [lon, lat]"
                }
                val lon = point[0]
                val lat = point[1]
                require(lon.isFinite() && lat.isFinite() && lon in -180.0..360.0 && lat in -90.0..90.0) {
                    "Граница РФ, часть ${partIndex + 1}: некорректная координата"
                }
                val projected = AlbersRussia.project(lon, lat)
                coords[index * 2] = projected.x.toFloat()
                coords[index * 2 + 1] = projected.y.toFloat()
            }
            require(outer.first() == outer.last()) {
                "Граница РФ, часть ${partIndex + 1}: кольцо должно быть замкнуто"
            }
            coords
        }
        return RfBorderShape(rings)
    }
}

/** Загрузчик государственной границы из assets/rf-border-line.json. */
object RfBorderAssetLoader {
    const val ASSET_NAME = "rf-border-line.json"

    fun load(assets: AssetManager): RfBorderShape {
        val text = assets.open(ASSET_NAME).bufferedReader(Charsets.UTF_8).use { it.readText() }
        return RfBorderCodec.decode(text)
    }
}
