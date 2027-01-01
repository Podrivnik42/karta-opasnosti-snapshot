package ru.assistpilot.app.layers

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import ru.assistpilot.app.geo.LatLon
import kotlin.math.max
import kotlin.math.min

/** Разобранная геометрия зон для отрисовки поверх карты. */
data class ZoneGeometry(
    val polygons: List<List<List<LatLon>>> = emptyList(),
    val lines: List<List<LatLon>> = emptyList(),
    val points: List<LatLon> = emptyList(),
) {
    val isEmpty: Boolean get() = polygons.isEmpty() && lines.isEmpty() && points.isEmpty()
}

/**
 * Валидатор и парсер GeoJSON (зоны/объекты). Проверяет схему, порядок lon/lat,
 * диапазоны координат, отбраковывает битые данные с понятной ошибкой (ТЗ-1 §7).
 */
object GeoJsonValidator {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun validate(text: String): ValidationResult {
        val root = try {
            json.parseToJsonElement(text).jsonObject
        } catch (t: Throwable) {
            return ValidationResult.fail("GeoJSON: некорректный JSON — ${t.message}")
        }
        val type = root.stringOrNull("type") ?: return ValidationResult.fail("GeoJSON: отсутствует поле type")
        val features: List<JsonObject> = when (type) {
            "FeatureCollection" -> (root["features"] as? JsonArray)
                ?.mapNotNull { it as? JsonObject }
                ?: return ValidationResult.fail("GeoJSON: отсутствует массив features")
            "Feature" -> listOf(root)
            "Point", "MultiPoint", "LineString", "MultiLineString", "Polygon", "MultiPolygon", "GeometryCollection" ->
                listOf(JsonObject(mapOf("type" to JsonPrimitive("Feature"), "geometry" to root)))
            else -> return ValidationResult.fail("GeoJSON: неизвестный type '$type'")
        }
        if (features.isEmpty()) return ValidationResult.fail("GeoJSON: нет ни одного объекта")
        var minLat = Double.POSITIVE_INFINITY
        var maxLat = Double.NEGATIVE_INFINITY
        var minLon = Double.POSITIVE_INFINITY
        var maxLon = Double.NEGATIVE_INFINITY
        var count = 0
        for (feature in features) {
            val geom = feature["geometry"] as? JsonObject
            if (geom == null) continue // null-геометрия допустима стандартом, пропускаем
            val geomType = geom.stringOrNull("type") ?: return ValidationResult.fail("GeoJSON: у geometry нет type")
            when (geomType) {
                "GeometryCollection" -> {
                    val geoms = geom["geometries"] as? JsonArray
                        ?: return ValidationResult.fail("GeoJSON: GeometryCollection без geometries")
                    for (g in geoms) {
                        val res = validateGeometry(g as? JsonObject ?: continue, null)
                        if (!res.ok) return ValidationResult.fail(res.error ?: "GeoJSON: ошибка геометрии")
                        minLat = min(minLat, res.minLat); maxLat = max(maxLat, res.maxLat)
                        minLon = min(minLon, res.minLon); maxLon = max(maxLon, res.maxLon)
                    }
                }
                "Point", "MultiPoint", "LineString", "MultiLineString", "Polygon", "MultiPolygon" -> {
                    val res = validateGeometry(geom, null)
                    if (!res.ok) return ValidationResult.fail(res.error ?: "GeoJSON: ошибка геометрии")
                    minLat = min(minLat, res.minLat); maxLat = max(maxLat, res.maxLat)
                    minLon = min(minLon, res.minLon); maxLon = max(maxLon, res.maxLon)
                }
                else -> return ValidationResult.fail("GeoJSON: неподдерживаемая геометрия '$geomType'")
            }
            count++
        }
        if (count == 0) return ValidationResult.fail("GeoJSON: нет объектов с геометрией")
        val bounds = if (minLat.isFinite() && minLon.isFinite()) {
            LayerBounds(south = minLat, west = minLon, north = maxLat, east = maxLon)
        } else null
        return ValidationResult(
            ok = true,
            type = LayerType.ZONES,
            format = LayerFormat.GEOJSON,
            bounds = bounds,
            featureCount = count,
            info = "GeoJSON: объектов $count",
        )
    }

    private data class GeomResult(
        val ok: Boolean,
        val error: String? = null,
        val minLat: Double = Double.POSITIVE_INFINITY,
        val maxLat: Double = Double.NEGATIVE_INFINITY,
        val minLon: Double = Double.POSITIVE_INFINITY,
        val maxLon: Double = Double.NEGATIVE_INFINITY,
    )

