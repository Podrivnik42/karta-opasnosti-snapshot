package ru.assistpilot.app.admin

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import androidx.core.content.FileProvider
import ru.assistpilot.app.logging.AppLog
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Генерация DOCX, «ОТПРАВИТЬ»: печать, мессенджер (share), email (intent). */
object BlankActions {
    private const val MIME_DOCX = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"

    fun generateDocx(context: Context, content: BlankContent, photoPath: String?): File {
        val dir = File(context.filesDir, "exports").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val file = File(dir, "blank_${content.template.id}_$stamp.docx")
        val photoJpeg = photoPath?.takeIf { it.isNotBlank() }?.let { jpegBytes(it) }
        val bytes = BlankDocxWriter.buildBytes(
            title = content.template.title,
            subtitle = content.template.subtitle,
            rows = content.rows,
            note = content.template.note,
            photoJpeg = photoJpeg,
        )
        file.writeBytes(bytes)
        AppLog.i("BLANK", "docx written ${file.name} bytes=${bytes.size} photo=${photoJpeg != null}")
        return file
    }

    private fun jpegBytes(path: String): ByteArray? {
        return try {
            val bmp = BitmapFactory.decodeFile(path) ?: return null
            val out = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
            out.toByteArray()
        } catch (_: Throwable) {
            null
        }
    }

    fun uriFor(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

    fun shareToMessenger(context: Context, file: File, title: String) {
        val uri = uriFor(context, file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = MIME_DOCX
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, "$title — файл сформирован приложением «Ассистент пилота» (локально).")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Отправить через мессенджер"))
    }

    fun sendEmail(context: Context, file: File, title: String) {
        val uri = uriFor(context, file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = MIME_DOCX
            putExtra(Intent.EXTRA_EMAIL, arrayOf(""))
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, "$title — файл сформирован приложением «Ассистент пилота» (локально).")
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Отправить по email"))
    }

    /** Печать: формируем локальный PDF и отдаём системному PrintManager (без сети). */
    fun print(context: Context, content: BlankContent, title: String): Boolean {
        return try {
            val dir = File(context.cacheDir, "print").apply { mkdirs() }
            val pdfFile = File(dir, "blank_print_${System.currentTimeMillis()}.pdf")
            writePdf(pdfFile, content)
            val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return false
            printManager.print(title, PdfFilePrintAdapter(pdfFile), null)
            AppLog.i("BLANK", "print requested ${pdfFile.name}")
            true
        } catch (t: Throwable) {
            AppLog.w("BLANK", "print failed: ${t.message}")
            false
        }
    }

    private fun writePdf(file: File, content: BlankContent) {
        val doc = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create()
        val page = doc.startPage(pageInfo)
        val canvas = page.canvas
        val titlePaint = Paint().apply { color = Color.BLACK; textSize = 15f; isFakeBoldText = true; isAntiAlias = true }
        val labelPaint = Paint().apply { color = Color.DKGRAY; textSize = 9.5f; isAntiAlias = true }
        val valuePaint = Paint().apply { color = Color.BLACK; textSize = 10.5f; isAntiAlias = true }
        var y = 42f
        drawWrapped(canvas, content.template.title, titlePaint, 36f, y, 523f)
        y += 22f
        if (content.template.subtitle.isNotBlank()) {
            drawWrapped(canvas, content.template.subtitle, labelPaint, 36f, y, 523f)
            y += 20f
        }
        for (row in content.rows) {
            if (y > 790f) break
            drawWrapped(canvas, row.label, labelPaint, 36f, y, 523f)
            y += 12f
            drawWrapped(canvas, row.value, valuePaint, 46f, y, 513f)
            y += 22f
        }
        if (content.template.note.isNotBlank() && y < 790f) {
            drawWrapped(canvas, content.template.note, labelPaint, 36f, y, 523f)
        }
        doc.finishPage(page)
        file.outputStream().use { out -> doc.writeTo(out) }
        doc.close()
    }

    private fun drawWrapped(canvas: Canvas, text: String, paint: Paint, x: Float, startY: Float, maxWidth: Float) {
        var remaining = text
        var y = startY
        while (remaining.isNotEmpty()) {
            val count = paint.breakText(remaining, true, maxWidth, null).coerceAtLeast(1)
            canvas.drawText(remaining.substring(0, count), x, y, paint)
            remaining = remaining.substring(count)
            y += paint.textSize + 2f
            if (y > 820f) break
        }
    }

    private class PdfFilePrintAdapter(private val file: File) : PrintDocumentAdapter() {
        override fun onLayout(
            oldAttributes: PrintAttributes?,
            newAttributes: PrintAttributes?,
            cancellationSignal: CancellationSignal?,
            callback: LayoutResultCallback?,
            extras: Bundle?,
        ) {
            val info = PrintDocumentInfo.Builder(file.name)
                .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                .setPageCount(1)
                .build()
            callback?.onLayoutFinished(info, true)
        }

        override fun onWrite(
            pages: Array<out PageRange>?,
            destination: ParcelFileDescriptor?,
            cancellationSignal: CancellationSignal?,
            callback: WriteResultCallback?,
        ) {
            try {
                val bytes = file.readBytes()
                ParcelFileDescriptor.AutoCloseOutputStream(destination).use { out -> out.write(bytes) }
                callback?.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
            } catch (t: Throwable) {
                callback?.onWriteFailed(t.message)
            }
        }
    }
}
