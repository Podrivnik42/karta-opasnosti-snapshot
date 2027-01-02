package ru.assistpilot.app.layers

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import org.w3c.dom.Element
import org.w3c.dom.NodeList
import ru.assistpilot.app.geo.LatLon
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Тип бесполётной зоны и его цвет (ТЗ-AP-B25-0850, А.3). */
object ZoneCategory {
    const val FORBIDDEN = "forbidden"
    const val RESTRICTED = "restricted"
    const val ALLOWED = "allowed"

    val all: List<String> = listOf(FORBIDDEN, RESTRICTED, ALLOWED)

    fun label(kind: String): String = when (kind) {
        FORBIDDEN -> "ЗАПРЕТНЫЕ"
        ALLOWED -> "РАЗРЕШЁННЫЕ"
        else -> "ОГРАНИЧЕННЫЕ"
    }

    fun shortLabel(kind: String): String = when (kind) {
        FORBIDDEN -> "ЗАПРЕТ"
        ALLOWED -> "РАЗРЕШЕНО"
        else -> "ОГРАНИЧ."
    }

    /** ARGB-цвет для UI и тестов: красный / оранжевый / зелёный. */
    fun colorArgb(kind: String): Long = when (kind) {
        FORBIDDEN -> 0xFFFF4756
        ALLOWED -> 0xFF43DDA0
        else -> 0xFFFFB45C
    }

    fun fillAlpha(kind: String): Float = 0.22f

    fun default(): String = RESTRICTED

    fun fromText(text: String): String? {
        val t = text.lowercase().replace('ё', 'е')
        return when {
            listOf("запрет", "forbidden", "prohibit", "no-fly", "nofly", "red", "красн").any { t.contains(it) } -> FORBIDDEN
            listOf("разреш", "allow", "permit", "green", "зелен").any { t.contains(it) } -> ALLOWED
            listOf("огранич", "restrict", "orange", "оранж", "warning").any { t.contains(it) } -> RESTRICTED
            else -> null
        }
    }

    fun fromColorHex(hex: String): String? {
        val h = hex.trim().removePrefix("#")
        val rgb = when (h.length) {
            6 -> h
            8 -> h.substring(2) // #AARRGGBB
            else -> return null
        }
        val r = rgb.substring(0, 2).toIntOrNull(16) ?: return null
        val g = rgb.substring(2, 4).toIntOrNull(16) ?: return null
        val b = rgb.substring(4, 6).toIntOrNull(16) ?: return null
        return when {
            r > 150 && g < 90 && b < 110 -> FORBIDDEN
            g > r + 20 && g > b -> ALLOWED
            r > 150 && g in 80..200 && b < 120 -> RESTRICTED
            else -> null
        }
    }

    /** KML-цвет: aabbggrr. */
    fun fromKmlColor(color: String): String? {
        val h = color.trim().removePrefix("#")
        if (h.length != 8) return fromColorHex(color)
        val rr = h.substring(6, 8)
        val gg = h.substring(4, 6)
        val bb = h.substring(2, 4)
        return fromColorHex(rr + gg + bb)
    }
}

const val ZONES_LAYER_DISCLAIMER =
    "Слой информационный, НЕ заменяет официальную проверку (АИП РФ, НОТАМ, СППИ/ФСППИ, региональные запреты). " +
        "Актуальность проверяй перед полётом."

data class ZoneImportMeta(
    val layerName: String? = null,
    val category: String = ZoneCategory.RESTRICTED,
    val actualDate: String = "",
    val source: String = "",
)

data class ZoneParseResult(
    val ok: Boolean,
    val error: String? = null,
    val geometry: ZoneGeometry = ZoneGeometry(),
    val meta: ZoneImportMeta = ZoneImportMeta(),
    val bounds: LayerBounds? = null,
    val featureCount: Int = 0,
    val info: String = "",
)

