package ru.kartaopasnosti.ui.tz5

import java.time.OffsetDateTime
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import ru.kartaopasnosti.ui.statistics.RegionCenters
import ru.kartaopasnosti.ui.statistics.inlineBorderZone
import ru.kartaopasnosti.ui.statistics.regionDisplayName

/**
 * ТЗ-5: только чтение уже проверенных серверных сущностей.
 * Ничего не опрашивается по сети; снимок читается один раз из ресурса.
 */
data class Tz5Source(
    val sourceId: String,
    val name: String,
    val type: String,
    val group: String,
    val url: String,
    val publishedAt: String,
)

data class Tz5Count(val targetType: String, val label: String, val count: Int)

data class Tz5RegionCount(
    val region: String,
    val regionCode: String?,
    val outcome: String,
    val targetType: String,
    val count: Int,
)

data class Tz5Reconciliation(
    val outcome: String,
    val targetType: String,
    val label: String,
    val total: Int,
    val regionalSum: Int,
    val withoutRegionalAttribution: Int,
    val unattributedLabel: String,
)

data class Tz5MentionedRegion(val name: String, val regionCode: String?)

data class Tz5DailyReport(
    val reportId: String,
    val source: Tz5Source,
    val publishedAt: String,
    val slice: String,
    val destroyed: List<Tz5Count>,
    val suppressedEw: List<Tz5Count>,
    val regionalCounts: List<Tz5RegionCount>,
    val mentionedRegions: List<Tz5MentionedRegion>,
    val mentionedWaterAreas: List<String>,
    val reconciliation: List<Tz5Reconciliation>,
)

data class Tz5Geography(
    val settlements: List<String>,
    val regions: List<String>,
    val waterAreas: List<String>,
    val ports: List<String>,
    val relativeLocation: String?,
    val coordinatesPresent: Boolean,
)

data class Tz5EnemyTarget(
    val targetId: String,
    val category: String,
    val categoryLabel: String,
    val objectType: String,
    val description: String,
    val geography: Tz5Geography?,
    val publishedAt: String,
    val sourceName: String,
    val sourceUrl: String,
    val sourceGroup: String,
)

data class Tz5EnemyReport(
    val reportId: String,
    val source: Tz5Source,
    val publishedAt: String,
    val period: String?,
    val derivedTargetCount: Int,
    val targets: List<Tz5EnemyTarget>,
)

data class Tz5HorizonCount(val targetType: String, val label: String, val unit: String, val count: Int)

data class Tz5Horizon(
    val key: String,
    val label: String,
    val period: String,
    val sourceName: String,
    val reportsCount: Int,
    val destroyed: List<Tz5HorizonCount>,
    val suppressedEw: List<Tz5HorizonCount>,
)

data class Tz5LiberatedSettlement(
    val name: String,
    val region: String,
    val group: String?,
    val publishedAt: String,
    val sourceName: String,
    val sourceUrl: String,
    val quote: String,
)

data class Tz5EnemyContext(
    val scaleDistricts: Int?,
    val cumulativeLossesPresent: Boolean,
    val groupLosses: List<String>,
    val liberatedSettlements: List<Tz5LiberatedSettlement>,
)

data class Tz5Data(
    val generatedFor: String,
    val featureStart: String,
    val sourceName: String,
    val daily: List<Tz5DailyReport>,
    val enemy: List<Tz5EnemyReport>,
    val horizons: List<Tz5Horizon>,
    val enemyContext: Tz5EnemyContext,
)

/** Словарь ТЗ-5 — тот же файл в APK и в веб-сборке; никаких строк-формул в UI-коде. */
class Tz5Lexicon private constructor(private val root: JsonObject) {
    private fun section(name: String): JsonObject = root[name]?.jsonObject ?: JsonObject(emptyMap())
    fun title(key: String): String = section("titles").string(key)
    fun sliceLabel(slice: String): String = section("slice_labels").string(slice)
    fun sliceHeading(slice: String): String = section("slice_headings").string(slice)
    fun targetLabel(type: String): String = section("target_labels").string(type)
    fun categoryLabel(type: String): String = section("category_labels").string(type)
    fun unit(type: String): String = section("units").stringOr(type, targetLabel(type))
    fun note(key: String): String = section("notes").string(key)
    fun template(key: String): String = section("templates").string(key)

