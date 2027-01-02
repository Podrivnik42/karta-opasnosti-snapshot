package ru.assistpilot.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import ru.assistpilot.app.geo.LatLon
import ru.assistpilot.app.geo.Sk42Converter
import ru.assistpilot.app.offline.RadioHorizonMath
import ru.assistpilot.app.offline.RadioHorizonPalette
import ru.assistpilot.app.offline.RadioHorizonPeak
import ru.assistpilot.app.offline.RadioHorizonResult
import ru.assistpilot.app.ui.theme.AssistColors
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private val AxisBlack = Color(RadioHorizonPalette.AXIS_BLACK)
private val AxisRed = Color(RadioHorizonPalette.AXIS_H_RED)
private val StartOrange = Color(RadioHorizonPalette.START_ORANGE)
private val HreqGreen = Color(RadioHorizonPalette.HREQ_GREEN)
private val TerrainBrown = Color(RadioHorizonPalette.TERRAIN_BROWN)

/**
 * REV.3 + ДОП-5/8/14/17: РГ — подложка (~25% серого чипов) поверх карты.
 * Только оси L/H, стартовая линия, коричневый рельеф, зелёный пунктир h_треб,
 * метка удаления и азимут (ДОП-6 — в строке удаления). Тексты — по цветовому протоколу
 * ДОП-7, с белой обводкой для читаемости.
 * Закрытие — тап чипа РГ.
 */
@Composable
fun RadioHorizonOverlay(
    gpsEnabled: Boolean,
    positioningPoint: LatLon?,
    profile: RadioHorizonResult?,
    cameraMoving: Boolean,
    onMoveStartToPeak: (LatLon) -> Unit,
) {
    val measurer = rememberTextMeasurer()
    val targetScale = remember(profile) { profile?.let { RadioHorizonMath.verticalScale(it) } }
    val animatedTop by animateFloatAsState(
        targetValue = targetScale?.top?.toFloat() ?: 0f,
        animationSpec = tween(300),
        label = "radio_horizon_top",
    )
    val animatedBottom by animateFloatAsState(
        targetValue = targetScale?.bottom?.toFloat() ?: 0f,
        animationSpec = tween(300),
        label = "radio_horizon_bottom",
    )
    var dialogPeak by remember { mutableStateOf<RadioHorizonPeak?>(null) }
    LaunchedEffect(cameraMoving, profile?.blockingPeak?.sampleIndex, profile?.blockingPeak?.altitudeM, profile?.distanceM) {
        dialogPeak = when {
            cameraMoving -> null
            profile?.blockingPeak != null -> profile.blockingPeak
            else -> null
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // ДОП-3: панель +12–15% к прежним габаритам, позиция прежняя (нижний левый угол).
        val panelWidth = (maxWidth * 0.38f).coerceIn(214.dp, 440.dp)
        val panelHeight = (maxHeight * 0.34f).coerceIn(170.dp, 250.dp)
        // ДОП-17: в обычном ландшафте левая кромка панели совпадает с X бренд-чипа (10dp);
        // только на очень низких экранах оставляем 60dp, чтобы не перекрыть рабочие кнопки.
        val startPad = if (maxHeight < 520.dp) 60.dp else 10.dp
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .navigationBarsPadding()
                .padding(start = startPad, bottom = 64.dp)
                .width(panelWidth)
                .height(panelHeight)
                .background(Color(RadioHorizonPalette.PANEL_BACKING), RoundedCornerShape(17.dp)),
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val state = when {
                    gpsEnabled && positioningPoint == null -> "Ожидание GPS-фикса"
                    positioningPoint == null -> "Привязка к прицелу…"
                    profile == null -> "Расчёт профиля по локальному DEM…"
                    profile.samePoint -> "Прицел в точке старта — выберите направление"
                    profile.startAltM == null -> "Нет высоты точки старта в DEM"
                    else -> null
                }
                if (state != null) {
                    drawOutlinedText(
                        measurer = measurer,
                        text = state,
                        x = 8.dp.toPx(),
                        y = 8.dp.toPx(),
                        fontSize = 10.5f,
                        anchor = "left",
                    )
                } else if (profile != null) {
                    val hMin = animatedBottom.toDouble()
                    val hMax = animatedTop.toDouble()
                    if (hMax > hMin) drawRadioHorizonGraph(profile, measurer, hMin, hMax)
                }
            }
        }
    }
    val blockingForDialog = dialogPeak
    if (blockingForDialog != null && profile != null) {
        AlertDialog(
            onDismissRequest = { dialogPeak = null },
            title = { Text("РАДИО-ГОРИЗОНТА НЕТ") },
            text = {
                Text(
                    "Переместить точку старта на высоту ${RadioHorizonMath.formatAltitude(blockingForDialog.altitudeM)} " +
                        "(удаление ${RadioHorizonMath.formatDistance(blockingForDialog.distanceM)})?",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    profile.samples.getOrNull(blockingForDialog.sampleIndex)?.let { onMoveStartToPeak(it.point) }
                    dialogPeak = null
                }) { Text("Переместить") }
            },
            dismissButton = {
                TextButton(onClick = { dialogPeak = null }) { Text("Отмена") }
            },
        )
    }
}

