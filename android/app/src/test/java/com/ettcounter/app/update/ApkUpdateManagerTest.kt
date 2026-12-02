package com.ettcounter.app.update

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.ettcounter.common.update.ApkUpdateManager
import com.ettcounter.common.update.AppUpdateRelease
import com.ettcounter.common.update.PackageReplacedReceiver
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import java.security.MessageDigest

// Robolectric tests for ApkUpdateManager download, SHA-256 verification, and post-install APK cleanup.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ApkUpdateManagerTest {

    private lateinit var context: Context
    private lateinit var server: MockWebServer
    private lateinit var manager: ApkUpdateManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        ApkUpdateManager.cleanupDownloadedApks(context)
        server = MockWebServer()
        server.start()
        manager = ApkUpdateManager(context)
    }

    @After
    fun tearDown() {
        ApkUpdateManager.cleanupDownloadedApks(context)
        server.shutdown()
    }

    @Test
    fun `downloadApk verifies sha256 and PackageReplacedReceiver deletes cached apk`() = runTest {
        val payload = "fake-apk-binary-payload-for-test".encodeToByteArray()
        val sha256 = MessageDigest.getInstance("SHA-256")
            .digest(payload)
            .joinToString("") { "%02x".format(it) }

        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(Buffer().write(payload))
        )

        val release = AppUpdateRelease(
            tag = "v1.0.2",
            versionName = "1.0.2",
            versionCode = 3L,
            apkName = "ETTCounter-android-v1.0.2.apk",
            downloadUrl = server.url("/ETTCounter-android-v1.0.2.apk").toString(),
            releaseUrl = "https://github.com/jinyongnan810/ETTCounter/releases/tag/v1.0.2",
            sha256 = sha256,
            sizeBytes = payload.size.toLong(),
            notes = null
        )

        var lastProgress = 0L
        val downloaded = manager.downloadApk(release) { bytes, _ ->
            lastProgress = bytes
        }

        assertTrue(downloaded.exists())
        assertEquals(payload.size.toLong(), downloaded.length())
        assertEquals(payload.size.toLong(), lastProgress)

        val installIntent = manager.buildInstallApkIntent(downloaded)
        assertEquals(Intent.ACTION_VIEW, installIntent.action)
        assertEquals("application/vnd.android.package-archive", installIntent.type)

        // Simulate Android firing MY_PACKAGE_REPLACED after installation completes.
        PackageReplacedReceiver().onReceive(context, Intent(Intent.ACTION_MY_PACKAGE_REPLACED))
        assertFalse(downloaded.exists())
        assertFalse(File(context.cacheDir, "updates").exists())
    }

    @Test
    fun `downloadApk deletes partial files when sha256 mismatches`() = runTest {
        val payload = "corrupted-apk-bytes".encodeToByteArray()
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(Buffer().write(payload))
        )

        val release = AppUpdateRelease(
            tag = "v1.0.2",
            versionName = "1.0.2",
            versionCode = 3L,
            apkName = "ETTCounter-android-v1.0.2.apk",
            downloadUrl = server.url("/ETTCounter-android-v1.0.2.apk").toString(),
            releaseUrl = "https://github.com/jinyongnan810/ETTCounter/releases/tag/v1.0.2",
            sha256 = "0000000000000000000000000000000000000000000000000000000000000000",
            sizeBytes = payload.size.toLong(),
            notes = null
        )

        var threw = false
        try {
            manager.downloadApk(release) { _, _ -> }
        } catch (_: IOException) {
            threw = true
        }

        assertTrue(threw)
        assertFalse(File(context.cacheDir, "updates").exists())
    }
}
