package ru.kartaopasnosti.ui.alerts

import java.util.Locale
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import ru.kartaopasnosti.data.model.DangerEvent
import ru.kartaopasnosti.data.model.DangerType
import ru.kartaopasnosti.data.model.EarlySignal
import ru.kartaopasnosti.data.model.EarlySignalType
import ru.kartaopasnosti.data.model.EventKind
import ru.kartaopasnosti.data.model.hasOfficialConfirmation

/** Шесть разновидностей живой лексики. Это только слой формулировок, не категории статистики. */
enum class ThreatLexiconKind(val wire: String) {
    STRIKE_DRONE("strike_drone"),
    RECON_DRONE("recon_drone"),
    FPV("fpv"),
    MISSILE("missile"),
    AERO("aero"),
    AIR_DEFENSE("air_defense"),
}

enum class NotificationSpeechStatus(val wire: String) {
    EARLY("early"),
    CONFIRMED("confirmed"),
    BATTLE("battle"),
}

data class LexicalPhrase(
    val kind: ThreatLexiconKind,
    val text: String,
    val fromSource: Boolean,
)

@Serializable
private data class RawVariant(val text: String, val source: List<String> = emptyList())

@Serializable
private data class RawKind(val variants: List<RawVariant>)

@Serializable
private data class RawLexicon(
    val version: Int = 1,
    @kotlinx.serialization.SerialName("kind_order") val kindOrder: List<String>,
    val kinds: Map<String, RawKind>,
    @kotlinx.serialization.SerialName("tts_templates") val ttsTemplates: Map<String, String>,
)

/**
 * Живой словарь уведомлений загружается из classpath-ресурса `notification_lexicon.json`
 * (тот же файл входит в APK). Внутренние DangerType/EarlySignalType и статистика не меняются:
 * словарь выбирает только формулировку для уже классифицированного сигнала.
 */
