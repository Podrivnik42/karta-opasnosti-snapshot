package ru.assistpilot.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.assistpilot.app.geo.LatLon
import ru.assistpilot.app.offline.RadioHorizonMath
import ru.assistpilot.app.offline.RadioHorizonResult
import ru.assistpilot.app.ui.theme.AssistColors
import kotlin.math.roundToInt

private const val RADIO_HORIZON_ARC = "arc"
private const val RADIO_HORIZON_TERRAIN = "terrain"

/**
 * Фоновая панель «Живой радио-горизонт» (правка к Б.2): полупрозрачный оверлей
 * поверх карты в нижнем левом углу, без scrim и без блокировки карты.
 * Закрытие — повторный тап чипа РГ (или маленький крестик).
 */
@Composable
fun RadioHorizonOverlay(
    gpsPoint: LatLon?,
    profile: RadioHorizonResult?,
    iconVariant: String,
    onToggleIcon: () -> Unit,
    onClose: () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val panelWidth = (maxWidth * 0.34f).coerceIn(190.dp, 390.dp)
        val panelHeight = (maxHeight * 0.30f).coerceIn(150.dp, 220.dp)
        // На низких экранах панель сдвигается правее колонки чипов, чтобы не читать график сквозь чипы.
        val startPad = if (maxHeight < 700.dp) 60.dp else 10.dp
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .navigationBarsPadding()
                .padding(start = startPad, bottom = 64.dp)
                .width(panelWidth)
                .height(panelHeight)
                .assistChip(RoundedCornerShape(17.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "ЖИВОЙ РАДИО-ГОРИЗОНТ",
                    color = AssistColors.Accent,
                    fontSize = 9.5.sp,
                    lineHeight = 12.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.4.sp,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                )
                Text(
                    text = if (iconVariant == RADIO_HORIZON_TERRAIN) "РЕЛЬЕФ" else "ДУГА",
                    color = AssistColors.TextMuted,
                    fontSize = 8.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onToggleIcon)
                        .padding(horizontal = 5.dp, vertical = 3.dp),
                )
                Text(
                    text = "✕",
                    color = AssistColors.TextSecondary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onClose)
                        .padding(horizontal = 6.dp, vertical = 0.dp),
                )
            }
            Spacer(Modifier.height(2.dp))
            if (gpsPoint == null) {
                Text(
                    text = "Нет точки стояния — включите GPS",
                    color = AssistColors.Warning,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            } else if (profile == null) {
                Text(
                    text = "Расчёт профиля по локальному DEM-кэшу…",
                    color = AssistColors.TextSecondary,
                    fontSize = 10.sp,
                    lineHeight = 14.sp,
                )
            } else if (profile.samePoint) {
                Text(
                    text = "Точка стояния и прицел совпадают — выберите направление на карте",
                    color = AssistColors.Warning,
                    fontSize = 10.sp,
                    lineHeight = 14.sp,
                )
            } else if (profile.startAltM == null) {
                Text(
                    text = "Нет высоты точки стояния в DEM · профиль недоступен",
                    color = AssistColors.Warning,
                    fontSize = 10.sp,
                    lineHeight = 14.sp,
                )
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LegendSwatch(AssistColors.TextSecondary)
                    Text(" РЕЛЬЕФ", color = AssistColors.TextMuted, fontSize = 7.5.sp)
                    Spacer(Modifier.width(7.dp))
                    LegendSwatch(AssistColors.Accent)
                    Text(" ЛУЧ", color = AssistColors.TextMuted, fontSize = 7.5.sp)
                    if (profile.hasShadow) {
                        Spacer(Modifier.width(7.dp))
                        LegendSwatch(Color(0xFF70879E))
                        Text(" ТЕНЬ", color = AssistColors.TextMuted, fontSize = 7.5.sp)
                    }
                }
                val requiredAbove = profile.requiredFlightAboveStartM
                val requiredAbs = profile.requiredAbsoluteAltM
                if (requiredAbove != null && requiredAbs != null) {
                    Text(
                        text = "ВЫСОТА ПОЛЁТА ДЛЯ ВИДИМОСТИ (h_треб)",
                        color = AssistColors.Warning,
                        fontSize = 8.sp,
                        lineHeight = 10.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                RadioHorizonGraph(profile, Modifier.fillMaxWidth().weight(1f))
                if (profile.hasMissing) {
                    Text(
                        text = "вне кэша DEM · доступно офлайн после загрузки по Wi-Fi",
                        color = AssistColors.Warning,
                        fontSize = 8.5.sp,
                        lineHeight = 11.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun LegendSwatch(color: Color) {
    androidx.compose.foundation.layout.Box(
        modifier = Modifier
            .size(7.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(color),
    )
}

@Composable
private fun RadioHorizonGraph(profile: RadioHorizonResult, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    Canvas(modifier) {
        val samples = profile.samples
        if (samples.isEmpty()) return@Canvas
        val left = 26.dp.toPx()
        val right = 8.dp.toPx()
        val top = 32.dp.toPx()
        val bottom = 12.dp.toPx()
        val plotW = (size.width - left - right).coerceAtLeast(1f)
        val plotH = (size.height - top - bottom).coerceAtLeast(1f)
        val values = samples.mapNotNull { it.terrainM } + samples.map { it.losM } +
            listOfNotNull(profile.requiredAbsoluteAltM)
        var minH = values.minOrNull() ?: 0.0
        var maxH = values.maxOrNull() ?: 1.0
        if (maxH - minH < 20.0) {
            val c = (maxH + minH) / 2.0
            minH = c - 10.0
            maxH = c + 10.0
        }
        val pad = (maxH - minH) * 0.12
        minH -= pad
        maxH += pad
        fun px(distanceM: Double): Float = left + (distanceM / profile.distanceM).toFloat() * plotW
        fun py(heightM: Double): Float = top + ((maxH - heightM) / (maxH - minH)).toFloat() * plotH

        drawRect(color = AssistColors.PanelElevated.copy(alpha = 0.35f), topLeft = Offset(left, top), size = Size(plotW, plotH))
        // горизонтальная сетка
        for (i in 0..2) {
            val gy = top + plotH * i / 2f
            drawLine(AssistColors.Border.copy(alpha = 0.5f), Offset(left, gy), Offset(left + plotW, gy), 1f)
        }
        // вертикальная шкала H — сбоку (минимум/середина/максимум)
        val hStyle = TextStyle(color = AssistColors.TextMuted, fontSize = 8.sp)
        val hLabelStyle = TextStyle(color = AssistColors.TextSecondary, fontSize = 8.5.sp, fontWeight = FontWeight.Bold)
        val hLabel = measurer.measure("H, м", hLabelStyle)
        drawText(hLabel, topLeft = Offset(2f, 4f))
        for (i in 0..2) {
            val h = maxH - (maxH - minH) * i / 2.0
            val label = measurer.measure(h.roundToInt().toString(), hStyle)
            val gy = top + plotH * i / 2f
            drawText(label, topLeft = Offset(left - label.size.width - 4f, (gy - label.size.height / 2f).coerceAtLeast(top - label.size.height / 2f)))
        }
        // горизонтальная шкала L — сверху, отметки дистанций от точки стояния
        val lStyle = TextStyle(color = AssistColors.TextMuted, fontSize = 8.sp)
        val lLabelStyle = TextStyle(color = AssistColors.TextSecondary, fontSize = 8.5.sp, fontWeight = FontWeight.Bold)
        val lHeading = measurer.measure("L, ${if (profile.distanceM >= 1000.0) "км" else "м"}", lLabelStyle)
        drawText(lHeading, topLeft = Offset(left + plotW - lHeading.size.width - 2.dp.toPx(), 1f))
        for (i in 0..4) {
            val d = profile.distanceM * i / 4.0
            val x = px(d)
            val label = measurer.measure(RadioHorizonMath.formatDistance(d), lStyle)
            val tx = (x - label.size.width / 2f).coerceIn(2f, size.width - label.size.width - 2f)
            drawText(label, topLeft = Offset(tx, top - label.size.height - 2f))
            drawLine(AssistColors.BorderBright.copy(alpha = 0.7f), Offset(x, top - 3f), Offset(x, top + 3f), 1f)
        }

        // ЗАГОРИЗОНТНАЯ ТЕНЬ — нейтральная заливка между рельефом и лучом
        var i = 0
        while (i < samples.size) {
            if (!samples[i].shadow) { i++; continue }
            val start = i
            while (i + 1 < samples.size && samples[i + 1].shadow) i++
            val end = i
            val path = Path()
            path.moveTo(px(samples[start].distanceM), py(samples[start].losM))
            for (k in start..end) path.lineTo(px(samples[k].distanceM), py(samples[k].losM))
            for (k in end downTo start) {
                val t = samples[k].terrainM ?: continue
                path.lineTo(px(samples[k].distanceM), py(t))
            }
            path.close()
            drawPath(path, color = Color(0xFF70879E).copy(alpha = 0.30f))
            i++
        }

        // Рельеф — ломаная по доступным точкам
        val terrainPath = Path()
        var started = false
        for (s in samples) {
            val t = s.terrainM
            if (t == null) { started = false; continue }
            val x = px(s.distanceM)
            val y = py(t)
            if (!started) { terrainPath.moveTo(x, y); started = true } else terrainPath.lineTo(x, y)
        }
        drawPath(terrainPath, color = AssistColors.TextSecondary, style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))

        // Линия прямого визирования с кривизной и рефракцией k=4/3
        val losPath = Path()
        for ((idx, s) in samples.withIndex()) {
            val x = px(s.distanceM)
            val y = py(s.losM)
            if (idx == 0) losPath.moveTo(x, y) else losPath.lineTo(x, y)
        }
        drawPath(
            losPath,
            color = AssistColors.Accent,
            style = Stroke(
                width = 1.4.dp.toPx(),
                cap = StrokeCap.Round,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 5.dp.toPx())),
            ),
        )

        // Динамическая h_треб: минимальная высота полёта у точки стояния для видимости прицела.
        val reqAbs = profile.requiredAbsoluteAltM
        val reqAbove = profile.requiredFlightAboveStartM
        if (reqAbs != null && reqAbove != null) {
            val reqY = py(reqAbs)
            drawLine(
                color = AssistColors.Warning,
                start = Offset(left, reqY),
                end = Offset(left + plotW, reqY),
                strokeWidth = 1.4.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())),
            )
            val primary = measurer.measure("+${reqAbove.roundToInt()} м", TextStyle(color = AssistColors.Warning, fontSize = 11.sp, fontWeight = FontWeight.Bold))
            val lx = (left + plotW * 0.42f).coerceAtMost(left + plotW - primary.size.width - 4.dp.toPx()).coerceAtLeast(2f)
            val ly = (if (reqY > top + plotH * 0.6f) {
                reqY - primary.size.height - 3.dp.toPx()
            } else {
                reqY + 3.dp.toPx()
            }).coerceIn(2f, (top + plotH - primary.size.height - 2.dp.toPx()).coerceAtLeast(2f))
            drawLabelBg(primary, lx, ly)
            drawText(primary, topLeft = Offset(lx, ly))
        }

        // старт: цифра высоты точки стояния
        val startX = px(0.0)
        val startY = py(profile.startAltM ?: 0.0)
        drawCircle(AssistColors.Accent, radius = 2.6.dp.toPx(), center = Offset(startX, startY))
        val startLabel = measurer.measure("${profile.startAltM?.roundToInt() ?: 0} м", TextStyle(color = AssistColors.TextPrimary, fontSize = 10.sp, fontWeight = FontWeight.Bold))
        drawLabelBg(startLabel, startX + 4.dp.toPx(), (startY - startLabel.size.height - 3.dp.toPx()).coerceAtLeast(2f))
        drawText(startLabel, topLeft = Offset((startX + 4.dp.toPx()).coerceAtMost(size.width - startLabel.size.width - 2f), (startY - startLabel.size.height - 3.dp.toPx()).coerceAtLeast(2f)))

        // вершины, встреченные лучом (гребни в тени)
        for (peak in profile.peaks) {
            val s = samples.getOrNull(peak.sampleIndex) ?: continue
            val x = px(s.distanceM)
            val y = py(peak.altitudeM)
            drawCircle(AssistColors.Warning, radius = 2.4.dp.toPx(), center = Offset(x, y))
            val label = measurer.measure("${peak.altitudeM.roundToInt()} м", TextStyle(color = AssistColors.TextPrimary, fontSize = 9.5.sp, fontWeight = FontWeight.Bold))
            val lx = (x - label.size.width / 2f).coerceIn(2f, size.width - label.size.width - 2f)
            val ly = (y - label.size.height - 6.dp.toPx()).coerceAtLeast(2f)
            drawLabelBg(label, lx, ly)
            drawText(label, topLeft = Offset(lx, ly))
        }

        // конец луча: румб + азимут
        val endX = px(profile.distanceM)
        val endY = py(profile.endAltM ?: profile.startAltM ?: 0.0)
        drawCircle(AssistColors.Accent, radius = 2.2.dp.toPx(), center = Offset(endX, endY))
        val endLabel = measurer.measure(profile.bearing.display, TextStyle(color = AssistColors.Accent, fontSize = 11.sp, fontWeight = FontWeight.Bold))
        val azLabel = measurer.measure(profile.bearing.azimuthDisplay, TextStyle(color = AssistColors.TextSecondary, fontSize = 8.5.sp))
        val ex = (endX - endLabel.size.width - 4.dp.toPx()).coerceAtLeast(2f)
        val ey = (top + plotH - endLabel.size.height - azLabel.size.height - 6.dp.toPx()).coerceAtLeast(2f)
        drawLabelBg(endLabel, ex, ey)
        drawText(endLabel, topLeft = Offset(ex, ey))
        drawLabelBg(azLabel, ex, ey + endLabel.size.height + 1.dp.toPx())
        drawText(azLabel, topLeft = Offset(ex, ey + endLabel.size.height + 1.dp.toPx()))
    }
}

private fun DrawScope.drawLabelBg(label: androidx.compose.ui.text.TextLayoutResult, x: Float, y: Float) {
    drawRoundRect(
        color = AssistColors.Night.copy(alpha = 0.82f),
        topLeft = Offset(x - 3f, y - 1f),
        size = Size(label.size.width + 6f, label.size.height + 2f),
        cornerRadius = CornerRadius(4f, 4f),
    )
}