    fun render(key: String, vararg values: Pair<String, Any>): String {
        var text = template(key)
        for ((name, value) in values) text = text.replace("{$name}", value.toString())
        return text
    }

    fun airDefenseDestroyed(slice: String, count: Int, targetType: String): String =
        render("air_defense_destroyed", "period" to sliceLabel(slice), "count" to count, "unit" to unit(targetType))

    fun airDefenseSuppressed(slice: String, count: Int, targetType: String): String =
        render("air_defense_suppressed", "period" to sliceLabel(slice), "count" to count, "unit" to unit(targetType))

    fun strikesDistricts(count: Int): String = render("strikes_districts", "count" to count)

    fun reportFeedLines(report: Tz5DailyReport): List<String> =
        report.destroyed.map { airDefenseDestroyed(report.slice, it.count, it.targetType) } +
            report.suppressedEw.map { airDefenseSuppressed(report.slice, it.count, it.targetType) }

    fun regionRow(regionName: String, zone: String?, count: Int): String =
        render("region_row", "region" to regionName, "zone" to inlineBorderZone(zone), "count" to count)

    fun sourceCaption(source: Tz5Source): String {
        val url = source.url.removePrefix("https://")
        val whenText = formatMsk(source.publishedAt)
        return render("source_line", "source" to "${source.name} · $whenText · $url")
    }

    private fun JsonObject.string(key: String): String =
        (this[key] as? JsonPrimitive)?.contentOrNull ?: error("TZ5 lexicon key is missing: $key")

    private fun JsonObject.stringOr(key: String, fallback: String): String =
        (this[key] as? JsonPrimitive)?.contentOrNull ?: fallback

    companion object {
        const val RESOURCE = "tz5_lexicon.json"

        fun parse(rawJson: String): Tz5Lexicon {
            val root = Json.parseToJsonElement(rawJson).jsonObject
            require(root["version"]?.jsonPrimitive?.intOrNull == 1) { "Unsupported TZ5 lexicon version" }
            return Tz5Lexicon(root)
        }

        fun load(): Tz5Lexicon = parse(readClasspathResource(RESOURCE))
    }
}

object Tz5Repository {
    const val RESOURCE = "tz5_reports.json"

    @Volatile
    private var cached: Tz5Data? = null

    fun loadBundled(): Tz5Data = cached ?: synchronized(this) {
        cached ?: parse(readClasspathResource(RESOURCE), Tz5Lexicon.load()).also { cached = it }
    }

    fun parse(rawJson: String, lex: Tz5Lexicon): Tz5Data {
        val root = Json.parseToJsonElement(rawJson).jsonObject
        val daily = root.array("daily_defense_reports").map { parseDaily(it.jsonObject) }
        val enemy = root.array("enemy_damage_reports").map { parseEnemy(it.jsonObject) }
        val horizons = root.array("horizons").map { parseHorizon(it.jsonObject) }
        val ctx = root.obj("enemy_context")
        return Tz5Data(
            generatedFor = root.str("generated_for"),
            featureStart = root.str("feature_start"),
            sourceName = root.str("source_name"),
            daily = daily,
            enemy = enemy,
            horizons = horizons,
            enemyContext = Tz5EnemyContext(
                scaleDistricts = ctx?.int("scale_districts"),
                cumulativeLossesPresent = ctx?.get("cumulative_losses").let { it != null && it !is JsonNull },
                groupLosses = ctx?.array("group_losses").orEmpty().map { it.toString() },
                liberatedSettlements = ctx?.array("liberated_settlements").orEmpty().map { parseLiberated(it.jsonObject) },
            ),
        )
    }

    private fun parseSource(o: JsonObject): Tz5Source = Tz5Source(
        sourceId = o.str("source_id"),
        name = o.str("source_name"),
        type = o.str("source_type"),
        group = o.str("source_group"),
        url = o.str("url"),
        publishedAt = o.str("published_at"),
    )

    private fun parseCount(o: JsonObject): Tz5Count =
        Tz5Count(o.str("target_type"), o.str("target_label"), o.int("count") ?: 0)

