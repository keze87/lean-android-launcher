/**
 * Qué hace: Calcula dimensiones óptimas y construye requests de Coil para decodificar fondos según pantalla y memoria.
 * Cómo se usa: Invocar wallpaperDecodeSize y buildWallpaperDecodeRequest desde WallpaperController y WallpaperParallaxLayer.
 */
package ar.carpincho.launcher.data.wallhaven

import android.content.Context
import coil3.memory.MemoryCache
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.crossfade
import coil3.size.Precision
import coil3.size.Scale
import kotlin.math.roundToInt

data class WallpaperDecodeSize(val width: Int, val height: Int)

/**
 * Cuantiza una dimensión en píxeles al múltiplo de `step` superior para evitar decodificaciones
 * repetidas al arrastrar bordes de ventana en modo escritorio o freeform.
 */
fun quantizeWallpaperDimension(px: Int, step: Int = 128): Int {
    val safeStep = step.coerceAtLeast(1)
    val safePx = px.coerceAtLeast(safeStep)
    return ((safePx + safeStep - 1) / safeStep) * safeStep
}

/**
 * Calcula el tamaño máximo de decodificación acorde a la pantalla, cantidad de páginas, tilt y modo low-RAM.
 */
fun wallpaperDecodeSize(
    screenW: Int,
    screenH: Int,
    pageCount: Int,
    tilt: Boolean,
    isLowRam: Boolean = false
): WallpaperDecodeSize {
    val safeW = screenW.coerceAtLeast(320)
    val safeH = screenH.coerceAtLeast(480)
    val pageMargin = ((pageCount - 1).coerceAtLeast(0).coerceAtMost(4)) * 0.15f
    val tiltMargin = if (tilt) 0.10f else 0f
    val multiplier = (1f + pageMargin + tiltMargin).coerceIn(1f, 1.8f)
    val lowRamScale = if (isLowRam) 0.75f else 1f
    val maxWidthCap = if (isLowRam) 1440 else 2560
    val maxHeightCap = if (isLowRam) 1920 else 2560
    val targetW = (safeW * multiplier * lowRamScale).roundToInt().coerceIn(320, maxWidthCap)
    val targetH = (safeH * lowRamScale).roundToInt().coerceIn(480, maxHeightCap)
    return WallpaperDecodeSize(width = targetW, height = targetH)
}

fun buildWallpaperDecodeRequest(
    context: Context,
    url: String,
    decodeSize: WallpaperDecodeSize,
    placeholderKey: MemoryCache.Key? = null
): ImageRequest = ImageRequest.Builder(context)
    .data(url)
    .size(decodeSize.width, decodeSize.height)
    .scale(Scale.FILL)
    .precision(Precision.INEXACT)
    .allowHardware(true)
    .apply { if (placeholderKey != null) placeholderMemoryCacheKey(placeholderKey) }
    .crossfade(false)
    .build()
