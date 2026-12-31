package ru.kartaopasnosti.ui.chips

import android.content.Context
import android.content.Intent
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import ru.kartaopasnosti.data.model.RegionCatalog
import ru.kartaopasnosti.ui.tz5.Tz5Data
import ru.kartaopasnosti.ui.tz5.Tz5DailyReport
import ru.kartaopasnosti.ui.tz5.formatMsk

/**
 * ВЫГРУЗИТЬ СТАТИСТИКУ: только факты и числа.
 * Формат: период, срезы, счётчики, источники (решение владельца 00:15).
 */
object ChipExports {
    private val SLICES = listOf("night", "day", "day_total")
    private val SLICE_LABELS = mapOf("night" to "ночь", "day" to "день", "day_total" to "сутки")

    fun regionLine(regionCode: String?): String {
        val code = regionCode ?: "—"
        val name = regionCode?.let { RegionCatalog.find(it)?.name } ?: "—"
        return "Регион: $name ($code)"
    }

    fun sliceLine(slice: ChipSlice): String =
        "СРЕЗЫ: расписание ${CHIP_SLICE_SCHEDULE} по времени региона (${slice.zoneId}); " +
            "по состоянию на ${slice.label} (${slice.dateTimeLabel})"

    fun defense(data: Tz5Data, slice: ChipSlice, regionCode: String?): String = buildString {
        appendLine("УНИЧТОЖЕННЫЕ УГРОЗЫ")
        appendLine(regionLine(regionCode))
        appendLine("ПЕРИОД: ${data.featureStart}–${data.generatedFor}")
        appendLine(sliceLine(slice))
        appendLine("СЧЁТЧИКИ:")
        appendLine("- сводок daily_defense_report: ${data.daily.size}")
        for (key in SLICES) {
            val rows = data.daily.filter { it.slice == key }
            val destroyed = rows.flatMap { it.destroyed }.groupBy { it.targetType }
                .mapValues { (_, items) -> items.sumOf { it.count } }
            val suppressed = rows.flatMap { it.suppressedEw }.groupBy { it.targetType }
                .mapValues { (_, items) -> items.sumOf { it.count } }
            appendLine("- ${SLICE_LABELS[key]}: сводок ${rows.size}; уничтожено: ${counters(destroyed)}; подавлено РЭБ: ${counters(suppressed)}")
        }
        appendLine("- горизонты: ${data.horizons.size}")
        appendLine("- региональных строк: ${data.daily.sumOf { it.regionalCounts.size }}")
        appendLine("- упомянутых регионов: ${data.daily.sumOf { it.mentionedRegions.size }}")
        appendLine("ИСТОЧНИКИ:")
        for ((name, count) in data.daily.groupBy { it.source.name }.mapValues { it.value.size }) {
            appendLine("- $name: сводок $count")
        }
        append("Источник: ${data.sourceName}")
    }.trimEnd()

    fun strikes(data: Tz5Data, slice: ChipSlice, regionCode: String?): String = buildString {
        appendLine("УДАРЫ ПО ПРОТИВНИКУ")
        appendLine(regionLine(regionCode))
        appendLine("ПЕРИОД: ${data.featureStart}–${data.generatedFor}")
        appendLine(sliceLine(slice))
        appendLine("СЧЁТЧИКИ:")
        appendLine("- сводок enemy_damage_report: ${data.enemy.size}")
        for (key in SLICES) {
            appendLine("- ${SLICE_LABELS[key]}: сводок ${data.enemy.count { it.period == key }}")
        }
        appendLine("- целей в перечне: ${data.enemy.sumOf { it.targets.size }}")
        appendLine("- освобождённых населённых пунктов: ${data.enemyContext.liberatedSettlements.size}")
        appendLine("- группировок с потерями: ${data.enemyContext.groupLosses.size}")
        appendLine("- масштаб (районов): ${data.enemyContext.scaleDistricts?.toString() ?: "нет данных"}")
        appendLine("ИСТОЧНИКИ:")
        for ((name, count) in data.enemy.groupBy { it.source.name }.mapValues { it.value.size }) {
            appendLine("- $name: сводок $count")
        }
        append("Источник: ${data.sourceName}")
    }.trimEnd()

