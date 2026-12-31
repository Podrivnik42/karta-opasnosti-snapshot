package ru.kartaopasnosti.ui.chips

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Общий сохраняемый выбор пояса для чипа «ВРЕМЯ» и экрана настроек.
 * SharedPreferences переживает перезапуск процесса; Compose-state синхронизирует оба экрана.
 */
object TimeZoneStore {
    private const val PREFS = "karta_time_chip"
    private const val KEY_ID = "zone_id"
    private const val KEY_LABEL = "zone_label"
    private const val KEY_OFFSET = "offset_minutes"

    private var loaded = false

    var current: TimeZoneOption by mutableStateOf(TimeChipCore.defaultZone)
        private set

    fun load(context: Context): TimeZoneOption {
        if (!loaded) {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            current = TimeChipCore.zoneFromStored(
                id = prefs.getString(KEY_ID, null),
                label = prefs.getString(KEY_LABEL, null),
                offsetMinutes = prefs.getInt(KEY_OFFSET, TimeChipCore.defaultZone.offsetMinutes),
            )
            loaded = true
        }
        return current
    }

    fun save(context: Context, zone: TimeZoneOption) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_ID, zone.id)
            .putString(KEY_LABEL, zone.label)
            .putInt(KEY_OFFSET, zone.offsetMinutes)
            .apply()
        current = zone
        loaded = true
    }
}
