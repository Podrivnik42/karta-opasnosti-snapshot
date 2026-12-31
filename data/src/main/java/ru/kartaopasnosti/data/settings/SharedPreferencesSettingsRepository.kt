package ru.kartaopasnosti.data.settings

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import ru.kartaopasnosti.data.model.DataSourceMode

/** Хранит настройки в приватном SharedPreferences и синхронно отражает их в StateFlow. */
class SharedPreferencesSettingsRepository(context: Context) : SettingsRepository {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()
    private val _settings = MutableStateFlow(read())
    override val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    override fun setSourceMode(mode: DataSourceMode) = update { it.copy(sourceMode = mode) }

    override fun setRemoteUrl(url: String) = update { it.copy(remoteUrl = url) }

    override fun setPollIntervalSeconds(seconds: Int) = update {
        it.copy(pollIntervalSeconds = seconds.coerceIn(
            AppSettings.MIN_POLL_SECONDS,
            AppSettings.MAX_POLL_SECONDS,
        ))
    }

    override fun setAutoZoomEnabled(enabled: Boolean) = update { it.copy(autoZoomEnabled = enabled) }

    override fun setMyRegionCode(code: String?) = update { it.copy(myRegionCode = code) }

    override fun setEarlySignalsEnabled(enabled: Boolean) = update { it.copy(earlySignalsEnabled = enabled) }

    override fun setEarlySoundEnabled(enabled: Boolean) = update { it.copy(earlySoundEnabled = enabled) }

    override fun setRoadsLayerEnabled(enabled: Boolean) = update { it.copy(roadsLayerEnabled = enabled) }

    override fun setRiversLayerEnabled(enabled: Boolean) = update { it.copy(riversLayerEnabled = enabled) }

    private fun update(transform: (AppSettings) -> AppSettings) {
        synchronized(lock) {
            val next = transform(_settings.value)
            if (next == _settings.value) return
            _settings.value = next
            prefs.edit()
                .putString(KEY_MODE, next.sourceMode.name)
                .putString(KEY_URL, next.remoteUrl)
                .putInt(KEY_POLL, next.normalizedPollIntervalSeconds)
                .putBoolean(KEY_AUTOZOOM, next.autoZoomEnabled)
                .putString(KEY_MY_REGION, next.myRegionCode)
                .putBoolean(KEY_EARLY_ENABLED, next.earlySignalsEnabled)
                .putBoolean(KEY_EARLY_SOUND, next.earlySoundEnabled)
                .putBoolean(KEY_ROADS_ENABLED, next.roadsLayerEnabled)
                .putBoolean(KEY_RIVERS_ENABLED, next.riversLayerEnabled)
                .apply()
        }
    }

    private fun read(): AppSettings {
        val mode = resolveSourceMode(prefs.getString(KEY_MODE, null))
        val url = resolveSavedRemoteUrl(prefs.getString(KEY_URL, null))
        val poll = prefs.getInt(KEY_POLL, AppSettings.DEFAULT_POLL_SECONDS)
            .coerceIn(AppSettings.MIN_POLL_SECONDS, AppSettings.MAX_POLL_SECONDS)
        val autoZoom = prefs.getBoolean(KEY_AUTOZOOM, true)
        val myRegion = prefs.getString(KEY_MY_REGION, null)?.takeIf { it.isNotBlank() }
        val earlyEnabled = prefs.getBoolean(KEY_EARLY_ENABLED, false)
        val earlySound = prefs.getBoolean(KEY_EARLY_SOUND, true)
        return AppSettings(
            sourceMode = mode,
            remoteUrl = url,
            pollIntervalSeconds = poll,
            autoZoomEnabled = autoZoom,
            myRegionCode = myRegion,
            earlySignalsEnabled = earlyEnabled,
            earlySoundEnabled = earlySound,
            roadsLayerEnabled = prefs.getBoolean(KEY_ROADS_ENABLED, true),
            riversLayerEnabled = prefs.getBoolean(KEY_RIVERS_ENABLED, true),
        )
    }

    private companion object {
        const val PREFS_NAME = "karta_opasnosti_settings"
        const val KEY_MODE = "source_mode"
        const val KEY_URL = "remote_url"
        const val KEY_POLL = "poll_seconds"
        const val KEY_AUTOZOOM = "auto_zoom"
        const val KEY_MY_REGION = "my_region_code"
        const val KEY_EARLY_ENABLED = "early_signals_enabled"
        const val KEY_EARLY_SOUND = "early_sound_enabled"
        const val KEY_ROADS_ENABLED = "roads_layer_enabled"
        const val KEY_RIVERS_ENABLED = "rivers_layer_enabled"
    }
}
