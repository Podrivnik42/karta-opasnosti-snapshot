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
)

fun DangerEvent.toStatisticsRecord(now: Long, stale: Boolean) = StatisticsRecord(
    received_at = now,
    activated_at = activatedAt,
    region_code = regionCode,
    kind = kind.name,
    danger_type = dangerType.name,
    place = place,
    source = null,
    flag = if (stale) "replay" else "fresh",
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
                SettlementStat(
                    place = place,
                    regionCode = rows.first().second.region_code,
                    total = rows.size,
                    lastAt = rows.maxOf { it.second.received_at },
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
                SettlementStat(
                    place = rows.first().place?.trim()?.takeIf { it.isNotEmpty() },
                    regionCode = rows.first().region_code,
                    total = rows.size,
                    lastAt = rows.maxOf { it.received_at },
                    label = label,
                )
            }
            .sortedWith(compareByDescending<SettlementStat> { it.total }.thenBy { it.label })
}

data class SettlementStat(
    val place: String?,
    val regionCode: String,
    val total: Int,
    val lastAt: Long,
    val label: String = place ?: regionCode,
)
