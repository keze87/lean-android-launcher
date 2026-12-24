/**
 * Qué hace: Tema Material 3 propio del launcher con paletas inspiradas en el Carpincho, soporte Dynamic Color (API 31+) y tema claro/oscuro.
 * Cómo se usa: Envolver el árbol raíz de Compose en MainActivity con CarpinchoTheme(appearance = ...).
 */
package ar.carpincho.launcher.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableChipColors
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import ar.carpincho.launcher.state.WallpaperPalette
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import ar.carpincho.launcher.domain.model.AccentPalette
import ar.carpincho.launcher.domain.model.AppearanceConfig
import ar.carpincho.launcher.domain.model.ThemeMode

private fun buildTonalDarkScheme(
    primary: Color,
    onPrimary: Color,
    primaryContainer: Color,
    onPrimaryContainer: Color,
    surface: Color,
    surfaceVariant: Color,
    secondary: Color = lerp(primary, surfaceVariant, 0.35f)
): ColorScheme = darkColorScheme(
    primary = primary,
    onPrimary = onPrimary,
    primaryContainer = primaryContainer,
    onPrimaryContainer = onPrimaryContainer,
    secondary = secondary,
    secondaryContainer = lerp(surfaceVariant, primaryContainer, 0.35f),
    onSecondaryContainer = onPrimaryContainer,
    tertiary = lerp(primary, surfaceVariant, 0.45f),
    onTertiary = onPrimary,
    tertiaryContainer = lerp(surfaceVariant, primaryContainer, 0.25f),
    onTertiaryContainer = Color(0xFFF3EFEA),
    background = surface,
    onBackground = Color(0xFFF3EFEA),
    surface = surface,
    onSurface = Color(0xFFF3EFEA),
    surfaceVariant = surfaceVariant,
    onSurfaceVariant = lerp(Color(0xFFC8C2BA), primary, 0.08f),
    surfaceContainerLowest = lerp(surface, Color.Black, 0.22f),
    surfaceContainerLow = lerp(surface, surfaceVariant, 0.28f),
    surfaceContainer = lerp(surface, surfaceVariant, 0.45f),
    surfaceContainerHigh = lerp(surface, surfaceVariant, 0.65f),
    surfaceContainerHighest = lerp(surface, surfaceVariant, 0.85f),
    outlineVariant = lerp(surfaceVariant, Color(0xFF938F99), 0.35f)
)

private fun buildTonalLightScheme(
    primary: Color,
    onPrimary: Color,
    primaryContainer: Color,
    onPrimaryContainer: Color,
    surface: Color,
    surfaceVariant: Color
): ColorScheme = lightColorScheme(
    primary = primary,
    onPrimary = onPrimary,
    primaryContainer = primaryContainer,
    onPrimaryContainer = onPrimaryContainer,
    secondary = lerp(primary, surfaceVariant, 0.25f),
    secondaryContainer = lerp(surfaceVariant, primaryContainer, 0.40f),
    onSecondaryContainer = onPrimaryContainer,
    tertiary = lerp(primary, surfaceVariant, 0.45f),
    onTertiary = onPrimary,
    tertiaryContainer = lerp(surfaceVariant, primaryContainer, 0.22f),
    onTertiaryContainer = Color(0xFF1B1917),
    background = surface,
    onBackground = Color(0xFF1B1917),
    surface = surface,
    onSurface = Color(0xFF1B1917),
    surfaceVariant = surfaceVariant,
    onSurfaceVariant = lerp(Color(0xFF49454F), primary, 0.12f),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = lerp(surface, surfaceVariant, 0.25f),
    surfaceContainer = lerp(surface, surfaceVariant, 0.42f),
    surfaceContainerHigh = lerp(surface, surfaceVariant, 0.62f),
    surfaceContainerHighest = lerp(surface, surfaceVariant, 0.82f),
    outlineVariant = lerp(surfaceVariant, Color(0xFF79747E), 0.35f)
)

private val CarpinchoAmberDark = CarpinchoBrandPalette.darkColorScheme()

private val CarpinchoAmberLight = CarpinchoBrandPalette.lightColorScheme()

private val ForestDark = buildTonalDarkScheme(
    primary = Color(0xFF9CD68A),
    onPrimary = Color(0xFF113807),
    primaryContainer = Color(0xFF24501A),
    onPrimaryContainer = Color(0xFFB8F3A4),
    secondary = Color(0xFFB9CCB0),
    surface = Color(0xFF121712),
    surfaceVariant = Color(0xFF232B21)
)

