package ru.kartaopasnosti.ui

import androidx.compose.runtime.staticCompositionLocalOf

/** Подпись версии приложения; значение формирует app-модуль строго из BuildConfig. */
val LocalAppVersionLabel = staticCompositionLocalOf { "" }
val LocalAppVersionCode = staticCompositionLocalOf { 0 }
/** Ненулевой токен — открыть настройки сразу на вкладке «Обновления». */
val LocalOpenUpdatesRequest = staticCompositionLocalOf { 0 }

fun appVersionLabel(versionName: String, versionCode: Int): String =
    "Версия $versionName (сборка $versionCode)"
