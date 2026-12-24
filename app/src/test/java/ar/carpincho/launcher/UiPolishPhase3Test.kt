/**
 * Qué hace: Pruebas TDD de Fase 3 para ticks de sliders, subtítulos sin duplicación, paleta sin rosa pastel y colores consistentes.
 * Cómo se usa: Ejecutar con ./gradlew testDebugUnitTest --tests "*UiPolishPhase3Test".
 */
package ar.carpincho.launcher

import ar.carpincho.launcher.domain.model.AccentPalette
import ar.carpincho.launcher.domain.model.LayoutProfile
import ar.carpincho.launcher.ui.settings.SettingsDestination
import ar.carpincho.launcher.ui.settings.resolveGridSectionTitle
import ar.carpincho.launcher.ui.settings.resolveSettingsDestinationSubtitle
import ar.carpincho.launcher.ui.settings.resolveSliderSteps
import ar.carpincho.launcher.ui.theme.resolveStaticColorScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UiPolishPhase3Test {

    @Test
    fun `resolveSliderSteps conserva ticks en rangos chicos y los oculta en sliders finos`() {
        // Columnas / Filas (3..10): 8 valores -> 6 ticks discretos
        assertEquals(6, resolveSliderSteps(3..10))
        assertEquals(3, resolveSliderSteps(2..6))

        // Tamaño de íconos (36..120), opacidad (20..100), márgenes (4..48) -> sin línea punteada ruidosa
        assertEquals(0, resolveSliderSteps(36..120))
        assertEquals(0, resolveSliderSteps(2..32))
        assertEquals(0, resolveSliderSteps(20..100))
    }

    @Test
    fun `resolveSettingsDestinationSubtitle y resolveGridSectionTitle evitan subtitulos duplicados`() {
        assertEquals("Carpincho Launcher", resolveSettingsDestinationSubtitle(SettingsDestination.HOME, LayoutProfile.COMPACT_PORTRAIT))
        assertEquals("Perfil: Teléfono vertical", resolveSettingsDestinationSubtitle(SettingsDestination.GRID, LayoutProfile.COMPACT_PORTRAIT))
        assertNull("Fondos no debe repetir el resumen justo arriba de Qué se muestra ahora", resolveSettingsDestinationSubtitle(SettingsDestination.WALLPAPERS, LayoutProfile.COMPACT_PORTRAIT))
        assertEquals("Tamaño de cuadrícula", resolveGridSectionTitle())
    }

    @Test
    fun `ObsidianLight no filtra tertiaryContainer rosa pastel de Material 3 por defecto`() {
        val obsidianLight = resolveStaticColorScheme(AccentPalette.OBSIDIAN, darkTheme = false)
        // El rosa por defecto de M3 es #FFD8E4 (R=1.0, G=0.847, B=0.894 -> rojo notablemente mayor que verde)
        assertTrue(
            "tertiaryContainer en ObsidianLight debe ser neutro tonal (actual=${obsidianLight.tertiaryContainer})",
            kotlin.math.abs(obsidianLight.tertiaryContainer.red - obsidianLight.tertiaryContainer.blue) < 0.08f
        )
    }
}
