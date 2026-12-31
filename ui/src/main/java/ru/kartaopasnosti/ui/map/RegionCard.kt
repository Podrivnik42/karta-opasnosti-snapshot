package ru.kartaopasnosti.ui.map

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.kartaopasnosti.data.model.DangerEvent
import ru.kartaopasnosti.data.model.DangerType
import ru.kartaopasnosti.data.model.EarlySignal
import ru.kartaopasnosti.data.model.EarlySignalType
import ru.kartaopasnosti.data.model.EventKind
import ru.kartaopasnosti.data.model.hasOfficialConfirmation
import ru.kartaopasnosti.ui.components.ScrollableSheet
import ru.kartaopasnosti.ui.theme.DangerColors
import java.util.Locale
import kotlin.math.abs

/** Р-27.3: жёлтая подсветка административной границы выбранного карточкой региона. */
val RegionCardBoundaryYellow: Color = Color(0xFFFFD54A)
const val REGION_CARD_WINDOW_24_HOURS_MS: Long = 24L * 60 * 60 * 1000
const val REGION_CARD_WINDOW_48_HOURS_MS: Long = 48L * 60 * 60 * 1000

data class RegionLabelHit(val code: String, val rect: LabelRect)

class RegionLabelHitRegistry {
    var hits: List<RegionLabelHit> = emptyList()
    fun hit(x: Float, y: Float): RegionLabelHit? = hits.lastOrNull { h ->
        x >= h.rect.left && x <= h.rect.right && y >= h.rect.top && y <= h.rect.bottom
    }
}

/** Счётчики трёх требуемых типов: БПЛА / воздушная / ракетная. */
data class RegionDangerCounts(
    val drone: Int = 0,
    val air: Int = 0,
    val missile: Int = 0,
) {
    val total: Int get() = drone + air + missile
    operator fun plus(other: RegionDangerCounts) = RegionDangerCounts(
        drone + other.drone, air + other.air, missile + other.missile,
    )
}

data class RegionPeriodAggregate(
    val active: RegionDangerCounts = RegionDangerCounts(),
    val early: RegionDangerCounts = RegionDangerCounts(),
    val confirmed: RegionDangerCounts = RegionDangerCounts(),
)

data class RegionSettlementRow(
    val name: String,
    val active24: Int = 0,
    val active48: Int = 0,
    val early24: Int = 0,
    val early48: Int = 0,
    val confirmed24: Int = 0,
    val confirmed48: Int = 0,
    /** Расстояние именно этого НП до украинского участка границы; null — НП не найден в справочнике. */
    val distanceKm: Double? = null,
    /** Зона удалённости именно этого НП; у строк одного региона зоны могут различаться. */
    val borderZone: String? = null,
) {
    val total24: Int get() = active24 + early24 + confirmed24
    val total48: Int get() = active48 + early48 + confirmed48
    operator fun plus(other: RegionSettlementRow) = RegionSettlementRow(
        name = name,
        active24 = active24 + other.active24, active48 = active48 + other.active48,
        early24 = early24 + other.early24, early48 = early48 + other.early48,
        confirmed24 = confirmed24 + other.confirmed24, confirmed48 = confirmed48 + other.confirmed48,
        distanceKm = distanceKm ?: other.distanceKm,
        borderZone = borderZone ?: other.borderZone,
    )
}

data class RegionCardData(
    val code: String,
    val name: String,
    val aggregate24: RegionPeriodAggregate,
    val aggregate48: RegionPeriodAggregate,
    val settlements: List<RegionSettlementRow>,
    /** Зона наихудшего (ближайшего к Украине) НП региона, не усреднение и не центр субъекта. */
    val borderZone: String? = null,
    val nearestSettlement: String? = null,
    val nearestSettlementKm: Double? = null,
)

/** Результат пространственного расчёта зоны региона по полному справочнику НП. */
data class RegionBorderContext(
    val borderZone: String?,
    val nearestSettlement: String?,
    val nearestSettlementKm: Double?,
    /** lower-case имя НП → расстояние до украинского участка границы (минимум при одноимённых НП). */
    val placeDistancesKm: Map<String, Double>,
)

private fun normalizedPlaceKey(name: String): String = name.trim().lowercase(Locale.ROOT)

