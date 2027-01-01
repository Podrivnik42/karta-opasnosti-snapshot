package ru.assistpilot.app.logging

import android.content.Context
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Логгер «с первого дня» (урок 23.12.2026, ТЗ-1 §1/§18): уровни/события по образцу ИБ.
 * Пишет в logcat и в файл приватной директории приложения `logs/flights.log`
 * (ротация: не более MAX_BYTES, старые записи отбрасываются).
 */
object AppLog {
    private const val LOGCAT_TAG = "AssistPilot"
    private const val MAX_BYTES = 1_000_000L
    private const val FILE_NAME = "flights.log"

    private val lock = Any()
    private val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)

    @Volatile
    private var logFile: File? = null

    fun init(context: Context) {
        synchronized(lock) {
            val dir = File(context.applicationContext.filesDir, "logs")
            if (!dir.exists()) dir.mkdirs()
            logFile = File(dir, FILE_NAME)
        }
        i("APP", "logger initialized")
    }

    fun d(tag: String, message: String) = write("DEBUG", tag, message, null)

    fun i(tag: String, message: String) = write("INFO", tag, message, null)

    fun w(tag: String, message: String, error: Throwable? = null) = write("WARN", tag, message, error)

    fun e(tag: String, message: String, error: Throwable? = null) = write("ERROR", tag, message, error)

    private fun write(level: String, tag: String, message: String, error: Throwable?) {
        val line = formatLine(System.currentTimeMillis(), level, tag, message, error)
        try {
            when (level) {
                "ERROR" -> Log.e(LOGCAT_TAG, "[$tag] $message", error)
                "WARN" -> Log.w(LOGCAT_TAG, "[$tag] $message", error)
                "DEBUG" -> Log.d(LOGCAT_TAG, "[$tag] $message")
                else -> Log.i(LOGCAT_TAG, "[$tag] $message")
            }
        } catch (_: Throwable) {
            // В JVM-тестах android.util.Log — заглушка; файл всё равно пишем, если он задан.
        }
        synchronized(lock) {
            val file = logFile ?: return
            try {
                if (file.exists() && file.length() > MAX_BYTES) {
                    val keepTail = file.readBytes().let { bytes ->
                        bytes.copyOfRange(bytes.size / 2, bytes.size)
                    }
                    file.writeBytes(keepTail)
                }
                file.appendText(line + "\n")
            } catch (_: Throwable) {
                // Логгер не должен ронять приложение.
            }
        }
    }

    /** Чистое форматирование строки лога — тестируется на JVM. */
    fun formatLine(
        timestampMs: Long,
        level: String,
        tag: String,
        message: String,
        error: Throwable?,
    ): String {
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date(timestampMs))
        val suffix = if (error != null) " | ${error.javaClass.simpleName}: ${error.message}" else ""
        return "$time $level [$tag] $message$suffix"
    }
}
