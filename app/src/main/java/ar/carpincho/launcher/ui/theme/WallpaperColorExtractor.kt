/**
 * Qué hace: Extrae color acento y luminancia del wallpaper actual y construye esquemas Material 3 claros u oscuros acordes.
 * Cómo se usa: WallpaperParallaxLayer llama extractFromDrawable en Dispatchers.Default; CarpinchoTheme usa buildSchemeFromAccent.
 */
package ar.carpincho.launcher.ui.theme

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.core.graphics.createBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

@Immutable
data class WallpaperPalette(
    val accentColor: Color,
    val isLightWallpaper: Boolean,
    val topLuminance: Float = 0.3f,
    val centerLuminance: Float = 0.3f,
    val bottomLuminance: Float = 0.3f
) {
    fun luminanceForRow(row: Int, totalRows: Int): Float {
        if (totalRows <= 1) return centerLuminance
        val ratio = row.toFloat() / (totalRows - 1).coerceAtLeast(1)
        return when {
            ratio < 0.34f -> topLuminance
            ratio > 0.66f -> bottomLuminance
            else -> centerLuminance
        }
    }
}

object WallpaperColorExtractor {

    // Umbrales en luminancia relativa sRGB linealizada (0.0..1.0):
    // 0.30f (~RGB 149) marca el punto donde el contraste con texto blanco cae por debajo de ~3:1
    private const val LIGHT_WALLPAPER_LUMINANCE_THRESHOLD = 0.30f
    // 0.34f (~RGB 158) equivale perceptualmente al antiguo 0.62 en gamma para sombra fuerte
    private const val SHADOW_STRONG_LUMINANCE_THRESHOLD = 0.34f
    // 0.10f (~RGB 89) equivale perceptualmente al antiguo 0.35 en gamma para sombra media
    private const val SHADOW_MEDIUM_LUMINANCE_THRESHOLD = 0.10f

    suspend fun extractFromDrawable(drawable: Drawable): WallpaperPalette = withContext(Dispatchers.Default) {
        val sampleSize = 48
        val bmp = createBitmap(sampleSize, sampleSize)
        val canvas = Canvas(bmp)
        if (drawable is BitmapDrawable && drawable.bitmap.config == Bitmap.Config.HARDWARE) {
            // Fallback defensivo si llega un bitmap hardware; el flujo normal ya pide allowHardware(false) 48x48
            val sw = drawable.bitmap.copy(Bitmap.Config.ARGB_8888, false)
            canvas.drawBitmap(sw, null, android.graphics.Rect(0, 0, sampleSize, sampleSize), null)
            sw.recycle()
        } else {
            drawable.setBounds(0, 0, sampleSize, sampleSize)
            drawable.draw(canvas)
        }

        val pixels = IntArray(sampleSize * sampleSize)
        bmp.getPixels(pixels, 0, sampleSize, 0, 0, sampleSize, sampleSize)
        bmp.recycle()
        extractFromPixels(pixels, width = sampleSize, height = sampleSize, stride = 2)
    }

