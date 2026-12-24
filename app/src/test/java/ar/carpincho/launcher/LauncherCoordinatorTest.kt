/**
 * Qué hace: Pruebas TDD para A3 (reflow no destructivo en rotación) y A4 (arranque en frío de clima y rotación de fondos).
 * Cómo se usa: Ejecutar con ./gradlew testDebugUnitTest.
 */
package ar.carpincho.launcher

import ar.carpincho.launcher.data.persistence.StateStore
import ar.carpincho.launcher.data.wallhaven.MutableNetworkPolicy
import ar.carpincho.launcher.data.wallhaven.NetworkStatus
import ar.carpincho.launcher.domain.model.DockItem
import ar.carpincho.launcher.domain.model.GridConfig
import ar.carpincho.launcher.domain.model.GridItem
import ar.carpincho.launcher.domain.model.HomePageModel
import ar.carpincho.launcher.domain.model.InstalledApp
import ar.carpincho.launcher.domain.model.LauncherPersistedState
import ar.carpincho.launcher.domain.model.LayoutProfile
import ar.carpincho.launcher.domain.model.WallpaperConfig
import ar.carpincho.launcher.domain.model.WallpaperItem
import ar.carpincho.launcher.domain.model.WallpaperRotationSource
import ar.carpincho.launcher.ui.home.AddAppOutcome
import ar.carpincho.launcher.ui.home.LauncherStateManager
import ar.carpincho.launcher.ui.home.StateMutation
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LauncherCoordinatorTest {

    private class FakeStateStore(
        var stored: LauncherPersistedState,
        private val saveDelayMs: Long = 0L
    ) : StateStore {
        var saveCount = 0
        val savedCities = mutableListOf<String>()
        override suspend fun load(): LauncherPersistedState = stored
        override suspend fun save(state: LauncherPersistedState): Boolean {
            if (saveDelayMs > 0L) delay(saveDelayMs)
            saveCount++
            savedCities += state.weatherConfig.city
            stored = state
            return true
        }
    }

    @Test
    fun `A3 rotar portrait a landscape y volver a portrait no persiste cambios y restaura layout original`() = runTest {
        val originalPages = listOf(
            HomePageModel(
                id = "p1",
                items = listOf(
                    GridItem.AppItem("a1", "com.a/.Main", "com.a", col = 0, row = 4),
                    GridItem.AppItem("a2", "com.b/.Main", "com.b", col = 3, row = 4)
                )
            )
        )
        val store = FakeStateStore(
            LauncherPersistedState(
                pages = originalPages,
                gridConfigsByProfile = mapOf(
                    LayoutProfile.COMPACT_PORTRAIT to GridConfig(columns = 4, rows = 5),
                    LayoutProfile.EXPANDED_LANDSCAPE to GridConfig(columns = 6, rows = 3)
                )
            )
        )
        var weatherStarts = 0
        val manager = LauncherStateManager(
            store = store,
            scope = backgroundScope,
            onStartWeatherLoop = { weatherStarts++ },
            nowMs = { testScheduler.currentTime }
        )

        // Métricas antes de terminar la carga no deben guardar ni alterar el estado
        manager.updateWindowMetrics(widthDp = 960, heightDp = 600)
        assertEquals(0, store.saveCount)

        manager.markLoaded(store.load())
        val savesAfterLoad = store.saveCount

        // En perfil tablet reducido (6x3), displayPages adapta filas 4->visibles sin tocar state.pages ni guardar
        assertEquals(LayoutProfile.EXPANDED_LANDSCAPE, manager.activeProfile.value)
        assertTrue(manager.displayPages.value.flatMap { it.items }.all { it.row < 3 })
        assertEquals(savesAfterLoad, store.saveCount)

        // Al volver a teléfono portrait (4x5), displayPages vuelve exactamente al layout original
        manager.updateWindowMetrics(widthDp = 411, heightDp = 882)
        assertEquals(LayoutProfile.COMPACT_PORTRAIT, manager.activeProfile.value)
        assertEquals(originalPages, manager.displayPages.value)
        assertEquals(savesAfterLoad, store.saveCount)
    }

    @Test
    fun `A4 isForeground arranca en false y setForeground true inicia clima y autorotacion con cache fresco`() = runTest {
        val store = FakeStateStore(
            LauncherPersistedState(
                wallpaperConfig = WallpaperConfig(autoRotateMinutes = 1, currentWallpaperUrl = "https://w.wallhaven.cc/1.jpg")
            )
        )
        var weatherStarts = 0
        val manager = LauncherStateManager(
            store = store,
            scope = backgroundScope,
            onStartWeatherLoop = { weatherStarts++ },
            nowMs = { testScheduler.currentTime }
        )

        assertFalse(manager.isForeground.value)
        manager.markLoaded(store.load())
        manager.setWallpapers(
            listOf(
                WallpaperItem("1", "https://w.wallhaven.cc/1.jpg", "", 1920, 1080, 1.7f, "general", 100),
                WallpaperItem("2", "https://w.wallhaven.cc/2.jpg", "", 1920, 1080, 1.7f, "general", 100)
            ),
            fromCache = true
        )

        // Mientras el launcher está activo con pantalla prendida, la rotación automática se difiere para evitar tironeos
        manager.setForeground(true)
        runCurrent()
        assertEquals(1, weatherStarts)

        advanceTimeBy(61_000L)
        runCurrent()
        assertEquals("https://w.wallhaven.cc/1.jpg", manager.state.value.wallpaperConfig.currentWallpaperUrl)

        // Al salir del launcher / apagar pantalla (onStop -> setForeground(false)) aplica el cambio diferido
        manager.setForeground(false)
        assertEquals("https://w.wallhaven.cc/2.jpg", manager.state.value.wallpaperConfig.currentWallpaperUrl)
    }

    @Test
    fun `autorotacion manual funciona en foreground pero automatica solo aplica fuera de pantalla activa`() = runTest {
        val store = FakeStateStore(
            LauncherPersistedState(
                wallpaperConfig = WallpaperConfig(autoRotateMinutes = 1, currentWallpaperUrl = "https://w.wallhaven.cc/1.jpg")
            )
        )
        var screenOn = true
        val preloaded = mutableListOf<String>()
        val manager = LauncherStateManager(
            store = store,
            scope = backgroundScope,
            onStartWeatherLoop = {},
            nowMs = { testScheduler.currentTime },
            isScreenInteractive = { screenOn },
            onPreloadWallpaper = { preloaded += it }
        )

        manager.markLoaded(store.load())
        manager.setWallpapers(
            listOf(
                WallpaperItem("1", "https://w.wallhaven.cc/1.jpg", "", 1920, 1080, 1.7f, "general", 100),
                WallpaperItem("2", "https://w.wallhaven.cc/2.jpg", "", 1920, 1080, 1.7f, "general", 100),
                WallpaperItem("3", "https://w.wallhaven.cc/3.jpg", "", 1920, 1080, 1.7f, "general", 100)
            ),
            fromCache = true
        )

        manager.setForeground(true)
        advanceTimeBy(61_000L)
        runCurrent()
        assertEquals("https://w.wallhaven.cc/1.jpg", manager.state.value.wallpaperConfig.currentWallpaperUrl)
        assertTrue("Debe precargar el próximo fondo mientras espera salir del launcher", "https://w.wallhaven.cc/2.jpg" in preloaded)

        // El cambio manual del usuario sigue aplicando al instante aunque esté en foreground
        assertTrue(manager.rotateWallpaperNow())
        assertEquals("https://w.wallhaven.cc/2.jpg", manager.state.value.wallpaperConfig.currentWallpaperUrl)

        // Si vence el intervalo con pantalla apagada, puede rotar sin esperar onStop
        screenOn = false
        advanceTimeBy(61_000L)
        runCurrent()
        assertEquals("https://w.wallhaven.cc/3.jpg", manager.state.value.wallpaperConfig.currentWallpaperUrl)
    }

    @Test
    fun `B8 requestRefreshApps debouncia broadcasts y no pisa mutaciones concurrentes`() = runTest {
        val store = FakeStateStore(LauncherPersistedState())
        val manager = LauncherStateManager(
            store = store,
            scope = backgroundScope,
            onStartWeatherLoop = {},
            nowMs = { testScheduler.currentTime }
        )
        manager.markLoaded(store.load())

        val appA = InstalledApp(
            componentKey = "pkg.a/.Main",
            packageName = "pkg.a",
            className = ".Main",
            label = "App A",
            normalizedLabel = "app a"
        )
        val appHidden = InstalledApp(
            componentKey = "pkg.b/.Main",
            packageName = "pkg.b",
            className = ".Main",
            label = "App B",
            normalizedLabel = "app b"
        )
        var loadCalls = 0
        val gate = kotlinx.coroutines.CompletableDeferred<List<InstalledApp>>()

        // Tres llamadas rápidas dentro de 300ms deben agruparse en una sola carga
        repeat(3) {
            manager.requestRefreshApps(
                debounceMs = 300L,
                loadApps = {
                    loadCalls++
                    gate.await()
                },
                onAppsLoaded = {}
            )
            advanceTimeBy(100L)
        }
        runCurrent()
        assertEquals(0, loadCalls)

        advanceTimeBy(250L)
        runCurrent()
        assertEquals(1, loadCalls)

        // Mientras loadApps está en vuelo, el usuario cambia configuración de ciudad y oculta pkg.b
        manager.updateState { current ->
            current.copy(
                weatherConfig = current.weatherConfig.copy(city = "Salta,AR"),
                hiddenPackages = current.hiddenPackages + "pkg.b"
            )
        }

        // Al completarse loadApps, debe conservar city="Salta,AR" y respetar pkg.b oculta
        gate.complete(listOf(appA, appHidden))
        runCurrent()

        assertEquals("Salta,AR", manager.state.value.weatherConfig.city)
        val renderedPkgs = manager.state.value.pages.flatMap { it.items }
            .filterIsInstance<ar.carpincho.launcher.domain.model.GridItem.AppItem>()
            .map { it.packageName }
        assertTrue("pkg.a debe agregarse al grid", "pkg.a" in renderedPkgs)
        assertFalse("pkg.b oculta concurrentemente no debe agregarse", "pkg.b" in renderedPkgs)
    }

    @Test
    fun `E11 rotateWallpaperNow envuelve ciclicamente y respeta autoRotateMinutes 0`() = runTest {
        val store = FakeStateStore(
            LauncherPersistedState(
                wallpaperConfig = WallpaperConfig(
                    autoRotateMinutes = 0,
                    currentWallpaperUrl = "https://w.wallhaven.cc/1.jpg"
                )
            )
        )
        val manager = LauncherStateManager(
            store = store,
            scope = backgroundScope,
            onStartWeatherLoop = {},
            nowMs = { testScheduler.currentTime }
        )
        manager.markLoaded(store.load())
        manager.setWallpapers(
            listOf(
                WallpaperItem("1", "https://w.wallhaven.cc/1.jpg", "", 1920, 1080, 1.7f, "general", 100),
                WallpaperItem("2", "https://w.wallhaven.cc/2.jpg", "", 1920, 1080, 1.7f, "general", 100),
                WallpaperItem("3", "https://w.wallhaven.cc/3.jpg", "", 1920, 1080, 1.7f, "general", 100)
            ),
            fromCache = false
        )
        manager.setForeground(true)
        advanceTimeBy(120_000L)
        runCurrent()
        // Con autoRotateMinutes = 0 no rota automáticamente
        assertEquals("https://w.wallhaven.cc/1.jpg", manager.state.value.wallpaperConfig.currentWallpaperUrl)

        // Rotación manual cicla 1 -> 2 -> 3 -> 1
        assertTrue(manager.rotateWallpaperNow())
        assertEquals("https://w.wallhaven.cc/2.jpg", manager.state.value.wallpaperConfig.currentWallpaperUrl)
        assertTrue(manager.rotateWallpaperNow())
        assertEquals("https://w.wallhaven.cc/3.jpg", manager.state.value.wallpaperConfig.currentWallpaperUrl)
        assertTrue(manager.rotateWallpaperNow())
        assertEquals("https://w.wallhaven.cc/1.jpg", manager.state.value.wallpaperConfig.currentWallpaperUrl)
    }

    @Test
    fun `tablets usan layout horizontal por defecto`() = runTest {
        assertEquals(LayoutProfile.EXPANDED_LANDSCAPE, LayoutProfile.resolve(widthDp = 1280, heightDp = 800))
        assertEquals(LayoutProfile.EXPANDED_LANDSCAPE, LayoutProfile.resolve(widthDp = 600, heightDp = 600))
        assertEquals(LayoutProfile.EXPANDED_PORTRAIT, LayoutProfile.resolve(widthDp = 800, heightDp = 1280))
        assertEquals(LayoutProfile.COMPACT_PORTRAIT, LayoutProfile.resolve(widthDp = 360, heightDp = 800))

        val store = FakeStateStore(LauncherPersistedState())
        val manager = LauncherStateManager(
            store = store,
            scope = backgroundScope,
            onStartWeatherLoop = {},
            initialProfile = LayoutProfile.EXPANDED_LANDSCAPE
        )
        assertEquals(LayoutProfile.EXPANDED_LANDSCAPE, manager.activeProfile.value)
    }

    @Test
    fun `mutatePages materializa displayPages si la pagina pertenece a un reflow temporal`() = runTest {
        val fullItems = (0 until 20).map { idx ->
            GridItem.AppItem(
                id = "app-$idx",
                componentKey = "pkg.$idx/.Main",
                packageName = "pkg.$idx",
                col = idx % 4,
                row = idx / 4
            )
        }
        val store = FakeStateStore(
            LauncherPersistedState(
                pages = listOf(HomePageModel("page-1", fullItems)),
                gridConfigsByProfile = mapOf(
                    LayoutProfile.COMPACT_PORTRAIT to GridConfig(columns = 4, rows = 5),
                    LayoutProfile.EXPANDED_LANDSCAPE to GridConfig(columns = 6, rows = 3)
                )
            )
        )
        val manager = LauncherStateManager(
            store = store,
            scope = backgroundScope,
            onStartWeatherLoop = {}
        )
        manager.markLoaded(store.load())
        // Cambiar a perfil tablet 6x3 genera 2 páginas en displayPages aunque state.pages tenía 1
        manager.updateWindowMetrics(widthDp = 960, heightDp = 600)
        assertEquals(2, manager.displayPages.value.size)
        val overflowPageId = manager.displayPages.value[1].id

        var resolvedPageExists = false
        manager.updatePagesAtomically(targetDisplayPageId = overflowPageId) { current, resolvedId ->
            resolvedPageExists = current.pages.any { it.id == resolvedId }
            current
        }
        assertTrue("La página adaptada debe materializarse en state.pages antes de mutar", resolvedPageExists)
    }

    @Test
    fun `applyWallpaperUrl desactiva useSystemWallpaper para que el fondo elegido sea visible`() = runTest {
        val store = FakeStateStore(
            LauncherPersistedState(
                wallpaperConfig = WallpaperConfig(
                    useSystemWallpaper = true,
                    currentWallpaperUrl = ""
                )
            )
        )
        val manager = LauncherStateManager(
            store = store,
            scope = backgroundScope,
            onStartWeatherLoop = {},
            nowMs = { testScheduler.currentTime }
        )
        manager.markLoaded(store.load())

        manager.applyWallpaperUrl("https://w.wallhaven.cc/full/aa/wallhaven-aa1111.jpg")
        assertEquals("https://w.wallhaven.cc/full/aa/wallhaven-aa1111.jpg", manager.state.value.wallpaperConfig.currentWallpaperUrl)
        assertFalse(manager.state.value.wallpaperConfig.useSystemWallpaper)
    }

    @Test
    fun `A2 guardar y fijar fondo aplica fileUri como currentWallpaperUrl y guarda sourceUrl aparte`() = runTest {
        val store = FakeStateStore(
            LauncherPersistedState(
                wallpaperConfig = WallpaperConfig(useSystemWallpaper = true)
            )
        )
        val manager = LauncherStateManager(
            store = store,
            scope = backgroundScope,
            onStartWeatherLoop = {},
            nowMs = { testScheduler.currentTime }
        )
        manager.markLoaded(store.load())

        val remoteUrl = "https://w.wallhaven.cc/full/aa/wallhaven-aa1111.jpg"
        val fileUri = "file:///data/user/0/ar.carpincho.launcher/files/wallpapers/wh-1234.jpg"
        manager.applySavedWallpaper(fileUri = fileUri, setAsDefault = true, sourceUrl = remoteUrl)

        val cfg = manager.state.value.wallpaperConfig
        assertEquals(fileUri, cfg.currentWallpaperUrl)
        assertEquals(fileUri, cfg.defaultWallpaperUri)
        assertEquals(remoteUrl, cfg.sourceWallpaperUrl)
        assertFalse(cfg.useSystemWallpaper)
    }

    @Test
    fun `B6 autoRotateWifiOnly en datos moviles rota fondos locales y reintenta con backoff si lista vacia`() = runTest {
        val store = FakeStateStore(
            LauncherPersistedState(
                wallpaperConfig = WallpaperConfig(
                    autoRotateMinutes = 5,
                    autoRotateUnmeteredOnly = true,
                    currentWallpaperUrl = "file:///local/1.jpg"
                )
            )
        )
        val policy = MutableNetworkPolicy(NetworkStatus(isConnected = false, isUnmetered = false, isWifi = false))
        var syncRetries = 0
        val preloaded = mutableListOf<String>()
        val manager = LauncherStateManager(
            store = store,
            scope = backgroundScope,
            onStartWeatherLoop = {},
            nowMs = { testScheduler.currentTime },
            networkPolicy = policy,
            localRotationUrisProvider = { listOf("file:///local/1.jpg", "file:///local/2.jpg") },
            onPreloadWallpaper = { preloaded += it },
            onRetrySyncWallhaven = { syncRetries++ }
        )
        manager.markLoaded(store.load())
        manager.setWallpapers(
            listOf(
                WallpaperItem("1", "https://w.wallhaven.cc/1.jpg", "", 1080, 1920, 0.56f, "general", 100),
                WallpaperItem("2", "https://w.wallhaven.cc/2.jpg", "", 1080, 1920, 0.56f, "general", 100)
            ),
            fromCache = false
        )
        manager.setForeground(true)
        advanceTimeBy(5 * 60_000L + 100L)
        runCurrent()

        // Mientras el launcher está activo con pantalla prendida, no cambia delante del usuario
        assertEquals("file:///local/1.jpg", manager.state.value.wallpaperConfig.currentWallpaperUrl)

        // Sin Wi-Fi y con autoRotateUnmeteredOnly=true, al salir del launcher aplica local/2.jpg sin descargar remoto
        manager.setForeground(false)
        assertEquals("file:///local/2.jpg", manager.state.value.wallpaperConfig.currentWallpaperUrl)

        // Al volver a foreground con red no medida y lista vacía, el loop despierta y reintenta sync
        manager.setWallpapers(emptyList(), fromCache = false)
        policy.update(NetworkStatus(isConnected = true, isUnmetered = true, isWifi = true))
        manager.setForeground(true)
        advanceTimeBy(5 * 60_000L + 20_000L)
        runCurrent()
        assertTrue("El loop de rotación debe reintentar sincronizar si no tiene candidatos", syncRetries >= 1)
    }

    @Test
    fun `D1 toggleFavoriteWallpaper marca y desmarca favoritos locales`() = runTest {
        val store = FakeStateStore(LauncherPersistedState())
        val manager = LauncherStateManager(
            store = store,
            scope = backgroundScope,
            onStartWeatherLoop = {},
            nowMs = { testScheduler.currentTime }
        )
        manager.markLoaded(store.load())
        val uri = "file:///data/user/0/ar.carpincho.launcher/files/wallpapers/wh-1.jpg"

        assertTrue(manager.toggleFavoriteWallpaper(uri))
        assertTrue(uri in manager.state.value.wallpaperConfig.favoriteWallpaperUris)

        assertFalse(manager.toggleFavoriteWallpaper(uri))
        assertFalse(uri in manager.state.value.wallpaperConfig.favoriteWallpaperUris)
    }

    @Test
    fun `D2 rotationSource SAVED y FAVORITES rotan localmente sin depender de Wallhaven`() = runTest {
        val store = FakeStateStore(
            LauncherPersistedState(
                wallpaperConfig = WallpaperConfig(
                    rotationSource = WallpaperRotationSource.FAVORITES,
                    favoriteWallpaperUris = setOf("file:///fav/1.jpg", "file:///fav/2.jpg"),
                    currentWallpaperUrl = "file:///fav/1.jpg"
                )
            )
        )
        val manager = LauncherStateManager(
            store = store,
            scope = backgroundScope,
            onStartWeatherLoop = {},
            localRotationUrisProvider = { listOf("file:///saved/a.jpg", "file:///saved/b.jpg") }
        )
        manager.markLoaded(store.load())
        manager.setWallpapers(
            listOf(WallpaperItem("1", "https://w.wallhaven.cc/1.jpg", "", 1080, 1920, 0.56f, "general", 100)),
            fromCache = false
        )

        assertTrue(manager.rotateWallpaperNow())
        assertEquals("file:///fav/2.jpg", manager.state.value.wallpaperConfig.currentWallpaperUrl)

        manager.updateState { current ->
            current.copy(
                wallpaperConfig = current.wallpaperConfig.copy(
                    rotationSource = WallpaperRotationSource.SAVED,
                    currentWallpaperUrl = "file:///saved/a.jpg"
                )
            )
        }
        assertTrue(manager.rotateWallpaperNow())
        assertEquals("file:///saved/b.jpg", manager.state.value.wallpaperConfig.currentWallpaperUrl)
    }

    @Test
    fun `D mutateState evalua transformaciones puras una sola vez y serializa mutaciones concurrentes`() = runTest {
        val store = FakeStateStore(LauncherPersistedState())
        val manager = LauncherStateManager(
            store = store,
            scope = backgroundScope,
            onStartWeatherLoop = {},
            nowMs = { testScheduler.currentTime }
        )
        manager.markLoaded(store.load())

        var invocations = 0
        val result = manager.mutateState { current ->
            invocations++
            StateMutation(
                nextState = current.copy(weatherConfig = current.weatherConfig.copy(city = "Rosario")),
                result = "ok-rosario"
            )
        }
        assertEquals("ok-rosario", result)
        assertEquals(1, invocations)
        assertEquals("Rosario", manager.state.value.weatherConfig.city)

        // Mutaciones concurrentes desde múltiples corrutinas no pierden incrementos
        val jobs = (1..20).map { idx ->
            launch {
                manager.mutateState { current ->
                    val nextCount = (current.appLaunchCounts["com.a/.Main"] ?: 0) + 1
                    StateMutation(
                        nextState = current.copy(appLaunchCounts = current.appLaunchCounts + ("com.a/.Main" to nextCount)),
                        result = Unit
                    )
                }
            }
        }
        jobs.forEach { it.join() }
        assertEquals(20, manager.state.value.appLaunchCounts["com.a/.Main"])
    }

    @Test
    fun `B addAppToPageIfAbsent rechaza apps ya ubicadas en paginas carpetas o dock incluso con toques repetidos`() = runTest {
        val pageFolder = GridItem.FolderItem("f1", "Juegos", listOf("com.folder/.Main"), col = 1, row = 0)
        val looseApp = GridItem.AppItem("a1", "com.loose/.Main", "com.loose", col = 0, row = 0)
        val dockApp = DockItem.DockApp("d1", "com.dock/.Main", "com.dock")
        val dockFolder = DockItem.DockFolder("df1", "Chat", listOf("com.dfolder/.Main"))

        val store = FakeStateStore(
            LauncherPersistedState(
                pages = listOf(HomePageModel("p1", listOf(looseApp, pageFolder))),
                dockItems = listOf(dockApp, dockFolder)
            )
        )
        val manager = LauncherStateManager(
            store = store,
            scope = backgroundScope,
            onStartWeatherLoop = {},
            nowMs = { testScheduler.currentTime }
        )
        manager.markLoaded(store.load())

        fun installed(pkg: String) = InstalledApp("$pkg/.Main", pkg, ".Main", pkg, pkg)

        assertEquals(AddAppOutcome.ALREADY_PLACED, manager.addAppToPageIfAbsent(installed("com.loose"), 0))
        assertEquals(AddAppOutcome.ALREADY_PLACED, manager.addAppToPageIfAbsent(installed("com.folder"), 0))
        assertEquals(AddAppOutcome.ALREADY_PLACED, manager.addAppToPageIfAbsent(installed("com.dock"), 0))
        assertEquals(AddAppOutcome.ALREADY_PLACED, manager.addAppToPageIfAbsent(installed("com.dfolder"), 0))

        // App nueva sí se agrega, y un segundo toque repetido inmediato se rechaza
        val freshApp = installed("com.fresh")
        assertEquals(AddAppOutcome.ADDED, manager.addAppToPageIfAbsent(freshApp, 0))
        assertEquals(AddAppOutcome.ALREADY_PLACED, manager.addAppToPageIfAbsent(freshApp, 0))

        val pageCountOfFresh = manager.state.value.pages.flatMap { it.items }
            .filterIsInstance<GridItem.AppItem>()
            .count { it.componentKey == "com.fresh/.Main" }
        assertEquals(1, pageCountOfFresh)
    }

    @Test
    fun `E flushPendingSave guarda antes de cancelar scope y un debounce viejo no pisa un snapshot nuevo`() = runTest {
        val store = FakeStateStore(LauncherPersistedState(), saveDelayMs = 50L)
        val ownedScope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        val manager = LauncherStateManager(
            store = store,
            scope = ownedScope,
            onStartWeatherLoop = {},
            nowMs = { testScheduler.currentTime }
        )
        manager.markLoaded(store.load())

        // Cambio 1 con debounce (250ms)
        manager.updateState(immediate = false) { it.copy(weatherConfig = it.weatherConfig.copy(city = "Vieja")) }
        assertTrue(manager.hasPendingSave())

        // Antes de vencer los 250ms llega Cambio 2 más nuevo
        advanceTimeBy(100L)
        manager.updateState(immediate = false) { it.copy(weatherConfig = it.weatherConfig.copy(city = "Nueva")) }
        assertTrue(manager.hasPendingSave())

        // flushPendingSave mientras el scope sigue vivo fuerza el guardado de "Nueva" y nunca escribe "Vieja"
        manager.flushPendingSave()
        runCurrent()
        advanceTimeBy(100L)
        runCurrent()

        assertFalse(manager.hasPendingSave())
        assertEquals("Nueva", store.stored.weatherConfig.city)
        assertFalse("El snapshot viejo debounced no debe escribirse", "Vieja" in store.savedCities)

        // Cambio 3 pendiente y flushOnClear ANTES de cancelar el scope (como ViewModel.onCleared)
        manager.updateState(immediate = false) { it.copy(weatherConfig = it.weatherConfig.copy(city = "Final")) }
        assertTrue(manager.hasPendingSave())
        var syncSavedCity: String? = null
        manager.flushPendingSaveOnClear { snapshot ->
            syncSavedCity = snapshot.weatherConfig.city
            true
        }
        ownedScope.cancel()
        assertEquals("Final", syncSavedCity)
        assertFalse(manager.hasPendingSave())

        // Llamar flushPendingSave después de cancelar el scope no lanza excepción ni lanza corrutinas muertas
        manager.flushPendingSave()
    }

    @Test
    fun `runWhenLoaded espera a markLoaded si una accion llega antes de terminar la carga inicial`() = runTest {
        val initialPersisted = LauncherPersistedState(
            pages = listOf(
                HomePageModel(
                    id = "page-saved",
                    items = listOf(GridItem.AppItem("a1", "com.saved/.Main", "com.saved", col = 0, row = 0))
                )
            )
        )
        val store = FakeStateStore(initialPersisted)
        val manager = LauncherStateManager(
            store = store,
            scope = backgroundScope,
            onStartWeatherLoop = {},
            nowMs = { testScheduler.currentTime }
        )

        // Llega una acción (ej. onActivityResult de widget tras recreación) ANTES de que markLoaded termine
        manager.runWhenLoaded {
            manager.updateState { current ->
                current.copy(
                    pages = current.pages + HomePageModel(
                        id = "page-after",
                        items = listOf(GridItem.NativeWidgetItem("w1", 99, "com.w/.W", 0, 0, 2, 2))
                    )
                )
            }
        }
        runCurrent()
        assertFalse(manager.isLoaded.value)

        // Termina store.load() -> markLoaded debe ejecutarse y LUEGO aplicarse la acción encolada sin perderla
        manager.markLoaded(store.load())
        runCurrent()

        assertTrue(manager.isLoaded.value)
        assertTrue(manager.state.value.pages.any { it.id == "page-saved" })
        assertTrue(manager.state.value.pages.any { p -> p.items.any { it is GridItem.NativeWidgetItem && it.appWidgetId == 99 } })
    }

    @Test
    fun `requestRefreshApps espera a isLoaded antes de reconciliar contra el estado`() = runTest {
        val persisted = LauncherPersistedState(
            pages = listOf(
                HomePageModel(
                    id = "page-persisted",
                    items = listOf(GridItem.AppItem("a1", "com.keep/.Main", "com.keep", col = 0, row = 0))
                )
            )
        )
        val store = FakeStateStore(persisted)
        val manager = LauncherStateManager(
            store = store,
            scope = backgroundScope,
            onStartWeatherLoop = {},
            nowMs = { testScheduler.currentTime }
        )

        var reconciledSeen = false
        manager.requestRefreshApps(
            debounceMs = 0L,
            loadApps = {
                listOf(InstalledApp("com.keep/.Main", "com.keep", ".Main", "Keep", "keep"))
            },
            afterReconcile = {
                reconciledSeen = true
            }
        )
        runCurrent()

        // Antes de markLoaded(), NO debe reconciliar contra el estado vacío por defecto ni disparar afterReconcile
        assertFalse(reconciledSeen)
        assertEquals(0, store.saveCount)

        manager.markLoaded(store.load())
        runCurrent()

        assertTrue(reconciledSeen)
        assertTrue(manager.state.value.pages.any { p -> p.id == "page-persisted" && p.items.any { it.id == "a1" } })
    }

    @Test
    fun `ensureWallpaperRotateLoop corta el loop cuando marca pendingAutoRotate en primer plano`() = runTest {
        val store = FakeStateStore(
            LauncherPersistedState(
                wallpaperConfig = WallpaperConfig(
                    autoRotateMinutes = 5,
                    currentWallpaperUrl = "https://w.wallhaven.cc/1.jpg",
                    rotationSource = WallpaperRotationSource.WALLHAVEN
                )
            )
        )
        var ticks = 0
        val manager = LauncherStateManager(
            store = store,
            scope = backgroundScope,
            onStartWeatherLoop = {},
            isScreenInteractive = { true },
            nowMs = {
                ticks++
                testScheduler.currentTime
            }
        )
        manager.setWallpapers(
            listOf(
                WallpaperItem("1", "https://w.wallhaven.cc/1.jpg", "t1", 1920, 1080, 1.77f, "general", 100L),
                WallpaperItem("2", "https://w.wallhaven.cc/2.jpg", "t2", 1920, 1080, 1.77f, "general", 100L)
            ),
            fromCache = true
        )
        manager.markLoaded(store.load())
        manager.setForeground(true)
        runCurrent()

        // Pasan 6 minutos -> marca pendingAutoRotate y debe salir del loop sin seguir girando cada minuto
        advanceTimeBy(6 * 60_000L)
        runCurrent()
        val ticksAfterFirstDefer = ticks

        advanceTimeBy(20 * 60_000L)
        runCurrent()
        assertEquals("El loop no debe seguir despertando cada minuto tras diferir rotación", ticksAfterFirstDefer, ticks)

        // Al ir a background ejecuta la rotación pendiente
        manager.setForeground(false)
        runCurrent()
        assertEquals("https://w.wallhaven.cc/2.jpg", manager.state.value.wallpaperConfig.currentWallpaperUrl)
    }

    @Test
    fun `editar en portrait o split screen luego de ordenar en tablet landscape no destruye el layout landscape`() = runTest {
        // 1. Arrancamos en tablet landscape (8x4) con 6 ítems en la fila 3 y col 6..7 (fuera de 4x5)
        val landscapeItems = listOf(
            GridItem.AppItem("a1", "com.a/.Main", "com.a", col = 0, row = 0),
            GridItem.AppItem("a2", "com.b/.Main", "com.b", col = 7, row = 3),
            GridItem.AppItem("a3", "com.c/.Main", "com.c", col = 6, row = 3),
            GridItem.AppItem("a4", "com.d/.Main", "com.d", col = 5, row = 3),
            GridItem.AppItem("a5", "com.e/.Main", "com.e", col = 4, row = 3),
            GridItem.AppItem("a6", "com.f/.Main", "com.f", col = 3, row = 3)
        )
        val initialPages = listOf(HomePageModel(id = "p1", items = landscapeItems))
        val store = FakeStateStore(
            LauncherPersistedState(
                pages = initialPages,
                sortMode = ar.carpincho.launcher.domain.model.AppSortMode.MANUAL,
                gridConfigsByProfile = mapOf(
                    LayoutProfile.EXPANDED_LANDSCAPE to GridConfig(columns = 8, rows = 4),
                    LayoutProfile.COMPACT_PORTRAIT to GridConfig(columns = 4, rows = 5)
                )
            )
        )
        val manager = LauncherStateManager(
            store = store,
            scope = backgroundScope,
            onStartWeatherLoop = {},
            initialProfile = LayoutProfile.EXPANDED_LANDSCAPE,
            nowMs = { testScheduler.currentTime }
        )
        manager.markLoaded(store.load())
        assertEquals(LayoutProfile.EXPANDED_LANDSCAPE, manager.activeProfile.value)

        // 2. Rotamos a portrait / split screen (4x5): los ítems de col>=4 hacen reflow
        manager.updateWindowMetrics(widthDp = 400, heightDp = 800)
        assertEquals(LayoutProfile.COMPACT_PORTRAIT, manager.activeProfile.value)
        val portraitPages = manager.displayPages.value
        val itemToMove = portraitPages.flatMap { it.items }.first { it.id == "a2" }
        val pageOfItem = portraitPages.first { p -> p.items.any { it.id == itemToMove.id } }

        // 3. Movemos un ítem mientras estamos en portrait
        manager.updatePagesAtomically(
            targetDisplayPageId = pageOfItem.id,
            itemId = itemToMove.id
        ) { current, resolvedPageId ->
            val nextPages = current.pages.map { p ->
                if (p.id == resolvedPageId) {
                    p.copy(items = p.items.map { if (it.id == itemToMove.id) it.movedTo(2, 2) else it }.toImmutableList())
                } else p
            }
            current.copy(pages = nextPages)
        }

        // 4. Volvemos a tablet landscape: el layout original de landscape debe seguir intacto
        manager.updateWindowMetrics(widthDp = 1280, heightDp = 800)
        assertEquals(LayoutProfile.EXPANDED_LANDSCAPE, manager.activeProfile.value)
        val restoredLandscape = manager.displayPages.value.first().items.associateBy { it.id }
        assertEquals(7, restoredLandscape["a2"]?.col)
        assertEquals(3, restoredLandscape["a2"]?.row)
        assertEquals(6, restoredLandscape["a3"]?.col)
        assertEquals(3, restoredLandscape["a3"]?.row)
    }

    @Test
    fun `requestRefreshApps con ALPHABETICAL_ASC en portrait no reempaqueta override de tablet landscape`() = runTest {
        val landscapeOverride = ar.carpincho.launcher.domain.model.ProfilePlacementOverride(
            pageIds = listOf("p1"),
            placements = mapOf(
                "a1" to ar.carpincho.launcher.domain.model.ItemPlacement("p1", col = 7, row = 3),
                "a2" to ar.carpincho.launcher.domain.model.ItemPlacement("p1", col = 6, row = 2)
            )
        )
        val store = FakeStateStore(
            LauncherPersistedState(
                pages = listOf(
                    HomePageModel(
                        id = "p1",
                        items = listOf(
                            GridItem.AppItem("a1", "com.z/.Main", "com.z", col = 0, row = 0),
                            GridItem.AppItem("a2", "com.a/.Main", "com.a", col = 1, row = 0)
                        )
                    )
                ),
                sortMode = ar.carpincho.launcher.domain.model.AppSortMode.ALPHABETICAL_ASC,
                placementOverridesByProfile = mapOf(LayoutProfile.EXPANDED_LANDSCAPE to landscapeOverride),
                gridConfigsByProfile = mapOf(
                    LayoutProfile.EXPANDED_LANDSCAPE to GridConfig(columns = 8, rows = 4),
                    LayoutProfile.COMPACT_PORTRAIT to GridConfig(columns = 4, rows = 5)
                )
            )
        )
        val manager = LauncherStateManager(
            store = store,
            scope = backgroundScope,
            onStartWeatherLoop = {},
            initialProfile = LayoutProfile.COMPACT_PORTRAIT,
            nowMs = { testScheduler.currentTime }
        )
        manager.markLoaded(store.load())

        manager.requestRefreshApps(
            debounceMs = 0L,
            loadApps = {
                listOf(
                    InstalledApp("com.z/.Main", "com.z", ".Main", "Zeta", "zeta"),
                    InstalledApp("com.a/.Main", "com.a", ".Main", "Alpha", "alpha"),
                    InstalledApp("com.m/.Main", "com.m", ".Main", "Mid", "mid")
                )
            }
        )
        runCurrent()

        // El override de landscape no debe haberse borrado ni reempaquetado con 4x5
        val savedOverride = manager.state.value.placementOverridesByProfile[LayoutProfile.EXPANDED_LANDSCAPE]
        assertEquals(7, savedOverride?.placements?.get("a1")?.col)
        assertEquals(3, savedOverride?.placements?.get("a1")?.row)
        assertEquals(6, savedOverride?.placements?.get("a2")?.col)
        assertEquals(2, savedOverride?.placements?.get("a2")?.row)
    }
}
