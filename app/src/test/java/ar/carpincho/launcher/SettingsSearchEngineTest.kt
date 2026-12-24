/**
 * Qué hace: Pruebas TDD del buscador en Ajustes (normalización sin tildes, búsqueda por título/resumen/keywords bilingües y query vacía).
 * Cómo se usa: Ejecutar con ./gradlew testDebugUnitTest --tests "*SettingsSearchEngineTest".
 */
package ar.carpincho.launcher

import ar.carpincho.launcher.ui.settings.SettingsDestination
import ar.carpincho.launcher.ui.settings.SettingsSearchCatalog
import ar.carpincho.launcher.ui.settings.searchSettings
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSearchEngineTest {

    private val fakeLabels = mapOf(
        R.string.settings_dest_grid to "Cuadrícula y carpetas",
        R.string.settings_dest_weather to "Clima y reloj",
        R.string.settings_dest_appearance to "Apariencia",
        R.string.settings_dest_pages_dock to "Páginas y Dock",
        R.string.settings_dest_gestures to "Gestos",
        R.string.settings_dest_wallpapers to "Fondos de pantalla",
        R.string.settings_dest_hidden_apps to "Apps ocultas",
        R.string.settings_dest_privacy to "Privacidad y buscador",
        R.string.settings_dest_backup to "Respaldo de layout",
        R.string.settings_dest_about to "Acerca de",
        R.string.settings_search_item_location to "Ubicación aproximada",
        R.string.settings_search_item_location_sub to "Usar la ubicación de Android para el clima",
        R.string.settings_search_item_language to "Idioma",
        R.string.settings_search_item_language_sub to "Elegir idioma de la aplicación",
        R.string.settings_search_item_icon_shape to "Forma de íconos",
        R.string.settings_search_item_icon_shape_sub to "Cambiar silueta de apps y carpetas",
        R.string.settings_search_item_dock_suggestions to "Apps sugeridas en el dock",
        R.string.settings_search_item_dock_suggestions_sub to "Sugerencias locales según uso",
        R.string.settings_search_item_haptics to "Vibración háptica",
        R.string.settings_search_item_haptics_sub to "Respuesta táctil en gestos y acciones"
    )

    private val resolver: (Int) -> String = { id -> fakeLabels[id].orEmpty() }

    @Test
    fun `query vacia devuelve lista vacia`() {
        assertTrue(searchSettings("", SettingsSearchCatalog.entries, resolver).isEmpty())
        assertTrue(searchSettings("   ", SettingsSearchCatalog.entries, resolver).isEmpty())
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
    fun `busqueda por keywords encuentra opciones especificas en ingles y espanol`() {
        val gpsMatches = searchSettings("coarse", SettingsSearchCatalog.entries, resolver)
        assertTrue(gpsMatches.any { it.destination == SettingsDestination.WEATHER })

        val backupMatches = searchSettings("export", SettingsSearchCatalog.entries, resolver)
        assertTrue(backupMatches.any { it.destination == SettingsDestination.BACKUP })

        val langMatches = searchSettings("english", SettingsSearchCatalog.entries, resolver)
        assertTrue(langMatches.any { it.opensLanguageDialog })
    }
}
