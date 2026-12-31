package ru.kartaopasnosti.ui.chips

import android.content.Context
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import ru.kartaopasnosti.ui.theme.DangerColors

/**
 * Чип «ВРЕМЯ»: две живые строки — Москва (UTC+3) и настраиваемый пояс.
 * Тик только при раскрытом экране; свёрнутый чип показывает только название.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TimeScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val prefs = remember {
        context.getSharedPreferences("karta_time_chip", Context.MODE_PRIVATE)
    }

    fun loadZone(): TimeZoneOption {
        val id = prefs.getString("zone_id", null)
        val offset = prefs.getInt("offset_minutes", TimeChipCore.defaultZone.offsetMinutes)
        val label = prefs.getString("zone_label", null)
        if (id == "manual") {
            return TimeZoneOption("manual", "Вручную", label ?: TimeChipCore.formatOffset(offset), offset)
        }
        return TimeChipCore.zones.firstOrNull { it.id == id } ?: TimeChipCore.defaultZone
    }

    var selected by remember { mutableStateOf(loadZone()) }

    fun applyZone(zone: TimeZoneOption) {
        prefs.edit()
            .putString("zone_id", zone.id)
            .putString("zone_label", zone.label)
            .putInt("offset_minutes", zone.offsetMinutes)
            .apply()
        selected = zone
    }

    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    var pickerOpen by remember { mutableStateOf(false) }
    val compact = LocalConfiguration.current.screenHeightDp < 520

    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }

    val msk = TimeChipCore.partsAt(now, TimeChipCore.moscow.offsetMinutes)
    val local = TimeChipCore.partsAt(now, selected.offsetMinutes)

    ChipScreenFrame(title = "ВРЕМЯ", onBack = onBack, modifier = modifier) {
        TimeLine(msk, TimeChipCore.moscow.label, compact)
        Spacer(Modifier.height(8.dp))
        TimeLine(local, selected.label, compact) { pickerOpen = !pickerOpen }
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
