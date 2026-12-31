package ru.kartaopasnosti.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.dp
import ru.kartaopasnosti.data.model.DangerType
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

data class FeedMotionSpec(
    val periodMillis: Int,
    val phase: Float,
    val amplitudeFraction: Float,
    val waves: Float,
    val rocket: Boolean,
)

private fun mix(id: Long, salt: Long): Long {
    var x = id xor (salt * -0x61c8864680b583ebL)
    x = (x xor (x ushr 30)) * -0x40a7b892e31b1a47L
    x = (x xor (x ushr 27)) * -0x6b2fb644ecceee15L
    return x xor (x ushr 31)
}

private fun unit(value: Long): Float = ((value ushr 11) and 0xFFFFF).toFloat() / 0xFFFFF.toFloat()

/** Период, фаза и геометрия траектории детерминированы только id события и типом. */
fun feedMotionSpec(eventId: Long, type: DangerType): FeedMotionSpec {
    val rocket = type == DangerType.MISSILE
    val h1 = mix(eventId, if (rocket) 11 else 7)
    val h2 = mix(eventId, if (rocket) 19 else 13)
    val period = if (rocket) (2_500 + (abs(h1) % 1_001L).toInt())
    else (3_000 + (abs(h1) % 3_001L).toInt())
    return FeedMotionSpec(
        periodMillis = period,
        phase = unit(h2),
        amplitudeFraction = if (rocket) 1f / 6f else 1f / 3f,
        waves = if (rocket) 0.55f else 1.0f + unit(h1 ushr 17) * 0.5f,
        rocket = rocket,
    )
}

fun feedHorizontalProgress(elapsedMillis: Long, spec: FeedMotionSpec): Float {
    val fraction = (elapsedMillis % spec.periodMillis).toFloat() / spec.periodMillis
    return (fraction + spec.phase) % 1f
}

fun feedVerticalOffset(progress: Float, height: Float, spec: FeedMotionSpec): Float =
    height * spec.amplitudeFraction * sin(2f * PI.toFloat() * spec.waves * progress)

fun feedSlopeDegrees(progress: Float, height: Float, width: Float, spec: FeedMotionSpec): Float {
    val dx = width
    val dy = height * spec.amplitudeFraction * 2f * PI.toFloat() * spec.waves *
        cos(2f * PI.toFloat() * spec.waves * progress)
    return (kotlin.math.atan2(dy, dx) * 180f / PI.toFloat())
}

/**
 * Высота раскрытого тела: сумма фактических высот не более трёх первых строк.
 * 0.10.44: до измерения используется ограниченный fallback (216 dp), а не весь экран;
 * одна/две строки дают свою сумму, а не maxHeight. Это устраняет fullscreen в портрете
 * и «нулевое тело» в ландшафте, сохраняя вертикальную прокрутку внутри предела.
 */
fun feedLashHeightPx(
    rowHeights: List<Int>,
    maxHeightPx: Int,
    fallbackHeightPx: Int = 216,
    expectedRows: Int = 3,
): Int {
    val cap = maxHeightPx.coerceAtLeast(0)
    val measured = rowHeights.filter { it > 0 }.take(3)
    val needed = expectedRows.coerceIn(0, 3)
    // Пока не измерены все ожидаемые (до трёх) строки, держим ограниченный стартовый
    // viewport: иначе сужение до высоты первой строки не даст LazyColumn измерить вторую/третью.
    val desired = if (needed > 0 && measured.size >= needed) measured.sum() else fallbackHeightPx.coerceAtLeast(0)
    return minOf(desired, cap)
}

/** Задача 3 v0.10.44: тап-переключатель реснички; чистая функция для матрицы 2 режима × 2 ориентации. */
fun feedTapTogglesExpanded(currentlyExpanded: Boolean): Boolean = !currentlyExpanded

/** Единый потолок панели для обоих устройств и обеих ориентаций; не равен высоте экрана. */
fun feedPanelMaxHeightDp(widthDp: Float, heightDp: Float): Float {
    val landscape = widthDp > heightDp
    return if (landscape) heightDp * 0.65f else minOf(heightDp * 0.58f, 420f)
}

/** Вне вьюпорта анимация не получает времени: позиция детерминированно возобновляется по id. */
fun feedFrameMillis(visible: Boolean, elapsedBeforePause: Long, deltaMillis: Long): Long =
    if (visible) elapsedBeforePause + deltaMillis else elapsedBeforePause

fun feedTrailFraction(spec: FeedMotionSpec): Float = if (spec.rocket) 1f / 3f else 1f / 2f

data class FeedTrailPoint(val progress: Float, val alpha: Float)

