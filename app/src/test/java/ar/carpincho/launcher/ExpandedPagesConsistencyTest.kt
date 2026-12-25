/**
 * Qué hace: Pruebas TDD de consistencia de expandedPages en GridEngine.sanitizeStateInvariants y WorkspaceMutator,
 * y de feedback visible cuando se intenta editar en vistas derivadas (COMPACT_LANDSCAPE).
 * Cómo se usa: ./gradlew testDebugUnitTest --tests "ar.carpincho.launcher.ExpandedPagesConsistencyTest".
 */
package ar.carpincho.launcher

import ar.carpincho.launcher.domain.grid.GridEngine
import ar.carpincho.launcher.domain.model.AppSortMode
import ar.carpincho.launcher.domain.model.DockConfig
import ar.carpincho.launcher.domain.model.DockItem
import ar.carpincho.launcher.domain.model.GridConfig
import ar.carpincho.launcher.domain.model.GridItem
import ar.carpincho.launcher.domain.model.HomePageModel
import ar.carpincho.launcher.domain.model.InstalledApp
import ar.carpincho.launcher.domain.model.LauncherPersistedState
import ar.carpincho.launcher.domain.model.LayoutProfile
import ar.carpincho.launcher.data.persistence.StateStore
import ar.carpincho.launcher.state.LauncherStateManager
import ar.carpincho.launcher.widgets.WidgetManagerController
import ar.carpincho.launcher.widgets.WidgetPlatformBridge
import ar.carpincho.launcher.widgets.WidgetProviderMetadata
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExpandedPagesConsistencyTest {

    private class MemoryStore(var current: LauncherPersistedState) : StateStore {
        override suspend fun load(): LauncherPersistedState = current
        override suspend fun save(state: LauncherPersistedState): Boolean {
            current = state
            return true
        }
    }

    private fun fakeWidgetController(): WidgetManagerController = WidgetManagerController(
        object : WidgetPlatformBridge {
            override fun startListening(): Boolean = true
            override fun stopListening() {}
            override fun hasProvider(appWidgetId: Int) = false
            override fun allocateAppWidgetId() = -1
            override fun bindAppWidgetIdIfAllowed(appWidgetId: Int, providerComponent: String) = false
            override fun deleteAppWidgetId(appWidgetId: Int) {}
            override fun updateAppWidgetOptions(appWidgetId: Int, minWidthDp: Int, maxWidthDp: Int, minHeightDp: Int, maxHeightDp: Int) = true
            override fun loadInstalledProviders() = emptyList<WidgetProviderMetadata>()
            override fun findInstalledProvider(providerComponent: String) = null
            override suspend fun loadPreviewBitmap(providerComponent: String) = null
        }
    )

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private fun TestScope.createCoordinator(
        initial: LauncherPersistedState,
        apps: List<InstalledApp> = emptyList(),
        initialProfile: LayoutProfile = LayoutProfile.EXPANDED_LANDSCAPE,
        toasts: MutableList<String> = mutableListOf()
    ): Pair<LauncherStateManager, WorkspaceMutator> {
        val manager = LauncherStateManager(
            store = MemoryStore(initial),
            scope = backgroundScope,
            onStartWeatherLoop = {},
            initialProfile = initialProfile,
            nowMs = { testScheduler.currentTime }
        )
        manager.markLoaded(initial)
        val appsByKey = apps.associateBy { it.componentKey }.toImmutableMap()
        val mutator = WorkspaceMutator(
            stateManager = manager,
            activeProfile = manager.activeProfile,
            appsByKey = MutableStateFlow(appsByKey),
            installedApps = MutableStateFlow(apps),
            widgetController = fakeWidgetController(),
            showToast = { toasts += it },
            resolveString = { resId, _ -> "res:$resId" }
        )
        return manager to mutator
    }

    @Test
    fun `sanitizeStateInvariants limpia duplicados, colisiones y carpetas vacias en expandedPages sin chocar con pages`() {
        val state = LauncherPersistedState(
            dockItems = listOf(DockItem.DockApp("d1", "com.dock/.Main", "com.dock")),
            pages = listOf(
                HomePageModel(
                    id = "p1",
                    items = listOf(GridItem.AppItem("a1", "com.shared/.Main", "com.shared", 0, 0))
                )
            ),
            expandedPages = listOf(
                HomePageModel(
                    id = "ep1",
                    items = listOf(
                        // Duplicada con dock -> debe eliminarse
                        GridItem.AppItem("dup-dock", "com.dock/.Main", "com.dock", 0, 0),
                        // Legítima aunque también esté en pages -> debe conservarse
                        GridItem.AppItem("ok-shared", "com.shared/.Main", "com.shared", 1, 0),
                        // Duplicada dentro de expandedPages -> debe eliminarse
                        GridItem.AppItem("dup-exp", "com.shared/.Main", "com.shared", 2, 0),
                        // Colisión en (1,0) -> debe reubicarse
                        GridItem.AppItem("collider", "com.other/.Main", "com.other", 1, 0),
                        // Carpeta que queda vacía tras dedup con dock -> debe eliminarse si autoDeleteEmptyFolders = true
                        GridItem.FolderItem("empty-f", "Vacía", listOf("com.dock/.Main").toImmutableList(), 3, 0)
                    )
                )
            ),
            gridConfigsByProfile = LayoutProfile.entries.associateWith {
                GridConfig.defaultFor(it).copy(autoDeleteEmptyFolders = true)
            }
        )

        val clean = GridEngine.sanitizeStateInvariants(state, activeProfile = LayoutProfile.EXPANDED_LANDSCAPE)
        val expandedItems = clean.expandedPages?.flatMap { it.items }.orEmpty()
        assertNotNull(clean.expandedPages)
        assertTrue(expandedItems.none { it is GridItem.AppItem && it.componentKey == "com.dock/.Main" })
        assertEquals(1, expandedItems.count { it is GridItem.AppItem && it.componentKey == "com.shared/.Main" })
        assertTrue(expandedItems.none { it.id == "empty-f" })
        val shared = expandedItems.first { it.id == "ok-shared" }
        val collider = expandedItems.first { it.id == "collider" }
        assertFalse(shared.col == collider.col && shared.row == collider.row)
    }

    @Test
    fun `addPage y reorderPages operan sobre expandedPages cuando el perfil activo es expandido`() = runTest {
        val compactPages = listOf(HomePageModel(id = "c1", items = listOf(GridItem.AppItem("ca", "pkg.a/.A", "pkg.a", 0, 0))))
        val expandedPages = listOf(
            HomePageModel(id = "e1", items = listOf(GridItem.AppItem("ea", "pkg.a/.A", "pkg.a", 0, 0))),
            HomePageModel(id = "e2", items = listOf(GridItem.AppItem("eb", "pkg.b/.B", "pkg.b", 0, 0)))
        )
        val (manager, mutator) = createCoordinator(
            LauncherPersistedState(pages = compactPages, expandedPages = expandedPages)
        )

        mutator.addPage()
        assertEquals(1, manager.state.value.pages.size)
        assertEquals(3, manager.state.value.expandedPages?.size)

        mutator.reorderPages(fromIndex = 0, toIndex = 1)
        assertEquals("e2", manager.state.value.expandedPages?.get(0)?.id)
        assertEquals("e1", manager.state.value.expandedPages?.get(1)?.id)
        assertEquals("c1", manager.state.value.pages[0].id)
    }

    @Test
    fun `setSortMode ordena tanto pages como expandedPages`() = runTest {
        val appZ = InstalledApp("pkg.z/.Z", "pkg.z", "Z", "Zeta", "zeta")
        val appA = InstalledApp("pkg.a/.A", "pkg.a", "A", "Alfa", "alfa")
        val initial = LauncherPersistedState(
            pages = listOf(
                HomePageModel(
                    id = "c1",
                    items = listOf(
                        GridItem.AppItem("cz", appZ.componentKey, appZ.packageName, 0, 0),
                        GridItem.AppItem("ca", appA.componentKey, appA.packageName, 1, 0)
                    )
                )
            ),
            expandedPages = listOf(
                HomePageModel(
                    id = "e1",
                    items = listOf(
                        GridItem.AppItem("ez", appZ.componentKey, appZ.packageName, 0, 0),
                        GridItem.AppItem("ea", appA.componentKey, appA.packageName, 1, 0)
                    )
                )
            )
        )
        val (manager, mutator) = createCoordinator(initial, apps = listOf(appZ, appA))

        mutator.setSortMode(AppSortMode.ALPHABETICAL_ASC)
        val compactFirst = (manager.state.value.pages.first().items.first() as GridItem.AppItem).componentKey
        val expandedFirst = (manager.state.value.expandedPages!!.first().items.first() as GridItem.AppItem).componentKey
        assertEquals(appA.componentKey, compactFirst)
        assertEquals(appA.componentKey, expandedFirst)
    }

    @Test
    fun `moveAppToExistingFolder, addAppToDock, removeFromDock y overflow de updateDockConfig mantienen expandedPages consistente`() = runTest {
        val appA = InstalledApp("pkg.a/.A", "pkg.a", "A", "Alfa", "alfa")
        val appB = InstalledApp("pkg.b/.B", "pkg.b", "B", "Beta", "beta")
        val appC = InstalledApp("pkg.c/.C", "pkg.c", "C", "Gamma", "gamma")
        val appD = InstalledApp("pkg.d/.D", "pkg.d", "D", "Delta", "delta")
        val initial = LauncherPersistedState(
            dockItems = listOf(
                DockItem.DockApp("d1", appC.componentKey, appC.packageName),
                DockItem.DockApp("d2", appD.componentKey, appD.packageName)
            ),
            pages = listOf(
                HomePageModel(
                    id = "c1",
                    items = listOf(
                        GridItem.AppItem("ca", appA.componentKey, appA.packageName, 0, 0),
                        GridItem.AppItem("cb", appB.componentKey, appB.packageName, 1, 0)
                    )
                )
            ),
            expandedPages = listOf(
                HomePageModel(
                    id = "e1",
                    items = listOf(
                        GridItem.AppItem("ea", appA.componentKey, appA.packageName, 0, 0),
                        GridItem.FolderItem("ef", "Carpeta", listOf(appB.componentKey).toImmutableList(), 1, 0)
                    )
                )
            ),
            dockConfigsByProfile = LayoutProfile.entries.associateWith {
                DockConfig.defaultFor(it).copy(maxSlots = 4)
            }
        )
        val (manager, mutator) = createCoordinator(initial, apps = listOf(appA, appB, appC, appD))

        // Mover app a carpeta existente en expandedPages
        mutator.moveAppToExistingFolder(
            sourcePageId = "e1",
            sourceAppId = "ea",
            componentKey = appA.componentKey,
            targetPageId = "e1",
            targetFolderId = "ef"
        )
        val folderAfterMove = manager.state.value.expandedPages!!.first().items
            .filterIsInstance<GridItem.FolderItem>()
            .first { it.id == "ef" }
        assertTrue(appA.componentKey in folderAfterMove.appKeys)

        // Fijar app en dock la quita también de expandedPages
        mutator.addAppToDock(appA)
        val expandedAfterPin = manager.state.value.expandedPages!!.flatMap { it.items }
        assertFalse(expandedAfterPin.any { it is GridItem.AppItem && it.componentKey == appA.componentKey })
        assertFalse(expandedAfterPin.any { it is GridItem.FolderItem && appA.componentKey in it.appKeys })

        // Quitar del dock la devuelve a expandedPages
        val pinnedDockId = manager.state.value.dockItems.first { (it as? DockItem.DockApp)?.componentKey == appA.componentKey }.id
        mutator.removeFromDock(pinnedDockId)
        val expandedAfterUnpin = manager.state.value.expandedPages!!.flatMap { it.items }
        assertTrue(expandedAfterUnpin.any { it is GridItem.AppItem && it.componentKey == appA.componentKey })

        // Reducir dock de 4->1 genera overflow que debe llegar a expandedPages (y no duplicarse)
        mutator.updateDockConfig(LayoutProfile.EXPANDED_LANDSCAPE, DockConfig(maxSlots = 1))
        val expandedAfterShrink = manager.state.value.expandedPages!!.flatMap { it.items }
        assertTrue(expandedAfterShrink.any { it is GridItem.AppItem && it.componentKey == appD.componentKey })
        val compactAfterShrink = manager.state.value.pages.flatMap { it.items }
        assertTrue(compactAfterShrink.any { it is GridItem.AppItem && it.componentKey == appD.componentKey })
    }

    @Test
    fun `moveGridItem y moveItemToPage en COMPACT_LANDSCAPE emiten toast en vez de fallar en silencio`() = runTest {
        val toasts = mutableListOf<String>()
        val initial = LauncherPersistedState(
            pages = listOf(
                HomePageModel(id = "p1", items = listOf(GridItem.AppItem("a1", "pkg.a/.A", "pkg.a", 0, 0)))
            )
        )
        val (_, mutator) = createCoordinator(
            initial = initial,
            initialProfile = LayoutProfile.COMPACT_LANDSCAPE,
            toasts = toasts
        )

        assertFalse(mutator.moveGridItem("p1", "a1", "p1", 1, 0))
        assertEquals(1, toasts.size)
        assertFalse(mutator.moveItemToPage("p1", "a1", 1))
        assertEquals(2, toasts.size)
    }
}
