package ru.kartaopasnosti.data.model

import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.Locale
import kotlin.math.roundToInt

/** Тип раннего сигнала из r_signals.json (5 значений словаря слоя 2). */
enum class EarlySignalType(val wireValue: String, val displayTitle: String) {
    DRONE("drone", "БПЛА"),
    FPV("fpv", "ФПВ"),
    MISSILE("missile", "ракетная опасность"),
    AVIATION("aviation", "авиационная опасность"),
    RECON("recon", "разведка"),
    ;

    companion object {
        fun fromWire(raw: String): EarlySignalType? =
            entries.firstOrNull { it.wireValue == raw.trim().lowercase(Locale.ROOT) }
    }
}

/** Уверенность раннего сигнала: weak = один источник, confident = ≥2 независимых источника. */
enum class EarlySignalConfidence(val wireValue: String) {
    WEAK("weak"),
    CONFIDENT("confident"),
    ;

    companion object {
        fun fromWire(raw: String): EarlySignalConfidence? =
            entries.firstOrNull { it.wireValue == raw.trim().lowercase(Locale.ROOT) }
    }
}

/** Жизненный цикл раннего сигнала из опубликованного r_signals.json. */
enum class EarlySignalStatus(val wireValue: String) {
    ACTIVE("active"),
    EXPIRED_DISPLAY("expired_display"),
    EXPIRED_UNCONFIRMED("expired_unconfirmed"),
    CONFIRMED_OFFICIAL("confirmed_official"),
    CLEARED_BY_SOURCE("cleared_by_source"),
    ;

    companion object {
        fun fromWire(raw: String): EarlySignalStatus? =
            entries.firstOrNull { it.wireValue == raw.trim().lowercase(Locale.ROOT) }
    }
}

/**
 * Один ранний сигнал. Не смешивается с боевыми [DangerEvent]/[DangerRecord]:
 * собственный id, собственный жизненный цикл, отдельная лента и отдельный звук.
 */
data class EarlySignal(
    val id: String,
    val regionCode: String,
    val type: EarlySignalType,
    val place: String?,
    val sourceIds: List<String>,
    val confirmations: Int,
    val confidence: EarlySignalConfidence,
    val firstAt: Long,
    val lastAt: Long,
    val displayUntil: Long,
    val linkUntil: Long,
    val status: EarlySignalStatus,
    val confirmedBy: String? = null,
    val confirmedAt: Long? = null,
    val delayMinutes: Double? = null,
    val clearedAt: Long? = null,
    val corroboration: Corroboration? = null,
    /** v0.10.45: необязательный исходный текст поста (r_signals.source_text) для живой формулировки. */
    val sourceText: String? = null,
) {
    val regionName: String
        get() = RegionCatalog.findForFeed(regionCode)?.name ?: regionCode

    val confident: Boolean
        get() = confidence == EarlySignalConfidence.CONFIDENT || confirmations >= 2

    val visibleOnMap: Boolean
        get() = status == EarlySignalStatus.ACTIVE

    /** Момент активации раннего сигнала (first_at, уже абсолютный epoch после строгого разбора TZ). */
    val activatedAt: Long
        get() = firstAt

    /**
     * TTL системного уведомления слоя 2 в ленте: 15 минут от activated_at,
     * а не от последнего поста/display_until сервера. Абсолютный epoch, без
     * локального времени устройства.
     */
    val notificationExpiresAt: Long
        get() = activatedAt + EARLY_NOTIFICATION_TTL_MS

    /** Д-7: карта показывает ранний сигнал до 120 минут (не менее серверного display_until). */
    val mapExpiresAt: Long
        get() = maxOf(displayUntil, activatedAt + EARLY_MAP_TTL_MS)

    /** Бейдж подтверждённого уведомления; null — уведомление ещё не подтверждено. */
    val notificationBadge: String?
        get() = if (status == EarlySignalStatus.CONFIRMED_OFFICIAL) {
            delayMinutes?.let { "подтверждено через ${it.roundToInt()} мин" } ?: "подтверждено официально"
        } else {
            null
        }
}

