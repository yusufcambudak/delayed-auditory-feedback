package com.example.daf.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DafColorScheme = darkColorScheme(
    primary = AccentCyan,
    onPrimary = Color.Black,
    secondary = AccentViolet,
    onSecondary = Color.White,
    tertiary = AccentAmber,
    background = BackgroundDeep,
    onBackground = TextPrimary,
    surface = SurfaceDark,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceElevated,
    onSurfaceVariant = TextSecondary,
    error = AccentRed,
)

@Composable
fun DafTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DafColorScheme,
        typography = DafTypography,
        content = content
    )
}