private fun DrawScope.drawRadioHorizonGraph(
    profile: RadioHorizonResult,
    measurer: TextMeasurer,
    hMin: Double,
    hMax: Double,
) {
    val samples = profile.samples
    if (samples.isEmpty()) return
    val startAlt = profile.startAltM ?: return
    val left = 18.dp.toPx()
    val right = 10.dp.toPx()
    val top = 16.dp.toPx()
    val bottom = 22.dp.toPx()
    val plotW = (size.width - left - right).coerceAtLeast(1f)
    val plotH = (size.height - top - bottom).coerceAtLeast(1f)
    val bottomY = top + plotH
    val rightX = left + plotW
    // Линейная шкала H «для глаза»; стартовая линия при этом всегда на 25% снизу.
    fun px(distanceM: Double): Float = left + (distanceM / profile.distanceM).toFloat() * plotW
    fun py(heightM: Double): Float = top + ((hMax - heightM) / (hMax - hMin)).toFloat() * plotH
    val startY = py(startAlt)
    val halo = 1.2.dp.toPx()
    val reqAbs = profile.requiredAbsoluteAltM
    val reqAbove = profile.requiredFlightAboveStartM
    val curve = profile.requiredCurve
    val blockingPeak = profile.blockingPeak
    val closed = blockingPeak != null
    // ДОП-17/20: в закрытом состоянии подписывается первая блокирующая вершина.
    val ceilingPeak = blockingPeak ?: profile.significantPeaks.lastOrNull()
    // ДОП-12: связка не показывается при неполных данных DEM; вместо неё честная строка.
    val pairText = if (!profile.hasMissing && curve.isNotEmpty()) RadioHorizonMath.formatRequiredPair(profile) else null
    val showRequired = reqAbs != null && reqAbove != null && pairText != null && curve.isNotEmpty()
    val pairParts = pairText?.let { RadioHorizonMath.formatRequiredPairParts(profile) }
    val pairHeightLayout = pairParts?.let { measureOutlined(measurer, it.first, 10f) }
    val pairLayout = pairText?.let { measureOutlined(measurer, it, 10f) }
    val curveEndY = curve.lastOrNull()?.let { py(it.absoluteAltM) } ?: 0f
    val pairXLeft = if (pairLayout != null) {
        (rightX - 4.dp.toPx() - pairLayout.size.width).coerceAtLeast(left + 2.dp.toPx())
    } else 0f

    // Рельеф: коричневый контур + лёгкая прозрачная коричневая заливка (сквозь видна карта).
    clipRect(left = left, top = top, right = rightX, bottom = bottomY) {
        var i = 0
        while (i < samples.size) {
            while (i < samples.size && samples[i].terrainM == null) i++
            if (i >= samples.size) break
            val start = i
            while (i < samples.size && samples[i].terrainM != null) i++
            val end = i - 1
            val fill = Path()
            fill.moveTo(px(samples[start].distanceM), bottomY)
            for (k in start..end) {
                fill.lineTo(px(samples[k].distanceM), py(samples[k].terrainM ?: continue))
            }
            fill.lineTo(px(samples[end].distanceM), bottomY)
            fill.close()
            drawPath(fill, color = TerrainBrown.copy(alpha = 0.18f))
        }
        val terrainPath = Path()
        var started = false
        for (s in samples) {
            val t = s.terrainM
            if (t == null) { started = false; continue }
            val x = px(s.distanceM)
            val y = py(t)
            if (!started) { terrainPath.moveTo(x, y); started = true } else terrainPath.lineTo(x, y)
        }
        drawPath(
            terrainPath,
            color = TerrainBrown,
            style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )

        val endAlt = profile.endAltM ?: startAlt
        val redPoints = RadioHorizonMath.redTrajectory(profile)
        val sig = profile.significantPeaks
        // ДОП-23 финал: зелёная = красная + 20 м; при отсутствии значимых — горизонталь старт+20.
        val greenStartAlt = startAlt + 20.0
        fun redAlt(d: Double): Double {
            if (redPoints.isEmpty()) return startAlt
            if (d <= redPoints.first().distanceM) return redPoints.first().absoluteAltM
            for (i in 1 until redPoints.size) {
                val a = redPoints[i - 1]
                val b = redPoints[i]
                if (d <= b.distanceM) {
                    val f = if (b.distanceM > a.distanceM) (d - a.distanceM) / (b.distanceM - a.distanceM) else 0.0
                    return a.absoluteAltM + (b.absoluteAltM - a.absoluteAltM) * f
                }
            }
            return redPoints.last().absoluteAltM
        }
        fun greenAlt(d: Double): Double = if (sig.isEmpty()) startAlt + 20.0 else redAlt(d) + 20.0
        fun drawZone(color: Color, from: Int = 0, to: Int = samples.lastIndex, top: (Int) -> Double, bottom: (Int) -> Double) {
            var segStart = -1
            for (i in from..to) {
                val t = top(i)
                val b = bottom(i)
                val terrain = samples[i].terrainM
                val valid = terrain != null && t > b + 0.01
                if (valid && segStart < 0) segStart = i
                if (segStart >= 0 && (!valid || i == to)) {
                    val segEnd = if (valid) i else i - 1
                    if (segEnd >= segStart) {
                        val path = Path()
                        path.moveTo(px(samples[segStart].distanceM), py(bottom(segStart)))
                        for (k in segStart..segEnd) {
                            path.lineTo(px(samples[k].distanceM), py(top(k)))
                        }
                        // Обратный проход строго по тем же точкам bottom(d) — без диагонального
                        // замыкания и без заезда в рельеф (ДОП-25).
                        for (k in segEnd downTo segStart) {
                            path.lineTo(px(samples[k].distanceM), py(bottom(k)))
                        }
                        path.close()
                        drawPath(path, color)
                    }
                    segStart = -1
                }
            }
        }
        if (!closed && reqAbove != null) {
            if (sig.isEmpty()) {
                // Чистое поле: только зелёная зона А до прицела, красной линии нет.
                drawZone(
                    HreqGreen.copy(alpha = 0.20f),
                    top = { startAlt + 20.0 },
                    bottom = { i -> maxOf(startAlt, samples[i].terrainM ?: startAlt) },
                )
            } else {
                val firstIdx = sig.first().sampleIndex.coerceIn(0, samples.lastIndex)
                // Зона А: до первой значимой вершины зелёная от рельефа/оранжевой до зелёной.
                drawZone(
                    HreqGreen.copy(alpha = 0.20f),
                    from = 0,
                    to = firstIdx,
                    top = { i -> greenAlt(samples[i].distanceM) },
                    bottom = { i -> maxOf(startAlt, samples[i].terrainM ?: startAlt) },
                )
                // Зона Б: после первой значимой — красная мёртвая зона под красной траекторией.
                drawZone(
                    AxisRed.copy(alpha = 0.18f),
                    from = firstIdx,
                    to = samples.lastIndex,
                    top = { i -> redAlt(samples[i].distanceM) },
                    bottom = { i -> maxOf(startAlt, samples[i].terrainM ?: startAlt) },
                )
                // Зона В: зелёная 20-м лента между красной и зелёной.
                drawZone(
                    HreqGreen.copy(alpha = 0.20f),
                    from = firstIdx,
                    to = samples.lastIndex,
                    top = { i -> greenAlt(samples[i].distanceM) },
                    bottom = { i ->
                        maxOf(
                            redAlt(samples[i].distanceM),
                            startAlt,
                            samples[i].terrainM ?: startAlt,
                        )
                    },
                )
            }
        }

        // Стартовая линия — оранжевая, непунктирная, на высоте точки старта (константа).
        drawLine(StartOrange, Offset(left, startY), Offset(rightX, startY), 1.7.dp.toPx())

        // ДОП-23 финал: зелёная траектория = красная + 20 м; не спускается к прицелу.
        if (!closed && showRequired && reqAbove != null) {
            if (sig.isEmpty()) {
                drawLine(
                    color = HreqGreen,
                    start = Offset(left, py(greenStartAlt)),
                    end = Offset(rightX, py(greenStartAlt)),
                    strokeWidth = 1.5.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 4.dp.toPx())),
                )
            } else {
                val greenPath = Path()
                redPoints.forEachIndexed { index, point ->
                    val x = px(point.distanceM)
                    val y = py(point.absoluteAltM + 20.0)
                    if (index == 0) greenPath.moveTo(x, y) else greenPath.lineTo(x, y)
                }
                drawPath(
                    path = greenPath,
                    color = HreqGreen,
                    style = Stroke(
                        width = 1.5.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 4.dp.toPx())),
                    ),
                )
            }
        }
        // ДОП-23: красная траектория по значимым пикам + продолжение по наклону.
        if (!closed && sig.isNotEmpty() && redPoints.size >= 2) {
            val redPath = Path()
            redPoints.forEachIndexed { index, point ->
                val x = px(point.distanceM)
                val y = py(point.absoluteAltM)
                if (index == 0) redPath.moveTo(x, y) else redPath.lineTo(x, y)
            }
            drawPath(
                path = redPath,
                color = AxisRed,
                style = Stroke(
                    width = 1.5.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 4.dp.toPx())),
                ),
            )
        }
        if (closed && blockingPeak != null) {
            // ДОП-20: за блокирующей вершиной — красный пунктир к прицелу и надпись.
            drawLine(
                color = AxisRed,
                start = Offset(px(blockingPeak.distanceM), py(blockingPeak.altitudeM)),
                end = Offset(rightX, py(endAlt)),
                strokeWidth = 1.5.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 4.dp.toPx())),
            )
            val label = "РАДИО-ГОРИЗОНТА НЕТ"
            val layout = measureOutlined(measurer, label, 8.5f, AxisRed)
            val midX = (px(blockingPeak.distanceM) + rightX) / 2f
            val lineMidY = (py(blockingPeak.altitudeM) + py(endAlt)) / 2f
            // ДОП-21: надпись строго НА красной пунктирной линии, не на стартовой.
            val midY = lineMidY - layout.size.height / 2f
            drawOutlinedText(
                measurer,
                label,
                midX,
                midY.coerceIn(top + 2.dp.toPx(), bottomY - layout.size.height - 2.dp.toPx()),
                8.5f,
                "center",
                color = AxisRed,
            )
        }

    }

    // Оси: H — красная (ДОП-7), L — чёрная; тонкая белая обводка для тёмной карты.
    drawHaloLine(Offset(left, bottomY), Offset(left, top), 1.6.dp.toPx(), halo, AxisRed)
    drawHaloLine(Offset(left, top), Offset(left - 4.dp.toPx(), top + 7.dp.toPx()), 1.6.dp.toPx(), halo, AxisRed)
    drawHaloLine(Offset(left, top), Offset(left + 4.dp.toPx(), top + 7.dp.toPx()), 1.6.dp.toPx(), halo, AxisRed)
    drawHaloLine(Offset(left, bottomY), Offset(rightX, bottomY), 1.6.dp.toPx(), halo)
    drawHaloLine(Offset(rightX, bottomY), Offset(rightX - 7.dp.toPx(), bottomY - 4.dp.toPx()), 1.6.dp.toPx(), halo)
    drawHaloLine(Offset(rightX, bottomY), Offset(rightX - 7.dp.toPx(), bottomY + 4.dp.toPx()), 1.6.dp.toPx(), halo)

    val reserved = mutableListOf<Rect>()
    fun rectFor(layout: TextLayoutResult, x: Float, y: Float, anchor: String): Rect {
        val ox = when (anchor) {
            "center" -> x - layout.size.width / 2f
            "right" -> x - layout.size.width
            else -> x
        }
        return Rect(ox, y, ox + layout.size.width, y + layout.size.height)
    }
    fun overlaps(a: Rect, b: Rect): Boolean =
        a.left < b.right && a.right > b.left && a.top < b.bottom && a.bottom > b.top
    fun placeLabel(
        layout: TextLayoutResult,
        x: Float,
        yAbove: Float,
        yBelow: Float,
        anchor: String,
    ): Float {
        val step = layout.size.height + 2.dp.toPx()
        val minY = 2.dp.toPx()
        val maxY = (size.height - layout.size.height - 2.dp.toPx()).coerceAtLeast(minY)
        var y = yAbove
        var guard = 0
        while (guard < 12 && (y < minY || reserved.any { overlaps(rectFor(layout, x, y, anchor), it) })) {
            y -= step
            guard++
        }
        if (guard >= 12) {
            y = yBelow
            var g2 = 0
            while (g2 < 10 && (y > maxY || reserved.any { overlaps(rectFor(layout, x, y, anchor), it) })) {
                y += step
                g2++
            }
        }
        return y.coerceIn(minY, maxY)
    }

    /**
     * ДОП-15/18 A1: цифра жёстко якорится к вершине (X точно по вершине, Y не далее
     * двух строк от неё); если без наложения не помещается — скрывается полностью.
     */
    fun placeAnchored(
        layout: TextLayoutResult,
        x: Float,
        anchorY: Float,
        anchor: String,
        aboveOnly: Boolean = false,
    ): Float? {
        val h = layout.size.height.toFloat()
        val candidates = if (aboveOnly) {
            listOf(anchorY - h - 2.dp.toPx(), anchorY - 2f * h - 4.dp.toPx())
        } else {
            listOf(
                anchorY - h - 2.dp.toPx(),
                anchorY - 2f * h - 4.dp.toPx(),
                anchorY + 2.dp.toPx(),
                anchorY + h + 4.dp.toPx(),
            )
        }
        val minY = 2.dp.toPx()
        val maxY = (size.height - h - 2.dp.toPx()).coerceAtLeast(minY)
        for (y in candidates) {
            if (y < minY || y > maxY) continue
            val r = rectFor(layout, x, y, anchor)
            if (reserved.none { overlaps(r, it) }) return y
        }
        return null
    }

    // Подписи осей.
    val hLayout = drawOutlinedText(measurer, "H", 2.dp.toPx(), 1.dp.toPx(), 11f, "left", color = AxisRed)
    reserved += rectFor(hLayout, 2.dp.toPx(), 1.dp.toPx(), "left")
    val lLayout = drawOutlinedText(measurer, "L", rightX - 4.dp.toPx(), bottomY - 14.dp.toPx(), 11f, "right")
    reserved += rectFor(lLayout, rightX - 4.dp.toPx(), bottomY - 14.dp.toPx(), "right")

    // ДОП-18: тик на оси H на высоте старт+N + зелёная цифра N (дубль связки).
    if (showRequired && reqAbs != null && reqAbove != null) {
        val tickY = py(reqAbs)
        drawHaloLine(Offset(left - 4.dp.toPx(), tickY), Offset(left + 4.dp.toPx(), tickY), 1.4.dp.toPx(), halo, AxisRed)
        val nText = RadioHorizonMath.formatClimb(reqAbove)
        val nLayout = measureOutlined(measurer, nText, 9.5f)
        val ny = (tickY - nLayout.size.height - 2.dp.toPx()).coerceAtLeast(2.dp.toPx())
        drawOutlinedText(measurer, nText, left + 6.dp.toPx(), ny, 9.5f, "left", color = HreqGreen)
        reserved += rectFor(nLayout, left + 6.dp.toPx(), ny, "left")
    }
    // ДОП-19: тёмно-коричневые тики пройденных работающих вершин + чёрный тик прицела.
    for (peak in profile.significantPeaks) {
        val x = px(peak.distanceM)
        drawHaloLine(Offset(x, bottomY), Offset(x, bottomY + 4.dp.toPx()), 1.2.dp.toPx(), halo, TerrainBrown.copy(alpha = 0.75f))
    }
    drawHaloLine(Offset(rightX, bottomY), Offset(rightX, bottomY + 5.dp.toPx()), 1.4.dp.toPx(), halo, AxisBlack)

    // Цифра стартовой линии (высота старта над у.м.) — чёрная с обводкой.
    val startText = RadioHorizonMath.formatAltitude(startAlt)
    val startLayout = measureOutlined(measurer, startText, 10f)
    val startLabelY = if (startY - startLayout.size.height - 2.dp.toPx() >= top) {
        startY - startLayout.size.height - 2.dp.toPx()
    } else {
        startY + 2.dp.toPx()
    }
    drawOutlinedText(measurer, startText, left + 5.dp.toPx(), startLabelY, 10f, "left", color = StartOrange)
    reserved += rectFor(startLayout, left + 5.dp.toPx(), startLabelY, "left")

    // ДОП-6/10: единый блок у конца оси L — «M · румб N° · азимут A°».
    val endText = RadioHorizonMath.formatEndBlock(profile)
    var endFont = 9.5f
    var endLayout = measureOutlined(measurer, endText, endFont)
    while (endLayout.size.width > plotW - 8.dp.toPx() && endFont > 7.5f) {
        endFont -= 0.5f
        endLayout = measureOutlined(measurer, endText, endFont)
    }
    val endX = rightX - 4.dp.toPx()
    val endY = bottomY + 3.dp.toPx()
    reserved += rectFor(endLayout, endX, endY, "right")

    // ДОП-18 B5: удаления ВСЕХ работающих вершин над полосой L; текущее — чёрным, прошлые — приглушённо.
    if (showRequired) {
        val distancePeaks = if (closed) listOfNotNull(blockingPeak) else profile.significantPeaks
        for ((index, peak) in distancePeaks.withIndex()) {
            val s = samples.getOrNull(peak.sampleIndex) ?: continue
            val x = px(s.distanceM)
            val text = RadioHorizonMath.formatDistance(peak.distanceM)
            val layout = measureOutlined(measurer, text, 8f)
            val ly = placeAnchored(
                layout,
                x,
                bottomY,
                "center",
                aboveOnly = true,
            ) ?: continue
            reserved += rectFor(layout, x, ly, "center")
            val color = if (index == distancePeaks.lastIndex) AxisBlack else TerrainBrown.copy(alpha = 0.58f)
            drawOutlinedText(measurer, text, x, ly, 8f, "center", color = color)
        }
    }

    // ДОП-12: зелёные цифры требуемой высоты над кривой в местах пробивающих вершин.
    if (false) {
        for (peak in listOfNotNull(ceilingPeak)) {
            val s = samples.getOrNull(peak.sampleIndex) ?: continue
            val curvePoint = curve.getOrNull(peak.sampleIndex) ?: continue
            val x = px(s.distanceM)
            val curveY = py(curvePoint.absoluteAltM)
            // ДОП-18 D2a: у текущего потолка зелёная цифра равна N (концу кривой/связке).
            val text = RadioHorizonMath.formatClimb(reqAbove ?: curvePoint.aboveStartM)
            val layout = measureOutlined(measurer, text, 9.5f)
            val ly = placeAnchored(
                layout,
                x,
                curveY,
                "center",
            ) ?: continue
            reserved += rectFor(layout, x, ly, "center")
            drawOutlinedText(measurer, text, x, ly, 9.5f, "center", color = HreqGreen)
        }
    }

    // ДОП-12: связка «+N м → M км» — в конце кривой, у прицела (после зелёных цифр).
    if (showRequired && pairLayout != null && pairParts != null && pairHeightLayout != null) {
        val pairY = placeLabel(
            pairLayout,
            pairXLeft,
            curveEndY - pairLayout.size.height - 2.dp.toPx(),
            curveEndY + 2.dp.toPx(),
            "left",
        )
        drawOutlinedText(measurer, pairParts.first, pairXLeft, pairY, 10f, "left", color = HreqGreen)
        drawOutlinedText(
            measurer,
            pairParts.second,
            pairXLeft + pairHeightLayout.size.width,
            pairY,
            10f,
            "left",
            color = AxisBlack,
        )
        reserved += rectFor(pairLayout, pairXLeft, pairY, "left")
    }

    // Подписи высот вершин (коричневые) — только у текущего потолка; при наложении скрываются.
    for (peak in listOfNotNull(ceilingPeak)) {
        val s = samples.getOrNull(peak.sampleIndex) ?: continue
        val x = px(s.distanceM)
        val y = py(peak.altitudeM)
        drawCircle(TerrainBrown, radius = 2.2.dp.toPx(), center = Offset(x, y))
        val text = RadioHorizonMath.formatAltitude(peak.altitudeM)
        val layout = measureOutlined(measurer, text, 9.5f)
        val ly = placeAnchored(layout, x, y, "center") ?: continue
        reserved += rectFor(layout, x, ly, "center")
        drawOutlinedText(measurer, text, x, ly, 9.5f, "center", color = TerrainBrown)
    }

    // ДОП-10: у конца оси L — только обычная стрелка (выше) и подпись L; без засечки/лишнего глифа.
    drawOutlinedText(measurer, endText, endX, endY, endFont, "right")

    if (profile.hasMissing) {
        drawOutlinedText(
            measurer,
            "вне кэша DEM · доступно офлайн после загрузки по Wi-Fi",
            left + 4.dp.toPx(),
            bottomY - 14.dp.toPx(),
            8f,
            "left",
        )
    }
}

