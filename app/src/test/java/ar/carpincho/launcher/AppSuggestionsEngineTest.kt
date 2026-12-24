// Qué hace: Pruebas unitarias TDD para AppSuggestionsEngine (solo huecos libres del dock, exclusión de primera página, decaimiento por recencia y estabilidad de slots).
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
    fun `prioriza recientes sobre conteos viejos altos y usa conteo para desempatar`() {
        val visible = listOf(
            app("com.stale", "Stale"),
            app("com.oldfreq", "OldFreq"),
            app("com.oldrare", "OldRare"),
            app("com.recent", "Recent"),
            app("com.hidden", "Hidden")
        )
        val result = AppSuggestionsEngine.suggest(
            visibleApps = visible,
            recentAppKeys = listOf("com.recent/.Main"),
            launchCounts = mapOf(
                "com.stale/.Main" to 200,
                "com.oldfreq/.Main" to 12,
                "com.oldrare/.Main" to 2,
                "com.recent/.Main" to 1,
                "com.hidden/.Main" to 500
            ),
            hiddenPackages = setOf("com.hidden"),
            limit = 4
        )

        assertEquals(
            listOf("com.recent/.Main", "com.stale/.Main", "com.oldfreq/.Main", "com.oldrare/.Main"),
            result.map { it.componentKey }
        )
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
            recentAppKeys = listOf("com.pinned/.Main", "com.foldered/.Main", "com.free2/.Main", "com.free1/.Main"),
            launchCounts = mapOf("com.pinned/.Main" to 99, "com.foldered/.Main" to 50),
            hiddenPackages = emptySet(),
            excludedComponentKeys = excluded,
            limit = 2
        )

        assertEquals(listOf("com.free2/.Main", "com.free1/.Main"), result.map { it.componentKey })
    }

    @Test
    fun `sin historial devuelve lista vacia en vez de fallback alfabetico`() {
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
            limit = 3
        )

        assertTrue(result.isEmpty())
    }

    @Test
    fun `no rellena con apps sin historial aunque sobren huecos`() {
        val visible = listOf(
            app("com.alpha", "Alpha"),
            app("com.beta", "Beta"),
            app("com.gamma", "Gamma")
        )

        val result = AppSuggestionsEngine.suggest(
            visibleApps = visible,
            recentAppKeys = listOf("com.beta/.Main"),
            launchCounts = emptyMap(),
            limit = 3
        )

        assertEquals(listOf("com.beta/.Main"), result.map { it.componentKey })
    }

    @Test
    fun `firstPageComponentKeys excluye solo AppItem sueltas de la primera pagina`() {
        val page1 = HomePageModel(
            id = "page-1",
            items = persistentListOf(
                GridItem.AppItem(id = "a1", componentKey = "com.home/.Main", packageName = "com.home", col = 0, row = 0),
                GridItem.FolderItem(
                    id = "f1",
                    name = "Carpeta",
                    appKeys = persistentListOf("com.infolder/.Main"),
                    col = 1,
                    row = 0
                )
            )
        )
        val page2 = HomePageModel(
            id = "page-2",
            items = persistentListOf(
                GridItem.AppItem(id = "a2", componentKey = "com.page2/.Main", packageName = "com.page2", col = 0, row = 0)
            )
        )

        val excluded = AppSuggestionsEngine.firstPageComponentKeys(listOf(page1, page2))
        assertEquals(setOf("com.home/.Main"), excluded)
        assertTrue(AppSuggestionsEngine.firstPageComponentKeys(emptyList()).isEmpty())
    }

    @Test
    fun `resolveDockSuggestions solo llena huecos libres y respeta fijadas y primera pagina`() {
        val pinned = DockItem.DockApp(id = "dock-1", componentKey = "com.pinned/.Main", packageName = "com.pinned")
        val page1 = HomePageModel(
            id = "page-1",
            items = persistentListOf(
                GridItem.AppItem(id = "a1", componentKey = "com.page1/.Main", packageName = "com.page1", col = 0, row = 0)
            )
        )
        val page2 = HomePageModel(
            id = "page-2",
            items = persistentListOf(
                GridItem.AppItem(id = "a2", componentKey = "com.page2/.Main", packageName = "com.page2", col = 0, row = 0)
            )
        )
        val visible = listOf(
            app("com.pinned", "Pinned"),
            app("com.page1", "Page1"),
            app("com.page2", "Page2"),
            app("com.chat", "Chat"),
            app("com.music", "Music")
        )

        val suggested = AppSuggestionsEngine.resolveDockSuggestions(
            pages = listOf(page1, page2),
            dockItems = listOf(pinned),
            maxSlots = 3,
            visibleApps = visible,
            recentAppKeys = listOf("com.pinned/.Main", "com.page1/.Main", "com.page2/.Main", "com.chat/.Main", "com.music/.Main"),
            launchCounts = emptyMap()
        )
        assertEquals(listOf("com.page2/.Main", "com.chat/.Main"), suggested.map { it.componentKey })

        // Dock lleno -> 0 sugerencias
        val fullDock = listOf(
            pinned,
            DockItem.DockApp(id = "dock-2", componentKey = "com.chat/.Main", packageName = "com.chat"),
            DockItem.DockApp(id = "dock-3", componentKey = "com.music/.Main", packageName = "com.music")
        )
        val none = AppSuggestionsEngine.resolveDockSuggestions(
            pages = listOf(page1, page2),
            dockItems = fullDock,
            maxSlots = 3,
            visibleApps = visible,
            recentAppKeys = listOf("com.page2/.Main"),
            launchCounts = mapOf("com.page2/.Main" to 10)
        )
        assertTrue(none.isEmpty())
    }

    @Test
    fun `preserveSuggestedOrder conserva la posicion de las sugeridas que siguen`() {
        val visible = listOf(
            app("com.a", "A"),
            app("com.b", "B"),
            app("com.c", "C"),
            app("com.d", "D")
        )

        val preserved = AppSuggestionsEngine.preserveSuggestedOrder(
            previousKeys = listOf("com.c/.Main", "com.a/.Main"),
            candidates = listOf(
                app("com.d", "D"),
                app("com.a", "A"),
                app("com.c", "C"),
                app("com.b", "B")
            ),
            limit = 3
        )
        assertEquals(listOf("com.c/.Main", "com.a/.Main", "com.d/.Main"), preserved.map { it.componentKey })

        // Si una app desaparece de candidates, libera su lugar para el siguiente candidato
        val replaced = AppSuggestionsEngine.preserveSuggestedOrder(
            previousKeys = listOf("com.c/.Main", "com.a/.Main"),
            candidates = listOf(
                app("com.b", "B"),
                app("com.a", "A")
            ),
            limit = 2
        )
        assertEquals(listOf("com.a/.Main", "com.b/.Main"), replaced.map { it.componentKey })
        assertTrue(
            AppSuggestionsEngine.preserveSuggestedOrder(listOf("com.a/.Main"), visible, limit = 0).isEmpty()
        )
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