/**
 * Р-27.3-доп: зона региона = ЗОНА БЛИЖАЙШЕГО К УКРАИНЕ НП (наихудший случай).
 * Берём полный справочник НП, пространственно принадлежащих контуру субъекта;
 * это не зона областного центра и не среднее по региону. Для каждой строки
 * карточки сохраняется собственное расстояние/зона её НП.
 */
fun buildRegionBorderContext(
    region: RegionShape,
    directory: CityDirectory,
    border: UkraineBorder,
    hotPoints: List<CityHotPoint> = emptyList(),
): RegionBorderContext? {
    return buildRegionBorderContext(region, directory.cities, { city ->
        border.distanceKm(city.lat, city.lon)
    }, hotPoints)
}

internal fun buildRegionBorderContext(
    region: RegionShape,
    cities: List<DirectoryCity>,
    distanceKm: (DirectoryCity) -> Double?,
    hotPoints: List<CityHotPoint> = emptyList(),
): RegionBorderContext? {
    // Событийные НП (cities-hot-points) могут отсутствовать в полном справочнике
    // (пример live: Красногвардейское Белгородской обл.). Добавляем только точки
    // своего региона, чтобы и такая строка получила собственную дистанцию/зону.
    val ownHotPoints = hotPoints.asSequence()
        .filter { it.regionCode.equals(region.code, ignoreCase = true) }
        .map { DirectoryCity(it.name, it.lat, it.lon) }
        .toList()
    val allCities = if (ownHotPoints.isEmpty()) cities else cities + ownHotPoints
    var nearestName: String? = null
    var nearestKm: Double? = null
    val placeDistances = HashMap<String, Double>()
    allCities.forEach { city ->
        val projected = AlbersRussia.project(city.lon, city.lat)
        if (projected.x < region.bounds.minX || projected.x > region.bounds.maxX ||
            projected.y < region.bounds.minY || projected.y > region.bounds.maxY
        ) return@forEach
        if (!pointInProjectedRegion(projected, region)) return@forEach
        val km = distanceKm(city)?.takeIf { it.isFinite() && it >= 0.0 } ?: return@forEach
        val key = normalizedPlaceKey(city.name)
        val previous = placeDistances[key]
        if (previous == null || km < previous) placeDistances[key] = km
        if (nearestKm == null || km < nearestKm!!) {
            nearestKm = km
            nearestName = city.name
        }
    }
    val minimum = nearestKm ?: return null
    return RegionBorderContext(
        borderZone = borderZoneForDistance(minimum),
        nearestSettlement = nearestName,
        nearestSettlementKm = minimum,
        placeDistancesKm = placeDistances,
    )
}

private fun dangerBucket(type: DangerType): Int = when (type) {
    DangerType.DRONE -> 0
    DangerType.AIR, DangerType.AVIATION -> 1
    DangerType.MISSILE -> 2
}

private fun earlyBucket(type: EarlySignalType): Int? = when (type) {
    EarlySignalType.DRONE, EarlySignalType.FPV -> 0
    EarlySignalType.AVIATION -> 1
    EarlySignalType.MISSILE -> 2
    EarlySignalType.RECON -> null // вне трёх требуемых колонок агрегата
}

private fun RegionDangerCounts.plusBucket(bucket: Int): RegionDangerCounts = when (bucket) {
    0 -> copy(drone = drone + 1)
    1 -> copy(air = air + 1)
    else -> copy(missile = missile + 1)
}

private fun dangerCounts(events: List<DangerEvent>, from: Long, to: Long): RegionDangerCounts {
    var out = RegionDangerCounts()
    events.forEach { e ->
        if (e.kind == EventKind.ALERT && e.occurredAt in from..to) {
            out = out.plusBucket(dangerBucket(e.dangerType))
        }
    }
    return out
}

private fun earlyCounts(
    early: List<EarlySignal>, from: Long, to: Long, confirmed: Boolean,
): RegionDangerCounts {
    var out = RegionDangerCounts()
    early.forEach { s ->
        if (s.firstAt in from..to && s.hasOfficialConfirmation() == confirmed) {
            earlyBucket(s.type)?.let { out = out.plusBucket(it) }
        }
    }
    return out
}

