package ru.kartaopasnosti.ui.statistics

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import ru.kartaopasnosti.data.model.BORDER_ZONE_KEYS
import ru.kartaopasnosti.data.model.DangerType
import ru.kartaopasnosti.data.model.EarlySignal
import ru.kartaopasnosti.data.model.EventKind
import ru.kartaopasnosti.data.model.RegionCatalog
import ru.kartaopasnosti.data.model.earlySignalStats
import ru.kartaopasnosti.ui.map.CityHotPoints
import ru.kartaopasnosti.ui.map.RoadRoute

private val EXPORT_ZONE: ZoneId = ZoneId.of("Asia/Novosibirsk")
private val EXPORT_FILE_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm").withZone(EXPORT_ZONE)

/** Вход генератора: один снимок чисел, видимых на экране статистики. */
data class StatisticsExportInput(
    val now: Long,
    val records: List<StatisticsRecord>,
    val earlySignals: List<EarlySignal> = emptyList(),
    val periodHours: Int = 24,
    val activeTabTitle: String = "Все",
    val selectedRegionCodes: List<String> = emptyList(),
    val selectedRoute: RoadRoute? = null,
    val cities: CityHotPoints? = null,
    val regionCenters: RegionCenters? = null,
)

/**
 * Д-11: единый переиспользуемый генератор файлов статистики.
 * TXT — сводка всех чисел экрана; CSV — полный доступный журнал, UTF-8 BOM, «;».
 */
object StatisticsExportGenerator {
    fun summaryFileName(now: Long): String = "karta-statistika-svodka_${EXPORT_FILE_TIME.format(Instant.ofEpochMilli(now))}.txt"

    fun journalFileName(now: Long): String = "karta-statistika-zhurnal_${EXPORT_FILE_TIME.format(Instant.ofEpochMilli(now))}.csv"

    fun summary(input: StatisticsExportInput): String {
        val records = input.records
        val now = input.now
        val out = StringBuilder()
        out.appendLine("КАРТА ОПАСНОСТИ — СТАТИСТИКА")
        out.appendLine("Сформировано: ${Instant.ofEpochMilli(now).atZone(EXPORT_ZONE).toOffsetDateTime().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)}")
        out.appendLine("Расстояния считаются от границы с Украиной")
        out.appendLine("Записей в журнале: ${records.size}")
        out.appendLine()
        for (hours in listOf(24, 48)) {
            val overview = StatisticsAggregator.overview(records, now, hours)
            out.appendLine("ПЕРИОД $hours Ч")
            out.appendLine("Сработок: ${overview.alerts}")
            out.appendLine("Отбоев: ${overview.clears}")
            out.appendLine("Пиковый час: ${overview.peakHour?.let { "%02d:00–%02d:59 НСК".format(it, it) } ?: "—"}")
            out.appendLine("Территорий-участников: ${overview.territories}")
            out.appendLine()
        }
        val active = StatisticsAggregator.overview(records, now, input.periodHours)
        out.appendLine("АКТИВНЫЙ ПЕРИОД ${input.periodHours} Ч · ВКЛАДКА «${input.activeTabTitle}»")
        out.appendLine("Сработок: ${active.alerts}; отбоев: ${active.clears}; территорий: ${active.territories}")
        out.appendLine("Отработано конвейером ${active.processed} из ${active.accepted} — за текущую сессию")
        out.appendLine("Опасности: БПЛА ${active.byType[DangerType.DRONE] ?: 0}, ракетная ${active.byType[DangerType.MISSILE] ?: 0}, воздушная ${active.byType[DangerType.AIR] ?: 0}")
        out.appendLine("РАЗРЕЗЫ ПО ТИПАМ И РЕГИОНАМ (24/48 ч)")
        for (hours in listOf(24, 48)) {
            val typeRegions = StatisticsAggregator.typeRegionCounts(records, now, hours)
            for (type in DangerType.entries) {
                val regions = typeRegions[type].orEmpty()
                out.appendLine("$hours ч · ${type.displayTitle}: ${regions.values.sum()}")
                regions.entries.sortedByDescending { it.value }.forEach { (code, count) ->
                    out.appendLine("  ${formatRegionDistance(code, input.regionCenters)} — $count")
                }
            }
        }
        out.appendLine()
        val top = when (input.activeTabTitle) {
            "Трасса" -> StatisticsAggregator.routeRows(records, now, input.periodHours, input.selectedRoute, input.cities)
            "Выбранные регионы" -> StatisticsAggregator.topSettlements(records, now, input.periodHours, input.selectedRegionCodes)
            else -> StatisticsAggregator.topSettlements(records, now, input.periodHours, emptyList())
        }
        out.appendLine("Топ-5 населённых пунктов (активная вкладка):")
        if (top.isEmpty()) {
            out.appendLine("—")
        } else {
            top.forEachIndexed { index, row ->
                out.appendLine("${index + 1}. ${row.label} — ${row.total}${distanceSuffix(row.borderDistanceKm, row.borderZone)}")
            }
        }
        out.appendLine()
        out.appendLine("ЗОНЫ УДАЛЁННОСТИ ОТ ГРАНИЦЫ С УКРАИНОЙ")
        val zonesAvailable = StatisticsAggregator.borderZoneDataAvailable(records)
        for (zone in BORDER_ZONE_KEYS) {
            if (!zonesAvailable) {
                out.appendLine("${borderZoneDisplayTitle(zone)}: 24 ч — —; 48 ч — —")
            } else {
                val c24 = StatisticsAggregator.borderZoneCounts(records, now, 24).getValue(zone)
                val c48 = StatisticsAggregator.borderZoneCounts(records, now, 48).getValue(zone)
                out.appendLine("${borderZoneDisplayTitle(zone)}: 24 ч — $c24; 48 ч — $c48")
                val zoneCenters = input.regionCenters?.inZone(zone).orEmpty().sortedBy { regionDisplayName(it.code) }
                if (zoneCenters.isNotEmpty()) {
                    val rc24 = StatisticsAggregator.regionAlertCounts(records, now, 24)
                    val rc48 = StatisticsAggregator.regionAlertCounts(records, now, 48)
                    zoneCenters.forEach { center ->
                        out.appendLine("  ${formatRegionDistance(center.code, input.regionCenters)} — 24 ч: ${rc24[center.code] ?: 0}; 48 ч: ${rc48[center.code] ?: 0}")
                    }
                }
            }
        }
        out.appendLine()
        out.appendLine("РАННИЙ СЛОЙ · КАЧЕСТВО ПУЛА")
        for (hours in listOf(24, 48)) {
            val stats = earlySignalStats(input.earlySignals, hours, now)
            out.appendLine(
                "$hours ч: сигналов ${stats.total}; подтверждено офиц. ${stats.confirmedOfficial} (${percent(stats.shareConfirmed)}); " +
                    "истекло без подтв. ${stats.expiredUnconfirmed} (${percent(stats.shareExpiredUnconfirmed)}); " +
                    "в наблюдении ${stats.active + stats.expiredDisplay}; уверенных ${stats.confident}; снято отбоем ${stats.clearedBySource}",
            )
        }
        return out.toString()
    }

