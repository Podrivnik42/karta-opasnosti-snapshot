package ru.kartaopasnosti.ui.alerts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.kartaopasnosti.data.model.EarlySignal
import ru.kartaopasnosti.data.model.EarlySignalConfidence
import ru.kartaopasnosti.data.model.EarlySignalStatus
import ru.kartaopasnosti.data.model.EarlySignalType

class EarlySignalEffectsTest {
    private fun signal(
        confirmations: Int,
        type: EarlySignalType = EarlySignalType.DRONE,
        status: EarlySignalStatus = EarlySignalStatus.ACTIVE,
        sourceText: String? = null,
        id: String = "test",
    ) = EarlySignal(
        id = id,
        regionCode = "RU-BEL",
        type = type,
        place = "Шебекино",
        sourceIds = listOf("lpr1_Belgorod_alarm"),
        confirmations = confirmations,
        confidence = if (confirmations >= 2) EarlySignalConfidence.CONFIDENT else EarlySignalConfidence.WEAK,
        firstAt = 1_000L,
        lastAt = 1_000L,
        displayUntil = 901_000L,
        linkUntil = 10_801_000L,
        status = status,
        sourceText = sourceText,
    )

    @Test
    fun weakUsesQuietBeepConfidentUsesTtsAndOffUsesOnlyVibration() {
        assertEquals(EarlySoundDecision.WEAK_BEEP, earlySoundDecision(signal(1), earlySoundEnabled = true))
        assertEquals(EarlySoundDecision.CONFIDENT_TTS, earlySoundDecision(signal(2), earlySoundEnabled = true))
        assertEquals(EarlySoundDecision.MUTED_VIBRATE, earlySoundDecision(signal(1), earlySoundEnabled = false))
        assertEquals(EarlySoundDecision.MUTED_VIBRATE, earlySoundDecision(signal(2), earlySoundEnabled = false))
    }

    @Test
    fun earlyTtsUsesLiveFormulaAndSourceWords() {
        assertEquals(
            "Ранний сигнал. Белгородская область. Ударный дрон. Не подтверждено",
            earlySpeechText(signal(2, sourceText = "Летит ударный БПЛА")),
        )
        assertEquals(
            "Ранний сигнал. Белгородская область. Ракетная опасность. Не подтверждено",
            earlySpeechText(signal(2, EarlySignalType.MISSILE, sourceText = "Ракетная опасность!")),
        )
        assertEquals(
            "Ранний сигнал. Белгородская область. Разведывательный дрон. Не подтверждено",
            earlySpeechText(signal(2, EarlySignalType.RECON, sourceText = "Вижу разведывательный дрон")),
        )
        assertEquals(
            "Ранний сигнал. Белгородская область. FPV-дроны. Не подтверждено",
            earlySpeechText(signal(2, EarlySignalType.FPV, sourceText = "FPV-дроны над Шебекино")),
        )
        assertEquals(
            "Ранний сигнал. Белгородская область. Воздушная тревога. Не подтверждено",
            earlySpeechText(signal(2, EarlySignalType.AVIATION, sourceText = "Авиационная опасность")),
        )
    }

    @Test
    fun confirmedTtsUsesOfficialFormulaAndAirDefenseLexicon() {
        val confirmed = signal(2, EarlySignalType.FPV, EarlySignalStatus.CONFIRMED_OFFICIAL, "FPV-дроны над Шебекино")
        assertEquals("Белгородская область. FPV-дроны. Подтверждено официально", earlySpeechText(confirmed))
        val airDefense = signal(1, EarlySignalType.DRONE, sourceText = "Сработала ПВО, Шебекино")
        assertEquals("Ранний сигнал. Белгородская область. Сработала ПВО. Не подтверждено", earlySpeechText(airDefense))
    }

    @Test
    fun earlyTtsHasNoBureaucraticPrefixOrAttackClichés() {
        val banned = listOf("Неофициальный источник", "Объявлена", "Опасность атаки", "Угроза атаки", "угроза атаки")
        for (type in EarlySignalType.entries) for (seed in 0 until 50) {
            val text = earlySpeechText(signal(2, type, id = "seed-$type-$seed"))
            assertTrue(text.startsWith("Ранний сигнал. Белгородская область. "))
            assertTrue(text.endsWith(" Не подтверждено"))
            banned.forEach { assertFalse("Канцелярит «$it» в ранней фразе: $text", text.contains(it)) }
        }
    }
}
