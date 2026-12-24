/**
 * Qué hace: ViewModel por Activity que expone el estado compartido y acciones del launcher delegando en AppContainer.
 * Cómo se usa: Instanciar vía viewModels { appContainer.launcherViewModelFactory() } en MainActivity y SettingsActivity.
 */
package ar.carpincho.launcher.ui.home

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ar.carpincho.launcher.AppContainer
import ar.carpincho.launcher.WallpaperController
import ar.carpincho.launcher.WorkspaceMutator
import ar.carpincho.launcher.data.apps.IconLoader
import ar.carpincho.launcher.data.wallhaven.WallpaperStorage
import ar.carpincho.launcher.domain.grid.GridEngine
import ar.carpincho.launcher.domain.model.AppSortMode
import ar.carpincho.launcher.domain.model.AppearanceConfig
import ar.carpincho.launcher.domain.model.AppShortcutItem
import ar.carpincho.launcher.domain.model.CellBounds
import ar.carpincho.launcher.domain.model.DockConfig
import ar.carpincho.launcher.domain.model.GesturesConfig
import ar.carpincho.launcher.domain.model.GridConfig
import ar.carpincho.launcher.domain.model.HomePageModel
import ar.carpincho.launcher.domain.model.IconShape
import ar.carpincho.launcher.domain.model.InstalledApp
import ar.carpincho.launcher.domain.model.LauncherPersistedState
import ar.carpincho.launcher.domain.model.LayoutProfile
import ar.carpincho.launcher.domain.model.PageDeletionPolicy
import ar.carpincho.launcher.domain.model.SavedWallpaperItem
import ar.carpincho.launcher.domain.model.WallhavenFilter
import ar.carpincho.launcher.domain.model.WallhavenPageMeta
import ar.carpincho.launcher.domain.model.WallpaperConfig
import ar.carpincho.launcher.domain.model.WallpaperItem
import ar.carpincho.launcher.domain.model.WeatherState
import ar.carpincho.launcher.domain.model.WeatherWidgetConfig
import ar.carpincho.launcher.state.PendingWallpaperSave
import ar.carpincho.launcher.state.WallpaperPalette
import ar.carpincho.launcher.widgets.WidgetAppGroup
import ar.carpincho.launcher.widgets.WidgetHostBridge
import ar.carpincho.launcher.widgets.WidgetManagerController
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn

class LauncherViewModel(
    private val container: AppContainer
) : ViewModel() {

    val iconLoader: IconLoader = container.iconLoader
    val widgetController: WidgetManagerController = container.widgetController
    val widgetHost: WidgetHostBridge = container.widgetHost
    val workspace: WorkspaceMutator = container.workspace
    val wallpaper: WallpaperController = container.wallpaper

    val state: StateFlow<LauncherPersistedState> = container.state

    /**
     * Snapshot inicial no reactivo para alimentar initialValue de collectors acotados sin leer StateFlow.value en composición.
     */
    fun currentStateSnapshot(): LauncherPersistedState = state.value
    val appearance: StateFlow<AppearanceConfig> = container.appearance
    val useSystemWallpaper: StateFlow<Boolean> = container.useSystemWallpaper
    private val _activeProfile = MutableStateFlow(container.activeProfile.value)
    val activeProfile: StateFlow<LayoutProfile> = _activeProfile.asStateFlow()
    val displayPages: StateFlow<List<HomePageModel>> = combine(
        container.state,
        _activeProfile
    ) { state, profile ->
        val cfg = state.gridConfigFor(profile)
        GridEngine.adaptPagesForGrid(state.pagesFor(profile), cfg.columns, cfg.rows)
    }
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = run {
                val state = container.state.value
                val profile = _activeProfile.value
                val cfg = state.gridConfigFor(profile)
                GridEngine.adaptPagesForGrid(state.pagesFor(profile), cfg.columns, cfg.rows)
            }
        )
    val isLoaded: StateFlow<Boolean> = container.isLoaded
    val isForeground: StateFlow<Boolean> = container.isForeground
    private var foregroundHeld = false
    val wallpapers: StateFlow<List<WallpaperItem>> = container.wallpapers
    val installedApps: StateFlow<List<InstalledApp>> = container.installedApps
    val appsByKey: StateFlow<ImmutableMap<String, InstalledApp>> = container.appsByKey
    val appsCatalogVersion: StateFlow<Long> = container.appsCatalogVersion
    val weather: StateFlow<WeatherState> = container.weather
    val wallhavenPageMeta: StateFlow<WallhavenPageMeta> = container.wallhavenPageMeta
    val wallhavenLoading: StateFlow<Boolean> = container.wallhavenLoading
    val wallhavenStatus: StateFlow<String?> = container.wallhavenStatus
    val savedWallpapers: StateFlow<List<SavedWallpaperItem>> = container.savedWallpapers
    val wallpaperStorageStats: StateFlow<WallpaperStorage.WallpaperStorageStats> = container.wallpaperStorageStats
    val toastEvents: Flow<String> = container.toastEvents
    val wallpaperPalette: StateFlow<WallpaperPalette?> = container.wallpaperPalette
    val pendingWallpaperSaveWarning: StateFlow<PendingWallpaperSave?> = container.pendingWallpaperSaveWarning

    fun updateWindowSizePx(widthPx: Int, heightPx: Int) = container.updateWindowSizePx(widthPx, heightPx)

    fun updateWindowMetrics(widthDp: Int, heightDp: Int) {
        val resolved = LayoutProfile.resolve(widthDp, heightDp)
        _activeProfile.value = resolved
        container.updateWindowMetrics(widthDp, heightDp)
    }

    fun showToast(message: String) = container.showToast(message)

    fun updateWallpaperPalette(palette: WallpaperPalette) = container.updateWallpaperPalette(palette)

    fun setForeground(foreground: Boolean) {
        if (foreground) {
            if (!foregroundHeld) {
                foregroundHeld = true
                container.acquireForeground()
            }
        } else if (foregroundHeld) {
            foregroundHeld = false
            container.releaseForeground()
        }
    }

    fun flushPendingSave() = container.flushPendingSave()

    fun refreshInstalledApps(changedPackages: List<String> = emptyList(), debounceMs: Long = 0L) =
        container.refreshInstalledApps(changedPackages, debounceMs)

    fun onIconEnvironmentChanged(clearAll: Boolean) =
        container.onIconEnvironmentChanged(clearAll)

    fun prewarmIconsWithSizes(
        items: List<Pair<String, Int>>,
        shape: IconShape,
        useThemedIcons: Boolean,
        themedBgColor: Int,
        themedFgColor: Int,
        legacyBgColor: Int
    ) = container.prewarmIconsWithSizes(
        items = items,
        shape = shape,
        useThemedIcons = useThemedIcons,
        themedBgColor = themedBgColor,
        themedFgColor = themedFgColor,
        legacyBgColor = legacyBgColor
    )

    fun launchApp(app: InstalledApp) = container.launchApp(app)

    suspend fun loadAppShortcuts(packageName: String): List<AppShortcutItem> =
        container.loadAppShortcuts(packageName)

    fun launchAppShortcut(shortcut: AppShortcutItem) = container.launchAppShortcut(shortcut)

    suspend fun searchApps(query: String): List<InstalledApp> = container.searchApps(query)

    suspend fun loadGroupedWidgetProviders(
        gridCols: Int,
        gridRows: Int,
        cellWidthDp: Float,
        cellHeightDp: Float
    ): List<WidgetAppGroup> = container.loadGroupedWidgetProviders(gridCols, gridRows, cellWidthDp, cellHeightDp)

    suspend fun loadWidgetPreviewBitmap(providerComponent: String) =
        container.loadWidgetPreviewBitmap(providerComponent)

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
    ): Boolean = container.placeNativeWidget(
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

    fun updateAppearance(newAppearance: AppearanceConfig) = container.updateAppearance(newAppearance)

    fun updateGestures(newGestures: GesturesConfig) = container.updateGestures(newGestures)

    fun setTrackAppUsageStats(enabled: Boolean) = container.setTrackAppUsageStats(enabled)

    fun clearSearchHistoryAndStats() = container.clearSearchHistoryAndStats()

    fun updateWeatherConfig(newWeather: WeatherWidgetConfig) = container.updateWeatherConfig(newWeather)

    fun ensureWeatherRunning() = container.ensureWeatherRunning()

    fun requestManualWeatherRefresh() = container.requestManualWeatherRefresh()

    fun exportLayoutTo(uri: Uri) = container.exportLayoutTo(uri)

    fun importLayoutFrom(uri: Uri) = container.importLayoutFrom(uri)

    override fun onCleared() {
        if (foregroundHeld) {
            foregroundHeld = false
            container.releaseForeground()
        }
        // Solo volcamos cambios pendientes de esta Activity; el AppContainer vive a nivel aplicación
        container.flushPendingSave()
        super.onCleared()
    }
}