    private fun percent(share: Double): String =
        String.format(Locale.ROOT, "%.1f", share * 100.0).replace('.', ',') + "%"

    private fun csvCell(value: String): String =
        if (value.any { it == ';' || it == '"' || it == '\n' || it == '\r' }) {
            "\"" + value.replace("\"", "\"\"") + "\""
        } else value

    /** Полный журнал доступного окна (StatisticsJournal хранит 72 ч), не только 24/48 ч. */
    fun journalCsv(records: List<StatisticsRecord>): String {
        val header = listOf(
            "Время (ISO, НСК)", "Тип опасности", "Регион", "Населённый пункт", "Широта", "Долгота",
            "Расстояние до границы с Украиной, км", "Зона", "Корроборация", "Источник", "Статус",
        ).joinToString(";")
        val lines = ArrayList<String>(records.size + 2)
        lines += "# Расстояния считаются от границы с Украиной"
        lines += header
        records.forEach { row ->
            val region = RegionCatalog.findForFeed(row.region_code)?.name ?: row.region_code
            val type = DangerType.fromWire(row.danger_type)?.displayTitle ?: row.danger_type
            val time = Instant.ofEpochMilli(row.received_at).atZone(EXPORT_ZONE).toOffsetDateTime()
                .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)
            val cells = listOf(
                time,
                type,
                region,
                row.place.orEmpty(),
                row.latitude?.let { String.format(Locale.ROOT, "%.5f", it) }.orEmpty(),
                row.longitude?.let { String.format(Locale.ROOT, "%.5f", it) }.orEmpty(),
                row.border_distance_km?.let { String.format(Locale.ROOT, "%.2f", it) }.orEmpty(),
                row.border_zone.orEmpty(),
                row.corroboration?.badgeText().orEmpty(),
                row.source.orEmpty(),
                if (row.kind == EventKind.ALERT.name) "сработка" else "отбой",
            )
            lines += cells.joinToString(";") { csvCell(it) }
        }
        return "\uFEFF" + lines.joinToString("\r\n") + "\r\n"
    }
}
