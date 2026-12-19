package com.viatiq.app.pdf

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.viatiq.app.data.MediaStorage
import com.viatiq.app.model.DateFormats
import com.viatiq.app.model.ExcelReportData
import com.viatiq.app.model.InvoiceRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Pure Android native PDF generator (zero heavy external libraries).
 * Generates a crisp corporate Letter-sized PDF containing:
 *  - Page 1: Cover summary matching the linked Excel report
 *  - Pages 2..N: One full-resolution EXIF-corrected receipt photo per page
 *    with complete accounting metadata (Index, Category, Date, Account, Request, Amount).
 */
object PdfGenerator {

    private const val PAGE_WIDTH = 612  // US Letter (72 dpi)
    private const val PAGE_HEIGHT = 792
    private const val MARGIN = 34f

    private val COLOR_NAVY = Color.parseColor("#0B1F3A")
    private val COLOR_TEAL = Color.parseColor("#0D6B68")
    private val COLOR_TEAL_LIGHT = Color.parseColor("#CCFBF1")
    private val COLOR_ZEBRA = Color.parseColor("#F3F7FA")
    private val COLOR_BORDER = Color.parseColor("#CBD5E1")
    private val COLOR_TEXT_DARK = Color.parseColor("#0F172A")
    private val COLOR_TEXT_MUTED = Color.parseColor("#475569")

    suspend fun generateToFile(
        context: Context,
        report: ExcelReportData,
        reportTitle: String,
        useCommaDecimal: Boolean,
        outputFile: File
    ): File = withContext(Dispatchers.IO) {
        outputFile.parentFile?.mkdirs()
        val records = report.detailRecords
        val rowsPerSummaryPage = 24
        val summaryPageCount = maxOf(1, (records.size + rowsPerSummaryPage - 1) / rowsPerSummaryPage)
        val totalPages = summaryPageCount + records.size

        val doc = PdfDocument()
        try {
            val generatedAt = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US).format(Date())

            // Summary / Cover pages
            for (sPage in 0 until summaryPageCount) {
                val pageNum = sPage + 1
                val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNum).create()
                val page = doc.startPage(pageInfo)
                val sliceStart = sPage * rowsPerSummaryPage
                val sliceEnd = minOf(records.size, sliceStart + rowsPerSummaryPage)
                drawSummaryPage(
                    canvas = page.canvas,
                    report = report,
                    reportTitle = reportTitle,
                    generatedAt = generatedAt,
                    useCommaDecimal = useCommaDecimal,
                    slice = if (records.isEmpty()) emptyList() else records.subList(sliceStart, sliceEnd),
                    startIndex = sliceStart + 1,
                    isFirstPage = sPage == 0,
                    isLastSummaryPage = sPage == summaryPageCount - 1,
                    pageNumber = pageNum,
                    totalPages = totalPages
                )
                doc.finishPage(page)
            }

