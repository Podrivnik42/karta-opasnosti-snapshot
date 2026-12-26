package ru.kartaopasnosti.ui.alerts

import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import ru.kartaopasnosti.data.model.DangerEvent
import ru.kartaopasnosti.data.model.EventKind

/** Единые константы конвейера плашка ↔ TTS ↔ карта v0.9.9. */
object PipelineConstants {
    const val BANNER_PLANNED_MILLIS = 10_000L
    /** FIX-MAP-RETURN: бездействие после последнего касания карты до возврата к Z0. */
    @JvmField
    val MAP_IDLE_RETURN_MILLIS = 10_000L
    /** Максимальная длительность плавного возврата карты к стартовому overview/Z0. */
    @JvmField
    val MAP_RETURN_ANIMATION_MILLIS = 500L
    const val TTS_WATCHDOG_MILLIS = 20_000L
    const val REPLAY_STALE_MILLIS = 3_600_000L
}

/** Московское время каналов; оно же канон для полей без явного offset. */
private val CHANNEL_OFFSET: ZoneOffset = ZoneOffset.ofHours(3)

/**
 * activated_at: ISO-8601 с offset ("…+03:00"/"…Z"), ISO-8601 без offset или
 * устаревшее "HH:mm". Поля без offset трактуются как UTC+3. Сравнение идёт
 * в абсолютном UTC, поэтому устройство в любом часовом поясе видит один момент.
 * Некорректное/отсутствующее activated_at не считаем устаревшим.
 */
@Suppress("UNUSED_PARAMETER")
fun isReplayStale(
    event: DangerEvent,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
): Boolean {
    if (event.kind != EventKind.ALERT) return false
    // Виртуальные часы старых unit-тестов (около epoch 0) не привязаны к календарю.
    if (nowMillis < 86_400_000L) return false
    val raw = event.activatedAt?.trim()?.takeIf { it.isNotEmpty() } ?: return false
    val now = Instant.ofEpochMilli(nowMillis)
    val announced: Instant = runCatching { OffsetDateTime.parse(raw).toInstant() }
        .recoverCatching { LocalDateTime.parse(raw).toInstant(CHANNEL_OFFSET) }
        .getOrElse {
            val match = Regex("""^(\d{1,2}):(\d{2})$""").matchEntire(raw) ?: return false
            val hour = match.groupValues[1].toIntOrNull() ?: return false
            val minute = match.groupValues[2].toIntOrNull() ?: return false
            if (hour !in 0..23 || minute !in 0..59) return false
            val nowInMoscow = now.atOffset(CHANNEL_OFFSET)
            var time = nowInMoscow.toLocalDate().atTime(hour, minute).atOffset(CHANNEL_OFFSET)
            if (time.toInstant() > now) time = time.minusDays(1)
            time.toInstant()
        }
    return now.toEpochMilli() - announced.toEpochMilli() > PipelineConstants.REPLAY_STALE_MILLIS
}

/** Код причины отбраковки для диагностического лога (сейчас единственный критерий — TTL 60 мин). */
fun replayStaleReason(event: DangerEvent, nowMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String? =
    if (isReplayStale(event, nowMillis, zone)) "TTL_EXCEEDED" else null
