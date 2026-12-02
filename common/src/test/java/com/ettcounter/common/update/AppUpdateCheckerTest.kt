package com.ettcounter.common.update

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

// Unit tests for VersionComparator and AppUpdateChecker (latest.json + /releases/latest redirect fallback).
class AppUpdateCheckerTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `version comparison handles semver and multi-digit minor patch`() {
        assertTrue(VersionComparator.compare("v1.0.2", "1.0.1") > 0)
        assertTrue(VersionComparator.compare("1.0.10", "1.0.9") > 0)
        assertTrue(VersionComparator.compare("1.1.0", "1.0.99") > 0)
        assertEquals(0, VersionComparator.compare("v1.0.1", "1.0.1"))
        assertTrue(VersionComparator.compare("1.0.1", "1.0.2") < 0)
    }

    @Test
    fun `isNewerRelease checks versionName first then versionCode`() {
        val sameNameHigherCode = AppUpdateRelease(
            tag = "v1.0.1",
            versionName = "1.0.1",
            versionCode = 3L,
            apkName = "ETTCounter-android-v1.0.1.apk",
            downloadUrl = "https://example.com/app.apk",
            releaseUrl = "https://example.com/tag/v1.0.1",
            sha256 = null,
            sizeBytes = null,
            notes = null
        )
        assertTrue(VersionComparator.isNewerRelease("1.0.1", 2L, sameNameHigherCode))
        assertFalse(VersionComparator.isNewerRelease("1.0.1", 3L, sameNameHigherCode))
        assertFalse(VersionComparator.isNewerRelease("1.0.2", 2L, sameNameHigherCode))
    }

    @Test
    fun `fetchLatestRelease parses latest json for android and metaquest`() {
        val json = """
            {
              "tag": "v1.0.2",
              "version": "1.0.2",
              "releaseUrl": "https://github.com/jinyongnan810/ETTCounter/releases/tag/v1.0.2",
              "notes": "Bug fixes and improvements",
              "android": {
                "versionCode": 3,
                "versionName": "1.0.2",
                "apkName": "ETTCounter-android-v1.0.2.apk",
                "url": "https://github.com/jinyongnan810/ETTCounter/releases/download/v1.0.2/ETTCounter-android-v1.0.2.apk",
                "sha256": "abcd1234",
                "sizeBytes": 123456
              },
              "metaquest": {
                "versionCode": 3,
                "versionName": "1.0.2",
                "apkName": "ETTCounter-metaquest-v1.0.2.apk",
                "url": "https://github.com/jinyongnan810/ETTCounter/releases/download/v1.0.2/ETTCounter-metaquest-v1.0.2.apk",
                "sha256": "ef567890",
                "sizeBytes": 234567
              }
            }
        """.trimIndent()
        server.enqueue(MockResponse().setResponseCode(200).setBody(json))
        server.enqueue(MockResponse().setResponseCode(200).setBody(json))

        val checker = AppUpdateChecker(
            latestJsonUrl = server.url("/releases/latest/download/latest.json").toString(),
            releasesLatestUrl = server.url("/releases/latest").toString(),
            releaseBaseUrl = server.url("/releases").toString()
        )

        val androidResult = checker.fetchLatestRelease(AppPlatform.ANDROID)
        assertTrue(androidResult is AppUpdateCheckResult.Success)
        val androidRelease = (androidResult as AppUpdateCheckResult.Success).release
        assertEquals("v1.0.2", androidRelease.tag)
        assertEquals("1.0.2", androidRelease.versionName)
        assertEquals(3L, androidRelease.versionCode)
        assertEquals("ETTCounter-android-v1.0.2.apk", androidRelease.apkName)
        assertEquals("abcd1234", androidRelease.sha256)
        assertEquals(123456L, androidRelease.sizeBytes)
        assertEquals("Bug fixes and improvements", androidRelease.notes)

        val questResult = checker.fetchLatestRelease(AppPlatform.METAQUEST)
        assertTrue(questResult is AppUpdateCheckResult.Success)
        val questRelease = (questResult as AppUpdateCheckResult.Success).release
        assertEquals("ETTCounter-metaquest-v1.0.2.apk", questRelease.apkName)
        assertEquals("ef567890", questRelease.sha256)
        assertEquals(234567L, questRelease.sizeBytes)
    }

    @Test
    fun `fetchLatestRelease falls back to releases latest redirect when latest json is 404`() {
        server.enqueue(MockResponse().setResponseCode(404))
        server.enqueue(
            MockResponse()
                .setResponseCode(302)
                .addHeader("Location", "https://github.com/jinyongnan810/ETTCounter/releases/tag/v1.0.5")
        )

        val base = server.url("/releases").toString()
        val checker = AppUpdateChecker(
            latestJsonUrl = "$base/latest/download/latest.json",
            releasesLatestUrl = "$base/latest",
            releaseBaseUrl = base
        )

        val result = checker.fetchLatestRelease(AppPlatform.METAQUEST)
        assertTrue(result is AppUpdateCheckResult.Success)
        val release = (result as AppUpdateCheckResult.Success).release
        assertEquals("v1.0.5", release.tag)
        assertEquals("1.0.5", release.versionName)
        assertNull(release.versionCode)
        assertEquals("$base/download/v1.0.5/ETTCounter-metaquest-v1.0.5.apk", release.downloadUrl)
        assertEquals("$base/tag/v1.0.5", release.releaseUrl)
    }
}
