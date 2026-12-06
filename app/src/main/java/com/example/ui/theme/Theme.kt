package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val SonicRadarDarkColorScheme = darkColorScheme(
    primary = ElectricCyan,
    onPrimary = ObsidianBg,
    primaryContainer = ElectricCyanDim.copy(alpha = 0.28f),
    onPrimaryContainer = ElectricCyan,
    secondary = StudioAmber,
    onSecondary = ObsidianBg,
    secondaryContainer = StudioAmberDim.copy(alpha = 0.3f),
    onSecondaryContainer = StudioAmber,
    tertiary = SignalEmerald,
    onTertiary = ObsidianBg,
    error = SignalCrimson,
    onError = ObsidianBg,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = ObsidianSurface,
    onSurface = TextPrimary,
    surfaceVariant = ObsidianSurfaceVariant,
    onSurfaceVariant = TextSecondary,
    surfaceContainerHigh = ObsidianSurfaceHigh,
    outline = ObsidianOutline,
    outlineVariant = ObsidianOutline.copy(alpha = 0.5f)
)

private val SonicRadarShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(26.dp)
)

@Composable
fun SonicRadarTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = SonicRadarDarkColorScheme,
        typography = SonicRadarTypography,
        shapes = SonicRadarShapes,
        content = content
    )
}
