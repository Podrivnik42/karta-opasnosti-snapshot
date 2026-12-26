package ru.kartaopasnosti.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import ru.kartaopasnosti.data.model.DangerLevel
import ru.kartaopasnosti.data.model.DangerType

/** Визуальный стиль плашки: градиент зависит от типа и уровня, accent используется в ленте. */
data class DangerVisualStyle(
    val gradientStart: Color,
    val gradientEnd: Color,
    val accent: Color,
)

/**
 * Каноническая палитра для восьми комбинаций типа и уровня.
 * Предупредительный уровень — янтарно-золотистые оттенки, угроза атаки — красные и малиновые;
 * внутри уровня тип различается оттенком, иконкой и текстом.
 */
fun dangerVisualStyle(type: DangerType, level: DangerLevel): DangerVisualStyle = when (type) {
    DangerType.DRONE -> if (level == DangerLevel.WARNING) {
        DangerVisualStyle(Color(0xFFB57A0A), Color(0xFF6E4303), Color(0xFFFFD166))
    } else {
        DangerVisualStyle(Color(0xFFD95A12), Color(0xFF8F2B08), Color(0xFFFFB36B))
    }

    DangerType.MISSILE -> if (level == DangerLevel.WARNING) {
        DangerVisualStyle(Color(0xFFC45A34), Color(0xFF842816), Color(0xFFFFB199))
    } else {
        DangerVisualStyle(Color(0xFFCF1D42), Color(0xFF7D0C24), Color(0xFFFF8FA3))
    }

    DangerType.AIR -> if (level == DangerLevel.WARNING) {
        DangerVisualStyle(Color(0xFFB8860B), Color(0xFF725203), Color(0xFFFFE066))
    } else {
        DangerVisualStyle(Color(0xFFD92432), Color(0xFF8B0D1B), Color(0xFFFF9AA2))
    }

    DangerType.AVIATION -> if (level == DangerLevel.WARNING) {
        DangerVisualStyle(Color(0xFFB37420), Color(0xFF70410F), Color(0xFFFFD08A))
    } else {
        DangerVisualStyle(Color(0xFFB82B5D), Color(0xFF6F1237), Color(0xFFFF9CC2))
    }
}

/**
 * Векторные иконки типов рисуются на Canvas, поэтому не требуют внешних ресурсов:
 * квадрокоптер, ракета, сигнальный колокол и самолёт.
 */
