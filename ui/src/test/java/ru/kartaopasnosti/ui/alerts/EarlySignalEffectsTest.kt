package ru.kartaopasnosti.ui.alerts

import org.junit.Assert.assertEquals
import org.junit.Test
import ru.kartaopasnosti.data.model.EarlySignal
import ru.kartaopasnosti.data.model.EarlySignalConfidence
import ru.kartaopasnosti.data.model.EarlySignalStatus
import ru.kartaopasnosti.data.model.EarlySignalType

class EarlySignalEffectsTest {
    private fun signal(confirmations: Int, type: EarlySignalType = EarlySignalType.DRONE) = EarlySignal(
        id = "test",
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
        status = EarlySignalStatus.ACTIVE,
    )

    @Test
    fun weakUsesQuietBeepConfidentUsesTtsAndOffUsesOnlyVibration() {
        assertEquals(EarlySoundDecision.WEAK_BEEP, earlySoundDecision(signal(1), earlySoundEnabled = true))
        assertEquals(EarlySoundDecision.CONFIDENT_TTS, earlySoundDecision(signal(2), earlySoundEnabled = true))
        assertEquals(EarlySoundDecision.MUTED_VIBRATE, earlySoundDecision(signal(1), earlySoundEnabled = false))
        assertEquals(EarlySoundDecision.MUTED_VIBRATE, earlySoundDecision(signal(2), earlySoundEnabled = false))
    }

    @Test
    fun ttsFormulaMatchesLayer2ContractWithoutAttentionWord() {
        assertEquals(
            "Неофициальный источник: Белгородская область, БПЛА",
            earlySpeechText(signal(2)),
        )
        assertEquals(
            "Неофициальный источник: Белгородская область, ракетная опасность",
            earlySpeechText(signal(2, EarlySignalType.MISSILE)),
        )
        assertEquals(
            "Неофициальный источник: Белгородская область, разведка",
            earlySpeechText(signal(2, EarlySignalType.RECON)),
        )
    }
}
