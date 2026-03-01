package com.yaosamo.noise.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val DarkColors = darkColorScheme(
    background = NoiseBackground,
    surface = NoiseSurface,
    onBackground = NoiseText,
    onSurface = NoiseText,
    onSurfaceVariant = NoiseSubtle,
    primary = NoiseButton,
    onPrimary = NoiseButtonText
)

@Composable
fun NoiseTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColors,
        typography = AppTypography,
        content = content
    )
}
