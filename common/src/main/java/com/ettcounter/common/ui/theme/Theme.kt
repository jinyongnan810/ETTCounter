package com.ettcounter.common.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily

// Optional font family override used by Compose previews/screenshot tests (e.g. CJK system fonts).
val LocalPreviewFontFamily = staticCompositionLocalOf<FontFamily?> { null }

// Color palette tokens used across the dark-mode ETT Counter interface.
object EttColors {
    // Primary window background color.
    val Background = Color(0xFF0B1220)
    // Elevated card and top bar surface color.
    val Surface = Color(0xFF131D33)
    // Secondary card, pill, and row background color.
    val SurfaceVariant = Color(0xFF1C2942)
    // Elevated spatial modal container surface color.
    val ModalSurface = Color(0xFF162238)
    // Subtle translucent rim border for spatial modals and tooltips.
    val GlassBorder = Color(0x24FFFFFF)
    // Subtle border stroke color for cards and pills.
    val Border = Color(0xFF2B3B5E)
    // Accent color representing forehand shots and positive status.
    val Forehand = Color(0xFF22C55E)
    // Accent color representing backhand shots.
    val Backhand = Color(0xFFF59E0B)
    // Accent color representing middle-zone shots and active UI highlights.
    val Middle = Color(0xFF38BDF8)
    // Accent color representing topspin shots.
    val Topspin = Color(0xFF818CF8)
    // Accent color representing chop/backspin shots.
    val Chop = Color(0xFF2DD4BF)
    // Accent color representing flat shots.
    val Flat = Color(0xFF94A3B8)
    // Semantic error and destructive action color.
    val Error = Color(0xFFEF4444)
    // Semantic warning color for setup diagnostics and missing logs.
    val Warning = Color(0xFFFBBF24)
    // High-contrast primary text color on dark surfaces.
    val TextPrimary = Color(0xFFF8FAFC)
    // Muted secondary text color for labels and subtitles.
    val TextSecondary = Color(0xFF94A3B8)
}

// Material 3 dark color scheme configured with EttColors tokens.
private val DarkScheme = darkColorScheme(
    primary = EttColors.Forehand,
    onPrimary = Color(0xFF052E16),
    secondary = EttColors.Backhand,
    onSecondary = Color(0xFF451A03),
    tertiary = EttColors.Middle,
    background = EttColors.Background,
    onBackground = EttColors.TextPrimary,
    surface = EttColors.Surface,
    onSurface = EttColors.TextPrimary,
    surfaceVariant = EttColors.SurfaceVariant,
    onSurfaceVariant = EttColors.TextSecondary,
    error = EttColors.Error
)

// Root MaterialTheme wrapper applying the app's dark color palette.
@Composable
fun EttCounterTheme(content: @Composable () -> Unit) {
    val previewFont = LocalPreviewFontFamily.current
    val baseTypography = MaterialTheme.typography
    val effectiveTypography = if (previewFont != null) {
        Typography(
            displayLarge = baseTypography.displayLarge.copy(fontFamily = previewFont),
            displayMedium = baseTypography.displayMedium.copy(fontFamily = previewFont),
            displaySmall = baseTypography.displaySmall.copy(fontFamily = previewFont),
            headlineLarge = baseTypography.headlineLarge.copy(fontFamily = previewFont),
            headlineMedium = baseTypography.headlineMedium.copy(fontFamily = previewFont),
            headlineSmall = baseTypography.headlineSmall.copy(fontFamily = previewFont),
            titleLarge = baseTypography.titleLarge.copy(fontFamily = previewFont),
            titleMedium = baseTypography.titleMedium.copy(fontFamily = previewFont),
            titleSmall = baseTypography.titleSmall.copy(fontFamily = previewFont),
            bodyLarge = baseTypography.bodyLarge.copy(fontFamily = previewFont),
            bodyMedium = baseTypography.bodyMedium.copy(fontFamily = previewFont),
            bodySmall = baseTypography.bodySmall.copy(fontFamily = previewFont),
            labelLarge = baseTypography.labelLarge.copy(fontFamily = previewFont),
            labelMedium = baseTypography.labelMedium.copy(fontFamily = previewFont),
            labelSmall = baseTypography.labelSmall.copy(fontFamily = previewFont)
        )
    } else {
        baseTypography
    }

    MaterialTheme(
        colorScheme = DarkScheme,
        typography = effectiveTypography,
        content = content
    )
}
