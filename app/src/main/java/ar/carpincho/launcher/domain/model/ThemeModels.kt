/**
 * Qué hace: Define las opciones de tema Material 3, paletas Carpincho, animaciones y modo dual en pantallas grandes.
 * Cómo se usa: AppearanceConfig se persiste en LauncherPersistedState y alimenta a CarpinchoTheme.
 */
package ar.carpincho.launcher.domain.model

import android.content.pm.ActivityInfo
import androidx.compose.runtime.Immutable

enum class ThemeMode(val label: String) {
    SYSTEM("Seguir al sistema"),
    LIGHT("Claro"),
    DARK("Oscuro"),
    WALLPAPER("Igual que el fondo")
}

enum class AccentPalette(val label: String) {
    DYNAMIC("Dinámico (sistema)"),
    WALLPAPER("Colores del fondo"),
    CARPINCHO_AMBER("Carpincho Ámbar"),
    FOREST("Monte Nativo"),
    OCEAN("Río Paraná"),
    TERRACOTTA("Terracota"),
    VIOLET("Lavanda"),
    CRIMSON("Carmesí"),
    MINT("Menta"),
    GOLD("Dorado"),
    SLATE("Pizarra"),
    OBSIDIAN("Negro")
}

enum class SurfaceStyle(val label: String) {
    STANDARD("Estándar"),
    FROSTED("Vidrio esmerilado"),
    LIQUID_CRYSTAL("Cristal líquido")
}

enum class ScreenOrientationMode(val label: String) {
    SYSTEM("Permitir rotación"),
    PORTRAIT("Forzar vertical"),
    LANDSCAPE("Forzar horizontal");

    fun toActivityInfoOrientation(): Int = when (this) {
        SYSTEM -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    }
}

@Immutable
data class AppearanceConfig(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val accentPalette: AccentPalette = AccentPalette.CARPINCHO_AMBER,
    val iconShape: IconShape = IconShape.SQUIRCLE,
    val folderIconShape: IconShape? = null,
    val useThemedIcons: Boolean = false,
    val showNotificationBadges: Boolean = true,
    val surfaceStyle: SurfaceStyle = SurfaceStyle.STANDARD,
    val dockOpacityPercent: Int = 0,
    val folderOpacityPercent: Int = 92,
    val widgetOpacityPercent: Int = 82,
    val glassBlurDp: Int = 16,
    val reduceGlassEffects: Boolean = false,
    val hapticsEnabled: Boolean = true,
    val orientationMode: ScreenOrientationMode = ScreenOrientationMode.SYSTEM
) {
    fun effectiveFolderIconShape(): IconShape = folderIconShape ?: iconShape

    fun normalized(): AppearanceConfig = copy(
        dockOpacityPercent = dockOpacityPercent.coerceIn(0, 100),
        folderOpacityPercent = folderOpacityPercent.coerceIn(20, 100),
        widgetOpacityPercent = widgetOpacityPercent.coerceIn(20, 100),
        glassBlurDp = glassBlurDp.coerceIn(0, 32)
    )
}
