package ru.kartaopasnosti.ui.logging

import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Минимальный интерфейс диагностического лога; вызовы не должны бросать в рабочий поток. */
interface EventLog {
    fun log(tag: String, message: String)
}

enum class EventLogChannel { MEDIASTORE, INTERNAL }

/**
 * Наблюдаемое состояние файлового лога для уведомления Foreground Service.
 * attemptedCount — вызовы log() (растёт синхронно, даже если writer завис);
 * writtenCount — успешно записанные строки; queueDepth — принятые, но ещё
 * не завершённые задачи IO-исполнителя (включая выполняющуюся).
 */
data class EventLogStatus(
    val attemptedCount: Long = 0L,
    val writtenCount: Long = 0L,
    val queueDepth: Int = 0,
    /** Причина фатального сбоя активного канала; для INTERNAL — сбой уже внутреннего файла. */
    val failureReason: String? = null,
    /** Последняя причина отказа MediaStore; сохраняется и после перехода на INTERNAL. */
    val mediaStoreFailureReason: String? = null,
    val channel: EventLogChannel = EventLogChannel.MEDIASTORE,
) {
    val isFailed: Boolean get() = failureReason != null

    companion object {
        val Idle = EventLogStatus()
    }
}

/** Короткая строка для уведомления; причина FAILED ограничена ~80 символами. */
fun formatLogNotificationLine(status: EventLogStatus): String {
    val reason = status.failureReason
    if (reason != null) {
        val clean = reason.replace('\n', ' ').replace('\r', ' ').trim().ifEmpty { "без описания" }
        val clipped = if (clean.length > 80) clean.take(79) + "…" else clean
        val media = status.mediaStoreFailureReason?.replace('\n', ' ')
            ?.replace('\r', ' ')?.trim()?.takeIf { it.isNotEmpty() }
        val mediaPart = media?.let {
            val clippedMedia = if (it.length > 60) it.take(59) + "…" else it
            " (MediaStore: $clippedMedia)"
        }.orEmpty()
        return "Лог: FAILED — $clipped$mediaPart / попыток ${status.attemptedCount}"
    }
    if (status.channel == EventLogChannel.INTERNAL) {
        return "Лог: INTERNAL, записей ${status.writtenCount} / попыток ${status.attemptedCount}"
    }
    return "Лог: записей ${status.writtenCount} / попыток ${status.attemptedCount} / очередь ${status.queueDepth}"
}

object NoOpEventLog : EventLog {
    override fun log(tag: String, message: String) = Unit
}

/** Хранилище одного текущего файла и его резервной ротации. */
internal interface EventLogSink {
    fun currentSize(): Long
    fun append(text: String)

    /** Переименовать текущий файл в log-1 (перезаписав старую ротацию), создать новый пустой. */
    fun rotateToBackup(): Boolean

    /** Fallback, если MediaStore не позволил переименовать: усечь текущий файл. */
    fun truncateCurrent(): Boolean
}

/**
 * Потокобезопасный файловый лог событий v0.9.8.
 * Все операции записи/ротации сериализованы одним IO-исполнителем и synchronized;
 * публичный log() лишь ставит задачу и никогда не блокирует Main.
 */