class NotificationLexicon private constructor(
    private val order: List<ThreatLexiconKind>,
    private val variantsByKind: Map<ThreatLexiconKind, List<RawVariant>>,
    private val ttsTemplates: Map<NotificationSpeechStatus, String>,
) {
    fun variants(kind: ThreatLexiconKind): List<String> = variantsByKind.getValue(kind).map { it.text }

    /** Слова исходного поста имеют приоритет над типом по умолчанию. */
    fun resolveKind(defaultKind: ThreatLexiconKind, sourceText: String?): ThreatLexiconKind {
        val text = normalize(sourceText) ?: return defaultKind
        return order.firstOrNull { kind ->
            variantsByKind.getValue(kind).any { variant -> variant.source.any { normalize(it)?.let(text::contains) == true } }
        } ?: defaultKind
    }

    fun phrase(
        defaultKind: ThreatLexiconKind,
        status: NotificationSpeechStatus,
        seed: Int,
        sourceText: String? = null,
        place: String? = null,
    ): LexicalPhrase {
        val kind = resolveKind(defaultKind, sourceText)
        val variants = variantsByKind.getValue(kind)
        val lower = normalize(sourceText)
        if (lower != null) {
            for (variant in variants) {
                if (variant.source.any { normalize(it)?.let(lower::contains) == true }) {
                    resolve(variant.text, sourceText, place)?.let { return LexicalPhrase(kind, it, fromSource = true) }
                }
            }
        }
        val start = Math.floorMod(seed + status.ordinal * 31, variants.size)
        for (offset in variants.indices) {
            val variant = variants[(start + offset) % variants.size]
            resolve(variant.text, sourceText, place)?.let { return LexicalPhrase(kind, it, fromSource = false) }
        }
        error("Lexicon kind ${kind.wire} has no usable variants")
    }

    fun speechText(status: NotificationSpeechStatus, region: String, phrase: LexicalPhrase): String =
        ttsTemplates.getValue(status)
            .replace("{region}", region.trim())
            .replace("{variant}", sentenceCase(phrase.text))

    fun phraseForEarly(signal: EarlySignal): LexicalPhrase {
        val status = if (signal.hasOfficialConfirmation()) NotificationSpeechStatus.CONFIRMED else NotificationSpeechStatus.EARLY
        return phrase(defaultKind(signal.type), status, signal.id.hashCode(), signal.sourceText, signal.place)
    }

    fun phraseForBattle(event: DangerEvent): LexicalPhrase =
        phrase(defaultKind(event.dangerType), NotificationSpeechStatus.BATTLE, battleSeed(event), event.sourceText, event.place)

    private fun resolve(template: String, sourceText: String?, place: String?): String? {
        if (!template.contains("{target}")) return template
        val target = extractTarget(sourceText) ?: place?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return template.replace("{target}", target)
    }

    private fun extractTarget(sourceText: String?): String? {
        val text = sourceText?.replace('\u00a0', ' ') ?: return null
        for (pattern in TARGET_PATTERNS) {
            val match = pattern.find(text) ?: continue
            val target = match.groupValues[1].trim().trimEnd('.', ',', '!', '?', ';', ':')
            if (target.isNotEmpty()) return target
        }
        return null
    }

    companion object {
        const val RESOURCE = "notification_lexicon.json"
        private val TARGET_PATTERNS = listOf(
            Regex("""бпла\s+(?:летит|курс(?:ом)?|в\s+направлении|направляется)\s+(?:на\s+|в\s+направлении\s+|в\s+сторону\s+)?([А-ЯЁA-Z][А-ЯЁA-Zа-яёa-z0-9_\-]+)""", RegexOption.IGNORE_CASE),
            Regex("""дрон[а-яё]*\s+(?:летит|курс(?:ом)?|в\s+направлении)\s+(?:на\s+|в\s+направлении\s+|в\s+сторону\s+)?([А-ЯЁA-Z][А-ЯЁA-Zа-яёa-z0-9_\-]+)""", RegexOption.IGNORE_CASE),
        )

        val shared: NotificationLexicon by lazy { load() }

        fun defaultKind(type: DangerType): ThreatLexiconKind = when (type) {
            DangerType.DRONE -> ThreatLexiconKind.STRIKE_DRONE
            DangerType.MISSILE -> ThreatLexiconKind.MISSILE
            DangerType.AIR, DangerType.AVIATION -> ThreatLexiconKind.AERO
        }

        fun defaultKind(type: EarlySignalType): ThreatLexiconKind = when (type) {
            EarlySignalType.DRONE -> ThreatLexiconKind.STRIKE_DRONE
            EarlySignalType.RECON -> ThreatLexiconKind.RECON_DRONE
            EarlySignalType.FPV -> ThreatLexiconKind.FPV
            EarlySignalType.MISSILE -> ThreatLexiconKind.MISSILE
            EarlySignalType.AVIATION -> ThreatLexiconKind.AERO
        }

        fun battleSeed(event: DangerEvent): Int =
            (event.id.hashCode() * 31 + event.regionCode.hashCode() * 17 + event.dangerType.ordinal)

        fun feedBody(phrase: LexicalPhrase): String = sentenceCase(phrase.text).trimEnd('.') + "."

        fun earlyFeedBody(signal: EarlySignal): String = feedBody(shared.phraseForEarly(signal))

        fun battleFeedBody(event: DangerEvent): String? =
            if (event.kind == EventKind.ALERT) feedBody(shared.phraseForBattle(event)) else null

        fun load(): NotificationLexicon {
            val loader = NotificationLexicon::class.java.classLoader
                ?: Thread.currentThread().contextClassLoader
                ?: error("No classloader for $RESOURCE")
            val stream = loader.getResourceAsStream(RESOURCE)
                ?: error("Notification lexicon resource is missing: $RESOURCE")
            val raw = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            return parse(raw)
        }

        fun parse(rawJson: String): NotificationLexicon {
            val json = Json { ignoreUnknownKeys = true }
            val raw = json.decodeFromString(RawLexicon.serializer(), rawJson)
            val order = raw.kindOrder.map { name ->
                ThreatLexiconKind.entries.firstOrNull { it.wire == name }
                    ?: error("Unknown lexicon kind: $name")
            }
            val kinds = ThreatLexiconKind.entries.associateWith { kind ->
                val value = raw.kinds[kind.wire] ?: error("Lexicon kind is missing: ${kind.wire}")
                require(value.variants.isNotEmpty()) { "Lexicon kind ${kind.wire} has no variants" }
                require(value.variants.all { it.text.isNotBlank() }) { "Blank lexicon variant in ${kind.wire}" }
                value.variants
            }
            val templates = NotificationSpeechStatus.entries.associateWith { status ->
                raw.ttsTemplates[status.wire]?.takeIf { it.isNotBlank() }
                    ?: error("TTS template is missing: ${status.wire}")
            }
            return NotificationLexicon(order, kinds, templates)
        }

        private fun normalize(value: String?): String? =
            value?.lowercase(Locale.ROOT)?.replace('ё', 'е')?.replace('\u00a0', ' ')?.trim()?.takeIf { it.isNotEmpty() }

        private fun sentenceCase(value: String): String {
            val trimmed = value.trim()
            if (trimmed.isEmpty()) return trimmed
            return trimmed.replaceFirstChar { ch -> if (ch.isLowerCase()) ch.titlecase(Locale.ROOT) else ch.toString() }
        }
    }
}