    private fun parseDaily(o: JsonObject): Tz5DailyReport {
        val src = o.obj("source") ?: error("daily source is required")
        return Tz5DailyReport(
            reportId = o.str("report_id"),
            source = parseSource(src),
            publishedAt = o.str("published_at"),
            slice = o.str("slice"),
            destroyed = o.array("destroyed").map { parseCount(it.jsonObject) },
            suppressedEw = o.array("suppressed_ew").map { parseCount(it.jsonObject) },
            regionalCounts = o.array("regional_counts").map { rc ->
                val r = rc.jsonObject
                Tz5RegionCount(
                    region = r.str("region"),
                    regionCode = r.strOrNull("region_code"),
                    outcome = r.str("outcome"),
                    targetType = r.str("target_type"),
                    count = r.int("count") ?: 0,
                )
            },
            mentionedRegions = o.array("mentioned_regions").map {
                val r = it.jsonObject
                Tz5MentionedRegion(r.str("name"), r.strOrNull("region_code"))
            },
            mentionedWaterAreas = o.array("mentioned_water_areas").map { it.jsonPrimitive.contentOrNull.orEmpty() },
            reconciliation = o.array("reconciliation").map {
                val r = it.jsonObject
                Tz5Reconciliation(
                    outcome = r.str("outcome"),
                    targetType = r.str("target_type"),
                    label = r.str("target_label"),
                    total = r.int("total") ?: 0,
                    regionalSum = r.int("regional_sum") ?: 0,
                    withoutRegionalAttribution = r.int("without_regional_attribution") ?: 0,
                    unattributedLabel = r.str("unattributed_label"),
                )
            },
        )
    }

    private fun parseEnemy(o: JsonObject): Tz5EnemyReport {
        val src = o.obj("source") ?: error("enemy source is required")
        return Tz5EnemyReport(
            reportId = o.str("report_id"),
            source = parseSource(src),
            publishedAt = o.str("published_at"),
            period = o.strOrNull("period"),
            derivedTargetCount = o.int("derived_target_count") ?: 0,
            targets = o.array("targets").map { element ->
                val t = element.jsonObject
                val geoRaw = t["geography"]
                val geo = if (geoRaw is JsonObject) {
                    Tz5Geography(
                        settlements = geoRaw.array("settlements").map { it.jsonPrimitive.contentOrNull.orEmpty() },
                        regions = geoRaw.array("regions").map { it.jsonPrimitive.contentOrNull.orEmpty() },
                        waterAreas = geoRaw.array("water_areas").map { it.jsonPrimitive.contentOrNull.orEmpty() },
                        ports = geoRaw.array("ports").map { it.jsonPrimitive.contentOrNull.orEmpty() },
                        relativeLocation = geoRaw.strOrNull("relative_location"),
                        coordinatesPresent = geoRaw["coordinates"].let { it != null && it !is JsonNull },
                    )
                } else null
                val tsrc = t.obj("source") ?: src
                Tz5EnemyTarget(
                    targetId = t.str("target_id"),
                    category = t.str("category"),
                    categoryLabel = t.str("category_label"),
                    objectType = t.str("object_type"),
                    description = t.str("description"),
                    geography = geo,
                    publishedAt = t.obj("time")?.strOrNull("published_at") ?: o.str("published_at"),
                    sourceName = tsrc.strOrNull("source_name") ?: src.str("source_name"),
                    sourceUrl = tsrc.strOrNull("url") ?: src.str("url"),
                    sourceGroup = tsrc.strOrNull("source_group") ?: src.str("source_group"),
                )
            },
        )
    }

    private fun parseHorizon(o: JsonObject): Tz5Horizon {
        fun buckets(key: String) = o.array(key).map {
            val c = it.jsonObject
            Tz5HorizonCount(c.str("target_type"), c.str("label"), c.str("unit"), c.int("count") ?: 0)
        }
        return Tz5Horizon(
            key = o.str("key"),
            label = o.str("label"),
            period = o.str("period"),
            sourceName = o.str("source_name"),
            reportsCount = o.int("reports_count") ?: 0,
            destroyed = buckets("destroyed"),
            suppressedEw = buckets("suppressed_ew"),
        )
    }

