package com.ettcounter.common.update

import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

// Target Android distribution artifact matching GitHub Release APK filenames.
enum class AppPlatform(val assetKey: String) {
    ANDROID("android"),
    METAQUEST("metaquest")
}

// Parsed metadata for the latest GitHub Release targeting the current platform.
data class AppUpdateRelease(
    val tag: String,
    val versionName: String,
    val versionCode: Long?,
    val apkName: String,
    val downloadUrl: String,
    val releaseUrl: String,
    val sha256: String?,
    val sizeBytes: Long?,
    val notes: String?
)

// Result of checking GitHub Releases for a newer version.
sealed interface AppUpdateCheckResult {
    data class Success(val release: AppUpdateRelease) : AppUpdateCheckResult
    data class Failure(val message: String) : AppUpdateCheckResult
}

// Semantic version parser and comparator for release tags and versionName strings.
object VersionComparator {

    private val semverRegex = Regex("""v?(\d+)(?:\.(\d+))?(?:\.(\d+))?.*""", RegexOption.IGNORE_CASE)

    /** Normalizes a tag or version string (e.g. "v1.0.2" -> "1.0.2"). */
    fun normalize(raw: String): String {
        val trimmed = raw.trim()
        return if (trimmed.startsWith("v", ignoreCase = true) && trimmed.length > 1 && trimmed[1].isDigit()) {
            trimmed.substring(1)
        } else {
            trimmed
        }
    }

    /** Compares two dotted numeric versions; returns >0 if [candidate] is newer than [current]. */
    fun compare(candidate: String, current: String): Int {
        val a = parseParts(candidate)
        val b = parseParts(current)
        if (a != null && b != null) {
            for (i in 0 until 3) {
                val diff = a[i].compareTo(b[i])
                if (diff != 0) return diff
            }
            return 0
        }
        return normalize(candidate).compareTo(normalize(current))
    }

    /** Returns true when [release] represents a newer build than the installed app. */
    fun isNewerRelease(
        currentVersionName: String,
        currentVersionCode: Long,
        release: AppUpdateRelease
    ): Boolean {
        val nameCmp = compare(release.versionName, currentVersionName)
        if (nameCmp > 0) return true
        if (nameCmp < 0) return false
        val remoteCode = release.versionCode
        return remoteCode != null && remoteCode > currentVersionCode
    }

    private fun parseParts(raw: String): List<Int>? {
        val match = semverRegex.matchEntire(raw.trim()) ?: return null
        val major = match.groupValues[1].toIntOrNull() ?: return null
        val minor = match.groupValues[2].ifEmpty { "0" }.toIntOrNull() ?: 0
        val patch = match.groupValues[3].ifEmpty { "0" }.toIntOrNull() ?: 0
        return listOf(major, minor, patch)
    }
}

