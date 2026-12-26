package ru.kartaopasnosti.ui.updates

import android.content.Context

/** Персистентные настройки уведомлений о релизах (SharedPreferences приложения). */
interface ReleaseNotificationStore {
    var notificationsEnabled: Boolean
    var proposedForCode: Int?
}

class ReleaseNotificationPreferences(context: Context) : ReleaseNotificationStore {
    private val prefs = context.applicationContext.getSharedPreferences("release_notifications", Context.MODE_PRIVATE)

    override var notificationsEnabled: Boolean
        get() = prefs.getBoolean(KEY_ENABLED, true)
        set(value) { prefs.edit().putBoolean(KEY_ENABLED, value).apply() }

    override var proposedForCode: Int?
        get() = if (prefs.contains(KEY_PROPOSED)) prefs.getInt(KEY_PROPOSED, 0).takeIf { it > 0 } else null
        set(value) {
            val edit = prefs.edit()
            if (value == null) edit.remove(KEY_PROPOSED) else edit.putInt(KEY_PROPOSED, value)
            edit.apply()
        }

    private companion object {
        const val KEY_ENABLED = "enabled"
        const val KEY_PROPOSED = "proposed_for_code"
    }
}

/** Чистое решающее правило показа уведомления о новой версии. */
class ReleaseNotificationPolicy(
    private val store: ReleaseNotificationStore,
    private val currentCode: Int,
) {
    fun shouldCheck(): Boolean = store.notificationsEnabled

    fun shouldNotify(release: UpdateRelease): Boolean {
        if (!store.notificationsEnabled) return false
        val code = release.code ?: return false
        if (code <= currentCode) return false
        if (store.proposedForCode == code) return false
        return true
    }

    fun onShown(code: Int) {
        store.proposedForCode = code
    }
}

/** Первая непустая строка notes, сокращённая до ~120 символов. */
fun releaseNotificationText(notes: String, maxChars: Int = 120): String =
    notes.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty().take(maxChars)
