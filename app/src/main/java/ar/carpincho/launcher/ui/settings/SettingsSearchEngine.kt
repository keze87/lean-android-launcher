/**
 * Qué hace: Índice de opciones reales de Ajustes y motor de búsqueda multitérmino con ranking y normalización compartida.
 * Cómo se usa: Llamar searchSettings(query, SettingsSearchCatalog.entries) { resId -> resources.getString(resId) } desde SettingsHomeContent.
 */
package ar.carpincho.launcher.ui.settings

import androidx.annotation.StringRes
import ar.carpincho.launcher.R
import ar.carpincho.launcher.domain.search.AppSearchEngine

/**
 * Identificadores estables de cada control individual en Ajustes para scroll y resaltado al abrir un resultado.
 */
object SettingsTargetIds {
    const val GRID_COLUMNS = "grid_columns"
    const val GRID_ROWS = "grid_rows"
    const val FOLDER_COLUMNS = "folder_columns"
    const val FOLDER_ROWS = "folder_rows"
    const val FOLDER_AUTO_DELETE = "folder_auto_delete"
    const val ICON_SIZE = "icon_size"
    const val SPACING_HORIZONTAL = "spacing_horizontal"
    const val SPACING_VERTICAL = "spacing_vertical"
    const val ICON_LABEL_GAP = "icon_label_gap"
    const val MARGIN_HORIZONTAL = "margin_horizontal"
    const val MARGIN_VERTICAL = "margin_vertical"
    const val SHOW_LABELS = "show_labels"

    const val SORT_MODE = "sort_mode"
    const val DOCK_ENABLED = "dock_enabled"
    const val DOCK_COUNT = "dock_count"
    const val DOCK_ICON_SIZE = "dock_icon_size"
    const val DOCK_PADDING_TOP = "dock_padding_top"
    const val DOCK_PADDING_BOTTOM = "dock_padding_bottom"
    const val DOCK_SHOW_LABELS = "dock_show_labels"
    const val DOCK_POSITION = "dock_position"
    const val DOCK_SEARCH_PILL = "dock_search_pill"
    const val DOCK_SUGGESTED_APPS = "dock_suggested_apps"
    const val PAGES_MANAGE = "pages_manage"
    const val PAGES_INFINITE = "pages_infinite"
    const val PAGES_INDICATOR = "pages_indicator"
    const val PAGES_ON_DELETE = "pages_on_delete"

    const val GESTURE_SWIPE_DOWN = "gesture_swipe_down"
    const val GESTURE_SWIPE_UP = "gesture_swipe_up"
    const val GESTURE_DOUBLE_TAP = "gesture_double_tap"

    const val THEME_MODE = "theme_mode"
    const val ACCENT_PALETTE = "accent_palette"
    const val ORIENTATION_MODE = "orientation_mode"
    const val ICON_SHAPE = "icon_shape"
    const val FOLDER_SHAPE = "folder_shape"
    const val THEMED_ICONS = "themed_icons"
    const val NOTIFICATION_BADGES = "notification_badges"
    const val SURFACE_STYLE = "surface_style"
    const val OPACITY_DOCK = "opacity_dock"
    const val OPACITY_FOLDERS = "opacity_folders"
    const val OPACITY_WIDGETS = "opacity_widgets"
    const val GLASS_BLUR = "glass_blur"
    const val REDUCE_GLASS = "reduce_glass"
    const val HAPTICS = "haptics"

    const val WALLPAPER_EXPLORE = "wallpaper_explore"
    const val WALLPAPER_GALLERY = "wallpaper_gallery"
    const val WALLPAPER_ROTATION_SOURCE = "wallpaper_rotation_source"
    const val WALLPAPER_ROTATION_FREQUENCY = "wallpaper_rotation_frequency"
    const val WALLPAPER_ROTATION_UNMETERED = "wallpaper_rotation_unmetered"
    const val WALLPAPER_PARALLAX_ENABLED = "wallpaper_parallax_enabled"
    const val WALLPAPER_PARALLAX_MODE = "wallpaper_parallax_mode"
    const val WALLPAPER_PARALLAX_SINGLE_PAGE = "wallpaper_parallax_single_page"
    const val WALLPAPER_USE_SYSTEM = "wallpaper_use_system"
    const val WALLPAPER_API_KEY = "wallpaper_api_key"
    const val WALLPAPER_STORAGE = "wallpaper_storage"

    const val WEATHER_DEVICE_LOCATION = "weather_device_location"
    const val WEATHER_CITY = "weather_city"
    const val WEATHER_DATE_FORMAT = "weather_date_format"
    const val WEATHER_FAHRENHEIT = "weather_fahrenheit"
    const val WEATHER_24H = "weather_24h"
    const val WEATHER_FORECAST = "weather_forecast"