    fun rhb(report: RhbReport?, slice: ChipSlice, regionCode: String?): String = buildString {
        appendLine("РХБ ОБСТАНОВКА")
        appendLine(regionLine(regionCode))
        appendLine("ПЕРИОД: суточный срез ${CHIP_SLICE_SCHEDULE} по времени региона (${slice.zoneId}); по состоянию на ${slice.label} (${slice.dateTimeLabel})")
        appendLine("СЧЁТЧИКИ:")
        if (report == null) {
            appendLine("- данных: 0")
            appendLine("- $RHB_EMPTY_TEXT")
            append("ИСТОЧНИКИ: —")
        } else {
            appendLine("- статус: ${report.status}")
            appendLine("- срезов в истории: ${report.history.size}")
            appendLine("- время сводки: ${report.sourceTime}")
            report.sliceAt?.let { appendLine("- метка среза: $it") }
            appendLine("ИСТОЧНИКИ:")
            append("- ${report.sourceName}")
        }
    }.trimEnd()

    fun weather(cache: WeatherCache?, selectedCityId: String?, slice: ChipSlice, regionCode: String?, nowMillis: Long): String = buildString {
        appendLine("МЕТЕОДАННЫЕ")
        appendLine(regionLine(regionCode))
        val zone = runCatching { ZoneId.of(cache?.timezone ?: slice.zoneId) }.getOrDefault(ZoneId.of(slice.zoneId))
        appendLine("ПЕРИОД: реальное время; по состоянию на ${formatDateTime(nowMillis, zone)} (${zone.id})")
        appendLine("СРЕЗЫ: не применяются (метеоданные реального времени)")
        appendLine("СЧЁТЧИКИ:")
        appendLine("- городов в запросе: ${cache?.cities?.size ?: 0}")
        appendLine("- получено: ${cache?.cities?.count { it.temperature != null } ?: 0}")
        val city = cache?.cities?.firstOrNull { it.cityId == selectedCityId } ?: cache?.cities?.firstOrNull()
        if (city != null) {
            appendLine("- выбранный город: ${city.name}")
            appendLine("- температура: ${formatTemp(city.temperature)} (ощущается ${formatTemp(city.apparent)})")
            appendLine("- влажность: ${city.humidity?.let { "${it.toInt()}%" } ?: "—"}")
            appendLine("- ветер: ${formatWind(city.windSpeed)}, ${weatherWindDirection(city.windDirection)}")
            appendLine("- осадки: ${formatPrecip(city.precipitation)}")
            appendLine("- явление: ${weatherWmoLabel(city.weatherCode)}")
        } else {
            appendLine("- данные: 0")
        }
        appendLine("ИСТОЧНИКИ:")
        appendLine("- ${OPEN_METEO_ATTRIBUTION} ($OPEN_METEO_URL)")
        append(if (cache != null) "Время запроса: ${formatDateTime(cache.fetchedAtMillis, zone)} (${zone.id})" else "Время запроса: —")
    }.trimEnd()

    private fun counters(map: Map<String, Int>): String =
        if (map.isEmpty()) "0" else map.toSortedMap().entries.joinToString("; ") { "${it.key} — ${it.value}" }

    private fun formatDateTime(epochMillis: Long, zone: ZoneId): String =
        Instant.ofEpochMilli(epochMillis).atZone(zone).format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm"))

    /** Системный шеринг: ACTION_SEND, текстовый файл-сводка. */
    fun share(context: Context, title: String, text: String) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        val chooser = Intent.createChooser(send, "Выгрузить статистику").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }
}

@Suppress("unused")
private fun Tz5DailyReport.publishedLabel(): String = formatMsk(publishedAt)
