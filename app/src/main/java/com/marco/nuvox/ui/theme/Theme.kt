package com.marco.nuvox.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.marco.nuvox.data.AppSettings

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
    val accent = Color(AppSettings.accentColorHex).copy(alpha = 1f)
    val pureBlack = AppSettings.pureBlackAmoled
    val colors = remember(accent, pureBlack) {
        val foreground = accentForeground(accent)
        NuvoxColorScheme.copy(
            primary = accent,
            onPrimary = foreground,
            secondary = accent,
            onSecondary = foreground,
            surfaceTint = accent,
            background = if (pureBlack) Color.Black else BackgroundBlack,
            surface = if (pureBlack) Color.Black else SurfaceDark,
        )
    }
    MaterialTheme(
        colorScheme = colors,
        typography = NuvoxTypography,
        content = content
    )
}

internal fun accentForeground(accent: Color): Color =
    if (accent.luminance() >= 0.179f) Color.Black else Color.White
