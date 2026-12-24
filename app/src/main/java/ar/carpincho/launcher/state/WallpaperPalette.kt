/**
 * Qué hace: Modelo inmutable de paleta y luminancia regional extraída del fondo de pantalla activo.
 * Cómo se usa: Compartido entre AppContainer, WallpaperColorExtractor, CarpinchoTheme y superficies glass de UI.
 */
package ar.carpincho.launcher.state

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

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
