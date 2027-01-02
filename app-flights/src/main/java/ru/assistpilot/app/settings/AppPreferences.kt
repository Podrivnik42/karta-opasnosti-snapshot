package ru.assistpilot.app.settings

import android.content.Context

/** Первичные настройки (приватные SharedPreferences). GPS по умолчанию ВЫКЛЮЧЕН. */
class AppPreferences(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("assist_pilot_prefs", Context.MODE_PRIVATE)

    var gpsEnabled: Boolean
        get() = prefs.getBoolean("gps_enabled", false)
        set(value) { prefs.edit().putBoolean("gps_enabled", value).commit() }

    /**
     * Раздел приложения. В приложении «Ассистент пилота» активен и по умолчанию,
     * и фактически раздел «Ассистент пилота» (дополнение №2 к TZ-AP-START-2258, п.6).
     * Переключатель — точка будущего моста, не выбор раздела внутри АП.
     */
    var selectedSection: String
        get() = prefs.getString("selected_section", "ap") ?: "ap"
        set(value) { prefs.edit().putString("selected_section", "ap").commit() }

    /** Регион полётов — ОДИНОЧНАЯ привязка (ТЗ-1 §8). */
    var selectedRegionCode: String?
        get() = prefs.getString("region_code", null)
        set(value) { prefs.edit().putString("region_code", value).commit() }

    var offlineRegionsJson: String
        get() = prefs.getString("offline_regions_json", "[]") ?: "[]"
        set(value) { prefs.edit().putString("offline_regions_json", value).commit() }

    var layersJson: String
        get() = prefs.getString("layers_json", "[]") ?: "[]"
        set(value) { prefs.edit().putString("layers_json", value).commit() }

    /** Глобальный переключатель слоя бесполётных зон (TZ-AP-B25-0850, А.4). По умолчанию ВЫКЛ. */
    var zonesLayerEnabled: Boolean
        get() = prefs.getBoolean("zones_layer_enabled", false)
        set(value) { prefs.edit().putBoolean("zones_layer_enabled", value).commit() }

    /** TZ-AP-V3A: сохранённые маршруты и последний метео-срез. */
    var savedRoutesJson: String
        get() = prefs.getString("saved_routes_json", "[]") ?: "[]"
        set(value) { prefs.edit().putString("saved_routes_json", value).commit() }

    var weatherCacheJson: String
        get() = prefs.getString("weather_cache_json", "") ?: ""
        set(value) { prefs.edit().putString("weather_cache_json", value).commit() }

    /** Ручная точка старта (REV.3, без GPS): WGS-84, хранится в сеансе/настройках. */
    var manualStartLat: Double?
        get() = prefs.getString("manual_start_lat", null)?.toDoubleOrNull()
        set(value) { prefs.edit().putString("manual_start_lat", value?.toString()).commit() }

    var manualStartLon: Double?
        get() = prefs.getString("manual_start_lon", null)?.toDoubleOrNull()
        set(value) { prefs.edit().putString("manual_start_lon", value?.toString()).commit() }

    fun setManualStart(lat: Double?, lon: Double?) {
        prefs.edit().apply {
            if (lat == null || lon == null) {
                remove("manual_start_lat")
                remove("manual_start_lon")
            } else {
                putString("manual_start_lat", lat.toString())
                putString("manual_start_lon", lon.toString())
            }
        }.commit()
    }

    /** Записи загруженных DEM-снапшотов регионов (по коду региона). */
    var regionDemJson: String
        get() = prefs.getString("region_dem_json", "[]") ?: "[]"
        set(value) { prefs.edit().putString("region_dem_json", value).commit() }

    var lastRegionLat: Double
        get() = prefs.getFloat("last_lat", 55.755826f).toDouble()
        set(value) { prefs.edit().putFloat("last_lat", value.toFloat()).commit() }

    var lastRegionLon: Double
        get() = prefs.getFloat("last_lon", 37.617300f).toDouble()
        set(value) { prefs.edit().putFloat("last_lon", value.toFloat()).commit() }

    var lastZoom: Double
        get() = prefs.getFloat("last_zoom", 6f).toDouble()
        set(value) { prefs.edit().putFloat("last_zoom", value.toFloat()).commit() }
}
