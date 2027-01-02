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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
 * REV.3 + ДОП-5: РГ — лёгкая полупрозрачная подложка (5–10% серого чипов) поверх карты.
 * Только оси L/H, стартовая линия, коричневый рельеф, зелёный пунктир h_треб,
 * метка удаления и азимут (ДОП-6 — в строке удаления). Тексты — по цветовому протоколу
 * ДОП-7, с белой обводкой для читаемости.
 * Закрытие — тап чипа РГ.
 */
@Composable
fun RadioHorizonOverlay(
    gpsEnabled: Boolean,
    positioningPoint: LatLon?,
    manualStartPoint: LatLon?,
    profile: RadioHorizonResult?,
    startPointPickMode: Boolean,
    onPickByTap: () -> Unit,
    onOpenCoords: () -> Unit,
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
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // ДОП-3: панель +12–15% к прежним габаритам, позиция прежняя (нижний левый угол).
        val panelWidth = (maxWidth * 0.38f).coerceIn(214.dp, 440.dp)
        val panelHeight = (maxHeight * 0.34f).coerceIn(170.dp, 250.dp)
        val startPad = if (maxHeight < 800.dp) 60.dp else 10.dp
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
                    !gpsEnabled && startPointPickMode -> "Тапните по карте — точка старта"
                    !gpsEnabled && manualStartPoint == null -> "Установите точку старта"
                    gpsEnabled && positioningPoint == null -> "Ожидание GPS-фикса"
                    positioningPoint == null -> "Установите точку старта"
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
            if (!gpsEnabled) {
                // Управление точкой старта (п.7 REV.3); поверх лёгкой подложки, чёрный текст с обводкой.
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 2.dp, end = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "СТАРТ",
                        color = Color.Black,
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.Bold,
                        style = TextStyle(shadow = Shadow(Color.White, Offset.Zero, 5f)),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "ТАП",
                        color = Color.Black,
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.Bold,
                        style = TextStyle(shadow = Shadow(Color.White, Offset.Zero, 5f)),
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .clickable(onClick = onPickByTap)
                            .padding(horizontal = 4.dp, vertical = 3.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "КООРД",
                        color = Color.Black,
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.Bold,
                        style = TextStyle(shadow = Shadow(Color.White, Offset.Zero, 5f)),
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .clickable(onClick = onOpenCoords)
                            .padding(horizontal = 4.dp, vertical = 3.dp),
                    )
                }
            }
        }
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
    // ДОП-4: связка не показывается при неполных данных DEM; вместо неё честная строка.
    val pairText = if (!profile.hasMissing) RadioHorizonMath.formatRequiredPair(profile) else null
    val showRequired = reqAbs != null && reqAbove != null && pairText != null
    val pairParts = pairText?.let { RadioHorizonMath.formatRequiredPairParts(profile) }
    val pairHeightLayout = pairParts?.let { measureOutlined(measurer, it.first, 10f) }
    val reqY = reqAbs?.let { py(it) } ?: 0f
    val pairLayout = pairText?.let { measureOutlined(measurer, it, 10f) }
    val pairX = left + plotW * 0.30f
    val pairY = if (pairLayout != null) {
        if (reqY - pairLayout.size.height - 2.dp.toPx() >= top) {
            reqY - pairLayout.size.height - 2.dp.toPx()
        } else {
            (reqY + 2.dp.toPx()).coerceAtMost(bottomY - pairLayout.size.height)
        }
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

        // Стартовая линия — оранжевая, непунктирная, на высоте точки старта (константа).
        drawLine(StartOrange, Offset(left, startY), Offset(rightX, startY), 1.7.dp.toPx())

        // Пунктир h_треб — зелёный; позиция = старт + набор, цифра = фактическая высота от старта.
        if (showRequired) {
            drawLine(
                color = HreqGreen,
                start = Offset(left, reqY),
                end = Offset(rightX, reqY),
                strokeWidth = 1.6.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())),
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
    fun placePeakLabel(layout: TextLayoutResult, x: Float, yAbove: Float, yBelow: Float): Float {
        val step = layout.size.height + 2.dp.toPx()
        val minY = 2.dp.toPx()
        val maxY = (size.height - layout.size.height - 2.dp.toPx()).coerceAtLeast(minY)
        var y = yAbove
        var guard = 0
        while (guard < 12 && (y < minY || reserved.any { overlaps(rectFor(layout, x, y, "center"), it) })) {
            y -= step
            guard++
        }
        if (guard >= 12) {
            y = yBelow
            var g2 = 0
            while (g2 < 10 && (y > maxY || reserved.any { overlaps(rectFor(layout, x, y, "center"), it) })) {
                y += step
                g2++
            }
        }
        return y.coerceIn(minY, maxY)
    }

    // Подписи осей.
    val hLayout = drawOutlinedText(measurer, "H", 2.dp.toPx(), 1.dp.toPx(), 11f, "left", color = AxisRed)
    reserved += rectFor(hLayout, 2.dp.toPx(), 1.dp.toPx(), "left")
    val lLayout = drawOutlinedText(measurer, "L", rightX - 4.dp.toPx(), bottomY - 14.dp.toPx(), 11f, "right")
    reserved += rectFor(lLayout, rightX - 4.dp.toPx(), bottomY - 14.dp.toPx(), "right")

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

    // ДОП-4: «+N м → M км» — одна пара у пунктира.
    if (showRequired && pairLayout != null) {
        if (pairParts != null && pairHeightLayout != null) {
            drawOutlinedText(measurer, pairParts.first, pairX, pairY, 10f, "left", color = HreqGreen)
            drawOutlinedText(
                measurer,
                pairParts.second,
                pairX + pairHeightLayout.size.width,
                pairY,
                10f,
                "left",
                color = AxisBlack,
            )
        }
        reserved += rectFor(pairLayout, pairX, pairY, "left")
    }

    // ДОП-6: единый блок у конца оси L — «M · румб градусы» (дистанция → направление).
    val endText = "${RadioHorizonMath.formatDistance(profile.distanceM)} · ${profile.bearing.display}"
    val endLayout = measureOutlined(measurer, endText, 9.5f)
    val endX = rightX - 4.dp.toPx()
    val endY = bottomY + 3.dp.toPx()
    reserved += rectFor(endLayout, endX, endY, "right")

    // Подписи высот — ТОЛЬКО у вершин, пробивающих стартовую линию.
    for (peak in profile.startPeaks) {
        val s = samples.getOrNull(peak.sampleIndex) ?: continue
        val x = px(s.distanceM)
        val y = py(peak.altitudeM)
        drawCircle(TerrainBrown, radius = 2.2.dp.toPx(), center = Offset(x, y))
        val text = RadioHorizonMath.formatAltitude(peak.altitudeM)
        val layout = measureOutlined(measurer, text, 9.5f)
        val ly = placePeakLabel(layout, x, y - layout.size.height - 2.dp.toPx(), y + 2.dp.toPx())
        reserved += rectFor(layout, x, ly, "center")
        drawOutlinedText(measurer, text, x, ly, 9.5f, "center", color = TerrainBrown)
    }

    // Метка удаления у конца оси L: засечка со стрелкой вниз; строка = чип «УДАЛЕНИЕ» + направление.
    drawHaloLine(Offset(rightX, bottomY), Offset(rightX, bottomY + 7.dp.toPx()), 1.5.dp.toPx(), halo)
    drawHaloLine(Offset(rightX, bottomY + 7.dp.toPx()), Offset(rightX - 3.dp.toPx(), bottomY + 3.dp.toPx()), 1.5.dp.toPx(), halo)
    drawHaloLine(Offset(rightX, bottomY + 7.dp.toPx()), Offset(rightX + 3.dp.toPx(), bottomY + 3.dp.toPx()), 1.5.dp.toPx(), halo)
    drawOutlinedText(measurer, endText, endX, endY, 9.5f, "right")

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

/** Диалог ввода точки старта (п.7 REV.3): WGS-84 (6 знаков) и/или СК-42 (зона, X, Y). */
@Composable
fun StartPointCoordsDialog(
    onDismiss: () -> Unit,
    onPickByTap: () -> Unit,
    onApplyWgs: (LatLon) -> Unit,
    onApplySk42: (LatLon) -> Unit,
) {
    var latText by remember { mutableStateOf("") }
    var lonText by remember { mutableStateOf("") }
    var zoneText by remember { mutableStateOf("") }
    var xText by remember { mutableStateOf("") }
    var yText by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    fun number(raw: String): Double? =
        raw.trim().replace(" ", "").replace(",", ".").toDoubleOrNull()

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = AssistColors.Panel,
            border = androidx.compose.foundation.BorderStroke(1.dp, AssistColors.BorderBright.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
            ) {
                SectionLabel("ТОЧКА СТАРТА")
                Spacer(Modifier.height(6.dp))
                InfoCallout("GPS выключен. Установите точку старта тапом по карте или введите координаты WGS-84 / СК-42.", color = AssistColors.TextSecondary)
                Spacer(Modifier.height(8.dp))
                ActionButton(text = "УСТАНОВИТЬ ТАПОМ ПО КАРТЕ", onClick = onPickByTap, modifier = Modifier.fillMaxWidth(), selected = false)
                Spacer(Modifier.height(10.dp))
                SectionLabel("WGS-84 · 6 ЗНАКОВ")
                Spacer(Modifier.height(4.dp))
                CabinetField("Широта", latText, { latText = it }, "Диапазон -90…90, например 55.255478.")
                CabinetField("Долгота", lonText, { lonText = it }, "Диапазон -180…180, например 84.299774.")
                Spacer(Modifier.height(4.dp))
                ActionButton(
                    text = "ПРИМЕНИТЬ WGS-84",
                    onClick = {
                        val lat = number(latText)
                        val lon = number(lonText)
                        if (lat == null || lon == null || lat !in -90.0..90.0 || lon !in -180.0..180.0) {
                            error = "Проверьте широту и долготу WGS-84"
                        } else {
                            error = null
                            onApplyWgs(LatLon(lat, lon))
                            onDismiss()
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                SectionLabel("СК-42 · ЗОНА, X, Y")
                Spacer(Modifier.height(4.dp))
                CabinetField("Зона", zoneText, { zoneText = it }, "1…60, например 15.")
                CabinetField("X, м", xText, { xText = it }, "Например: 6 129 032.7 (север).")
                CabinetField("Y, м (с номером зоны)", yText, { yText = it }, "Например: 15 328 355.6 (восток).")
                Spacer(Modifier.height(4.dp))
                ActionButton(
                    text = "ПРИМЕНИТЬ СК-42",
                    onClick = {
                        val zone = zoneText.trim().toIntOrNull()
                        val x = number(xText)
                        val y = number(yText)
                        if (zone == null || zone !in 1..60 || x == null || y == null || !x.isFinite() || !y.isFinite()) {
                            error = "Проверьте зону, X и Y СК-42"
                        } else {
                            try {
                                val p = Sk42Converter.fromSk42(zone, x, y)
                                error = null
                                onApplySk42(p)
                                onDismiss()
                            } catch (t: Throwable) {
                                error = "СК-42: ${t.message ?: "не удалось пересчитать координаты"}"
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    selected = false,
                )
                error?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(text = it, color = AssistColors.Warning, fontSize = 10.sp, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Start)
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.End) {
                    ActionButton(text = "ОТМЕНА", onClick = onDismiss, selected = false)
                }
            }
        }
    }
}
