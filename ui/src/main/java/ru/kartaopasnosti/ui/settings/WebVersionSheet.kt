package ru.kartaopasnosti.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.kartaopasnosti.ui.theme.DangerColors

/** A5: единственная каноническая ссылка веб-версии. */
const val WEB_VERSION_URL = "https://podrivnik42.github.io/karta-opasnosti-snapshot/panel-v02.html"
const val WEB_VERSION_SUBJECT = "Карта опасности — веб-версия (ИНФОРМ БЮРО)"
const val WEB_VERSION_GREETING = "Здравствуйте!"
const val WEB_VERSION_INSTRUCTION_1 = "Открой ссылку в браузере на телефоне или ПК."
const val WEB_VERSION_INSTRUCTION_2 = "На ПК можно развернуть на весь экран клавишей F11."
const val WEB_VERSION_INSTRUCTION_3 = "Можно добавить на главный экран/на рабочий стол — значок всегда актуальный."
const val WEB_VERSION_SIGNATURE = "Отправлено из приложения Карта опасности"
const val WEB_VERSION_EXPLANATION = "Веб-версия — тот же терминал в браузере любого устройства. Всегда свежая. Откройте ссылку и при желании добавьте на главный экран."
const val WEB_VERSION_HONESTY = "Письмо отправляется вашим почтовым клиентом; приложение только готовит его"
const val WEB_VERSION_MAX_RECIPIENTS = 3

/** Канонический текст письма и шаринга. */
fun webVersionEmailBody(): String = listOf(
    WEB_VERSION_GREETING,
    WEB_VERSION_URL,
    WEB_VERSION_INSTRUCTION_1,
    WEB_VERSION_INSTRUCTION_2,
    WEB_VERSION_INSTRUCTION_3,
    WEB_VERSION_SIGNATURE,
).joinToString("\n\n")

/** Адрес необязателен: основной сценарий — mailto без получателя. */
private fun mailEncode(value: String): String = java.net.URLEncoder.encode(value, "UTF-8").replace("+", "%20")

fun webVersionMailtoString(address: String? = null): String {
    val recipient = address?.trim()?.takeIf { it.isNotEmpty() }?.let(::mailEncode) ?: ""
    return "mailto:$recipient?subject=${mailEncode(WEB_VERSION_SUBJECT)}&body=${mailEncode(webVersionEmailBody())}"
}

fun buildWebVersionMailto(address: String? = null): Uri = Uri.parse(webVersionMailtoString(address))

fun webVersionMailIntent(address: String? = null): Intent =
    Intent(Intent.ACTION_SENDTO, buildWebVersionMailto(address))

fun webVersionShareIntent(): Intent {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, WEB_VERSION_SUBJECT)
        putExtra(Intent.EXTRA_TEXT, webVersionEmailBody())
    }
    return Intent.createChooser(send, "Поделиться веб-версией")
}

fun clipboardWebVersionText(): String = WEB_VERSION_URL

fun copyWebVersionToClipboard(context: Context, toast: (String) -> Unit = { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }) {
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    manager.setPrimaryClip(ClipData.newPlainText("Карта опасности — веб-версия", clipboardWebVersionText()))
    toast("Ссылка скопирована")
}

/** Чистая логика памяти: новые первыми, без дублей, не более трёх. */
fun rememberRecipient(history: List<String>, raw: String): List<String> {
    val address = raw.trim()
    if (address.isEmpty() || !address.contains('@')) return history.take(WEB_VERSION_MAX_RECIPIENTS)
    return (listOf(address) + history.filterNot { it.equals(address, ignoreCase = true) })
        .distinctBy { it.lowercase() }.take(WEB_VERSION_MAX_RECIPIENTS)
}

fun forgetRecipient(history: List<String>, raw: String): List<String> =
    history.filterNot { it.equals(raw.trim(), ignoreCase = true) }

private const val WEB_PREFS = "karta_web_version_prefs"
private const val WEB_RECIPIENTS_KEY = "recent_recipients"

private fun loadRecipients(context: Context): List<String> =
    context.getSharedPreferences(WEB_PREFS, Context.MODE_PRIVATE)
        .getString(WEB_RECIPIENTS_KEY, "")?.split('\n')?.map { it.trim() }?.filter { it.isNotEmpty() && it.contains('@') }?.take(3) ?: emptyList()

private fun saveRecipients(context: Context, values: List<String>) {
    context.getSharedPreferences(WEB_PREFS, Context.MODE_PRIVATE).edit()
        .putString(WEB_RECIPIENTS_KEY, values.take(3).joinToString("\n")).apply()
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun WebVersionBottomSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var recipients by remember { mutableStateOf(loadRecipients(context)) }
    var address by remember { mutableStateOf(recipients.firstOrNull() ?: "") }
    fun rememberCurrent() {
        val next = rememberRecipient(recipients, address)
        if (next != recipients) { recipients = next; saveRecipients(context, next) }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = DangerColors.Panel, contentColor = DangerColors.TextPrimary, tonalElevation = 0.dp,
        scrimColor = Color.Black.copy(alpha = 0.66f)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Получить веб-версию", color = DangerColors.TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text(WEB_VERSION_EXPLANATION, color = DangerColors.TextSecondary, fontSize = 13.sp, lineHeight = 19.sp)
            Text(WEB_VERSION_URL, color = DangerColors.Accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            OutlinedTextField(value = address, onValueChange = { address = it }, modifier = Modifier.fillMaxWidth(),
                label = { Text("Адрес получателя (необязательно)") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
            if (recipients.isNotEmpty()) {
                Text("Недавние получатели · долгий тап — забыть", color = DangerColors.TextSecondary, fontSize = 11.sp)
                recipients.forEach { saved ->
                    Text(saved, color = DangerColors.TextPrimary, fontSize = 13.sp,
                        modifier = Modifier.fillMaxWidth().background(DangerColors.PanelElevated, RoundedCornerShape(10.dp))
                            .combinedClickable(onClick = { address = saved }, onLongClick = {
                                recipients = forgetRecipient(recipients, saved); saveRecipients(context, recipients)
                                if (address == saved) address = ""
                                Toast.makeText(context, "Адрес забыт", Toast.LENGTH_SHORT).show()
                            }).padding(horizontal = 12.dp, vertical = 10.dp))
                }
            }
            Button(onClick = {
                rememberCurrent()
                try { context.startActivity(webVersionMailIntent(address)) }
                catch (_: Exception) { Toast.makeText(context, "Почтовый клиент не найден", Toast.LENGTH_SHORT).show() }
            }, modifier = Modifier.fillMaxWidth().height(50.dp), colors = ButtonDefaults.buttonColors(containerColor = DangerColors.Accent, contentColor = DangerColors.Night)) {
                Text("Через почту", fontWeight = FontWeight.Bold)
            }
            Button(onClick = { rememberCurrent(); runCatching { context.startActivity(webVersionShareIntent()) } }, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("Поделиться") }
            Button(onClick = { copyWebVersionToClipboard(context) }, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("Скопировать ссылку") }
            Text(WEB_VERSION_HONESTY, color = DangerColors.TextMuted, fontSize = 11.sp, lineHeight = 16.sp)
            Spacer(Modifier.height(2.dp))
        }
    }
}