/** TTL системного уведомления слоя 2 (с момента activated_at). */
const val EARLY_NOTIFICATION_TTL_MS = 15L * 60_000L

/** Д-7: TTL раннего слоя на карте — 120 минут (паритет с TTL боевых 120 минут). */
const val EARLY_MAP_TTL_MS = 120L * 60_000L

fun earlySignalVisibleOnMap(signal: EarlySignal, now: Long): Boolean =
    signal.status == EarlySignalStatus.ACTIVE && now >= signal.activatedAt && now < signal.mapExpiresAt

/** Жёлтые ранние регионы: только ACTIVE в новом 120-минутном окне и не под активным боем. */
fun earlyYellowRegionCodes(
    signals: List<EarlySignal>,
    enabled: Boolean,
    now: Long,
    activeRegionCodes: Set<String>,
): List<String> = if (!enabled) emptyList() else signals
    .filter { earlySignalVisibleOnMap(it, now) && it.regionCode !in activeRegionCodes }
    .map { it.regionCode }
    .distinct()

/** Подтверждённые официально ранние сигналы отображаются красной боевой палитрой. */
fun earlyConfirmedRegionCodes(signals: List<EarlySignal>, enabled: Boolean): List<String> =
    if (!enabled) emptyList() else signals
        .filter { it.status == EarlySignalStatus.CONFIRMED_OFFICIAL }
        .map { it.regionCode }
        .distinct()

/** Д-8: подтверждение официально — статусом confirmed_official или strong corroboration с official. */
fun EarlySignal.hasOfficialConfirmation(): Boolean =
    status == EarlySignalStatus.CONFIRMED_OFFICIAL ||
        corroboration?.let { it.strength == CorroborationStrength.STRONG && "official" in it.types } == true

fun confirmedEarlySignals(signals: List<EarlySignal>): List<EarlySignal> =
    signals.filter { it.hasOfficialConfirmation() }

fun newestConfirmedEarlySignal(signals: List<EarlySignal>): EarlySignal? =
    confirmedEarlySignals(signals).maxByOrNull { it.lastAt }

fun confirmedEarlyCounterShouldShow(count: Int): Boolean = count > 0

fun confirmedEarlyCounterText(count: Int): String = "ПОДТВЕРЖДЁННЫХ: $count"

/**
 * Видимость системного уведомления слоя 2 в ленте. Баннеры on-screen к этой
 * функции не относятся: у них отдельный planned-таймер 10 секунд.
 */
fun earlyNotificationVisible(signal: EarlySignal, now: Long): Boolean = when (signal.status) {
    EarlySignalStatus.ACTIVE -> now >= signal.activatedAt && now < signal.notificationExpiresAt
    EarlySignalStatus.CONFIRMED_OFFICIAL -> true
    else -> false
}

/**
 * Единый источник для ленты и счётчика РАННИХ: выключенный слой не отдаёт
 * ни одного уведомления; confirmed остаётся с бейджем, active — только в окне TTL.
 */
fun earlyVisibleNotifications(
    signals: List<EarlySignal>,
    enabled: Boolean,
    now: Long,
): List<EarlySignal> = if (!enabled) {
    emptyList()
} else {
    signals.filter { earlyNotificationVisible(it, now) }.sortedByDescending { it.lastAt }
}

/** Для настроек: «В окне 15 мин» — чистое временное окно activated_at..activated_at+15 мин. */
fun earlySignalsIn15MinWindowCount(signals: List<EarlySignal>, now: Long): Int =
    signals.count { now >= it.activatedAt && now < it.notificationExpiresAt }

/** Компактный индикатор РАННИХ на карте: только включённый слой и N>0; иначе карта чистая. */
fun earlyCounterShouldShow(enabled: Boolean, visibleCount: Int): Boolean =
    enabled && visibleCount > 0

/** Публичный источник раннего слоя из early_sources.json. */
data class EarlySource(
    val id: String,
    val label: String,
    val enabled: Boolean,
    val isOfficial: Boolean,
    val note: String? = null,
)