private val ForestLight = buildTonalLightScheme(
    primary = Color(0xFF36692C),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFB8F3A4),
    onPrimaryContainer = Color(0xFF062101),
    surface = Color(0xFFF6FBF2),
    surfaceVariant = Color(0xFFDEE7D8)
)

private val OceanDark = buildTonalDarkScheme(
    primary = Color(0xFF8CD0F0),
    onPrimary = Color(0xFF003547),
    primaryContainer = Color(0xFF004D65),
    onPrimaryContainer = Color(0xFFC0E8FF),
    secondary = Color(0xFFB4CAD6),
    surface = Color(0xFF101518),
    surfaceVariant = Color(0xFF1E272C)
)

private val OceanLight = buildTonalLightScheme(
    primary = Color(0xFF006684),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFC0E8FF),
    onPrimaryContainer = Color(0xFF001E2A),
    surface = Color(0xFFF5FAFD),
    surfaceVariant = Color(0xFFDCE4EA)
)

private val TerracottaDark = buildTonalDarkScheme(
    primary = Color(0xFFFFB59D),
    onPrimary = Color(0xFF5D1905),
    primaryContainer = Color(0xFF7B2F18),
    onPrimaryContainer = Color(0xFFFFDBD0),
    secondary = Color(0xFFE7BDB0),
    surface = Color(0xFF1A110E),
    surfaceVariant = Color(0xFF2E201C)
)

private val TerracottaLight = buildTonalLightScheme(
    primary = Color(0xFF9C4327),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFDBD0),
    onPrimaryContainer = Color(0xFF3B0900),
    surface = Color(0xFFFFF8F6),
    surfaceVariant = Color(0xFFF4DDD6)
)

private val VioletDark = buildTonalDarkScheme(
    primary = Color(0xFFD0BCFF),
    onPrimary = Color(0xFF381E72),
    primaryContainer = Color(0xFF4F378B),
    onPrimaryContainer = Color(0xFFEADDFF),
    surface = Color(0xFF14111B),
    surfaceVariant = Color(0xFF282332)
)

private val VioletLight = buildTonalLightScheme(
    primary = Color(0xFF6750A4),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFEADDFF),
    onPrimaryContainer = Color(0xFF21005D),
    surface = Color(0xFFFEF7FF),
    surfaceVariant = Color(0xFFE7E0EC)
)

private val CrimsonDark = buildTonalDarkScheme(
    primary = Color(0xFFFFB3B4),
    onPrimary = Color(0xFF680016),
    primaryContainer = Color(0xFF920023),
    onPrimaryContainer = Color(0xFFFFDAD9),
    surface = Color(0xFF1A1112),
    surfaceVariant = Color(0xFF322022)
)

private val CrimsonLight = buildTonalLightScheme(
    primary = Color(0xFFB3263E),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFDAD9),
    onPrimaryContainer = Color(0xFF41000B),
    surface = Color(0xFFFFF8F7),
    surfaceVariant = Color(0xFFF4DDDD)
)

private val MintDark = buildTonalDarkScheme(
    primary = Color(0xFF6EE0C2),
    onPrimary = Color(0xFF00382B),
    primaryContainer = Color(0xFF005140),
    onPrimaryContainer = Color(0xFF8BFCE0),
    surface = Color(0xFF0F1513),
    surfaceVariant = Color(0xFF1E2925)
)

private val MintLight = buildTonalLightScheme(
    primary = Color(0xFF006B55),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF8BFCE0),
    onPrimaryContainer = Color(0xFF002018),
    surface = Color(0xFFF4FBF8),
    surfaceVariant = Color(0xFFD9E5E0)
)

private val GoldDark = buildTonalDarkScheme(
    primary = Color(0xFFEBC248),
    onPrimary = Color(0xFF3D2F00),
    primaryContainer = Color(0xFF584400),
    onPrimaryContainer = Color(0xFFFFE086),
    surface = Color(0xFF16130B),
    surfaceVariant = Color(0xFF2C2617)
)

private val GoldLight = buildTonalLightScheme(
    primary = Color(0xFF745B00),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFE086),
    onPrimaryContainer = Color(0xFF241A00),
    surface = Color(0xFFFFF9EE),
    surfaceVariant = Color(0xFFECE2CC)
)

private val SlateDark = buildTonalDarkScheme(
    primary = Color(0xFFB0C6DF),
    onPrimary = Color(0xFF1A3144),
    primaryContainer = Color(0xFF31475B),
    onPrimaryContainer = Color(0xFFCDE2FC),
    surface = Color(0xFF111417),
    surfaceVariant = Color(0xFF22272D)
)