private fun settlementCounts(
    events: List<DangerEvent>, early: List<EarlySignal>, now: Long,
    borderContext: RegionBorderContext? = null,
): List<RegionSettlementRow> {
    val rows = LinkedHashMap<String, RegionSettlementRow>()
    fun nameOf(place: String?): String = place?.trim()?.takeIf { it.isNotEmpty() } ?: "Без привязки к НП"
    fun row(name: String) = rows.getOrPut(name) { RegionSettlementRow(name) }
    val from24 = now - REGION_CARD_WINDOW_24_HOURS_MS
    val from48 = now - REGION_CARD_WINDOW_48_HOURS_MS
    events.forEach { e ->
        if (e.kind != EventKind.ALERT || e.occurredAt !in from48..now) return@forEach
        val name = nameOf(e.place)
        var r = row(name)
        if (e.occurredAt >= from24) r = r.copy(active24 = r.active24 + 1)
        r = r.copy(active48 = r.active48 + 1)
        rows[name] = r
    }
    early.forEach { s ->
        if (s.firstAt !in from48..now) return@forEach
        if (earlyBucket(s.type) == null) return@forEach
        val name = nameOf(s.place)
        var r = row(name)
        val confirmed = s.hasOfficialConfirmation()
        if (confirmed) {
            if (s.firstAt >= from24) r = r.copy(confirmed24 = r.confirmed24 + 1)
            r = r.copy(confirmed48 = r.confirmed48 + 1)
        } else {
            if (s.firstAt >= from24) r = r.copy(early24 = r.early24 + 1)
            r = r.copy(early48 = r.early48 + 1)
        }
        rows[name] = r
    }
    return rows.values.filter { it.total48 > 0 }
        .map { row ->
            val km = borderContext?.placeDistancesKm?.get(normalizedPlaceKey(row.name))
            row.copy(distanceKm = km, borderZone = km?.let(::borderZoneForDistance))
        }
        // Дополнение владельца: от ближних к Украине НП к дальним. Не по алфавиту.
        // Строки без найденного НП/расстояния не выдумываем: они в конце, далее прежний порядок.
        .sortedWith(compareBy<RegionSettlementRow> { it.distanceKm ?: Double.POSITIVE_INFINITY }
            .thenByDescending { it.total48 }
            .thenByDescending { it.total24 }.thenBy { it.name.lowercase(Locale.ROOT) })
}

/** Чистый агрегатор карточки: окна 24/48 ч, три статуса × три типа, затем разбивка по НП. */
fun buildRegionCardData(
    code: String,
    name: String,
    events: List<DangerEvent>,
    earlySignals: List<EarlySignal>,
    now: Long,
    borderContext: RegionBorderContext? = null,
): RegionCardData {
    val from24 = now - REGION_CARD_WINDOW_24_HOURS_MS
    val from48 = now - REGION_CARD_WINDOW_48_HOURS_MS
    fun aggregate(from: Long) = RegionPeriodAggregate(
        active = dangerCounts(events, from, now),
        early = earlyCounts(earlySignals, from, now, confirmed = false),
        confirmed = earlyCounts(earlySignals, from, now, confirmed = true),
    )
    return RegionCardData(
        code = code, name = name,
        aggregate24 = aggregate(from24), aggregate48 = aggregate(from48),
        settlements = settlementCounts(events, earlySignals, now, borderContext),
        borderZone = borderContext?.borderZone,
        nearestSettlement = borderContext?.nearestSettlement,
        nearestSettlementKm = borderContext?.nearestSettlementKm,
    )
}

/** Точка внутри внешнего кольца и вне отверстий (projected x,y). */
fun pointInProjectedRegion(point: MapPoint, region: RegionShape): Boolean {
    fun inRing(ring: FloatArray): Boolean {
        if (ring.size < 6) return false
        var inside = false
        var i = 0
        var j = ring.size - 2
        while (i + 1 < ring.size) {
            val xi = ring[i].toDouble(); val yi = ring[i + 1].toDouble()
            val xj = ring[j].toDouble(); val yj = ring[j + 1].toDouble()
            if (((yi > point.y) != (yj > point.y)) &&
                (point.x < (xj - xi) * (point.y - yi) / (yj - yi) + xi)
            ) inside = !inside
            j = i; i += 2
        }
        return inside
    }
    return region.polygons.any { polygon ->
        polygon.rings.firstOrNull()?.let(::inRing) == true && polygon.rings.drop(1).none(::inRing)
    }
}

