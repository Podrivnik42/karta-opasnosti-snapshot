package ru.kartaopasnosti.ui.components

import ru.kartaopasnosti.data.model.DataSourceMode

/** Видимые названия режимов; внутренние значения enum и storage не меняются. */
fun sourceModeDisplayName(mode: DataSourceMode): String = when (mode) {
    DataSourceMode.DEMO -> "ДЕМО"
    DataSourceMode.REMOTE -> "ОНЛАЙН"
}
