package ru.kartaopasnosti.ui.components

import android.content.Context

/** Состояние ленты событий: по умолчанию свёрнута; выбор пользователя сохраняется. */
interface FeedPanelStateStore {
    var expanded: Boolean
}

class FeedPanelPreferences(context: Context) : FeedPanelStateStore {
    private val prefs = context.applicationContext.getSharedPreferences("feed_panel", Context.MODE_PRIVATE)
    override var expanded: Boolean
        get() = prefs.getBoolean("expanded", false)
        set(value) { prefs.edit().putBoolean("expanded", value).apply() }
}