/**
 * Приоритет внутри: подпись региона (точная) → smallest containing polygon.
 * Город проверяется РАНЬШЕ этого вызова в DangerMapCanvas (город > регион).
 */
fun hitTestRegion(
    x: Float,
    y: Float,
    world: WorldMap,
    model: MapCameraModel,
    pose: CameraPose,
    labelHits: List<RegionLabelHit> = emptyList(),
): RegionShape? {
    labelHits.lastOrNull { x >= it.rect.left && x <= it.rect.right && y >= it.rect.top && y <= it.rect.bottom }
        ?.let { world.region(it.code)?.let { r -> return r } }
    val p = model.screenToWorld(x, y, pose)
    return world.regions.asSequence()
        .filter { region -> p.x >= region.bounds.minX && p.x <= region.bounds.maxX &&
            p.y >= region.bounds.minY && p.y <= region.bounds.maxY }
        .filter { region -> pointInProjectedRegion(p, region) }
        .minByOrNull { region -> abs(region.bounds.width * region.bounds.height) }
}

@Composable
fun RegionCardOverlay(
    data: RegionCardData,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ScrollableSheet(title = data.name, subtitle = data.borderZone?.let(::regionZoneHeader), onClose = onClose, modifier = modifier, closeContentDescription = "Закрыть карточку региона") {
        SectionCaption("АГРЕГАТ · 24 / 48 Ч")
        listOf(24 to data.aggregate24, 48 to data.aggregate48).forEach { (hours, agg) ->
            Text("$hours ч", color = RegionCardBoundaryYellow, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 5.dp, bottom = 2.dp))
            AggregateRow("Активные", agg.active)
            AggregateRow("Ранние", agg.early)
            AggregateRow("Подтверждённые", agg.confirmed)
        }
        Spacer(Modifier.padding(top = 6.dp))
        SectionCaption("РАЗБИВКА ПО НП")
        if (data.settlements.isEmpty()) {
            Text("Нет данных за 24/48 ч", color = DangerColors.TextMuted, fontSize = 12.sp, modifier = Modifier.padding(vertical = 6.dp))
        } else {
            data.settlements.forEach { row -> SettlementRow(row) }
        }
        Text(
            "Конец списка",
            color = DangerColors.TextMuted,
            fontSize = 10.5.sp,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp),
        )
    }
}

@Composable
private fun SectionCaption(text: String) {
    Text(text, color = DangerColors.TextSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, modifier = Modifier.padding(top = 7.dp, bottom = 3.dp))
}

@Composable
private fun AggregateRow(label: String, counts: RegionDangerCounts) {
    Column(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text("$label · всего ${counts.total}", color = DangerColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Text(
            "БПЛА: ${counts.drone}   ·   Воздушная: ${counts.air}   ·   Ракетная: ${counts.missile}",
            color = DangerColors.TextSecondary, fontSize = 11.5.sp, lineHeight = 15.sp,
        )
    }
}

/** Короткая запись зоны для заголовка: «в зоне 0–100 км». */
fun regionZoneHeader(zone: String): String = "в зоне ${regionZoneSpan(zone)} км"

fun regionZoneSpan(zone: String): String = when (zone) {
    "0-100" -> "0–100"
    "100-500" -> "100–500"
    "500-1000" -> "500–1000"
    ">1000" -> ">1000"
    else -> zone
}

@Composable
private fun SettlementRow(row: RegionSettlementRow) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 4.dp)
            .background(DangerColors.PanelElevated.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text(
                row.name, color = DangerColors.TextPrimary, fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f),
            )
            if (row.borderZone != null) {
                Text(
                    "${row.distanceKm?.let { "${Math.round(it)} км · " }.orEmpty()}${regionZoneHeader(row.borderZone)}",
                    color = RegionCardBoundaryYellow, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold,
                )
            }
        }
        Text(
            "24 ч: ${row.total24} (активные ${row.active24} · ранние ${row.early24} · подтверждённые ${row.confirmed24})",
            color = DangerColors.TextSecondary, fontSize = 11.sp, lineHeight = 15.sp,
        )
        Text(
            "48 ч: ${row.total48} (активные ${row.active48} · ранние ${row.early48} · подтверждённые ${row.confirmed48})",
            color = DangerColors.TextSecondary, fontSize = 11.sp, lineHeight = 15.sp,
        )
    }
}
