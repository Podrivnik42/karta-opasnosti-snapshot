package ru.kartaopasnosti.ui.statistics

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File

const val STATISTICS_EXPORT_DIR = "statistics-export"

fun statisticsExportDirectory(context: Context): File = File(context.cacheDir, STATISTICS_EXPORT_DIR)

/** Удаляет только временные файлы выгрузки; вызывается после share/отмены и перед новой выгрузкой. */
fun cleanupStatisticsExportDirectory(directory: File): Boolean {
    directory.listFiles()?.forEach { it.deleteRecursively() }
    return !directory.exists() || (directory.listFiles()?.isEmpty() == true)
}

/**
 * Д-11: пишет выбранные файлы во внутренний cache/statistics-export.
 * Возвращает только что созданные файлы; старые временные файлы предварительно удаляются.
 */
fun writeStatisticsExportFiles(
    context: Context,
    now: Long,
    input: StatisticsExportInput,
    includeSummary: Boolean,
    includeJournal: Boolean,
): List<File> {
    val directory = statisticsExportDirectory(context)
    cleanupStatisticsExportDirectory(directory)
    directory.mkdirs()
    val files = ArrayList<File>()
    if (includeSummary) {
        val file = File(directory, StatisticsExportGenerator.summaryFileName(now))
        file.writeText(StatisticsExportGenerator.summary(input), Charsets.UTF_8)
        files += file
    }
    if (includeJournal) {
        val file = File(directory, StatisticsExportGenerator.journalFileName(now))
        file.writeBytes(StatisticsExportGenerator.journalCsv(input.records).toByteArray(Charsets.UTF_8))
        files += file
    }
    return files
}

fun statisticsFileProviderAuthority(packageName: String): String = "$packageName.fileprovider"

/** Системный share sheet с вложениями через FileProvider; получатель выбирается пользователем. */
fun statisticsExportIntent(context: Context, files: List<File>): Intent {
    require(files.isNotEmpty()) { "Нет файлов для отправки" }
    val uris = files.map { file ->
        FileProvider.getUriForFile(context, statisticsFileProviderAuthority(context.packageName), file)
    }
    val multiple = uris.size > 1
    val title = "Статистика ИНФОРМ БЮРО"
    return Intent(if (multiple) Intent.ACTION_SEND_MULTIPLE else Intent.ACTION_SEND).apply {
        type = if (files.all { it.extension.equals("txt", ignoreCase = true) }) "text/plain" else "text/*"
        if (multiple) putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        else putExtra(Intent.EXTRA_STREAM, uris.single())
        putExtra(Intent.EXTRA_SUBJECT, title)
        clipData = ClipData.newUri(context.contentResolver, title, uris.first()).apply {
            uris.drop(1).forEach { addItem(ClipData.Item(it)) }
        }
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}