/**
 * Парсер бесполётных зон: GeoJSON (через валидатор В1) и KML (Polygon/MultiGeometry).
 * Altitude в KML игнорируется, координаты — WGS-84. Битый файл не принимается.
 */
object ZoneImportParser {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val typeKeys = listOf("type", "zone_type", "zonetype", "zone", "category", "status", "kind", "class", "категория", "тип", "статус")
    private val nameKeys = listOf("name", "title", "название", "имя")
    private val dateKeys = listOf("actual_date", "actualdate", "actual", "date", "updated", "updated_at", "дата", "актуальность", "актуально_на")
    private val sourceKeys = listOf("source", "источник", "from", "author")
    private val colorKeys = listOf("fill", "stroke", "color", "fill_color", "strokecolor", "цвет")

    fun parse(text: String, format: String): ZoneParseResult =
        if (format == LayerFormat.KML) parseKml(text) else parseGeoJson(text)

    private fun parseGeoJson(text: String): ZoneParseResult {
        val validation = GeoJsonValidator.validate(text)
        if (!validation.ok) return ZoneParseResult(ok = false, error = validation.error ?: "GeoJSON: ошибка валидации")
        val geometry = GeoJsonValidator.parseZones(text)
        if (geometry.polygons.isEmpty()) {
            return ZoneParseResult(ok = false, error = "GeoJSON: нет полигонов зон (нужен Polygon/MultiPolygon)")
        }
        val root = try {
            json.parseToJsonElement(text).jsonObject
        } catch (t: Throwable) {
            return ZoneParseResult(ok = false, error = "GeoJSON: некорректный JSON — ${t.message}")
        }
        val props = mutableListOf<JsonObject>()
        (root["properties"] as? JsonObject)?.let { props += it }
        val features = when ((root["type"] as? JsonPrimitive)?.contentOrNull) {
            "FeatureCollection" -> (root["features"] as? JsonArray)?.mapNotNull { it as? JsonObject } ?: emptyList()
            "Feature" -> listOf(root)
            else -> emptyList()
        }
        for (feature in features) (feature["properties"] as? JsonObject)?.let { props += it }
        val layerName = stringValue(root, nameKeys) ?: props.firstNotNullOfOrNull { stringValue(it, nameKeys) }
        val category = props.firstNotNullOfOrNull { categoryFromProps(it) } ?: ZoneCategory.default()
        val actualDate = props.firstNotNullOfOrNull { stringValue(it, dateKeys) } ?: ""
        val source = props.firstNotNullOfOrNull { stringValue(it, sourceKeys) } ?: ""
        val bounds = boundsOf(geometry.polygons)
        return ZoneParseResult(
            ok = true,
            geometry = ZoneGeometry(polygons = geometry.polygons),
            meta = ZoneImportMeta(layerName = layerName, category = category, actualDate = actualDate, source = source),
            bounds = bounds,
            featureCount = geometry.polygons.size,
            info = "GeoJSON: полигонов ${geometry.polygons.size} · тип ${ZoneCategory.label(category)}",
        )
    }

    private fun categoryFromProps(props: JsonObject): String? {
        stringValue(props, typeKeys)?.let { explicit -> ZoneCategory.fromText(explicit)?.let { return it } }
        stringValue(props, colorKeys)?.let { color ->
            ZoneCategory.fromText(color)?.let { return it }
            ZoneCategory.fromColorHex(color)?.let { return it }
        }
        return null
    }

    private fun stringValue(obj: JsonObject, keys: List<String>): String? {
        for ((key, value) in obj) {
            if (keys.any { it == key.lowercase() }) {
                val s = (value as? JsonPrimitive)?.contentOrNull?.trim()
                if (!s.isNullOrEmpty()) return s
            }
        }
        return null
    }

