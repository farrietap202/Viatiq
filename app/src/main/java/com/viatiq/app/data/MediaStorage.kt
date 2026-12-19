package com.viatiq.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

object MediaStorage {
    private const val CAMERA_DIR = "camera"
    private const val INVOICES_DIR = "invoices"
    private const val EXPORTS_DIR = "exports"

    fun fileProviderAuthority(context: Context): String = "${context.packageName}.fileprovider"

    /**
     * Creates a full-resolution destination file + FileProvider URI for the device's
     * native camera app (ACTION_IMAGE_CAPTURE). No downscaling or compression loss.
     */
    fun createCameraCaptureTarget(context: Context): Pair<File, Uri> {
        val dir = File(context.cacheDir, CAMERA_DIR).apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val file = File(dir, "CAP_${stamp}_${UUID.randomUUID().toString().take(6)}.jpg")
        val uri = FileProvider.getUriForFile(context, fileProviderAuthority(context), file)
        return file to uri
    }

    /**
     * Copies a full-resolution captured photo into permanent private app storage so
     * cache cleanups never break saved invoices.
     */
    suspend fun persistCapturedFile(context: Context, sourceFile: File): String =
        withContext(Dispatchers.IO) {
            val destDir = File(context.filesDir, INVOICES_DIR).apply { mkdirs() }
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val destFile = File(destDir, "FAC_${stamp}_${UUID.randomUUID().toString().take(6)}.jpg")
            sourceFile.inputStream().use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output)
                }
            }
            // Remove temp camera file after safe copy
            runCatching { sourceFile.delete() }
            destFile.absolutePath
        }

    /**
     * Copies an image selected from the system gallery / document picker at original quality.
     */
    suspend fun persistGalleryUri(context: Context, uri: Uri): String? =
        withContext(Dispatchers.IO) {
            runCatching {
                val destDir = File(context.filesDir, INVOICES_DIR).apply { mkdirs() }
                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                val destFile = File(destDir, "GAL_${stamp}_${UUID.randomUUID().toString().take(6)}.jpg")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(destFile).use { output ->
                        input.copyTo(output)
                    }
                } ?: return@runCatching null
                if (destFile.length() == 0L) {
                    destFile.delete()
                    return@runCatching null
                }
                destFile.absolutePath
            }.getOrNull()
        }

    fun getExportsDir(context: Context): File = File(context.cacheDir, EXPORTS_DIR).apply { mkdirs() }

    fun deleteImageIfExists(path: String) {
        if (path.isBlank()) return
        runCatching {
            val file = File(path)
            if (file.exists()) file.delete()
        }
    }

    /**
     * Loads a memory-safe, EXIF-orientation-corrected Bitmap for UI previews or thumbnails.
     * The original full-resolution JPEG on disk is never altered.
     */
    suspend fun loadDisplayBitmap(path: String, maxDimensionPx: Int = 1440): Bitmap? =
        withContext(Dispatchers.IO) {
            if (path.isBlank()) return@withContext null
            val file = File(path)
            if (!file.exists()) return@withContext null

            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(path, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

                var sampleSize = 1
                val largest = maxOf(bounds.outWidth, bounds.outHeight)
                while (largest / sampleSize > maxDimensionPx * 2) {
                    sampleSize *= 2
                }

                val opts = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                val raw = BitmapFactory.decodeFile(path, opts) ?: return@runCatching null
                applyExifOrientation(path, raw)
            }.getOrNull()
        }

    private fun applyExifOrientation(path: String, bitmap: Bitmap): Bitmap {
        val orientation = runCatching {
            ExifInterface(path).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.preScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.preScale(-1f, 1f)
            }
            else -> return bitmap
        }

        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated !== bitmap) bitmap.recycle()
        return rotated
    }
}
