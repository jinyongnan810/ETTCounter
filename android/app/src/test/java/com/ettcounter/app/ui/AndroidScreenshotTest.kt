package com.ettcounter.app.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ettcounter.common.ui.components.LocalInlineModalOverlay
import com.ettcounter.common.ui.theme.LocalPreviewFontFamily
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

// Renders Android phone, foldable, and tablet @Preview screens in both EN and JP to {workspace}/screenshots/{en,jp}.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AndroidScreenshotTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private data class ScreenshotSpec(
        val fileName: String,
        val content: @Composable () -> Unit
    )

    private val phoneSpecs = listOf(
        ScreenshotSpec("01_phone_ip_setup.png") { PhoneIpSetupPreview() },
        ScreenshotSpec("02_phone_today_dashboard.png") { PhoneTodayDashboardPreview() },
        ScreenshotSpec("03_phone_unreachable_diagnostics.png") { PhoneUnreachableDiagnosticsPreview() },
        ScreenshotSpec("04_phone_history_day.png") { PhoneHistoryDayPreview() },
        ScreenshotSpec("05_phone_match_detail.png") { PhoneMatchDetailPreview() },
        ScreenshotSpec("06_phone_settings_modal.png") { PhoneSettingsModalPreview() },
        ScreenshotSpec("09_phone_collection.png") { PhoneCollectionPreview() }
    )

    private val foldableSpecs = listOf(
        ScreenshotSpec("07_foldable_today_dashboard.png") { FoldableTodayDashboardPreview() }
    )

    private val tabletSpecs = listOf(
        ScreenshotSpec("08_tablet_master_detail_match.png") { TabletMasterDetailMatchPreview() }
    )

    @Test
    @Config(sdk = [34], qualifiers = "en-w412dp-h915dp-port-night-xhdpi")
    fun capturePhoneScreenshotsEn() = runWithLocale(Locale.US, "en", 412.dp, 915.dp, null, phoneSpecs)

    @Test
    @Config(sdk = [34], qualifiers = "ja-w412dp-h915dp-port-night-xhdpi")
    fun capturePhoneScreenshotsJp() = runWithLocale(Locale.JAPAN, "jp", 412.dp, 915.dp, loadJapanesePreviewFontFamily(), phoneSpecs)

    @Test
    @Config(sdk = [34], qualifiers = "en-w700dp-h840dp-port-night-xhdpi")
    fun captureFoldableScreenshotsEn() = runWithLocale(Locale.US, "en", 700.dp, 840.dp, null, foldableSpecs)

    @Test
    @Config(sdk = [34], qualifiers = "ja-w700dp-h840dp-port-night-xhdpi")
    fun captureFoldableScreenshotsJp() = runWithLocale(Locale.JAPAN, "jp", 700.dp, 840.dp, loadJapanesePreviewFontFamily(), foldableSpecs)

    @Test
    @Config(sdk = [34], qualifiers = "en-w1280dp-h800dp-land-night-xhdpi")
    fun captureTabletScreenshotsEn() = runWithLocale(Locale.US, "en", 1280.dp, 800.dp, null, tabletSpecs)

    @Test
    @Config(sdk = [34], qualifiers = "ja-w1280dp-h800dp-land-night-xhdpi")
    fun captureTabletScreenshotsJp() = runWithLocale(Locale.JAPAN, "jp", 1280.dp, 800.dp, loadJapanesePreviewFontFamily(), tabletSpecs)

    private fun runWithLocale(
        locale: Locale,
        subDir: String,
        widthDp: Dp,
        heightDp: Dp,
        previewFont: FontFamily?,
        specs: List<ScreenshotSpec>
    ) {
        val prevLocale = Locale.getDefault()
        Locale.setDefault(locale)
        try {
            captureSpecs(subDir, widthDp, heightDp, previewFont, specs)
        } finally {
            Locale.setDefault(prevLocale)
        }
    }

    private fun captureSpecs(
        subDir: String,
        widthDp: Dp,
        heightDp: Dp,
        previewFont: FontFamily?,
        specs: List<ScreenshotSpec>
    ) {
        var activeIndex by mutableIntStateOf(0)
        composeRule.setContent {
            val spec = specs[activeIndex]
            key(spec.fileName) {
                CompositionLocalProvider(
                    LocalInlineModalOverlay provides true,
                    LocalPreviewFontFamily provides previewFont
                ) {
                    Box(modifier = Modifier.size(widthDp, heightDp)) {
                        spec.content()
                    }
                }
            }
        }

        val rootDir = File(System.getProperty("screenshots.dir") ?: "screenshots")
        val outDir = File(rootDir, subDir)
        outDir.mkdirs()

        specs.forEachIndexed { index, spec ->
            composeRule.runOnIdle { activeIndex = index }
            composeRule.waitForIdle()
            composeRule.mainClock.advanceTimeBy(350)
            composeRule.waitForIdle()

            var outFile: File? = null
            composeRule.runOnIdle {
                val contentView = composeRule.activity.findViewById<ViewGroup>(android.R.id.content)
                val targetView = contentView.getChildAt(0)
                val density = composeRule.activity.resources.displayMetrics.density
                val expectedW = (widthDp.value * density).toInt().coerceAtLeast(1)
                val expectedH = (heightDp.value * density).toInt().coerceAtLeast(1)
                if (targetView.width != expectedW || targetView.height != expectedH) {
                    val widthSpec = View.MeasureSpec.makeMeasureSpec(expectedW, View.MeasureSpec.EXACTLY)
                    val heightSpec = View.MeasureSpec.makeMeasureSpec(expectedH, View.MeasureSpec.EXACTLY)
                    targetView.measure(widthSpec, heightSpec)
                    targetView.layout(0, 0, targetView.measuredWidth, targetView.measuredHeight)
                }
                val width = targetView.width.coerceAtLeast(1)
                val height = targetView.height.coerceAtLeast(1)
                val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                targetView.draw(canvas)

                val targetFile = File(outDir, spec.fileName)
                FileOutputStream(targetFile).use { stream ->
                    assertTrue(
                        "Failed to compress $subDir/${spec.fileName}",
                        bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
                    )
                }
                bitmap.recycle()
                outFile = targetFile
            }

            val saved = requireNotNull(outFile)
            assertTrue("Screenshot file missing: ${saved.absolutePath}", saved.exists())
            assertTrue(
                "Screenshot file unexpectedly small (${saved.length()} bytes): ${saved.absolutePath}",
                saved.length() > 10_000L
            )
        }
    }

    private fun loadJapanesePreviewFontFamily(): FontFamily? {
        val candidates = listOf(
            File("/Library/Fonts/Arial Unicode.ttf"),
            File("/System/Library/Fonts/Supplemental/Arial Unicode.ttf")
        )
        val fontFile = candidates.firstOrNull { it.exists() } ?: return null
        return FontFamily(
            Font(fontFile, FontWeight.Normal),
            Font(fontFile, FontWeight.Medium),
            Font(fontFile, FontWeight.SemiBold),
            Font(fontFile, FontWeight.Bold),
            Font(fontFile, FontWeight.ExtraBold)
        )
    }
}
