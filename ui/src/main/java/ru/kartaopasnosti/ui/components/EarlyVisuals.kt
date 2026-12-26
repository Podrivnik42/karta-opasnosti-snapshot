package ru.kartaopasnosti.ui.components

import androidx.compose.ui.graphics.Color
import ru.kartaopasnosti.data.model.DangerLevel
import ru.kartaopasnosti.data.model.DangerType
import ru.kartaopasnosti.data.model.EarlySignal
import ru.kartaopasnosti.data.model.EarlySignalStatus
import ru.kartaopasnosti.data.model.EarlySignalType

/**
 * Ролевая цветовая система слоя 2:
 *  - раннее/неподтверждённое — существующая WARNING-палитра DRONE (жёлтый);
 *  - подтверждённое официально — боевая ATTACK-палитра (красный);
 *  - иконография/тип полёта — как у боевых строк (БПЛА/ракета/сирена/самолёт).
 */
fun earlyWarningVisualStyle(): DangerVisualStyle =
    dangerVisualStyle(DangerType.DRONE, DangerLevel.WARNING)

fun earlySignalBattleDangerType(signal: EarlySignal): DangerType = when (signal.type) {
    EarlySignalType.DRONE, EarlySignalType.FPV -> DangerType.DRONE
    EarlySignalType.MISSILE -> DangerType.MISSILE
    EarlySignalType.AVIATION -> DangerType.AVIATION
    EarlySignalType.RECON -> DangerType.AIR
}

fun earlySignalVisualStyle(signal: EarlySignal): DangerVisualStyle =
    if (signal.status == EarlySignalStatus.CONFIRMED_OFFICIAL) {
        dangerVisualStyle(earlySignalBattleDangerType(signal), DangerLevel.ATTACK)
    } else {
        earlyWarningVisualStyle()
    }

fun earlySignalAccent(signal: EarlySignal): Color = earlySignalVisualStyle(signal).accent

/** Детерминированный Long-id для переиспользования EventMotionBand (тот же компонент, что у боевых). */
fun earlyMotionEventId(signalId: String): Long =
    signalId.fold(7L) { acc, ch -> acc * 31L + ch.code.toLong() }
