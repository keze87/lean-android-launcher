/**
 * Qué hace: Pruebas TDD para barra de navegación transparente, modo edición más compacto, borrado automático de páginas vacías y barra de widgets rediseñada.
 * Cómo se usa: Ejecutar con ./gradlew testDebugUnitTest --tests "*UiPolishFeedback2Test".
 */
package ar.carpincho.launcher

import ar.carpincho.launcher.domain.grid.GridEngine
import ar.carpincho.launcher.domain.model.AppSortMode
import ar.carpincho.launcher.domain.model.GridItem
import ar.carpincho.launcher.domain.model.HomePageModel
import ar.carpincho.launcher.domain.model.LauncherPersistedState
import ar.carpincho.launcher.domain.model.LayoutProfile
import ar.carpincho.launcher.ui.home.LauncherStateManager
import ar.carpincho.launcher.ui.home.computeEditModeDockIconScale
import ar.carpincho.launcher.ui.home.computeEditModeTopBarSpec
import ar.carpincho.launcher.ui.home.resolvePageIndicatorHeightDp
import ar.carpincho.launcher.ui.home.resolveWidgetToolbarOffsetX
import ar.carpincho.launcher.ui.home.resolveWidgetToolbarOffsetY
import ar.carpincho.launcher.ui.home.resolveWidgetToolbarOrder
import ar.carpincho.launcher.ui.home.shouldApplyDockBottomInsets
import ar.carpincho.launcher.widgets.WidgetManagerController
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class UiPolishFeedback2Test {

    private fun testMutator(initial: LauncherPersistedState): Pair<LauncherStateManager, WorkspaceMutator> {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val store = object : ar.carpincho.launcher.data.persistence.StateStore {
            override suspend fun load() = LauncherPersistedState()
            override suspend fun save(state: LauncherPersistedState) = true
        }
        val manager = LauncherStateManager(
            store = store,
            scope = scope,
            onStartWeatherLoop = {},
            initialProfile = LayoutProfile.COMPACT_PORTRAIT
        )
        manager.markLoaded(initial)
        val bridge = object : ar.carpincho.launcher.widgets.WidgetPlatformBridge {
            override fun startListening(): Boolean = true
            override fun stopListening() {}
            override fun hasProvider(appWidgetId: Int) = false
            override fun allocateAppWidgetId() = -1
            override fun bindAppWidgetIdIfAllowed(appWidgetId: Int, providerComponent: String) = false
            override fun deleteAppWidgetId(appWidgetId: Int) {}
            override fun updateAppWidgetOptions(appWidgetId: Int, minWidthDp: Int, maxWidthDp: Int, minHeightDp: Int, maxHeightDp: Int) = true
            override fun loadInstalledProviders() = emptyList<ar.carpincho.launcher.widgets.WidgetProviderMetadata>()
            override fun findInstalledProvider(providerComponent: String) = null
            override suspend fun loadPreviewBitmap(providerComponent: String) = null
        }
        val mutator = WorkspaceMutator(
            stateManager = manager,
            activeProfile = manager.activeProfile,
            appsByKey = MutableStateFlow(kotlinx.collections.immutable.persistentMapOf()),
            installedApps = MutableStateFlow(emptyList()),
            widgetController = WidgetManagerController(bridge),
            showToast = {}
        )
        return manager to mutator
    }

    @Test
    fun `MainActivity y themes desactivan contraste forzado en barra de navegacion transparente`() {
        val mainActivityFile = listOf(
            File("app/src/main/java/ar/carpincho/launcher/MainActivity.kt"),
            File("src/main/java/ar/carpincho/launcher/MainActivity.kt")
        ).first { it.isFile }
        val themesFile = listOf(
            File("app/src/main/res/values/themes.xml"),
            File("src/main/res/values/themes.xml")
        ).first { it.isFile }

        val mainText = mainActivityFile.readText()
        val themesText = themesFile.readText()
        assertTrue("MainActivity debe desactivar isNavigationBarContrastEnforced", mainText.contains("isNavigationBarContrastEnforced = false"))
        assertTrue("MainActivity debe pasar SystemBarStyle transparente en enableEdgeToEdge", mainText.contains("Color.TRANSPARENT"))
        assertTrue("themes.xml debe desactivar enforceNavigationBarContrast", themesText.contains("android:enforceNavigationBarContrast"))
    }

    @Test
    fun `modo edicion compacta barra de edicion, dock e indicador y evita doble navigationBarsPadding`() {
        assertTrue(shouldApplyDockBottomInsets(isEditMode = false, isSideDock = false))
        assertFalse(shouldApplyDockBottomInsets(isEditMode = true, isSideDock = false))

        assertEquals(1.0f, computeEditModeDockIconScale(isEditMode = false), 0.001f)
        assertTrue(computeEditModeDockIconScale(isEditMode = true) < 0.90f)

        assertTrue(resolvePageIndicatorHeightDp(isEditMode = true) < resolvePageIndicatorHeightDp(isEditMode = false))

        val compactSpec = computeEditModeTopBarSpec(availableWidthDp = 390f)
        assertTrue("En teléfono compacto debe usar 1 sola fila de 6 acciones para no achicar la grilla", compactSpec.singleRowCompactActions)
    }

    @Test
    fun `pruneEmptyPages y mutadores borran pagina al sacar o borrar el ultimo elemento`() {
        val p1 = HomePageModel("page-1", listOf(GridItem.AppItem("a1", "pkg.a/.Main", "pkg.a", 0, 0)))
        val p2 = HomePageModel("page-2", listOf(GridItem.AppItem("a2", "pkg.b/.Main", "pkg.b", 0, 0)))

        val pruned = GridEngine.pruneEmptyPages(listOf(p1, p2.copy(items = persistentListOf())))
        assertEquals(1, pruned.size)
        assertEquals("page-1", pruned.first().id)

        val singleEmpty = GridEngine.pruneEmptyPages(listOf(p1.copy(items = persistentListOf())))
        assertEquals(1, singleEmpty.size)

        // Al quitar el último ítem de la página 2 -> se elimina la página 2
        val (mgrRemove, mutRemove) = testMutator(LauncherPersistedState(pages = listOf(p1, p2)))
        mutRemove.removeGridItem("page-2", "a2")
        assertEquals(1, mgrRemove.state.value.pages.size)
        assertEquals("page-1", mgrRemove.state.value.pages.first().id)

        // Al mover el último ítem de la página 2 al dock -> se elimina la página 2
        val (mgrDock, mutDock) = testMutator(LauncherPersistedState(pages = listOf(p1, p2)))
        assertTrue(mutDock.moveGridItemToDock("page-2", "a2"))
        assertEquals(1, mgrDock.state.value.pages.size)

        // Al mover el último ítem de la página 2 a la página 1 -> se elimina la página 2
        val (mgrMove, mutMove) = testMutator(LauncherPersistedState(pages = listOf(p1, p2), sortMode = AppSortMode.MANUAL))
        assertTrue(mutMove.moveItemToPage("page-2", "a2", 0))
        assertEquals(1, mgrMove.state.value.pages.size)
        assertEquals(2, mgrMove.state.value.pages.first().items.size)
    }

    @Test
    fun `barra de edicion de widgets ordena borrar configurar ancho alto y se ubica siempre sobre el widget`() {
        assertEquals(
            listOf("delete", "configure", "width", "height"),
            resolveWidgetToolbarOrder(canConfigure = true)
        )
        assertEquals(
            listOf("delete", "width", "height"),
            resolveWidgetToolbarOrder(canConfigure = false)
        )

        // Widget abajo -> barra encima de widgetY
        val aboveY = resolveWidgetToolbarOffsetY(widgetY = 600, barHeightPx = 120, gapPx = 20)
        assertEquals(460, aboveY)

        // Widget en fila 0 (widgetY = 0) -> barra sobre el borde superior del widget (nunca salta abajo)
        val topRowY = resolveWidgetToolbarOffsetY(widgetY = 0, barHeightPx = 120, gapPx = 20)
        assertTrue("Con widget en fila 0 la barra debe quedar sobre el widget (y=$topRowY)", topRowY in 0..40)

        // Centrado X clampeado dentro de los límites de la grilla
        val clampedRight = resolveWidgetToolbarOffsetX(widgetX = 800, widgetWidthPx = 200, barWidthPx = 600, gridWidthPx = 1000)
        assertEquals(400, clampedRight)
    }

    @Test
    fun `computeSearchPanelBottomPaddingDp evita franja inferior sobre el teclado en telefono`() {
        assertEquals(0, ar.carpincho.launcher.ui.search.computeSearchPanelBottomPaddingDp(isTablet = false))
        assertEquals(14, ar.carpincho.launcher.ui.search.computeSearchPanelBottomPaddingDp(isTablet = true))
        val source = java.io.File("src/main/java/ar/carpincho/launcher/ui/search/AppSearchOverlay.kt").readText()
        assertFalse(
            "AppSearchOverlay no debe encadenar .navigationBarsPadding() con .imePadding()",
            source.contains(".navigationBarsPadding()") && source.contains(".imePadding()")
        )
    }

    @Test
    fun `isSupportedDateFormatPattern rechaza corchetes, comillas sin cerrar y vacios`() {
        assertFalse(ar.carpincho.launcher.domain.model.isSupportedDateFormatPattern(""))
        assertFalse(ar.carpincho.launcher.domain.model.isSupportedDateFormatPattern("   "))
        assertFalse(ar.carpincho.launcher.domain.model.isSupportedDateFormatPattern("EEE [[[ invalido"))
        assertFalse(ar.carpincho.launcher.domain.model.isSupportedDateFormatPattern("""dd "de MMM"""))
        assertFalse(ar.carpincho.launcher.domain.model.isSupportedDateFormatPattern("dd 'de MMM"))
        assertTrue(ar.carpincho.launcher.domain.model.isSupportedDateFormatPattern("""dd "de" MMM"""))
        assertTrue(ar.carpincho.launcher.domain.model.isSupportedDateFormatPattern("EEE, d 'DE' MMM"))
        assertTrue(ar.carpincho.launcher.domain.model.isSupportedDateFormatPattern("dd/MM/yyyy"))
    }

    @Test
    fun `Acerca de omite la fecha de compilacion redundante`() {
        val aboutSummary = ar.carpincho.launcher.ui.settings.SettingsSummaryFormatter.aboutSummary()
        assertTrue(aboutSummary.contains("keze87"))
        assertTrue(aboutSummary.contains("MIT"))
        val settingsSections = java.io.File("src/main/java/ar/carpincho/launcher/ui/settings/SettingsSections.kt").readText()
        assertFalse(
            "AboutSettingsContent no debe mostrar la fila redundante 'Fecha de compilación'",
            settingsSections.contains("Fecha de compilación")
        )
    }
}
