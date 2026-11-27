package com.ettcounter.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object EttColors {
    val Background = Color(0xFF0B1220)
    val Surface = Color(0xFF131D33)
    val SurfaceVariant = Color(0xFF1C2942)
    val Border = Color(0xFF2B3B5E)
    val Forehand = Color(0xFF22C55E)
    val Backhand = Color(0xFFF59E0B)
    val Middle = Color(0xFF38BDF8)
    val Topspin = Color(0xFF818CF8)
    val Chop = Color(0xFF2DD4BF)
    val Flat = Color(0xFF94A3B8)
    val Error = Color(0xFFEF4444)
    val Warning = Color(0xFFFBBF24)
    val TextPrimary = Color(0xFFF8FAFC)
    val TextSecondary = Color(0xFF94A3B8)
}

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

@Composable
fun EttCounterTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkScheme,
        content = content
    )
}
