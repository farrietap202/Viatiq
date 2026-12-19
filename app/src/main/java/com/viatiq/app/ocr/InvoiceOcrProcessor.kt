package com.viatiq.app.ocr

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.viatiq.app.model.OcrResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import kotlin.coroutines.resume
import kotlin.math.abs

/**
 * 100% on-device offline OCR engine powered by Google ML Kit Text Recognition v2.
 * Uses InputImage.fromFilePath so EXIF rotation from any phone camera is respected,
 * AND reconstructs visual receipt rows by Y-coordinate so left-side labels ("TOTAL")
 * stay paired with right-side amounts ("₡1,869.76") even on wide receipts.
 */
object InvoiceOcrProcessor {

    suspend fun analyzeInvoiceImage(
        context: Context,
        imagePath: String,
        today: LocalDate = LocalDate.now()
    ): OcrResult = withContext(Dispatchers.IO) {
        val file = File(imagePath)
        if (!file.exists()) {
            return@withContext OcrResult(
                rawText = "",
                detectedDate = null,
                detectedAmount = null,
                detectedAmountRaw = null,
                merchantHint = null,
                dateConfidenceNote = "No se encontró la imagen; se usó hoy"
            )
        }

        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val image = InputImage.fromFilePath(context, Uri.fromFile(file))
            val text = suspendCancellableCoroutine<String> { cont ->
                recognizer.process(image)
                    .addOnSuccessListener { result ->
                        if (cont.isActive) {
                            val structured = reconstructVisualLines(result)
                            cont.resume(structured.ifBlank { result.text ?: "" })
                        }
                    }
                    .addOnFailureListener {
                        if (cont.isActive) cont.resume("")
                    }
            }
            InvoiceParser.parse(text, today)
        } catch (_: Exception) {
            OcrResult(
                rawText = "",
                detectedDate = null,
                detectedAmount = null,
                detectedAmountRaw = null,
                merchantHint = null,
                dateConfidenceNote = "OCR no disponible; se usó hoy"
            )
        } finally {
            runCatching { recognizer.close() }
        }
    }

    /**
     * Groups ML Kit text lines sharing the same vertical row so two-column receipts
     * keep "TOTAL" and "1,869.76" together on one line in left-to-right reading order.
     */
    private fun reconstructVisualLines(visionText: Text): String {
        data class PositionedLine(val text: String, val centerY: Int, val leftX: Int, val height: Int)

        val allLines = visionText.textBlocks
            .flatMap { it.lines }
            .mapNotNull { line ->
                val box = line.boundingBox ?: return@mapNotNull null
                val content = line.text.trim()
                if (content.isEmpty()) return@mapNotNull null
                PositionedLine(
                    text = content,
                    centerY = (box.top + box.bottom) / 2,
                    leftX = box.left,
                    height = (box.bottom - box.top).coerceAtLeast(12)
                )
            }
            .sortedBy { it.centerY }

        if (allLines.isEmpty()) return visionText.text ?: ""

        val rows = mutableListOf<MutableList<PositionedLine>>()
        for (line in allLines) {
            val targetRow = rows.lastOrNull { row ->
                val ref = row.first()
                val tolerance = maxOf(ref.height, line.height) * 0.6f
                abs(line.centerY - ref.centerY) <= tolerance
            }
            if (targetRow != null) {
                targetRow += line
            } else {
                rows += mutableListOf(line)
            }
        }

        return rows.joinToString("\n") { row ->
            row.sortedBy { it.leftX }.joinToString("  ") { it.text }
        }
    }
}
