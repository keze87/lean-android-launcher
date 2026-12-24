/**
 * Qué hace: Tests de regresión TDD para los bugs de foldables y pantallas externas detectados en revisión
 * (onUpdateDock con activeProfile local, orientación en MainActivity reactiva al tamaño de ventana,
 * preloadWallpaperInBackground con tamaño de ventana real, strings localizados y limpieza de imports).
 * Cómo se usa: Ejecutar con ./gradlew testDebugUnitTest --tests "*FoldableReviewFixesTest".
 */
package ar.carpincho.launcher

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class FoldableReviewFixesTest {

    private fun resolveProjectFile(relativePath: String): File =
        File(relativePath).takeIf { it.isFile } ?: File("app/$relativePath")

    @Test
    fun `SettingsActivity guarda Dock usando activeProfile local y no deja onConfigurationChanged vacio ni strings hardcodeados`() {
        val src = resolveProjectFile("src/main/java/ar/carpincho/launcher/ui/settings/SettingsActivity.kt").readText()
        assertFalse(
            "No debe usar la sobrecarga de 1 parámetro updateDockConfig",
            src.contains("onUpdateDock = viewModel.workspace::updateDockConfig")
        )
        assertTrue(
            "Debe pasar activeProfile explícitamente a updateDockConfig",
            src.contains("viewModel.workspace.updateDockConfig(activeProfile,")
        )
        assertFalse("No debe quedar onConfigurationChanged vacío", src.contains("override fun onConfigurationChanged"))
        assertFalse("No debe hardcodear \"Volver\"", src.contains("contentDescription = \"Volver\""))
        assertFalse("No debe hardcodear \"Ajustes\"", src.contains("text = \"Ajustes\""))
    }

    @Test
    fun `MainActivity reevalua requestedOrientation cuando cambia el tamano de ventana`() {
        val src = resolveProjectFile("src/main/java/ar/carpincho/launcher/MainActivity.kt").readText()
        assertTrue(
            "LaunchedEffect de orientación debe depender de activeProfile o containerSize",
            src.contains("LaunchedEffect(isLoaded, appearance.orientationMode, containerSize)") ||
                src.contains("LaunchedEffect(isLoaded, appearance.orientationMode, activeProfile)")
        )
    }

    @Test
    fun `AppContainer pasa dimensiones reales de ventana a preloadWallpaperInBackground`() {
        val src = resolveProjectFile("src/main/java/ar/carpincho/launcher/AppContainer.kt").readText()
        assertFalse(
            "No debe invocar preloadWallpaperInBackground sin dimensiones",
            src.contains("wallpaperController.preloadWallpaperInBackground(url)")
        )
        assertTrue(
            "Debe pasar windowWidthPx y windowHeightPx",
            src.contains("wallpaperController.preloadWallpaperInBackground(url,")
        )
    }

    @Test
    fun `FolderOverlay y SettingsSections no hardcodean strings en espanol reportados`() {
        val folder = resolveProjectFile("src/main/java/ar/carpincho/launcher/ui/components/FolderOverlay.kt").readText()
        assertFalse(folder.contains("\"Agregar\""))
        assertFalse(folder.contains("\"Agregar (\${selectedKeys.size})\""))
        assertFalse(folder.contains("No hay más aplicaciones disponibles"))
        assertFalse(folder.contains("Ninguna app coincide con"))

        val settings = resolveProjectFile("src/main/java/ar/carpincho/launcher/ui/settings/SettingsSections.kt").readText()
        assertFalse(settings.contains("text = appearance.surfaceStyle.label,"))
    }

    @Test
    fun `AGENTS md documenta LauncherStateManager en paquete state`() {
        val agents = File("AGENTS.md").takeIf { it.isFile } ?: File("../AGENTS.md")
        assertTrue(agents.isFile)
        val content = agents.readText()
        assertTrue(content.contains("state/"))
        assertTrue(content.contains("LauncherStateManager"))
    }
}
