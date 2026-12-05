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

// Renders every @Preview screen in both English and Japanese (including scrolled & tabbed states) to {workspace}/screenshots/{en,jp}.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreenPreviewScreenshotTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private data class ScreenshotSpec(
        val fileName: String,
        val content: @Composable () -> Unit
    )

    private val specs = listOf(
        ScreenshotSpec("01_today_dashboard.png") { TodayDashboardPreview() },
        ScreenshotSpec("02_today_setup_diagnostics.png") { TodaySetupDiagnosticsPreview() },
        ScreenshotSpec("03_history_day_heatmap_top.png") { HistoryDayHeatmapTopPreview() },
        ScreenshotSpec("04_history_day_sessions_bottom.png") { HistoryDaySessionsBottomPreview() },
        ScreenshotSpec("05_history_week_comparison.png") { HistoryWeekComparisonPreview() },
        ScreenshotSpec("06_history_month_comparison_top.png") { HistoryMonthComparisonTopPreview() },
        ScreenshotSpec("07_history_winrates_tab1_zone_spin.png") { HistoryWinRatesZoneSpinPreview() },
        ScreenshotSpec("08_history_winrates_tab2_serve_types.png") { HistoryWinRatesServeTypesPreview() },
        ScreenshotSpec("09_history_winrates_tab3_stroke_tiers.png") { HistoryWinRatesStrokeTiersPreview() },
        ScreenshotSpec("10_history_winrates_tab4_rally_length.png") { HistoryWinRatesRallyLengthPreview() },
        ScreenshotSpec("11_history_month_lists_bottom.png") { HistoryMonthListsBottomPreview() },
        ScreenshotSpec("12_match_detail_top.png") { MatchDetailTopPreview() },
        ScreenshotSpec("13_match_detail_bottom_winrates.png") { MatchDetailBottomWinRatesPreview() },
        ScreenshotSpec("14_free_practice_detail.png") { FreePracticeDetailPreview() },
        ScreenshotSpec("15_settings_modal.png") { SettingsModalPreview() },
        ScreenshotSpec("16_settings_confirm_delete_modal.png") { SettingsConfirmDeleteModalPreview() },
        ScreenshotSpec("17_winrate_help_modal_top.png") { WinRateHelpModalTopPreview() },
        ScreenshotSpec("18_winrate_help_modal_bottom.png") { WinRateHelpModalBottomPreview() },
        ScreenshotSpec("19_match_detail_opponent_pov.png") { MatchDetailOpponentPovPreview() },
        ScreenshotSpec("20_collection.png") { CollectionPreview() }
    )

    @Test
    @Config(sdk = [34], qualifiers = "en-w960dp-h600dp-land-night-xhdpi")
    fun captureEnglishScreenshots() {
        val prevLocale = Locale.getDefault()
        Locale.setDefault(Locale.US)
        try {
            captureAllSpecs(subDir = "en", previewFont = null)
        } finally {
            Locale.setDefault(prevLocale)
        }
    }

    @Test
    @Config(sdk = [34], qualifiers = "ja-w960dp-h600dp-land-night-xhdpi")
    fun captureJapaneseScreenshots() {
        val prevLocale = Locale.getDefault()
        Locale.setDefault(Locale.JAPAN)
        try {
            captureAllSpecs(subDir = "jp", previewFont = loadJapanesePreviewFontFamily())
        } finally {
            Locale.setDefault(prevLocale)
        }
    }

    private fun captureAllSpecs(subDir: String, previewFont: FontFamily?) {
        var activeIndex by mutableIntStateOf(0)
        composeRule.setContent {
            val spec = specs[activeIndex]
            key(spec.fileName) {
                CompositionLocalProvider(
                    LocalInlineModalOverlay provides true,
                    LocalPreviewFontFamily provides previewFont
                ) {
                    Box(modifier = Modifier.size(960.dp, 600.dp)) {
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
                if (targetView.width <= 0 || targetView.height <= 0) {
                    val widthSpec = View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
                    val heightSpec = View.MeasureSpec.makeMeasureSpec(1200, View.MeasureSpec.EXACTLY)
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
