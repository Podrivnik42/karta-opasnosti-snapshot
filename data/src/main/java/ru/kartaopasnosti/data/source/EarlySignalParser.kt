package ru.kartaopasnosti.data.source

import java.time.Instant
import java.time.OffsetDateTime
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import ru.kartaopasnosti.data.model.EarlySignal
import ru.kartaopasnosti.data.model.EarlySignalConfidence
import ru.kartaopasnosti.data.model.EarlySignalStatus
import ru.kartaopasnosti.data.model.EarlySignalType
import ru.kartaopasnosti.data.model.Corroboration
import ru.kartaopasnosti.data.model.CorroborationStrength
import ru.kartaopasnosti.data.model.EarlySource
import ru.kartaopasnosti.data.model.RegionCatalog

/** Ошибка формата r_signals.json / early_sources.json с русским текстом. */
class EarlySignalFormatException(message: String) : IllegalArgumentException(message)

/**
 * Разбор опубликованного r_signals.json (слой 2) и early_sources.json.
 * Неизвестные поля игнорируются; некорректная отдельная запись пропускается,
 * чтобы одна битая строка не ломала весь ранний слой. Боевой слой не затрагивается.
 */
object EarlySignalParser {
    private val json = Json { ignoreUnknownKeys = true }
    private const val MAX_SIGNALS = 5_000
    private const val DISPLAY_TTL_MS = 120L * 60_000L
    private const val LINK_TTL_MS = 3L * 60L * 60_000L
    /** В раннем пуле Курская область приходит как RU-KUR; канон APK/снапшота — RU-KRS. */
    private val REGION_ALIASES = mapOf("RU-KUR" to "RU-KRS")

    private fun normalizeRegion(raw: String): String {
        val code = raw.trim().uppercase(Locale.ROOT)
        return REGION_ALIASES[code] ?: code
    }

    fun parse(text: String, now: Long): List<EarlySignal> {
        val root = try {
            json.parseToJsonElement(text.trim().removePrefix("\uFEFF"))
        } catch (error: Exception) {
            throw EarlySignalFormatException("r_signals.json: JSON не удалось разобрать: ${error.message ?: "синтаксическая ошибка"}")
        }
        val obj = root as? JsonObject
            ?: throw EarlySignalFormatException("r_signals.json: ожидался JSON-объект, а не ${root::class.simpleName}")
        val array = obj["r_signals"] as? JsonArray
            ?: throw EarlySignalFormatException("r_signals.json: нет массива r_signals")
        if (array.size > MAX_SIGNALS) {
            throw EarlySignalFormatException("r_signals.json: слишком много записей (${array.size}), допустимо не более $MAX_SIGNALS")
        }
        val result = ArrayList<EarlySignal>(array.size)
        array.forEach { element ->
            val signal = (element as? JsonObject)?.let { parseSignal(it, now) }
            if (signal != null) result += signal
        }
        return result.sortedByDescending { it.firstAt }
    }

