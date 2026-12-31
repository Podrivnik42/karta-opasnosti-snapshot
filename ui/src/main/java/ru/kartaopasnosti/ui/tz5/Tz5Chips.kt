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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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

@Composable
private fun Tz5HomeChip(title: String, compact: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = Modifier
            .width(if (compact) 84.dp else 116.dp)
            .height(52.dp)
            .clip(shape)
            .background(DangerColors.Panel.copy(alpha = 0.88f))
            .border(1.dp, DangerColors.Accent.copy(alpha = 0.58f), shape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = title }
            .padding(horizontal = if (compact) 5.dp else 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = title,
            color = DangerColors.TextPrimary,
            fontSize = if (compact) 8.sp else 9.5.sp,
            lineHeight = if (compact) 9.5.sp else 11.5.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.25.sp,
            textAlign = TextAlign.Center,
            maxLines = 2,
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
    Box(
        modifier = Modifier
            .width(if (compact) 148.dp else 184.dp)
            .height(52.dp)
            .clip(shape)
            .background(DangerColors.Panel.copy(alpha = 0.88f))
            .border(1.dp, DangerColors.Accent.copy(alpha = 0.58f), shape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = title }
            .padding(horizontal = if (compact) 5.dp else 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = TimeChipCore.lineAt(now, TimeChipCore.moscow.offsetMinutes, TimeChipCore.moscow.label),
                color = DangerColors.TextPrimary,
                fontSize = if (compact) 9.6.sp else 12.sp,
                lineHeight = if (compact) 11.5.sp else 14.5.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
            )
            Text(
                text = TimeChipCore.lineAt(now, zone.offsetMinutes, zone.label),
                color = DangerColors.TextPrimary,
                fontSize = if (compact) 9.6.sp else 12.sp,
                lineHeight = if (compact) 11.5.sp else 14.5.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}
