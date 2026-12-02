package com.ettcounter.common.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

// Downloads release APKs into app cache, verifies SHA-256, launches the system installer, and cleans up cached APKs.
class ApkUpdateManager(
    private val context: Context,
    private val client: OkHttpClient = defaultDownloadClient()
) {

    /** Returns the installed (versionName, versionCode) from PackageManager. */
    fun getInstalledVersion(): Pair<String, Long> {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        val versionName = info.versionName ?: "0.0.0"
        val versionCode = PackageInfoCompat.getLongVersionCode(info)
        return versionName to versionCode
    }

    /** Returns true when Android allows this app to launch the APK package installer. */
    fun canRequestPackageInstalls(): Boolean {
        return runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
    }

    /** Builds the system Settings intent for granting "Install unknown apps" permission. */
    fun buildInstallPermissionIntent(): Intent {
        return Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /** Builds the system package installer intent backed by FileProvider for [apkFile]. */
    fun buildInstallApkIntent(apkFile: File): Intent {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, APK_MIME_TYPE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    /** Removes any downloaded or partial APK files from cache. */
    fun cleanupDownloadedApks() {
        cleanupDownloadedApks(context)
    }

    /** Downloads the APK for [release] into cacheDir/updates, verifies SHA-256 if provided, and returns the File. */
    suspend fun downloadApk(
        release: AppUpdateRelease,
        onProgress: (downloadedBytes: Long, totalBytes: Long?) -> Unit
    ): File {
        cleanupDownloadedApks()
        val updatesDir = updatesDir(context)
        if (!updatesDir.exists() && !updatesDir.mkdirs()) {
            throw IOException("Unable to create update cache directory")
        }

        val partFile = File(updatesDir, "$UPDATE_APK_FILENAME.part")
        val targetFile = File(updatesDir, UPDATE_APK_FILENAME)

        val request = Request.Builder()
            .url(release.downloadUrl)
            .get()
            .build()
        val call = client.newCall(request)

        try {
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("Download failed (HTTP ${response.code})")
                }
                val body = response.body ?: throw IOException("Empty APK response")
                val totalBytes = body.contentLength().takeIf { it > 0L } ?: release.sizeBytes
                val digest = MessageDigest.getInstance("SHA-256")
                var downloadedBytes = 0L
                var lastProgressAt = 0L

                onProgress(0L, totalBytes)
                body.byteStream().use { input ->
                    FileOutputStream(partFile).use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            downloadedBytes += read
                            val now = System.currentTimeMillis()
                            if (now - lastProgressAt >= PROGRESS_INTERVAL_MS ||
                                (totalBytes != null && downloadedBytes >= totalBytes)
                            ) {
                                lastProgressAt = now
                                onProgress(downloadedBytes, totalBytes)
                            }
                        }
                        output.flush()
                    }
                }

                val expectedSha = release.sha256?.trim()?.lowercase()
                if (!expectedSha.isNullOrEmpty()) {
                    val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
                    if (actualSha != expectedSha) {
                        throw IOException("APK checksum verification failed")
                    }
                }

                if (targetFile.exists()) {
                    targetFile.delete()
                }
                if (!partFile.renameTo(targetFile)) {
                    partFile.copyTo(targetFile, overwrite = true)
                    partFile.delete()
                }
                onProgress(downloadedBytes, totalBytes ?: downloadedBytes)
                return targetFile
            }
        } catch (ce: CancellationException) {
            call.cancel()
            cleanupDownloadedApks()
            throw ce
        } catch (e: Exception) {
            call.cancel()
            cleanupDownloadedApks()
            throw e
        }
    }

    companion object {
        private const val UPDATES_DIR_NAME = "updates"
        private const val UPDATE_APK_FILENAME = "ETTCounter-update.apk"
        private const val APK_MIME_TYPE = "application/vnd.android.package-archive"
        private const val DEFAULT_BUFFER_SIZE = 32 * 1024
        private const val PROGRESS_INTERVAL_MS = 100L

        internal fun updatesDir(context: Context): File = File(context.cacheDir, UPDATES_DIR_NAME)

        /** Deletes any cached update APKs or temporary download files. */
        fun cleanupDownloadedApks(context: Context) {
            runCatching {
                val dir = updatesDir(context)
                if (dir.exists()) {
                    dir.deleteRecursively()
                }
            }
        }

        private fun defaultDownloadClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }
}