    private fun validateGeometry(geom: JsonObject, unused: Nothing?): GeomResult {
        val type = geom.stringOrNull("type") ?: return GeomResult(false, "GeoJSON: у geometry нет type")
        val coords = geom["coordinates"] as? JsonArray
            ?: return GeomResult(false, "GeoJSON: у geometry '$type' нет coordinates")
        var minLat = Double.POSITIVE_INFINITY
        var maxLat = Double.NEGATIVE_INFINITY
        var minLon = Double.POSITIVE_INFINITY
        var maxLon = Double.NEGATIVE_INFINITY
        var positions = 0
        fun walk(el: JsonElement, depth: Int, expect: Int) {
            if (el is JsonArray) {
                if (depth == expect) {
                    // position: [lon, lat, ...]
                    if (el.size < 2) error("GeoJSON: позиция короче 2 координат")
                    val lon = el[0].jsonPrimitive.doubleOrNull ?: error("GeoJSON: долгота не число")
                    val lat = el[1].jsonPrimitive.doubleOrNull ?: error("GeoJSON: широта не число")
                    if (!lon.isFinite() || !lat.isFinite()) error("GeoJSON: NaN/Inf в координатах")
                    if (lon < -180.0 || lon > 180.0) error("GeoJSON: долгота $lon вне [-180;180] (порядок lon/lat)")
                    if (lat < -90.0 || lat > 90.0) error("GeoJSON: широта $lat вне [-90;90] (порядок lon/lat)")
                    minLon = min(minLon, lon); maxLon = max(maxLon, lon)
                    minLat = min(minLat, lat); maxLat = max(maxLat, lat)
                    positions++
                } else {
                    for (child in el) walk(child, depth + 1, expect)
                }
            } else {
                error("GeoJSON: ожидался массив координат")
            }
        }
        return try {
            when (type) {
                "Point" -> walk(coords, 0, 0)
                "MultiPoint", "LineString" -> walk(coords, 0, 1)
                "MultiLineString", "Polygon" -> walk(coords, 0, 2)
                "MultiPolygon" -> walk(coords, 0, 3)
                else -> return GeomResult(false, "GeoJSON: неподдерживаемая геометрия '$type'")
            }
            if (positions == 0) GeomResult(false, "GeoJSON: пустая геометрия")
            else GeomResult(true, minLat = minLat, maxLat = maxLat, minLon = minLon, maxLon = maxLon)
        } catch (t: Throwable) {
            GeomResult(false, t.message ?: "GeoJSON: ошибка координат")
        }
    }

    /** Разбор валидного GeoJSON в геометрию для отрисовки поверх карты. */
    fun parseZones(text: String): ZoneGeometry {
        val root = try { json.parseToJsonElement(text).jsonObject } catch (_: Throwable) { return ZoneGeometry() }
        val features: List<JsonObject> = when (root.stringOrNull("type")) {
            "FeatureCollection" -> (root["features"] as? JsonArray)?.mapNotNull { it as? JsonObject } ?: emptyList()
            "Feature" -> listOf(root)
            else -> listOf(JsonObject(mapOf("type" to JsonPrimitive("Feature"), "geometry" to root)))
        }
        val polygons = mutableListOf<List<List<LatLon>>>()
        val lines = mutableListOf<List<LatLon>>()
        val points = mutableListOf<LatLon>()
        fun ringToLatLon(arr: JsonArray): List<LatLon> = arr.mapNotNull { pos ->
            val p = pos as? JsonArray ?: return@mapNotNull null
            val lon = p.getOrNull(0)?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null
            val lat = p.getOrNull(1)?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null
            LatLon(lat, lon)
        }
        fun addGeometry(geom: JsonObject?) {
            if (geom == null) return
            val type = geom.stringOrNull("type") ?: return
            val coords = geom["coordinates"] as? JsonArray ?: return
            when (type) {
                "Point" -> ringToLatLon(JsonArray(listOf(coords))).firstOrNull()?.let { points += it }
                "MultiPoint" -> points += ringToLatLon(coords)
                "LineString" -> lines += ringToLatLon(coords)
                "MultiLineString" -> coords.forEach { lines += ringToLatLon(it as? JsonArray ?: return@forEach) }
                "Polygon" -> polygons += coords.map { ringToLatLon(it as? JsonArray ?: JsonArray(emptyList())) }
                "MultiPolygon" -> coords.forEach { poly ->
                    polygons += (poly as? JsonArray)?.map { ringToLatLon(it as? JsonArray ?: JsonArray(emptyList())) } ?: emptyList()
                }
                "GeometryCollection" -> (geom["geometries"] as? JsonArray)?.forEach { addGeometry(it as? JsonObject) }
            }
        }
        features.forEach { addGeometry(it["geometry"] as? JsonObject) }
        return ZoneGeometry(polygons, lines, points)
    }
}

private fun JsonObject.stringOrNull(key: String): String? = (this[key] as? JsonPrimitive)?.content
