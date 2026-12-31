package ru.kartaopasnosti.data.source

import android.util.Log
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.util.Locale
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import ru.kartaopasnosti.data.model.DangerRecord
import ru.kartaopasnosti.data.model.Corroboration
import ru.kartaopasnosti.data.model.normalizeBorderZone
import ru.kartaopasnosti.data.model.CorroborationStrength
import ru.kartaopasnosti.data.model.DangerLevel
import ru.kartaopasnosti.data.model.DangerStatus
import ru.kartaopasnosti.data.model.DangerType
import ru.kartaopasnosti.data.model.RegionCatalog

/** Ошибка формата удалённой ленты с понятным пользователю русским текстом. */
class DangerFeedFormatException(message: String) : IllegalArgumentException(message)

/**
 * Разбор и строгая проверка JSON-массива записей опасности по каноническому словарю.
 *
 * Обязательные поля:
 * - region_code — код региона из RegionCatalog или территории с полигоном в regions.json;
 * - danger_type — drone, missile, air или aviation;
 * - level — warning или attack;
 * - status — active или cancel;
 * - updated_at — ISO-8601 со смещением либо положительный epoch;
 * - activated_at — необязательное поле: ISO-8601 со смещением, ISO-8601 без
 *   смещения (трактуется как UTC+3) либо устаревшее «HH:MM» (UTC+3); null.
 * - place — необязательное название города или null для областного события.
 * Лишние поля игнорируются. Ключ записи — region_code + danger_type + activated_at + place
 * (как у коннектора v0.4). Записи с разным activated_at допустимы; запись с полностью
 * совпадающим ключом тихо игнорируется с диагностикой уровня info, а не ошибкой ленты.
 */
object DangerFeedParser {
    private const val TAG = "DangerFeedParser"
    private val json = Json { ignoreUnknownKeys = true }
    private val ACTIVATED_AT_REGEX = Regex("^(?:[01]\\d|2[0-3]):[0-5]\\d$")
    private const val MAX_RECORDS = 5_000

    @Throws(DangerFeedFormatException::class)
    fun parse(text: String): List<DangerRecord> {
        val source = text.trim().removePrefix("\uFEFF").trim()
        if (source.isEmpty()) {
            throw DangerFeedFormatException("Ответ пустой: ожидался JSON-массив")
        }
        val root = try {
            json.parseToJsonElement(source)
        } catch (error: SerializationException) {
            throw DangerFeedFormatException("JSON не удалось разобрать: ${error.message ?: "синтаксическая ошибка"}")
        } catch (error: IllegalArgumentException) {
            throw DangerFeedFormatException("JSON не удалось разобрать: ${error.message ?: "синтаксическая ошибка"}")
        }
        val array: JsonArray = when (root) {
            is JsonArray -> root
            is JsonObject -> root["events"] as? JsonArray
                ?: throw DangerFeedFormatException("Ожидался JSON-массив или snapshot_v2 с полем events, а не объект без events")
            else -> throw DangerFeedFormatException("Ожидался JSON-массив записей, а не ${root::class.simpleName}")
        }
        if (array.size > MAX_RECORDS) {
            throw DangerFeedFormatException("Слишком много записей: ${array.size}, допустимо не более $MAX_RECORDS")
        }

        val seen = HashSet<String>()
        val result = ArrayList<DangerRecord>(array.size)
        array.forEachIndexed { index, element ->
            val obj = element as? JsonObject
                ?: fail(index, "элемент должен быть объектом")

            val rawCode = obj.requiredString("region_code", index)
            val code = rawCode.trim().uppercase(Locale.ROOT)
            val region = RegionCatalog.findForFeed(code)
                ?: fail(index, "неизвестный region_code=$code (в записи «$rawCode»)")

            val rawType = obj.requiredString("danger_type", index)
            val type = DangerType.fromWire(rawType)
                ?: fail(index, "неизвестный danger_type «$rawType»; допустимы drone, missile, air и aviation")

            val rawLevel = obj.requiredString("level", index)
            val level = DangerLevel.fromWire(rawLevel)
                ?: fail(index, "неизвестный level «$rawLevel»; допустимы warning и attack")

            val rawStatus = obj.requiredString("status", index)
            val status = DangerStatus.fromWire(rawStatus)
                ?: fail(index, "неизвестный status «$rawStatus»; допустимы active и cancel")

            val updatedAt = obj.requiredUpdatedAt(index)
            val activatedAt = obj.optionalActivatedAt(index)
            val place = obj.optionalPlace(index)
            val corroboration = obj.optionalCorroboration()
            val borderDistanceKm = obj.optionalBorderDistanceKm()
            val borderZone = obj.optionalBorderZone()
            val sourceText = obj.optionalSourceText()
            val key = listOf(
                region.code,
                type.wireValue,
                activatedAt.orEmpty(),
                place.orEmpty().lowercase(Locale.ROOT),
            ).joinToString("|")
            if (!seen.add(key)) {
                // Точный дубль (включая activated_at) — не ошибка ленты. Первая запись
                // уже принята; последующая игнорируется, источник остаётся ONLINE.
                Log.i(
                    TAG,
                    "Запись №${index + 1} точно дублирует принятую: " +
                        "region_code=${region.code}, danger_type=${type.wireValue}, " +
                        "activated_at=${activatedAt ?: "null"}, place=${place ?: "null"} — игнорирую",
                )
                return@forEachIndexed
            }

            result += DangerRecord(
                regionCode = region.code,
                regionName = region.name,
                dangerType = type,
                level = level,
                status = status,
                activatedAt = activatedAt,
                updatedAt = updatedAt,
                place = place,
                corroboration = corroboration,
                borderDistanceKm = borderDistanceKm,
                borderZone = borderZone,
                sourceText = sourceText,
            )
        }
        return result
    }