    const val HIDDEN_APPS_LOCK = "hidden_apps_lock"
    const val HIDDEN_APPS_LIST = "hidden_apps_list"

    const val PRIVACY_TRACKING = "privacy_tracking"
    const val PRIVACY_CLEAR_HISTORY = "privacy_clear_history"

    const val BACKUP_EXPORT = "backup_export"
    const val BACKUP_IMPORT = "backup_import"

    const val APP_LANGUAGE = "app_language"
    const val DEFAULT_LAUNCHER = "default_launcher"

    const val ABOUT_VERSION = "about_version"
    const val ABOUT_LICENSE = "about_license"
    const val ABOUT_ATTRIBUTIONS = "about_attributions"
}

data class SettingsSearchDocument(
    val id: String,
    val destination: SettingsDestination,
    @param:StringRes val titleResId: Int,
    @param:StringRes val summaryResId: Int? = null,
    val keywords: List<String> = emptyList(),
    val targetId: String,
    val wallpaperTab: WallpaperHubTab? = null,
    val opensLanguageDialog: Boolean = false,
    val opensDefaultLauncher: Boolean = false
)

object SettingsSearchCatalog {
    val entries: List<SettingsSearchDocument> = listOf(
        // Cuadrícula y carpetas
        SettingsSearchDocument(
            id = "grid_columns",
            destination = SettingsDestination.GRID,
            titleResId = R.string.settings_grid_columns,
            keywords = listOf("grid", "cuadricula", "columnas", "columns", "ancho", "width", "apps"),
            targetId = SettingsTargetIds.GRID_COLUMNS
        ),
        SettingsSearchDocument(
            id = "grid_rows",
            destination = SettingsDestination.GRID,
            titleResId = R.string.settings_grid_rows,
            keywords = listOf("grid", "cuadricula", "filas", "rows", "alto", "height", "apps"),
            targetId = SettingsTargetIds.GRID_ROWS
        ),
        SettingsSearchDocument(
            id = "folder_columns",
            destination = SettingsDestination.GRID,
            titleResId = R.string.settings_folders_columns,
            keywords = listOf("folders", "carpetas", "columnas", "columns", "grid", "cuadricula"),
            targetId = SettingsTargetIds.FOLDER_COLUMNS
        ),
        SettingsSearchDocument(
            id = "folder_rows",
            destination = SettingsDestination.GRID,
            titleResId = R.string.settings_folders_rows,
            keywords = listOf("folders", "carpetas", "filas", "rows", "grid", "cuadricula"),
            targetId = SettingsTargetIds.FOLDER_ROWS
        ),
        SettingsSearchDocument(
            id = "folder_auto_delete",
            destination = SettingsDestination.GRID,
            titleResId = R.string.settings_folders_auto_delete,
            keywords = listOf("folders", "carpetas", "vacias", "empty", "borrar", "eliminar", "delete", "auto"),
            targetId = SettingsTargetIds.FOLDER_AUTO_DELETE
        ),
        SettingsSearchDocument(
            id = "icon_size",
            destination = SettingsDestination.GRID,
            titleResId = R.string.settings_icon_size,
            keywords = listOf("icon", "icono", "iconos", "tamano", "size", "escala", "scale", "grande", "chico"),
            targetId = SettingsTargetIds.ICON_SIZE
        ),
        SettingsSearchDocument(
            id = "spacing_horizontal",
            destination = SettingsDestination.GRID,
            titleResId = R.string.settings_spacing_horizontal,
            keywords = listOf("spacing", "espaciado", "horizontal", "separacion", "gap", "ancho"),
            targetId = SettingsTargetIds.SPACING_HORIZONTAL
        ),
        SettingsSearchDocument(
            id = "spacing_vertical",
            destination = SettingsDestination.GRID,
            titleResId = R.string.settings_spacing_vertical,
            keywords = listOf("spacing", "espaciado", "vertical", "separacion", "gap", "alto"),
            targetId = SettingsTargetIds.SPACING_VERTICAL
        ),
        SettingsSearchDocument(
            id = "icon_label_gap",
            destination = SettingsDestination.GRID,
            titleResId = R.string.settings_icon_label_gap,
            keywords = listOf("gap", "separacion", "icono", "icon", "texto", "label", "etiqueta"),
            targetId = SettingsTargetIds.ICON_LABEL_GAP
        ),
        SettingsSearchDocument(
            id = "margin_horizontal",
            destination = SettingsDestination.GRID,
            titleResId = R.string.settings_margin_horizontal,
            keywords = listOf("margin", "margen", "horizontal", "borde", "padding", "lateral"),
            targetId = SettingsTargetIds.MARGIN_HORIZONTAL
        ),
        SettingsSearchDocument(
            id = "margin_vertical",
            destination = SettingsDestination.GRID,
            titleResId = R.string.settings_margin_vertical,
            keywords = listOf("margin", "margen", "vertical", "borde", "padding", "arriba", "abajo"),
            targetId = SettingsTargetIds.MARGIN_VERTICAL
        ),
        SettingsSearchDocument(
            id = "show_labels",
            destination = SettingsDestination.GRID,
            titleResId = R.string.settings_labels_show,
            keywords = listOf("labels", "etiquetas", "nombres", "names", "texto", "text", "ocultar", "mostrar"),
            targetId = SettingsTargetIds.SHOW_LABELS
        ),

        // Páginas y Dock
        SettingsSearchDocument(
            id = "sort_mode",
            destination = SettingsDestination.PAGES_DOCK,
            titleResId = R.string.settings_auto_sort_criteria,
            keywords = listOf("sort", "orden", "ordenamiento", "alfabetico", "alphabetical", "manual", "frecuencia"),
            targetId = SettingsTargetIds.SORT_MODE
        ),
        SettingsSearchDocument(
            id = "dock_enabled",
            destination = SettingsDestination.PAGES_DOCK,
            titleResId = R.string.settings_dock_enabled,
            summaryResId = R.string.settings_dock_enabled_sub,
            keywords = listOf("dock", "barra", "mostrar", "ocultar", "enable", "disable"),
            targetId = SettingsTargetIds.DOCK_ENABLED
        ),
        SettingsSearchDocument(
            id = "dock_count",
            destination = SettingsDestination.PAGES_DOCK,
            titleResId = R.string.settings_dock_count,
            keywords = listOf("dock", "lugares", "slots", "cantidad", "count", "iconos", "icons"),
            targetId = SettingsTargetIds.DOCK_COUNT
        ),
        SettingsSearchDocument(
            id = "dock_icon_size",
            destination = SettingsDestination.PAGES_DOCK,
            titleResId = R.string.settings_dock_icon_size,
            keywords = listOf("dock", "icono", "icon", "iconos", "tamano", "size", "escala"),
            targetId = SettingsTargetIds.DOCK_ICON_SIZE
        ),
        SettingsSearchDocument(
            id = "dock_padding_top",
            destination = SettingsDestination.PAGES_DOCK,
            titleResId = R.string.settings_dock_padding_top,
            keywords = listOf("dock", "padding", "margen", "superior", "arriba", "top"),
            targetId = SettingsTargetIds.DOCK_PADDING_TOP
        ),
        SettingsSearchDocument(
            id = "dock_padding_bottom",
            destination = SettingsDestination.PAGES_DOCK,
            titleResId = R.string.settings_dock_padding_bottom,
            keywords = listOf("dock", "padding", "margen", "inferior", "abajo", "bottom"),
            targetId = SettingsTargetIds.DOCK_PADDING_BOTTOM
        ),
        SettingsSearchDocument(
            id = "dock_show_labels",
            destination = SettingsDestination.PAGES_DOCK,
            titleResId = R.string.settings_dock_show_labels,
            keywords = listOf("dock", "labels", "etiquetas", "nombres", "texto"),
            targetId = SettingsTargetIds.DOCK_SHOW_LABELS
        ),
        SettingsSearchDocument(
            id = "dock_position",
            destination = SettingsDestination.PAGES_DOCK,
            titleResId = R.string.settings_dock_position,
            summaryResId = R.string.settings_dock_position_hint,
            keywords = listOf("dock", "position", "posicion", "lateral", "abajo", "bottom", "side", "tablet", "foldable"),
            targetId = SettingsTargetIds.DOCK_POSITION
        ),
        SettingsSearchDocument(
            id = "dock_search_pill",
            destination = SettingsDestination.PAGES_DOCK,
            titleResId = R.string.settings_dock_search_pill,
            summaryResId = R.string.settings_dock_search_pill_sub,
            keywords = listOf("dock", "search", "buscador", "busqueda", "pill", "barra", "lupa"),
            targetId = SettingsTargetIds.DOCK_SEARCH_PILL
        ),
        SettingsSearchDocument(
            id = "dock_suggested_apps",
            destination = SettingsDestination.PAGES_DOCK,
            titleResId = R.string.settings_dock_suggested_apps,
            summaryResId = R.string.settings_dock_suggested_apps_sub,
            keywords = listOf("suggested", "sugeridas", "sugerencias", "dock", "frecuentes", "recent", "recientes", "uso"),
            targetId = SettingsTargetIds.DOCK_SUGGESTED_APPS
        ),
        SettingsSearchDocument(
            id = "pages_manage",
            destination = SettingsDestination.PAGES_DOCK,
            titleResId = R.string.settings_pages_manage,
            keywords = listOf("pages", "paginas", "agregar", "crear", "reordenar", "borrar", "eliminar", "manage"),
            targetId = SettingsTargetIds.PAGES_MANAGE
        ),
        SettingsSearchDocument(
            id = "pages_infinite",
            destination = SettingsDestination.PAGES_DOCK,
            titleResId = R.string.settings_pages_infinite,
            keywords = listOf("pages", "paginas", "ciclicas", "cyclic", "infinito", "infinite", "loop"),
            targetId = SettingsTargetIds.PAGES_INFINITE
        ),
        SettingsSearchDocument(
            id = "pages_indicator",
            destination = SettingsDestination.PAGES_DOCK,
            titleResId = R.string.settings_pages_indicator,
            keywords = listOf("indicator", "indicador", "puntos", "dots", "barra", "pages", "paginas"),
            targetId = SettingsTargetIds.PAGES_INDICATOR
        ),
        SettingsSearchDocument(
            id = "pages_on_delete",
            destination = SettingsDestination.PAGES_DOCK,
            titleResId = R.string.settings_pages_on_delete,
            keywords = listOf("pages", "paginas", "borrar", "eliminar", "delete", "mover", "policy"),
            targetId = SettingsTargetIds.PAGES_ON_DELETE
        ),

        // Gestos
        SettingsSearchDocument(
            id = "gesture_swipe_down",
            destination = SettingsDestination.GESTURES,
            titleResId = R.string.settings_gesture_swipe_down,
            summaryResId = R.string.settings_gesture_swipe_down_sub,
            keywords = listOf("gesture", "gesto", "swipe", "deslizar", "abajo", "down", "notificaciones", "notifications"),
            targetId = SettingsTargetIds.GESTURE_SWIPE_DOWN
        ),
        SettingsSearchDocument(
            id = "gesture_swipe_up",
            destination = SettingsDestination.GESTURES,
            titleResId = R.string.settings_gesture_swipe_up,
            summaryResId = R.string.settings_gesture_swipe_up_sub,
            keywords = listOf("gesture", "gesto", "swipe", "deslizar", "arriba", "up", "buscador", "search"),
            targetId = SettingsTargetIds.GESTURE_SWIPE_UP
        ),
        SettingsSearchDocument(
            id = "gesture_double_tap",
            destination = SettingsDestination.GESTURES,
            titleResId = R.string.settings_gesture_double_tap,
            summaryResId = R.string.settings_gesture_double_tap_sub,
            keywords = listOf("gesture", "gesto", "double tap", "doble toque", "tap", "pantalla", "screen"),
            targetId = SettingsTargetIds.GESTURE_DOUBLE_TAP
        ),

        // Apariencia
        SettingsSearchDocument(
            id = "theme_mode",
            destination = SettingsDestination.APPEARANCE,
            titleResId = R.string.settings_theme,
            keywords = listOf("theme", "tema", "oscuro", "dark", "claro", "light", "sistema", "system", "modo"),
            targetId = SettingsTargetIds.THEME_MODE
        ),
        SettingsSearchDocument(
            id = "accent_palette",
            destination = SettingsDestination.APPEARANCE,
            titleResId = R.string.settings_color_palette,
            keywords = listOf("palette", "paleta", "color", "colores", "acento", "accent", "material you", "dinamico", "carpincho"),
            targetId = SettingsTargetIds.ACCENT_PALETTE
        ),
        SettingsSearchDocument(
            id = "orientation_mode",
            destination = SettingsDestination.APPEARANCE,
            titleResId = R.string.settings_orientation_title,
            summaryResId = R.string.settings_orientation_sub,
            keywords = listOf("orientation", "orientacion", "rotacion", "rotation", "portrait", "landscape", "horizontal", "vertical"),
            targetId = SettingsTargetIds.ORIENTATION_MODE
        ),
        SettingsSearchDocument(
            id = "icon_shape",
            destination = SettingsDestination.APPEARANCE,
            titleResId = R.string.settings_icon_shape,
            keywords = listOf("icon", "icono", "iconos", "forma", "shape", "silueta", "squircle", "circle", "circulo", "carpincho", "cookie"),
            targetId = SettingsTargetIds.ICON_SHAPE
        ),
        SettingsSearchDocument(
            id = "folder_shape",
            destination = SettingsDestination.APPEARANCE,
            titleResId = R.string.settings_folder_shape,
            keywords = listOf("folder", "carpeta", "carpetas", "forma", "shape", "silueta", "icono"),
            targetId = SettingsTargetIds.FOLDER_SHAPE
        ),
        SettingsSearchDocument(
            id = "themed_icons",
            destination = SettingsDestination.APPEARANCE,
            titleResId = R.string.settings_themed_icons,
            summaryResId = R.string.settings_themed_icons_sub,
            keywords = listOf("themed", "tematicos", "monocromatico", "monochrome", "icon", "icono", "iconos"),
            targetId = SettingsTargetIds.THEMED_ICONS
        ),
        SettingsSearchDocument(
            id = "notification_badges",
            destination = SettingsDestination.APPEARANCE,
            titleResId = R.string.settings_notification_badges,
            summaryResId = R.string.settings_notification_badges_sub,
            keywords = listOf("notification", "notificacion", "notificaciones", "badge", "badges", "punto", "puntos", "contador", "dot"),
            targetId = SettingsTargetIds.NOTIFICATION_BADGES
        ),
        SettingsSearchDocument(
            id = "surface_style",
            destination = SettingsDestination.APPEARANCE,
            titleResId = R.string.settings_surface_style,
            summaryResId = R.string.settings_surface_style_sub,
            keywords = listOf("glass", "cristal", "vidrio", "superficie", "surface", "liquid", "solido", "material", "blur"),
            targetId = SettingsTargetIds.SURFACE_STYLE
        ),
        SettingsSearchDocument(
            id = "opacity_dock",
            destination = SettingsDestination.APPEARANCE,
            titleResId = R.string.settings_opacity_dock,
            keywords = listOf("opacity", "opacidad", "transparencia", "dock", "alpha", "glass", "cristal"),
            targetId = SettingsTargetIds.OPACITY_DOCK
        ),
        SettingsSearchDocument(
            id = "opacity_folders",
            destination = SettingsDestination.APPEARANCE,
            titleResId = R.string.settings_opacity_folders,
            keywords = listOf("opacity", "opacidad", "transparencia", "folder", "carpeta", "carpetas", "glass"),
            targetId = SettingsTargetIds.OPACITY_FOLDERS
        ),
        SettingsSearchDocument(
            id = "opacity_widgets",
            destination = SettingsDestination.APPEARANCE,
            titleResId = R.string.settings_opacity_widgets,
            keywords = listOf("opacity", "opacidad", "transparencia", "widget", "widgets", "clima", "reloj", "glass"),
            targetId = SettingsTargetIds.OPACITY_WIDGETS
        ),
        SettingsSearchDocument(
            id = "glass_blur",
            destination = SettingsDestination.APPEARANCE,
            titleResId = R.string.settings_glass_blur,
            keywords = listOf("blur", "desenfoque", "cristal", "glass", "vidrio", "difuminado"),
            targetId = SettingsTargetIds.GLASS_BLUR
        ),
        SettingsSearchDocument(
            id = "reduce_glass",
            destination = SettingsDestination.APPEARANCE,
            titleResId = R.string.settings_reduce_glass,
            summaryResId = R.string.settings_reduce_glass_sub,
            keywords = listOf("reduce", "reducir", "glass", "cristal", "vidrio", "animaciones", "rendimiento", "performance", "bateria"),
            targetId = SettingsTargetIds.REDUCE_GLASS
        ),
        SettingsSearchDocument(
            id = "haptics",
            destination = SettingsDestination.APPEARANCE,
            titleResId = R.string.settings_haptics_title,
            summaryResId = R.string.settings_haptics_sub,
            keywords = listOf("haptics", "haptica", "vibracion", "vibration", "tactil", "feedback"),
            targetId = SettingsTargetIds.HAPTICS
        ),

        // Fondos de pantalla
        SettingsSearchDocument(
            id = "wallpaper_explore",
            destination = SettingsDestination.WALLPAPERS,
            titleResId = R.string.wallpaper_hub_tab_explore,
            keywords = listOf("wallpaper", "fondo", "fondos", "wallhaven", "explorar", "buscar", "online"),
            targetId = SettingsTargetIds.WALLPAPER_EXPLORE,
            wallpaperTab = WallpaperHubTab.EXPLORE
        ),
        SettingsSearchDocument(
            id = "wallpaper_gallery",
            destination = SettingsDestination.WALLPAPERS,
            titleResId = R.string.wallpaper_hub_tab_gallery,
            keywords = listOf("wallpaper", "fondo", "fondos", "galeria", "gallery", "local", "importar", "favoritos"),
            targetId = SettingsTargetIds.WALLPAPER_GALLERY,
            wallpaperTab = WallpaperHubTab.GALLERY
        ),
        SettingsSearchDocument(
            id = "wallpaper_rotation_source",
            destination = SettingsDestination.WALLPAPERS,
            titleResId = R.string.wallpaper_rotation_source,
            keywords = listOf("wallpaper", "fondo", "rotacion", "rotation", "origen", "source", "wallhaven", "galeria"),
            targetId = SettingsTargetIds.WALLPAPER_ROTATION_SOURCE,
            wallpaperTab = WallpaperHubTab.SETTINGS
        ),
        SettingsSearchDocument(
            id = "wallpaper_rotation_frequency",
            destination = SettingsDestination.WALLPAPERS,
            titleResId = R.string.wallpaper_rotation_frequency,
            keywords = listOf("wallpaper", "fondo", "rotacion", "rotation", "frecuencia", "intervalo", "timer", "auto"),
            targetId = SettingsTargetIds.WALLPAPER_ROTATION_FREQUENCY,
            wallpaperTab = WallpaperHubTab.SETTINGS
        ),
        SettingsSearchDocument(
            id = "wallpaper_rotation_unmetered",
            destination = SettingsDestination.WALLPAPERS,
            titleResId = R.string.wallpaper_rotation_unmetered_only,
            summaryResId = R.string.wallpaper_rotation_unmetered_sub,
            keywords = listOf("wifi", "unmetered", "datos", "mobile", "wallpaper", "fondo", "rotacion"),
            targetId = SettingsTargetIds.WALLPAPER_ROTATION_UNMETERED,
            wallpaperTab = WallpaperHubTab.SETTINGS
        ),
        SettingsSearchDocument(
            id = "wallpaper_parallax_enabled",
            destination = SettingsDestination.WALLPAPERS,
            titleResId = R.string.wallpaper_parallax_enabled,
            keywords = listOf("parallax", "paralaje", "fondo", "wallpaper", "movimiento", "scroll", "tilt"),
            targetId = SettingsTargetIds.WALLPAPER_PARALLAX_ENABLED,
            wallpaperTab = WallpaperHubTab.SETTINGS
        ),
        SettingsSearchDocument(
            id = "wallpaper_parallax_mode",
            destination = SettingsDestination.WALLPAPERS,
            titleResId = R.string.wallpaper_parallax_mode,
            keywords = listOf("parallax", "modo", "tilt", "inclinacion", "gyro", "giroscopio", "swipe", "fondo"),
            targetId = SettingsTargetIds.WALLPAPER_PARALLAX_MODE,
            wallpaperTab = WallpaperHubTab.SETTINGS
        ),
        SettingsSearchDocument(
            id = "wallpaper_parallax_single_page",
            destination = SettingsDestination.WALLPAPERS,
            titleResId = R.string.wallpaper_parallax_single_page,
            summaryResId = R.string.wallpaper_parallax_single_page_sub,
            keywords = listOf("parallax", "una pagina", "single page", "fondo", "wallpaper"),
            targetId = SettingsTargetIds.WALLPAPER_PARALLAX_SINGLE_PAGE,
            wallpaperTab = WallpaperHubTab.SETTINGS
        ),
        SettingsSearchDocument(
            id = "wallpaper_use_system",
            destination = SettingsDestination.WALLPAPERS,
            titleResId = R.string.wallpaper_use_system,
            summaryResId = R.string.wallpaper_use_system_sub,
            keywords = listOf("system", "sistema", "android", "live wallpaper", "fondo animado", "wallpaper"),
            targetId = SettingsTargetIds.WALLPAPER_USE_SYSTEM,
            wallpaperTab = WallpaperHubTab.SETTINGS
        ),
        SettingsSearchDocument(
            id = "wallpaper_api_key",
            destination = SettingsDestination.WALLPAPERS,
            titleResId = R.string.wallpaper_api_key_label,
            keywords = listOf("api", "key", "clave", "token", "wallhaven", "nsfw", "wallpaper"),
            targetId = SettingsTargetIds.WALLPAPER_API_KEY,
            wallpaperTab = WallpaperHubTab.SETTINGS
        ),
        SettingsSearchDocument(
            id = "wallpaper_storage",
            destination = SettingsDestination.WALLPAPERS,
            titleResId = R.string.wallpaper_storage_section,
            keywords = listOf("storage", "almacenamiento", "cache", "espacio", "limpiar", "clear", "wallpaper", "fondo"),
            targetId = SettingsTargetIds.WALLPAPER_STORAGE,
            wallpaperTab = WallpaperHubTab.SETTINGS
        ),

        // Clima y reloj
        SettingsSearchDocument(
            id = "weather_device_location",
            destination = SettingsDestination.WEATHER,
            titleResId = R.string.settings_weather_use_device_location,
            summaryResId = R.string.settings_weather_use_device_location_sub,
            keywords = listOf("location", "ubicacion", "gps", "coarse", "aproximada", "permiso", "permission", "weather", "clima"),
            targetId = SettingsTargetIds.WEATHER_DEVICE_LOCATION
        ),
        SettingsSearchDocument(
            id = "weather_city",
            destination = SettingsDestination.WEATHER,
            titleResId = R.string.settings_weather_city_label,
            keywords = listOf("city", "ciudad", "wttr", "weather", "clima", "localidad", "ubicacion"),
            targetId = SettingsTargetIds.WEATHER_CITY
        ),
        SettingsSearchDocument(
            id = "weather_date_format",
            destination = SettingsDestination.WEATHER,
            titleResId = R.string.settings_weather_date_format_label,
            keywords = listOf("date", "fecha", "format", "formato", "clock", "reloj", "widget"),
            targetId = SettingsTargetIds.WEATHER_DATE_FORMAT
        ),
        SettingsSearchDocument(
            id = "weather_fahrenheit",
            destination = SettingsDestination.WEATHER,
            titleResId = R.string.settings_weather_use_fahrenheit,
            keywords = listOf("fahrenheit", "celsius", "temperatura", "temperature", "unidades", "units", "clima", "weather"),
            targetId = SettingsTargetIds.WEATHER_FAHRENHEIT
        ),
        SettingsSearchDocument(
            id = "weather_24h",
            destination = SettingsDestination.WEATHER,
            titleResId = R.string.settings_weather_24h,
            keywords = listOf("24h", "12h", "am", "pm", "hora", "reloj", "clock", "formato", "widget"),
            targetId = SettingsTargetIds.WEATHER_24H
        ),
        SettingsSearchDocument(
            id = "weather_forecast",
            destination = SettingsDestination.WEATHER,
            titleResId = R.string.settings_weather_show_minmax,
            keywords = listOf("minmax", "minima", "maxima", "pronostico", "forecast", "clima", "weather", "widget"),
            targetId = SettingsTargetIds.WEATHER_FORECAST
        ),

        // Apps ocultas
        SettingsSearchDocument(
            id = "hidden_apps_lock",
            destination = SettingsDestination.HIDDEN_APPS,
            titleResId = R.string.settings_protect_with_device_lock,
            keywords = listOf("hidden", "ocultas", "lock", "bloqueo", "biometric", "huella", "pin", "patron", "seguridad", "security"),
            targetId = SettingsTargetIds.HIDDEN_APPS_LOCK
        ),
        SettingsSearchDocument(
            id = "hidden_apps_list",
            destination = SettingsDestination.HIDDEN_APPS,
            titleResId = R.string.settings_hidden_list_section,
            keywords = listOf("hidden", "ocultas", "esconder", "hide", "mostrar", "unhide", "apps"),
            targetId = SettingsTargetIds.HIDDEN_APPS_LIST
        ),

        // Privacidad y buscador
        SettingsSearchDocument(
            id = "privacy_tracking",
            destination = SettingsDestination.PRIVACY,
            titleResId = R.string.settings_privacy_tracking_title,
            summaryResId = R.string.settings_privacy_tracking_sub,
            keywords = listOf("privacy", "privacidad", "stats", "estadisticas", "uso", "usage", "tracking", "sugerencias"),
            targetId = SettingsTargetIds.PRIVACY_TRACKING
        ),
        SettingsSearchDocument(
            id = "privacy_clear_history",
            destination = SettingsDestination.PRIVACY,
            titleResId = R.string.settings_privacy_clear,
            keywords = listOf("clear", "limpiar", "borrar", "historial", "history", "stats", "estadisticas", "privacidad", "buscador"),
            targetId = SettingsTargetIds.PRIVACY_CLEAR_HISTORY
        ),

        // Respaldo
        SettingsSearchDocument(
            id = "backup_export",
            destination = SettingsDestination.BACKUP,
            titleResId = R.string.settings_backup_export,
            summaryResId = R.string.settings_backup_export_sub,
            keywords = listOf("backup", "respaldo", "export", "exportar", "guardar", "json", "layout"),
            targetId = SettingsTargetIds.BACKUP_EXPORT
        ),
        SettingsSearchDocument(
            id = "backup_import",
            destination = SettingsDestination.BACKUP,
            titleResId = R.string.settings_backup_import,
            summaryResId = R.string.settings_backup_import_sub,
            keywords = listOf("backup", "respaldo", "import", "importar", "restaurar", "restore", "json", "layout"),
            targetId = SettingsTargetIds.BACKUP_IMPORT
        ),

        // Sistema (HOME)
        SettingsSearchDocument(
            id = "app_language",
            destination = SettingsDestination.HOME,
            titleResId = R.string.settings_language_title,
            summaryResId = R.string.settings_language_dialog_title,
            keywords = listOf("language", "idioma", "english", "ingles", "spanish", "espanol", "locale"),
            targetId = SettingsTargetIds.APP_LANGUAGE,
            opensLanguageDialog = true
        ),
        SettingsSearchDocument(
            id = "default_launcher",
            destination = SettingsDestination.HOME,
            titleResId = R.string.settings_default_launcher_title,
            summaryResId = R.string.settings_default_launcher_subtitle,
            keywords = listOf("default", "predeterminado", "launcher", "inicio", "home", "principal", "android"),
            targetId = SettingsTargetIds.DEFAULT_LAUNCHER,
            opensDefaultLauncher = true
        ),

        // Acerca de
        SettingsSearchDocument(
            id = "about_version",
            destination = SettingsDestination.ABOUT,
            titleResId = R.string.settings_about_version,
            keywords = listOf("about", "acerca", "version", "compilacion", "build"),
            targetId = SettingsTargetIds.ABOUT_VERSION
        ),
        SettingsSearchDocument(
            id = "about_license",
            destination = SettingsDestination.ABOUT,
            titleResId = R.string.settings_about_license,
            keywords = listOf("about", "acerca", "license", "licencia", "mit"),
            targetId = SettingsTargetIds.ABOUT_LICENSE
        ),
        SettingsSearchDocument(
            id = "about_attributions",
            destination = SettingsDestination.ABOUT,
            titleResId = R.string.settings_about_attributions,
            keywords = listOf("about", "acerca", "attributions", "atribuciones", "creditos", "credits", "open source"),
            targetId = SettingsTargetIds.ABOUT_ATTRIBUTIONS
        )
    )
}