class FileEventLog internal constructor(
    private val sink: EventLogSink,
    private val executor: Executor,
    private val limitBytes: Long = DEFAULT_LIMIT_BYTES,
    private val fallbackSink: EventLogSink? = null,
    private val initialFailureReason: String? = null,
) : EventLog {
    private val writeLock = Any()
    private val stateLock = Any()
    private var currentBytes = -1L
    private var activeSink: EventLogSink = sink
    private var attemptedCount = 0L
    private var writtenCount = 0L
    private var queueDepth = 0
    private var failureReason: String? = null
    private var mediaStoreFailureReason: String? = initialFailureReason
    private var channel = if (initialFailureReason != null) EventLogChannel.INTERNAL else EventLogChannel.MEDIASTORE
    private val _logStatus = MutableStateFlow(
        EventLogStatus(
            attemptedCount = 0L,
            writtenCount = 0L,
            queueDepth = 0,
            failureReason = null,
            mediaStoreFailureReason = initialFailureReason,
            channel = if (initialFailureReason != null) EventLogChannel.INTERNAL else EventLogChannel.MEDIASTORE,
        ),
    )
    val logStatus: StateFlow<EventLogStatus> = _logStatus.asStateFlow()

    override fun log(tag: String, message: String) {
        val line = "${OffsetDateTime.now().withNano(0).format(TIMESTAMP)} | $tag | $message\n"
        synchronized(stateLock) {
            attemptedCount++
            queueDepth++
            publishStatusLocked()
        }
        try {
            executor.execute {
                synchronized(writeLock) {
                    try {
                        writeNow(line)
                    } catch (error: Throwable) {
                        // Не теряем даже сбой самого fallback: хотя бы logcat/системный журнал.
                        Log.e(TAG, "Не удалось записать диагностический лог", error)
                    } finally {
                        synchronized(stateLock) {
                            queueDepth = (queueDepth - 1).coerceAtLeast(0)
                            publishStatusLocked()
                        }
                    }
                }
            }
        } catch (error: Throwable) {
            synchronized(stateLock) {
                queueDepth = (queueDepth - 1).coerceAtLeast(0)
                publishStatusLocked()
            }
            Log.e(TAG, "Не удалось поставить запись лога в IO-очередь", error)
        }
    }

    private fun publishStatusLocked() {
        _logStatus.value = EventLogStatus(
            attemptedCount = attemptedCount,
            writtenCount = writtenCount,
            queueDepth = queueDepth,
            failureReason = failureReason,
            mediaStoreFailureReason = mediaStoreFailureReason,
            channel = channel,
        )
    }

    private fun onWrittenLocked() {
        writtenCount++
        publishStatusLocked()
    }

    private fun writeNow(line: String) {
        try {
            writeToSink(activeSink, line)
            synchronized(stateLock) { onWrittenLocked() }
        } catch (error: Exception) {
            if (activeSink !== sink || fallbackSink == null) {
                recordFatalFailure(error)
                throw error
            }
            // MediaStore отказал: с этого момента до перезапуска процесса пишем только INTERNAL.
            val fallback = fallbackSink
            val reason = errorReason(error)
            synchronized(stateLock) {
                channel = EventLogChannel.INTERNAL
                mediaStoreFailureReason = reason
                publishStatusLocked()
            }
            activeSink = fallback
            currentBytes = -1L
            try {
                writeToSink(fallback, formatLine(TAG, "MEDIASTORE_FAILED: $reason"))
                synchronized(stateLock) { onWrittenLocked() }
                writeToSink(fallback, line)
                synchronized(stateLock) { onWrittenLocked() }
            } catch (fallbackError: Exception) {
                recordFatalFailure(fallbackError)
                throw fallbackError
            }
        }
    }

    private fun recordFatalFailure(error: Exception) {
        val reason = errorReason(error)
        synchronized(stateLock) {
            failureReason = reason
            publishStatusLocked()
        }
    }

    private fun errorReason(error: Exception): String =
        error.message?.takeIf { it.isNotBlank() } ?: error.javaClass.name

    private fun writeToSink(target: EventLogSink, line: String) {
        if (currentBytes < 0L) currentBytes = target.currentSize().coerceAtLeast(0L)
        val bytes = line.toByteArray(StandardCharsets.UTF_8).size.toLong()
        target.append(line)
        currentBytes += bytes
        if (currentBytes > limitBytes) {
            if (target.rotateToBackup()) {
                currentBytes = 0L
            } else if (target.truncateCurrent()) {
                currentBytes = 0L
            }
        }
    }

    private fun formatLine(tag: String, message: String): String =
        "${OffsetDateTime.now().withNano(0).format(TIMESTAMP)} | $tag | $message\n"

    companion object {
        const val FILE_NAME = "karta-opasnosti-log.txt"
        const val BACKUP_NAME = "karta-opasnosti-log-1.txt"
        const val DEFAULT_LIMIT_BYTES = 2L * 1024L * 1024L
        private const val TAG = "FileEventLog"

        private val TIMESTAMP = DateTimeFormatter.ISO_OFFSET_DATE_TIME
        private val IO_EXECUTOR: Executor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "FileEventLog-io").apply { isDaemon = true }
        }

        fun create(context: Context): FileEventLog {
            val appContext = context.applicationContext
            val internalLogs = DirectoryLogSink(File(appContext.filesDir, "logs"))
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                return FileEventLog(internalLogs, IO_EXECUTOR)
            }
            return runCatching {
                FileEventLog(
                    sink = MediaStoreLogSink(appContext.contentResolver),
                    executor = IO_EXECUTOR,
                    fallbackSink = internalLogs,
                )
            }.getOrElse { error ->
                val reason = error.message?.takeIf { it.isNotBlank() } ?: error.javaClass.name
                val fallback = FileEventLog(internalLogs, IO_EXECUTOR, initialFailureReason = reason)
                fallback.log(TAG, "MEDIASTORE_FAILED: $reason")
                fallback
            }
        }

        internal fun forTest(
            sink: EventLogSink,
            limitBytes: Long = DEFAULT_LIMIT_BYTES,
            fallbackSink: EventLogSink? = null,
        ): FileEventLog = FileEventLog(sink, Executor { it.run() }, limitBytes, fallbackSink)
    }
}

