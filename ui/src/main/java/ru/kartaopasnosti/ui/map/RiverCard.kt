package ru.kartaopasnosti.ui.map

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import ru.kartaopasnosti.data.model.RegionCatalog
import ru.kartaopasnosti.ui.theme.DangerColors
import kotlin.math.cos
import kotlin.math.hypot

data class RiverCardData(
    val name: String,
    val typeLabel: String,
    val classLabel: String,
    val lengthLabel: String,
    val regionsLabel: String,
    val citiesLabel: String,
    val widthLabel: String,
    val navigableLabel: String,
    val waterwayLabel: String,
    val depthLabel: String = "—",
    val speedLabel: String = "—",
)

private fun kmLocal(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val k = cos(Math.toRadians((lat1 + lat2) / 2.0)).coerceAtLeast(0.05)
    return hypot((lon2 - lon1) * k, lat2 - lat1) * 111.195
}

fun citiesOnRiver(river: RiverFeature, directory: CityDirectory?, maxKm: Double = 10.0, limit: Int = 8): List<String> {
    if (directory == null) return emptyList()
    val found = ArrayList<Triple<Int, Double, String>>()
    for (city in directory.cities) {
        var best = maxKm
        for (line in river.rawLines) {
            for (i in 0 until line.size - 1) {
                val ax = (line[i].lon - city.lon) * cos(Math.toRadians(city.lat))
                val ay = line[i].lat - city.lat
                val bx = (line[i + 1].lon - city.lon) * cos(Math.toRadians(city.lat))
                val by = line[i + 1].lat - city.lat
                val dx = bx - ax; val dy = by - ay
                val l2 = dx * dx + dy * dy
                val t = if (l2 == 0.0) 0.0 else (-(ax * dx + ay * dy) / l2).coerceIn(0.0, 1.0)
                val km = hypot(ax + t * dx, ay + t * dy) * 111.195
                if (km < best) best = km
            }
        }
        if (best < maxKm) found += Triple(city.tier, best, city.name)
    }
    // Сначала крупнейшие города (меньший tier), внутри эшелона — ближайшие к линии.
    return found.sortedWith(compareBy<Triple<Int, Double, String>> { it.first }.thenBy { it.second }.thenBy { it.third })
        .map { it.third }.distinct().take(limit)
}

fun regionsForRiver(river: RiverFeature, world: WorldMap?): List<String> {
    if (world == null) return emptyList()
    val codes = LinkedHashSet<String>()
    for (code in world.regions.map { it.code }) {
        val region = world.region(code) ?: continue
        outer@ for (line in river.rawLines) {
            for (point in line) {
                val p = AlbersRussia.project(point.lon, point.lat)
                if (regionContainsPoint(region, p.x, p.y)) {
                    codes += code
                    break@outer
                }
            }
        }
    }
    return codes.map { RegionCatalog.findForFeed(it)?.name ?: world.region(it)?.name ?: it }.sorted()
}

fun buildRiverCard(
    name: String,
    rivers: Rivers?,
    directory: CityDirectory?,
    world: WorldMap?,
): RiverCardData? {
    val river = rivers?.find(name) ?: return null
    val cities = citiesOnRiver(river, directory)
    val regions = regionsForRiver(river, world)
    return RiverCardData(
        name = river.nameRu ?: river.name,
        typeLabel = if (river.major) "столбовая" else "приток",
        classLabel = if (river.major) "1" else "2",
        lengthLabel = "≈ ${Math.round(river.lengthKm)} км (генерализовано)",
        regionsLabel = regions.takeIf { it.isNotEmpty() }?.joinToString(", ") ?: "—",
        citiesLabel = cities.takeIf { it.isNotEmpty() }?.joinToString(", ") ?: "—",
        widthLabel = river.osmWidth?.takeIf { it.isNotBlank() } ?: "—",
        navigableLabel = when (river.navigable) { true -> "Судоходная"; false -> "Несудоходная"; null -> "—" },
        waterwayLabel = river.waterway?.takeIf { it.isNotBlank() } ?: "—",
    )
}

/** Тап по линии реки (не по подписи): ближайший сегмент в пределах tolerancePx. */
fun hitTestRiver(
    rivers: Rivers?,
    model: MapCameraModel?,
    pose: CameraPose?,
    x: Float,
    y: Float,
    tolerancePx: Float = 14f,
): RiverFeature? {
    if (rivers == null || model == null || pose == null) return null
    var best = tolerancePx
    var bestRiver: RiverFeature? = null
    for (river in rivers.rivers) {
        for (line in river.rawLines) {
            if (line.size < 2) continue
            var prev = model.worldToScreen(AlbersRussia.project(line[0].lon, line[0].lat), pose)
            for (i in 1 until line.size) {
                val next = model.worldToScreen(AlbersRussia.project(line[i].lon, line[i].lat), pose)
                val dx = next.x - prev.x; val dy = next.y - prev.y
                val l2 = dx * dx + dy * dy
                val t = if (l2 == 0f) 0f else (((x - prev.x) * dx + (y - prev.y) * dy) / l2).coerceIn(0f, 1f)
                val d = hypot(x - (prev.x + t * dx), y - (prev.y + t * dy))
                if (d < best) {
                    best = d
                    bestRiver = river
                }
                prev = next
            }
        }
    }
    return bestRiver
}

@Composable
fun RiverCardOverlay(data: RiverCardData, onClose: () -> Unit, modifier: Modifier = Modifier) {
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
                Icon(Icons.Filled.Close, contentDescription = "Закрыть карточку реки", tint = DangerColors.TextSecondary)
            }
        }
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
        RiverRow("Тип", data.typeLabel)
        RiverRow("Класс", data.classLabel)
        RiverRow("Протяжённость", data.lengthLabel)
        RiverRow("Регионы", data.regionsLabel)
        RiverRow("Города на реке", data.citiesLabel)
        RiverRow("Ширина", data.widthLabel)
        RiverRow("Судоходность", data.navigableLabel)
        RiverRow("Тип русла", data.waterwayLabel)
        RiverRow("Глубина", data.depthLabel)
        RiverRow("Скорость течения", data.speedLabel)
        }
    }
}

@Composable
private fun RiverRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(label, color = DangerColors.TextMuted, fontSize = 11.5.sp, modifier = Modifier.width(130.dp))
        Text(value, color = DangerColors.TextPrimary, fontSize = 11.5.sp, lineHeight = 15.sp, modifier = Modifier.weight(1f))
    }
}