@Composable
fun DangerTypeIcon(
    type: DangerType,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier) {
        val unit = size.minDimension / 24f
        fun point(x: Float, y: Float) = Offset(x * unit, y * unit)
        val roundStroke = Stroke(
            width = 1.8f * unit,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        )

        when (type) {
            DangerType.DRONE -> {
                val rotorStroke = Stroke(width = 1.6f * unit)
                listOf(
                    Offset(4.4f, 4.4f),
                    Offset(19.6f, 4.4f),
                    Offset(4.4f, 19.6f),
                    Offset(19.6f, 19.6f),
                ).forEach { center ->
                    drawCircle(
                        color = tint,
                        radius = 2.5f * unit,
                        center = point(center.x, center.y),
                        style = rotorStroke,
                    )
                }
                val armWidth = 1.7f * unit
                drawLine(tint, point(6.1f, 6.1f), point(10.1f, 10.1f), armWidth, StrokeCap.Round)
                drawLine(tint, point(17.9f, 6.1f), point(13.9f, 10.1f), armWidth, StrokeCap.Round)
                drawLine(tint, point(6.1f, 17.9f), point(10.1f, 13.9f), armWidth, StrokeCap.Round)
                drawLine(tint, point(17.9f, 17.9f), point(13.9f, 13.9f), armWidth, StrokeCap.Round)
                drawLine(tint, point(9.5f, 12f), point(14.5f, 12f), 3.6f * unit, StrokeCap.Round)
                drawCircle(tint, radius = 1.4f * unit, center = point(12f, 14.1f))
            }

            DangerType.MISSILE -> {
                val body = Path().apply {
                    moveTo(12f * unit, 2.1f * unit)
                    cubicTo(14.5f * unit, 4.7f * unit, 15.5f * unit, 8.1f * unit, 15.5f * unit, 12.4f * unit)
                    lineTo(15.5f * unit, 16f * unit)
                    lineTo(8.5f * unit, 16f * unit)
                    lineTo(8.5f * unit, 12.4f * unit)
                    cubicTo(8.5f * unit, 8.1f * unit, 9.5f * unit, 4.7f * unit, 12f * unit, 2.1f * unit)
                    close()
                }
                drawPath(body, tint, style = roundStroke)
                val leftFin = Path().apply {
                    moveTo(8.5f * unit, 13.2f * unit)
                    lineTo(4.8f * unit, 17.8f * unit)
                    lineTo(8.5f * unit, 16.4f * unit)
                    close()
                }
                val rightFin = Path().apply {
                    moveTo(15.5f * unit, 13.2f * unit)
                    lineTo(19.2f * unit, 17.8f * unit)
                    lineTo(15.5f * unit, 16.4f * unit)
                    close()
                }
                drawPath(leftFin, tint)
                drawPath(rightFin, tint)
                drawCircle(
                    color = tint,
                    radius = 1.5f * unit,
                    center = point(12f, 9.3f),
                    style = Stroke(width = 1.4f * unit),
                )
                val flameWidth = 1.5f * unit
                drawLine(tint, point(10.2f, 19f), point(10.2f, 21.9f), flameWidth, StrokeCap.Round)
                drawLine(tint, point(13.8f, 19f), point(13.8f, 21.9f), flameWidth, StrokeCap.Round)
                drawLine(tint, point(12f, 18.7f), point(12f, 23f), flameWidth, StrokeCap.Round)
            }

            DangerType.AIR -> {
                val bell = Path().apply {
                    moveTo(5.8f * unit, 17.6f * unit)
                    cubicTo(7.8f * unit, 16f * unit, 8.3f * unit, 13.9f * unit, 8.3f * unit, 11.1f * unit)
                    cubicTo(8.3f * unit, 7.7f * unit, 9.7f * unit, 5.8f * unit, 12f * unit, 5.8f * unit)
                    cubicTo(14.3f * unit, 5.8f * unit, 15.7f * unit, 7.7f * unit, 15.7f * unit, 11.1f * unit)
                    cubicTo(15.7f * unit, 13.9f * unit, 16.2f * unit, 16f * unit, 18.2f * unit, 17.6f * unit)
                    close()
                }
                drawPath(bell, tint, style = roundStroke)
                drawLine(tint, point(12f, 3.1f), point(12f, 5.8f), 1.8f * unit, StrokeCap.Round)
                drawCircle(tint, radius = 1.65f * unit, center = point(12f, 20.1f))
                val waveLeft = Path().apply {
                    moveTo(4.9f * unit, 10.3f * unit)
                    quadraticBezierTo(3.5f * unit, 12f * unit, 4.9f * unit, 13.7f * unit)
                }
                val waveRight = Path().apply {
                    moveTo(19.1f * unit, 10.3f * unit)
                    quadraticBezierTo(20.5f * unit, 12f * unit, 19.1f * unit, 13.7f * unit)
                }
                val waveStroke = Stroke(width = 1.5f * unit, cap = StrokeCap.Round)
                drawPath(waveLeft, tint, style = waveStroke)
                drawPath(waveRight, tint, style = waveStroke)
            }

            DangerType.AVIATION -> {
                val airplane = Path().apply {
                    moveTo(12f * unit, 1.9f * unit)
                    cubicTo(13.2f * unit, 1.9f * unit, 13.7f * unit, 4.3f * unit, 13.7f * unit, 6.4f * unit)
                    lineTo(13.7f * unit, 9.3f * unit)
                    lineTo(21.2f * unit, 14.1f * unit)
                    lineTo(21.2f * unit, 16.2f * unit)
                    lineTo(13.7f * unit, 13.8f * unit)
                    lineTo(13.7f * unit, 18.2f * unit)
                    lineTo(16.3f * unit, 20.1f * unit)
                    lineTo(16.3f * unit, 21.7f * unit)
                    lineTo(12f * unit, 20.3f * unit)
                    lineTo(7.7f * unit, 21.7f * unit)
                    lineTo(7.7f * unit, 20.1f * unit)
                    lineTo(10.3f * unit, 18.2f * unit)
                    lineTo(10.3f * unit, 13.8f * unit)
                    lineTo(2.8f * unit, 16.2f * unit)
                    lineTo(2.8f * unit, 14.1f * unit)
                    lineTo(10.3f * unit, 9.3f * unit)
                    lineTo(10.3f * unit, 6.4f * unit)
                    cubicTo(10.3f * unit, 4.3f * unit, 10.8f * unit, 1.9f * unit, 12f * unit, 1.9f * unit)
                    close()
                }
                drawPath(airplane, tint)
            }
        }
    }
}
