package ru.assistpilot.app.config

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Калибровочный конфиг (ноу-хау, ТЗ-1 §0/§18, приложение «Формулы» §7).
 * Подключается как ресурс данных assets/calibration_config_v01_2027-01-01.json.
 * В коде — механизм, не константы: пороги/коэффициенты читаются отсюда.
 * Для волны В1 используются только политики офлайн-карт, пресеты радиуса,
 * лимит архива и флаг font_scale приёмки; математические коэффициенты
 * остаются в конфиге для В3а/В3б без пересборки ТЗ.
 */
data class OfflineAreaPolicy(
    val maxRadiusKm: Double,
    val zoomMin: Int,
    val zoomMax: Int,
    val downloadNetwork: String,
) {
    val wifiOnly: Boolean get() = downloadNetwork == "wifi_only"
}

data class CalibrationConfig(
    val version: Int,
    val date: String,
    val offlineArea: OfflineAreaPolicy,
    val radiusPresetsKm: List<Double>,
    val archiveMaxCalculations: Int,
    val fontScaleAcceptance: Double,
    /** Сырой JSON целиком — для будущих модулей расчёта (В3а/В3б), без переписывания кода. */
    val raw: JsonObject,
) {
    companion object {
        private val json = Json { ignoreUnknownKeys = true; isLenient = true }

        fun parse(text: String): CalibrationConfig {
            val root = json.parseToJsonElement(text).jsonObject
            fun obj(name: String): JsonObject =
                (root[name] ?: error("calibration_config: отсутствует секция '$name'")).jsonObject
            fun primitive(name: String, section: JsonObject = root) =
                (section[name] ?: error("calibration_config: отсутствует поле '$name'")).jsonPrimitive

            val offline = obj("offline_area")
            val zoomRange = (offline["zoom_range"] ?: error("offline_area.zoom_range отсутствует")).jsonArray
            require(zoomRange.size == 2) { "offline_area.zoom_range должен содержать [min,max]" }
            val policy = OfflineAreaPolicy(
                maxRadiusKm = primitive("max_radius_km", offline).content.toDouble(),
                zoomMin = zoomRange[0].jsonPrimitive.int,
                zoomMax = zoomRange[1].jsonPrimitive.int,
                downloadNetwork = primitive("download_network", offline).content,
            )
            val presets = (root["radius_presets_km"] ?: error("radius_presets_km отсутствует"))
                .jsonArray.map { it.jsonPrimitive.content.toDouble() }
            val version = primitive("_version").content.toInt()
            val date = primitive("_date").content
            val archiveMax = (root["archive"]?.jsonObject?.get("max_calculations_saved")
                ?: error("archive.max_calculations_saved отсутствует")).jsonPrimitive.int
            val debug = root["debug"]?.jsonObject
            val fontScale = (debug?.get("jvm_font_scale_acceptance")
                ?: error("debug.jvm_font_scale_acceptance отсутствует")).jsonPrimitive.content.toDouble()
            return CalibrationConfig(
                version = version,
                date = date,
                offlineArea = policy,
                radiusPresetsKm = presets,
                archiveMaxCalculations = archiveMax,
                fontScaleAcceptance = fontScale,
                raw = root,
            )
        }
    }
}
