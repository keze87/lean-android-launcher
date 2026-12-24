/**
 * Qué hace: Contenedor de dependencias compartidas a nivel aplicación (persistencia, caché de íconos, red, clima, Wallhaven y widgets).
 * Cómo se usa: Instanciado perezosamente en CarpinchoApplication y provisto a MainActivity/SettingsActivity vía launcherViewModelFactory().
 */
package ar.carpincho.launcher

import android.app.Application
import android.content.Context
import android.content.pm.LauncherApps
import android.net.Uri
import android.os.PowerManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import ar.carpincho.launcher.data.apps.AdaptiveIconCache
import ar.carpincho.launcher.data.apps.AppLaunchResult
import ar.carpincho.launcher.data.apps.AppRepository
import ar.carpincho.launcher.data.apps.AppShortcutsCache
import ar.carpincho.launcher.data.apps.IconLoader
import ar.carpincho.launcher.data.persistence.LauncherStateStore
import ar.carpincho.launcher.data.persistence.LayoutTransfer
import ar.carpincho.launcher.data.wallhaven.AndroidNetworkPolicy
import ar.carpincho.launcher.data.wallhaven.WallpaperStorage
import ar.carpincho.launcher.data.weather.WeatherCache
import ar.carpincho.launcher.data.weather.WeatherSyncCoordinator
import ar.carpincho.launcher.data.weather.WttrApi
import ar.carpincho.launcher.domain.model.AccentPalette
import ar.carpincho.launcher.domain.model.AppSortMode
import ar.carpincho.launcher.domain.model.AppearanceConfig
import ar.carpincho.launcher.domain.model.AppShortcutItem
import ar.carpincho.launcher.domain.model.CellBounds
import ar.carpincho.launcher.domain.model.DockConfig
import ar.carpincho.launcher.domain.model.GesturesConfig
import ar.carpincho.launcher.domain.model.GridConfig
import ar.carpincho.launcher.domain.model.GridItem
import ar.carpincho.launcher.domain.model.HomePageModel
import ar.carpincho.launcher.domain.model.IconShape
import ar.carpincho.launcher.domain.model.InstalledApp
import ar.carpincho.launcher.domain.model.LauncherPersistedState
import ar.carpincho.launcher.domain.model.LayoutProfile
import ar.carpincho.launcher.domain.model.MAX_LAUNCH_COUNT_ENTRIES
import ar.carpincho.launcher.domain.model.MAX_RECENT_APPS
import ar.carpincho.launcher.domain.model.PageDeletionPolicy
import ar.carpincho.launcher.domain.model.SavedWallpaperItem
import ar.carpincho.launcher.domain.model.ThemeMode
import ar.carpincho.launcher.domain.model.WallhavenFilter
import ar.carpincho.launcher.domain.model.WallhavenPageMeta
import ar.carpincho.launcher.domain.model.WallpaperConfig
import ar.carpincho.launcher.domain.model.WallpaperItem
import ar.carpincho.launcher.domain.model.WeatherState
import ar.carpincho.launcher.domain.model.WeatherWidgetConfig
import ar.carpincho.launcher.domain.search.AppSearchEngine
import ar.carpincho.launcher.ui.home.AddAppOutcome
import ar.carpincho.launcher.ui.home.LauncherStateManager
import ar.carpincho.launcher.ui.home.LauncherViewModel
import ar.carpincho.launcher.ui.home.PendingWallpaperSave
import ar.carpincho.launcher.ui.home.StateMutation
import ar.carpincho.launcher.ui.theme.WallpaperPalette
import ar.carpincho.launcher.widgets.WidgetAppGroup
import ar.carpincho.launcher.widgets.WidgetHostBridge
import ar.carpincho.launcher.widgets.WidgetManagerController
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AppContainer(
    private val application: Application,
    private val trimMemoryDispatcher: TrimMemoryDispatcher
) {
    private val appContext: Context = application.applicationContext
    private val containerScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val store = LauncherStateStore(appContext)
    private val networkPolicy = AndroidNetworkPolicy(appContext)
    private val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
    private val iconCache = AdaptiveIconCache(appContext)
    val iconLoader: IconLoader = iconCache
    private val shortcutsCache = AppShortcutsCache()
    private val iconCacheTrimListener = TrimMemoryListener { level -> iconCache.onTrimMemory(level) }
    val widgetController = WidgetManagerController(appContext)
    val widgetHost: WidgetHostBridge = widgetController
    private val widgetCacheTrimListener = TrimMemoryListener { level -> widgetController.onTrimMemory(level) }

    private val stateManager = LauncherStateManager(
        store = store,
        scope = containerScope,
        onStartWeatherLoop = { weatherCoordinator.ensureRunning() },
        onStopWeatherLoop = { weatherCoordinator.stop() },
        initialProfile = appContext.resources.configuration.let { cfg ->
            LayoutProfile.resolve(cfg.screenWidthDp, cfg.screenHeightDp)
        },
        networkPolicy = networkPolicy,
        localRotationUrisProvider = { wallpaperController.localRotationUris() },
        isScreenInteractive = { powerManager?.isInteractive != false },
        onPreloadWallpaper = { url -> wallpaperController.preloadWallpaperInBackground(url) },
        onRetrySyncWallhaven = { wallpaperController.syncWallhaven(forceNetwork = false, respectAutoNetworkPolicy = true) },
        onSaveFailed = { showToast("No se pudo guardar el diseño en disco") }
    )

    private val weatherCoordinator = WeatherSyncCoordinator(
        scope = containerScope,
        weatherConfigProvider = { state.value.weatherConfig },
        readCache = { WeatherCache.read(appContext) },
        writeCache = { cityKey, rawJson, nowMs -> WeatherCache.write(appContext, cityKey, rawJson, nowMs) },
        fetchRaw = { city -> WttrApi.fetchRaw(city) },
        networkPolicy = networkPolicy
    )

    private val _installedApps = MutableStateFlow<List<InstalledApp>>(emptyList())
    val installedApps: StateFlow<List<InstalledApp>> = _installedApps.asStateFlow()

    val appsByKey: StateFlow<ImmutableMap<String, InstalledApp>> = _installedApps
        .map { list -> list.associateBy { it.componentKey }.toImmutableMap() }
        .stateIn(containerScope, SharingStarted.Eagerly, persistentMapOf())

    private val _appsCatalogVersion = MutableStateFlow(0L)
    val appsCatalogVersion: StateFlow<Long> = _appsCatalogVersion.asStateFlow()

    private val _toastEvents = Channel<String>(Channel.BUFFERED)
    val toastEvents: Flow<String> = _toastEvents.receiveAsFlow()

    private val _wallpaperPalette = MutableStateFlow<WallpaperPalette?>(null)
    val wallpaperPalette: StateFlow<WallpaperPalette?> = _wallpaperPalette.asStateFlow()

    private val wallpaperController: WallpaperController = WallpaperController(
        appContext = appContext,
        containerScope = containerScope,
        stateManager = stateManager,
        networkPolicy = networkPolicy,
        showToast = ::showToast
    )
    val wallpaper: WallpaperController get() = wallpaperController

    private val workspaceMutator: WorkspaceMutator = WorkspaceMutator(
        stateManager = stateManager,
        activeProfile = stateManager.activeProfile,
        installedApps = installedApps,
        appsByKey = appsByKey,
        widgetController = widgetController,
        showToast = ::showToast
    )
    val workspace: WorkspaceMutator get() = workspaceMutator

    val state: StateFlow<LauncherPersistedState> = stateManager.state
    val appearance: StateFlow<AppearanceConfig> = stateManager.state
        .map { it.appearance }
        .distinctUntilChanged()
        .stateIn(containerScope, SharingStarted.Eagerly, stateManager.state.value.appearance)
    val useSystemWallpaper: StateFlow<Boolean> = stateManager.state
        .map { it.wallpaperConfig.useSystemWallpaper }
        .distinctUntilChanged()
        .stateIn(containerScope, SharingStarted.Eagerly, stateManager.state.value.wallpaperConfig.useSystemWallpaper)
    val displayPages: StateFlow<List<HomePageModel>> = stateManager.displayPages
    val isLoaded: StateFlow<Boolean> = stateManager.isLoaded
    val activeProfile: StateFlow<LayoutProfile> = stateManager.activeProfile
    val isForeground: StateFlow<Boolean> = stateManager.isForeground
    val wallpapers: StateFlow<List<WallpaperItem>> = wallpaperController.wallpapers
    val weather: StateFlow<WeatherState> = weatherCoordinator.weather
    val wallhavenPageMeta: StateFlow<WallhavenPageMeta> = wallpaperController.wallhavenPageMeta
    val wallhavenLoading: StateFlow<Boolean> = wallpaperController.wallhavenLoading
    val wallhavenStatus: StateFlow<String?> = wallpaperController.wallhavenStatus
    val savedWallpapers: StateFlow<List<SavedWallpaperItem>> = wallpaperController.savedWallpapers
    val wallpaperStorageStats: StateFlow<WallpaperStorage.WallpaperStorageStats> = wallpaperController.wallpaperStorageStats
    val pendingWallpaperSaveWarning: StateFlow<PendingWallpaperSave?> = wallpaperController.pendingWallpaperSaveWarning

    private val appRepository = AppRepository(shortcutsCache)
    private var launcherAppsCallback: LauncherApps.Callback? = null

    init {
        trimMemoryDispatcher.register(iconCacheTrimListener)
        trimMemoryDispatcher.register(widgetCacheTrimListener)
        launcherAppsCallback = appRepository.registerLauncherAppsCallback(
            context = appContext,
            shortcutsCache = shortcutsCache
        ) { changedPkgs ->
            refreshInstalledApps(changedPackages = changedPkgs, debounceMs = 300L)
        }
        containerScope.launch {
            val loadedState = store.load()
            stateManager.markLoaded(loadedState)
            val defUri = loadedState.wallpaperConfig.defaultWallpaperUri
            if (defUri.isNotBlank()) {
                val ok = withContext(Dispatchers.IO) {
                    WallpaperStorage.isWallpaperUriAccessible(appContext, defUri)
                }
                if (!ok) {
                    stateManager.updateState { current ->
                        if (current.wallpaperConfig.defaultWallpaperUri == defUri) {
                            current.copy(
                                wallpaperConfig = current.wallpaperConfig.copy(defaultWallpaperUri = "")
                            )
                        } else {
                            current
                        }
                    }
                }
            }
            refreshInstalledApps()
            withContext(Dispatchers.IO) {
                WallpaperStorage.cleanupOrphanTempFiles(appContext)
            }
            wallpaperController.refreshSavedWallpapers()
            wallpaperController.syncWallhaven(forceNetwork = false, respectAutoNetworkPolicy = true)
        }
    }

    fun launcherViewModelFactory(): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(LauncherViewModel::class.java)) {
                return LauncherViewModel(this@AppContainer) as T
            }
            throw IllegalArgumentException("ViewModel desconocido: ${modelClass.name}")
        }
    }

    fun updateWindowMetrics(widthDp: Int, heightDp: Int) =
        stateManager.updateWindowMetrics(widthDp, heightDp)

    fun showToast(message: String) {
        _toastEvents.trySend(message)
    }

    fun updateWallpaperPalette(palette: WallpaperPalette) {
        if (_wallpaperPalette.value != palette) {
            _wallpaperPalette.value = palette
            val currentAppearance = appearance.value
            if (currentAppearance.accentPalette == AccentPalette.WALLPAPER ||
                currentAppearance.themeMode == ThemeMode.WALLPAPER
            ) {
                iconCache.invalidateThemeAndLegacyIcons()
            }
        }
    }

    fun setForeground(foreground: Boolean) = stateManager.setForeground(foreground)

    fun flushPendingSave() = stateManager.flushPendingSave()

    fun onIconEnvironmentChanged(clearAll: Boolean) {
        if (clearAll) {
            iconCache.clear()
        } else {
            iconCache.invalidateThemeAndLegacyIcons()
        }
    }

    // --------------------------------------------------------- Apps e íconos

    fun refreshInstalledApps(changedPackages: List<String> = emptyList(), debounceMs: Long = 0L) {
        if (changedPackages.isNotEmpty()) {
            iconCache.invalidatePackages(changedPackages)
        }
        stateManager.requestRefreshApps(
            debounceMs = debounceMs,
            loadApps = {
                withContext(Dispatchers.IO) { appRepository.loadInstalledApps(appContext) }
            },
            onAppsLoaded = { apps ->
                val previousPackages = _installedApps.value.asSequence().map { it.packageName }.toSet()
                val currentPackages = apps.asSequence().map { it.packageName }.toSet()
                val removedPackages = previousPackages - currentPackages
                if (removedPackages.isNotEmpty()) {
                    iconCache.prunePackages(removedPackages)
                }
                _installedApps.value = apps
                _appsCatalogVersion.value = _appsCatalogVersion.value + 1L
            }
        )
    }

    fun prewarmFolderIcons(
        componentKeys: List<String>,
        shape: IconShape,
        useThemedIcons: Boolean,
        themedBgColor: Int,
        themedFgColor: Int,
        legacyBgColor: Int,
        sizePx: Int
    ) {
        iconCache.prewarmIcons(
            scope = containerScope,
            componentKeys = componentKeys,
            shape = shape,
            useThemedIcons = useThemedIcons,
            themedBgColor = themedBgColor,
            themedFgColor = themedFgColor,
            legacyBgColor = legacyBgColor,
            sizePx = sizePx
        )
    }

    fun prewarmIconsWithSizes(
        items: List<Pair<String, Int>>,
        shape: IconShape,
        useThemedIcons: Boolean,
        themedBgColor: Int,
        themedFgColor: Int,
        legacyBgColor: Int
    ) {
        iconCache.prewarmIconsWithSizes(
            scope = containerScope,
            items = items,
            shape = shape,
            useThemedIcons = useThemedIcons,
            themedBgColor = themedBgColor,
            themedFgColor = themedFgColor,
            legacyBgColor = legacyBgColor
        )
    }

    fun launchApp(app: InstalledApp) {
        when (val res = appRepository.launchApp(appContext, app.componentKey, app.label)) {
            AppLaunchResult.Launched -> {
                if (!state.value.trackAppUsageStats) return
                stateManager.updateState { current ->
                    if (!current.trackAppUsageStats) return@updateState current
                    val nextRecents = (listOf(app.componentKey) + current.recentAppKeys)
                        .distinct()
                        .take(MAX_RECENT_APPS)
                    val updatedCounts = current.appLaunchCounts.toMutableMap().apply {
                        put(app.componentKey, (this[app.componentKey] ?: 0) + 1)
                    }
                    val trimmedCounts = if (updatedCounts.size > MAX_LAUNCH_COUNT_ENTRIES) {
                        updatedCounts.entries
                            .sortedByDescending { it.value }
                            .take(MAX_LAUNCH_COUNT_ENTRIES)
                            .associate { it.toPair() }
                    } else {
                        updatedCounts
                    }
                    val updated = current.copy(
                        recentAppKeys = nextRecents,
                        appLaunchCounts = trimmedCounts
                    )
                    if (updated.sortMode == AppSortMode.MOST_USED) workspaceMutator.applyAutoSort(updated) else updated
                }
            }
            is AppLaunchResult.Failed -> showToast(res.message)
        }
    }

    suspend fun loadAppShortcuts(packageName: String): List<AppShortcutItem> =
        appRepository.loadAppShortcuts(appContext, packageName, shortcutsCache)

    fun launchAppShortcut(shortcut: AppShortcutItem) {
        if (!appRepository.launchShortcut(appContext, shortcut.packageName, shortcut.id)) {
            showToast("No se pudo abrir el atajo ${shortcut.displayLabel}")
        }
    }

    suspend fun searchApps(query: String): List<InstalledApp> = withContext(Dispatchers.Default) {
        val st = state.value
        AppSearchEngine.search(
            query = query,
            installedApps = _installedApps.value,
            hiddenPackages = st.hiddenPackages,
            recentAppKeys = st.recentAppKeys
        )
    }

    // --------------------------------------------------- Delegación Workspace

    fun hidePackage(packageName: String) = workspaceMutator.hidePackage(packageName)
    fun unhidePackage(packageName: String) = workspaceMutator.unhidePackage(packageName)
    fun addPage() = workspaceMutator.addPage()
    fun reorderPages(fromIndex: Int, toIndex: Int) = workspaceMutator.reorderPages(fromIndex, toIndex)
    fun deletePage(pageId: String, policy: PageDeletionPolicy) = workspaceMutator.deletePage(pageId, policy)

    fun moveGridItem(
        fromPageId: String,
        itemId: String,
        toPageId: String,
        targetCol: Int,
        targetRow: Int
    ): Boolean = workspaceMutator.moveGridItem(fromPageId, itemId, toPageId, targetCol, targetRow)

    fun moveItemToPage(fromPageId: String, itemId: String, targetPageIndex: Int): Boolean =
        workspaceMutator.moveItemToPage(fromPageId, itemId, targetPageIndex)

    fun removeGridItem(pageId: String, itemId: String) = workspaceMutator.removeGridItem(pageId, itemId)
    fun addAppToPage(app: InstalledApp, pageIndex: Int): AddAppOutcome = workspaceMutator.addAppToPage(app, pageIndex)
    fun addBuiltInWeatherWidget(pageIndex: Int): Boolean = workspaceMutator.addBuiltInWeatherWidget(pageIndex)

    suspend fun loadGroupedWidgetProviders(
        gridCols: Int,
        gridRows: Int,
        cellWidthDp: Float,
        cellHeightDp: Float
    ): List<WidgetAppGroup> = widgetController.loadGroupedProviders(gridCols, gridRows, cellWidthDp, cellHeightDp)

    suspend fun loadWidgetPreviewBitmap(providerComponent: String) =
        widgetController.loadPreviewBitmap(providerComponent)

    fun placeNativeWidget(
        appWidgetId: Int,
        providerComponent: String,
        colSpan: Int,
        rowSpan: Int,
        minColSpan: Int,
        minRowSpan: Int,
        maxColSpan: Int,
        maxRowSpan: Int,
        targetPageIndex: Int
    ): Boolean = workspaceMutator.placeNativeWidget(
        appWidgetId = appWidgetId,
        providerComponent = providerComponent,
        colSpan = colSpan,
        rowSpan = rowSpan,
        minColSpan = minColSpan,
        minRowSpan = minRowSpan,
        maxColSpan = maxColSpan,
        maxRowSpan = maxRowSpan,
        targetPageIndex = targetPageIndex
    )

    fun resizeWidget(pageId: String, itemId: String, newBounds: CellBounds): Boolean =
        workspaceMutator.resizeWidget(pageId, itemId, newBounds)

    fun updateGridConfig(profile: LayoutProfile, newConfig: GridConfig) =
        workspaceMutator.updateGridConfig(profile, newConfig)

    fun mergeAppsIntoFolder(pageId: String, sourceAppId: String, targetAppId: String, name: String = "Carpeta") =
        workspaceMutator.mergeAppsIntoFolder(pageId, sourceAppId, targetAppId, name)

    fun dropAppIntoFolder(pageId: String, sourceAppId: String, targetFolderId: String) =
        workspaceMutator.dropAppIntoFolder(pageId, sourceAppId, targetFolderId)

    fun wrapAppInFolder(pageId: String, appId: String, name: String = "Carpeta") =
        workspaceMutator.wrapAppInFolder(pageId, appId, name)

    fun moveAppToExistingFolder(
        sourcePageId: String?,
        sourceAppId: String?,
        componentKey: String,
        targetPageId: String,
        targetFolderId: String
    ) = workspaceMutator.moveAppToExistingFolder(sourcePageId, sourceAppId, componentKey, targetPageId, targetFolderId)

    fun renameFolder(pageId: String, folderId: String, newName: String) =
        workspaceMutator.renameFolder(pageId, folderId, newName)

    fun reorderFolderApps(pageId: String, folderId: String, fromIndex: Int, toIndex: Int) =
        workspaceMutator.reorderFolderApps(pageId, folderId, fromIndex, toIndex)

    fun addAppToFolder(pageId: String, folderId: String, componentKey: String) =
        workspaceMutator.addAppToFolder(pageId, folderId, componentKey)

    fun extractFolderAppToPage(pageId: String, folderId: String, componentKey: String) =
        workspaceMutator.extractFolderAppToPage(pageId, folderId, componentKey)

    fun extractFolderAppToDock(pageId: String, folderId: String, componentKey: String) =
        workspaceMutator.extractFolderAppToDock(pageId, folderId, componentKey)

    fun addAppToDock(app: InstalledApp) = workspaceMutator.addAppToDock(app)
    fun removeFromDock(dockItemId: String) = workspaceMutator.removeFromDock(dockItemId)
    fun setSortMode(mode: AppSortMode) = workspaceMutator.setSortMode(mode)
    fun toggleSortMode() = workspaceMutator.toggleSortMode()
    fun sortPagesIcons(descending: Boolean = false) = workspaceMutator.sortPagesIcons(descending)
    fun updateCyclicPages(enabled: Boolean) = workspaceMutator.updateCyclicPages(enabled)
    fun reorderDock(fromIndex: Int, toIndex: Int) = workspaceMutator.reorderDock(fromIndex, toIndex)
    fun updateDockConfig(newDockConfig: DockConfig) = workspaceMutator.updateDockConfig(newDockConfig)

    fun updateDockConfig(profile: LayoutProfile, newDockConfig: DockConfig) =
        workspaceMutator.updateDockConfig(profile, newDockConfig)

    // ---------------------------------------------------- Apariencia y Clima

    fun updateAppearance(newAppearance: AppearanceConfig) {
        val normalized = newAppearance.normalized()
        val (shapeChanged, themeOrPaletteChanged) = stateManager.mutateState { current ->
            val sChanged = current.appearance.iconShape != normalized.iconShape
            val tChanged = current.appearance.useThemedIcons != normalized.useThemedIcons ||
                current.appearance.accentPalette != normalized.accentPalette ||
                current.appearance.themeMode != normalized.themeMode
            StateMutation(current.copy(appearance = normalized), sChanged to tChanged)
        }
        if (shapeChanged) {
            iconCache.clear()
        } else if (themeOrPaletteChanged) {
            iconCache.invalidateThemeAndLegacyIcons()
        }
    }

    fun updateGestures(newGestures: GesturesConfig) {
        stateManager.updateState { current ->
            if (current.gestures == newGestures) current else current.copy(gestures = newGestures)
        }
    }

    fun setTrackAppUsageStats(enabled: Boolean) {
        stateManager.updateState { current ->
            if (current.trackAppUsageStats == enabled) current else current.copy(trackAppUsageStats = enabled)
        }
    }

    fun clearSearchHistoryAndStats() {
        stateManager.updateState { current ->
            current.copy(
                recentAppKeys = emptyList(),
                appLaunchCounts = emptyMap()
            )
        }
        showToast("Historial y estadísticas limpiados")
    }

    fun updateWeatherConfig(newWeather: WeatherWidgetConfig) {
        val (cityChanged, unitChanged) = stateManager.mutateState { current ->
            val cChanged = current.weatherConfig.city.trim() != newWeather.city.trim()
            val uChanged = current.weatherConfig.useFahrenheit != newWeather.useFahrenheit
            StateMutation(current.copy(weatherConfig = newWeather), cChanged to uChanged)
        }
        weatherCoordinator.onConfigChanged(cityChanged = cityChanged, unitChanged = unitChanged)
    }

    fun ensureWeatherRunning() = weatherCoordinator.ensureRunning()

    fun requestManualWeatherRefresh() {
        if (!weatherCoordinator.requestManualRefresh()) {
            showToast("Esperá unos segundos antes de volver a consultar")
        }
    }

    fun exportLayoutTo(uri: Uri) {
        containerScope.launch {
            val json = LayoutTransfer.export(state.value)
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    appContext.contentResolver.openOutputStream(uri, "wt")?.use { it.write(json.toByteArray()) } != null
                }.getOrDefault(false)
            }
            showToast(if (ok) "Layout exportado ✓" else "No se pudo exportar el layout")
        }
    }

    fun importLayoutFrom(uri: Uri) {
        containerScope.launch {
            val raw = withContext(Dispatchers.IO) {
                runCatching {
                    appContext.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() }
                }.getOrNull()
            }
            if (raw == null) {
                showToast("Ese archivo no es un layout válido")
                return@launch
            }
            stateManager.runWhenLoaded {
                val outcome = stateManager.mutateState { current ->
                    val merged = LayoutTransfer.import(raw, current)
                        ?: return@mutateState StateMutation(current, null as List<Int>?)
                    val orphanWidgetIds = current.pages.flatMap { it.items }
                        .filterIsInstance<GridItem.NativeWidgetItem>()
                        .map { it.appWidgetId }
                    StateMutation(workspaceMutator.applyAutoSort(merged), orphanWidgetIds)
                }
                if (outcome == null) {
                    showToast("Ese archivo no es un layout válido")
                } else {
                    outcome.forEach { widgetController.deleteWidgetId(it) }
                    showToast("Layout importado ✓ (los widgets nativos hay que volver a agregarlos)")
                }
            }
        }
    }

    fun close() {
        weatherCoordinator.stop()
        wallpaperController.close()
        networkPolicy.stopObserving()
        stateManager.flushPendingSaveAsync(CoroutineScope(SupervisorJob() + Dispatchers.IO))
        trimMemoryDispatcher.unregister(iconCacheTrimListener)
        trimMemoryDispatcher.unregister(widgetCacheTrimListener)
        iconCache.close()
        shortcutsCache.invalidate()
        appRepository.unregisterLauncherAppsCallback(appContext, launcherAppsCallback)
        launcherAppsCallback = null
        widgetController.releaseCachedViews()
        containerScope.cancel()
    }
}