private val WHITESPACE_REGEX = Regex("\\s+")

/**
 * Divide y normaliza una consulta de Ajustes reutilizando AppSearchEngine.normalizeText().
 */
internal fun tokenizeSearchQuery(query: String): List<String> =
    AppSearchEngine.normalizeText(query)
        .split(WHITESPACE_REGEX)
        .filter { it.isNotEmpty() }

fun searchSettings(
    query: String,
    entries: List<SettingsSearchDocument>,
    resolveText: (Int) -> String
): List<SettingsSearchDocument> {
    val tokens = tokenizeSearchQuery(query)
    if (tokens.isEmpty()) return emptyList()
    val fullQuery = tokens.joinToString(" ")

    return entries.mapIndexedNotNull { index, doc ->
        val score = scoreDocument(fullQuery, tokens, doc, resolveText) ?: return@mapIndexedNotNull null
        Triple(score, resolveText(doc.titleResId).length, index to doc)
    }
        .sortedWith(
            compareByDescending<Triple<Int, Int, Pair<Int, SettingsSearchDocument>>> { it.first }
                .thenBy { it.second }
                .thenBy { it.third.first }
        )
        .map { it.third.second }
}

private fun scoreDocument(
    fullQuery: String,
    tokens: List<String>,
    doc: SettingsSearchDocument,
    resolveText: (Int) -> String
): Int? {
    val title = AppSearchEngine.normalizeText(resolveText(doc.titleResId))
    val titleWords = title.split(WHITESPACE_REGEX).filter { it.isNotEmpty() }
    val summary = doc.summaryResId?.let { AppSearchEngine.normalizeText(resolveText(it)) }.orEmpty()
    val destTitle = AppSearchEngine.normalizeText(resolveText(doc.destination.titleResId()))
    val keywords = doc.keywords.map { AppSearchEngine.normalizeText(it) }

    var score = when {
        title == fullQuery -> 1000
        title.startsWith(fullQuery) -> 600
        title.contains(fullQuery) -> 350
        else -> 0
    }

    for (token in tokens) {
        val tokenScore = when {
            titleWords.any { it == token } -> 120
            title.startsWith(token) || titleWords.any { it.startsWith(token) } -> 100
            title.contains(token) -> 80
            keywords.any { it == token } -> 55
            summary.contains(token) -> 45
            destTitle.contains(token) -> 35
            keywords.any { it.startsWith(token) } -> 30
            keywords.any { it.contains(token) } -> 20
            else -> return null
        }
        score += tokenScore
    }

    return score
}
