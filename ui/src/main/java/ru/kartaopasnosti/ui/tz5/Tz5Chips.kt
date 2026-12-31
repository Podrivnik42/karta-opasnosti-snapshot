package ru.kartaopasnosti.ui.tz5

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import ru.kartaopasnosti.ui.chips.TimeChipCore
import ru.kartaopasnosti.ui.chips.TimeZoneStore
import ru.kartaopasnosti.ui.theme.DangerColors

/**
 * Два независимых входа ТЗ-5. В обычном (планшетном) профиле стоят сразу
 * справа от брендированного чипа; в компактном профиле переносятся туда же
 * по смыслу, но с уменьшенной шириной, чтобы не перекрывать правые часы/шестерёнку.
 */
@Composable
@OptIn(ExperimentalLayoutApi::class)
fun Tz5HomeChips(
    threatsTitle: String,
    strikesTitle: String,
    compact: Boolean,
    onThreatsClick: () -> Unit,
    onStrikesClick: () -> Unit,
    modifier: Modifier = Modifier,
    weatherTitle: String = "МЕТЕОДАННЫЕ",
    rhbTitle: String = "РХБ ОБСТАНОВКА",
    onWeatherClick: () -> Unit = {},
    onRhbClick: () -> Unit = {},
    timeTitle: String = "ВРЕМЯ",
    onTimeClick: () -> Unit = {},
    showWeather: Boolean = true,
    showRhb: Boolean = true,
    showTime: Boolean = true,
    timeActive: Boolean = true,
) {
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Tz5HomeChip(threatsTitle, compact, onThreatsClick)
        Tz5HomeChip(strikesTitle, compact, onStrikesClick)
        if (showWeather) Tz5HomeChip(weatherTitle, compact, onWeatherClick)
        if (showRhb) Tz5HomeChip(rhbTitle, compact, onRhbClick)
        if (showTime) Tz5TimeHomeChip(timeTitle, compact, timeActive, onTimeClick)
    }
}

/**
 * W6/W7: телефонная горизонталь. Все чипы одной ширины, равной ширине
 * верхней строки «ОНЛАЙН» + шестерёнка (её измеряет DangerScreen). Заголовки
 * строго в одну строку: если не влезает — подбирается шрифт, без переносов,
 * обрезки и разрыва слов. Колонка прокручивается внутри себя и не заходит
 * на нижнюю ленту (maxHeight передаётся из фактического feedTopPx).
 */
@Composable
fun Tz5HomeChipsColumn(
    threatsTitle: String,
    strikesTitle: String,
    compact: Boolean,
    onThreatsClick: () -> Unit,
    onStrikesClick: () -> Unit,
    columnWidth: Dp,
    maxHeight: Dp,
    modifier: Modifier = Modifier,
    weatherTitle: String = "МЕТЕОДАННЫЕ",
    rhbTitle: String = "РХБ ОБСТАНОВКА",
    onWeatherClick: () -> Unit = {},
    onRhbClick: () -> Unit = {},
    timeTitle: String = "ВРЕМЯ",
    onTimeClick: () -> Unit = {},
    showWeather: Boolean = true,
    showRhb: Boolean = true,
    showTime: Boolean = true,
    timeActive: Boolean = true,
) {
    Column(
        modifier = modifier
            .width(columnWidth)
            .heightIn(max = maxHeight)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Tz5HomeChip(threatsTitle, compact, onThreatsClick, columnWidth = columnWidth, singleLine = true)
        Tz5HomeChip(strikesTitle, compact, onStrikesClick, columnWidth = columnWidth, singleLine = true)
        if (showWeather) Tz5HomeChip(weatherTitle, compact, onWeatherClick, columnWidth = columnWidth, singleLine = true)
        if (showRhb) Tz5HomeChip(rhbTitle, compact, onRhbClick, columnWidth = columnWidth, singleLine = true)
        if (showTime) Tz5TimeHomeChip(timeTitle, compact, timeActive, onTimeClick, columnWidth = columnWidth, phoneCascade = true)
    }
}

/** W7-1/W7-4: подобрать размер шрифта под одну строку без обрезки и разрыва. */
@Composable
private fun fittedTextSize(text: String, maxWidth: Dp, baseSp: Float, minSp: Float): TextUnit {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    return remember(text, maxWidth, baseSp, minSp, density) {
        val maxPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f).toInt()
        var size = baseSp
        while (size > minSp) {
            val result = measurer.measure(
                text = AnnotatedString(text),
                style = TextStyle(fontSize = size.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.25.sp),
                maxLines = 1,
                softWrap = false,
                constraints = Constraints(maxWidth = maxPx),
            )
            if (!result.hasVisualOverflow && result.size.width <= maxPx) break
            size -= 0.25f
        }
        size.coerceAtLeast(minSp).sp
    }
}

