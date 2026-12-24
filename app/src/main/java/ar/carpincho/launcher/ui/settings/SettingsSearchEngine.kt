/**
 * Qué hace: Catálogo y motor de búsqueda normalizado (sin mayúsculas ni tildes) para las pantallas y opciones clave de Ajustes.
 * Cómo se usa: Llamar searchSettings(query, SettingsSearchCatalog.entries) { resId -> context.getString(resId) } desde SettingsHomeContent.
 */
package ar.carpincho.launcher.ui.settings

import androidx.annotation.StringRes
import ar.carpincho.launcher.R
import java.text.Normalizer
import java.util.Locale

data class SettingsSearchEntry(
    val destination: SettingsDestination,
    @param:StringRes val titleResId: Int,
    @param:StringRes val summaryResId: Int? = null,
    val keywords: List<String> = emptyList(),
    val opensLanguageDialog: Boolean = false
)

object SettingsSearchCatalog {
    val entries: List<SettingsSearchEntry> = listOf(
        SettingsSearchEntry(
            destination = SettingsDestination.GRID,
            titleResId = R.string.settings_dest_grid,
            keywords = listOf("grid", "cuadricula", "columnas", "filas", "espaciado", "carpetas", "folders", "icon size", "tamano")
        ),
        SettingsSearchEntry(
            destination = SettingsDestination.PAGES_DOCK,
            titleResId = R.string.settings_dest_pages_dock,
            keywords = listOf("pages", "paginas", "dock", "ciclicas", "cyclic", "orden", "sort", "indicador", "indicator")
        ),
        SettingsSearchEntry(
            destination = SettingsDestination.PAGES_DOCK,
            titleResId = R.string.settings_search_item_dock_suggestions,
            summaryResId = R.string.settings_search_item_dock_suggestions_sub,
            keywords = listOf("suggested", "sugeridas", "sugerencias", "dock", "frecuentes", "recent", "uso")
        ),
        SettingsSearchEntry(
            destination = SettingsDestination.GESTURES,
            titleResId = R.string.settings_dest_gestures,
            keywords = listOf("gestures", "gestos", "swipe", "deslizar", "doble toque", "double tap", "notificaciones", "quick settings")
        ),
        SettingsSearchEntry(
            destination = SettingsDestination.APPEARANCE,
            titleResId = R.string.settings_dest_appearance,
            keywords = listOf("appearance", "apariencia", "tema", "theme", "oscuro", "dark", "claro", "light", "paleta", "palette", "glass", "cristal", "vidrio", "blur")
        ),
        SettingsSearchEntry(
            destination = SettingsDestination.APPEARANCE,
            titleResId = R.string.settings_search_item_icon_shape,
            summaryResId = R.string.settings_search_item_icon_shape_sub,
            keywords = listOf("icon", "icono", "forma", "shape", "squircle", "circle", "carpincho", "cookie", "themed", "monocromatico", "badges", "puntos")
        ),
        SettingsSearchEntry(
            destination = SettingsDestination.APPEARANCE,
            titleResId = R.string.settings_search_item_haptics,
            summaryResId = R.string.settings_search_item_haptics_sub,
            keywords = listOf("haptics", "haptica", "vibracion", "vibration", "tactil")
        ),
        SettingsSearchEntry(
            destination = SettingsDestination.WALLPAPERS,
            titleResId = R.string.settings_dest_wallpapers,
            keywords = listOf("wallpaper", "fondo", "wallhaven", "galeria", "gallery", "parallax", "tilt", "inclinacion", "rotacion")
        ),
        SettingsSearchEntry(
            destination = SettingsDestination.WEATHER,
            titleResId = R.string.settings_dest_weather,
            keywords = listOf("weather", "clima", "reloj", "clock", "wttr", "ciudad", "city", "fecha", "date", "fahrenheit", "celsius", "24h", "12h")
        ),
        SettingsSearchEntry(
            destination = SettingsDestination.WEATHER,
            titleResId = R.string.settings_search_item_location,
            summaryResId = R.string.settings_search_item_location_sub,
            keywords = listOf("location", "ubicacion", "gps", "coarse", "aproximada", "android", "permiso", "permission", "weather", "clima")
        ),
        SettingsSearchEntry(
            destination = SettingsDestination.HIDDEN_APPS,
            titleResId = R.string.settings_dest_hidden_apps,
            keywords = listOf("hidden", "ocultas", "esconder", "hide", "bloqueo", "lock", "biometric", "huella")
        ),
        SettingsSearchEntry(
            destination = SettingsDestination.PRIVACY,
            titleResId = R.string.settings_dest_privacy,
            keywords = listOf("privacy", "privacidad", "historial", "history", "stats", "estadisticas", "buscador", "search")
        ),
        SettingsSearchEntry(
            destination = SettingsDestination.BACKUP,
            titleResId = R.string.settings_dest_backup,
            keywords = listOf("backup", "respaldo", "export", "exportar", "import", "importar", "json", "layout")
        ),
        SettingsSearchEntry(
            destination = SettingsDestination.HOME,
            titleResId = R.string.settings_search_item_language,
            summaryResId = R.string.settings_search_item_language_sub,
            keywords = listOf("language", "idioma", "english", "ingles", "spanish", "espanol", "locale"),
            opensLanguageDialog = true
        ),
        SettingsSearchEntry(
            destination = SettingsDestination.ABOUT,
            titleResId = R.string.settings_dest_about,
            keywords = listOf("about", "acerca", "version", "licencia", "license", "mit", "atribuciones", "attributions")
        )
    )
}

private val DIACRITICS_REGEX = Regex("""\p{InCombiningDiacriticalMarks}+""")

internal fun normalizeSearchToken(raw: String): String =
    Normalizer.normalize(raw.trim().lowercase(Locale.ROOT), Normalizer.Form.NFD)
        .replace(DIACRITICS_REGEX, "")

fun searchSettings(
    query: String,
    entries: List<SettingsSearchEntry>,
    resolveText: (Int) -> String
): List<SettingsSearchEntry> {
    val needle = normalizeSearchToken(query)
    if (needle.isEmpty()) return emptyList()
    return entries.filter { entry ->
        val title = normalizeSearchToken(resolveText(entry.titleResId))
        val summary = entry.summaryResId?.let { normalizeSearchToken(resolveText(it)) }.orEmpty()
        val destTitle = normalizeSearchToken(resolveText(entry.destination.titleResId()))
        title.contains(needle) ||
            summary.contains(needle) ||
            destTitle.contains(needle) ||
            entry.keywords.any { normalizeSearchToken(it).contains(needle) }
    }
}