/** Внутренний каталог приложения: страховочный лог, если MediaStore недоступен или отказал. */
private class DirectoryLogSink(private val directory: File) : EventLogSink {
    private val current = File(directory, FileEventLog.FILE_NAME)
    private val backup = File(directory, FileEventLog.BACKUP_NAME)

    private fun ensureDirectory() {
        if (!directory.exists() && !directory.mkdirs() && !directory.exists()) {
            error("Не удалось создать внутренний каталог лога: ${directory.absolutePath}")
        }
    }

    override fun currentSize(): Long {
        ensureDirectory()
        return if (current.exists()) current.length() else 0L
    }

    override fun append(text: String) {
        ensureDirectory()
        FileOutputStream(current, true).use { it.write(text.toByteArray(StandardCharsets.UTF_8)) }
    }

    override fun rotateToBackup(): Boolean {
        ensureDirectory()
        if (!current.exists()) return false
        if (backup.exists() && !backup.delete()) return false
        if (!current.renameTo(backup)) return false
        return current.createNewFile()
    }

    override fun truncateCurrent(): Boolean {
        ensureDirectory()
        if (!current.exists() && !current.createNewFile()) return false
        FileOutputStream(current, false).close()
        return true
    }
}

/**
 * Append с восстановлением после FileNotFoundException: устаревшую запись удаляем,
 * файл создаём заново через insert и повторяем запись. URI успешной вставки хранится
 * в [current], поэтому последующие записи идут append без повторного insert.
 */
internal class RecoveringAppendFile<T : Any>(
    private val findExisting: () -> T?,
    private val insertNew: () -> T,
    private val openAppend: (T) -> java.io.OutputStream,
    private val discardStale: (T) -> Unit = {},
) {
    private var current: T? = null

    fun ensureCurrent(): T {
        current?.let { return it }
        val target = findExisting() ?: insertNew()
        current = target
        return target
    }

    fun reset() {
        current = null
    }

    fun append(text: String) {
        val bytes = text.toByteArray(StandardCharsets.UTF_8)
        val target = ensureCurrent()
        try {
            openAppend(target).use { it.write(bytes) }
        } catch (missing: java.io.FileNotFoundException) {
            // Штатная самовосстанавливающаяся ветка: записи в MediaStore нет.
            current = null
            runCatching { discardStale(target) }
            val recreated = insertNew()
            current = recreated
            openAppend(recreated).use { it.write(bytes) }
        }
    }
}

