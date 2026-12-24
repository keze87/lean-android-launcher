// Qué hace: Pruebas unitarias TDD para AppSuggestionsEngine, proyección temporal del dock sugerido y acciones sobre IDs sintéticos.
// Cómo se usa: ./gradlew testDebugUnitTest --tests "ar.carpincho.launcher.AppSuggestionsEngineTest".
package ar.carpincho.launcher

import ar.carpincho.launcher.data.persistence.LauncherStateSerializer
import ar.carpincho.launcher.domain.model.DockConfig
import ar.carpincho.launcher.domain.model.DockItem
import ar.carpincho.launcher.domain.model.GridItem
import ar.carpincho.launcher.domain.model.HomePageModel
import ar.carpincho.launcher.domain.model.InstalledApp
import ar.carpincho.launcher.domain.model.LauncherPersistedState
import ar.carpincho.launcher.domain.model.LayoutProfile
import ar.carpincho.launcher.domain.search.AppSuggestionsEngine
import kotlinx.collections.immutable.persistentListOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
    fun `excluye apps ya fijadas en dock y en carpetas del dock`() {
        val visible = listOf(
            app("com.pinned", "Pinned"),
            app("com.foldered", "Foldered"),
            app("com.free1", "Free 1"),
            app("com.free2", "Free 2")
        )
        val dockItems = listOf(
            DockItem.DockApp(id = "dock-1", componentKey = "com.pinned/.Main", packageName = "com.pinned"),
            DockItem.DockFolder(
                id = "dock-folder-1",
                name = "Social",
                appKeys = persistentListOf("com.foldered/.Main")
            )
        )
        val excluded = AppSuggestionsEngine.pinnedDockComponentKeys(dockItems)

        val result = AppSuggestionsEngine.suggest(
            visibleApps = visible,
            recentAppKeys = listOf("com.pinned/.Main", "com.foldered/.Main", "com.free2/.Main"),
            launchCounts = mapOf("com.pinned/.Main" to 99, "com.foldered/.Main" to 50),
            hiddenPackages = emptySet(),
            excludedComponentKeys = excluded,
            limit = 2
        )

        assertEquals(listOf("com.free2/.Main", "com.free1/.Main"), result.map { it.componentKey })
    }

    @Test
    fun `sin historial mantiene fallback alfabetico`() {
        val visible = listOf(
            app("com.zeta", "Zeta"),
            app("com.alpha", "Alpha"),
            app("com.mid", "Mid")
        )

        val result = AppSuggestionsEngine.suggest(
            visibleApps = visible,
            recentAppKeys = emptyList(),
            launchCounts = emptyMap(),
            hiddenPackages = emptySet(),
            limit = 2
        )

        assertEquals(listOf("com.alpha/.Main", "com.mid/.Main"), result.map { it.componentKey })
    }

    @Test
    fun `proyeccion oculta solo AppItem sugeridas, preserva carpetas y no muta paginas`() {
        val suggestedApp = GridItem.AppItem(
            id = "item-1",
            componentKey = "com.chat/.Main",
            packageName = "com.chat",
            col = 0,
            row = 0
        )
        val regularApp = GridItem.AppItem(
            id = "item-2",
            componentKey = "com.notes/.Main",
            packageName = "com.notes",
            col = 1,
            row = 0
        )
        val folderWithSuggested = GridItem.FolderItem(
            id = "folder-1",
            name = "Trabajo",
            appKeys = persistentListOf("com.chat/.Main", "com.mail/.Main"),
            col = 2,
            row = 0
        )
        val originalPages = listOf(
            HomePageModel(
                id = "page-1",
                items = persistentListOf(suggestedApp, regularApp, folderWithSuggested)
            )
        )

        val projected = AppSuggestionsEngine.projectPagesForSuggestedDock(
            pages = originalPages,
            suggestedComponentKeys = setOf("com.chat/.Main"),
            isEditMode = false
        )

        assertEquals(listOf("item-2", "folder-1"), projected.first().items.map { it.id })
        // Estado original intacto
        assertEquals(listOf("item-1", "item-2", "folder-1"), originalPages.first().items.map { it.id })

        // Al dejar de estar sugerida reaparece automáticamente en su lugar original
        val restored = AppSuggestionsEngine.projectPagesForSuggestedDock(
            pages = originalPages,
            suggestedComponentKeys = emptySet(),
            isEditMode = false
        )
        assertEquals(listOf("item-1", "item-2", "folder-1"), restored.first().items.map { it.id })
    }

    @Test
    fun `proyeccion se desactiva en modo edicion`() {
        val page = HomePageModel(
            id = "page-1",
            items = persistentListOf(
                GridItem.AppItem(id = "item-1", componentKey = "com.chat/.Main", packageName = "com.chat", col = 0, row = 0)
            )
        )

        val projected = AppSuggestionsEngine.projectPagesForSuggestedDock(
            pages = listOf(page),
            suggestedComponentKeys = setOf("com.chat/.Main"),
            isEditMode = true
        )

        assertEquals(listOf("item-1"), projected.first().items.map { it.id })
    }

    @Test
    fun `proyeccion oculta pagina vacia solo si queda otra con elementos`() {
        val p1 = HomePageModel(
            id = "page-1",
            items = persistentListOf(
                GridItem.AppItem(id = "a1", componentKey = "com.keep/.Main", packageName = "com.keep", col = 0, row = 0)
            )
        )
        val p2OnlySuggested = HomePageModel(
            id = "page-2",
            items = persistentListOf(
                GridItem.AppItem(id = "a2", componentKey = "com.suggested/.Main", packageName = "com.suggested", col = 0, row = 0)
            )
        )

        val droppedEmpty = AppSuggestionsEngine.projectPagesForSuggestedDock(
            pages = listOf(p1, p2OnlySuggested),
            suggestedComponentKeys = setOf("com.suggested/.Main"),
            isEditMode = false
        )
        assertEquals(listOf("page-1"), droppedEmpty.map { it.id })

        // Si TODAS las páginas quedan vacías, conserva al menos una página válida para el pager
        val keepOne = AppSuggestionsEngine.projectPagesForSuggestedDock(
            pages = listOf(p2OnlySuggested),
            suggestedComponentKeys = setOf("com.suggested/.Main"),
            isEditMode = false
        )
        assertEquals(1, keepOne.size)
        assertEquals("page-2", keepOne.first().id)
        assertTrue(keepOne.first().items.isEmpty())
    }

    @Test
    fun `removableDockItemId devuelve null para ids sinteticos y conserva ids persistidos`() {
        val synthetic = AppSuggestionsEngine.suggestedDockItemId("com.chat/.Main")
        assertTrue(AppSuggestionsEngine.isSuggestedDockItemId(synthetic))
        assertNull(AppSuggestionsEngine.removableDockItemId(synthetic))

        assertFalse(AppSuggestionsEngine.isSuggestedDockItemId("dock-abc123"))
        assertEquals("dock-abc123", AppSuggestionsEngine.removableDockItemId("dock-abc123"))
        assertNull(AppSuggestionsEngine.removableDockItemId(null))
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
