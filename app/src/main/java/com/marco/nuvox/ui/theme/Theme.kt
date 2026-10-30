package com.marco.nuvox.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val NuvoxColorScheme = darkColorScheme(
    primary = SpotifyGreen,
    onPrimary = Color.Black,
    background = BackgroundBlack,
    onBackground = TextPrimary,
    surface = SurfaceDark,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceElevated,
    onSurfaceVariant = TextSecondary,
    secondary = SpotifyGreenDark
)

@Composable
fun NuvoxTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = NuvoxColorScheme,
        typography = NuvoxTypography,
        content = content
    )
}