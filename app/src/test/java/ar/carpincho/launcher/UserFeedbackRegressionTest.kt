/**
 * Qué hace: Pruebas TDD de regresión para máscara ARGB_8888 en íconos, dock abajo por defecto, orientación configurable y build debug instalable junto a release.
 * Cómo se usa: Ejecutar con ./gradlew testDebugUnitTest --tests "*UserFeedbackRegressionTest".
 */
package ar.carpincho.launcher

import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import ar.carpincho.launcher.data.apps.AdaptiveIconCache
import ar.carpincho.launcher.data.apps.ICON_RENDER_PIPELINE_VERSION
import ar.carpincho.launcher.data.persistence.LauncherStateSerializer
import ar.carpincho.launcher.domain.grid.GridEngine
import ar.carpincho.launcher.domain.model.AppSortMode
import ar.carpincho.launcher.domain.model.AppearanceConfig
import ar.carpincho.launcher.domain.model.CellBounds
import ar.carpincho.launcher.domain.model.DockConfig
import ar.carpincho.launcher.domain.model.DockPosition
import ar.carpincho.launcher.domain.model.GridItem
import ar.carpincho.launcher.domain.model.HomePageModel
import ar.carpincho.launcher.domain.model.LauncherPersistedState
import ar.carpincho.launcher.domain.model.LayoutProfile
import ar.carpincho.launcher.domain.model.ScreenOrientationMode
import ar.carpincho.launcher.ui.components.formatWeatherLastUpdatedLabel
import ar.carpincho.launcher.ui.components.resolveWidgetDatePattern
import ar.carpincho.launcher.state.LauncherStateManager
import ar.carpincho.launcher.ui.toActivityInfoOrientation
import ar.carpincho.launcher.ui.home.WidgetResizeEdge
import ar.carpincho.launcher.ui.home.computeDockLiveShiftSlots
import ar.carpincho.launcher.ui.home.computeEdgeResizeBounds
import ar.carpincho.launcher.ui.home.resolveDockDragAxisDelta
import ar.carpincho.launcher.ui.weather.formatShortDayLabel
import ar.carpincho.launcher.ui.weather.formatSunTime
import ar.carpincho.launcher.widgets.WidgetManagerController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class UserFeedbackRegressionTest {

    @Test
    fun `mascara de iconos usa ARGB_8888 y sube version de pipeline para invalidar cache cuadrado`() {
        assertEquals(Bitmap.Config.ARGB_8888, AdaptiveIconCache.MASK_BITMAP_CONFIG)
        assertTrue(ICON_RENDER_PIPELINE_VERSION >= 2)
    }

    @Test
    fun `DockConfig por defecto ubica el dock abajo en todos los perfiles`() {
        LayoutProfile.entries.forEach { profile ->
            assertEquals(DockPosition.BOTTOM, DockConfig.defaultFor(profile).position)
        }
        assertEquals(DockPosition.BOTTOM, DockConfig().position)
    }

    @Test
    fun `ScreenOrientationMode mapea a constantes de ActivityInfo y serializa en AppearanceConfig`() {
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, ScreenOrientationMode.SYSTEM.toActivityInfoOrientation())
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT, ScreenOrientationMode.PORTRAIT.toActivityInfoOrientation())
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, ScreenOrientationMode.LANDSCAPE.toActivityInfoOrientation())

        val state = LauncherPersistedState(
            appearance = AppearanceConfig(orientationMode = ScreenOrientationMode.LANDSCAPE)
        )
        val restored = LauncherStateSerializer.fromJsonOrNull(LauncherStateSerializer.toJson(state))
        assertNotNull(restored)
        assertEquals(ScreenOrientationMode.LANDSCAPE, restored?.appearance?.orientationMode)
    }

    @Test
    fun `buildType debug define applicationIdSuffix y nombre propio para convivir con release`() {
        val buildGradle = listOf(
            File("app/build.gradle.kts"),
            File("build.gradle.kts")
        ).firstOrNull { it.isFile && it.readText().contains("applicationId = \"ar.carpincho.launcher\"") }
            ?: error("No se encontró app/build.gradle.kts")
        val debugStrings = listOf(
            File("app/src/debug/res/values/strings.xml"),
            File("src/debug/res/values/strings.xml")
        ).firstOrNull { it.isFile }
            ?: error("No se encontró src/debug/res/values/strings.xml")
        assertTrue(buildGradle.readText().contains("applicationIdSuffix = \".debug\""))
        assertTrue(debugStrings.readText().contains("Carpincho Launcher Debug"))
    }

    @Test
    fun `resolveDockDragAxisDelta usa eje Y cuando el dock es lateral y eje X cuando es inferior`() {
        assertEquals(24f, resolveDockDragAxisDelta(isSideDock = false, dragAmountX = 24f, dragAmountY = -99f), 0.001f)
        assertEquals(-99f, resolveDockDragAxisDelta(isSideDock = true, dragAmountX = 24f, dragAmountY = -99f), 0.001f)
    }

    @Test
    fun `reflowPagesForGridChange no deja huecos en pagina de overflow cuando migran items de filas inferiores`() {
        val page1Items = (0 until 24).map { idx ->
            GridItem.AppItem("p1-$idx", "pkg.p1.$idx/.Main", "pkg.p1.$idx", col = idx % 8, row = idx / 8)
        }
        val page2Items = (0 until 16).map { idx ->
            GridItem.AppItem("p2-$idx", "pkg.p2.$idx/.Main", "pkg.p2.$idx", col = idx % 8, row = idx / 8)
        } + listOf(
            GridItem.AppItem("a", "pkg.a/.Main", "pkg.a", col = 0, row = 2),
            GridItem.AppItem("b", "pkg.b/.Main", "pkg.b", col = 1, row = 2)
        )
        val reflowed = GridEngine.reflowPagesForGridChange(
            pages = listOf(
                HomePageModel("page-1", page1Items),
                HomePageModel("page-2", page2Items)
            ),
            newCols = 8,
            newRows = 2
        )
        // page-1 (16 entran, 8 desbordan a page-2); page-2 (8 entran en row 0, a y b desbordan a page-2#extra1)
        val extraPage = reflowed.last()
        val aItem = extraPage.items.first { it.id == "a" }
        val bItem = extraPage.items.first { it.id == "b" }
        assertEquals(0, aItem.col)
        assertEquals(1, aItem.row)
        assertEquals(1, bItem.col)
        assertEquals(1, bItem.row)
    }

    @Test
    fun `mover un icono manualmente desactiva auto ordenar pasando sortMode a MANUAL`() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val store = object : ar.carpincho.launcher.data.persistence.StateStore {
            override suspend fun load() = LauncherPersistedState()
            override suspend fun save(state: LauncherPersistedState) = true
        }
        val manager = LauncherStateManager(
            store = store,
            scope = scope,
            onStartWeatherLoop = {},
            initialProfile = LayoutProfile.EXPANDED_LANDSCAPE
        )
        val initial = LauncherPersistedState(
            pages = listOf(
                HomePageModel(
                    id = "page-1",
                    items = listOf(
                        GridItem.AppItem("a1", "pkg.a/.Main", "pkg.a", col = 0, row = 0)
                    )
                )
            ),
            sortMode = AppSortMode.ALPHABETICAL_ASC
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
            appsByKey = kotlinx.coroutines.flow.MutableStateFlow(kotlinx.collections.immutable.persistentMapOf()),
            installedApps = kotlinx.coroutines.flow.MutableStateFlow(emptyList()),
            widgetController = WidgetManagerController(bridge),
            showToast = {}
        )
        assertTrue(mutator.moveGridItem("page-1", "a1", "page-1", targetCol = 2, targetRow = 1))
        assertEquals(AppSortMode.MANUAL, manager.state.value.sortMode)
    }

    @Test
    fun `computeDockLiveShiftSlots desplaza los otros iconos para mostrar el hueco en vivo`() {
        // Arrastrando índice 1 hacia índice 3: ítems 2 y 3 se corren -1
        assertEquals(0, computeDockLiveShiftSlots(itemIndex = 0, draggingIndex = 1, targetIndex = 3))
        assertEquals(0, computeDockLiveShiftSlots(itemIndex = 1, draggingIndex = 1, targetIndex = 3))
        assertEquals(-1, computeDockLiveShiftSlots(itemIndex = 2, draggingIndex = 1, targetIndex = 3))
        assertEquals(-1, computeDockLiveShiftSlots(itemIndex = 3, draggingIndex = 1, targetIndex = 3))
        assertEquals(0, computeDockLiveShiftSlots(itemIndex = 4, draggingIndex = 1, targetIndex = 3))

        // Arrastrando índice 3 hacia índice 1: ítems 1 y 2 se corren +1
        assertEquals(0, computeDockLiveShiftSlots(itemIndex = 0, draggingIndex = 3, targetIndex = 1))
        assertEquals(1, computeDockLiveShiftSlots(itemIndex = 1, draggingIndex = 3, targetIndex = 1))
        assertEquals(1, computeDockLiveShiftSlots(itemIndex = 2, draggingIndex = 3, targetIndex = 1))
        assertEquals(0, computeDockLiveShiftSlots(itemIndex = 3, draggingIndex = 3, targetIndex = 1))
    }

    @Test
    fun `WorkspaceMutator mueve items bidireccionalmente entre grilla y dock respetando maxSlots`() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val store = object : ar.carpincho.launcher.data.persistence.StateStore {
            override suspend fun load() = LauncherPersistedState()
            override suspend fun save(state: LauncherPersistedState) = true
        }
        val manager = LauncherStateManager(
            store = store,
            scope = scope,
            onStartWeatherLoop = {},
            initialProfile = LayoutProfile.EXPANDED_LANDSCAPE
        )
        val initial = LauncherPersistedState(
            pages = listOf(
                HomePageModel(
                    id = "page-1",
                    items = listOf(
                        GridItem.AppItem("a1", "pkg.a/.Main", "pkg.a", col = 0, row = 0)
                    )
                )
            ),
            sortMode = AppSortMode.ALPHABETICAL_ASC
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
            appsByKey = kotlinx.coroutines.flow.MutableStateFlow(kotlinx.collections.immutable.persistentMapOf()),
            installedApps = kotlinx.coroutines.flow.MutableStateFlow(emptyList()),
            widgetController = WidgetManagerController(bridge),
            showToast = {}
        )

        // Grilla -> Dock
        assertTrue(mutator.moveGridItemToDock("page-1", "a1"))
        assertEquals(0, manager.state.value.pagesFor(manager.activeProfile.value).first().items.size)
        assertEquals(0, manager.state.value.pages.first().items.size)
        assertEquals(1, manager.state.value.dockItems.size)
        val dockId = manager.state.value.dockItems.first().id

        // Dock -> Grilla
        assertTrue(mutator.moveDockItemToPage(dockId, "page-1", targetCol = 3, targetRow = 2))
        assertEquals(0, manager.state.value.dockItems.size)
        val movedBack = manager.state.value.pagesFor(manager.activeProfile.value).first().items.first()
        assertEquals(3, movedBack.col)
        assertEquals(2, movedBack.row)
        assertEquals(AppSortMode.MANUAL, manager.state.value.sortMode)
    }

    @Test
    fun `sanitizeStateInvariants conserva 8 apps en el dock si un perfil configurado tiene maxSlots 8`() {
        val dockApps = (0 until 8).map { i ->
            ar.carpincho.launcher.domain.model.DockItem.DockApp("d-$i", "pkg.d.$i/.Main", "pkg.d.$i")
        }
        val state = LauncherPersistedState(
            dockItems = dockApps,
            dockConfigsByProfile = mapOf(
                LayoutProfile.COMPACT_PORTRAIT to DockConfig(maxSlots = 5),
                LayoutProfile.EXPANDED_LANDSCAPE to DockConfig(maxSlots = 8)
            )
        )
        val restored = LauncherStateSerializer.fromJsonOrNull(LauncherStateSerializer.toJson(state))
        assertNotNull(restored)
        assertEquals(8, restored?.dockItems?.size)
    }

    @Test
    fun `mover un icono manualmente avisa por toast que se desactiva el auto ordenar`() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val store = object : ar.carpincho.launcher.data.persistence.StateStore {
            override suspend fun load() = LauncherPersistedState()
            override suspend fun save(state: LauncherPersistedState) = true
        }
        val manager = LauncherStateManager(store = store, scope = scope, onStartWeatherLoop = {})
        manager.markLoaded(
            LauncherPersistedState(
                pages = listOf(HomePageModel("page-1", listOf(GridItem.AppItem("a1", "pkg.a/.Main", "pkg.a", 0, 0)))),
                sortMode = AppSortMode.ALPHABETICAL_ASC
            )
        )
        val toasts = mutableListOf<String>()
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
            appsByKey = kotlinx.coroutines.flow.MutableStateFlow(kotlinx.collections.immutable.persistentMapOf()),
            installedApps = kotlinx.coroutines.flow.MutableStateFlow(emptyList()),
            widgetController = WidgetManagerController(bridge),
            showToast = { toasts += it },
            resolveString = { resId, _ ->
                if (resId == ar.carpincho.launcher.R.string.toast_sort_manual) {
                    "Orden automático desactivado (Manual)"
                } else {
                    ""
                }
            }
        )
        assertTrue(mutator.moveGridItem("page-1", "a1", "page-1", 1, 1))
        assertTrue(toasts.any { it.contains("Manual", ignoreCase = true) })
    }

    @Test
    fun `widget grande de clima usa fecha completa y formatea ultima actualizacion`() {
        assertEquals("EEEE d 'de' MMMM", resolveWidgetDatePattern("EEE d MMM", isLargeWidget = true))
        assertEquals("EEE d MMM", resolveWidgetDatePattern("EEE d MMM", isLargeWidget = false))
        val formatted = formatWeatherLastUpdatedLabel(1_700_000_000_000L, use24HourFormat = true)
        assertTrue(formatted?.startsWith("Actualizado ") == true)
        assertEquals(null, formatWeatherLastUpdatedLabel(0L, use24HourFormat = true))
    }

    @Test
    fun `formatShortDayLabel capitaliza de forma uniforme Hoy Jue Vie`() {
        assertEquals("Hoy", formatShortDayLabel("Hoy", "2026-12-16", isFirst = true))
        val thu = formatShortDayLabel("jue", "2026-12-17", isFirst = false)
        assertTrue("Esperado inicial mayúscula en '$thu'", thu.firstOrNull()?.isUpperCase() == true)
    }

    @Test
    fun `computeEdgeResizeBounds redimensiona desde los cuatro bordes respetando limites`() {
        val start = CellBounds(col = 1, row = 1, colSpan = 2, rowSpan = 1)
        assertEquals(
            CellBounds(col = 1, row = 1, colSpan = 3, rowSpan = 1),
            computeEdgeResizeBounds(
                edge = WidgetResizeEdge.RIGHT,
                startBounds = start,
                dragDeltaX = 110f,
                dragDeltaY = 0f,
                cellStepXPx = 100f,
                cellStepYPx = 100f,
                minColSpan = 2,
                maxColSpan = 4,
                minRowSpan = 1,
                maxRowSpan = 3,
                cols = 6,
                rows = 4
            )
        )
        assertEquals(
            CellBounds(col = 0, row = 1, colSpan = 3, rowSpan = 1),
            computeEdgeResizeBounds(
                edge = WidgetResizeEdge.LEFT,
                startBounds = start,
                dragDeltaX = -110f,
                dragDeltaY = 0f,
                cellStepXPx = 100f,
                cellStepYPx = 100f,
                minColSpan = 2,
                maxColSpan = 4,
                minRowSpan = 1,
                maxRowSpan = 3,
                cols = 6,
                rows = 4
            )
        )
        assertEquals(
            CellBounds(col = 1, row = 1, colSpan = 2, rowSpan = 2),
            computeEdgeResizeBounds(
                edge = WidgetResizeEdge.BOTTOM,
                startBounds = start,
                dragDeltaX = 0f,
                dragDeltaY = 110f,
                cellStepXPx = 100f,
                cellStepYPx = 100f,
                minColSpan = 2,
                maxColSpan = 4,
                minRowSpan = 1,
                maxRowSpan = 3,
                cols = 6,
                rows = 4
            )
        )
        assertEquals(
            CellBounds(col = 1, row = 0, colSpan = 2, rowSpan = 2),
            computeEdgeResizeBounds(
                edge = WidgetResizeEdge.TOP,
                startBounds = start,
                dragDeltaX = 0f,
                dragDeltaY = -110f,
                cellStepXPx = 100f,
                cellStepYPx = 100f,
                minColSpan = 2,
                maxColSpan = 4,
                minRowSpan = 1,
                maxRowSpan = 3,
                cols = 6,
                rows = 4
            )
        )
    }

    @Test
    fun `formatSunTime respeta formato 24h y 12h para amanecer y atardecer`() {
        assertEquals("06:15", formatSunTime("06:15 AM", use24HourFormat = true))
        assertEquals("6:15 AM", formatSunTime("06:15 AM", use24HourFormat = false))
        assertEquals("19:45", formatSunTime("07:45 PM", use24HourFormat = true))
        assertEquals("7:45 PM", formatSunTime("07:45 PM", use24HourFormat = false))
        assertEquals("7:45 PM", formatSunTime("19:45", use24HourFormat = false))
        assertEquals("--", formatSunTime("--", use24HourFormat = true))
    }
}
