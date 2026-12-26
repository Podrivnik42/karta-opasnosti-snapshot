package ru.kartaopasnosti.ui.map

import android.content.res.AssetManager
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Географическая точка в градусах WGS 84. Долгота может быть больше 180° у Чукотки. */
data class LonLat(val lon: Double, val lat: Double)

/** Регион в исходных координатах GeoJSON: список полигонов, каждый — список колец. */
data class GeoRegion(
    val code: String,
    val name: String,
    val polygons: List<List<List<LonLat>>>,
    /** false — территория показана на карте, но не участвует в мониторинге/тревогах. */
    val monitored: Boolean = true,
)

/** Проверенная геометрия всех регионов из regions.json. */
data class GeoMapData(val regions: List<GeoRegion>)

@Serializable
private data class RawCollection(val features: List<RawFeature>)

@Serializable
private data class RawFeature(
    val properties: RawProperties,
    val geometry: RawGeometry,
)

@Serializable
private data class RawProperties(
    val code: String,
    val name: String,
    val monitored: Boolean = true,
)

@Serializable
private data class RawGeometry(
    val type: String,
    val coordinates: List<List<List<List<Double>>>>,
)

/**
 * Декодер встроенного assets/regions.json. Формат — FeatureCollection
 * с геометрией MultiPolygon; координаты колец заданы парами [долгота, широта].
 */
object RegionGeoJsonCodec {
    private val json = Json { ignoreUnknownKeys = true }

    fun decode(text: String): GeoMapData {
        val raw = try {
            json.decodeFromString(RawCollection.serializer(), text)
        } catch (error: Exception) {
            throw IllegalArgumentException("Не удалось прочитать regions.json: ${error.message}", error)
        }
        if (raw.features.isEmpty()) throw IllegalArgumentException("regions.json не содержит регионов")

        val seen = HashSet<String>()
        val regions = raw.features.mapIndexed { index, feature ->
            val code = feature.properties.code.trim()
            val name = feature.properties.name.trim()
            require(code.isNotEmpty() && name.isNotEmpty()) { "Регион №${index + 1} без кода или названия" }
            require(seen.add(code)) { "Код региона $code повторяется в regions.json" }
            require(feature.geometry.type == "MultiPolygon") {
                "Регион $code: ожидалась геометрия MultiPolygon"
            }
            require(feature.geometry.coordinates.isNotEmpty()) { "Регион $code не содержит полигонов" }

            val polygons = feature.geometry.coordinates.mapIndexed { polygonIndex, polygon ->
                require(polygon.isNotEmpty()) { "Регион $code, полигон №${polygonIndex + 1}: нет колец" }
                polygon.mapIndexed { ringIndex, ring ->
                    require(ring.size >= 4) {
                        "Регион $code, кольцо ${ringIndex + 1}: нужно не менее четырёх точек"
                    }
                    val points = ring.map { coordinate ->
                        require(coordinate.size == 2) {
                            "Регион $code: координата должна содержать долготу и широту"
                        }
                        val lon = coordinate[0]
                        val lat = coordinate[1]
                        require(lon.isFinite() && lat.isFinite()) { "Регион $code: нечисловая координата" }
                        require(lat in -90.0..90.0) { "Регион $code: широта вне диапазона" }
                        LonLat(lon, lat)
                    }
                    require(points.first() == points.last()) {
                        "Регион $code: кольцо GeoJSON должно быть замкнуто"
                    }
                    points
                }
            }
            GeoRegion(
                code = code,
                name = name,
                polygons = polygons,
                monitored = feature.properties.monitored,
            )
        }
        return GeoMapData(regions)
    }
}

/** Точка в плоских координатах проекции; ось Y направлена вверх. */
data class MapPoint(val x: Double, val y: Double)

/** Прямоугольные границы в координатах проекции. */
data class MapBounds(
    val minX: Double,
    val minY: Double,
    val maxX: Double,
    val maxY: Double,
) {
    val width: Double get() = maxX - minX
    val height: Double get() = maxY - minY
    val centerX: Double get() = (minX + maxX) / 2.0
    val centerY: Double get() = (minY + maxY) / 2.0
}

/** Полигон после проекции: кольца хранятся как последовательности x,y,x,y,… */
data class ProjectedPolygon(
    val rings: List<FloatArray>,
    /** Центроид внешнего кольца — точка подписи отдельной островной части. */
    val labelPoint: MapPoint = MapPoint(0.0, 0.0),
    /** Площадь внешнего кольца в координатах проекции (для веса группы островов). */
    val area: Double = 0.0,
)

/** Готовый к отрисовке регион в координатах проекции. */
data class RegionShape(
    val code: String,
    val name: String,
    val polygons: List<ProjectedPolygon>,
    val bounds: MapBounds,
    /** Точка для подписи: взвешенный центр крупнейшего внешнего кольца. */
    val labelPoint: MapPoint,
    /** Отсутствие поля monitored в старом regions.json трактуется как true. */
    val monitored: Boolean = true,
)

/** Проецированная карта России и её общие границы. */
data class WorldMap(
    val regions: List<RegionShape>,
    val bounds: MapBounds,
    /** Спроецированный контур государственной границы РФ; рисуется отдельно поверх регионов. */
    val rfBorder: RfBorderShape? = null,
) {
    private val byCode: Map<String, RegionShape> = regions.associateBy { it.code }

    fun region(code: String): RegionShape? = byCode[code]
}

/**
 * Равновеликая коническая проекция Альбера для обзора России.
 * Параметры совпадают с рекомендованными для исходного набора границ:
 * центральный меридиан 100° в. д., широты начала 56°, стандартные 50° и 70°.
 */
