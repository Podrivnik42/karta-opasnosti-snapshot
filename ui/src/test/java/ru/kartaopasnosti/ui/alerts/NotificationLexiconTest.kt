package ru.kartaopasnosti.ui.alerts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.kartaopasnosti.data.model.DangerEvent
import ru.kartaopasnosti.data.model.DangerLevel
import ru.kartaopasnosti.data.model.DangerType
import ru.kartaopasnosti.data.model.EarlySignal
import ru.kartaopasnosti.data.model.EarlySignalConfidence
import ru.kartaopasnosti.data.model.EarlySignalStatus
import ru.kartaopasnosti.data.model.EarlySignalType
import ru.kartaopasnosti.data.model.EventKind

class NotificationLexiconTest {
    private val lexicon = NotificationLexicon.shared

    private fun signal(
        id: String,
        type: EarlySignalType,
        sourceText: String? = null,
        status: EarlySignalStatus = EarlySignalStatus.ACTIVE,
    ) = EarlySignal(
        id = id,
        regionCode = "RU-BEL",
        type = type,
        place = "Шебекино",
        sourceIds = listOf("fixture"),
        confirmations = 2,
        confidence = EarlySignalConfidence.CONFIDENT,
        firstAt = 1_000L,
        lastAt = 1_000L,
        displayUntil = 901_000L,
        linkUntil = 10_801_000L,
        status = status,
        sourceText = sourceText,
    )

    private fun battle(type: DangerType = DangerType.DRONE, sourceText: String? = null) = DangerEvent(
        id = 7L,
        occurredAt = 1_000L,
        regionCode = "RU-MOW",
        regionName = "Москва",
        dangerType = type,
        level = DangerLevel.ATTACK,
        activatedAt = "10:00",
        kind = EventKind.ALERT,
        sourceText = sourceText,
    )

    @Test
    fun resourceContainsAllSixKindsAndRequiredLiveVariants() {
        val required = mapOf(
            ThreatLexiconKind.STRIKE_DRONE to listOf("ударный дрон", "БПЛА летит на {target}", "группа БПЛА", "камикадзе"),
            ThreatLexiconKind.RECON_DRONE to listOf("разведывательный дрон", "разведка", "глаз"),
            ThreatLexiconKind.FPV to listOf("FPV-дроны", "FPV"),
            ThreatLexiconKind.MISSILE to listOf("ракетная опасность", "пуск крылатых"),
            ThreatLexiconKind.AERO to listOf("аэродинамическая тревога", "воздушная тревога"),
            ThreatLexiconKind.AIR_DEFENSE to listOf("сработала ПВО", "цели подавлены", "перехват"),
        )
        assertEquals(ThreatLexiconKind.entries.toSet(), required.keys)
        required.forEach { (kind, expected) ->
            val variants = lexicon.variants(kind)
            assertTrue("$kind: $variants", variants.containsAll(expected))
            assertTrue("у $kind должно быть ≥2 вариантов", variants.size >= 2)
        }
    }

    @Test
    fun internalTypesMapToLexiconWithoutAddingStatisticsCategories() {
        assertEquals(ThreatLexiconKind.STRIKE_DRONE, NotificationLexicon.defaultKind(DangerType.DRONE))
        assertEquals(ThreatLexiconKind.MISSILE, NotificationLexicon.defaultKind(DangerType.MISSILE))
        assertEquals(ThreatLexiconKind.AERO, NotificationLexicon.defaultKind(DangerType.AIR))
        assertEquals(ThreatLexiconKind.AERO, NotificationLexicon.defaultKind(DangerType.AVIATION))
        assertEquals(ThreatLexiconKind.STRIKE_DRONE, NotificationLexicon.defaultKind(EarlySignalType.DRONE))
        assertEquals(ThreatLexiconKind.RECON_DRONE, NotificationLexicon.defaultKind(EarlySignalType.RECON))
        assertEquals(ThreatLexiconKind.FPV, NotificationLexicon.defaultKind(EarlySignalType.FPV))
        assertEquals(ThreatLexiconKind.MISSILE, NotificationLexicon.defaultKind(EarlySignalType.MISSILE))
        assertEquals(ThreatLexiconKind.AERO, NotificationLexicon.defaultKind(EarlySignalType.AVIATION))
        assertEquals(4, DangerType.entries.size)
        assertEquals(5, EarlySignalType.entries.size)
    }