    private fun parseKml(text: String): ZoneParseResult {
        val doc = try {
            val factory = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = true
                try { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) } catch (_: Throwable) {}
                try { setFeature("http://xml.org/sax/features/external-general-entities", false) } catch (_: Throwable) {}
                try { setFeature("http://xml.org/sax/features/external-parameter-entities", false) } catch (_: Throwable) {}
            }
            factory.newDocumentBuilder().parse(text.byteInputStream(Charsets.UTF_8))
        } catch (t: Throwable) {
            return ZoneParseResult(ok = false, error = "KML: ошибка разбора XML — ${t.message ?: t.javaClass.simpleName}")
        }
        val polygons = mutableListOf<List<List<LatLon>>>()
        var minLat = Double.POSITIVE_INFINITY
        var maxLat = Double.NEGATIVE_INFINITY
        var minLon = Double.POSITIVE_INFINITY
        var maxLon = Double.NEGATIVE_INFINITY
        try {
            val polygonEls = doc.getElementsByTagNameNS("*", "Polygon").toList()
            if (polygonEls.isEmpty()) return ZoneParseResult(ok = false, error = "KML: не найдено ни одного Polygon/MultiGeometry")
            for (poly in polygonEls) {
                val rings = mutableListOf<List<LatLon>>()
                val outer = poly.childrenByLocal("outerBoundaryIs").firstOrNull()
                    ?: return ZoneParseResult(ok = false, error = "KML: Polygon без outerBoundaryIs")
                val outerRing = outer.descendantsByLocal("LinearRing").firstOrNull()
                    ?: return ZoneParseResult(ok = false, error = "KML: outerBoundaryIs без LinearRing")
                val outerCoords = outerRing.childrenByLocal("coordinates").firstOrNull()?.textContent
                    ?: return ZoneParseResult(ok = false, error = "KML: LinearRing без coordinates")
                rings += parseCoordinates(outerCoords)
                for (inner in poly.childrenByLocal("innerBoundaryIs")) {
                    val ring = inner.descendantsByLocal("LinearRing").firstOrNull()
                    val coords = ring?.childrenByLocal("coordinates")?.firstOrNull()?.textContent ?: continue
                    val parsed = parseCoordinates(coords)
                    if (parsed.size >= 3) rings += parsed
                }
                if (rings.first().size < 3) return ZoneParseResult(ok = false, error = "KML: кольцо полигона содержит меньше 3 точек")
                for (ring in rings) for (p in ring) {
                    minLat = min(minLat, p.lat); maxLat = max(maxLat, p.lat)
                    minLon = min(minLon, p.lon); maxLon = max(maxLon, p.lon)
                }
                polygons += rings
            }
        } catch (t: Throwable) {
            return ZoneParseResult(ok = false, error = "KML: ${t.message ?: "ошибка геометрии"}")
        }
        val data = kmlData(doc)
        val layerName = kmlLayerName(doc)
        val category = data.entries.firstNotNullOfOrNull { (k, v) -> if (k in typeKeys) ZoneCategory.fromText(v) else null }
            ?: kmlFirstColor(doc)?.let { ZoneCategory.fromKmlColor(it) }
            ?: ZoneCategory.default()
        val actualDate = data.entries.firstNotNullOfOrNull { (k, v) -> if (k in dateKeys) v else null } ?: ""
        val source = data.entries.firstNotNullOfOrNull { (k, v) -> if (k in sourceKeys) v else null } ?: ""
        val bounds = if (minLat.isFinite() && minLon.isFinite()) LayerBounds(minLat, minLon, maxLat, maxLon) else null
        return ZoneParseResult(
            ok = true,
            geometry = ZoneGeometry(polygons = polygons),
            meta = ZoneImportMeta(layerName = layerName, category = category, actualDate = actualDate, source = source),
            bounds = bounds,
            featureCount = polygons.size,
            info = "KML: полигонов ${polygons.size} · тип ${ZoneCategory.label(category)}",
        )
    }

    private fun parseCoordinates(text: String): List<LatLon> {
        val tuples = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val out = mutableListOf<LatLon>()
        for (tuple in tuples) {
            val parts = tuple.split(',')
            if (parts.size < 2) error("KML: координата «$tuple» должна содержать lon,lat[,alt]")
            val lon = parts[0].toDoubleOrNull() ?: error("KML: долгота «${parts[0]}» не число")
            val lat = parts[1].toDoubleOrNull() ?: error("KML: широта «${parts[1]}» не число")
            if (!lon.isFinite() || !lat.isFinite()) error("KML: NaN/Inf в координатах")
            if (lon < -180.0 || lon > 180.0) error("KML: долгота $lon вне [-180;180] (порядок lon/lat)")
            if (lat < -90.0 || lat > 90.0) error("KML: широта $lat вне [-90;90] (порядок lon/lat)")
            out += LatLon(lat, lon)
        }
        return out
    }

    private fun kmlData(doc: org.w3c.dom.Document): Map<String, String> {
        val map = mutableMapOf<String, String>()
        for (data in doc.getElementsByTagNameNS("*", "Data").toList()) {
            val name = data.attributes?.getNamedItem("name")?.nodeValue?.lowercase() ?: continue
            val value = data.childrenByLocal("value").firstOrNull()?.textContent?.trim()
                ?: data.textContent?.trim() ?: ""
            if (value.isNotEmpty()) map[name] = value
        }
        for (data in doc.getElementsByTagNameNS("*", "SimpleData").toList()) {
            val name = data.attributes?.getNamedItem("name")?.nodeValue?.lowercase() ?: continue
            val value = data.textContent?.trim() ?: ""
            if (value.isNotEmpty()) map[name] = value
        }
        return map
    }

    private fun kmlLayerName(doc: org.w3c.dom.Document): String? {
        val docs = doc.getElementsByTagNameNS("*", "Document").toList()
        val folders = doc.getElementsByTagNameNS("*", "Folder").toList()
        val placemarks = doc.getElementsByTagNameNS("*", "Placemark").toList()
        return docs.firstOrNull()?.childrenByLocal("name")?.firstOrNull()?.textContent?.trim()?.takeIf { it.isNotEmpty() }
            ?: folders.firstOrNull()?.childrenByLocal("name")?.firstOrNull()?.textContent?.trim()?.takeIf { it.isNotEmpty() }
            ?: placemarks.firstOrNull()?.childrenByLocal("name")?.firstOrNull()?.textContent?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun kmlFirstColor(doc: org.w3c.dom.Document): String? {
        val styles = doc.getElementsByTagNameNS("*", "PolyStyle").toList()
        for (style in styles) style.childrenByLocal("color").firstOrNull()?.textContent?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        val line = doc.getElementsByTagNameNS("*", "LineStyle").toList()
        for (style in line) style.childrenByLocal("color").firstOrNull()?.textContent?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        return null
    }

    private fun boundsOf(polygons: List<List<List<LatLon>>>): LayerBounds? {
        var minLat = Double.POSITIVE_INFINITY
        var maxLat = Double.NEGATIVE_INFINITY
        var minLon = Double.POSITIVE_INFINITY
        var maxLon = Double.NEGATIVE_INFINITY
        for (poly in polygons) for (ring in poly) for (p in ring) {
            minLat = min(minLat, p.lat); maxLat = max(maxLat, p.lat)
            minLon = min(minLon, p.lon); maxLon = max(maxLon, p.lon)
        }
        return if (minLat.isFinite() && minLon.isFinite()) LayerBounds(minLat, minLon, maxLat, maxLon) else null
    }

    private fun NodeList.toList(): List<Element> =
        (0 until length).mapNotNull { item(it) as? Element }

    private fun Element.childrenByLocal(local: String): List<Element> {
        val out = mutableListOf<Element>()
        for (i in 0 until childNodes.length) {
            val e = childNodes.item(i) as? Element ?: continue
            if (e.localName == local || e.nodeName.substringAfter(':') == local) out += e
        }
        return out
    }

    private fun Element.descendantsByLocal(local: String): List<Element> =
        getElementsByTagNameNS("*", local).toList()
}
