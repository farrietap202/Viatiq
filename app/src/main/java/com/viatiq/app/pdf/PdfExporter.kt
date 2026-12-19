package com.viatiq.app.pdf

import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.viatiq.app.data.MediaStorage
import com.viatiq.app.model.ExcelReportData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

object PdfExporter {
    const val PDF_MIME = "application/pdf"

    fun sanitizeFileName(rawName: String): String {
        val trimmed = rawName.trim()
            .replace(Regex("""[\\/:*?"<>|]+"""), "_")
            .removeSuffix(".xlsx")
            .removeSuffix(".XLSX")
            .removeSuffix(".pdf")
            .removeSuffix(".PDF")
            .ifBlank { "Viatiq_Facturas" }
        return "$trimmed.pdf"
    }

    suspend fun createTempPdf(
        context: Context,
        report: ExcelReportData,
        rawFileName: String,
        useCommaDecimal: Boolean
    ): File = withContext(Dispatchers.IO) {
        val fileName = sanitizeFileName(rawFileName)
        val baseTitle = fileName.removeSuffix(".pdf")
        val outFile = File(MediaStorage.getExportsDir(context), fileName)
        PdfGenerator.generateToFile(context, report, baseTitle, useCommaDecimal, outFile)
    }

    suspend fun saveToDownloads(
        context: Context,
        report: ExcelReportData,
        rawFileName: String,
        useCommaDecimal: Boolean
    ): Result<Pair<String, Uri>> = withContext(Dispatchers.IO) {
        runCatching {
            val fileName = sanitizeFileName(rawFileName)
            val tempFile = createTempPdf(context, report, rawFileName, useCommaDecimal)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, PDF_MIME)
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/Viatiq")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: error("No se pudo crear el PDF en Descargas")

                resolver.openOutputStream(uri)?.use { out ->
                    FileInputStream(tempFile).use { input -> input.copyTo(out) }
                } ?: error("No se pudo escribir el PDF en Descargas")

                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)

                "Descargas/Viatiq/$fileName" to uri
            } else {
                @Suppress("DEPRECATION")
                val downloads = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    "Viatiq"
                ).apply { mkdirs() }
                val dest = File(downloads, fileName)
                FileInputStream(tempFile).use { input ->
                    FileOutputStream(dest).use { out -> input.copyTo(out) }
                }
                val uri = FileProvider.getUriForFile(
                    context,
                    MediaStorage.fileProviderAuthority(context),
                    dest
                )
                "Descargas/Viatiq/$fileName" to uri
            }
        }
    }

    suspend fun sharePdf(
        context: Context,
        report: ExcelReportData,
        rawFileName: String,
        useCommaDecimal: Boolean
    ): Result<Unit> = runCatching {
        val file = createTempPdf(context, report, rawFileName, useCommaDecimal)
        val uri = FileProvider.getUriForFile(context, MediaStorage.fileProviderAuthority(context), file)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = PDF_MIME
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, file.nameWithoutExtension)
            putExtra(Intent.EXTRA_TEXT, "Respaldo PDF de facturas generado con Viátiq: ${file.name}")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(shareIntent, "Compartir respaldo PDF").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    suspend fun openInExternalApp(
        context: Context,
        report: ExcelReportData,
        rawFileName: String,
        useCommaDecimal: Boolean
    ): Result<Unit> = runCatching {
        val file = createTempPdf(context, report, rawFileName, useCommaDecimal)
        val uri = FileProvider.getUriForFile(context, MediaStorage.fileProviderAuthority(context), file)
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, PDF_MIME)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(viewIntent)
        } catch (_: ActivityNotFoundException) {
            throw IllegalStateException("No hay una app instalada para abrir PDF. Puedes descargarlo o compartirlo.")
        }
    }
}
