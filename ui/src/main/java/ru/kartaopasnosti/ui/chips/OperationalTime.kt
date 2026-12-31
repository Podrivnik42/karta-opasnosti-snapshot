package ru.kartaopasnosti.ui.chips

import android.content.SharedPreferences
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** TIME-OPS: оперативное время живёт только внутри чипа ВРЕМЯ. */
data class OperationalTimeState(
    val isSet: Boolean,
    val baseEpochMillis: Long,
    val setAtMillis: Long,
)

object OperationalTimeStore {
    const val PREFS = "time_ops"
    const val KEY_SET = "set"
    const val KEY_BASE = "base_epoch_ms"
    const val KEY_SET_AT = "set_at_ms"
    private val FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

    fun format(epochMillis: Long): String =
        LocalDateTime.ofInstant(Instant.ofEpochMilli(epochMillis), ZoneOffset.UTC).format(FORMAT)

    fun parts(epochMillis: Long): Pair<String, String> {
        val value = LocalDateTime.ofInstant(Instant.ofEpochMilli(epochMillis), ZoneOffset.UTC)
        return value.toLocalDate().toString() to value.toLocalTime().toString()
    }

    fun parse(date: String, time: String): Long? {
        val raw = "$date $time"
        val parsed = runCatching { LocalDateTime.parse(raw, FORMAT) }.getOrNull() ?: return null
        // DateTimeFormatter по умолчанию «умно» нормализует 31 февраля; не принимаем это.
        if (parsed.format(FORMAT) != raw) return null
        return parsed.toInstant(ZoneOffset.UTC).toEpochMilli()
    }

    fun defaultDateEpoch(nowMillis: Long, zone: ZoneId = ZoneId.systemDefault()): Long {
        val date = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        return LocalDate.of(date.year, date.monthValue, date.dayOfMonth)
            .atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
    }

    fun initialState(nowMillis: Long): OperationalTimeState =
        OperationalTimeState(isSet = false, baseEpochMillis = defaultDateEpoch(nowMillis), setAtMillis = nowMillis)

    fun current(state: OperationalTimeState, nowMillis: Long): Long =
        if (!state.isSet) state.baseEpochMillis
        else state.baseEpochMillis + (nowMillis - state.setAtMillis).coerceAtLeast(0L)

    fun currentLine(state: OperationalTimeState, nowMillis: Long): String = format(current(state, nowMillis))

    fun set(date: String, time: String, nowMillis: Long): OperationalTimeState? {
        val base = parse(date, time) ?: return null
        return OperationalTimeState(isSet = true, baseEpochMillis = base, setAtMillis = nowMillis)
    }

    fun reset(nowMillis: Long): OperationalTimeState =
        OperationalTimeState(isSet = true, baseEpochMillis = defaultDateEpoch(nowMillis), setAtMillis = nowMillis)

    fun step(state: OperationalTimeState, part: String, delta: Long, nowMillis: Long): OperationalTimeState {
        val ms = current(state, nowMillis) + when (part) {
            "day" -> delta * 86_400_000L
            "hour" -> delta * 3_600_000L
            "min" -> delta * 60_000L
            "sec" -> delta * 1_000L
            else -> 0L
        }
        return OperationalTimeState(isSet = true, baseEpochMillis = ms, setAtMillis = nowMillis)
    }

    fun load(prefs: SharedPreferences, nowMillis: Long): OperationalTimeState {
        if (prefs.getBoolean(KEY_SET, false)) {
            val base = prefs.getLong(KEY_BASE, Long.MIN_VALUE)
            val setAt = prefs.getLong(KEY_SET_AT, Long.MIN_VALUE)
            if (base != Long.MIN_VALUE && setAt != Long.MIN_VALUE) {
                return OperationalTimeState(isSet = true, baseEpochMillis = base, setAtMillis = setAt)
            }
        }
        return initialState(nowMillis)
    }

    fun save(prefs: SharedPreferences, state: OperationalTimeState) {
        prefs.edit()
            .putBoolean(KEY_SET, state.isSet)
            .putLong(KEY_BASE, state.baseEpochMillis)
            .putLong(KEY_SET_AT, state.setAtMillis)
            .apply()
    }
}
