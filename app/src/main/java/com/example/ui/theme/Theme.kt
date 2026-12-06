package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.model.AppThemePreset

private val SonicRadarShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(26.dp)
)

@Composable
fun SonicRadarTheme(
    themePreset: AppThemePreset = AppThemePreset.SLATE_SAGE,
    photoPrimaryArgb: Long = 0xFF88C0B4L,
    photoSecondaryArgb: Long = 0xFFD4B483L,
    photoSurfaceAlpha: Float = 0.78f,
    hasWallpaper: Boolean = false,
    content: @Composable () -> Unit
) {
    val (primary, secondary, bg, surfaceBase, surfaceVar) = when (themePreset) {
        AppThemePreset.SLATE_SAGE -> Tuple5(
            Color(0xFF88C0B4),
            Color(0xFFD4B483),
            Color(0xFF12151B),
            Color(0xFF1A1E26),
            Color(0xFF222833)
        )
        AppThemePreset.WARM_SAND -> Tuple5(
            Color(0xFFD4B483),
            Color(0xFF88C0B4),
            Color(0xFF161412),
            Color(0xFF201D1A),
            Color(0xFF2A2521)
        )
        AppThemePreset.LAVENDER_MIST -> Tuple5(
            Color(0xFFB3A7D6),
            Color(0xFF88C0B4),
            Color(0xFF13131A),
            Color(0xFF1C1C26),
            Color(0xFF252533)
        )
        AppThemePreset.FOREST_DUSK -> Tuple5(
            Color(0xFF8BC49E),
            Color(0xFFC9B28A),
            Color(0xFF111714),
            Color(0xFF18201C),
            Color(0xFF212B26)
        )
        AppThemePreset.CUSTOM_PHOTO -> Tuple5(
            Color(photoPrimaryArgb),
            Color(photoSecondaryArgb),
            Color(0xFF101318),
            Color(0xFF151921),
            Color(0xFF1E2430)
        )
    }

    val effectiveSurfaceAlpha = if (hasWallpaper) photoSurfaceAlpha.coerceIn(0.65f, 0.90f) else 1.0f
    val effectiveSurface = surfaceBase.copy(alpha = effectiveSurfaceAlpha)
    val effectiveSurfaceVariant = surfaceVar.copy(alpha = (effectiveSurfaceAlpha * 0.92f).coerceIn(0.60f, 1.0f))

    val colorScheme = darkColorScheme(
        primary = primary,
        onPrimary = bg,
        primaryContainer = primary.copy(alpha = 0.22f),
        onPrimaryContainer = primary,
        secondary = secondary,
        onSecondary = bg,
        secondaryContainer = secondary.copy(alpha = 0.22f),
        onSecondaryContainer = secondary,
        tertiary = SignalEmerald,
        onTertiary = bg,
        error = SignalCrimson,
        onError = bg,
        background = if (hasWallpaper) Color.Transparent else bg,
        onBackground = TextPrimary,
        surface = effectiveSurface,
        onSurface = TextPrimary,
        surfaceVariant = effectiveSurfaceVariant,
        onSurfaceVariant = TextSecondary,
        surfaceContainerHigh = ObsidianSurfaceHigh.copy(alpha = effectiveSurfaceAlpha),
        outline = ObsidianOutline,
        outlineVariant = ObsidianOutline.copy(alpha = 0.55f)
    )

    MaterialTheme(
        colorScheme = colorScheme,
        typography = SonicRadarTypography,
        shapes = SonicRadarShapes,
        content = content
    )
}

private data class Tuple5<A, B, C, D, E>(
    val first: A,
    val second: B,
    val third: C,
    val fourth: D,
    val fifth: E
)
