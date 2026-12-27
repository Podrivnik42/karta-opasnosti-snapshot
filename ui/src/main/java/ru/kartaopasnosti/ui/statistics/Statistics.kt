package ru.kartaopasnosti.ui.statistics

import android.content.Context
import java.io.File
import java.time.Instant
import java.time.ZoneId
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import ru.kartaopasnosti.data.model.DangerEvent
import ru.kartaopasnosti.data.model.DangerType
import ru.kartaopasnosti.data.model.EventKind
import ru.kartaopasnosti.data.model.BORDER_ZONE_KEYS
import ru.kartaopasnosti.data.model.Corroboration
import ru.kartaopasnosti.ui.map.CityHotPoints
import ru.kartaopasnosti.ui.map.RoadRoute
import ru.kartaopasnosti.ui.roads.RouteThreatPolicy
import ru.kartaopasnosti.ui.regions.regionMatchesSelection

const val STATISTICS_RETENTION_MILLIS = 72L * 3_600_000L

@Serializable
data class StatisticsRecord(
    val received_at: Long,
    val activated_at: String? = null,
    val region_code: String,
    val kind: String,
    val danger_type: String,
    val place: String? = null,
    val source: String? = null,
    val flag: String,
    val border_distance_km: Double? = null,
    val border_zone: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val corroboration: Corroboration? = null,
)

fun DangerEvent.toStatisticsRecord(
    now: Long,
    stale: Boolean,
    latitude: Double? = null,
    longitude: Double? = null,
) = StatisticsRecord(
    received_at = now,
    activated_at = activatedAt,
    region_code = regionCode,
    kind = kind.name,
    danger_type = dangerType.name,
    place = place,
    source = null,
    flag = if (stale) "replay" else "fresh",
    border_distance_km = borderDistanceKm,
    border_zone = borderZone,
    latitude = latitude,
    longitude = longitude,
    corroboration = corroboration,
)

object StatisticsCodec {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    fun encode(record: StatisticsRecord): String = json.encodeToString(record)
    fun decode(text: String): List<StatisticsRecord> =
        text.lineSequence().mapNotNull { line ->
            if (line.isBlank()) null else runCatching { json.decodeFromString<StatisticsRecord>(line) }.getOrNull()
        }.toList()

    fun retain(records: List<StatisticsRecord>, now: Long): List<StatisticsRecord> =
        records.filter { it.received_at >= now - STATISTICS_RETENTION_MILLIS && it.received_at <= now + 60_000L }
}

object StatisticsSession {
    @Volatile var accepted: Long = 0L
    @Volatile var processed: Long = 0L
    fun onAccepted() { accepted++ }
    fun onProcessed() { processed++ }
}

class StatisticsJournal(context: Context) {
    private val directory = File(context.filesDir, "statistics")
    private val file = File(directory, "events.jsonl")
    private val lock = Any()

    fun append(record: StatisticsRecord, now: Long = record.received_at) {
        synchronized(lock) {
            if (!directory.exists()) directory.mkdirs()
            val old = if (file.exists()) StatisticsCodec.decode(file.readText(Charsets.UTF_8)) else emptyList()
            val kept = StatisticsCodec.retain(old + record, now)
            val temp = File(directory, "events.jsonl.tmp")
            temp.writeText(kept.joinToString("\n") { StatisticsCodec.encode(it) } + "\n", Charsets.UTF_8)
            if (!temp.renameTo(file)) { file.delete(); temp.renameTo(file) }
        }
    }

    fun read(now: Long = System.currentTimeMillis()): List<StatisticsRecord> = synchronized(lock) {
        if (!file.exists()) return emptyList()
        val kept = StatisticsCodec.retain(StatisticsCodec.decode(file.readText(Charsets.UTF_8)), now)
        kept
    }
}

data class StatisticsOverview(
    val alerts: Int,
    val clears: Int,
    val byType: Map<DangerType, Int>,
    val peakHour: Int?,
    val territories: Int,
    val processed: Long,
    val accepted: Long,
)

