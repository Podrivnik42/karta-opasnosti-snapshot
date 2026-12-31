package ru.kartaopasnosti.data.settings

import ru.kartaopasnosti.data.model.DataSourceMode

/** Настройки приложения. При первой установке источник REMOTE, опрос раз в 30 секунд. */
data class AppSettings(
    val sourceMode: DataSourceMode = DEFAULT_SOURCE_MODE,
    val remoteUrl: String = DEFAULT_REMOTE_URL,
    val pollIntervalSeconds: Int = DEFAULT_POLL_SECONDS,
    val autoZoomEnabled: Boolean = true,
    /** «Мой регион»: SharedPreferences my_region_code; null — не выбран. */
    val myRegionCode: String? = null,
    /** Слой 2 «Ранний сигнал»: по умолчанию только официальный слой. */
    val earlySignalsEnabled: Boolean = false,
    /** Поднастройка «Звук ранних сигналов»: по умолчанию включена. */
    val earlySoundEnabled: Boolean = true,
    /** Правка A-1 v0.10.40: слой федеральных трасс; по умолчанию включён. */
    val roadsLayerEnabled: Boolean = true,
    /** Р-26.3/2а: слой рек (единый software-буфер); по умолчанию включён. */
    val riversLayerEnabled: Boolean = true,
) {
    /** Интервал опроса, приведённый к допустимому диапазону. */
    val normalizedPollIntervalSeconds: Int
        get() = pollIntervalSeconds.coerceIn(MIN_POLL_SECONDS, MAX_POLL_SECONDS)

    /**
     * Ключ, при изменении которого нужно перезапустить источник и очистить
     * монитор. Переключение автозума данные не перезапускает.
     */
    val connectionKey: ConnectionKey
        get() = ConnectionKey(
            mode = sourceMode,
            url = if (sourceMode == DataSourceMode.REMOTE) remoteUrl.trim() else "",
            pollIntervalSeconds = if (sourceMode == DataSourceMode.REMOTE) normalizedPollIntervalSeconds else 0,
        )

    data class ConnectionKey(
        val mode: DataSourceMode,
        val url: String,
        val pollIntervalSeconds: Int,
    )

    companion object {
        val DEFAULT_SOURCE_MODE: DataSourceMode = DataSourceMode.REMOTE
        const val DEFAULT_POLL_SECONDS = 30
        const val MIN_POLL_SECONDS = 5
        const val MAX_POLL_SECONDS = 300
        /** Рабочий снимок, публикуемый GitHub Pages из Podrivnik42/karta-opasnosti-snapshot. */
        const val DEFAULT_REMOTE_URL = "https://podrivnik42.github.io/karta-opasnosti-snapshot/snapshot_v2.json"
        /** Прежний дефолт: мигрирует на snapshot_v2 при чтении настроек. */
        const val LEGACY_DEFAULT_REMOTE_URL = "https://podrivnik42.github.io/karta-opasnosti-snapshot/snapshot.json"
    }
}

/** Старый дефолтный URL мигрирует на snapshot_v2; пользовательский URL сохраняется. */
fun resolveSavedRemoteUrl(saved: String?): String = when (saved) {
    null -> AppSettings.DEFAULT_REMOTE_URL
    AppSettings.LEGACY_DEFAULT_REMOTE_URL -> AppSettings.DEFAULT_REMOTE_URL
    else -> saved
}

/** Отсутствие сохранённого значения даёт новый дефолт; явно сохранённый DEMO сохраняется. */
internal fun resolveSourceMode(savedValue: String?): DataSourceMode =
    if (savedValue == null) AppSettings.DEFAULT_SOURCE_MODE
    else runCatching { DataSourceMode.valueOf(savedValue) }.getOrDefault(AppSettings.DEFAULT_SOURCE_MODE)

/** Интерфейс хранилища настроек. Позволяет подменять реализацию в тестах. */
interface SettingsRepository {
    val settings: kotlinx.coroutines.flow.StateFlow<AppSettings>

    fun setSourceMode(mode: DataSourceMode)

    fun setRemoteUrl(url: String)

    fun setPollIntervalSeconds(seconds: Int)

    fun setAutoZoomEnabled(enabled: Boolean)

    fun setMyRegionCode(code: String?)

    fun setEarlySignalsEnabled(enabled: Boolean)

    fun setEarlySoundEnabled(enabled: Boolean)

    fun setRoadsLayerEnabled(enabled: Boolean)

    fun setRiversLayerEnabled(enabled: Boolean)
}
