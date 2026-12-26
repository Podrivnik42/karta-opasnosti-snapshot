package ru.kartaopasnosti.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.launch
import ru.kartaopasnosti.ui.LocalAppVersionCode
import ru.kartaopasnosti.ui.LocalAppVersionLabel
import ru.kartaopasnosti.ui.theme.DangerColors
import ru.kartaopasnosti.ui.updates.UpdateManager
import ru.kartaopasnosti.ui.updates.ReleaseNotificationChecker
import ru.kartaopasnosti.ui.updates.ReleaseNotificationPreferences
import ru.kartaopasnosti.ui.updates.ReleaseNotificationScheduler
import ru.kartaopasnosti.ui.updates.UpdateState
import ru.kartaopasnosti.ui.updates.updateStatusText

@Composable
fun UpdatesPanel(modifier: Modifier = Modifier) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val versionLabel = LocalAppVersionLabel.current
    val versionCode = LocalAppVersionCode.current
    val manager = remember(context, versionCode) { UpdateManager(context, versionCode, versionLabel.substringAfter("Версия ").substringBefore(" (")) }
    val state by manager.state.collectAsState()
    val notificationPrefs = remember(context) { ReleaseNotificationPreferences(context) }
    var notificationsEnabled by remember { mutableStateOf(notificationPrefs.notificationsEnabled) }
    val scope = rememberCoroutineScope()
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, manager) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) manager.onResume() }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer); manager.close() }
    }
    Column(
        modifier = modifier.fillMaxWidth().background(DangerColors.PanelElevated, RoundedCornerShape(16.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Обновления", color = DangerColors.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Text(versionLabel, color = DangerColors.TextSecondary, fontSize = 12.sp)
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text("Сообщать об обновлениях", color = DangerColors.TextPrimary, fontSize = 14.sp, modifier = Modifier.weight(1f))
            Switch(
                checked = notificationsEnabled,
                onCheckedChange = { enabled ->
                    notificationsEnabled = enabled
                    notificationPrefs.notificationsEnabled = enabled
                    if (ReleaseNotificationScheduler.scheduleIfEnabled(context)) {
                        scope.launch { ReleaseNotificationChecker.checkAndNotify(context, versionCode) }
                    }
                },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = DangerColors.Night,
                    checkedTrackColor = DangerColors.Accent,
                    uncheckedThumbColor = DangerColors.TextSecondary,
                    uncheckedTrackColor = DangerColors.PanelElevated,
                ),
            )
        }
        Text(
            updateStatusText(state, versionLabel),
            color = when (state) {
                is UpdateState.Error -> DangerColors.Warning
                else -> DangerColors.TextPrimary
            },
            fontSize = 14.sp,
            lineHeight = 20.sp,
        )
        when (state) {
            is UpdateState.Available -> Button(
                onClick = manager::downloadAndInstall,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = DangerColors.Danger, contentColor = Color.White),
            ) { Text("Скачать и установить") }
            is UpdateState.Downloading -> OutlinedButton(onClick = manager::cancelDownload, modifier = Modifier.fillMaxWidth()) {
                Text("Отменить скачивание")
            }
            is UpdateState.PermissionRequired -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = manager::allowInstall) { Text("Разрешить установку") }
                OutlinedButton(onClick = manager::cancelInstallation) { Text("Отменить") }
            }
            else -> if (state !is UpdateState.Verifying && state !is UpdateState.Installing) {
                Button(onClick = manager::checkForUpdates, enabled = state !is UpdateState.Checking) {
                    Text("Проверить обновления")
                }
            }
        }
    }
}
