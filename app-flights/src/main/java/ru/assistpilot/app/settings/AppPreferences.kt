package ru.assistpilot.app.settings

import android.content.Context

/** Первичные настройки (приватные SharedPreferences). GPS по умолчанию ВЫКЛЮЧЕН. */
class AppPreferences(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("assist_pilot_prefs", Context.MODE_PRIVATE)

    var gpsEnabled: Boolean
        get() = prefs.getBoolean("gps_enabled", false)
        set(value) { prefs.edit().putBoolean("gps_enabled", value).commit() }

    /** Раздел приложения: по умолчанию «Информ Бюро» (ТЗ-1 §8). */
    var selectedSection: String
        get() = prefs.getString("selected_section", "ib") ?: "ib"
        set(value) { prefs.edit().putString("selected_section", value).commit() }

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
