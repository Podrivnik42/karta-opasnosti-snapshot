package ru.kartaopasnosti.data.model

import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/** Канонический тип опасности. */
enum class DangerType(
    /** Значение в JSON-ленте. */
    val wireValue: String,
    /** Краткое название типа для ленты событий. */
    val displayTitle: String,
    private val warningPhrase: String,
    private val attackPhrase: String,
) {
    DRONE(
        wireValue = "drone",
        displayTitle = "БПЛА",
        warningPhrase = "Беспилотная опасность",
        attackPhrase = "Угроза атаки БПЛА",
    ),
    MISSILE(
        wireValue = "missile",
        displayTitle = "Ракетная",
        warningPhrase = "Ракетная опасность",
        attackPhrase = "Угроза ракетной атаки",
    ),
    AIR(
        wireValue = "air",
        displayTitle = "Воздушная тревога",
        warningPhrase = "Воздушная опасность",
        attackPhrase = "Угроза воздушной атаки",
    ),
    AVIATION(
        wireValue = "aviation",
        displayTitle = "Авиационная",
        warningPhrase = "Авиационная опасность",
        attackPhrase = "Угроза авиационной атаки",
    ),
    ;

    /** Текст для плашки уведомления зависит от типа и уровня опасности. */
    fun alertPhrase(level: DangerLevel): String = when (level) {
        DangerLevel.WARNING -> warningPhrase
        DangerLevel.ATTACK -> attackPhrase
    }

    companion object {
        /** Разбирает только четыре канонических значения без учёта регистра. */
        fun fromWire(raw: String): DangerType? = when (raw.trim().lowercase(Locale.ROOT)) {
            "drone" -> DRONE
            "missile" -> MISSILE
            "air" -> AIR
            "aviation" -> AVIATION
            else -> null
        }
    }
}

/** Уровень опасности: предупредительный или угроза атаки. */
enum class DangerLevel(
    /** Значение в JSON-ленте. */
    val wireValue: String,
    /** Подпись уровня для ленты событий. */
    val displayTitle: String,
    /** Подпись-надстрочник на плашке уведомления. */
    val bannerCaption: String,
) {
    WARNING(
        wireValue = "warning",
        displayTitle = "Предупредительный уровень",
        bannerCaption = "ПРЕДУПРЕДИТЕЛЬНЫЙ УРОВЕНЬ",
    ),
    ATTACK(
        wireValue = "attack",
        displayTitle = "Угроза атаки",
        bannerCaption = "УГРОЗА АТАКИ",
    ),
    ;

    companion object {
        /** Разбирает warning/attack без учёта регистра. */
        fun fromWire(raw: String): DangerLevel? = when (raw.trim().lowercase(Locale.ROOT)) {
            "warning" -> WARNING
            "attack" -> ATTACK
            else -> null
        }
    }
}

/** Статус записи: действующая тревога или отбой/отмена. */
enum class DangerStatus(val wireValue: String) {
    ACTIVE("active"),
    CANCEL("cancel"),
    ;

    companion object {
        /** Разбирает active/cancel без учёта регистра. */
        fun fromWire(raw: String): DangerStatus? = when (raw.trim().lowercase(Locale.ROOT)) {
            "active" -> ACTIVE
            "cancel" -> CANCEL
            else -> null
        }
    }
}

/** Режим источника данных. */
enum class DataSourceMode { DEMO, REMOTE }

/** Состояние соединения с выбранным источником. */
enum class ConnectionStatus { CONNECTING, ONLINE, ERROR }

/**
 * Одна запись JSON-ленты после проверки.
 *
 * @param level уровень опасности: предупредительный или угроза атаки.
 * @param status active — тревога действует, cancel — отбой/отмена.
 * @param activatedAt время последнего активного объявления «HH:MM» либо null,
 * если поле отсутствует в старом снапшоте или не задано источником.
 * @param updatedAt исходная метка updated_at: ISO-8601 со смещением либо epoch в секундах/миллисекундах.
 */
data class DangerRecord(
    val regionCode: String,
    val regionName: String,
    val dangerType: DangerType,
    val level: DangerLevel,
    val status: DangerStatus,
    val activatedAt: String?,
    val updatedAt: String,
    /** Город для городского события; null — областное событие. */
    val place: String? = null,
    /** corroboration из snapshot_v2; null — старый кэш/legacy без бейджа. */
    val corroboration: Corroboration? = null,
    /** Д-10: расстояние до ближайшей точки границы РФ, км (snapshot_v2; старый снапшот → null). */
    val borderDistanceKm: Double? = null,
    /** Д-10: зона удалённости из snapshot_v2; null — поле отсутствует (старый снапшот). */
    val borderZone: String? = null,
    /** v0.10.45: необязательный исходный текст поста/уведомления источника — только для выбора живой формулировки. */
    val sourceText: String? = null,
) {
    /** Удобный признак действующей тревоги для монитора и тестов. */
    val active: Boolean get() = status == DangerStatus.ACTIVE

    val key: DangerKey get() = DangerKey(regionCode, dangerType, normalizedPlaceKey(place))
}

