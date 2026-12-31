package ru.kartaopasnosti.ui.alerts

import ru.kartaopasnosti.data.model.DangerEvent
import ru.kartaopasnosti.data.model.DangerLevel
import ru.kartaopasnosti.data.model.DangerType

/**
 * TZ-RELEASE-v01047-E-0057 (Часть E): боевые голосовые формулировки — побайтово из
 * опубликованного веба (index.html: SPEECH_PHRASES + speechUtterance; panel-v032-rhb.js: ttsText).
 * Новые фразы не изобретаются.
 */
object WebSpeechDictionary {
    private val phrases: Map<DangerType, Map<DangerLevel, String>> = mapOf(
        DangerType.DRONE to mapOf(
            DangerLevel.ATTACK to "Опасность атаки беспилотных летательных аппаратов",
            DangerLevel.WARNING to "Объявлена беспилотная опасность",
        ),
        DangerType.MISSILE to mapOf(
            DangerLevel.ATTACK to "Ракетная опасность",
            DangerLevel.WARNING to "Объявлена ракетная опасность",
        ),
        DangerType.AIR to mapOf(
            DangerLevel.ATTACK to "Воздушная тревога",
            DangerLevel.WARNING to "Объявлена воздушная опасность",
        ),
        DangerType.AVIATION to mapOf(
            DangerLevel.ATTACK to "Авиационная опасность",
            DangerLevel.WARNING to "Объявлена авиационная опасность",
        ),
    )

    const val MY_REGION_PREFIX = "Внимание! "
    const val IMPORTANT_REGION_PITCH = 0.66f
    const val DEFAULT_PITCH = 0.8f
    const val SPEECH_RATE = 0.95f
    const val LANGUAGE = "ru-RU"

    /** РХБ TTS остаётся ВЫКЛЮЧЕН (решение владельца). */
    const val RHB_TTS_ENABLED = false

    fun battlePhrase(type: DangerType, level: DangerLevel): String =
        phrases.getValue(type).getValue(level)

    /**
     * Формула web speechUtterance():
     * isMine ? `Внимание! ${region}. ${ph}` : `${region}. ${ph}`,
     * затем при непустом городе `base += ". ${city.trim()}."`.
     */
    fun battleText(event: DangerEvent, isUsersRegion: Boolean, cityName: String?): String {
        val ph = battlePhrase(event.dangerType, event.level)
        var base = if (isUsersRegion) "$MY_REGION_PREFIX${event.regionName}. $ph"
        else "${event.regionName}. $ph"
        if (!cityName.isNullOrBlank()) base += ". ${cityName.trim()}."
        return base
    }

    /** panel-v032-rhb.js ttsText(): статус "нормальная"/"не нормальная". Вызов не подключён (флаг выкл). */
    fun rhbTtsText(status: String?): String? = when (status) {
        "нормальная" -> "РХБ обстановка: нормальная"
        "не нормальная" -> "Внимание! РХБ обстановка: не нормальная"
        else -> null
    }
}