/** Метрики раннего слоя за окно 24/48 ч, посчитанные по опубликованному r_signals.json. */
data class EarlySignalStats(
    val hours: Int,
    val total: Int,
    val confirmedOfficial: Int,
    val expiredUnconfirmed: Int,
    val expiredDisplay: Int,
    val active: Int,
    val clearedBySource: Int,
    val confident: Int,
    val weak: Int,
) {
    val shareConfirmed: Double get() = if (total == 0) 0.0 else confirmedOfficial.toDouble() / total
    val shareExpiredUnconfirmed: Double get() = if (total == 0) 0.0 else expiredUnconfirmed.toDouble() / total
}

/** Метрики раннего слоя за окно 24/48 ч по текущему опубликованному набору r_signals. */
fun earlySignalStats(signals: List<EarlySignal>, hours: Int, now: Long): EarlySignalStats {
    val from = now - hours * 3_600_000L
    val rows = signals.filter { it.firstAt in from..(now + 60_000L) }
    fun count(status: EarlySignalStatus) = rows.count { it.status == status }
    return EarlySignalStats(
        hours = hours,
        total = rows.size,
        confirmedOfficial = count(EarlySignalStatus.CONFIRMED_OFFICIAL),
        expiredUnconfirmed = count(EarlySignalStatus.EXPIRED_UNCONFIRMED),
        expiredDisplay = count(EarlySignalStatus.EXPIRED_DISPLAY),
        active = count(EarlySignalStatus.ACTIVE),
        clearedBySource = count(EarlySignalStatus.CLEARED_BY_SOURCE),
        confident = rows.count { it.confidence == EarlySignalConfidence.CONFIDENT || it.confirmations >= 2 },
        weak = rows.count { it.confidence != EarlySignalConfidence.CONFIDENT && it.confirmations < 2 },
    )
}

/**
 * Абсолютный момент официального activated_at (ISO с offset, ISO без offset = UTC+3,
 * устаревшее HH:MM = Москва). Некорректное/отсутствующее значение — null.
 */
fun officialEventInstant(event: DangerEvent, now: Long): Long? {
    val raw = event.activatedAt?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    try {
        return OffsetDateTime.parse(raw).toInstant().toEpochMilli()
    } catch (_: Exception) {
        // try next
    }
    try {
        return Instant.parse(raw).toEpochMilli()
    } catch (_: Exception) {
        // try HH:MM
    }
    val match = Regex("""^(\d{1,2}):(\d{2})$""").matchEntire(raw) ?: return null
    val hour = match.groupValues[1].toIntOrNull() ?: return null
    val minute = match.groupValues[2].toIntOrNull() ?: return null
    if (hour !in 0..23 || minute !in 0..59) return null
    val offset = ZoneOffset.ofHours(3)
    val nowInstant = Instant.ofEpochMilli(now)
    val nowMoscow = nowInstant.atOffset(offset)
    var time = nowMoscow.toLocalDate().atTime(hour, minute).atOffset(offset)
    if (time.toInstant() > nowInstant) time = time.minusDays(1)
    return time.toInstant().toEpochMilli()
}

/**
 * Для боевого ALERT: через сколько минут после самого раннего подтверждённого раннего
 * сигнала того же региона/типа пришло официальное событие (в окне 3 ч). null — связки нет.
 */
fun earlyOfficialLinkDelay(event: DangerEvent, signals: List<EarlySignal>, now: Long): Int? {
    if (event.kind != EventKind.ALERT) return null
    val instant = officialEventInstant(event, now) ?: return null
    val earliest = signals.asSequence()
        .filter {
            it.status == EarlySignalStatus.CONFIRMED_OFFICIAL &&
                it.regionCode == event.regionCode &&
                it.type.wireValue == event.dangerType.wireValue &&
                instant in it.firstAt..it.linkUntil
        }
        .minByOrNull { it.firstAt } ?: return null
    return maxOf(0, ((instant - earliest.firstAt) / 60_000.0).roundToInt())
}
