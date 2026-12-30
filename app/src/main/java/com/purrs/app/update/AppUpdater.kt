package com.purrs.app.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import com.purrs.app.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

data class UpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class UpToDate(val currentVersion: String) : UpdateState
    data class Available(val info: UpdateInfo) : UpdateState
    data class Downloading(
        val info: UpdateInfo,
        val progress: Float, // 0f..1f, or -1f when total size unknown
        val downloadedBytes: Long,
        val totalBytes: Long,
    ) : UpdateState
    data class ReadyToInstall(val info: UpdateInfo, val apkFile: File) : UpdateState
    data class Error(val message: String, val info: UpdateInfo? = null) : UpdateState
}

enum class InstallLaunchResult {
    LAUNCHED_INSTALLER,
    NEEDS_PERMISSION_SETTINGS,
}

class AppUpdater(
    private val context: Context,
    private val httpClient: OkHttpClient,
) {
    private val updatesDir: File
        get() = File(context.cacheDir, "updates").apply { mkdirs() }

    suspend fun checkForUpdate(
        manifestUrl: String = BuildConfig.UPDATE_MANIFEST_URL,
    ): Result<UpdateInfo?> = withContext(Dispatchers.IO) {
        try {
            val cleanUrl = manifestUrl.trim()
            if (cleanUrl.isEmpty() || (!cleanUrl.startsWith("https://") && !cleanUrl.startsWith("http://"))) {
                throw IOException("Update server URL is not configured.")
            }

            val req = Request.Builder()
                .url(cleanUrl)
                .header("Cache-Control", "no-cache")
                .header("Accept", "application/json")
                .get()
                .build()

            val info = httpClient.newCall(req).execute().use { res ->
                val raw = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    throw IOException("HTTP ${res.code}: Unable to fetch latest.json")
                }
                val json = JSONObject(raw)
                val remoteCode = json.optInt("versionCode", 0)
                val remoteName = json.optString("versionName", "").ifEmpty { "1.0.$remoteCode" }
                val apkUrl = json.optString("apkUrl", "").trim()
                if (remoteCode <= 0 || apkUrl.isEmpty()) {
                    throw IOException("Invalid latest.json manifest")
                }

                if (remoteCode > BuildConfig.VERSION_CODE) {
                    UpdateInfo(
                        versionCode = remoteCode,
                        versionName = remoteName,
                        apkUrl = apkUrl,
                    )
                } else {
                    null
                }
            }
            Result.success(info)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }

    suspend fun downloadApk(
        info: UpdateInfo,
        onProgress: (progress: Float, downloadedBytes: Long, totalBytes: Long) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            val dir = updatesDir
            // Remove stale cached APKs
            dir.listFiles()?.forEach { runCatching { it.delete() } }

            val target = File(dir, "purrs-v${info.versionCode}.apk")
            val tmp = File(dir, "${target.name}.tmp")

            val req = Request.Builder()
                .url(info.apkUrl)
                .header("Cache-Control", "no-store")
                .get()
                .build()

            val file = httpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) {
                    throw IOException("HTTP ${res.code}: APK download failed")
                }
                val body = res.body ?: throw IOException("Empty APK response body")
                val totalBytes = body.contentLength()
                var downloaded = 0L
                var lastEmitAt = 0L

                body.byteStream().use { input ->
                    FileOutputStream(tmp).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloaded += read

                            val now = System.currentTimeMillis()
                            if (now - lastEmitAt >= 80L || (totalBytes > 0L && downloaded >= totalBytes)) {
                                lastEmitAt = now
                                val frac = if (totalBytes > 0L) {
                                    (downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                                } else {
                                    -1f
                                }
                                onProgress(frac, downloaded, totalBytes)
                            }
                        }
                        output.flush()
                    }
                }

                if (downloaded <= 0L) {
                    runCatching { tmp.delete() }
                    throw IOException("Downloaded APK is empty")
                }
                if (!tmp.renameTo(target)) {
                    tmp.copyTo(target, overwrite = true)
                    tmp.delete()
                }
                onProgress(1f, downloaded, if (totalBytes > 0L) totalBytes else downloaded)
                target
            }
            Result.success(file)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }

    fun launchInstaller(apkFile: File): Result<InstallLaunchResult> = runCatching {
        if (!apkFile.exists() || apkFile.length() <= 0L) {
            throw IOException("APK file missing")
        }

        if (!context.packageManager.canRequestPackageInstalls()) {
            val settingsIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(settingsIntent)
            return@runCatching InstallLaunchResult.NEEDS_PERMISSION_SETTINGS
        }

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile,
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(installIntent)
        InstallLaunchResult.LAUNCHED_INSTALLER
    }
}