/**
 * Ключ события v0.7: пара регион + тип. Уровень является атрибутом пары,
 * а повторное объявление различается по activatedAt.
 */
data class DangerKey(
    val regionCode: String,
    val dangerType: DangerType,
    /** Городской уровень различается по place; у областного события place=null. */
    val place: String? = null,
) 

/** Ключ места без учёта регистра и лишних пробелов; пустое значение — областной уровень. */
private fun normalizedPlaceKey(place: String?): String? =
    place?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }

/** Активная угроза из снапшота: подсветка региона, статус карты и автозум. */
data class ActiveDanger(
    val regionCode: String,
    val regionName: String,
    val dangerType: DangerType,
    val level: DangerLevel,
    val activatedAt: String?,
    val since: Long,
    val sourceUpdatedAt: String,
    val place: String? = null,
    val corroboration: Corroboration? = null,
) {
    val key: DangerKey get() = DangerKey(regionCode, dangerType, normalizedPlaceKey(place))

    /** Текст плашки: «<Регион>: <каноническая фраза типа и уровня>». */
    val bannerText: String get() = "$regionName: ${dangerType.alertPhrase(level)}"
}

/** Тип записи в ленте событий. */
enum class EventKind { ALERT, ALL_CLEAR }

/**
 * Ключ дедупликации истории v0.9: region_code + danger_type + activated_at.
 * Если activated_at отсутствует/null/пуст, вместо него подставляется дата
 * последнего успешного опроса (день события occurredAt в локальном часовом поясе).
 */
fun historyDedupKey(
    regionCode: String,
    dangerType: DangerType,
    activatedAt: String?,
    occurredAt: Long,
    place: String? = null,
): String {
    val announcement = activatedAt?.trim()?.takeIf { it.isNotEmpty() }
        ?: Instant.ofEpochMilli(occurredAt).atZone(ZoneId.systemDefault()).toLocalDate().toString()
    val base = "$regionCode|${dangerType.wireValue}|$announcement"
    return if (place.isNullOrBlank()) base else "$base|${place.trim().lowercase(Locale.ROOT)}"
}

/**
 * Событие ленты: время обнаружения, регион, тип, уровень, activated_at
 * и вид события. ALERT — новое объявление или повтор без отбоя,
 * ALL_CLEAR — отбой/снятие записи; история этих событий не удаляется.
 *
 * [dedupKey] присваивается при добавлении записи и сохраняется в JSON истории,
 * чтобы ключ не зависел от смены часового пояса после перезапуска.
 */
data class DangerEvent(
    val id: Long,
    val occurredAt: Long,
    val regionCode: String,
    val regionName: String,
    val dangerType: DangerType,
    val level: DangerLevel,
    val activatedAt: String?,
    val kind: EventKind,
    val place: String? = null,
    val dedupKey: String = historyDedupKey(regionCode, dangerType, activatedAt, occurredAt, place),
    val corroboration: Corroboration? = null,
    val borderDistanceKm: Double? = null,
    val borderZone: String? = null,
    /** v0.10.45: исходные слова источника для лексикона уведомлений; на классификацию и статистику не влияет. */
    val sourceText: String? = null,
) {
    val key: DangerKey get() = DangerKey(regionCode, dangerType, normalizedPlaceKey(place))

    /** Текст событийной плашки: «<Регион>: <каноническая фраза типа и уровня>». */
    val bannerText: String get() = "$regionName: ${dangerType.alertPhrase(level)}"

}

/** Обновления, которые источник или ViewModel передают в монитор состояния. */
sealed interface DangerUpdate {
    /** Сброс активных угроз при смене источника; накопленная история ленты сохраняется. */
    data object Reset : DangerUpdate

    /** Источник начал подключение; прежние активные угрозы не сбрасываются. */
    data object Connecting : DangerUpdate

    /** Д-6: очистить только историю ленты; снапшот, активные угрозы и настройки не трогаются. */
    data object ClearHistory : DangerUpdate

    /**
     * Успешный снимок состояния. Список считается полным: если ранее активная
     * пара region_code + danger_type исчезла, она получает отбой.
     */
    data class Snapshot(
        val records: List<DangerRecord>,
        val receivedAt: Long,
    ) : DangerUpdate

    /** Ошибка получения очередного снимка. Последние успешные данные сохраняются. */
    data class Failure(
        val message: String,
        val at: Long,
    ) : DangerUpdate
}
