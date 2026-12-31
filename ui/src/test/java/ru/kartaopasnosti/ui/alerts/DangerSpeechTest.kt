package ru.kartaopasnosti.ui.alerts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.kartaopasnosti.data.model.DangerEvent
import ru.kartaopasnosti.data.model.DangerLevel
import ru.kartaopasnosti.data.model.DangerType
import ru.kartaopasnosti.data.model.EventKind

/** Часть E: боевые фразы APK — побайтово из словаря опубликованного веба (index.html SPEECH_PHRASES). */
class DangerSpeechTest {
    private fun event(
        type: DangerType,
        level: DangerLevel,
        regionName: String = "Москва",
        sourceText: String? = null,
    ) = DangerEvent(
        id = 1L,
        occurredAt = 1_000L,
        regionCode = "RU-MOW",
        regionName = regionName,
        dangerType = type,
        level = level,
        activatedAt = "10:00",
        kind = EventKind.ALERT,
        sourceText = sourceText,
    )

    @Test
    fun battlePhrasesAreByteEqualWebSpeechPhrasesForEveryTypeAndLevel() {
        assertEquals("Опасность атаки беспилотных летательных аппаратов", WebSpeechDictionary.battlePhrase(DangerType.DRONE, DangerLevel.ATTACK))
        assertEquals("Объявлена беспилотная опасность", WebSpeechDictionary.battlePhrase(DangerType.DRONE, DangerLevel.WARNING))
        assertEquals("Ракетная опасность", WebSpeechDictionary.battlePhrase(DangerType.MISSILE, DangerLevel.ATTACK))
        assertEquals("Объявлена ракетная опасность", WebSpeechDictionary.battlePhrase(DangerType.MISSILE, DangerLevel.WARNING))
        assertEquals("Воздушная тревога", WebSpeechDictionary.battlePhrase(DangerType.AIR, DangerLevel.ATTACK))
        assertEquals("Объявлена воздушная опасность", WebSpeechDictionary.battlePhrase(DangerType.AIR, DangerLevel.WARNING))
        assertEquals("Авиационная опасность", WebSpeechDictionary.battlePhrase(DangerType.AVIATION, DangerLevel.ATTACK))
        assertEquals("Объявлена авиационная опасность", WebSpeechDictionary.battlePhrase(DangerType.AVIATION, DangerLevel.WARNING))
    }

    @Test
    fun webFormulaIsMineAttentionPrefixOtherwisePlainRegionAndPitchContract() {
        for (type in DangerType.entries) for (level in DangerLevel.entries) {
            val ph = WebSpeechDictionary.battlePhrase(type, level)
            val normal = DangerSpeech.utterance(event(type, level), false)
            val important = DangerSpeech.utterance(event(type, level), true)
            assertEquals("Москва. $ph", normal.text)
            assertEquals("Внимание! Москва. $ph", important.text)
            assertEquals(0.8f, normal.pitch, 0.0001f)
            assertEquals(0.66f, important.pitch, 0.0001f)
            assertEquals(0.95f, DangerSpeech.SPEECH_RATE, 0.0001f)
        }
    }

    @Test
    fun sourceWordsDoNotChangeBattlePhrase() {
        val normal = DangerSpeech.utterance(event(DangerType.DRONE, DangerLevel.WARNING, sourceText = "Летит ударный БПЛА"), false)
        val important = DangerSpeech.utterance(event(DangerType.DRONE, DangerLevel.WARNING, sourceText = "Летит ударный БПЛА"), true)
        assertEquals("Москва. Объявлена беспилотная опасность", normal.text)
        assertEquals("Внимание! Москва. Объявлена беспилотная опасность", important.text)
    }

    @Test
    fun fullRegionNameIsPreservedNotAbbreviated() {
        val utterance = DangerSpeech.utterance(
            event(DangerType.AIR, DangerLevel.ATTACK, regionName = "Республика Татарстан"),
            isUsersRegion = false,
        )
        assertEquals("Республика Татарстан. Воздушная тревога", utterance.text)
        assertTrue(!utterance.text.contains("БПЛА"))
    }

    @Test
    fun cityNameIsAppendedAsSeparateSentenceAfterWebPhrase() {
        val normal = DangerSpeech.utterance(
            event(DangerType.DRONE, DangerLevel.ATTACK),
            isUsersRegion = false,
            cityName = "Лазурное",
        )
        assertEquals("Москва. Опасность атаки беспилотных летательных аппаратов. Лазурное.", normal.text)
        assertEquals(0.8f, normal.pitch, 0.0001f)

        val important = DangerSpeech.utterance(
            event(DangerType.MISSILE, DangerLevel.ATTACK),
            isUsersRegion = true,
            cityName = "Чистяково",
        )
        assertEquals("Внимание! Москва. Ракетная опасность. Чистяково.", important.text)
        assertEquals(0.66f, important.pitch, 0.0001f)

        val oblast = DangerSpeech.utterance(
            event(DangerType.AIR, DangerLevel.WARNING),
            isUsersRegion = false,
            cityName = null,
        )
        assertEquals("Москва. Объявлена воздушная опасность", oblast.text)
    }

    @Test
    fun rhbTtsStringsAreFromWebButDisabled() {
        assertTrue(!WebSpeechDictionary.RHB_TTS_ENABLED)
        assertTrue(!ru.kartaopasnosti.ui.chips.RHB_TTS_ENABLED)
        assertEquals("РХБ обстановка: нормальная", WebSpeechDictionary.rhbTtsText("нормальная"))
        assertEquals("Внимание! РХБ обстановка: не нормальная", WebSpeechDictionary.rhbTtsText("не нормальная"))
        assertEquals(null, WebSpeechDictionary.rhbTtsText(null))
    }
}
