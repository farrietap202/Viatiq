package com.viatiq.app.excel

import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.viatiq.app.data.MediaStorage
import com.viatiq.app.model.ExcelReportData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

object ExcelExporter {
    const val XLSX_MIME = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

    fun sanitizeFileName(rawName: String): String {
        val trimmed = rawName.trim()
            .replace(Regex("""[\\/:*?"<>|]+"""), "_")
            .removeSuffix(".xlsx")
            .removeSuffix(".XLSX")
            .ifBlank { "Viatiq_Reporte" }
        return "$trimmed.xlsx"
    }

    /**
     * Loads EXIF-corrected, sharply compressed JPEG copies of every invoice receipt
     * so they embed crisply inside Excel sheet 3 ("Fotos facturas") without OOM crashes.
     */
    private suspend fun prepareEmbeddedImages(report: ExcelReportData): Map<Long, EmbeddedExcelImage> =
        withContext(Dispatchers.IO) {
            val map = mutableMapOf<Long, EmbeddedExcelImage>()
            for (rec in report.detailRecords) {
                if (rec.imagePath.isBlank()) continue
                val bmp = MediaStorage.loadDisplayBitmap(rec.imagePath, maxDimensionPx = 1280) ?: continue
                try {
                    val out = ByteArrayOutputStream()
                    bmp.compress(Bitmap.CompressFormat.JPEG, 82, out)
                    map[rec.id] = EmbeddedExcelImage(
                        jpegBytes = out.toByteArray(),
                        widthPx = bmp.width,
                        heightPx = bmp.height
                    )
                } finally {
                    bmp.recycle()
                }
            }
            map
        }

    suspend fun createTempXlsx(
        context: Context,
        report: ExcelReportData,
        rawFileName: String
    ): File = withContext(Dispatchers.IO) {
        val fileName = sanitizeFileName(rawFileName)
        val outFile = File(MediaStorage.getExportsDir(context), fileName)
        val images = prepareEmbeddedImages(report)
        XlsxGenerator.generateToFile(report, outFile, images)
    }

    /**
     * Saves the generated 3-sheet .xlsx (including embedded photos!) directly into
     * the user's public Downloads/Viatiq folder via Scoped Storage MediaStore.
     */
    suspend fun saveToDownloads(
        context: Context,
        report: ExcelReportData,
        rawFileName: String
    ): Result<Pair<String, Uri>> = withContext(Dispatchers.IO) {
        runCatching {
            val fileName = sanitizeFileName(rawFileName)
            val tempFile = createTempXlsx(context, report, fileName)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, XLSX_MIME)
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/Viatiq")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: error("No se pudo crear el archivo en Descargas")

                resolver.openOutputStream(uri)?.use { out ->
                    FileInputStream(tempFile).use { input -> input.copyTo(out) }
                } ?: error("No se pudo escribir el archivo en Descargas")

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

    suspend fun shareXlsx(
        context: Context,
        report: ExcelReportData,
        rawFileName: String
    ): Result<Unit> = runCatching {
        val file = createTempXlsx(context, report, rawFileName)
        val uri = FileProvider.getUriForFile(context, MediaStorage.fileProviderAuthority(context), file)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = XLSX_MIME
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, file.nameWithoutExtension)
            putExtra(Intent.EXTRA_TEXT, "Reporte de viáticos con fotos adjuntas generado con Viátiq: ${file.name}")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(shareIntent, "Compartir reporte Excel").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    suspend fun openInExternalApp(
        context: Context,
        report: ExcelReportData,
        rawFileName: String
    ): Result<Unit> = runCatching {
        val file = createTempXlsx(context, report, rawFileName)
        val uri = FileProvider.getUriForFile(context, MediaStorage.fileProviderAuthority(context), file)
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, XLSX_MIME)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(viewIntent)
        } catch (_: ActivityNotFoundException) {
            throw IllegalStateException("No hay una app instalada para abrir Excel (.xlsx). Puedes descargarlo o compartirlo.")
        }
    }
}