    private fun JsonObject.requiredString(name: String, index: Int): String {
        val primitive = this[name] as? JsonPrimitive
        if (primitive == null || primitive is JsonNull || !primitive.isString) {
            fail(index, "поле $name обязательно и должно быть строкой")
        }
        val value = primitive.content.trim()
        if (value.isEmpty()) fail(index, "поле $name не должно быть пустым")
        return value
    }

    private fun JsonObject.optionalActivatedAt(index: Int): String? {
        val element = this["activated_at"] ?: return null
        if (element is JsonNull) return null
        val primitive = element as? JsonPrimitive
        if (primitive == null || !primitive.isString) {
            fail(index, "поле activated_at должно быть строкой ISO-8601 или HH:MM (UTC+3), либо null")
        }
        val value = primitive.content.trim()
        val legacyTime = ACTIVATED_AT_REGEX.matches(value)
        val isoWithOffset = runCatching { OffsetDateTime.parse(value) }.isSuccess ||
            runCatching { Instant.parse(value) }.isSuccess
        val isoMoscowWallClock = runCatching { LocalDateTime.parse(value) }.isSuccess
        if (!legacyTime && !isoWithOffset && !isoMoscowWallClock) {
            fail(index, "поле activated_at должно быть строкой ISO-8601 или HH:MM (UTC+3), либо null")
        }
        return value
    }

    private fun JsonObject.optionalPlace(index: Int): String? {
        val element = this["place"] ?: return null
        if (element is JsonNull) return null
        val primitive = element as? JsonPrimitive
        if (primitive == null || !primitive.isString) {
            fail(index, "поле place должно быть названием города или null")
        }
        return primitive.content.trim().takeIf { it.isNotEmpty() }
    }

    /** Необязательный текст источника для лексикона; старые/битые значения просто игнорируются. */
    private fun JsonObject.optionalSourceText(): String? {
        val element = this["source_text"] ?: return null
        if (element is JsonNull) return null
        val primitive = element as? JsonPrimitive ?: return null
        if (!primitive.isString) return null
        return primitive.content.trim().takeIf { it.isNotEmpty() }?.take(4_000)
    }

    /** Необязательное corroboration: отсутствие/битое значение не ломает старый кэш. */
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

    private fun JsonObject.optionalBorderDistanceKm(): Double? {
        val primitive = this["border_distance_km"] as? JsonPrimitive ?: return null
        if (primitive is JsonNull || primitive.isString) return null
        return primitive.content.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 }
    }

    private fun JsonObject.optionalBorderZone(): String? {
        val primitive = this["border_zone"] as? JsonPrimitive ?: return null
        if (primitive is JsonNull || !primitive.isString) return null
        return normalizeBorderZone(primitive.content)
    }

    private fun JsonObject.requiredUpdatedAt(index: Int): String {
        val primitive = this["updated_at"] as? JsonPrimitive
        if (primitive == null || primitive is JsonNull) {
            fail(index, "поле updated_at обязательно")
        }
        val raw = primitive.content.trim()
        if (raw.isEmpty()) fail(index, "поле updated_at не должно быть пустым")
        if (primitive.isString) {
            val valid = runCatching { OffsetDateTime.parse(raw) }.isSuccess ||
                runCatching { Instant.parse(raw) }.isSuccess ||
                runCatching { LocalDateTime.parse(raw) }.isSuccess
            if (!valid) {
                fail(index, "updated_at должно быть ISO-8601 со смещением, например 2026-12-21T17:30:05Z")
            }
            return raw
        }
        val epoch = raw.toLongOrNull()
        if (epoch == null || epoch <= 0L) {
            fail(index, "числовое updated_at должно быть положительным epoch в секундах или миллисекундах")
        }
        return epoch.toString()
    }

    private fun fail(index: Int, message: String): Nothing {
        throw DangerFeedFormatException("Запись №${index + 1}: $message")
    }
}