@Composable
private fun Tz5HomeChip(
    title: String,
    compact: Boolean,
    onClick: () -> Unit,
    columnWidth: Dp? = null,
    singleLine: Boolean = false,
) {
    val shape = RoundedCornerShape(14.dp)
    val boxWidth = columnWidth ?: if (compact) 84.dp else 116.dp
    val boxHeight = if (singleLine) 34.dp else 52.dp
    val padH = if (singleLine) 4.dp else if (compact) 5.dp else 8.dp
    val fontSize = if (singleLine) {
        fittedTextSize(title, boxWidth - padH - padH, baseSp = 10f, minSp = 5.8f)
    } else if (compact) 8.sp else 9.5.sp
    Box(
        modifier = Modifier
            .width(boxWidth)
            .height(boxHeight)
            .clip(shape)
            .background(DangerColors.Panel.copy(alpha = 0.88f))
            .border(1.dp, DangerColors.Accent.copy(alpha = 0.58f), shape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = title }
            .padding(horizontal = padH),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = title,
            color = DangerColors.TextPrimary,
            fontSize = fontSize,
            lineHeight = if (singleLine) (fontSize.value * 1.08f).sp else if (compact) 9.5.sp else 11.5.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.25.sp,
            textAlign = TextAlign.Center,
            maxLines = if (singleLine) 1 else 2,
            softWrap = !singleLine,
        )
    }
}

/**
 * Свёрнутый чип «ВРЕМЯ»: шире соседей и содержит обе строки как на экране настроек.
 * Тик 1 Гц живёт только при видимом главном экране и активном STARTED-lifecycle;
 * обновляется лишь состояние этого чипа, остальные чипы не перерисовываются.
 */
@Composable
private fun Tz5TimeHomeChip(
    title: String,
    compact: Boolean,
    active: Boolean,
    onClick: () -> Unit,
    columnWidth: Dp? = null,
    phoneCascade: Boolean = false,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var now by remember { mutableStateOf(System.currentTimeMillis()) }

    LaunchedEffect(Unit) { TimeZoneStore.load(context) }
    val zone = TimeZoneStore.current

    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now = System.currentTimeMillis()
                delay(1000)
            }
        }
    }

    val shape = RoundedCornerShape(14.dp)
    val boxWidth = columnWidth ?: if (compact) 148.dp else 184.dp
    val boxHeight = if (phoneCascade) 34.dp else 52.dp
    val padH = if (phoneCascade) 2.dp else if (compact) 5.dp else 8.dp
    // Внутри тик и partsAt всегда идут с секундами; сокращается только показ.
    val mskText = if (phoneCascade) {
        TimeChipCore.phoneLineAt(now, TimeChipCore.moscow.offsetMinutes)
    } else {
        TimeChipCore.lineAt(now, TimeChipCore.moscow.offsetMinutes, TimeChipCore.moscow.label)
    }
    val localText = if (phoneCascade) {
        TimeChipCore.phoneLineAt(now, zone.offsetMinutes)
    } else {
        TimeChipCore.lineAt(now, zone.offsetMinutes, zone.label)
    }
    val fittedFont = if (phoneCascade) {
        val longest = if (mskText.length >= localText.length) mskText else localText
        fittedTextSize(longest, boxWidth - padH - padH, baseSp = 10f, minSp = 6f)
    } else if (compact) 9.6.sp else 12.sp
    Box(
        modifier = Modifier
            .width(boxWidth)
            .height(boxHeight)
            .clip(shape)
            .background(DangerColors.Panel.copy(alpha = 0.88f))
            .border(1.dp, DangerColors.Accent.copy(alpha = 0.58f), shape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = title }
            .padding(horizontal = padH),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = mskText,
                color = DangerColors.TextPrimary,
                fontSize = fittedFont,
                lineHeight = if (phoneCascade) (fittedFont.value * 1.12f).sp else if (compact) 11.5.sp else 14.5.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
            )
            Text(
                text = localText,
                color = DangerColors.TextPrimary,
                fontSize = fittedFont,
                lineHeight = if (phoneCascade) (fittedFont.value * 1.12f).sp else if (compact) 11.5.sp else 14.5.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}
