package com.agrishield.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import org.json.JSONObject
import java.io.File
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/** Writes a scan record to a user-selected PDF document without uploading the photo. */
object ScanPdfReport {
    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 42f
    private val ink = Color.rgb(21, 58, 44)
    private val green = Color.rgb(47, 121, 83)

    fun fileName(record: ScanRecord): String {
        val date = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date(record.createdAt))
        return "AgriShield-${record.crop}-$date.pdf"
    }

    fun write(context: Context, record: ScanRecord, destination: Uri) {
        val pdf = PdfDocument()
        try {
            val layout = ReportLayout(pdf)
            layout.startPage()
            val logo = BitmapFactory.decodeResource(context.resources, R.drawable.agrishield_logo)
            if (logo != null) {
                layout.drawImage(logo, RectF(MARGIN, 36f, 96f, 90f))
                logo.recycle()
            }
            layout.drawAt(context.getString(R.string.app_name), 112f, 47f, 18f, true, ink)
            layout.drawAt(context.getString(R.string.pdf_report), 112f, 71f, 12f, false, green)
            layout.rule(108f)
            layout.y = 126f

            val locale = context.resources.configuration.locales[0]
            val date = DateFormat.getDateTimeInstance(
                DateFormat.MEDIUM, DateFormat.SHORT, locale
            ).format(Date(record.createdAt))
            val cropName = context.getString(when (record.crop) {
                "rice" -> R.string.rice
                "tomato" -> R.string.tomato
                else -> R.string.chilli
            })
            layout.paragraph("${context.getString(R.string.pdf_crop)}: $cropName", 12f, true)
            layout.paragraph("${context.getString(R.string.pdf_date)}: $date", 11f)
            layout.paragraph("${context.getString(R.string.pdf_reference)}: ${record.id.take(8)}", 10f)
            layout.gap(8f)

            layout.paragraph(context.getString(R.string.photo_alt), 12f, true)
            val preview = BitmapFactory.decodeFile(record.previewPath)
            if (preview != null) {
                layout.photo(preview)
                preview.recycle()
            }
            layout.gap(8f)

            val status = when (record.status) {
                "supported" -> R.string.result_ready
                "uncertain" -> R.string.not_certain
                "unavailable" -> R.string.pdf_analysis_unavailable
                "error" -> R.string.check_failed
                else -> R.string.photo_saved
            }
            layout.paragraph("${context.getString(R.string.pdf_status)}: ${context.getString(status)}", 13f, true)

            val result = runCatching { JSONObject(record.resultJson) }.getOrNull()
            val conditionCode = result?.optString("condition")?.takeIf { it.isNotBlank() && it != "null" }
            val supported = record.status == "supported" && conditionCode != null
            val guidance = if (supported) runCatching {
                val content = context.assets.open("content.json").bufferedReader().use { JSONObject(it.readText()) }
                val condition = content.getJSONObject("conditions").getJSONObject("${record.crop}.$conditionCode")
                val language = locale.language.takeIf { it == "si" || it == "ta" } ?: "en"
                val translated = condition.getJSONObject(language)
                Triple(
                    translated.getString("title"),
                    translated.getString("symptoms"),
                    translated.getString("next"),
                )
            }.getOrNull() else null

            if (guidance != null) {
                layout.gap(8f)
                layout.paragraph("${context.getString(R.string.possible_condition)}: ${guidance.first}", 12f, true)
                result?.optDouble("confidence")?.takeIf { !it.isNaN() }?.let {
                    layout.paragraph(context.getString(R.string.confidence_label, (it * 100).roundToInt()), 10f)
                }
                layout.gap(8f)
                layout.paragraph(context.getString(R.string.symptoms_heading), 11f, true)
                layout.paragraph(guidance.second, 10f)
                layout.paragraph(context.getString(R.string.next_step_heading), 11f, true)
                layout.paragraph(guidance.third, 10f)
                layout.gap(6f)
                layout.paragraph(context.getString(R.string.draft_notice), 9f)
            } else {
                layout.paragraph(
                    context.getString(if (record.status == "uncertain") R.string.uncertain_message else R.string.history_no_result),
                    11f,
                )
            }
            layout.gap(10f)
            layout.paragraph(context.getString(R.string.pdf_disclaimer), 9f)
            layout.finish()

            context.contentResolver.openOutputStream(destination)?.use { pdf.writeTo(it) }
                ?: error("Cannot write PDF")
        } finally {
            pdf.close()
        }
    }

    private class ReportLayout(private val pdf: PdfDocument) {
        private var page: PdfDocument.Page? = null
        private var pageNumber = 0
        var y = MARGIN
        private val canvas: Canvas get() = checkNotNull(page).canvas

        fun startPage() {
            finishPage()
            pageNumber += 1
            page = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create())
            canvas.drawColor(Color.WHITE)
            y = MARGIN
        }

        private fun finishPage() {
            val current = page ?: return
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = green; textSize = 9f }
            current.canvas.drawLine(MARGIN, 805f, PAGE_WIDTH - MARGIN, 805f, paint)
            current.canvas.drawText("AgriShield AI", MARGIN, 820f, paint)
            current.canvas.drawText(pageNumber.toString(), PAGE_WIDTH - MARGIN - 8f, 820f, paint)
            pdf.finishPage(current)
            page = null
        }

        fun finish() = finishPage()

        private fun ensure(height: Float) {
            if (y + height > 790f) startPage()
        }

        fun gap(height: Float) {
            ensure(height)
            y += height
        }

        fun drawAt(text: String, x: Float, baseline: Float, size: Float, bold: Boolean, color: Int) {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color
                textSize = size
                typeface = Typeface.create("sans-serif", if (bold) Typeface.BOLD else Typeface.NORMAL)
            }
            canvas.drawText(text, x, baseline, paint)
        }

        fun rule(atY: Float) {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = green; strokeWidth = 1f }
            canvas.drawLine(MARGIN, atY, PAGE_WIDTH - MARGIN, atY, paint)
        }

        fun paragraph(text: String, size: Float, bold: Boolean = false) {
            val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = ink
                textSize = size
                typeface = Typeface.create("sans-serif", if (bold) Typeface.BOLD else Typeface.NORMAL)
            }
            val width = (PAGE_WIDTH - MARGIN * 2).toInt()
            val lines = StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setIncludePad(false)
                .build()
            ensure(lines.height + 7f)
            canvas.save()
            canvas.translate(MARGIN, y)
            lines.draw(canvas)
            canvas.restore()
            y += lines.height + 7f
        }

        fun drawImage(bitmap: Bitmap, destination: RectF) {
            canvas.drawBitmap(bitmap, null, destination, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        }

        fun photo(bitmap: Bitmap) {
            val maxWidth = PAGE_WIDTH - MARGIN * 2
            val maxHeight = 250f
            val scale = minOf(maxWidth / bitmap.width, maxHeight / bitmap.height)
            val width = bitmap.width * scale
            val height = bitmap.height * scale
            ensure(height + 8f)
            val left = MARGIN + (maxWidth - width) / 2f
            drawImage(bitmap, RectF(left, y, left + width, y + height))
            y += height + 8f
        }
    }
}