/**
 * Точки следа от хвоста к голове. При p<0 новый проход не тянет хвост предыдущего.
 * alpha растёт от 0 у хвоста до ~0.72 у объекта.
 */
fun feedTrailPoints(progress: Float, spec: FeedMotionSpec, segments: Int = 36): List<FeedTrailPoint> {
    if (segments <= 0 || progress <= 0f) return emptyList()
    val tail = feedTrailFraction(spec)
    return (0..segments).mapNotNull { i ->
        val fromTail = i.toFloat() / segments
        val p = progress - tail * (1f - fromTail)
        if (p < 0f) null else FeedTrailPoint(p, 0.72f * fromTail)
    }
}

/**
 * Смещение шторки вниз. В закрытом состоянии всегда ровно актуальная высота тела;
 * если раскрыто меньше высоты заголовка, считаем закрытой. Отрицательный/старый
 * offset при уменьшении высоты строк не оставляет хвост над заголовком.
 */
fun feedPanelOffset(
    rawOffset: Float,
    bodyHeightPx: Int,
    headerHeightPx: Int,
    collapsed: Boolean,
    bottomInsetPx: Int = 0,
): Float {
    val body = bodyHeightPx.coerceAtLeast(0).toFloat()
    if (body <= 0f) return 0f
    // navigationBarsPadding находится ПОСЛЕ тела в Column и не входит в onSizeChanged(Box).
    // При сдвиге только на body нижние bottomInsetPx тела остаются видны над краем экрана.
    val full = body + bottomInsetPx.coerceAtLeast(0)
    if (collapsed) return full
    if (!rawOffset.isFinite()) return 0f
    val clamped = rawOffset.coerceIn(0f, full)
    val revealed = body - clamped
    return if (revealed < headerHeightPx.coerceAtLeast(0)) full else clamped
}

/** Активная строка: Composable существует только пока элемент видим LazyColumn. */
@Composable
fun EventMotionBand(eventId: Long, type: DangerType, color: Color, modifier: Modifier = Modifier) {
    val spec = androidx.compose.runtime.remember(eventId, type) { feedMotionSpec(eventId, type) }
    val transition = rememberInfiniteTransition(label = "Лента событий")
    val elapsed by transition.animateFloat(
        initialValue = 0f,
        targetValue = spec.periodMillis.toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(spec.periodMillis, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "Полёт id=$eventId",
    )
    Canvas(modifier.then(Modifier.clipToBounds())) {
        val progress = feedHorizontalProgress(elapsed.toLong(), spec)
        val x = progress * size.width
        val y = size.height / 2f + feedVerticalOffset(progress, size.height, spec)
        val angle = feedSlopeDegrees(progress, size.height, size.width, spec)
        val s = 28.dp.toPx() / 28f
        val trail = feedTrailPoints(progress, spec)
        if (trail.size >= 2) {
            // Пунктир: каждый второй короткий сегмент; голова ярче, хвост гаснет.
            for (i in 0 until trail.lastIndex) {
                if (i % 2 == 0) {
                    val a = trail[i]
                    val b = trail[i + 1]
                    drawLine(
                        color = Color.White.copy(alpha = (a.alpha + b.alpha) / 2f),
                        start = Offset(a.progress * size.width, size.height / 2f + feedVerticalOffset(a.progress, size.height, spec)),
                        end = Offset(b.progress * size.width, size.height / 2f + feedVerticalOffset(b.progress, size.height, spec)),
                        strokeWidth = 1.8.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
            }
        }
        rotate(angle, pivot = Offset(x, y)) {
            if (spec.rocket) {
                val p = Path().apply {
                    moveTo(x + 14 * s, y); lineTo(x + 2 * s, y - 4 * s)
                    lineTo(x - 10 * s, y - 4 * s); lineTo(x - 14 * s, y - 8 * s)
                    lineTo(x - 11 * s, y); lineTo(x - 14 * s, y + 8 * s)
                    lineTo(x - 10 * s, y + 4 * s); lineTo(x + 2 * s, y + 4 * s); close()
                }
                drawPath(p, color.copy(alpha = 0.86f))
            } else {
                val p = Path().apply {
                    moveTo(x + 14 * s, y); lineTo(x - 3 * s, y - 3 * s)
                    lineTo(x - 12 * s, y - 13 * s); lineTo(x - 8 * s, y - 2 * s)
                    lineTo(x - 14 * s, y); lineTo(x - 8 * s, y + 2 * s)
                    lineTo(x - 12 * s, y + 13 * s); lineTo(x - 3 * s, y + 3 * s); close()
                }
                drawPath(p, color.copy(alpha = 0.86f))
            }
        }
    }
}
