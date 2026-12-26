/**
 * Qué hace: Pruebas TDD del buscador de Ajustes (índice de opciones reales, búsqueda multitérmino, ranking, normalización compartida y navegación a targetId).
 * Cómo se usa: Ejecutar con ./gradlew testDebugUnitTest --tests "*SettingsSearchEngineTest".
 */
package ar.carpincho.launcher

import ar.carpincho.launcher.domain.search.AppSearchEngine
import ar.carpincho.launcher.ui.settings.SettingsDestination
import ar.carpincho.launcher.ui.settings.SettingsNavigationState
import ar.carpincho.launcher.ui.settings.SettingsSearchCatalog
import ar.carpincho.launcher.ui.settings.SettingsTargetIds
import ar.carpincho.launcher.ui.settings.WallpaperHubTab
import ar.carpincho.launcher.ui.settings.formatSettingsSearchResultSubtitle
import ar.carpincho.launcher.ui.settings.resolveSettingsSearchPillMaxWidthDp
import ar.carpincho.launcher.ui.settings.searchSettings
import ar.carpincho.launcher.ui.settings.SETTINGS_HOME_BOTTOM_PADDING_DP
import ar.carpincho.launcher.ui.settings.tokenizeSearchQuery
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSearchEngineTest {

    private val fakeLabels = mapOf(
        R.string.settings_dest_home to "Ajustes",
        R.string.settings_dest_grid to "Cuadrícula y carpetas",
        R.string.settings_dest_pages_dock to "Páginas y Dock",
        R.string.settings_dest_gestures to "Gestos",
        R.string.settings_dest_appearance to "Apariencia",
        R.string.settings_dest_wallpapers to "Fondos de pantalla",
        R.string.settings_dest_weather to "Clima y reloj",
        R.string.settings_dest_hidden_apps to "Apps ocultas",
        R.string.settings_dest_privacy to "Privacidad y buscador",
        R.string.settings_dest_backup to "Respaldo de layout",
        R.string.settings_dest_about to "Acerca de",
        R.string.settings_grid_columns to "Columnas",
        R.string.settings_grid_rows to "Filas",
        R.string.settings_folders_columns to "Columnas de carpeta",
        R.string.settings_folders_rows to "Filas de carpeta",
        R.string.settings_folders_auto_delete to "Eliminar carpetas vacías",
        R.string.settings_icon_size to "Tamaño de íconos",
        R.string.settings_spacing_horizontal to "Espaciado horizontal",
        R.string.settings_spacing_vertical to "Espaciado vertical",
        R.string.settings_icon_label_gap to "Separación ícono-texto",
        R.string.settings_margin_horizontal to "Margen horizontal",
        R.string.settings_margin_vertical to "Margen vertical",
        R.string.settings_labels_show to "Mostrar etiquetas",
        R.string.settings_auto_sort_criteria to "Criterio de ordenamiento",
        R.string.settings_dock_enabled to "Mostrar dock",
        R.string.settings_dock_count to "Cantidad en el dock",
        R.string.settings_dock_icon_size to "Tamaño de íconos del dock",
        R.string.settings_dock_padding_top to "Margen superior del dock",
        R.string.settings_dock_padding_bottom to "Margen inferior del dock",
        R.string.settings_dock_show_labels to "Etiquetas en el dock",
        R.string.settings_dock_position to "Posición del dock",
        R.string.settings_dock_search_pill to "Barra de búsqueda en el dock",
        R.string.settings_dock_suggested_apps to "Apps sugeridas en el dock",
        R.string.settings_dock_suggested_apps_sub to "Completa solo los huecos libres del dock con apps recientes que no estén fijadas ni en la primera página (si está lleno, no agrega nada)",
        R.string.settings_pages_manage to "Administrar páginas",
        R.string.settings_pages_infinite to "Páginas cíclicas",
        R.string.settings_pages_indicator to "Estilo del indicador",
        R.string.settings_pages_on_delete to "Al borrar una página",
        R.string.settings_gesture_swipe_down to "Deslizar hacia abajo",
        R.string.settings_gesture_swipe_up to "Deslizar hacia arriba",
        R.string.settings_gesture_double_tap to "Doble toque",
        R.string.settings_theme to "Tema",
        R.string.settings_color_palette to "Paleta de colores",
        R.string.settings_orientation_title to "Orientación de pantalla",
        R.string.settings_icon_shape to "Forma de íconos",
        R.string.settings_folder_shape to "Forma de carpetas",
        R.string.settings_themed_icons to "Íconos temáticos",
        R.string.settings_notification_badges to "Puntos de notificación",
        R.string.settings_surface_style to "Estilo de superficie",
        R.string.settings_opacity_dock to "Opacidad del dock",
        R.string.settings_opacity_folders to "Opacidad de carpetas",
        R.string.settings_opacity_widgets to "Opacidad de widgets",
        R.string.settings_glass_blur to "Desenfoque de cristal",
        R.string.settings_reduce_glass to "Reducir efectos de cristal",
        R.string.settings_haptics_title to "Vibración háptica",
        R.string.settings_haptics_sub to "Respuesta táctil en gestos y acciones",
        R.string.wallpaper_rotation_source to "Origen de rotación",
        R.string.wallpaper_rotation_frequency to "Frecuencia de rotación",
        R.string.wallpaper_rotation_unmetered_only to "Solo con Wi-Fi",
        R.string.wallpaper_parallax_enabled to "Efecto parallax",
        R.string.wallpaper_parallax_mode to "Modo de parallax",
        R.string.wallpaper_parallax_single_page to "Parallax en una sola página",
        R.string.wallpaper_use_system to "Usar fondo del sistema",
        R.string.wallpaper_api_key_label to "API key de Wallhaven",
        R.string.wallpaper_storage_section to "Almacenamiento de fondos",
        R.string.settings_weather_use_device_location to "Ubicación aproximada",
        R.string.settings_weather_use_device_location_sub to "Usar la ubicación de Android para el clima",
        R.string.settings_weather_city_label to "Ciudad",
        R.string.settings_weather_date_format_label to "Formato de fecha",
        R.string.settings_weather_use_fahrenheit to "Usar Fahrenheit",
        R.string.settings_weather_24h to "Formato 24 horas",
        R.string.settings_weather_show_minmax to "Mostrar mínima y máxima",
        R.string.settings_protect_with_device_lock to "Proteger con bloqueo del dispositivo",
        R.string.settings_hidden_list_section to "Lista de apps ocultas",
        R.string.settings_privacy_tracking_title to "Registrar estadísticas de uso",
        R.string.settings_privacy_clear to "Limpiar historial y estadísticas",
        R.string.settings_backup_export to "Exportar layout",
        R.string.settings_backup_import to "Importar layout",
        R.string.settings_language_title to "Idioma",
        R.string.settings_language_dialog_title to "Elegir idioma",
        R.string.settings_default_launcher_title to "Launcher predeterminado",
        R.string.settings_default_launcher_subtitle to "Elegir Carpincho como pantalla de inicio",
        R.string.settings_about_version to "Versión",
        R.string.settings_about_license to "Licencia",
        R.string.settings_about_attributions to "Atribuciones"
    )

    private val resolver: (Int) -> String = { id -> fakeLabels[id].orEmpty() }

    @Test
    fun `query vacia devuelve lista vacia`() {
        assertTrue(searchSettings("", SettingsSearchCatalog.entries, resolver).isEmpty())
        assertTrue(searchSettings("   ", SettingsSearchCatalog.entries, resolver).isEmpty())
    }

    @Test
    fun `tokenizeSearchQuery reutiliza normalizacion Unicode sin tildes`() {
        assertEquals(
            listOf(AppSearchEngine.normalizeText("Tamaño"), AppSearchEngine.normalizeText("Ícono")),
            tokenizeSearchQuery("  Tamaño   Ícono  ")
        )
    }

    @Test
    fun `catalogo tiene ids unicos, targetId validos y cubre controles reales faltantes`() {
        val ids = SettingsSearchCatalog.entries.map { it.id }
        assertEquals("Hay ids duplicados en SettingsSearchCatalog", ids.size, ids.distinct().size)
        assertTrue(SettingsSearchCatalog.entries.all { it.targetId.isNotBlank() })

        val targetIds = SettingsSearchCatalog.entries.map { it.targetId }.toSet()
        val requiredTargets = setOf(
            SettingsTargetIds.GRID_COLUMNS,
            SettingsTargetIds.GRID_ROWS,
            SettingsTargetIds.ICON_SIZE,
            SettingsTargetIds.SHOW_LABELS,
            SettingsTargetIds.DOCK_ICON_SIZE,
            SettingsTargetIds.DOCK_SUGGESTED_APPS,
            SettingsTargetIds.NOTIFICATION_BADGES,
            SettingsTargetIds.OPACITY_WIDGETS,
            SettingsTargetIds.WALLPAPER_PARALLAX_ENABLED,
            SettingsTargetIds.WALLPAPER_ROTATION_FREQUENCY,
            SettingsTargetIds.ORIENTATION_MODE,
            SettingsTargetIds.WEATHER_24H,
            SettingsTargetIds.WEATHER_DEVICE_LOCATION,
            SettingsTargetIds.PRIVACY_TRACKING,
            SettingsTargetIds.BACKUP_EXPORT,
            SettingsTargetIds.APP_LANGUAGE
        )
        assertTrue(
            "Faltan controles clave en el índice: ${requiredTargets - targetIds}",
            targetIds.containsAll(requiredTargets)
        )
    }

    @Test
    fun `busqueda ignora mayusculas y tildes`() {
        val gridMatches = searchSettings("cuadricula", SettingsSearchCatalog.entries, resolver)
        assertTrue(gridMatches.any { it.destination == SettingsDestination.GRID })

        val locMatches = searchSettings("UBICACION", SettingsSearchCatalog.entries, resolver)
        assertTrue(locMatches.any { it.destination == SettingsDestination.WEATHER })

        val iconMatches = searchSettings("iconos", SettingsSearchCatalog.entries, resolver)
        assertTrue(iconMatches.any { it.destination == SettingsDestination.APPEARANCE })
    }

    @Test
    fun `busqueda multitermino encuentra opciones aunque los terminos esten desordenados`() {
        val iconSize = searchSettings("tamaño icono", SettingsSearchCatalog.entries, resolver)
        assertEquals(SettingsTargetIds.ICON_SIZE, iconSize.firstOrNull()?.targetId)

        val iconSizeReversed = searchSettings("icono tamano", SettingsSearchCatalog.entries, resolver)
        assertEquals(SettingsTargetIds.ICON_SIZE, iconSizeReversed.firstOrNull()?.targetId)

        val dockIconSize = searchSettings("dock tamano icono", SettingsSearchCatalog.entries, resolver)
        assertEquals(SettingsTargetIds.DOCK_ICON_SIZE, dockIconSize.firstOrNull()?.targetId)

        val badges = searchSettings("badge notificacion", SettingsSearchCatalog.entries, resolver)
        assertEquals(SettingsTargetIds.NOTIFICATION_BADGES, badges.firstOrNull()?.targetId)
    }

    @Test
    fun `ranking prioriza coincidencia exacta y prefijo de titulo sobre keywords`() {
        val exactTheme = searchSettings("tema", SettingsSearchCatalog.entries, resolver)
        assertEquals(SettingsTargetIds.THEME_MODE, exactTheme.firstOrNull()?.targetId)

        val exactColumns = searchSettings("columnas", SettingsSearchCatalog.entries, resolver)
        assertEquals(SettingsTargetIds.GRID_COLUMNS, exactColumns.firstOrNull()?.targetId)

        val exactExport = searchSettings("exportar layout", SettingsSearchCatalog.entries, resolver)
        assertEquals(SettingsTargetIds.BACKUP_EXPORT, exactExport.firstOrNull()?.targetId)
    }

    @Test
    fun `busqueda por keywords encuentra opciones especificas en ingles y espanol`() {
        val gpsMatches = searchSettings("coarse", SettingsSearchCatalog.entries, resolver)
        assertTrue(gpsMatches.any { it.targetId == SettingsTargetIds.WEATHER_DEVICE_LOCATION })

        val backupMatches = searchSettings("export", SettingsSearchCatalog.entries, resolver)
        assertTrue(backupMatches.any { it.targetId == SettingsTargetIds.BACKUP_EXPORT })

        val langMatches = searchSettings("english", SettingsSearchCatalog.entries, resolver)
        assertTrue(langMatches.any { it.opensLanguageDialog })

        val wallpaperParallax = searchSettings("parallax", SettingsSearchCatalog.entries, resolver)
        assertTrue(wallpaperParallax.any { it.destination == SettingsDestination.WALLPAPER_SETTINGS })
        val wallpaperApiKey = searchSettings("api key", SettingsSearchCatalog.entries, resolver)
        assertTrue(wallpaperApiKey.any { it.destination == SettingsDestination.WALLPAPER_SETTINGS })
    }

    @Test
    fun `consulta sin coincidencia total devuelve vacio`() {
        val unmatched = searchSettings("icono inexistente xyz", SettingsSearchCatalog.entries, resolver)
        assertTrue(unmatched.isEmpty())
    }

    @Test
    fun `SettingsNavigationState navega al destino, cambia tab de fondos y consume highlightTargetId`() {
        val initial = SettingsNavigationState()
        val navigated = initial.navigateTo(
            destination = SettingsDestination.WALLPAPERS,
            twoPane = false,
            wallpaperTab = WallpaperHubTab.SETTINGS,
            targetId = SettingsTargetIds.WALLPAPER_PARALLAX_ENABLED
        )

        assertEquals(SettingsDestination.WALLPAPERS, navigated.backStack.current)
        assertEquals(WallpaperHubTab.SETTINGS, navigated.wallpaperTab)
        assertEquals(SettingsTargetIds.WALLPAPER_PARALLAX_ENABLED, navigated.highlightTargetId)

        val wrongConsume = navigated.consumeHighlight(SettingsTargetIds.ICON_SIZE)
        assertEquals(SettingsTargetIds.WALLPAPER_PARALLAX_ENABLED, wrongConsume.highlightTargetId)

        val consumed = navigated.consumeHighlight(SettingsTargetIds.WALLPAPER_PARALLAX_ENABLED)
        assertNull(consumed.highlightTargetId)

        val twoPane = navigated.navigateTo(
            destination = SettingsDestination.GRID,
            twoPane = true,
            targetId = SettingsTargetIds.GRID_ROWS
        )
        assertEquals(listOf(SettingsDestination.HOME, SettingsDestination.GRID), twoPane.backStack.stack)
        assertEquals(SettingsTargetIds.GRID_ROWS, twoPane.highlightTargetId)
        assertFalse(twoPane.highlightTargetId.isNullOrBlank())
    }

    @Test
    fun `barra flotante inferior y subtitulo de resultados mantienen legibilidad y margen`() {
        assertEquals(
            "Clima y reloj",
            formatSettingsSearchResultSubtitle(summary = null, destinationTitle = "Clima y reloj")
        )
        assertEquals(
            "Clima y reloj",
            formatSettingsSearchResultSubtitle(summary = "  ", destinationTitle = "Clima y reloj")
        )
        assertEquals(
            "Clima y reloj",
            formatSettingsSearchResultSubtitle(summary = "Clima y reloj", destinationTitle = "Clima y reloj")
        )
        assertEquals(
            "Usar ubicación de Android • Clima y reloj",
            formatSettingsSearchResultSubtitle(
                summary = "Usar ubicación de Android",
                destinationTitle = "Clima y reloj"
            )
        )
        assertTrue(
            "La pill de telefono debe quedar centrada sin ocupar todo el ancho",
            resolveSettingsSearchPillMaxWidthDp(isTwoPaneSidebar = false) in 280..360
        )
        assertTrue(
            "La pill del sidebar debe adaptarse al ancho del panel lateral",
            resolveSettingsSearchPillMaxWidthDp(isTwoPaneSidebar = true) in 240..300
        )
        assertTrue(
            "El LazyColumn necesita padding inferior suficiente para no tapar el ultimo ajuste",
            SETTINGS_HOME_BOTTOM_PADDING_DP >= 88
        )
    }
}
