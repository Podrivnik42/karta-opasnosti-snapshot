package ru.assistpilot.app.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.assistpilot.app.cabinet.InputMasks
import ru.assistpilot.app.cabinet.MaskField
import ru.assistpilot.app.cabinet.Readiness
import ru.assistpilot.app.ui.theme.AssistColors
import java.io.File

@Composable
fun CabinetTopBar(
    title: String,
    onBack: () -> Unit,
    backLabel: String = "‹ НАЗАД",
    action: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onBack)
                .padding(horizontal = 6.dp, vertical = 6.dp),
        ) {
            Text(text = backLabel, color = AssistColors.Accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(10.dp))
        SectionLabel(title, Modifier.weight(1f))
        action?.invoke()
    }
}

fun formatByMask(mask: MaskField, raw: String): String = when (mask) {
    MaskField.SNILS -> InputMasks.formatSnils(raw)
    MaskField.PASSPORT_SERIES -> InputMasks.formatPassportSeries(raw)
    MaskField.PASSPORT_NUMBER -> InputMasks.formatPassportNumber(raw)
    MaskField.OGRN -> InputMasks.formatOgrn(raw)
    MaskField.OGRNIP -> InputMasks.formatOgrnip(raw)
    MaskField.INN -> InputMasks.formatInn(raw)
    MaskField.DATE -> InputMasks.formatDate(raw)
    else -> raw
}

@Composable
fun CabinetField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    hint: String = "",
    placeholder: String = "—",
    mask: MaskField? = null,
    singleLine: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val softHint = mask?.let { InputMasks.softHint(it, value) }
    Column(modifier.fillMaxWidth()) {
        Text(text = label, color = AssistColors.TextPrimary, fontSize = 12.5.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold)
        if (hint.isNotBlank()) {
            Text(text = hint, color = AssistColors.TextMuted, fontSize = 10.sp, lineHeight = 13.sp)
        }
        Spacer(Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(AssistColors.PanelElevated.copy(alpha = 0.62f))
                .border(1.dp, AssistColors.Border, RoundedCornerShape(12.dp))
                .padding(horizontal = 11.dp, vertical = 9.dp),
        ) {
            if (value.isEmpty()) {
                Text(text = placeholder, color = AssistColors.TextMuted, fontSize = 13.sp)
            }
            BasicTextField(
                value = value,
                onValueChange = { raw -> onChange(if (mask != null) formatByMask(mask, raw) else raw) },
                singleLine = singleLine,
                maxLines = if (singleLine) 1 else 4,
                textStyle = TextStyle(color = AssistColors.TextPrimary, fontSize = 13.sp, lineHeight = 18.sp),
                cursorBrush = SolidColor(AssistColors.Accent),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (softHint != null) {
            Text(
                text = softHint,
                color = AssistColors.Warning,
                fontSize = 10.sp,
                lineHeight = 13.sp,
                modifier = Modifier.padding(top = 3.dp),
            )
        }
        Spacer(Modifier.height(7.dp))
    }
}

@Composable
fun CabinetSegmented(
    options: List<Pair<String, String>>, // value to label
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for ((value, label) in options) {
            val isSelected = value == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (isSelected) AssistColors.Accent.copy(alpha = 0.14f) else AssistColors.PanelElevated.copy(alpha = 0.45f))
                    .border(1.dp, if (isSelected) AssistColors.Accent.copy(alpha = 0.8f) else AssistColors.Border, RoundedCornerShape(12.dp))
                    .clickable { onSelect(value) }
                    .padding(horizontal = 6.dp, vertical = 9.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    color = if (isSelected) AssistColors.TextPrimary else AssistColors.TextSecondary,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                )
            }
        }
    }
}

@Composable
fun CabinetReadinessView(readiness: Readiness, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth()) {
        if (readiness.ready) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(AssistColors.Safe.copy(alpha = 0.14f))
                    .border(1.dp, AssistColors.Safe.copy(alpha = 0.6f), RoundedCornerShape(50))
                    .padding(horizontal = 9.dp, vertical = 4.dp),
            ) {
                Text(text = "ГОТОВА К КАЛЬКУЛЯЦИИ", color = AssistColors.Safe, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.4.sp)
            }
        } else {
            Text(
                text = "Не хватает: ${readiness.missing.joinToString(", ")}",
                color = AssistColors.Warning,
                fontSize = 10.5.sp,
                lineHeight = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
fun CabinetPhoto(path: String, modifier: Modifier = Modifier) {
    val bmp = remember(path) { if (path.isBlank()) null else BitmapFactory.decodeFile(path) }
    if (bmp != null) {
        Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = "Фото БВС",
            modifier = modifier
                .size(120.dp)
                .clip(RoundedCornerShape(12.dp))
                .border(1.dp, AssistColors.Border, RoundedCornerShape(12.dp)),
        )
    } else {
        Box(
            modifier = modifier
                .size(120.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(AssistColors.PanelElevated.copy(alpha = 0.5f))
                .border(1.dp, AssistColors.Border, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(text = "нет фото", color = AssistColors.TextMuted, fontSize = 10.sp)
        }
    }
}

@Composable
fun CabinetMessage(text: String?, modifier: Modifier = Modifier) {
    if (!text.isNullOrBlank()) {
        InfoCallout(text, modifier = modifier)
    }
}
