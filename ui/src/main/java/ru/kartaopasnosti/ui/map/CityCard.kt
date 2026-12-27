package ru.kartaopasnosti.ui.map

import android.content.res.AssetManager
import java.util.Locale
import java.time.Instant
import java.time.format.DateTimeFormatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import ru.kartaopasnosti.data.model.ActiveDanger
import ru.kartaopasnosti.ui.theme.DangerColors

data class CityTapTarget(val name: String, val lat: Double, val lon: Double)

/** Д-10 метрика для APK: ближайшая точка контура РФ—Украина + haversine. */
class UkraineBorder(private val segments: List<DoubleArray>) {
    fun distanceKm(lat: Double, lon: Double): Double {
        val cosLat = kotlin.math.cos(Math.toRadians(lat)).coerceAtLeast(1e-6)
        var best = Double.MAX_VALUE
        for (s in segments) {
            val ax = (s[0] - lon) * cosLat; val ay = s[1] - lat
            val bx = (s[2] - lon) * cosLat; val by = s[3] - lat
            val dx = bx - ax; val dy = by - ay
            val l2 = dx * dx + dy * dy
            val t = if (l2 == 0.0) 0.0 else (-(ax * dx + ay * dy) / l2).coerceIn(0.0, 1.0)
            val qx = ax + t * dx; val qy = ay + t * dy
            val km = haversineKm(lat, lon, lat + qy, lon + qx / cosLat)
            if (km < best) best = km
        }
        return kotlin.math.round(best * 100.0) / 100.0
    }
}

private fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val p1 = Math.toRadians(lat1); val p2 = Math.toRadians(lat2)
    val dp = Math.toRadians(lat2 - lat1); val dl = Math.toRadians(lon2 - lon1)
    val a = kotlin.math.sin(dp / 2).let { it * it } + kotlin.math.cos(p1) * kotlin.math.cos(p2) * kotlin.math.sin(dl / 2).let { it * it }
    return 2.0 * 6371.0088 * kotlin.math.asin(kotlin.math.min(1.0, kotlin.math.sqrt(a)))
}

fun borderZoneForDistance(km: Double): String = when {
    km <= 100.0 -> "0-100"
    km <= 500.0 -> "100-500"
    km <= 1000.0 -> "500-1000"
    else -> ">1000"
}

@Serializable
private data class RawUkraineBorder(val segments: List<List<Double>>)

object UkraineBorderAssetLoader {
    const val ASSET_NAME = "russia-ukraine-border.json"
    private val json = Json { ignoreUnknownKeys = true }
    fun decode(text: String): UkraineBorder {
        val raw = json.decodeFromString(RawUkraineBorder.serializer(), text)
        return UkraineBorder(raw.segments.map { it.toDoubleArray() })
    }

    fun load(assets: AssetManager): UkraineBorder =
        decode(assets.open(ASSET_NAME).bufferedReader(Charsets.UTF_8).use { it.readText() })
}

data class CityCardData(
    val name: String,
    val regionName: String?,
    val tier: Int?,
    val typeLabel: String,
    val population: Int?,
    val lat: Double,
    val lon: Double,
    val distanceKm: Double?,
    val borderZone: String?,
    val routes: List<String>,
    val activeEvents: Int,
    val elevation: Int? = null,
    val utmText: String = "",
    val boundaryConditional: Boolean = false,
    val riverName: String? = null,
    val areaLabel: String = "—",
)

fun activeEventsCountForCity(name: String, active: List<ActiveDanger>, hotPoints: List<CityHotPoint>): Int {
    val hot = hotPoints.firstOrNull { it.name.equals(name, ignoreCase = true) || it.aliases.any { a -> a.equals(name, ignoreCase = true) } }
    val names = buildSet {
        add(name.trim().lowercase(Locale.ROOT))
        hot?.aliases?.forEach { add(it.trim().lowercase(Locale.ROOT)) }
    }
    return active.count { it.place?.trim()?.lowercase(Locale.ROOT) in names }
}

