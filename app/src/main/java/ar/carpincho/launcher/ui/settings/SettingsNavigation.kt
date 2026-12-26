/**
 * Qué hace: Define los destinos de navegación, tabs del Centro de Fondos, pila de retroceso y formateadores de resumen para Ajustes.
 * Cómo se usa: Consumido por SettingsActivity, SettingsSections, WallpaperSettingsSection y pruebas unitarias.
 */
package ar.carpincho.launcher.ui.settings

import androidx.annotation.StringRes
import ar.carpincho.launcher.R
import ar.carpincho.launcher.domain.model.AppearanceConfig
import ar.carpincho.launcher.domain.model.GesturesConfig
import ar.carpincho.launcher.domain.model.GridConfig
import ar.carpincho.launcher.domain.model.LauncherPersistedState
import ar.carpincho.launcher.domain.model.LayoutProfile
import ar.carpincho.launcher.domain.model.VALID_ROTATE_INTERVALS
import ar.carpincho.launcher.domain.model.WallpaperConfig
import ar.carpincho.launcher.domain.model.WeatherWidgetConfig

enum class SettingsDestination(
    val routeKey: String,
    val title: String
) {
    HOME("home", "Ajustes"),
    GRID("grid", "Cuadrícula y carpetas"),
    PAGES_DOCK("pages_dock", "Páginas y Dock"),
    GESTURES("gestures", "Gestos"),
    APPEARANCE("appearance", "Apariencia"),
    WALLPAPERS("wallpapers", "Galería de fondos"),
    WALLPAPER_SETTINGS("wallpaper_settings", "Ajustes de fondos"),
    WEATHER("weather", "Clima y reloj"),
    HIDDEN_APPS("hidden_apps", "Apps ocultas"),
    PRIVACY("privacy", "Privacidad y buscador"),
    BACKUP("backup", "Respaldo de layout"),
    ABOUT("about", "Acerca de");

    companion object {
        fun fromRouteKey(raw: String?): SettingsDestination =
            entries.firstOrNull { it.routeKey == raw } ?: HOME
    }
}

enum class WallpaperHubTab(
    val routeKey: String,
    val label: String
) {
    EXPLORE("explore", "Explorar"),
    GALLERY("gallery", "Galería"),
    SETTINGS("settings", "Ajustes");

    companion object {
        fun fromRouteKey(raw: String?): WallpaperHubTab =
            entries.firstOrNull { it.routeKey == raw } ?: EXPLORE
    }
}

@StringRes
fun SettingsDestination.titleResId(): Int = when (this) {
    SettingsDestination.HOME -> R.string.settings_dest_home
    SettingsDestination.GRID -> R.string.settings_dest_grid
    SettingsDestination.PAGES_DOCK -> R.string.settings_dest_pages_dock
    SettingsDestination.GESTURES -> R.string.settings_dest_gestures
    SettingsDestination.APPEARANCE -> R.string.settings_dest_appearance
    SettingsDestination.WALLPAPERS -> R.string.settings_dest_wallpapers
    SettingsDestination.WALLPAPER_SETTINGS -> R.string.settings_dest_wallpaper_settings
    SettingsDestination.WEATHER -> R.string.settings_dest_weather
    SettingsDestination.HIDDEN_APPS -> R.string.settings_dest_hidden_apps
    SettingsDestination.PRIVACY -> R.string.settings_dest_privacy
    SettingsDestination.BACKUP -> R.string.settings_dest_backup
    SettingsDestination.ABOUT -> R.string.settings_dest_about
}

@StringRes
fun WallpaperHubTab.labelResId(): Int = when (this) {
    WallpaperHubTab.EXPLORE -> R.string.wallpaper_hub_tab_explore
    WallpaperHubTab.GALLERY -> R.string.wallpaper_hub_tab_gallery
    WallpaperHubTab.SETTINGS -> R.string.wallpaper_hub_tab_settings
}

/**
 * Pila de navegación simple e inmutable para las subpantallas de SettingsActivity.
 */
data class SettingsBackStack(
    val stack: List<SettingsDestination>
) {
    val current: SettingsDestination
        get() = stack.lastOrNull() ?: SettingsDestination.HOME

    val canPop: Boolean
        get() = stack.size > 1

    fun push(destination: SettingsDestination): SettingsBackStack {
        if (current == destination) return this
        return SettingsBackStack(stack + destination)
    }

    fun pop(): SettingsBackStack? {
        if (stack.size <= 1) return null
        return SettingsBackStack(stack.dropLast(1))
    }

    companion object {
        fun initial(destination: SettingsDestination = SettingsDestination.HOME): SettingsBackStack =
            SettingsBackStack(listOf(destination))

        fun forTwoPaneSelection(destination: SettingsDestination): SettingsBackStack =
            if (destination == SettingsDestination.HOME) {
                initial(SettingsDestination.HOME)
            } else {
                SettingsBackStack(listOf(SettingsDestination.HOME, destination))
            }
    }
}

/**
 * Estado inmutable de navegación y resaltado temporal al abrir un resultado del buscador de Ajustes.
 */
data class SettingsNavigationState(
    val backStack: SettingsBackStack = SettingsBackStack.initial(SettingsDestination.HOME),
    val wallpaperTab: WallpaperHubTab = WallpaperHubTab.EXPLORE,
    val highlightTargetId: String? = null
) {
    fun navigateTo(
        destination: SettingsDestination,
        twoPane: Boolean,
        wallpaperTab: WallpaperHubTab? = null,
        targetId: String? = null
    ): SettingsNavigationState = copy(
        backStack = if (twoPane) {
            SettingsBackStack.forTwoPaneSelection(destination)
        } else {
            backStack.push(destination)
        },
        wallpaperTab = wallpaperTab ?: this.wallpaperTab,
        highlightTargetId = targetId
    )

    fun consumeHighlight(targetId: String): SettingsNavigationState =
        if (highlightTargetId == targetId) copy(highlightTargetId = null) else this
}

