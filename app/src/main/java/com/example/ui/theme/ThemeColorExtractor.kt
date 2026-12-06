package com.example.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.core.graphics.ColorUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min

data class ExtractedPhotoTheme(
    val wallpaperPath: String,
    val primaryArgb: Long,
    val secondaryArgb: Long,
    val recommendedScrimAlpha: Float,
    val recommendedSurfaceAlpha: Float
)

object ThemeColorExtractor {

    private const val WALLPAPER_FILENAME = "emp_custom_wallpaper.jpg"

    suspend fun saveAndExtractFromUri(
        context: Context,
        sourceUri: Uri
    ): ExtractedPhotoTheme? = withContext(Dispatchers.IO) {
        val rawStream = context.contentResolver.openInputStream(sourceUri) ?: return@withContext null
        val original = rawStream.use { BitmapFactory.decodeStream(it) } ?: return@withContext null

        val maxDim = 1440
        val scale = min(
            maxDim.toFloat() / original.width.coerceAtLeast(1),
            maxDim.toFloat() / original.height.coerceAtLeast(1)
        ).coerceAtMost(1f)

        val scaled = if (scale < 0.99f) {
            Bitmap.createScaledBitmap(
                original,
                (original.width * scale).toInt().coerceAtLeast(1),
                (original.height * scale).toInt().coerceAtLeast(1),
                true
            ).also {
                if (it !== original) original.recycle()
            }
        } else {
            original
        }

        val targetFile = File(context.filesDir, WALLPAPER_FILENAME)
        FileOutputStream(targetFile).use { out ->
            scaled.compress(Bitmap.CompressFormat.JPEG, 90, out)
        }

        val extracted = analyzeBitmap(scaled, targetFile.absolutePath)
        scaled.recycle()
        extracted
    }

    private fun analyzeBitmap(bitmap: Bitmap, path: String): ExtractedPhotoTheme {
        val sample = Bitmap.createScaledBitmap(bitmap, 48, 48, true)
        val pixels = IntArray(48 * 48)
        sample.getPixels(pixels, 0, 48, 0, 0, 48, 48)
        if (sample !== bitmap) sample.recycle()

        var totalLum = 0f
        val hsl = FloatArray(3)
        val hueBuckets = FloatArray(12)
        val hueSatWeighted = FloatArray(12)
        val hueLightWeighted = FloatArray(12)

        for (px in pixels) {
            ColorUtils.colorToHSL(px, hsl)
            val lum = ColorUtils.calculateLuminance(px).toFloat()
            totalLum += lum

            val hue = hsl[0]
            val sat = hsl[1]
            val light = hsl[2]
            if (sat > 0.14f && light in 0.14f..0.86f) {
                val bucket = ((hue / 30f).toInt()).coerceIn(0, 11)
                val weight = sat * (1f - kotlin.math.abs(light - 0.5f))
                hueBuckets[bucket] += weight
                hueSatWeighted[bucket] += sat * weight
                hueLightWeighted[bucket] += light * weight
            }
        }

        val avgLum = (totalLum / pixels.size).coerceIn(0f, 1f)

        // Find dominant calm hue and complementary/secondary calm hue
        var bestBucket = 5 // default sage-teal ~165 deg
        var bestScore = -1f
        for (b in 0 until 12) {
            if (hueBuckets[b] > bestScore) {
                bestScore = hueBuckets[b]
                bestBucket = b
            }
        }

        val primaryHue = if (bestScore > 0.5f) bestBucket * 30f + 15f else 166f
        val secondaryHue = (primaryHue + 150f) % 360f

        // Clamp to calm, eye-friendly pastel luminance (0.72..0.78) and gentle saturation (0.30..0.42)
        val primaryInt = ColorUtils.HSLToColor(floatArrayOf(primaryHue, 0.36f, 0.74f))
        val secondaryInt = ColorUtils.HSLToColor(floatArrayOf(secondaryHue, 0.34f, 0.76f))

        // Brighter photos automatically receive a stronger dark scrim and higher card opacity for readability
        val scrimAlpha = (0.48f + avgLum * 0.36f).coerceIn(0.48f, 0.84f)
        val surfaceAlpha = (0.70f + avgLum * 0.18f).coerceIn(0.70f, 0.88f)

        return ExtractedPhotoTheme(
            wallpaperPath = path,
            primaryArgb = (primaryInt.toLong() and 0xFFFFFFFFL) or 0xFF000000L,
            secondaryArgb = (secondaryInt.toLong() and 0xFFFFFFFFL) or 0xFF000000L,
            recommendedScrimAlpha = scrimAlpha,
            recommendedSurfaceAlpha = surfaceAlpha
        )
    }
}
