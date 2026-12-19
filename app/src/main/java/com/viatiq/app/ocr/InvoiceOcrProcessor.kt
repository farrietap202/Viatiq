package com.viatiq.app.ocr

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.viatiq.app.model.OcrResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import kotlin.coroutines.resume

/**
 * 100% on-device offline OCR engine powered by Google ML Kit Text Recognition v2.
 * Uses InputImage.fromFilePath so EXIF rotation from any phone camera is respected automatically.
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
                        if (cont.isActive) cont.resume(result.text ?: "")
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
                merchantHint = null,
                dateConfidenceNote = "OCR no disponible; se usó hoy"
            )
        } finally {
            runCatching { recognizer.close() }
        }
    }
}
