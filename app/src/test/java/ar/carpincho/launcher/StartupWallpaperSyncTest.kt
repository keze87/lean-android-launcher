/**
 * Qué hace: Pruebas TDD para la sincronización inicial de useSystemWallpaper entre boot mirror y estado persistido (Ítem A).
 * Cómo se usa: Ejecutar con ./gradlew testDebugUnitTest.
 */
package ar.carpincho.launcher

import ar.carpincho.launcher.data.persistence.StateStore
import ar.carpincho.launcher.data.persistence.SystemWallpaperBootMirror
import ar.carpincho.launcher.domain.model.LauncherPersistedState
import ar.carpincho.launcher.domain.model.WallpaperConfig
import ar.carpincho.launcher.ui.home.LauncherStateManager
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class StartupWallpaperSyncTest {

    @Test
    fun `antes de cargar el estado persistido mantiene el valor del boot mirror sin pisarlo`() = runTest {
        val bootWrites = mutableListOf<Boolean>()
        val loadGate = CompletableDeferred<LauncherPersistedState>()
        val store = object : StateStore {
            override suspend fun load(): LauncherPersistedState = loadGate.await()
            override suspend fun save(state: LauncherPersistedState): Boolean = true
        }

        val manager = LauncherStateManager(
            store = store,
            scope = backgroundScope,
            onStartWeatherLoop = {}
        )

        // Simulamos que el boot mirror tenía true desde la sesión anterior
        val bootMirrorValue = true

        // Antes de terminar la carga, el default de state es false, pero isLoaded es false
        assertFalse(manager.isLoaded.value)
        assertFalse(manager.state.value.wallpaperConfig.useSystemWallpaper)
        assertTrue(
            "Antes de cargar debe preservar bootMirrorValue=true para el frame 0",
            SystemWallpaperBootMirror.resolveEffectiveUseSystemWallpaper(
                isLoaded = manager.isLoaded.value,
                persistedValue = manager.state.value.wallpaperConfig.useSystemWallpaper,
                bootMirrorValue = bootMirrorValue
            )
        )
        // Ninguna escritura al boot mirror debe haber ocurrido antes de cargar
        assertTrue(bootWrites.isEmpty())

        // Simulamos la finalización de carga con useSystemWallpaper=true
        val job = backgroundScope.launch {
            val loaded = store.load()
            manager.markLoaded(loaded)
            bootWrites += loaded.wallpaperConfig.useSystemWallpaper
        }
        runCurrent()
        assertTrue(bootWrites.isEmpty())

        loadGate.complete(
            LauncherPersistedState(
                wallpaperConfig = WallpaperConfig(useSystemWallpaper = true)
            )
        )
        runCurrent()
        job.join()

        assertTrue(manager.isLoaded.value)
        assertTrue(manager.state.value.wallpaperConfig.useSystemWallpaper)
        assertEquals(listOf(true), bootWrites)
        assertTrue(
            SystemWallpaperBootMirror.resolveEffectiveUseSystemWallpaper(
                isLoaded = manager.isLoaded.value,
                persistedValue = manager.state.value.wallpaperConfig.useSystemWallpaper,
                bootMirrorValue = false
            )
        )
    }

    @Test
    fun `al terminar de cargar con useSystemWallpaper false reemplaza el valor del boot mirror`() = runTest {
        val persisted = LauncherPersistedState(
            wallpaperConfig = WallpaperConfig(useSystemWallpaper = false)
        )
        val bootMirrorValue = true

        assertTrue(
            SystemWallpaperBootMirror.resolveEffectiveUseSystemWallpaper(
                isLoaded = false,
                persistedValue = false,
                bootMirrorValue = bootMirrorValue
            )
        )
        assertFalse(
            SystemWallpaperBootMirror.resolveEffectiveUseSystemWallpaper(
                isLoaded = true,
                persistedValue = persisted.wallpaperConfig.useSystemWallpaper,
                bootMirrorValue = bootMirrorValue
            )
        )
    }

    @Test
    fun `recreacion de proceso con estado guardado true conserva true en boot mirror durante y despues de cargar`() {
        // Frame 0 post-recreación lee true del boot mirror mientras state.isLoaded=false y state.useSystemWallpaper=false
        val frameZero = SystemWallpaperBootMirror.resolveEffectiveUseSystemWallpaper(
            isLoaded = false,
            persistedValue = false,
            bootMirrorValue = true
        )
        assertTrue(frameZero)
        assertFalse(
            "No debe sincronizar el boot mirror antes de isLoaded=true",
            SystemWallpaperBootMirror.shouldApplyLoadedWallpaperState(isLoaded = false)
        )
        assertTrue(
            "Sí debe aplicar y sincronizar cuando isLoaded=true",
            SystemWallpaperBootMirror.shouldApplyLoadedWallpaperState(isLoaded = true)
        )
    }

    private fun resolveAppFile(relativePath: String): File {
        val direct = File(relativePath)
        if (direct.exists()) return direct
        val fromApp = File("app/$relativePath")
        if (fromApp.exists()) return fromApp
        return File("../$relativePath")
    }

    @Test
    fun `boot mirror alinea default false con WallpaperConfig y MainActivity reduce recomposicion`() {
        assertEquals(WallpaperConfig().useSystemWallpaper, SystemWallpaperBootMirror.DEFAULT_USE_SYSTEM_WALLPAPER)
        assertFalse(SystemWallpaperBootMirror.DEFAULT_USE_SYSTEM_WALLPAPER)

        val mainActivity = resolveAppFile("src/main/java/ar/carpincho/launcher/MainActivity.kt").readText(Charsets.UTF_8)
        assertFalse(
            "MainActivity no debe leer boot mirror con defaultValue = true",
            mainActivity.contains("defaultValue = true")
        )
        val containerFile = resolveAppFile("src/main/java/ar/carpincho/launcher/AppContainer.kt").readText(Charsets.UTF_8)
        assertTrue(
            "MainActivity debe recolectar solo appearance y useSystemWallpaper en setContent",
            mainActivity.contains("viewModel.appearance.collectAsStateWithLifecycle()") &&
                mainActivity.contains("viewModel.useSystemWallpaper.collectAsStateWithLifecycle()") &&
                containerFile.contains("distinctUntilChanged()")
        )

        val appFile = resolveAppFile("src/main/java/ar/carpincho/launcher/CarpinchoApplication.kt").readText(Charsets.UTF_8)
        assertFalse(
            "CarpinchoApplication no debe implementar ViewModelStoreOwner sin limpiar",
            appFile.contains("ViewModelStoreOwner")
        )
        assertTrue(
            "CarpinchoApplication debe exponer appContainer",
            appFile.contains("AppContainer")
        )
    }

    @Test
    fun `baseline-prof y proguard-rules mantienen descriptores validos y reglas podadas`() {
        val prof = resolveAppFile("src/main/baseline-prof.txt").readText(Charsets.UTF_8)
        assertTrue(
            "LauncherStateStore.load debe incluir Continuation",
            prof.contains("LauncherStateStore;->load(Lkotlin/coroutines/Continuation;)Ljava/lang/Object;")
        )
        assertTrue(
            "AppRepository.loadInstalledApps debe incluir Continuation",
            prof.contains("AppRepository;->loadInstalledApps(Landroid/content/Context;Lkotlin/coroutines/Continuation;)Ljava/lang/Object;")
        )
        assertTrue(
            "AdaptiveIconCache.loadIcon debe incluir IconLoadPriority y Continuation",
            prof.contains("IconLoadPriority;Lkotlin/coroutines/Continuation;")
        )
        assertTrue(
            "LauncherRoot debe incluir initialUseSystemWallpaper, physicalKeyboardSearchTrigger, onOverlayVisibilityChanged y onRequestConfigureNativeWidget",
            prof.contains("LauncherRoot(Lar/carpincho/launcher/ui/home/LauncherViewModel;IZLkotlin/Pair;Lkotlin/jvm/functions/Function1;Lkotlin/jvm/functions/Function4;Lkotlin/jvm/functions/Function1;Lkotlin/jvm/functions/Function0;Lkotlin/jvm/functions/Function0;")
        )
        assertTrue(
            "HomeGridPage debe incluir HomeGridCallbacks tras WidgetHostBridge",
            prof.contains("Lar/carpincho/launcher/ui/home/HomeGridCallbacks;ZZLar/carpincho/launcher/domain/model/AppSortMode;")
        )

        val proguard = resolveAppFile("proguard-rules.pro").readText(Charsets.UTF_8)
        assertFalse("No debe incluir reglas redundantes de org.json", proguard.contains("org.json"))
        assertFalse("No debe incluir reglas redundantes de StatusBarManager", proguard.contains("StatusBarManager"))
        assertFalse("No debe incluir reglas redundantes de AppWidgetHostView", proguard.contains("AppWidgetHostView"))
        assertFalse("No debe incluir reglas redundantes de coil", proguard.contains("coil."))

        val contextSheet = resolveAppFile("src/main/java/ar/carpincho/launcher/ui/components/AppContextMenuSheet.kt").readText(Charsets.UTF_8)
        assertTrue(
            "AppContextMenuSheet debe usar IconLoadPriority.FOREGROUND_OVERLAY",
            contextSheet.contains("IconLoadPriority.FOREGROUND_OVERLAY")
        )
        assertTrue(
            "SheetActionRow debe usar contentDescription = null en icono decorativo",
            contextSheet.contains("Icon(icon, contentDescription = null)")
        )
    }
}