            // One invoice photo page per record
            records.forEachIndexed { idx, record ->
                val pageNum = summaryPageCount + idx + 1
                val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNum).create()
                val page = doc.startPage(pageInfo)
                drawInvoicePhotoPage(
                    canvas = page.canvas,
                    record = record,
                    index = idx + 1,
                    totalInvoices = records.size,
                    reportTitle = reportTitle,
                    useCommaDecimal = useCommaDecimal,
                    pageNumber = pageNum,
                    totalPages = totalPages
                )
                doc.finishPage(page)
            }

            FileOutputStream(outputFile).use { out ->
                doc.writeTo(out)
            }
        } finally {
            doc.close()
        }
        outputFile
    }

    private fun drawSummaryPage(
        canvas: Canvas,
        report: ExcelReportData,
        reportTitle: String,
        generatedAt: String,
        useCommaDecimal: Boolean,
        slice: List<InvoiceRecord>,
        startIndex: Int,
        isFirstPage: Boolean,
        isLastSummaryPage: Boolean,
        pageNumber: Int,
        totalPages: Int
    ) {
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        var y = MARGIN

        if (isFirstPage) {
            // Corporate Header Banner
            val bannerRect = RectF(MARGIN, y, PAGE_WIDTH - MARGIN, y + 76f)
            fillPaint.color = COLOR_NAVY
            canvas.drawRoundRect(bannerRect, 10f, 10f, fillPaint)

            textPaint.color = Color.WHITE
            textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textPaint.textSize = 22f
            canvas.drawText("Viátiq", MARGIN + 18f, y + 32f, textPaint)

            textPaint.color = Color.parseColor("#99F6E4")
            textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            textPaint.textSize = 11f
            canvas.drawText("Respaldo PDF de facturas vinculado al Excel", MARGIN + 18f, y + 51f, textPaint)

            textPaint.color = Color.WHITE
            textPaint.textSize = 10f
            textPaint.textAlign = Paint.Align.RIGHT
            canvas.drawText(reportTitle, PAGE_WIDTH - MARGIN - 18f, y + 32f, textPaint)
            textPaint.color = Color.parseColor("#CBD5E1")
            canvas.drawText("Generado: $generatedAt", PAGE_WIDTH - MARGIN - 18f, y + 49f, textPaint)
            textPaint.textAlign = Paint.Align.LEFT

            y += 92f

            // KPI Summary Cards
            val cardGap = 10f
            val cardW = (PAGE_WIDTH - MARGIN * 2 - cardGap * 2) / 3f
            drawKpiBox(
                canvas,
                RectF(MARGIN, y, MARGIN + cardW, y + 52f),
                "FACTURAS ADJUNTAS",
                report.detailRecords.size.toString(),
                COLOR_ZEBRA,
                COLOR_TEXT_DARK
            )
            drawKpiBox(
                canvas,
                RectF(MARGIN + cardW + cardGap, y, MARGIN + cardW * 2 + cardGap, y + 52f),
                "DÍAS AGRUPADOS",
                report.summaryRows.map { it.date }.distinct().size.toString(),
                COLOR_ZEBRA,
                COLOR_TEXT_DARK
            )
            drawKpiBox(
                canvas,
                RectF(MARGIN + (cardW + cardGap) * 2, y, PAGE_WIDTH - MARGIN, y + 52f),
                "TOTAL A PAGAR",
                DateFormats.formatAmountReadable(report.grandTotal, useCommaDecimal),
                COLOR_TEAL,
                Color.WHITE
            )

            y += 70f

            textPaint.color = COLOR_NAVY
            textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textPaint.textSize = 12f
            canvas.drawText("Índice de facturas incluidas", MARGIN, y, textPaint)
            y += 12f
        } else {
            textPaint.color = COLOR_NAVY
            textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textPaint.textSize = 13f
            canvas.drawText("Índice de facturas (continuación) — $reportTitle", MARGIN, y + 14f, textPaint)
            y += 28f
        }

        // Table Header
        val colX = floatArrayOf(
            MARGIN,
            MARGIN + 32f,   // #
            MARGIN + 100f,  // Fecha
            MARGIN + 178f,  // Categoría
            MARGIN + 258f,  // Cuenta
            MARGIN + 462f   // Request -> end = Monto
        )
        val tableRight = PAGE_WIDTH - MARGIN

        fillPaint.color = COLOR_NAVY
        canvas.drawRect(MARGIN, y, tableRight, y + 22f, fillPaint)
        textPaint.color = Color.WHITE
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textPaint.textSize = 8.8f
        canvas.drawText("#", colX[0] + 6f, y + 14.5f, textPaint)
        canvas.drawText("Fecha", colX[1] + 4f, y + 14.5f, textPaint)
        canvas.drawText("Categoría", colX[2] + 4f, y + 14.5f, textPaint)
        canvas.drawText("Cuenta", colX[3] + 4f, y + 14.5f, textPaint)
        canvas.drawText("Request", colX[4] + 4f, y + 14.5f, textPaint)
        textPaint.textAlign = Paint.Align.RIGHT
        canvas.drawText("Monto", tableRight - 6f, y + 14.5f, textPaint)
        textPaint.textAlign = Paint.Align.LEFT
        y += 22f

        val borderPaint = Paint().apply {
            color = COLOR_BORDER
            style = Paint.Style.STROKE
            strokeWidth = 0.6f
        }

        slice.forEachIndexed { idx, rec ->
            val rowH = 20f
            if (idx % 2 == 1) {
                fillPaint.color = COLOR_ZEBRA
                canvas.drawRect(MARGIN, y, tableRight, y + rowH, fillPaint)
            }
            canvas.drawRect(MARGIN, y, tableRight, y + rowH, borderPaint)

            textPaint.color = COLOR_TEXT_DARK
            textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            textPaint.textSize = 8.5f
            canvas.drawText("${startIndex + idx}", colX[0] + 6f, y + 13.5f, textPaint)
            canvas.drawText(DateFormats.toExcelShortDate(rec.date), colX[1] + 4f, y + 13.5f, textPaint)
            canvas.drawText(rec.category.label, colX[2] + 4f, y + 13.5f, textPaint)
            canvas.drawText(rec.account.take(14), colX[3] + 4f, y + 13.5f, textPaint)
            canvas.drawText(rec.requestCode.take(32), colX[4] + 4f, y + 13.5f, textPaint)
            textPaint.textAlign = Paint.Align.RIGHT
            textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            canvas.drawText(
                DateFormats.formatAmountReadable(rec.amount, useCommaDecimal),
                tableRight - 6f,
                y + 13.5f,
                textPaint
            )
            textPaint.textAlign = Paint.Align.LEFT
            y += rowH
        }

        if (isLastSummaryPage) {
            fillPaint.color = COLOR_TEAL_LIGHT
            canvas.drawRect(MARGIN, y, tableRight, y + 24f, fillPaint)
            canvas.drawRect(MARGIN, y, tableRight, y + 24f, borderPaint)
            textPaint.color = COLOR_NAVY
            textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textPaint.textSize = 9.8f
            textPaint.textAlign = Paint.Align.RIGHT
            canvas.drawText("TOTAL GENERAL", colX[5] - 10f, y + 15.5f, textPaint)
            canvas.drawText(
                DateFormats.formatAmountReadable(report.grandTotal, useCommaDecimal),
                tableRight - 6f,
                y + 15.5f,
                textPaint
            )
            textPaint.textAlign = Paint.Align.LEFT
        }

        drawFooter(canvas, reportTitle, pageNumber, totalPages)
    }

    private suspend fun drawInvoicePhotoPage(
        canvas: Canvas,
        record: InvoiceRecord,
        index: Int,
        totalInvoices: Int,
        reportTitle: String,
        useCommaDecimal: Boolean,
        pageNumber: Int,
        totalPages: Int
    ) {
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val borderPaint = Paint().apply {
            color = COLOR_BORDER
            style = Paint.Style.STROKE
            strokeWidth = 0.8f
        }

        // Top metadata bar
        val headerRect = RectF(MARGIN, MARGIN, PAGE_WIDTH - MARGIN, MARGIN + 58f)
        fillPaint.color = COLOR_NAVY
        canvas.drawRoundRect(headerRect, 8f, 8f, fillPaint)

        textPaint.color = Color.parseColor("#99F6E4")
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textPaint.textSize = 9.5f
        canvas.drawText(
            "FACTURA #$index DE $totalInvoices  •  ${record.category.label.uppercase(Locale.ROOT)}",
            MARGIN + 14f,
            MARGIN + 22f,
            textPaint
        )

        textPaint.color = Color.WHITE
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        textPaint.textSize = 10f
        canvas.drawText(
            "${DateFormats.toDisplayDate(record.date)}  •  ${record.account}  •  ${record.requestCode}",
            MARGIN + 14f,
            MARGIN + 42f,
            textPaint
        )

        textPaint.textAlign = Paint.Align.RIGHT
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textPaint.textSize = 15f
        textPaint.color = Color.WHITE
        canvas.drawText(
            DateFormats.formatAmountReadable(record.amount, useCommaDecimal),
            PAGE_WIDTH - MARGIN - 14f,
            MARGIN + 36f,
            textPaint
        )
        textPaint.textAlign = Paint.Align.LEFT

        // Optional note strip
        var imgTop = MARGIN + 70f
        if (record.note.isNotBlank()) {
            textPaint.color = COLOR_TEXT_MUTED
            textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.ITALIC)
            textPaint.textSize = 9.2f
            canvas.drawText("Nota / Comercio: ${record.note.take(85)}", MARGIN + 2f, imgTop + 8f, textPaint)
            imgTop += 18f
        }

        // Photo frame area
        val frameBottom = PAGE_HEIGHT - 48f
        val frameRect = RectF(MARGIN, imgTop, PAGE_WIDTH - MARGIN, frameBottom)
        fillPaint.color = Color.WHITE
        canvas.drawRoundRect(frameRect, 8f, 8f, fillPaint)
        canvas.drawRoundRect(frameRect, 8f, 8f, borderPaint)

        val bitmap = if (record.imagePath.isNotBlank()) {
            MediaStorage.loadDisplayBitmap(record.imagePath, maxDimensionPx = 1800)
        } else null

        if (bitmap != null) {
            try {
                val pad = 10f
                val availW = frameRect.width() - pad * 2
                val availH = frameRect.height() - pad * 2
                val scale = minOf(availW / bitmap.width.toFloat(), availH / bitmap.height.toFloat())
                val drawW = bitmap.width * scale
                val drawH = bitmap.height * scale
                val left = frameRect.left + (frameRect.width() - drawW) / 2f
                val top = frameRect.top + (frameRect.height() - drawH) / 2f
                val dst = RectF(left, top, left + drawW, top + drawH)
                val src = Rect(0, 0, bitmap.width, bitmap.height)
                val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                canvas.drawBitmap(bitmap, src, dst, bmpPaint)
            } finally {
                bitmap.recycle()
            }
        } else {
            textPaint.color = COLOR_TEXT_MUTED
            textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            textPaint.textSize = 12f
            textPaint.textAlign = Paint.Align.CENTER
            canvas.drawText(
                "Registro manual sin fotografía adjunta",
                frameRect.centerX(),
                frameRect.centerY(),
                textPaint
            )
            textPaint.textAlign = Paint.Align.LEFT
        }

        drawFooter(canvas, reportTitle, pageNumber, totalPages)
    }

    private fun drawKpiBox(
        canvas: Canvas,
        rect: RectF,
        label: String,
        value: String,
        bgColor: Int,
        textColor: Int
    ) {
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bgColor }
        canvas.drawRoundRect(rect, 8f, 8f, fill)

        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (textColor == Color.WHITE) Color.parseColor("#CCFBF1") else COLOR_TEXT_MUTED
            textSize = 7.8f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(label, rect.left + 12f, rect.top + 19f, labelPaint)

        val valPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textColor
            textSize = 15.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(value, rect.left + 12f, rect.top + 40f, valPaint)
    }

    private fun drawFooter(canvas: Canvas, reportTitle: String, pageNumber: Int, totalPages: Int) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_MUTED
            textSize = 8f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }
        val footerY = PAGE_HEIGHT - 22f
        canvas.drawText("Viátiq • Vinculado a $reportTitle.xlsx", MARGIN, footerY, paint)
        paint.textAlign = Paint.Align.RIGHT
        canvas.drawText("Página $pageNumber de $totalPages", PAGE_WIDTH - MARGIN, footerY, paint)
        paint.textAlign = Paint.Align.LEFT
    }
}