// Checks GitHub Releases for the latest APK without hitting the rate-limited REST API.
class AppUpdateChecker(
    private val client: OkHttpClient = defaultClient(),
    private val latestJsonUrl: String = DEFAULT_LATEST_JSON_URL,
    private val releasesLatestUrl: String = DEFAULT_RELEASES_LATEST_URL,
    private val releaseBaseUrl: String = DEFAULT_RELEASE_BASE_URL
) {

    /** Fetches the latest release metadata for [platform], falling back to the /releases/latest redirect. */
    fun fetchLatestRelease(platform: AppPlatform): AppUpdateCheckResult {
        return try {
            val manifestResult = fetchFromLatestJson(platform)
            if (manifestResult != null) {
                AppUpdateCheckResult.Success(manifestResult)
            } else {
                val redirectRelease = fetchFromLatestRedirect(platform)
                if (redirectRelease != null) {
                    AppUpdateCheckResult.Success(redirectRelease)
                } else {
                    AppUpdateCheckResult.Failure("No release found")
                }
            }
        } catch (e: IOException) {
            AppUpdateCheckResult.Failure(e.message ?: "Network error")
        } catch (e: Exception) {
            AppUpdateCheckResult.Failure(e.message ?: "Failed to check updates")
        }
    }

    private fun fetchFromLatestJson(platform: AppPlatform): AppUpdateRelease? {
        val request = Request.Builder()
            .url(latestJsonUrl)
            .get()
            .build()
        client.newCall(request).execute().use { response ->
            if (response.code == 404) return null
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code}")
            }
            val body = response.body?.string()?.trim().orEmpty()
            if (body.isEmpty()) return null
            return parseLatestJson(body, platform)
        }
    }

    private fun fetchFromLatestRedirect(platform: AppPlatform): AppUpdateRelease? {
        val noRedirectClient = client.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
        val request = Request.Builder()
            .url(releasesLatestUrl)
            .head()
            .build()
        val location = noRedirectClient.newCall(request).execute().use { response ->
            if (response.code == 405) null else response.header("Location").orEmpty()
        } ?: noRedirectClient.newCall(
            Request.Builder().url(releasesLatestUrl).get().build()
        ).execute().use { response ->
            response.header("Location").orEmpty()
        }
        val tag = parseTagFromLocation(location) ?: return null
        val version = VersionComparator.normalize(tag)
        val apkName = "ETTCounter-${platform.assetKey}-$tag.apk"
        val trimmedBase = releaseBaseUrl.trimEnd('/')
        return AppUpdateRelease(
            tag = tag,
            versionName = version,
            versionCode = null,
            apkName = apkName,
            downloadUrl = "$trimmedBase/download/$tag/$apkName",
            releaseUrl = "$trimmedBase/tag/$tag",
            sha256 = null,
            sizeBytes = null,
            notes = null
        )
    }

    internal fun parseLatestJson(jsonText: String, platform: AppPlatform): AppUpdateRelease? {
        val root = JSONObject(jsonText)
        val tag = root.optString("tag").trim()
        val rootVersion = VersionComparator.normalize(root.optString("version", tag))
        if (tag.isBlank() && rootVersion.isBlank()) return null

        val resolvedTag = tag.ifBlank { "v$rootVersion" }
        val platformObj = root.optJSONObject(platform.assetKey)
        val versionName = VersionComparator.normalize(
            platformObj?.optString("versionName")?.takeIf { it.isNotBlank() } ?: rootVersion
        )
        val versionCode = if (platformObj != null && platformObj.has("versionCode") && !platformObj.isNull("versionCode")) {
            platformObj.optLong("versionCode").takeIf { it > 0L }
        } else {
            null
        }
        val defaultApkName = "ETTCounter-${platform.assetKey}-$resolvedTag.apk"
        val apkName = platformObj?.optString("apkName")?.takeIf { it.isNotBlank() } ?: defaultApkName
        val trimmedBase = releaseBaseUrl.trimEnd('/')
        val downloadUrl = platformObj?.optString("url")?.takeIf { it.isNotBlank() }
            ?: "$trimmedBase/download/$resolvedTag/$apkName"
        val releaseUrl = root.optString("releaseUrl").takeIf { it.isNotBlank() }
            ?: "$trimmedBase/tag/$resolvedTag"
        val sha256 = platformObj?.optString("sha256")?.takeIf { it.isNotBlank() }
        val sizeBytes = if (platformObj != null && platformObj.has("sizeBytes") && !platformObj.isNull("sizeBytes")) {
            platformObj.optLong("sizeBytes").takeIf { it > 0L }
        } else {
            null
        }
        val notes = root.optString("notes").takeIf { it.isNotBlank() }

        return AppUpdateRelease(
            tag = resolvedTag,
            versionName = versionName,
            versionCode = versionCode,
            apkName = apkName,
            downloadUrl = downloadUrl,
            releaseUrl = releaseUrl,
            sha256 = sha256,
            sizeBytes = sizeBytes,
            notes = notes
        )
    }

    companion object {
        const val REPO_SLUG = "jinyongnan810/ETTCounter"
        const val DEFAULT_RELEASE_BASE_URL = "https://github.com/$REPO_SLUG/releases"
        const val DEFAULT_RELEASES_LATEST_URL = "$DEFAULT_RELEASE_BASE_URL/latest"
        const val DEFAULT_LATEST_JSON_URL = "$DEFAULT_RELEASE_BASE_URL/latest/download/latest.json"

        internal fun parseTagFromLocation(location: String): String? {
            if (location.isBlank()) return null
            val marker = "/releases/tag/"
            val idx = location.indexOf(marker)
            if (idx < 0) return null
            val rawTag = location.substring(idx + marker.length)
                .substringBefore('?')
                .substringBefore('#')
                .trimEnd('/')
                .trim()
            return rawTag.takeIf { it.isNotEmpty() }
        }

        private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }
}