    fun parseSources(text: String): List<EarlySource> {
        val root = try {
            json.parseToJsonElement(text.trim().removePrefix("\uFEFF"))
        } catch (error: Exception) {
            throw EarlySignalFormatException("early_sources.json: JSON не удалось разобрать: ${error.message ?: "синтаксическая ошибка"}")
        }
        val obj = root as? JsonObject
            ?: throw EarlySignalFormatException("early_sources.json: ожидался JSON-объект")
        val array = obj["sources"] as? JsonArray
            ?: throw EarlySignalFormatException("early_sources.json: нет массива sources")
        return array.mapNotNull { element ->
            val o = element as? JsonObject ?: return@mapNotNull null
            val id = o.str("id")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val regions = (o["regions"] as? JsonArray)
                ?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content?.trim()?.takeIf(String::isNotEmpty) }
                .orEmpty()
            val label = o.str("label")?.takeIf { it.isNotBlank() }
                ?: regions.mapNotNull { RegionCatalog.findForFeed(normalizeRegion(it))?.name }.joinToString(" / ").ifBlank { "—" }
            val enabled = (o["enabled"] as? JsonPrimitive)?.content?.toBooleanStrictOrNull() ?: true
            EarlySource(
                id = id,
                label = label,
                enabled = enabled,
                isOfficial = o.str("source_type")?.lowercase(Locale.ROOT) == "official",
                note = o.str("note")?.takeIf { it.isNotBlank() },
            )
        }
    }

    private fun parseSignal(o: JsonObject, now: Long): EarlySignal? {
        val id = o.str("id")?.takeIf { it.isNotBlank() } ?: return null
        val region = o.str("region")?.let(::normalizeRegion) ?: return null
        if (RegionCatalog.findForFeed(region) == null) return null
        val type = o.str("type")?.let(EarlySignalType::fromWire) ?: return null
        val first = instantOrNull(o.str("first_at")) ?: return null
        val last = instantOrNull(o.str("last_at")) ?: first
        val display = instantOrNull(o.str("display_until")) ?: (last + DISPLAY_TTL_MS)
        val link = instantOrNull(o.str("link_until")) ?: (first + LINK_TTL_MS)
        val sourceIds = (o["source_ids"] as? JsonArray)
            ?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content?.trim()?.takeIf(String::isNotEmpty) }
            .orEmpty()
        val confirmations = (o["confirmations"] as? JsonPrimitive)?.content?.toIntOrNull() ?: sourceIds.size
        val confidence = EarlySignalConfidence.fromWire(o.str("confidence").orEmpty())
            ?: if (confirmations >= 2) EarlySignalConfidence.CONFIDENT else EarlySignalConfidence.WEAK
        val status = EarlySignalStatus.fromWire(o.str("status").orEmpty())
            ?: if (now >= display || now >= link) EarlySignalStatus.EXPIRED_UNCONFIRMED else EarlySignalStatus.ACTIVE
        return EarlySignal(
            id = id,
            regionCode = region,
            type = type,
            place = o.str("place")?.takeIf { it.isNotBlank() },
            sourceIds = sourceIds,
            confirmations = confirmations,
            confidence = confidence,
            firstAt = first,
            lastAt = last,
            displayUntil = display,
            linkUntil = link,
            status = status,
            confirmedBy = o.str("confirmed_by")?.takeIf { it.isNotBlank() },
            confirmedAt = instantOrNull(o.str("confirmed_at")),
            delayMinutes = (o["delay_minutes"] as? JsonPrimitive)?.content?.toDoubleOrNull(),
            clearedAt = instantOrNull(o.str("cleared_at")),
            corroboration = o.optionalCorroboration(),
            sourceText = o.str("source_text")?.takeIf { it.isNotBlank() }?.take(4_000),
        )
    }

    private fun JsonObject.optionalCorroboration(): Corroboration? {
        val element = this["corroboration"] ?: return null
        if (element is JsonNull) return null
        val obj = element as? JsonObject ?: return null
        val rawTypes = obj["types"] as? JsonArray ?: return null
        val types = rawTypes.mapNotNull { item ->
            val primitive = item as? JsonPrimitive
            if (primitive == null || primitive is JsonNull || !primitive.isString) null
            else primitive.content.trim().takeIf { it.isNotEmpty() }
        }
        if (types.isEmpty() || types.size != rawTypes.size) return null
        val strengthPrimitive = obj["strength"] as? JsonPrimitive ?: return null
        if (strengthPrimitive is JsonNull || !strengthPrimitive.isString) return null
        val strength = CorroborationStrength.fromWire(strengthPrimitive.content) ?: return null
        return Corroboration(types.distinct(), strength)
    }

    private fun instantOrNull(raw: String?): Long? {
        val value = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return runCatching { OffsetDateTime.parse(value).toInstant().toEpochMilli() }
            .recoverCatching { Instant.parse(value).toEpochMilli() }
            .getOrNull()
    }

    private fun JsonObject.str(name: String): String? {
        val p = this[name] as? JsonPrimitive ?: return null
        if (p is JsonNull || !p.isString) return null
        return p.content.trim()
    }
}