    /**
     * Calcula luminancia global y por zonas (superior/centro/inferior) y color acento desde píxeles ARGB.
     */
    fun extractFromPixels(
        pixels: IntArray,
        width: Int = 0,
        height: Int = 0,
        stride: Int = 1
    ): WallpaperPalette {
        val safeStride = stride.coerceAtLeast(1)
        val hasGrid = width > 0 && height > 0 && pixels.size >= width * height
        var lumSum = 0.0
        var totalPixels = 0
        var topSum = 0.0
        var topCount = 0
        var centerSum = 0.0
        var centerCount = 0
        var bottomSum = 0.0
        var bottomCount = 0
        var bestAccent = 0xFFE6B66D.toInt()
        var bestScore = -1f

        var i = 0
        while (i < pixels.size) {
            val px = pixels[i]
            val idx = i
            i += safeStride
            val alpha = (px ushr 24) and 0xFF
            if (alpha < 128) continue
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF
            val lum = 0.2126 * srgbToLinear(r) + 0.7152 * srgbToLinear(g) + 0.0722 * srgbToLinear(b)
            lumSum += lum
            totalPixels++

            if (hasGrid) {
                val y = idx / width
                when {
                    y < height / 3 -> {
                        topSum += lum
                        topCount++
                    }
                    y < (height * 2) / 3 -> {
                        centerSum += lum
                        centerCount++
                    }
                    else -> {
                        bottomSum += lum
                        bottomCount++
                    }
                }
            }

            val rf = r / 255f
            val gf = g / 255f
            val bf = b / 255f
            val maxC = max(rf, max(gf, bf))
            val minC = min(rf, min(gf, bf))
            val sat = if (maxC == 0f) 0f else (maxC - minC) / maxC
            val valB = maxC
            val score = sat * 2.0f + (1f - abs(valB - 0.65f))
            if (sat > 0.22f && valB > 0.25f && score > bestScore) {
                bestScore = score
                bestAccent = px
            }
        }

        val avgLum = (if (totalPixels > 0) lumSum / totalPixels else 0.3).toFloat()
        val topLum = if (hasGrid && topCount > 0) (topSum / topCount).toFloat() else avgLum
        val centerLum = if (hasGrid && centerCount > 0) (centerSum / centerCount).toFloat() else avgLum
        val bottomLum = if (hasGrid && bottomCount > 0) (bottomSum / bottomCount).toFloat() else avgLum
        return WallpaperPalette(
            accentColor = Color(bestAccent),
            isLightWallpaper = avgLum > LIGHT_WALLPAPER_LUMINANCE_THRESHOLD,
            topLuminance = topLum,
            centerLuminance = centerLum,
            bottomLuminance = bottomLum
        )
    }

    private fun srgbToLinear(channel8Bit: Int): Double {
        val c = channel8Bit / 255.0
        return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }

    /**
     * Ajusta la intensidad de la sombra de texto según la luminancia relativa linealizada de la zona del fondo.
     */
    fun adaptiveTextShadowAlpha(zoneLuminance: Float): Float = when {
        zoneLuminance >= SHADOW_STRONG_LUMINANCE_THRESHOLD -> 0.92f
        zoneLuminance >= SHADOW_MEDIUM_LUMINANCE_THRESHOLD -> 0.78f
        else -> 0.58f
    }

    fun buildColorScheme(accent: Color, darkTheme: Boolean): ColorScheme {
        return if (darkTheme) {
            val primary = lerp(accent, Color.White, 0.30f)
            val container = lerp(accent, Color(0xFF141210), 0.58f)
            val surface = lerp(accent, Color(0xFF111113), 0.90f)
            val surfaceVariant = lerp(accent, Color(0xFF202024), 0.80f)
            darkColorScheme(
                primary = primary,
                onPrimary = if (primary.luminance() > 0.5f) Color(0xFF1A1612) else Color.White,
                primaryContainer = container,
                onPrimaryContainer = lerp(accent, Color.White, 0.78f),
                secondary = lerp(accent, Color(0xFFD6CFC7), 0.50f),
                surface = surface,
                onSurface = Color(0xFFEDE8E1),
                surfaceVariant = surfaceVariant,
                onSurfaceVariant = Color(0xFFCBC4BC),
                background = surface,
                onBackground = Color(0xFFEDE8E1)
            )
        } else {
            val primary = lerp(accent, Color.Black, 0.28f)
            val container = lerp(accent, Color.White, 0.72f)
            val surface = lerp(accent, Color(0xFFFCFAF7), 0.92f)
            val surfaceVariant = lerp(accent, Color(0xFFEBE6E0), 0.84f)
            lightColorScheme(
                primary = primary,
                onPrimary = if (primary.luminance() > 0.5f) Color(0xFF1A1612) else Color.White,
                primaryContainer = container,
                onPrimaryContainer = lerp(accent, Color.Black, 0.75f),
                secondary = lerp(accent, Color(0xFF5D564E), 0.50f),
                surface = surface,
                onSurface = Color(0xFF1C1915),
                surfaceVariant = surfaceVariant,
                onSurfaceVariant = Color(0xFF4C463F),
                background = surface,
                onBackground = Color(0xFF1C1915)
            )
        }
    }
}