/** MediaStore.Downloads: файл виден в «Мои файлы → Загрузки» без root и adb (Android 10+). */
internal class MediaStoreLogSink private constructor(
    private val downloads: RecoveringAppendFile<Uri>,
    private val findUrisByName: (String) -> List<Uri>,
    private val updateName: (Uri, String) -> Int,
    private val deleteUri: (Uri) -> Unit,
    private val querySize: (Uri) -> Long,
    private val openTruncate: (Uri) -> java.io.OutputStream?,
) : EventLogSink {

    constructor(resolver: ContentResolver) : this(
        downloads = RecoveringAppendFile(
            findExisting = { findUriStatic(resolver, FileEventLog.FILE_NAME) },
            insertNew = { insertNewUri(resolver) },
            openAppend = { uri ->
                resolver.openOutputStream(uri, "wa") ?: error("MediaStore не открыл поток лога")
            },
            discardStale = { uri -> resolver.delete(uri, null, null) },
        ),
        findUrisByName = { name -> findUrisStatic(resolver, name) },
        updateName = { uri, name -> renameUri(resolver, uri, name) },
        deleteUri = { uri -> resolver.delete(uri, null, null) },
        querySize = { uri -> queryUriSize(resolver, uri) },
        openTruncate = { uri ->
            resolver.openOutputStream(uri, "wt") ?: resolver.openOutputStream(uri, "w")
        },
    )

    private val collection: Uri = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    private val relativePath = "${Environment.DIRECTORY_DOWNLOADS}/"

    private fun ensureCurrent(): Uri = downloads.ensureCurrent()

    override fun currentSize(): Long = querySize(ensureCurrent())

    override fun append(text: String) = downloads.append(text)

    @Synchronized
    override fun rotateToBackup(): Boolean {
        val uri = ensureCurrent()
        runCatching {
            findUrisByName(FileEventLog.BACKUP_NAME).filter { it != uri }.forEach { deleteUri(it) }
        }
        val renamed = runCatching { updateName(uri, FileEventLog.BACKUP_NAME) }.getOrDefault(0)
        if (renamed <= 0) return false
        downloads.reset()
        runCatching { ensureCurrent() }
        return true
    }

    @Synchronized
    override fun truncateCurrent(): Boolean {
        val uri = ensureCurrent()
        return runCatching {
            val output = openTruncate(uri) ?: return false
            output.use { it.flush() }
            true
        }.getOrDefault(false)
    }

    private companion object {
        fun findUrisStatic(resolver: ContentResolver, name: String): List<Uri> {
            val result = ArrayList<Uri>()
            val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val relativePath = "${Environment.DIRECTORY_DOWNLOADS}/"
            val projection = arrayOf(MediaStore.MediaColumns._ID)
            val selection = "${MediaStore.MediaColumns.DISPLAY_NAME}=? AND ${MediaStore.MediaColumns.RELATIVE_PATH}=?"
            resolver.query(collection, projection, selection, arrayOf(name, relativePath), null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    result += ContentUris.withAppendedId(collection, cursor.getLong(0))
                }
            }
            return result
        }

        fun findUriStatic(resolver: ContentResolver, name: String): Uri? =
            findUrisStatic(resolver, name).firstOrNull()

        fun insertNewUri(resolver: ContentResolver): Uri {
            val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, FileEventLog.FILE_NAME)
                put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
                put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val created = resolver.insert(collection, values) ?: error("MediaStore не создал файл лога")
            resolver.update(
                created,
                ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) },
                null,
                null,
            )
            return created
        }

        fun renameUri(resolver: ContentResolver, uri: Uri, name: String): Int = resolver.update(
            uri,
            ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            },
            null,
            null,
        )

        fun queryUriSize(resolver: ContentResolver, uri: Uri): Long {
            resolver.query(uri, arrayOf(MediaStore.MediaColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) return cursor.getLong(0).coerceAtLeast(0L)
            }
            return 0L
        }
    }
}
