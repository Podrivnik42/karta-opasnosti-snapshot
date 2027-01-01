package ru.assistpilot.app.logging

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Выгрузка логов (TZ-AP-ACC-0246, А.2): только локальные файлы files/logs,
 * без сети и аналитики. При суммарном объёме более 1 МБ — zip-архив;
 * иначе один файл как есть или склеенный текстовый лог.
 */
object LogExport {
    const val MAX_PLAIN_BYTES = 1_000_000L

    data class Payload(
        val fileName: String,
        val mimeType: String,
        val bytes: ByteArray,
        val zipped: Boolean,
        val sourceNames: List<String>,
    )

    fun fromContext(context: Context, nowMillis: Long = System.currentTimeMillis()): Payload? =
        fromDirectory(File(context.applicationContext.filesDir, "logs"), nowMillis)

    fun fromDirectory(dir: File, nowMillis: Long = System.currentTimeMillis()): Payload? {
        val files = dir.listFiles()?.filter { it.isFile }?.sortedBy { it.name } ?: emptyList()
        if (files.isEmpty()) return null
        val total = files.sumOf { it.length() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(nowMillis))
        if (total > MAX_PLAIN_BYTES) {
            return Payload(
                fileName = "logs_$stamp.zip",
                mimeType = "application/zip",
                bytes = zip(files),
                zipped = true,
                sourceNames = files.map { it.name },
            )
        }
        if (files.size == 1) {
            val file = files[0]
            return Payload(
                fileName = file.name,
                mimeType = "text/plain",
                bytes = file.readBytes(),
                zipped = false,
                sourceNames = listOf(file.name),
            )
        }
        val out = ByteArrayOutputStream()
        for (file in files) {
            out.write("===== ${file.name} =====\n".toByteArray(Charsets.UTF_8))
            out.write(file.readBytes())
            out.write("\n".toByteArray(Charsets.UTF_8))
        }
        return Payload(
            fileName = "logs_$stamp.log",
            mimeType = "text/plain",
            bytes = out.toByteArray(),
            zipped = false,
            sourceNames = files.map { it.name },
        )
    }

    private fun zip(files: List<File>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for (file in files) {
                zip.putNextEntry(ZipEntry(file.name))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    fun writeToUri(context: Context, uri: Uri, payload: Payload): Boolean = try {
        val ok = context.contentResolver.openOutputStream(uri)?.use { out ->
            out.write(payload.bytes)
            true
        } ?: false
        if (ok) {
            AppLog.i("LOGEXPORT", "saved via SAF name=${payload.fileName} bytes=${payload.bytes.size} zipped=${payload.zipped}")
        }
        ok
    } catch (t: Throwable) {
        AppLog.w("LOGEXPORT", "SAF write failed: ${t.javaClass.simpleName}")
        false
    }

    /** Локальная копия для FileProvider — чтобы системный share получил читаемый URI. */
    fun saveForShare(context: Context, payload: Payload): File? = try {
        val dir = File(context.applicationContext.filesDir, "exports").apply { mkdirs() }
        val file = File(dir, payload.fileName)
        file.writeBytes(payload.bytes)
        file
    } catch (t: Throwable) {
        AppLog.w("LOGEXPORT", "share copy failed: ${t.javaClass.simpleName}")
        null
    }

    fun share(context: Context, file: File, payload: Payload): Boolean = try {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = payload.mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Логи «Ассистент пилота»")
            putExtra(Intent.EXTRA_TEXT, "Файл логов приложения «Ассистент пилота» (локально).")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Поделиться логом"))
        true
    } catch (t: Throwable) {
        AppLog.w("LOGEXPORT", "share failed: ${t.javaClass.simpleName}")
        false
    }
}
