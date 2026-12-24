// Qué hace: Pruebas unitarias TDD para AppSuggestionsEngine y la opción opt-in DockConfig.useSuggestedApps.
// Cómo se usa: ./gradlew testDebugUnitTest --tests "ar.carpincho.launcher.AppSuggestionsEngineTest".
package ar.carpincho.launcher

import ar.carpincho.launcher.data.persistence.LauncherStateSerializer
import ar.carpincho.launcher.domain.model.DockConfig
import ar.carpincho.launcher.domain.model.InstalledApp
import ar.carpincho.launcher.domain.model.LauncherPersistedState
import ar.carpincho.launcher.domain.model.LayoutProfile
import ar.carpincho.launcher.domain.search.AppSuggestionsEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppSuggestionsEngineTest {

    private fun app(pkg: String, label: String) = InstalledApp(
        componentKey = "$pkg/.Main",
        packageName = pkg,
        className = ".Main",
        label = label,
        normalizedLabel = label.lowercase()
    )

    @Test
    fun `prioriza apps recientes y frecuentes excluyendo ocultas`() {
        val visible = listOf(
            app("com.alpha", "Alpha"),
            app("com.beta", "Beta"),
            app("com.gamma", "Gamma"),
            app("com.hidden", "Hidden")
        )
        val result = AppSuggestionsEngine.suggest(
            visibleApps = visible,
            recentAppKeys = listOf("com.beta/.Main", "com.alpha/.Main"),
            launchCounts = mapOf("com.gamma/.Main" to 10, "com.alpha/.Main" to 2),
            hiddenPackages = setOf("com.hidden"),
            limit = 3
        )

        assertEquals(listOf("com.gamma/.Main", "com.alpha/.Main", "com.beta/.Main"), result.map { it.componentKey })
    }

    @Test
    fun `DockConfig tiene useSuggestedApps false por defecto y persiste true`() {
        assertFalse(DockConfig().useSuggestedApps)

        val state = LauncherPersistedState().withDockConfig(
            LayoutProfile.COMPACT_PORTRAIT,
            DockConfig(useSuggestedApps = true)
        )
        val restored = LauncherStateSerializer.fromJsonOrNull(LauncherStateSerializer.toJson(state))
        requireNotNull(restored)

        assertTrue(restored.dockConfigFor(LayoutProfile.COMPACT_PORTRAIT).useSuggestedApps)
        assertFalse(restored.dockConfigFor(LayoutProfile.EXPANDED_LANDSCAPE).useSuggestedApps)
    }
}
