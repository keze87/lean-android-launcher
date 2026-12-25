/**
 * Qué hace: Pruebas TDD para cálculo de decodificación de fondos (B1), caché low-RAM y extracción pura de paleta (B3).
 * Cómo se usa: Ejecutar con ./gradlew testDebugUnitTest.
 */
package ar.carpincho.launcher

import ar.carpincho.launcher.data.wallhaven.wallpaperDecodeSize
import ar.carpincho.launcher.ui.theme.WallpaperColorExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WallpaperRenderingTest {

    @Test
    fun `B1 wallpaperDecodeSize ajusta tamano segun pantalla paginas tilt y lowRam`() {
        val singlePage = wallpaperDecodeSize(screenW = 1080, screenH = 2400, pageCount = 1, tilt = false, isLowRam = false)
        assertEquals(1080, singlePage.width)
        assertEquals(2400, singlePage.height)

        val multiPageWithTilt = wallpaperDecodeSize(screenW = 1080, screenH = 2400, pageCount = 3, tilt = true, isLowRam = false)
        assertTrue("El ancho debe incluir margen para parallax", multiPageWithTilt.width > 1080)
        assertTrue("El ancho no debe superar el tope máximo", multiPageWithTilt.width <= 2560)
        assertEquals(2400, multiPageWithTilt.height)

        val lowRam = wallpaperDecodeSize(screenW = 1080, screenH = 2400, pageCount = 3, tilt = true, isLowRam = true)
        assertTrue("En dispositivos low-RAM el ancho debe ser menor", lowRam.width < multiPageWithTilt.width)
        assertTrue("En dispositivos low-RAM el alto debe reducirse", lowRam.height < multiPageWithTilt.height)

        assertEquals(0.18, CarpinchoApplication.memoryCachePercentForDevice(isLowRam = false), 0.001)
        assertTrue(CarpinchoApplication.memoryCachePercentForDevice(isLowRam = true) <= 0.10)
    }

    @Test
    fun `quantizeWallpaperDimension redondea a multiplos de 128px para evitar decodificar en cada pixel de resize`() {
        assertEquals(1152, ar.carpincho.launcher.data.wallhaven.quantizeWallpaperDimension(1080))
        assertEquals(1152, ar.carpincho.launcher.data.wallhaven.quantizeWallpaperDimension(1085))
        assertEquals(1280, ar.carpincho.launcher.data.wallhaven.quantizeWallpaperDimension(1200))
        assertEquals(384, ar.carpincho.launcher.data.wallhaven.quantizeWallpaperDimension(320))
    }

    @Test
    fun `B3 extractFromPixels calcula luminancia y color acento sin copiar bitmaps`() {
        // 4 píxeles oscuros con un azul saturado
        val darkPixels = intArrayOf(
            0xFF101010.toInt(),
            0xFF151515.toInt(),
            0xFF2266EE.toInt(),
            0xFF181818.toInt()
        )
        val darkPalette = WallpaperColorExtractor.extractFromPixels(darkPixels)
        assertFalse("Fondo oscuro debe reportar isLightWallpaper=false", darkPalette.isLightWallpaper)

        // Píxeles claros
        val lightPixels = IntArray(16) { 0xFFF5F5F0.toInt() }
        val lightPalette = WallpaperColorExtractor.extractFromPixels(lightPixels)
        assertTrue("Fondo claro debe reportar isLightWallpaper=true", lightPalette.isLightWallpaper)
    }

    @Test
    fun `D7 extractFromPixels calcula luminancia por zona superior centro e inferior y adapta sombra`() {
        val w = 6
        val h = 6
        val pixels = IntArray(w * h) { idx ->
            val y = idx / w
            when {
                y < 2 -> 0xFFFFFFFF.toInt() // Zona superior clara
                y < 4 -> 0xFF777777.toInt() // Zona central media
                else -> 0xFF101010.toInt()  // Zona inferior oscura
            }
        }
        val palette = WallpaperColorExtractor.extractFromPixels(pixels, width = w, height = h)
        assertTrue("Zona superior clara debe tener luminancia alta", palette.topLuminance > 0.85f)
        assertTrue("Zona central debe estar entre superior e inferior", palette.centerLuminance < palette.topLuminance && palette.centerLuminance > palette.bottomLuminance)
        assertTrue("Zona inferior oscura debe tener luminancia baja", palette.bottomLuminance < 0.1f)

        val topAlpha = WallpaperColorExtractor.adaptiveTextShadowAlpha(palette.topLuminance)
        val bottomAlpha = WallpaperColorExtractor.adaptiveTextShadowAlpha(palette.bottomLuminance)
        assertTrue("Zona más clara necesita sombra más marcada para mantener contraste", topAlpha > bottomAlpha)
    }
}
