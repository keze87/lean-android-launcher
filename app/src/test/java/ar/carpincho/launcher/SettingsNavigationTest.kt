/**
 * Qué hace: Pruebas TDD para navegación de SettingsActivity (destinos, tabs de fondos, backstack y resúmenes en vivo).
 * Cómo se usa: Ejecutar con ./gradlew testDebugUnitTest.
 */
package ar.carpincho.launcher

import ar.carpincho.launcher.domain.model.AccentPalette
import ar.carpincho.launcher.domain.model.AppSortMode
import ar.carpincho.launcher.domain.model.AppearanceConfig
import ar.carpincho.launcher.domain.model.DockConfig
import ar.carpincho.launcher.domain.model.GridConfig
import ar.carpincho.launcher.domain.model.HomePageModel
import ar.carpincho.launcher.domain.model.IconShape
import ar.carpincho.launcher.domain.model.LauncherPersistedState
import ar.carpincho.launcher.domain.model.LayoutProfile
import ar.carpincho.launcher.domain.model.ThemeMode
import ar.carpincho.launcher.domain.model.WallpaperConfig
import ar.carpincho.launcher.domain.model.WeatherWidgetConfig
import ar.carpincho.launcher.ui.settings.ABOUT_ATTRIBUTIONS
import ar.carpincho.launcher.ui.settings.MIT_LICENSE_TEXT
import ar.carpincho.launcher.ui.settings.SettingsBackStack
import ar.carpincho.launcher.ui.settings.SettingsDestination
import ar.carpincho.launcher.ui.settings.SettingsSummaryFormatter
import ar.carpincho.launcher.ui.settings.WallpaperHubTab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsNavigationTest {

    @Test
    fun `parsea rutas validas y hace fallback a HOME ante desconocidas`() {
        assertEquals(SettingsDestination.HOME, SettingsDestination.fromRouteKey("home"))
        assertEquals(SettingsDestination.GRID, SettingsDestination.fromRouteKey("grid"))
        assertEquals(SettingsDestination.PAGES_DOCK, SettingsDestination.fromRouteKey("pages_dock"))
        assertEquals(SettingsDestination.APPEARANCE, SettingsDestination.fromRouteKey("appearance"))
        assertEquals(SettingsDestination.WALLPAPERS, SettingsDestination.fromRouteKey("wallpapers"))
        assertEquals(SettingsDestination.WALLPAPER_SETTINGS, SettingsDestination.fromRouteKey("wallpaper_settings"))
        assertEquals(SettingsDestination.WEATHER, SettingsDestination.fromRouteKey("weather"))
        assertEquals(SettingsDestination.HIDDEN_APPS, SettingsDestination.fromRouteKey("hidden_apps"))
        assertEquals(SettingsDestination.BACKUP, SettingsDestination.fromRouteKey("backup"))
        assertEquals(SettingsDestination.ABOUT, SettingsDestination.fromRouteKey("about"))

        assertEquals(SettingsDestination.HOME, SettingsDestination.fromRouteKey(null))
        assertEquals(SettingsDestination.HOME, SettingsDestination.fromRouteKey(""))
        assertEquals(SettingsDestination.HOME, SettingsDestination.fromRouteKey("cualquiera"))
    }

    @Test
    fun `parsea tabs de fondos y hace fallback a EXPLORE`() {
        assertEquals(WallpaperHubTab.EXPLORE, WallpaperHubTab.fromRouteKey("explore"))
        assertEquals(WallpaperHubTab.GALLERY, WallpaperHubTab.fromRouteKey("gallery"))
        assertEquals(WallpaperHubTab.SETTINGS, WallpaperHubTab.fromRouteKey("settings"))

        assertEquals(WallpaperHubTab.EXPLORE, WallpaperHubTab.fromRouteKey(null))
        assertEquals(WallpaperHubTab.EXPLORE, WallpaperHubTab.fromRouteKey("desconocido"))
    }

    @Test
    fun `backstack navega entre subpantallas y cierra directo en acceso directo`() {
        val fromHome = SettingsBackStack.initial(SettingsDestination.HOME)
        assertFalse(fromHome.canPop)
        assertNull(fromHome.pop())

        val pushed = fromHome.push(SettingsDestination.GRID)
        assertTrue(pushed.canPop)
        assertEquals(SettingsDestination.GRID, pushed.current)

        // No debe duplicar si se vuelve a pushear el mismo destino actual
        assertEquals(pushed.stack, pushed.push(SettingsDestination.GRID).stack)

        val poppedToHome = pushed.pop()
        assertEquals(SettingsDestination.HOME, poppedToHome?.current)
        assertNull(poppedToHome?.pop())

        // Acceso directo desde botón Fondos: al volver atrás cierra directo la Activity
        val directWallpapers = SettingsBackStack.initial(SettingsDestination.WALLPAPERS)
        assertEquals(SettingsDestination.WALLPAPERS, directWallpapers.current)
        assertFalse(directWallpapers.canPop)
        assertNull(directWallpapers.pop())

        // En modo dos paneles se preserva HOME en el stack para que al rotar a vertical vuelva a HOME
        val twoPaneStack = SettingsBackStack.forTwoPaneSelection(SettingsDestination.GRID)
        assertEquals(SettingsDestination.GRID, twoPaneStack.current)
        assertEquals(SettingsDestination.HOME, twoPaneStack.pop()?.current)
    }

    @Test
    fun `resumenes de ajustes reflejan el estado actual en vivo`() {
        val gridCfg = GridConfig(columns = 5, rows = 6, iconSizeDp = 64)
        val gridSummary = SettingsSummaryFormatter.gridSummary(gridCfg, LayoutProfile.COMPACT_PORTRAIT)
        assertTrue(gridSummary.contains("5×6"))
        assertTrue(gridSummary.contains("64 dp"))
        assertTrue(gridSummary.contains(LayoutProfile.COMPACT_PORTRAIT.label))

        val state = LauncherPersistedState(
            pages = listOf(HomePageModel(id = "p1"), HomePageModel(id = "p2")),
            dockConfigsByProfile = mapOf(LayoutProfile.COMPACT_PORTRAIT to DockConfig(maxSlots = 5)),
            sortMode = AppSortMode.ALPHABETICAL_ASC
        )
        val pagesSummary = SettingsSummaryFormatter.pagesDockSummary(state)
        assertTrue(pagesSummary.contains("2 páginas"))
        assertTrue(pagesSummary.contains("5 lugares"))
        assertTrue(pagesSummary.contains(AppSortMode.ALPHABETICAL_ASC.label))

        val appearance = AppearanceConfig(
            themeMode = ThemeMode.DARK,
            accentPalette = AccentPalette.CARPINCHO_AMBER,
            iconShape = IconShape.SQUIRCLE
        )
        val appearanceSummary = SettingsSummaryFormatter.appearanceSummary(appearance)
        assertTrue(appearanceSummary.contains(ThemeMode.DARK.label))
        assertTrue(appearanceSummary.contains(AccentPalette.CARPINCHO_AMBER.label))
        assertTrue(appearanceSummary.contains(IconShape.SQUIRCLE.label))

        assertTrue(
            SettingsSummaryFormatter.wallpaperSummary(WallpaperConfig(useSystemWallpaper = true))
                .contains("sistema Android")
        )
        assertTrue(
            SettingsSummaryFormatter.wallpaperSummary(
                WallpaperConfig(useSystemWallpaper = false, currentWallpaperUrl = "file:///storage/wall_1.jpg")
            ).contains("wall_1.jpg")
        )
        assertTrue(
            SettingsSummaryFormatter.wallpaperSummary(
                WallpaperConfig(
                    useSystemWallpaper = false,
                    currentWallpaperUrl = "https://w.wallhaven.cc/full/12/wallhaven-123.jpg",
                    autoRotateMinutes = 0
                )
            ).contains("fijo")
        )
        assertTrue(
            SettingsSummaryFormatter.wallpaperSummary(
                WallpaperConfig(
                    useSystemWallpaper = false,
                    currentWallpaperUrl = "https://w.wallhaven.cc/full/12/wallhaven-123.jpg",
                    autoRotateMinutes = 60
                )
            ).contains("1 hora")
        )
        assertTrue(
            SettingsSummaryFormatter.wallpaperSummary(
                WallpaperConfig(useSystemWallpaper = false)
            ).contains("Degradado")
        )

        val autoWeather = SettingsSummaryFormatter.weatherSummary(
            WeatherWidgetConfig(city = "", useFahrenheit = false, use24HourFormat = true)
        )
        assertTrue(autoWeather.contains("Automática"))
        assertTrue(autoWeather.contains("°C"))
        assertTrue(autoWeather.contains("24 h"))

        val customWeather = SettingsSummaryFormatter.weatherSummary(
            WeatherWidgetConfig(city = "Córdoba", useFahrenheit = true, use24HourFormat = false)
        )
        assertTrue(customWeather.contains("Córdoba"))
        assertTrue(customWeather.contains("°F"))
        assertTrue(customWeather.contains("12 h"))

        assertEquals("Ninguna oculta", SettingsSummaryFormatter.hiddenAppsSummary(0))
        assertEquals("1 app oculta", SettingsSummaryFormatter.hiddenAppsSummary(1))
        assertEquals("4 apps ocultas", SettingsSummaryFormatter.hiddenAppsSummary(4))

        val about = SettingsSummaryFormatter.aboutSummary()
        assertTrue(about.contains("keze87"))
        assertTrue(about.contains("MIT"))

        assertTrue(ABOUT_ATTRIBUTIONS.isNotEmpty())
        assertTrue(ABOUT_ATTRIBUTIONS.all { it.name.isNotBlank() && it.detail.isNotBlank() })
        assertTrue(ABOUT_ATTRIBUTIONS.any { it.name.contains("Jetpack Compose") })
        assertTrue(ABOUT_ATTRIBUTIONS.any { it.name.contains("Coil") })
        assertTrue(ABOUT_ATTRIBUTIONS.any { it.name.contains("Wallhaven") })
        assertTrue(ABOUT_ATTRIBUTIONS.any { it.name.contains("wttr.in") })

        assertTrue(MIT_LICENSE_TEXT.contains("MIT License"))
        assertTrue(MIT_LICENSE_TEXT.contains("Copyright (c) 2026 keze87"))
        assertTrue(MIT_LICENSE_TEXT.contains("Permission is hereby granted"))
    }

    @Test
    fun `pagesDockSummary respeta dockConfigFor del perfil activo EXPANDED_LANDSCAPE`() {
        val state = LauncherPersistedState(
            pages = listOf(HomePageModel(id = "p1"), HomePageModel(id = "p2")),
            dockConfigsByProfile = mapOf(
                LayoutProfile.COMPACT_PORTRAIT to DockConfig(maxSlots = 5),
                LayoutProfile.EXPANDED_LANDSCAPE to DockConfig(maxSlots = 8)
            ),
            sortMode = AppSortMode.MANUAL
        )
        val tabletSummary = SettingsSummaryFormatter.pagesDockSummary(state, LayoutProfile.EXPANDED_LANDSCAPE)
        val phoneSummary = SettingsSummaryFormatter.pagesDockSummary(state, LayoutProfile.COMPACT_PORTRAIT)
        assertTrue(tabletSummary.contains("8 lugares"))
        assertTrue(phoneSummary.contains("5 lugares"))
    }
}