data class RegionStat(
    val regionCode: String,
    val total: Int,
    val byType: Map<DangerType, Int>,
    val firstAt: Long?,
    val lastAt: Long?,
)

object StatisticsAggregator {
    fun alerts(records: List<StatisticsRecord>, now: Long, hours: Int): List<StatisticsRecord> =
        records.filter { it.kind == EventKind.ALERT.name && it.received_at >= now - hours * 3_600_000L }

    fun overview(records: List<StatisticsRecord>, now: Long, hours: Int): StatisticsOverview {
        val inPeriod = records.filter { it.received_at >= now - hours * 3_600_000L }
        val alerts = inPeriod.filter { it.kind == EventKind.ALERT.name }
        val byType = DangerType.entries.associateWith { t -> alerts.count { it.danger_type == t.name } }
        val zone = ZoneId.systemDefault()
        val peak = alerts.groupingBy { Instant.ofEpochMilli(it.received_at).atZone(zone).hour }.eachCount()
            .maxByOrNull { it.value }?.key
        return StatisticsOverview(
            alerts = alerts.size,
            clears = inPeriod.count { it.kind == EventKind.ALL_CLEAR.name },
            byType = byType,
            peakHour = peak,
            territories = alerts.map { it.region_code }.distinct().size,
            processed = StatisticsSession.processed,
            accepted = StatisticsSession.accepted,
        )
    }

    fun regions(records: List<StatisticsRecord>, now: Long, hours: Int): List<RegionStat> =
        alerts(records, now, hours).groupBy { it.region_code }.map { (code, rows) ->
            RegionStat(code, rows.size, DangerType.entries.associateWith { t -> rows.count { it.danger_type == t.name } },
                rows.minOfOrNull { it.received_at }, rows.maxOfOrNull { it.received_at })
        }.sortedByDescending { it.total }

    /** Д-4: события только выбранных регионов; пустой список = фильтр не активен. */
    fun selectedRegionsAlerts(
        records: List<StatisticsRecord>,
        now: Long,
        hours: Int,
        selectedRegionCodes: List<String>,
    ): List<StatisticsRecord> = alerts(records, now, hours).filter {
        regionMatchesSelection(selectedRegionCodes, it.region_code)
    }

    /** Д-4: топ-5 населённых пунктов по числу ALERT-событий за период. */
    fun topSettlements(
        records: List<StatisticsRecord>,
        now: Long,
        hours: Int,
        selectedRegionCodes: List<String>,
        limit: Int = 5,
    ): List<SettlementStat> =
        selectedRegionsAlerts(records, now, hours, selectedRegionCodes)
            .mapNotNull { row ->
                val place = row.place?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                place to row
            }
            .groupBy { it.first }
            .map { (place, rows) ->
                val latestBorder = rows.map { it.second }.filter { it.border_distance_km != null }
                    .maxByOrNull { it.received_at }
                SettlementStat(
                    place = place,
                    regionCode = rows.first().second.region_code,
                    total = rows.size,
                    lastAt = rows.maxOf { it.second.received_at },
                    borderDistanceKm = latestBorder?.border_distance_km,
                    borderZone = latestBorder?.border_zone,
                )
            }
            .sortedWith(compareByDescending<SettlementStat> { it.total }.thenBy { it.place })
            .take(limit)

    /** Д-4: события на выбранной трассе в буфере 50 км / пересекаемом регионе (Д-2). */
    fun routeAlerts(
        records: List<StatisticsRecord>,
        now: Long,
        hours: Int,
        route: RoadRoute?,
        cities: CityHotPoints?,
    ): List<StatisticsRecord> {
        if (route == null) return emptyList()
        return alerts(records, now, hours).filter { row ->
            RouteThreatPolicy.match(row.place, row.region_code, cities, route) != null
        }
    }

