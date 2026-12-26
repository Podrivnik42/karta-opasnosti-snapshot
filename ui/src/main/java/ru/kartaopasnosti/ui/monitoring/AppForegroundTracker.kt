package ru.kartaopasnosti.ui.monitoring

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Признак того, что Activity приложения находится на переднем плане.
 * Обновляется в MainActivity.onStart/onStop; используется единым движком мониторинга,
 * чтобы не запускать два параллельных опроса, когда работает Foreground Service.
 */
object AppForegroundTracker {
    private val _foreground = MutableStateFlow(false)
    val foreground: StateFlow<Boolean> = _foreground.asStateFlow()

    fun setForeground(value: Boolean) {
        _foreground.value = value
    }
}