    @Test
    fun originalPostWordsAreCarriedIntoVariantAndCanSelectAirDefenseOrRecon() {
        assertEquals("ударный дрон", lexicon.phrase(ThreatLexiconKind.STRIKE_DRONE, NotificationSpeechStatus.EARLY, 1, "Летит ударный БПЛА").text)
        assertEquals("БПЛА летит на Белгород", lexicon.phrase(ThreatLexiconKind.STRIKE_DRONE, NotificationSpeechStatus.EARLY, 1, "БПЛА летит на Белгород").text)
        assertEquals("разведывательный дрон", lexicon.phrase(ThreatLexiconKind.STRIKE_DRONE, NotificationSpeechStatus.EARLY, 1, "Вижу разведывательный дрон").text)
        assertEquals("FPV-дроны", lexicon.phrase(ThreatLexiconKind.STRIKE_DRONE, NotificationSpeechStatus.EARLY, 1, "FPV-дроны над Шебекино").text)
        assertEquals("пуск крылатых", lexicon.phrase(ThreatLexiconKind.STRIKE_DRONE, NotificationSpeechStatus.EARLY, 1, "Пуск крылатых ракет").text)
        assertEquals("воздушная тревога", lexicon.phrase(ThreatLexiconKind.STRIKE_DRONE, NotificationSpeechStatus.EARLY, 1, "Авиационная опасность").text)
        val airDefense = lexicon.phrase(ThreatLexiconKind.STRIKE_DRONE, NotificationSpeechStatus.EARLY, 1, "Сработала ПВО, Шебекино")
        assertEquals(ThreatLexiconKind.AIR_DEFENSE, airDefense.kind)
        assertEquals("сработала ПВО", airDefense.text)
        assertTrue(airDefense.fromSource)
        assertEquals("глаз", lexicon.phrase(ThreatLexiconKind.RECON_DRONE, NotificationSpeechStatus.EARLY, 1, "Над городом глаз").text)
    }

    @Test
    fun seedAndStatusSelectAmongVariantsForEveryKindWithoutChangingInternalType() {
        for (kind in ThreatLexiconKind.entries) {
            val variants = (0..120).map { seed ->
                lexicon.phrase(kind, NotificationSpeechStatus.EARLY, seed, place = "Шебекино").text
            }.toSet()
            assertTrue("$kind обязан давать разнообразие, получено $variants", variants.size >= 2)
            assertTrue("все варианты $kind из ресурса", variants.all { text ->
                lexicon.variants(kind).any { template ->
                    template == text || (template.contains("{target}") && text.startsWith(template.substringBefore("{target}")))
                }
            })
        }
        val early = lexicon.phrase(ThreatLexiconKind.MISSILE, NotificationSpeechStatus.EARLY, 42)
        val confirmed = lexicon.phrase(ThreatLexiconKind.MISSILE, NotificationSpeechStatus.CONFIRMED, 42)
        assertEquals(ThreatLexiconKind.MISSILE, early.kind)
        assertEquals(ThreatLexiconKind.MISSILE, confirmed.kind)
    }

    @Test
    fun ttsFormulasAreExactForEarlyConfirmedAndBattle() {
        val early = signal("s1", EarlySignalType.DRONE, "Летит ударный БПЛА")
        assertEquals("Ранний сигнал. Белгородская область. Ударный дрон. Не подтверждено", earlySpeechText(early))
        val confirmed = signal("s2", EarlySignalType.FPV, "FPV-дроны", EarlySignalStatus.CONFIRMED_OFFICIAL)
        assertEquals("Белгородская область. FPV-дроны. Подтверждено официально", earlySpeechText(confirmed))
        // Часть E: боевые фразы APK — побайтово из словаря веба (index.html SPEECH_PHRASES).
        assertEquals("Москва. Опасность атаки беспилотных летательных аппаратов", DangerSpeech.utterance(battle(sourceText = "Летит ударный БПЛА"), false).text)
        assertEquals("Москва. Ракетная опасность", DangerSpeech.utterance(battle(DangerType.MISSILE, "Ракетная опасность"), false).text)
    }

    @Test
    fun feedBodiesCarryVarietyWhileStructuralTypeAndRegionRemainIntact() {
        val signal = signal("feed", EarlySignalType.RECON, "Вижу разведывательный дрон")
        assertEquals("Разведывательный дрон.", NotificationLexicon.earlyFeedBody(signal))
        assertEquals(EarlySignalType.RECON, signal.type)
        assertEquals("RU-BEL", signal.regionCode)
        assertEquals("Ударный дрон.", NotificationLexicon.battleFeedBody(battle(sourceText = "Летит ударный БПЛА")))
        assertEquals(DangerType.DRONE, battle().dangerType)
        assertEquals(null, NotificationLexicon.battleFeedBody(battle().copy(kind = EventKind.ALL_CLEAR)))
    }

    @Test
    fun stormOneHundredEarlyPlusOneBattleProducesValidTextsAndKeepsClassification() {
        val signals = (0 until 100).map { i ->
            signal("storm-$i", EarlySignalType.entries[i % EarlySignalType.entries.size], "БПЛА замечен")
        }
        val battle = battle(DangerType.MISSILE, "Пуск крылатых ракет")
        val texts = signals.map { earlySpeechText(it) } + DangerSpeech.utterance(battle, true, "Чистяково").text
        assertEquals(101, texts.size)
        assertTrue(texts.dropLast(1).all { it.startsWith("Ранний сигнал. ") && it.endsWith(" Не подтверждено") })
        assertEquals("Внимание! Москва. Ракетная опасность. Чистяково.", texts.last())
        assertEquals(EarlySignalType.entries.toList(), signals.map { it.type }.distinct())
        assertEquals(DangerType.MISSILE, battle.dangerType)
        assertNotEquals(texts[0], texts[1])
    }

    @Test
    fun earlyLayerHasNoOldBureaucraticSourcePrefix() {
        val early = signal("banned", EarlySignalType.DRONE, "Летит ударный БПЛА")
        val text = earlySpeechText(early)
        assertFalse(text.contains("Неофициальный источник"))
        assertFalse(NotificationLexicon.earlyFeedBody(early).contains("Неофициальный источник"))
    }
}