    /** Строки вкладки «Трасса»: НП/регион и число событий в буфере; для фокуса карты. */
    fun routeRows(
        records: List<StatisticsRecord>,
        now: Long,
        hours: Int,
        route: RoadRoute?,
        cities: CityHotPoints?,
    ): List<SettlementStat> =
        routeAlerts(records, now, hours, route, cities)
            .groupBy { it.place?.trim()?.takeIf { p -> p.isNotEmpty() } ?: it.region_code }
            .map { (label, rows) ->
                val latestBorder = rows.filter { it.border_distance_km != null }.maxByOrNull { it.received_at }
                SettlementStat(
                    place = rows.first().place?.trim()?.takeIf { it.isNotEmpty() },
                    regionCode = rows.first().region_code,
                    total = rows.size,
                    lastAt = rows.maxOf { it.received_at },
                    label = label,
                    borderDistanceKm = latestBorder?.border_distance_km,
                    borderZone = latestBorder?.border_zone,
                )
            }
            .sortedWith(compareByDescending<SettlementStat> { it.total }.thenBy { it.label })

    /** Д-10: есть ли в журнале данные border_zone; старый журнал без поля → недоступно («—»). */
    fun borderZoneDataAvailable(records: List<StatisticsRecord>): Boolean =
        records.isEmpty() || records.any { it.border_zone != null }

    /** Д-10: счётчики ALERT по четырём зонам за 24/48 ч; зоны без событий возвращаются с нулями. */
    fun borderZoneCounts(
        records: List<StatisticsRecord>,
        now: Long,
        hours: Int,
    ): Map<String, Int> {
        val inPeriod = alerts(records, now, hours)
        return BORDER_ZONE_KEYS.associateWith { zone -> inPeriod.count { it.border_zone == zone } }
    }

    /** Д-10: самое новое событие указанной зоны (для фокуса по тапу строки). */
    fun newestBorderZoneRecord(
        records: List<StatisticsRecord>,
        now: Long,
        hours: Int,
        zone: String,
    ): StatisticsRecord? = alerts(records, now, hours)
        .filter { it.border_zone == zone }
        .maxByOrNull { it.received_at }

    /** Д-17: ALERT по регионам за период (для разреза типов/зон/трассы). */
    fun regionAlertCounts(records: List<StatisticsRecord>, now: Long, hours: Int): Map<String, Int> =
        alerts(records, now, hours).groupingBy { it.region_code }.eachCount()

    /** Д-17: ALERT по типам → регионам за период. */
    fun typeRegionCounts(
        records: List<StatisticsRecord>,
        now: Long,
        hours: Int,
    ): Map<DangerType, Map<String, Int>> =
        alerts(records, now, hours).groupBy { it.danger_type }
            .mapNotNull { (raw, rows) ->
                val type = DangerType.fromWire(raw) ?: return@mapNotNull null
                type to rows.groupingBy { it.region_code }.eachCount()
            }.toMap()

    /** Д-17: регионы, попавшие в буфер выбранной трассы (route.regions + регионы событий). */
    fun routeRegionCounts(
        records: List<StatisticsRecord>,
        now: Long,
        hours: Int,
        route: RoadRoute?,
        cities: CityHotPoints?,
    ): Map<String, Int> {
        if (route == null) return emptyMap()
        val counts = routeAlerts(records, now, hours, route, cities).groupingBy { it.region_code }.eachCount()
        val codes = LinkedHashSet<String>().apply {
            addAll(route.regions)
            addAll(counts.keys)
        }
        return codes.associateWith { counts[it] ?: 0 }
    }
}

data class SettlementStat(
    val place: String?,
    val regionCode: String,
    val total: Int,
    val lastAt: Long,
    val label: String = place ?: regionCode,
    val borderDistanceKm: Double? = null,
    val borderZone: String? = null,
)

fun borderZoneDisplayTitle(zone: String): String = when (zone) {
    "0-100" -> "0–100 км"
    "100-500" -> "100–500 км"
    "500-1000" -> "500–1000 км"
    ">1000" -> "Более 1000 км"
    else -> zone
}
