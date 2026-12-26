package ru.kartaopasnosti.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import java.io.File
import ru.kartaopasnosti.ui.logging.FileEventLog

const val FEEDBACK_EMAIL = "karta.opasnosti@yandex.ru"
const val FEEDBACK_SUBJECT = "ИНФОРМ БЮРО: обратная связь"

/** Готовый черновик письма с логом: только получатель, тема и вложение. */
data class FeedbackLogDraft(
    val recipient: String,
    val subject: String,
    val attachmentUri: String,
)

fun feedbackLogSubject(versionName: String, versionCode: Long): String =
    "Лог ИНФОРМ БЮРО v$versionName (code $versionCode)"

fun feedbackLogDraft(versionName: String, versionCode: Long, attachmentUri: String): FeedbackLogDraft =
    FeedbackLogDraft(
        recipient = FEEDBACK_EMAIL,
        subject = feedbackLogSubject(versionName, versionCode),
        attachmentUri = attachmentUri,
    )

/** ACTION_SEND с выбранным почтовым клиентом; текст пользователь пишет сам. */
fun feedbackLogIntent(draft: FeedbackLogDraft): Intent = Intent(Intent.ACTION_SEND).apply {
    type = "text/plain"
    putExtra(Intent.EXTRA_EMAIL, arrayOf(draft.recipient))
    putExtra(Intent.EXTRA_SUBJECT, draft.subject)
    val attachment = Uri.parse(draft.attachmentUri)
    putExtra(Intent.EXTRA_STREAM, attachment)
    clipData = ClipData.newRawUri("Лог ИНФОРМ БЮРО", attachment)
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
}

fun logAttachmentFile(context: Context): File =
    File(File(context.filesDir, "logs"), FileEventLog.FILE_NAME)

fun logFileProviderAuthority(packageName: String): String = "$packageName.fileprovider"

fun appVersion(context: Context): Pair<String, Long> {
    val info = context.packageManager.getPackageInfo(context.packageName, 0)
    val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        info.longVersionCode
    } else {
        @Suppress("DEPRECATION")
        info.versionCode.toLong()
    }
    return (info.versionName ?: "?") to code
}

fun feedbackLogDraftForFile(context: Context): FeedbackLogDraft? {
    val file = logAttachmentFile(context)
    if (!file.isFile || file.length() <= 0L) return null
    val authority = logFileProviderAuthority(context.packageName)
    val uri = runCatching { FileProvider.getUriForFile(context, authority, file) }.getOrNull() ?: return null
    val (versionName, versionCode) = appVersion(context)
    return feedbackLogDraft(versionName, versionCode, uri.toString())
}

fun openFeedbackLogEmail(context: Context): Boolean = runCatching {
    val draft = feedbackLogDraftForFile(context) ?: return false
    context.startActivity(feedbackLogIntent(draft))
    true
}.getOrDefault(false)

/** Явный email-only Intent: ACTION_SENDTO с mailto и темой по умолчанию. */
fun feedbackEmailIntent(): Intent = Intent(Intent.ACTION_SENDTO).apply {
    data = Uri.parse("mailto:$FEEDBACK_EMAIL")
    putExtra(Intent.EXTRA_EMAIL, arrayOf(FEEDBACK_EMAIL))
    putExtra(Intent.EXTRA_SUBJECT, FEEDBACK_SUBJECT)
}

/** Возвращает false, если почтового клиента нет или система запретила переход; без исключений наружу. */
fun openFeedbackEmail(context: Context): Boolean = runCatching {
    context.startActivity(feedbackEmailIntent())
    true
}.getOrDefault(false)

/** Копирует адрес в системный буфер обмена для запасной плашки. */
fun copyFeedbackEmail(context: Context): Boolean {
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return false
    return runCatching {
        clipboard.setPrimaryClip(ClipData.newPlainText("Email разработчика", FEEDBACK_EMAIL))
        true
    }.getOrDefault(false)
}
