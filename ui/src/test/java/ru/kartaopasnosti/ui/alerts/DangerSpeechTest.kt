package ru.kartaopasnosti.ui.alerts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.kartaopasnosti.data.model.DangerEvent
import ru.kartaopasnosti.data.model.DangerLevel
import ru.kartaopasnosti.data.model.DangerType
import ru.kartaopasnosti.data.model.EventKind

class DangerSpeechTest {
    private fun event(type: DangerType, level: DangerLevel, regionName: String = "Москва") = DangerEvent(
        id = 1L,
        occurredAt = 1_000L,
        regionCode = "RU-MOW",
        regionName = regionName,
        dangerType = type,
        level = level,
        activatedAt = "10:00",
        kind = EventKind.ALERT,
    )

    @Test
    fun attackPhrasesAreCanonicalAndUseFullWords() {
        val expected = mapOf(
            DangerType.DRONE to "Москва. Опасность атаки беспилотных летательных аппаратов",
            DangerType.MISSILE to "Москва. Ракетная опасность",
            DangerType.AIR to "Москва. Воздушная тревога",
            DangerType.AVIATION to "Москва. Авиационная опасность",
        )
        expected.forEach { (type, phrase) ->
            assertEquals(phrase, DangerSpeech.utterance(event(type, DangerLevel.ATTACK), false).text)
        }
    }

    @Test
    fun warningPhrasesAreCanonicalAndUseFullWords() {
        val expected = mapOf(
            DangerType.DRONE to "Москва. Объявлена беспилотная опасность",
            DangerType.MISSILE to "Москва. Объявлена ракетная опасность",
            DangerType.AIR to "Москва. Объявлена воздушная опасность",
            DangerType.AVIATION to "Москва. Объявлена авиационная опасность",
        )
        expected.forEach { (type, phrase) ->
            assertEquals(phrase, DangerSpeech.utterance(event(type, DangerLevel.WARNING), false).text)
        }
    }

    @Test
    fun usersRegionGetsAttentionPrefixAndLowerPitch() {
        val normal = DangerSpeech.utterance(event(DangerType.DRONE, DangerLevel.WARNING), false)
        val important = DangerSpeech.utterance(event(DangerType.DRONE, DangerLevel.WARNING), true)
        assertEquals("Москва. Объявлена беспилотная опасность", normal.text)
        assertEquals("Москва. Внимание! Объявлена беспилотная опасность", important.text)
        assertEquals(0.8f, normal.pitch, 0.0001f)
        assertTrue("Для региона пользователя pitch должен быть ниже", important.pitch < normal.pitch)
        assertEquals(0.66f, important.pitch, 0.0001f)
        assertEquals(0.95f, DangerSpeech.SPEECH_RATE, 0.0001f)
    }

    @Test
    fun fullRegionNameIsPreservedNotAbbreviated() {
        val utterance = DangerSpeech.utterance(
            event(
                DangerType.AIR,
                DangerLevel.ATTACK,
                regionName = "Республика Татарстан",
            ),
            isUsersRegion = false,
        )
        assertEquals("Республика Татарстан. Воздушная тревога", utterance.text)
        assertTrue(!utterance.text.contains("БПЛА"))
    }

    @Test
    fun cityNameIsAppendedAsSeparateSentenceAfterCanonicalPhrase() {
        val normal = DangerSpeech.utterance(
            event(DangerType.DRONE, DangerLevel.ATTACK),
            isUsersRegion = false,
            cityName = "Лазурное",
        )
        assertEquals(
            "Москва. Опасность атаки беспилотных летательных аппаратов. Лазурное.",
            normal.text,
        )
        assertEquals(0.8f, normal.pitch, 0.0001f)

        val important = DangerSpeech.utterance(
            event(DangerType.MISSILE, DangerLevel.ATTACK),
            isUsersRegion = true,
            cityName = "Чистяково",
        )
        assertEquals("Москва. Внимание! Ракетная опасность. Чистяково.", important.text)
        assertEquals(0.66f, important.pitch, 0.0001f)

        val oblast = DangerSpeech.utterance(
            event(DangerType.AIR, DangerLevel.WARNING),
            isUsersRegion = false,
            cityName = null,
        )
        assertEquals("Москва. Объявлена воздушная опасность", oblast.text)
    }
}
