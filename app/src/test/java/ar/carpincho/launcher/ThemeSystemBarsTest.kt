/**
 * Qué hace: Pruebas TDD para sincronización de barras del sistema con tema y luminancia del fondo (E7).
 * Cómo se usa: Ejecutar con ./gradlew testDebugUnitTest.
 */
package ar.carpincho.launcher

import androidx.compose.ui.graphics.Color
import ar.carpincho.launcher.domain.model.ThemeMode
import ar.carpincho.launcher.ui.theme.WallpaperPalette
import ar.carpincho.launcher.ui.theme.shouldUseLightSystemBars
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeSystemBarsTest {

    @Test
    fun `barras del sistema se adaptan al tema y luminancia del wallpaper`() {
        val brightWall = WallpaperPalette(accentColor = Color.White, isLightWallpaper = true)
        val darkWall = WallpaperPalette(accentColor = Color.Black, isLightWallpaper = false)

        assertTrue(shouldUseLightSystemBars(ThemeMode.LIGHT, systemDarkTheme = true, wallpaperPalette = null))
        assertFalse(shouldUseLightSystemBars(ThemeMode.DARK, systemDarkTheme = false, wallpaperPalette = null))

        // Un fondo claro exige íconos oscuros (light system bars = true) para que sigan visibles
        assertTrue(shouldUseLightSystemBars(ThemeMode.WALLPAPER, systemDarkTheme = true, wallpaperPalette = brightWall))
        assertTrue(shouldUseLightSystemBars(ThemeMode.DARK, systemDarkTheme = true, wallpaperPalette = brightWall))

        assertFalse(shouldUseLightSystemBars(ThemeMode.WALLPAPER, systemDarkTheme = false, wallpaperPalette = darkWall))
        assertFalse(shouldUseLightSystemBars(ThemeMode.SYSTEM, systemDarkTheme = true, wallpaperPalette = null))
        assertTrue(shouldUseLightSystemBars(ThemeMode.SYSTEM, systemDarkTheme = false, wallpaperPalette = null))
    }

    @Test
    fun `pantallas opacas como Ajustes no siguen el wallpaper del escritorio en sus barras`() {
        val brightWall = WallpaperPalette(accentColor = Color.White, isLightWallpaper = true)
        val darkWall = WallpaperPalette(accentColor = Color.Black, isLightWallpaper = false)

        // Aunque el fondo del escritorio sea claro, Ajustes en modo oscuro mantiene íconos claros en barras
        assertFalse(
            shouldUseLightSystemBars(
                themeMode = ThemeMode.DARK,
                systemDarkTheme = false,
                wallpaperPalette = brightWall,
                followWallpaper = false
            )
        )
        assertFalse(
            shouldUseLightSystemBars(
                themeMode = ThemeMode.SYSTEM,
                systemDarkTheme = true,
                wallpaperPalette = brightWall,
                followWallpaper = false
            )
        )
        // Y en modo claro mantiene íconos oscuros aunque el fondo sea oscuro
        assertTrue(
            shouldUseLightSystemBars(
                themeMode = ThemeMode.LIGHT,
                systemDarkTheme = true,
                wallpaperPalette = darkWall,
                followWallpaper = false
            )
        )
        assertTrue(
            shouldUseLightSystemBars(
                themeMode = ThemeMode.SYSTEM,
                systemDarkTheme = false,
                wallpaperPalette = darkWall,
                followWallpaper = false
            )
        )
        // Si el usuario eligió explícitamente "Igual que el fondo", sí respeta la luminancia del wallpaper
        assertTrue(
            shouldUseLightSystemBars(
                themeMode = ThemeMode.WALLPAPER,
                systemDarkTheme = true,
                wallpaperPalette = brightWall,
                followWallpaper = false
            )
        )
    }
}
