package ru.kartaopasnosti.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings

/**
 * Открывает системные настройки оптимизации батареи для приложения.
 * Сначала пробует точечный запрос ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
 * затем общий список ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS.
 */
fun openBatteryOptimizationSettings(context: Context) {
    val appContext = context.applicationContext
    val direct = Intent(
        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
        Uri.parse("package:${appContext.packageName}"),
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val list = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val openedDirect = runCatching {
        appContext.startActivity(direct)
        true
    }.getOrDefault(false)
    if (!openedDirect) {
        runCatching { appContext.startActivity(list) }
    }
}