    private fun parseLiberated(o: JsonObject): Tz5LiberatedSettlement = Tz5LiberatedSettlement(
        name = o.str("name"),
        region = o.str("region"),
        group = o.strOrNull("group"),
        publishedAt = o.str("published_at"),
        sourceName = o.str("source_name"),
        sourceUrl = o.str("source_url"),
        quote = o.str("quote"),
    )
}

data class Tz5RegionRow(val regionName: String, val zone: String?, val count: Int, val label: String)

data class Tz5RegionalBlock(
    val outcome: String,
    val targetType: String,
    val label: String,
    val total: Int,
    val regionalSum: Int,
    val withoutRegionalAttribution: Int,
    val rows: List<Tz5RegionRow>,
)

/**
 * Региональные строки только из прямого числа источника; остаток — из сверки сервера.
 * Зона берётся из уже существующего справочника центров региона, без новой формулы.
 */
fun tz5RegionalBlocks(report: Tz5DailyReport, centers: RegionCenters?, lex: Tz5Lexicon): List<Tz5RegionalBlock> =
    report.reconciliation.map { rec ->
        val grouped = report.regionalCounts
            .filter { it.outcome == rec.outcome && it.targetType == rec.targetType }
            .groupBy { it.regionCode ?: it.region }
        val rows = grouped.map { (_, items) ->
            val code = items.first().regionCode
            val name = regionDisplayName(code ?: items.first().region)
            val zone = centers?.zoneOf(code)
            val count = items.sumOf { it.count }
            Tz5RegionRow(name, zone, count, lex.regionRow(name, zone, count))
        }.sortedByDescending { it.count }
        Tz5RegionalBlock(rec.outcome, rec.targetType, rec.label, rec.total, rec.regionalSum, rec.withoutRegionalAttribution, rows)
    }

fun tz5HorizonLines(horizon: Tz5Horizon, lex: Tz5Lexicon): List<String> {
    if (horizon.reportsCount == 0) return listOf(lex.template("horizon_empty"))
    val lines = mutableListOf<String>()
    horizon.destroyed.forEach { lines += lex.render("horizon_sum", "label" to horizon.label, "count" to it.count, "unit" to it.unit) }
    val destroyedTotal = horizon.destroyed.sumOf { it.count }
    if (horizon.destroyed.isNotEmpty()) lines += lex.render("horizon_total", "label" to horizon.label, "count" to destroyedTotal)
    horizon.suppressedEw.forEach { lines += lex.render("horizon_suppressed", "label" to horizon.label, "count" to it.count, "unit" to it.unit) }
    if (lines.isEmpty()) lines += lex.template("horizon_empty")
    return lines
}

fun formatMsk(iso: String): String {
    val dt = OffsetDateTime.parse(iso)
    return dt.format(DateTimeFormatter.ofPattern("dd.MM.yyyy · HH:mm")) + " МСК"
}

fun formatDateOnly(value: String): String =
    runCatching { OffsetDateTime.parse(value).format(DateTimeFormatter.ofPattern("dd.MM.yyyy")) }
        .recoverCatching { LocalDate.parse(value).format(DateTimeFormatter.ofPattern("dd.MM.yyyy")) }
        .getOrDefault("—")

fun noChangesLine(lex: Tz5Lexicon, last: String?, checked: String?): String =
    lex.render(
        "no_changes_as_of",
        "last" to (last?.let(::formatDateOnly) ?: "—"),
        "checked" to (checked?.let(::formatDateOnly) ?: "—"),
    )

private fun readClasspathResource(name: String): String {
    val loader = Tz5Repository::class.java.classLoader ?: Thread.currentThread().contextClassLoader
        ?: error("No classloader for $name")
    return loader.getResourceAsStream(name)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
        ?: error("Resource is missing: $name")
}

private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject
private fun JsonObject.array(key: String): JsonArray = this[key] as? JsonArray ?: JsonArray(emptyList())
private fun JsonObject.str(key: String): String = strOrNull(key).orEmpty()
private fun JsonObject.strOrNull(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull
