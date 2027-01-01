package ru.assistpilot.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import ru.assistpilot.app.R
import ru.assistpilot.app.data.AppRepository
import ru.assistpilot.app.security.PinPolicy
import ru.assistpilot.app.security.PinState
import ru.assistpilot.app.ui.theme.AssistColors

@Composable
fun StatusBadge(text: String, color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.55f), RoundedCornerShape(50))
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Text(text = text, color = color, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp)
    }
}

private enum class PinDialogMode { NONE, CREATE, CHANGE, REMOVE }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SecuritySheet(
    repo: AppRepository,
    pinState: PinState,
    onDismiss: () -> Unit,
    onPinStateChanged: (PinState) -> Unit,
    onLockNow: () -> Unit,
    onMessage: (String) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var mode by remember { mutableStateOf(PinDialogMode.NONE) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = AssistColors.Panel,
        contentColor = AssistColors.TextPrimary,
        tonalElevation = 0.dp,
        scrimColor = Color.Black.copy(alpha = 0.66f),
        dragHandle = { SheetDragHandle() },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionLabel("БЕЗОПАСНОСТЬ", Modifier.weight(1f))
                Text(
                    text = "ЗАКРЫТЬ",
                    color = AssistColors.TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                )
            }
            Spacer(Modifier.height(10.dp))
            SettingsCard(modifier = Modifier.fillMaxWidth()) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "ПИН-КОД НА ПРИЛОЖЕНИЕ",
                            color = AssistColors.TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.3.sp,
                            modifier = Modifier.weight(1f),
                        )
                        StatusBadge(
                            text = if (pinState.enabled) "ВКЛЮЧЁН" else "ОТКЛЮЧЁН",
                            color = if (pinState.enabled) AssistColors.Safe else AssistColors.TextMuted,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Пин-код запрашивается при запуске приложения. ПО УМОЛЧАНИЮ ОТКЛЮЧЁН. " +
                            "Хранится только на устройстве (PBKDF2-хэш с солью, приватные настройки).",
                        color = AssistColors.TextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            if (!pinState.enabled) {
                ActionButton(
                    text = "СОЗДАТЬ ПИН-КОД",
                    onClick = { mode = PinDialogMode.CREATE },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                ActionButton(
                    text = "СМЕНИТЬ ПИН-КОД",
                    onClick = { mode = PinDialogMode.CHANGE },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                ActionButton(
                    text = "СНЯТЬ ПИН-КОД",
                    onClick = { mode = PinDialogMode.REMOVE },
                    modifier = Modifier.fillMaxWidth(),
                    danger = true,
                )
                Spacer(Modifier.height(8.dp))
                ActionButton(
                    text = "ЗАБЛОКИРОВАТЬ СЕЙЧАС",
                    onClick = { onDismiss(); onLockNow() },
                    modifier = Modifier.fillMaxWidth(),
                    selected = false,
                )
            }
            Spacer(Modifier.height(10.dp))
            InfoCallout(
                "Защита включается только владельцем. Пока пин-код не создан, экран блокировки не показывается.",
                color = AssistColors.TextMuted,
            )
        }
    }
    if (mode != PinDialogMode.NONE) {
        PinDialog(
            mode = mode,
            repo = repo,
            onDismiss = { mode = PinDialogMode.NONE },
            onDone = { newState ->
                onPinStateChanged(newState)
                mode = PinDialogMode.NONE
            },
            onMessage = onMessage,
        )
    }
}

@Composable
private fun PinField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        Text(text = label, color = AssistColors.TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
        Spacer(Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(AssistColors.PanelElevated)
                .border(1.dp, AssistColors.Border, RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            if (value.isEmpty()) {
                Text(text = "••••", color = AssistColors.TextMuted, fontSize = 16.sp, letterSpacing = 4.sp)
            }
            BasicTextField(
                value = value,
                onValueChange = { s -> onChange(s.filter { it.isDigit() }.take(PinPolicy.MAX_LENGTH)) },
                singleLine = true,
                textStyle = TextStyle(color = AssistColors.TextPrimary, fontSize = 16.sp, letterSpacing = 6.sp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
                visualTransformation = PasswordVisualTransformation(),
                cursorBrush = SolidColor(AssistColors.Accent),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun PinDialog(
    mode: PinDialogMode,
    repo: AppRepository,
    onDismiss: () -> Unit,
    onDone: (PinState) -> Unit,
    onMessage: (String) -> Unit,
) {
    var oldPin by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val title = when (mode) {
        PinDialogMode.CREATE -> "СОЗДАТЬ ПИН-КОД"
        PinDialogMode.CHANGE -> "СМЕНИТЬ ПИН-КОД"
        else -> "СНЯТЬ ПИН-КОД"
    }
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = AssistColors.Panel,
            border = BorderStroke(1.dp, AssistColors.BorderBright.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp)) {
                SectionLabel(title)
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Пин-код: 4–6 цифр. Хранится только на устройстве.",
                    color = AssistColors.TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                )
                Spacer(Modifier.height(12.dp))
                if (mode != PinDialogMode.CREATE) {
                    PinField(label = "ТЕКУЩИЙ ПИН-КОД", value = oldPin, onChange = { oldPin = it })
                    Spacer(Modifier.height(10.dp))
                }
                if (mode != PinDialogMode.REMOVE) {
                    PinField(label = "НОВЫЙ ПИН-КОД", value = newPin, onChange = { newPin = it })
                    Spacer(Modifier.height(10.dp))
                    PinField(label = "ПОВТОРИТЕ НОВЫЙ ПИН-КОД", value = confirmPin, onChange = { confirmPin = it })
                    Spacer(Modifier.height(10.dp))
                }
                if (error != null) {
                    Text(text = error ?: "", color = AssistColors.DangerSoft, fontSize = 12.sp, lineHeight = 16.sp)
                    Spacer(Modifier.height(8.dp))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionButton(
                        text = "ОТМЕНА",
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                        selected = false,
                    )
                    ActionButton(
                        text = when (mode) {
                            PinDialogMode.CREATE -> "СОЗДАТЬ"
                            PinDialogMode.CHANGE -> "СМЕНИТЬ"
                            else -> "СНЯТЬ"
                        },
                        onClick = {
                            var newError: String? = null
                            when (mode) {
                                PinDialogMode.CREATE -> {
                                    if (!PinPolicy.isValid(newPin)) newError = "Пин-код должен состоять из 4–6 цифр"
                                    else if (newPin != confirmPin) newError = "Пин-коды не совпадают"
                                    else {
                                        repo.pinManager.setPin(newPin)
                                        onMessage("Пин-код создан и включён")
                                    }
                                }
                                PinDialogMode.CHANGE -> {
                                    if (!repo.pinManager.verify(oldPin)) newError = "Неверный текущий пин-код"
                                    else if (!PinPolicy.isValid(newPin)) newError = "Новый пин-код должен состоять из 4–6 цифр"
                                    else if (newPin != confirmPin) newError = "Новые пин-коды не совпадают"
                                    else {
                                        repo.pinManager.setPin(newPin)
                                        onMessage("Пин-код изменён")
                                    }
                                }
                                PinDialogMode.REMOVE -> {
                                    if (!repo.pinManager.verify(oldPin)) newError = "Неверный пин-код"
                                    else {
                                        repo.pinManager.clear()
                                        onMessage("Пин-код снят")
                                    }
                                }
                                else -> {}
                            }
                            if (newError != null) {
                                error = newError
                            } else {
                                onDone(repo.pinManager.state())
                            }
                        },
                        modifier = Modifier.weight(1f),
                        danger = mode == PinDialogMode.REMOVE,
                    )
                }
            }
        }
    }
}

/** Экран блокировки приложения пин-кодом (показывается только если пин-код включён владельцем). */
@Composable
fun PinLockScreen(repo: AppRepository, onUnlocked: () -> Unit) {
    var entered by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AssistColors.Night)
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Image(
                painter = painterResource(R.drawable.brand_logo),
                contentDescription = "Знак Ассистента пилота",
                modifier = Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(18.dp)),
            )
            Spacer(Modifier.height(14.dp))
            Text(text = "АССИСТЕНТ ПИЛОТА", color = AssistColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.2.sp)
            Spacer(Modifier.height(4.dp))
            Text(text = "ВВЕДИТЕ ПИН-КОД", color = AssistColors.Accent, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (i in 0 until 6) {
                    val color = if (i < entered.length) AssistColors.Accent else if (i < 4) AssistColors.PanelSoft else AssistColors.Panel.copy(alpha = 0.6f)
                    Box(
                        Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(color)
                            .border(1.dp, AssistColors.BorderBright, CircleShape),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = error ?: if (entered.isEmpty()) "Пин-код установлен в Настройках → Безопасность" else " ",
                color = if (error != null) AssistColors.DangerSoft else AssistColors.TextMuted,
                fontSize = 11.sp,
                lineHeight = 15.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(16.dp))
            val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "", "0", "⌫")
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                for (row in keys.chunked(3)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        for (k in row) {
                            if (k.isEmpty()) {
                                Spacer(Modifier.size(60.dp))
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(60.dp)
                                        .clip(CircleShape)
                                        .background(AssistColors.Panel.copy(alpha = 0.9f))
                                        .border(1.dp, AssistColors.Border, CircleShape)
                                        .clickable {
                                            if (k == "⌫") {
                                                entered = entered.dropLast(1)
                                                error = null
                                            } else {
                                                val next = (entered + k).take(PinPolicy.MAX_LENGTH)
                                                entered = next
                                                error = null
                                                if (next.length >= PinPolicy.MIN_LENGTH && repo.pinManager.verify(next)) {
                                                    onUnlocked()
                                                } else if (next.length == PinPolicy.MAX_LENGTH) {
                                                    error = "Неверный пин-код"
                                                    entered = ""
                                                }
                                            }
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = k,
                                        color = AssistColors.TextPrimary,
                                        fontSize = if (k == "⌫") 16.sp else 20.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