private val SlateLight = buildTonalLightScheme(
    primary = Color(0xFF485F74),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFCDE2FC),
    onPrimaryContainer = Color(0xFF031C2E),
    surface = Color(0xFFF7F9FC),
    surfaceVariant = Color(0xFFDFE4EA)
)

private val ObsidianDark = buildTonalDarkScheme(
    primary = Color(0xFFE2E2E6),
    onPrimary = Color(0xFF141416),
    primaryContainer = Color(0xFF18181B),
    onPrimaryContainer = Color(0xFFF2F2F5),
    surface = Color(0xFF0E0E10),
    surfaceVariant = Color(0xFF1E1E22)
)

private val ObsidianLight = buildTonalLightScheme(
    primary = Color(0xFF18181B),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF1F1F23),
    onPrimaryContainer = Color(0xFFF5F5F7),
    surface = Color(0xFFF6F6F8),
    surfaceVariant = Color(0xFFE4E4E8)
)

internal fun resolveStaticColorScheme(palette: AccentPalette, darkTheme: Boolean): ColorScheme = when (palette) {
    AccentPalette.FOREST -> if (darkTheme) ForestDark else ForestLight
    AccentPalette.OCEAN -> if (darkTheme) OceanDark else OceanLight
    AccentPalette.TERRACOTTA -> if (darkTheme) TerracottaDark else TerracottaLight
    AccentPalette.VIOLET -> if (darkTheme) VioletDark else VioletLight
    AccentPalette.CRIMSON -> if (darkTheme) CrimsonDark else CrimsonLight
    AccentPalette.MINT -> if (darkTheme) MintDark else MintLight
    AccentPalette.GOLD -> if (darkTheme) GoldDark else GoldLight
    AccentPalette.SLATE -> if (darkTheme) SlateDark else SlateLight
    AccentPalette.OBSIDIAN -> if (darkTheme) ObsidianDark else ObsidianLight
    AccentPalette.CARPINCHO_AMBER, AccentPalette.DYNAMIC, AccentPalette.WALLPAPER ->
        if (darkTheme) CarpinchoAmberDark else CarpinchoAmberLight
}

fun shouldUseLightSystemBars(
    themeMode: ThemeMode,
    systemDarkTheme: Boolean,
    wallpaperPalette: WallpaperPalette?,
    followWallpaper: Boolean = true
): Boolean = when {
    followWallpaper && wallpaperPalette != null -> wallpaperPalette.isLightWallpaper
    themeMode == ThemeMode.LIGHT -> true
    themeMode == ThemeMode.DARK -> false
    themeMode == ThemeMode.WALLPAPER -> wallpaperPalette?.isLightWallpaper ?: false
    else -> !systemDarkTheme
}

val LocalWallpaperPalette = staticCompositionLocalOf<WallpaperPalette?> { null }

/**
 * Unifica el estado seleccionado de los FilterChip con el color primario activo (como botones, toggles y sliders).
 */
@Composable
fun carpinchoFilterChipColors(): SelectableChipColors = FilterChipDefaults.filterChipColors(
    selectedContainerColor = MaterialTheme.colorScheme.primary,
    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
    selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary,
    selectedTrailingIconColor = MaterialTheme.colorScheme.onPrimary
)

@Composable
fun CarpinchoTheme(
    appearance: AppearanceConfig,
    wallpaperPalette: WallpaperPalette? = null,
    followWallpaperForSystemBars: Boolean = true,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val systemDark = isSystemInDarkTheme()
    val darkTheme = when (appearance.themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.WALLPAPER -> !(wallpaperPalette?.isLightWallpaper ?: false)
    }
    val lightSystemBars = shouldUseLightSystemBars(
        themeMode = appearance.themeMode,
        systemDarkTheme = systemDark,
        wallpaperPalette = wallpaperPalette,
        followWallpaper = followWallpaperForSystemBars
    )
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = lightSystemBars
                isAppearanceLightNavigationBars = lightSystemBars
            }
        }
    }

    val colorScheme: ColorScheme = remember(appearance.accentPalette, darkTheme, wallpaperPalette) {
        when {
            appearance.accentPalette == AccentPalette.DYNAMIC -> {
                if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            }
            appearance.accentPalette == AccentPalette.WALLPAPER && wallpaperPalette != null -> {
                WallpaperColorExtractor.buildColorScheme(wallpaperPalette.accentColor, darkTheme)
            }
            else -> resolveStaticColorScheme(appearance.accentPalette, darkTheme)
        }
    }

    MaterialTheme(colorScheme = colorScheme) {
        CompositionLocalProvider(
            LocalContentColor provides colorScheme.onSurface,
            LocalWallpaperPalette provides wallpaperPalette
        ) {
            content()
        }
    }
}