private fun DrawScope.drawHaloLine(
    start: Offset,
    end: Offset,
    width: Float,
    halo: Float,
    color: Color = AxisBlack,
) {
    drawLine(Color.White, start, end, width + halo * 2f, StrokeCap.Round)
    drawLine(color, start, end, width, StrokeCap.Round)
}

private fun measureOutlined(
    measurer: TextMeasurer,
    text: String,
    fontSize: Float,
    color: Color = Color.Black,
): TextLayoutResult =
    measurer.measure(text, TextStyle(color = color, fontSize = fontSize.sp, fontWeight = FontWeight.Bold))

private fun DrawScope.drawOutlinedText(
    measurer: TextMeasurer,
    text: String,
    x: Float,
    y: Float,
    fontSize: Float,
    anchor: String = "left",
    color: Color = Color.Black,
): TextLayoutResult {
    val style = TextStyle(color = color, fontSize = fontSize.sp, fontWeight = FontWeight.Bold)
    val layout = measurer.measure(text, style)
    val haloLayout = measurer.measure(text, style.copy(color = Color.White))
    val ox = when (anchor) {
        "center" -> x - layout.size.width / 2f
        "right" -> x - layout.size.width
        else -> x
    }
    val d = 1.2.dp.toPx()
    for (dx in -1..1) for (dy in -1..1) {
        if (dx == 0 && dy == 0) continue
        drawText(haloLayout, topLeft = Offset(ox + dx * d, y + dy * d))
    }
    drawText(layout, topLeft = Offset(ox, y))
    return layout
}