fun buildCityCard(
    name: String,
    lat: Double,
    lon: Double,
    directory: CityDirectory?,
    world: WorldMap?,
    roads: FederalRoads?,
    border: UkraineBorder?,
    active: List<ActiveDanger>,
    hotPoints: List<CityHotPoint>,
    boundaries: CityBoundaries? = null,
    rivers: Rivers? = null,
): CityCardData {
    val dir = directory?.findByName(name)
    val probe = dir ?: DirectoryCity(name, lat, lon)
    val (regionCode, regionName) = regionNameForCity(probe, world)
    val distance = border?.distanceKm(lat, lon)
    return CityCardData(
        name = name,
        regionName = if (regionCode == null) null else regionName,
        tier = dir?.tier,
        typeLabel = dir?.typeLabel() ?: "населённый пункт",
        population = dir?.population,
        lat = lat,
        lon = lon,
        distanceKm = distance,
        borderZone = distance?.let(::borderZoneForDistance),
        routes = routesForCity(name, roads),
        activeEvents = activeEventsCountForCity(name, active, hotPoints),
        elevation = dir?.elevation,
        utmText = wgs84ToUtm(lat, lon).text(),
        boundaryConditional = boundaries?.isConditional(name, lat, lon) == true,
        riverName = riverForCity(rivers, lat, lon),
        areaLabel = "—",
    )
}

@Composable
fun CityCardOverlay(
    data: CityCardData,
    onClose: () -> Unit,
    onEventsClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onClose)
    Column(
        modifier = modifier
            .padding(16.dp)
            .widthIn(max = 360.dp)
            .fillMaxWidth()
            .heightIn(max = 560.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(DangerColors.Panel.copy(alpha = 0.97f))
            .border(1.dp, DangerColors.BorderBright.copy(alpha = 0.6f), RoundedCornerShape(18.dp))
            .clickable(enabled = true, onClick = {})
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(data.name, color = DangerColors.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            IconButton(onClick = onClose, modifier = Modifier.padding(0.dp)) {
                Icon(Icons.Filled.Close, contentDescription = "Закрыть карточку", tint = DangerColors.TextSecondary)
            }
        }
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
        CardRow("Регион", data.regionName ?: "—")
        CardRow("Эшелон", data.tier?.let { it.toString() } ?: "—")
        CardRow("Тип НП", data.typeLabel)
        CardRow("Население", data.population?.let { String.format(Locale.ROOT, "%,d", it).replace(',', ' ') } ?: "—")
        CardRow("Координаты", String.format(Locale.ROOT, "%.4f, %.4f", data.lat, data.lon))
        CardRow("Плоские координаты (UTM)", data.utmText)
        CardRow("Высота", data.elevation?.let { "~$it м н.у.м." } ?: "—")
        CardRow(
            "До границы с Украиной",
            data.distanceKm?.let { String.format(Locale.ROOT, "%.2f км", it) } ?: "—",
        )
        CardRow("Зона", data.borderZone ?: "—")
        CardRow("Трассы", data.routes.takeIf { it.isNotEmpty() }?.joinToString(", ") ?: "—")
        CardRow("Река", data.riverName ?: "—")
        CardRow("Площадь", data.areaLabel)
        if (data.boundaryConditional) {
            Text(
                "Граница условная (в OSM не нанесена)",
                color = DangerColors.TextMuted,
                fontSize = 11.5.sp,
                lineHeight = 15.sp,
                modifier = Modifier.padding(vertical = 3.dp),
            )
        }
        if (data.activeEvents > 0) {
            Spacer(Modifier.padding(top = 4.dp))
            Text(
                "События: ${data.activeEvents}",
                color = DangerColors.Accent,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable(onClick = onEventsClick).padding(vertical = 6.dp),
            )
        }
        }
    }
}

@Composable
private fun CardRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(label, color = DangerColors.TextMuted, fontSize = 11.5.sp, modifier = Modifier.width(150.dp))
        Text(value, color = DangerColors.TextPrimary, fontSize = 11.5.sp, lineHeight = 15.sp, modifier = Modifier.weight(1f))
    }
}