object AlbersRussia {
    private const val LATITUDE_OF_ORIGIN = 56.0
    private const val CENTRAL_MERIDIAN = 100.0
    private const val STANDARD_PARALLEL_1 = 50.0
    private const val STANDARD_PARALLEL_2 = 70.0

    private val n: Double
    private val c: Double
    private val rho0: Double

    init {
        val phi1 = Math.toRadians(STANDARD_PARALLEL_1)
        val phi2 = Math.toRadians(STANDARD_PARALLEL_2)
        val phi0 = Math.toRadians(LATITUDE_OF_ORIGIN)
        n = (sin(phi1) + sin(phi2)) / 2.0
        c = cos(phi1) * cos(phi1) + 2.0 * n * sin(phi1)
        rho0 = sqrt(c - 2.0 * n * sin(phi0)) / n
    }

    /** Проецирует долготу и широту (в градусах) в декартовы координаты. */
    fun project(lon: Double, lat: Double): MapPoint {
        val phi = Math.toRadians(lat.coerceIn(-89.9, 89.9))
        val theta = n * Math.toRadians(lon - CENTRAL_MERIDIAN)
        val rho = sqrt((c - 2.0 * n * sin(phi)).coerceAtLeast(0.0)) / n
        return MapPoint(
            x = rho * sin(theta),
            y = rho0 - rho * cos(theta),
        )
    }
}

/** Преобразует географические полигоны в проецированные, вычисляет границы и центры подписей. */
object RegionGeometry {
    fun project(map: GeoMapData): WorldMap {
        require(map.regions.isNotEmpty()) { "Нет регионов для отрисовки" }

        val regions = map.regions.map { region ->
            val projectedPolygons = ArrayList<ProjectedPolygon>(region.polygons.size)
            var minX = Double.POSITIVE_INFINITY
            var minY = Double.POSITIVE_INFINITY
            var maxX = Double.NEGATIVE_INFINITY
            var maxY = Double.NEGATIVE_INFINITY
            var bestArea = -1.0
            var label = MapPoint(0.0, 0.0)

            region.polygons.forEach { polygon ->
                val projectedRings = ArrayList<FloatArray>(polygon.size)
                var outerXs: DoubleArray? = null
                var outerYs: DoubleArray? = null
                polygon.forEachIndexed { ringIndex, ring ->
                    val coords = FloatArray(ring.size * 2)
                    val xs = DoubleArray(ring.size)
                    val ys = DoubleArray(ring.size)
                    ring.forEachIndexed { index, point ->
                        val projected = AlbersRussia.project(point.lon, point.lat)
                        xs[index] = projected.x
                        ys[index] = projected.y
                        coords[index * 2] = projected.x.toFloat()
                        coords[index * 2 + 1] = projected.y.toFloat()
                        if (projected.x < minX) minX = projected.x
                        if (projected.x > maxX) maxX = projected.x
                        if (projected.y < minY) minY = projected.y
                        if (projected.y > maxY) maxY = projected.y
                    }
                    projectedRings += coords
                    if (ringIndex == 0) {
                        outerXs = xs
                        outerYs = ys
                    }
                }
                // Внешнее кольцо — первое; по нему ищем центр самой крупной части региона.
                val (area, centroid) = polygonCentroid(
                    outerXs?.toList() ?: emptyList(),
                    outerYs?.toList() ?: emptyList(),
                )
                projectedPolygons += ProjectedPolygon(
                    rings = projectedRings,
                    labelPoint = centroid,
                    area = abs(area),
                )
                if (abs(area) > bestArea) {
                    bestArea = abs(area)
                    label = centroid
                }
            }
            RegionShape(
                code = region.code,
                name = region.name,
                polygons = projectedPolygons,
                bounds = MapBounds(minX, minY, maxX, maxY),
                labelPoint = label,
                monitored = region.monitored,
            )
        }
        require(regions.all { it.bounds.width.isFinite() && it.bounds.height.isFinite() }) {
            "Некорректные границы регионов"
        }
        val bounds = MapBounds(
            minX = regions.minOf { it.bounds.minX },
            minY = regions.minOf { it.bounds.minY },
            maxX = regions.maxOf { it.bounds.maxX },
            maxY = regions.maxOf { it.bounds.maxY },
        )
        return WorldMap(regions = regions, bounds = bounds)
    }

    /** Центроид внешнего кольца по формуле шнуровки; возвращает (удвоенная площадь, точка). */
    private fun polygonCentroid(xs: List<Double>, ys: List<Double>): Pair<Double, MapPoint> {
        if (xs.size < 4) return Pair(0.0, MapPoint(xs.average(), ys.average()))
        var twiceArea = 0.0
        var cx = 0.0
        var cy = 0.0
        val n = xs.size - 1
        for (i in 0 until n) {
            val j = (i + 1) % n
            val cross = xs[i] * ys[j] - xs[j] * ys[i]
            twiceArea += cross
            cx += (xs[i] + xs[j]) * cross
            cy += (ys[i] + ys[j]) * cross
        }
        if (abs(twiceArea) < 1e-18) {
            return Pair(0.0, MapPoint(xs.average(), ys.average()))
        }
        return Pair(twiceArea, MapPoint(cx / (3.0 * twiceArea), cy / (3.0 * twiceArea)))
    }
}

/** Загрузчик геометрии из APK-ресурса assets/regions.json. */
object RegionAssetLoader {
    const val ASSET_NAME = "regions.json"

    fun load(assets: AssetManager): WorldMap {
        val text = assets.open(ASSET_NAME).bufferedReader(Charsets.UTF_8).use { it.readText() }
        val world = RegionGeometry.project(RegionGeoJsonCodec.decode(text))
        return world.copy(rfBorder = RfBorderAssetLoader.load(assets))
    }
}
