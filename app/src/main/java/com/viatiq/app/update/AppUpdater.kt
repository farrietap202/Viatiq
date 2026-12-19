package com.viatiq.app.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.viatiq.app.BuildConfig
import com.viatiq.app.data.MediaStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.coroutineContext

data class ReleaseInfo(
    val tagName: String,
    val versionName: String,
    val releaseTitle: String,
    val releaseNotes: String,
    val apkDownloadUrl: String,
    val apkFileName: String,
    val apkSizeBytes: Long
)

sealed interface UpdateUiState {
    data object Hidden : UpdateUiState
    data object Checking : UpdateUiState
    data class UpToDate(val currentVersion: String) : UpdateUiState
    data class Available(val release: ReleaseInfo, val currentVersion: String) : UpdateUiState
    data class Downloading(
        val release: ReleaseInfo,
        val downloadedBytes: Long,
        val totalBytes: Long,
        val progressFraction: Float
    ) : UpdateUiState
    data class NeedsInstallPermission(val release: ReleaseInfo, val apkFile: File) : UpdateUiState
    data class ReadyToInstall(val release: ReleaseInfo, val apkFile: File) : UpdateUiState
    data class Error(val message: String) : UpdateUiState
}

object AppUpdater {
    private const val CONNECT_TIMEOUT_MS = 12_000
    private const val READ_TIMEOUT_MS = 20_000
    private const val UPDATES_DIR = "updates"
    private const val APK_MIME = "application/vnd.android.package-archive"

    /**
     * Checks GitHub Releases (/releases/latest) for a newer APK than BuildConfig.VERSION_NAME.
     */
    suspend fun checkLatestRelease(
        repo: String = BuildConfig.GITHUB_REPO,
        currentVersion: String = BuildConfig.VERSION_NAME
    ): Result<ReleaseInfo?> = withContext(Dispatchers.IO) {
        runCatching {
            val url = URL("https://api.github.com/repos/$repo/releases/latest")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "Viatiq-Android/${currentVersion}")
            }

            try {
                val code = conn.responseCode
                if (code == HttpURLConnection.HTTP_NOT_FOUND) {
                    return@runCatching null
                }
                if (code !in 200..299) {
                    error("GitHub respondió con código $code")
                }

                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val json = JSONObject(body)
                val tag = json.optString("tag_name", "").trim()
                val title = json.optString("name", tag).trim()
                val notes = json.optString("body", "").trim()
                val assets = json.optJSONArray("assets") ?: return@runCatching null

                var apkUrl = ""
                var apkName = ""
                var apkSize = 0L

                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name", "")
                    if (name.endsWith(".apk", ignoreCase = true)) {
                        apkUrl = asset.optString("browser_download_url", "")
                        apkName = name
                        apkSize = asset.optLong("size", 0L)
                        break
                    }
                }

                if (apkUrl.isBlank()) return@runCatching null

                val cleanRemoteVersion = normalizeVersion(tag)
                if (!isNewerVersion(currentVersion, cleanRemoteVersion)) {
                    return@runCatching null
                }

                ReleaseInfo(
                    tagName = tag,
                    versionName = cleanRemoteVersion.ifBlank { tag },
                    releaseTitle = title.ifBlank { "Viátiq $tag" },
                    releaseNotes = notes,
                    apkDownloadUrl = apkUrl,
                    apkFileName = apkName,
                    apkSizeBytes = apkSize
                )
            } finally {
                conn.disconnect()
            }
        }
    }

    /**
     * Downloads the release APK to app cache with live progress updates.
     */
    suspend fun downloadApk(
        context: Context,
        release: ReleaseInfo,
        onProgress: (downloadedBytes: Long, totalBytes: Long, fraction: Float) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val updatesDir = File(context.cacheDir, UPDATES_DIR).apply {
                mkdirs()
                // Clean old cached APKs
                listFiles()?.forEach { old -> runCatching { old.delete() } }
            }
            val safeName = release.apkFileName
                .replace(Regex("""[^a-zA-Z0-9._-]"""), "_")
                .ifBlank { "viatiq-update.apk" }
            val outFile = File(updatesDir, safeName)

            val conn = openFollowingRedirects(release.apkDownloadUrl)
            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    error("No se pudo descargar el APK (HTTP $code)")
                }

                val total = conn.contentLengthLong.takeIf { it > 0 } ?: release.apkSizeBytes
                var downloaded = 0L
                var lastReported = -1L
                val buffer = ByteArray(16 * 1024)

                conn.inputStream.use { input ->
                    FileOutputStream(outFile).use { output ->
                        while (true) {
                            coroutineContext.ensureActive()
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloaded += read

                            val fraction = if (total > 0) {
                                (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                            } else 0f

                            // Throttle UI updates (~every 128 KB)
                            if (downloaded - lastReported >= 128 * 1024 || downloaded == total) {
                                lastReported = downloaded
                                onProgress(downloaded, total, fraction)
                            }
                        }
                    }
                }

                if (outFile.length() == 0L) {
                    outFile.delete()
                    error("El archivo descargado está vacío")
                }

                onProgress(outFile.length(), outFile.length(), 1f)
                outFile
            } finally {
                conn.disconnect()
            }
        }
    }

    private fun openFollowingRedirects(initialUrl: String): HttpURLConnection {
        var current = initialUrl
        repeat(6) {
            val conn = (URL(current).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = 45_000
                setRequestProperty("User-Agent", "Viatiq-Android/${BuildConfig.VERSION_NAME}")
                setRequestProperty("Accept", "application/octet-stream")
            }
            val code = conn.responseCode
            if (code in 301..308 && code != 304) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) {
                    error("Redirección de descarga inválida")
                }
                current = location
            } else {
                return conn
            }
        }
        error("Demasiadas redirecciones al descargar la actualización")
    }

    fun canInstallPackages(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun openInstallPermissionSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    fun launchApkInstaller(context: Context, apkFile: File): Result<Unit> = runCatching {
        val uri = FileProvider.getUriForFile(
            context,
            MediaStorage.fileProviderAuthority(context),
            apkFile
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, APK_MIME)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    internal fun normalizeVersion(raw: String): String {
        return raw.trim()
            .removePrefix("v")
            .removePrefix("V")
            .substringBefore('-')
            .trim()
    }

    /**
     * Semantic version comparator (e.g. "1.0.2" > "1.0.1", "1.1.0" > "1.0.9").
     */
    internal fun isNewerVersion(current: String, candidate: String): Boolean {
        val cNorm = normalizeVersion(current)
        val rNorm = normalizeVersion(candidate)
        if (rNorm.isBlank()) return false

        val cParts = cNorm.split('.').map { it.toIntOrNull() }
        val rParts = rNorm.split('.').map { it.toIntOrNull() }

        if (cParts.any { it == null } || rParts.any { it == null }) {
            return rNorm != cNorm
        }

        val maxLen = maxOf(cParts.size, rParts.size)
        for (i in 0 until maxLen) {
            val cv = cParts.getOrNull(i) ?: 0
            val rv = rParts.getOrNull(i) ?: 0
            if (rv > cv) return true
            if (rv < cv) return false
        }
        return false
    }

    fun formatBytesMb(bytes: Long): String {
        if (bytes <= 0L) return ""
        val mb = bytes / (1024.0 * 1024.0)
        return String.format(java.util.Locale.US, "%.1f MB", mb)
    }
}
