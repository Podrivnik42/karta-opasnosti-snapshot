package ru.kartaopasnosti.ui.chips

import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** ТЗ-6: РХБ-чип видим и при пустом состоянии; TTS РХБ выключен до боевых данных. */
const val RHB_CHIP_VISIBLE_WHEN_EMPTY = true
const val RHB_TTS_ENABLED = false
const val CHIP_SLICE_SCHEDULE = "06:00/18:00"
const val WEATHER_REFRESH_MILLIS = 15 * 60 * 1000L
const val WEATHER_CITIES_MAX = 15
const val OPEN_METEO_ATTRIBUTION = "Погодные данные: Open-Meteo.com"

fun rhbTimeValue(value: String): LocalDateTime =
    runCatching { LocalDateTime.parse(value, DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")) }
        .getOrDefault(LocalDateTime.MIN)
const val OPEN_METEO_URL = "https://open-meteo.com/"
const val RHB_EMPTY_TEXT = "нет данных по сводке за период"

/**
 * Часовой пояс региона для суточных срезов 06:00/18:00 (решение владельца:
 * астрономические, по времени региона). Неизвестный код — Новосибирск.
 */
object RegionTimeZones {
    private val groups: Map<String, String> = buildMap {
        fun put(zone: String, vararg codes: String) { codes.forEach { this[it] = zone } }
        put("Europe/Kaliningrad", "RU-KGD")
        put("Europe/Moscow", "RU-AD", "RU-BEL", "RU-BRY", "RU-VLA", "RU-VLG", "RU-VOR", "RU-IVA",
            "RU-KIR", "RU-KLU", "RU-KOS", "RU-KRS", "RU-LEN", "RU-LIP", "RU-MOS", "RU-MOW", "RU-MUR",
            "RU-NEN", "RU-NGR", "RU-NIZ", "RU-ORL", "RU-PNZ", "RU-PSK", "RU-ROS", "RU-RYA", "RU-SMO",
            "RU-SPE", "RU-TAM", "RU-TA", "RU-TVE", "RU-TUL", "RU-YAR", "RU-STA", "RU-KDA", "RU-KL",
            "RU-IN", "RU-KB", "RU-KC", "RU-CE", "RU-DA", "RU-SE", "RU-ME", "RU-CU", "RU-CR", "RU-SEV",
            "RU-DNR", "RU-LNR", "RU-KHER", "RU-ZAP", "RU-KR", "RU-KO", "RU-ARK", "RU-VGG")
        put("Europe/Samara", "RU-SAM", "RU-UD")
        put("Europe/Astrakhan", "RU-AST")
        put("Europe/Ulyanovsk", "RU-ULY")
        put("Europe/Saratov", "RU-SAR")
        put("Asia/Yekaterinburg", "RU-SVE", "RU-CHE", "RU-KGN", "RU-TYU", "RU-KHM", "RU-YAN", "RU-PER",
            "RU-BA", "RU-ORE")
        put("Asia/Omsk", "RU-OMS")
        put("Asia/Novosibirsk", "RU-NVS", "RU-ALT", "RU-AL", "RU-KEM")
        put("Asia/Tomsk", "RU-TOM")
        put("Asia/Krasnoyarsk", "RU-KYA", "RU-KK", "RU-TY")
        put("Asia/Irkutsk", "RU-IRK", "RU-BU")
        put("Asia/Yakutsk", "RU-SA", "RU-AMU")
        put("Asia/Chita", "RU-ZAB")
        put("Asia/Vladivostok", "RU-PRI", "RU-KHA", "RU-YEV")
        put("Asia/Magadan", "RU-MAG")
        put("Asia/Sakhalin", "RU-SAK")
        put("Asia/Kamchatka", "RU-KAM")
        put("Asia/Anadyr", "RU-CHU")
    }

    const val DEFAULT_ZONE = "Asia/Novosibirsk"

    fun zoneId(regionCode: String?): String =
        groups[regionCode?.trim()?.uppercase(Locale.ROOT)] ?: DEFAULT_ZONE

    fun zone(regionCode: String?): ZoneId =
        runCatching { ZoneId.of(zoneId(regionCode)) }.getOrDefault(ZoneId.of(DEFAULT_ZONE))
}

/**
 * Суточный срез: ближайшая прошедшая граница 06:00/18:00 по времени региона.
 * [label] — "06:00" или "18:00", [sliceAtEpochMillis] — момент границы.
 */
data class ChipSlice(
    val regionCode: String?,
    val zoneId: String,
    val sliceAtEpochMillis: Long,
    val label: String,
) {
    val sliceAtIso: String
        get() = Instant.ofEpochMilli(sliceAtEpochMillis).atZone(ZoneId.of(zoneId))
            .toOffsetDateTime().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)

    val dateTimeLabel: String
        get() = Instant.ofEpochMilli(sliceAtEpochMillis).atZone(ZoneId.of(zoneId))
            .format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm"))

    /** Метка «по состоянию на …» для раскрытого чипа. */
    val stateLabel: String get() = "по состоянию на $label"
}

/** Астрономический срез 06:00/18:00 по времени региона (не восход/закат). */
fun astronomicalSliceAt(nowMillis: Long, regionCode: String?): ChipSlice {
    val zone = RegionTimeZones.zone(regionCode)
    val now: ZonedDateTime = Instant.ofEpochMilli(nowMillis).atZone(zone)
    val today6 = now.toLocalDate().atTime(6, 0).atZone(zone)
    val today18 = now.toLocalDate().atTime(18, 0).atZone(zone)
    val boundary = when {
        !now.isBefore(today18) -> today18
        !now.isBefore(today6) -> today6
        else -> now.toLocalDate().minusDays(1).atTime(18, 0).atZone(zone)
    }
    return ChipSlice(
        regionCode = regionCode,
        zoneId = zone.id,
        sliceAtEpochMillis = boundary.toInstant().toEpochMilli(),
        label = boundary.toLocalTime().format(DateTimeFormatter.ofPattern("HH:mm")),
    )
}

/** Разбор сущности РХБ (структура паритета веб v02.12). */
data class RhbHistoryItem(
    val slice: String,
    val sourceTime: String,
    val status: String,
    val sourceName: String,
)

data class RhbReport(
    val sourceTime: String,
    val sourceName: String,
    val status: String,
    val quote: String,
    val history: List<RhbHistoryItem>,
    val sliceAt: String? = null,
)

object RhbParser {
    private val allowedStatuses = setOf("нормальная", "не нормальная")

    fun parse(element: JsonElement?): RhbReport? {
        val o = element as? JsonObject ?: return null
        val status = o.str("status")?.takeIf { it in allowedStatuses } ?: return null
        val sourceTime = o.str("source_time")?.takeIf { it.isNotBlank() } ?: return null
        val sourceName = o.str("source_name")?.takeIf { it.isNotBlank() } ?: return null
        val history = (o["history"] as? JsonArray).orEmpty().mapNotNull { item ->
            val h = item as? JsonObject ?: return@mapNotNull null
            val hStatus = h.str("status")?.takeIf { it in allowedStatuses } ?: return@mapNotNull null
            val slice = h.str("slice")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val hTime = h.str("source_time")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val hName = h.str("source_name")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            RhbHistoryItem(slice = slice, sourceTime = hTime, status = hStatus, sourceName = hName)
        }
        return RhbReport(
            sourceTime = sourceTime,
            sourceName = sourceName,
            status = status,
            quote = o.str("quote").orEmpty(),
            history = history,
            sliceAt = o.str("slice_at")?.takeIf { it.isNotBlank() },
        )
    }
}

/** Срезы всех чипов, которые коннектор положил в снапшот. */
data class ChipSnapshotData(
    val rhb: RhbReport? = null,
    val slicesByRegion: Map<String, ChipSlice> = emptyMap(),
    val generatedAt: String? = null,
    val receivedAtMillis: Long? = null,
    val rawTz5: String? = null,
) {
    fun sliceFor(regionCode: String?, nowMillis: Long): ChipSlice {
        val key = regionCode?.trim()?.uppercase(Locale.ROOT)
        return key?.let { slicesByRegion[it] } ?: astronomicalSliceAt(nowMillis, regionCode)
    }
}

/** Чистое чтение полей снапшота: rhb_report, chip_slices, tz5_reports. */
object ChipSnapshotParser {
    fun parse(text: String, receivedAtMillis: Long): ChipSnapshotData? {
        val root = runCatching { Json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return null
        return fromRoot(root, receivedAtMillis)
    }

    fun fromRoot(root: JsonObject, receivedAtMillis: Long): ChipSnapshotData {
        val rhb = RhbParser.parse(root["rhb_report"])
        val slices = parseSlices(root["chip_slices"])
        val tz5 = (root["tz5_reports"] as? JsonObject)?.let { it.toString() }
        return ChipSnapshotData(
            rhb = rhb,
            slicesByRegion = slices,
            generatedAt = root.str("generated_at"),
            receivedAtMillis = receivedAtMillis,
            rawTz5 = tz5,
        )
    }

    private fun parseSlices(element: JsonElement?): Map<String, ChipSlice> {
        val o = element as? JsonObject ?: return emptyMap()
        val byRegion = o["by_region"] as? JsonObject ?: return emptyMap()
        val out = LinkedHashMap<String, ChipSlice>()
        for ((rawCode, value) in byRegion) {
            val item = value as? JsonObject ?: continue
            val code = rawCode.trim().uppercase(Locale.ROOT)
            val zoneId = item.str("tz")?.takeIf { it.isNotBlank() } ?: RegionTimeZones.zoneId(code)
            val sliceAt = item.str("slice_at")?.takeIf { it.isNotBlank() }
            val label = item.str("label")?.takeIf { it.isNotBlank() }
            val epoch = sliceAt?.let { iso ->
                runCatching { OffsetDateTime.parse(iso).toInstant().toEpochMilli() }.getOrElse {
                    runCatching { Instant.parse(iso).toEpochMilli() }.getOrNull()
                }
            }
            if (epoch == null) continue
            val resolvedLabel = label ?: Instant.ofEpochMilli(epoch).atZone(ZoneId.of(zoneId))
                .format(DateTimeFormatter.ofPattern("HH:mm"))
            out[code] = ChipSlice(code, zoneId, epoch, resolvedLabel)
        }
        return out
    }
}

/** DEMO-фикстуры чипов: принимаются только в режиме DEMO, в REMOTE игнорируются. */
object ChipDemoFixture {
    const val RESOURCE = "tz6_demo_chips.json"

    fun load(): ChipSnapshotData {
        val loader = ChipDemoFixture::class.java.classLoader
        val raw = loader?.getResourceAsStream(RESOURCE)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
        if (raw == null) return ChipSnapshotData()
        return ChipSnapshotParser.parse(raw, receivedAtMillis = 0L) ?: ChipSnapshotData()
    }
}

/** Состояние значка обновления: «обновляется» → «обновлено HH:MM». */
data class ChipRefreshUi(
    val refreshing: Boolean = false,
    val updatedAtMillis: Long? = null,
    val zoneId: ZoneId = ZoneId.systemDefault(),
) {
    fun text(): String = when {
        refreshing -> "обновляется"
        updatedAtMillis != null -> "обновлено " + Instant.ofEpochMilli(updatedAtMillis).atZone(zoneId)
            .format(DateTimeFormatter.ofPattern("HH:mm"))
        else -> ""
    }
}

fun formatHHMM(epochMillis: Long, zoneId: ZoneId = ZoneId.systemDefault()): String =
    Instant.ofEpochMilli(epochMillis).atZone(zoneId).format(DateTimeFormatter.ofPattern("HH:mm"))

private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNullSafe()

private fun JsonPrimitive.contentOrNullSafe(): String? =
    if (this is JsonNull) null else content

@Suppress("unused")
private fun JsonElement?.stringOrEmpty(): String = (this as? JsonPrimitive)?.content.orEmpty()

@Suppress("unused")
private fun JsonObject.doubleOrNull(key: String): Double? = (this[key] as? JsonPrimitive)?.doubleOrNull

@Suppress("unused")
private fun JsonObject.intOrNull(key: String): Int? = (this[key] as? JsonPrimitive)?.let { p ->
    p.content.toIntOrNull() ?: p.doubleOrNull?.toInt()
}

@Suppress("unused")
private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

@Suppress("unused")
private fun JsonObject.jsonPrimitiveOrNull(key: String): JsonPrimitive? = this[key] as? JsonPrimitive

@Suppress("unused")
private fun JsonObject.jsonObjectOrNull(key: String): JsonObject? = this[key]?.jsonObject

@Suppress("unused")
private fun JsonObject.primitive(key: String): JsonPrimitive? = this[key]?.jsonPrimitive

/**
 * ТЗ-6: хранилище последнего снапшота для чипов.
 * ingest() — при каждом успешном снапшоте движка; recompute() — кнопка «обновить»
 * без сети: пересчёт из того же последнего снапшота.
 */
class ChipSnapshotStore {
    private val _state = kotlinx.coroutines.flow.MutableStateFlow(ChipSnapshotData())
    val state: kotlinx.coroutines.flow.StateFlow<ChipSnapshotData> = _state
    private var lastRaw: String? = null

    @Synchronized
    fun ingest(rawBody: String, receivedAtMillis: Long) {
        val parsed = ChipSnapshotParser.parse(rawBody, receivedAtMillis) ?: return
        lastRaw = rawBody
        _state.value = parsed
    }

    @Synchronized
    fun recompute(nowMillis: Long) {
        val raw = lastRaw ?: return
        val parsed = ChipSnapshotParser.parse(raw, nowMillis) ?: return
        _state.value = parsed
    }

    @Synchronized
    fun reset() {
        lastRaw = null
        _state.value = ChipSnapshotData()
    }
}
