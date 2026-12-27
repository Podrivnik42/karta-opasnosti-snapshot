package ru.kartaopasnosti.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import ru.kartaopasnosti.data.model.RegionCatalog

// Имя файла сохранено от v0.8: так существующий mute-переключатель sound_enabled
// автоматически мигрирует в общее хранилище новых настроек без сброса в значение по умолчанию.
private const val USER_PREFS_NAME = "karta_opasnosti_sound"
private val Context.userPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(name = USER_PREFS_NAME)
private val SOUND_ENABLED_KEY = booleanPreferencesKey("sound_enabled")
private val SELECTED_REGION_KEY = stringPreferencesKey("selected_region_code")
private val SELECTED_REGION_CODES_KEY = stringPreferencesKey("selected_region_codes")
private val BACKGROUND_MONITORING_KEY = booleanPreferencesKey("background_monitoring_enabled")
private val TTS_ENABLED_KEY = booleanPreferencesKey("tts_enabled")
private val SELECTED_ROUTE_KEY = stringPreferencesKey("selected_route_ref")

/** Пользовательские настройки v0.9, хранящиеся в DataStore Preferences. */
data class UserPreferences(
    /** Звук и вибрация новых событий; по умолчанию включены. */
    val soundEnabled: Boolean = true,
    /** Код выбранного региона «Мой регион» или null, если регион не выбран. */
    val selectedRegionCode: String? = null,
    /** Д-3: все выбранные регионы; первый элемент — приоритетный «Мой регион». */
    val selectedRegionCodes: List<String> = emptyList(),
    /** Фоновый Foreground Service мониторинга; по умолчанию выключен. */
    val backgroundMonitoringEnabled: Boolean = false,
    /** Озвучка новых событий системным TextToSpeech; по умолчанию включена. */
    val ttsEnabled: Boolean = true,
    /** Выбранная федеральная трасса (номер/ref) или null. */
    val selectedRouteRef: String? = null,
)

/** Единое хранилище пользовательских переключателей и выбранного региона в DataStore. */
interface UserPreferencesRepository {
    val preferences: Flow<UserPreferences>

    suspend fun setSoundEnabled(enabled: Boolean)

    suspend fun setSelectedRegionCode(code: String?)

    /** Д-3: список выбранных регионов; пустой список — фильтр не активен. */
    suspend fun setSelectedRegionCodes(codes: List<String>)

    suspend fun setBackgroundMonitoringEnabled(enabled: Boolean)

    suspend fun setTtsEnabled(enabled: Boolean)

    suspend fun setSelectedRouteRef(ref: String?)
}

/** Реализация на androidx.datastore.preferences: значения переживают перезапуск процесса. */
class DataStoreUserPreferencesRepository(context: Context) : UserPreferencesRepository {
    private val dataStore: DataStore<Preferences> = context.applicationContext.userPreferencesDataStore

    override val preferences: Flow<UserPreferences> = dataStore.data
        .catch { error ->
            if (error is IOException) {
                emit(emptyPreferences())
            } else {
                throw error
            }
        }
        .map { prefs ->
            UserPreferences(
                soundEnabled = prefs[SOUND_ENABLED_KEY] ?: true,
                selectedRegionCodes = resolveSelectedRegionCodes(
                    rawMulti = prefs[SELECTED_REGION_CODES_KEY],
                    legacySingle = prefs[SELECTED_REGION_KEY],
                    hasMultiKey = prefs.contains(SELECTED_REGION_CODES_KEY),
                ),
                selectedRegionCode = resolveSelectedRegionCodes(
                    rawMulti = prefs[SELECTED_REGION_CODES_KEY],
                    legacySingle = prefs[SELECTED_REGION_KEY],
                    hasMultiKey = prefs.contains(SELECTED_REGION_CODES_KEY),
                ).firstOrNull(),
                backgroundMonitoringEnabled = resolveBackgroundMonitoring(
                    stored = prefs[BACKGROUND_MONITORING_KEY],
                    hasKey = prefs.contains(BACKGROUND_MONITORING_KEY),
                ),
                ttsEnabled = prefs[TTS_ENABLED_KEY] ?: true,
                selectedRouteRef = prefs[SELECTED_ROUTE_KEY]?.takeIf { it.isNotBlank() },
            )
        }

    override suspend fun setSoundEnabled(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[SOUND_ENABLED_KEY] = enabled }
    }

    override suspend fun setSelectedRegionCode(code: String?) {
        setSelectedRegionCodes(listOfNotNull(code))
    }

    override suspend fun setSelectedRegionCodes(codes: List<String>) {
        val normalized = codes.mapNotNull { RegionCatalog.find(it)?.code }.distinct()
        dataStore.edit { prefs ->
            prefs[SELECTED_REGION_CODES_KEY] = normalized.joinToString(",")
            if (normalized.isEmpty()) {
                prefs.remove(SELECTED_REGION_KEY)
            } else {
                // Старый одиночный ключ хранит первый выбранный регион для совместимости.
                prefs[SELECTED_REGION_KEY] = normalized.first()
            }
        }
    }

    override suspend fun setBackgroundMonitoringEnabled(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[BACKGROUND_MONITORING_KEY] = enabled }
    }

    override suspend fun setTtsEnabled(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[TTS_ENABLED_KEY] = enabled }
    }

    override suspend fun setSelectedRouteRef(ref: String?) {
        dataStore.edit { prefs ->
            if (ref.isNullOrBlank()) prefs.remove(SELECTED_ROUTE_KEY) else prefs[SELECTED_ROUTE_KEY] = ref.trim()
        }
    }
}

fun encodeSelectedRegionCodes(codes: List<String>): String =
    codes.mapNotNull { RegionCatalog.find(it)?.code }.distinct().joinToString(",")

fun parseSelectedRegionCodes(raw: String?): List<String> =
    raw.orEmpty().split(',').map { it.trim() }.mapNotNull { RegionCatalog.find(it)?.code }.distinct()

/** Д-3: новый список; при его отсутствии — миграция старого одиночного выбора без сброса. */
fun resolveSelectedRegionCodes(rawMulti: String?, legacySingle: String?, hasMultiKey: Boolean): List<String> {
    if (hasMultiKey) return parseSelectedRegionCodes(rawMulti)
    val legacy = legacySingle?.trim()?.let { RegionCatalog.find(it)?.code } ?: return emptyList()
    return listOf(legacy)
}

/** Д-5: дефолт false только при отсутствии ключа; сохранённое при обновлении APK не затирается. */
fun resolveBackgroundMonitoring(stored: Boolean?, hasKey: Boolean): Boolean =
    if (hasKey) stored ?: false else false
