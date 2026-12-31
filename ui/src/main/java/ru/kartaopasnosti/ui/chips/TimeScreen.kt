package ru.kartaopasnosti.ui.chips

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import ru.kartaopasnosti.ui.theme.DangerColors

/**
 * Чип «ВРЕМЯ»: две живые строки — Москва (UTC+3) и настраиваемый пояс.
 * На главном экране обе строки живут прямо в свёрнутом чипе; здесь — экран
 * настроек, где вторая строка помечена как «АСТРОНОМИЧЕСКОЕ».
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TimeScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { TimeZoneStore.load(context) }
    val selected = TimeZoneStore.current
    val opPrefs = remember { context.getSharedPreferences(OperationalTimeStore.PREFS, android.content.Context.MODE_PRIVATE) }
    var opState by remember { mutableStateOf(OperationalTimeStore.load(opPrefs, System.currentTimeMillis())) }
    var opNow by remember { mutableStateOf(System.currentTimeMillis()) }
    val initialOpLine = OperationalTimeStore.currentLine(opState, opNow)
    var opDate by remember { mutableStateOf(initialOpLine.substring(0, 10)) }
    var opTime by remember { mutableStateOf(initialOpLine.substring(11)) }
    var opError by remember { mutableStateOf<String?>(null) }
    var resetConfirm by remember { mutableStateOf(false) }

    fun saveOps(state: OperationalTimeState) {
        opState = state
        OperationalTimeStore.save(opPrefs, state)
        val line = OperationalTimeStore.currentLine(state, System.currentTimeMillis())
        opDate = line.substring(0, 10)
        opTime = line.substring(11)
        opError = null
    }
    fun applyOps() {
        val state = OperationalTimeStore.set(opDate.trim(), opTime.trim(), System.currentTimeMillis())
        if (state == null) opError = "Неверная дата или время. Формат: ГГГГ-ММ-ДД и ЧЧ:ММ:СС."
        else { saveOps(state); resetConfirm = false }
    }
    fun stepOps(part: String, delta: Long) {
        saveOps(OperationalTimeStore.step(opState, part, delta, System.currentTimeMillis()))
        resetConfirm = false
    }
    fun resetOps() {
        saveOps(OperationalTimeStore.reset(System.currentTimeMillis()))
        resetConfirm = false
    }

    fun applyZone(zone: TimeZoneOption) {
        TimeZoneStore.save(context, zone)
    }

    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    var pickerOpen by remember { mutableStateOf(false) }
    val compact = LocalConfiguration.current.screenHeightDp < 520

    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            opNow = System.currentTimeMillis()
            delay(1000)
        }
    }

    val msk = TimeChipCore.partsAt(now, TimeChipCore.moscow.offsetMinutes)
    val local = TimeChipCore.partsAt(now, selected.offsetMinutes)

    ChipScreenFrame(title = "ВРЕМЯ", onBack = onBack, modifier = modifier) {
        TimeLine(msk, TimeChipCore.moscow.label, compact)
        Spacer(Modifier.height(8.dp))
        Text(
            "АСТРОНОМИЧЕСКОЕ",
            color = DangerColors.Accent,
            fontSize = 11.5.sp,
            lineHeight = 15.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.8.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 2.dp),
        )
        TimeLine(local, selected.label, compact) { pickerOpen = !pickerOpen }
        Spacer(Modifier.height(10.dp))
        ChipSectionTitle("ОПЕРАТИВНОЕ ВРЕМЯ")
        ChipCard {
            Text(
                "ОПЕРАТИВНОЕ",
                color = DangerColors.Accent,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.7.sp,
            )
            Text(
                OperationalTimeStore.currentLine(opState, opNow),
                color = DangerColors.TextPrimary,
                fontFamily = FontFamily.Monospace,
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.padding(top = 2.dp),
            )
            Text(
                "Только внутри чипа. Не связано с реальным временем, TTS, событиями, лентами и логами.",
                color = DangerColors.TextMuted,
                fontSize = 10.5.sp,
                lineHeight = 14.sp,
                modifier = Modifier.padding(top = 2.dp, bottom = 7.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OpsField("ДАТА (ГГГГ-ММ-ДД)", opDate, Modifier.weight(1f)) { opDate = it }
                OpsField("ВРЕМЯ (ЧЧ:ММ:СС)", opTime, Modifier.weight(1f)) { opTime = it }
            }
            OpsButton("УСТАНОВИТЬ", Modifier.padding(top = 7.dp), onClick = { applyOps() })
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(top = 5.dp),
            ) {
                OpsButton("−1 день") { stepOps("day", -1) }
                OpsButton("+1 день") { stepOps("day", 1) }
                OpsButton("−1 час") { stepOps("hour", -1) }
                OpsButton("+1 час") { stepOps("hour", 1) }
                OpsButton("−1 мин") { stepOps("min", -1) }
                OpsButton("+1 мин") { stepOps("min", 1) }
                OpsButton("−1 сек") { stepOps("sec", -1) }
                OpsButton("+1 сек") { stepOps("sec", 1) }
            }
            OpsButton("СБРОСИТЬ В 00:00:00", Modifier.padding(top = 7.dp), reset = true) { resetConfirm = !resetConfirm }
            if (resetConfirm) {
                Column(
                    modifier = Modifier.padding(top = 7.dp).fillMaxWidth()
                        .clip(RoundedCornerShape(9.dp))
                        .background(DangerColors.PanelSoft)
                        .border(1.dp, DangerColors.Warning.copy(alpha = 0.8f), RoundedCornerShape(9.dp))
                        .padding(8.dp),
                ) {
                    Text(
                        "Сбросить оперативное время в 00:00:00 с текущей датой?",
                        color = DangerColors.TextPrimary, fontSize = 11.5.sp, lineHeight = 16.sp,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(7.dp), modifier = Modifier.padding(top = 6.dp)) {
                        OpsButton("СБРОСИТЬ", reset = true) { resetOps() }
                        OpsButton("ОТМЕНА") { resetConfirm = false }
                    }
                }
            }
            opError?.let {
                Text(it, color = DangerColors.Warning, fontSize = 11.sp, lineHeight = 15.sp, modifier = Modifier.padding(top = 6.dp))
            }
        }
        if (pickerOpen) {
            Spacer(Modifier.height(10.dp))
            ChipSectionTitle("ПОЯС")
            ChipCard {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    TimeChipCore.zones.forEach { zone ->
                        val active = selected.id == zone.id
                        Text(
                            "${zone.name} · ${TimeChipCore.formatOffset(zone.offsetMinutes)}",
                            color = if (active) DangerColors.Accent else DangerColors.TextPrimary,
                            fontSize = 11.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(role = Role.Button) { applyZone(zone) }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Сдвиг вручную",
                        color = DangerColors.TextSecondary,
                        fontSize = 11.sp,
                        modifier = Modifier.weight(1f),
                    )
                    val minus = (selected.offsetMinutes - 60).coerceIn(-720, 840)
                    val plus = (selected.offsetMinutes + 60).coerceIn(-720, 840)
                    Text(
                        "−",
                        color = DangerColors.Accent,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(role = Role.Button) {
                                applyZone(TimeZoneOption("manual", "Вручную", TimeChipCore.formatOffset(minus), minus))
                            }
                            .padding(horizontal = 9.dp, vertical = 2.dp),
                    )
                    Text(
                        TimeChipCore.formatOffset(selected.offsetMinutes),
                        color = DangerColors.TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 7.dp),
                    )
                    Text(
                        "+",
                        color = DangerColors.Accent,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(role = Role.Button) {
                                applyZone(TimeZoneOption("manual", "Вручную", TimeChipCore.formatOffset(plus), plus))
                            }
                            .padding(horizontal = 9.dp, vertical = 2.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun TimeLine(
    parts: TimeChipCore.Parts,
    label: String,
    compact: Boolean,
    onClick: (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(12.dp)
    val clickModifier = if (onClick != null) {
        Modifier.clickable(role = Role.Button, onClick = onClick)
    } else {
        Modifier
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(DangerColors.Panel.copy(alpha = 0.96f))
            .border(1.dp, DangerColors.Accent.copy(alpha = 0.45f), shape)
            .then(clickModifier)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        if (compact) {
            Text(parts.date, color = DangerColors.TextSecondary, fontSize = 11.sp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    parts.time,
                    color = DangerColors.TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = FontFamily.Monospace,
                )
                Spacer(Modifier.width(8.dp))
                Text(label, color = DangerColors.Accent, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    parts.date + " ",
                    color = DangerColors.TextSecondary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = FontFamily.Monospace,
                )
                Text(
                    parts.time,
                    color = DangerColors.TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = FontFamily.Monospace,
                )
                Spacer(Modifier.width(8.dp))
                Text(label, color = DangerColors.Accent, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
    }
}

@Composable
private fun OpsField(label: String, value: String, modifier: Modifier = Modifier, onChange: (String) -> Unit) {
    Column(modifier = modifier) {
        Text(label, color = DangerColors.TextSecondary, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            textStyle = TextStyle(color = DangerColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 3.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(DangerColors.Panel)
                .border(1.dp, DangerColors.Border, RoundedCornerShape(8.dp))
                .padding(horizontal = 8.dp, vertical = 7.dp),
        )
    }
}

@Composable
private fun OpsButton(text: String, modifier: Modifier = Modifier, reset: Boolean = false, onClick: () -> Unit) {
    val shape = RoundedCornerShape(9.dp)
    Text(
        text,
        color = if (reset) DangerColors.DangerBright else DangerColors.TextPrimary,
        fontSize = 11.sp,
        fontWeight = FontWeight.ExtraBold,
        modifier = modifier
            .clip(shape)
            .background(if (reset) DangerColors.PanelSoft else DangerColors.Panel)
            .border(1.dp, if (reset) DangerColors.DangerBright.copy(alpha = 0.7f) else DangerColors.Accent.copy(alpha = 0.5f), shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 6.dp),
    )
}