/**
 * Resume en texto claro qué fondo se está mostrando actualmente en el launcher.
 */
fun describeActiveWallpaper(config: WallpaperConfig): String {
    if (config.useSystemWallpaper) {
        return "Fondo del sistema Android (Wallhaven y Galería en pausa)"
    }
    val cur = config.currentWallpaperUrl.trim()
    val def = config.defaultWallpaperUri.trim()
    return when {
        cur.startsWith("file://") -> {
            val name = cur.substringAfterLast('/')
            "Galería local ($name)"
        }
        cur.startsWith("https://") -> {
            val rotateText = VALID_ROTATE_INTERVALS.firstOrNull { it.first == config.autoRotateMinutes }?.second
            if (config.autoRotateMinutes > 0 && rotateText != null) {
                "Wallhaven online (rotación cada $rotateText)"
            } else {
                "Wallhaven online (fijo)"
            }
        }
        def.isNotBlank() -> "Respaldo guardado local"
        else -> "Degradado clásico del Carpincho"
    }
}

data class AttributionEntry(
    val name: String,
    val detail: String
)

val ABOUT_ATTRIBUTIONS = listOf(
    AttributionEntry("Jetpack Compose y AndroidX", "Google • Licencia Apache 2.0"),
    AttributionEntry("Material Design 3 e Íconos", "Google • Licencia Apache 2.0"),
    AttributionEntry("Kotlin, Coroutines y Collections", "JetBrains • Licencia Apache 2.0"),
    AttributionEntry("Coil", "Carga de imágenes • Licencia Apache 2.0"),
    AttributionEntry("Wallhaven", "wallhaven.cc • Catálogo de fondos de pantalla"),
    AttributionEntry("wttr.in", "wttr.in • Servicio meteorológico")
)

val MIT_LICENSE_TEXT = """
MIT License

Copyright (c) 2026 keze87

Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated documentation files (the "Software"), to deal in the Software without restriction, including without limitation the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to permit persons to whom the Software is furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
""".trimIndent()

/**
 * Formatea subtítulos en vivo para cada categoría del menú principal de Ajustes.
 */
object SettingsSummaryFormatter {
    fun gridSummary(gridConfig: GridConfig, profile: LayoutProfile): String =
        "${gridConfig.columns}×${gridConfig.rows} • Íconos ${gridConfig.iconSizeDp} dp • ${profile.label}"

    fun pagesDockSummary(
        state: LauncherPersistedState,
        activeProfile: LayoutProfile = LayoutProfile.COMPACT_PORTRAIT
    ): String {
        val pageLabel = if (state.pages.size == 1) "1 página" else "${state.pages.size} páginas"
        val maxSlots = state.dockConfigFor(activeProfile).maxSlots
        return "$pageLabel • Dock $maxSlots lugares • ${state.sortMode.label}"
    }

    fun appearanceSummary(appearance: AppearanceConfig): String =
        "${appearance.themeMode.label} • ${appearance.accentPalette.label} • ${appearance.iconShape.label}"

    fun wallpaperSummary(config: WallpaperConfig): String =
        describeActiveWallpaper(config)

    fun wallpaperSettingsSummary(config: WallpaperConfig): String {
        val rotationText = VALID_ROTATE_INTERVALS.firstOrNull { it.first == config.autoRotateMinutes }?.second
        val rotationPart = if (config.autoRotateMinutes > 0 && rotationText != null) {
            "Cada $rotationText"
        } else {
            "Rotación fija"
        }
        val motionPart = when {
            config.useSystemWallpaper -> "Fondo del sistema"
            !config.enableParallax -> "Sin parallax"
            else -> "Parallax: ${config.parallaxMode.label}"
        }
        return "$rotationPart • $motionPart"
    }

    fun weatherSummary(config: WeatherWidgetConfig): String {
        val cityLabel = config.city.trim().ifEmpty { "Automática" }
        val unitLabel = if (config.useFahrenheit) "°F" else "°C"
        val hourLabel = if (config.use24HourFormat) "24 h" else "12 h"
        return "$cityLabel • $unitLabel • $hourLabel"
    }

    fun hiddenAppsSummary(count: Int, isProtected: Boolean = false): String {
        if (isProtected) return "Protegido"
        return when (count) {
            0 -> "Ninguna oculta"
            1 -> "1 app oculta"
            else -> "$count apps ocultas"
        }
    }

    fun gesturesSummary(gestures: GesturesConfig): String =
        "Abajo: ${gestures.swipeDown.label} • Arriba: ${gestures.swipeUp.label}"

    fun privacySummary(recentCount: Int, statsCount: Int, trackingEnabled: Boolean): String =
        if (!trackingEnabled) {
            "Registro pausado"
        } else {
            "$recentCount recientes • $statsCount apps medidas"
        }

    fun aboutSummary(): String =
        "keze87 • Licencia MIT"
}

/**
 * Resuelve el subtítulo de cada subpantalla de Ajustes sin duplicar el contenido de la tarjeta superior.
 */
fun resolveSettingsDestinationSubtitle(
    destination: SettingsDestination,
    activeProfile: LayoutProfile
): String? = when (destination) {
    SettingsDestination.HOME -> "Carpincho Launcher"
    SettingsDestination.GRID -> "Perfil: ${activeProfile.label}"
    else -> null
}

/**
 * Título limpio de la primera sección de cuadrícula (el perfil ya aparece en el subtítulo de pantalla).
 */
fun resolveGridSectionTitle(): String = "Tamaño de cuadrícula"
