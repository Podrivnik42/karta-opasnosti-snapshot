package ru.kartaopasnosti.ui.early

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import ru.kartaopasnosti.data.model.DangerLevel
import ru.kartaopasnosti.data.model.DangerType
import ru.kartaopasnosti.data.model.EarlySignal
import ru.kartaopasnosti.data.model.EarlySignalConfidence
import ru.kartaopasnosti.data.model.EarlySignalStatus
import ru.kartaopasnosti.data.model.EarlySignalType
import ru.kartaopasnosti.ui.components.dangerVisualStyle
import ru.kartaopasnosti.ui.components.earlyMotionEventId
import ru.kartaopasnosti.ui.components.earlySignalBattleDangerType
import ru.kartaopasnosti.ui.components.earlySignalVisualStyle
import ru.kartaopasnosti.ui.components.earlyWarningVisualStyle

class EarlyVisualPaletteTest {
    private val now = 1_800_000_000_000L

    private fun signal(
        type: EarlySignalType = EarlySignalType.DRONE,
        status: EarlySignalStatus = EarlySignalStatus.ACTIVE,
    ) = EarlySignal(
        id = "palette-${type.name}-${status.name}",
        regionCode = "RU-BEL",
        type = type,
        place = "Шебекино",
        sourceIds = listOf("lpr1_Belgorod_alarm"),
        confirmations = 1,
        confidence = EarlySignalConfidence.WEAK,
        firstAt = now,
        lastAt = now,
        displayUntil = now + 15 * 60_000L,
        linkUntil = now + 3 * 60 * 60_000L,
        status = status,
    )

    @Test
    fun earlyUnconfirmedIsWarningAndConfirmedIsBattleDangerPalette() {
        val warning = dangerVisualStyle(DangerType.DRONE, DangerLevel.WARNING)
        assertEquals(warning, earlyWarningVisualStyle())
        for (type in EarlySignalType.values()) {
            val unconfirmed = signal(type = type, status = EarlySignalStatus.ACTIVE)
            assertEquals("Раннее неподтверждённое всегда WARNING-палитра", warning, earlySignalVisualStyle(unconfirmed))
            assertNotEquals(
                "Неподтверждённое не должно быть красной боевой палитрой",
                dangerVisualStyle(DangerType.DRONE, DangerLevel.ATTACK),
                earlySignalVisualStyle(unconfirmed),
            )
        }
        val confirmedDrone = signal(type = EarlySignalType.DRONE, status = EarlySignalStatus.CONFIRMED_OFFICIAL)
        assertEquals(
            "Подтверждённое — та же danger/ATTACK-палитра, что у боевого",
            dangerVisualStyle(DangerType.DRONE, DangerLevel.ATTACK),
            earlySignalVisualStyle(confirmedDrone),
        )
        assertNotEquals(warning, earlySignalVisualStyle(confirmedDrone))
    }

    @Test
    fun earlyIconAndMotionFollowBattleTypeSelection() {
        assertEquals(DangerType.DRONE, earlySignalBattleDangerType(signal(EarlySignalType.DRONE)))
        assertEquals(DangerType.DRONE, earlySignalBattleDangerType(signal(EarlySignalType.FPV)))
        assertEquals(DangerType.MISSILE, earlySignalBattleDangerType(signal(EarlySignalType.MISSILE)))
        assertEquals(DangerType.AVIATION, earlySignalBattleDangerType(signal(EarlySignalType.AVIATION)))
        assertEquals("RECON использует боевую сирену AIR", DangerType.AIR, earlySignalBattleDangerType(signal(EarlySignalType.RECON)))
    }

    @Test
    fun motionIdIsDeterministic() {
        assertEquals(earlyMotionEventId("signal-1"), earlyMotionEventId("signal-1"))
        assertNotEquals(earlyMotionEventId("signal-1"), earlyMotionEventId("signal-2"))
    }
}
