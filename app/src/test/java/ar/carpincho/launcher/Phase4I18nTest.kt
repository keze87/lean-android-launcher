/**
 * Qué hace: Pruebas TDD de la Fase 4 (i18n) para asegurar que destinos de Ajustes, tabs de Fondos,
 * menú contextual, clima y toasts de controladores no dependan de textos hardcodeados en español.
 * Cómo se usa: Ejecutar con ./gradlew testDebugUnitTest --tests "*Phase4I18nTest".
 */
package ar.carpincho.launcher

import ar.carpincho.launcher.ui.settings.SettingsDestination
import ar.carpincho.launcher.ui.settings.WallpaperHubTab
import ar.carpincho.launcher.ui.settings.labelResId
import ar.carpincho.launcher.ui.settings.titleResId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class Phase4I18nTest {

    private fun resolveProjectFile(relativePath: String): File =
        File(relativePath).takeIf { it.isFile } ?: File("app/$relativePath")

    @Test
    fun `todos los SettingsDestination y WallpaperHubTab tienen recurso unico`() {
        val destRes = SettingsDestination.entries.map { it.titleResId() }
        assertEquals(SettingsDestination.entries.size, destRes.distinct().size)

        val tabRes = WallpaperHubTab.entries.map { it.labelResId() }
        assertEquals(WallpaperHubTab.entries.size, tabRes.distinct().size)
    }

    @Test
    fun `AppContextMenuSheet no hardcodea textos de filas en espanol`() {
        val content = resolveProjectFile("src/main/java/ar/carpincho/launcher/ui/components/AppContextMenuSheet.kt").readText()
        val forbidden = listOf(
            "\"Quitar del dock\"",
            "\"Fijar en el dock\"",
            "\"Editar pantalla\"",
            "\"Información de la app\"",
            "\"Ocultar del launcher\"",
            "\"Abrir y editar apps\"",
            "\"Renombrar carpeta\"",
            "\"Quitar carpeta\""
        )
        for (literal in forbidden) {
            assertFalse("AppContextMenuSheet no debe hardcodear $literal", content.contains(literal))
        }
    }

    @Test
    fun `WorkspaceMutator y WallpaperController usan string resources para toasts`() {
        val mutator = resolveProjectFile("src/main/java/ar/carpincho/launcher/WorkspaceMutator.kt").readText()
        assertTrue(mutator.contains("R.string.toast_app_hidden"))
        assertFalse(mutator.contains("showToast(\"Aplicación ocultada\")"))
        assertFalse(mutator.contains("showToast(\"El dock está lleno\")"))

        val wallpaper = resolveProjectFile("src/main/java/ar/carpincho/launcher/WallpaperController.kt").readText()
        assertTrue(wallpaper.contains("R.string.toast_wallpaper_cache_cleared"))
        assertFalse(wallpaper.contains("showToast(\"Caché de fondos limpiado ✓\")"))
        assertFalse(wallpaper.contains("showToast(\"Fondo eliminado de la galería\")"))
    }
}
