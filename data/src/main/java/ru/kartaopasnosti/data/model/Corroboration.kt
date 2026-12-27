package ru.kartaopasnosti.data.model

import kotlinx.serialization.Serializable

/** Сила гетерогенного подтверждения события (MS-3b). */
@Serializable
enum class CorroborationStrength(val wireValue: String) {
    STRONG("strong"),
    WEAK("weak"),
    NONE("none"),
    ;

    companion object {
        fun fromWire(raw: String): CorroborationStrength? =
            entries.firstOrNull { it.wireValue == raw.trim().lowercase() }
    }
}

/** Объект corroboration из опубликованного snapshot_v2 (только серверное поле). */
@Serializable
data class Corroboration(
    val types: List<String>,
    val strength: CorroborationStrength,
) {
    /** Текст бейджа боевой строки; none и отсутствие поля — без бейджа. */
    fun badgeText(): String? = when (strength) {
        CorroborationStrength.STRONG -> if ("official" in types) {
            "ПОДТВЕРЖДЕНО ОФИЦИАЛЬНО"
        } else {
            "ПОДТВЕРЖДЕНО ${types.distinct().size} ИСТОЧНИКАМИ"
        }
        CorroborationStrength.WEAK -> "ЧАСТИЧНО ПОДТВЕРЖДЕНО"
        CorroborationStrength.NONE -> null
    }
}
