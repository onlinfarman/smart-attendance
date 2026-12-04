package com.smartattendance.app.util

import android.content.ContentValues
import android.content.Context
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.os.Environment
import android.provider.MediaStore
import com.smartattendance.app.data.DayReport
import java.io.OutputStream

/**
 * Report export: CSV (opens in Excel) and PDF (built-in PdfDocument).
 * Files are saved to the Downloads folder so the user can share them.
 * Returns the display name on success, null on failure.
 */
object ExportUtils {

    data class ReportRow(
        val date: String,
        val employeeName: String,
        val checkIn: String,
        val checkOut: String,
        val worked: String,
        val overtime: String,
        val status: String
    )

    fun toCsv(rows: List<ReportRow>): String {
        val sb = StringBuilder()
        sb.append("Date,Employee,Check In,Check Out,Worked,Overtime,Status\n")
        rows.forEach { r ->
            fun esc(v: String) = "\"" + v.replace("\"", "\"\"") + "\""
            sb.append(
                listOf(r.date, r.employeeName, r.checkIn, r.checkOut, r.worked, r.overtime, r.status)
                    .joinToString(",") { esc(it) }
            ).append('\n')
        }
        return sb.toString()
    }

    /** One report row per day for a single employee. */
    fun rowsFromDays(
        employeeName: String,
        days: List<DayReport>
    ): List<ReportRow> = days.map { d ->
        val status = when {
            d.isOff -> "Weekly Off"
            d.leaveType != null -> "Leave (${d.leaveType})"
            d.onDuty -> "On Duty"
            d.checkInMs != null -> if (d.isLate) "Present (Late)" else "Present"
            else -> "Absent"
        }
        ReportRow(
            date = d.date,
            employeeName = employeeName,
            checkIn = d.checkInMs?.let { formatTime(it) } ?: "-",
            checkOut = d.checkOutMs?.let { formatTime(it) } ?: "-",
            worked = formatDuration(d.workedMinutes),
            overtime = formatDuration(d.otMinutes),
            status = status
        )
    }

    fun saveCsv(context: Context, fileName: String, content: String): String? =
        saveToDownloads(context, fileName, "text/csv", content.toByteArray(Charsets.UTF_8))

    fun savePdf(context: Context, fileName: String, title: String, rows: List<ReportRow>): String? {
        val doc = PdfDocument()
        val pageWidth = 595 // A4 @72dpi
        val pageHeight = 842
        val paint = Paint().apply { textSize = 10f }
        val titlePaint = Paint().apply { textSize = 16f; isFakeBoldText = true }
        val headerPaint = Paint().apply { textSize = 10f; isFakeBoldText = true }
        val linePaint = Paint().apply { strokeWidth = 1f; color = 0xFFCCCCCC.toInt() }
        var pageNo = 1
        var y = 60f
        var page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNo).create())
        var canvas = page.canvas
        canvas.drawText(title, 40f, 40f, titlePaint)
        fun drawHeader() {
            canvas.drawText("Date", 40f, y, headerPaint)
            canvas.drawText("Employee", 110f, y, headerPaint)
            canvas.drawText("In", 230f, y, headerPaint)
            canvas.drawText("Out", 290f, y, headerPaint)
            canvas.drawText("Worked", 350f, y, headerPaint)
            canvas.drawText("OT", 420f, y, headerPaint)
            canvas.drawText("Status", 470f, y, headerPaint)
            y += 6f
            canvas.drawLine(40f, y, 555f, y, linePaint)
            y += 16f
        }
        drawHeader()
        rows.forEach { r ->
            if (y > pageHeight - 50) {
                doc.finishPage(page)
                pageNo++
                page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNo).create())
                canvas = page.canvas
                y = 60f
                drawHeader()
            }
            canvas.drawText(r.date, 40f, y, paint)
            canvas.drawText(r.employeeName.take(18), 110f, y, paint)
            canvas.drawText(r.checkIn, 230f, y, paint)
            canvas.drawText(r.checkOut, 290f, y, paint)
            canvas.drawText(r.worked, 350f, y, paint)
            canvas.drawText(r.overtime, 420f, y, paint)
            canvas.drawText(r.status.take(14), 470f, y, paint)
            y += 16f
        }
        doc.finishPage(page)
        return try {
            val bytes = java.io.ByteArrayOutputStream()
            doc.writeTo(bytes)
            saveToDownloads(context, fileName, "application/pdf", bytes.toByteArray())
        } catch (_: Exception) {
            null
        } finally {
            doc.close()
        }
    }

    private fun saveToDownloads(
        context: Context,
        fileName: String,
        mimeType: String,
        bytes: ByteArray
    ): String? {
        return try {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: return null
            var out: OutputStream? = null
            try {
                out = resolver.openOutputStream(uri)
                out?.write(bytes)
            } finally {
                out?.close()
            }
            fileName
        } catch (_: Exception) {
            null
        }
    }
}
