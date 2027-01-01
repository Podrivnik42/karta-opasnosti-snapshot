package ru.assistpilot.app.settings

/**
 * Контакт разработчика (TZ-AP-ACC-0246, А.1): только почтовый intent,
 * без встроенной формы. Адрес не логируется целиком — только маска.
 */
object ContactDeveloper {
    const val EMAIL = "karta.opasnosti@yandex.ru"
    const val ACTION_SENDTO = "android.intent.action.SENDTO"

    data class EmailIntentSpec(
        val action: String,
        val mailtoUri: String,
        val subject: String,
    )

    fun subject(versionName: String): String = "Ассистент пилота v$versionName"

    fun mailtoUri(email: String = EMAIL): String = "mailto:$email"

    fun intentSpec(versionName: String): EmailIntentSpec =
        EmailIntentSpec(action = ACTION_SENDTO, mailtoUri = mailtoUri(), subject = subject(versionName))

    /** Маска для логов: локальная часть скрывается, домен сохраняется. */
    fun maskEmail(email: String = EMAIL): String {
        val at = email.indexOf('@')
        if (at <= 0 || at == email.lastIndex) return "***"
        val local = email.substring(0, at)
        val domain = email.substring(at + 1)
        return "${local.first()}***@$domain"
    }
}
