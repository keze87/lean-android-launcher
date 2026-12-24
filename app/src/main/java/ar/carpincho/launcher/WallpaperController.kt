/**
 * Qué hace: Controlador de fondos de pantalla (Wallhaven, galería local, almacenamiento, precarga low-RAM y rotación).
 * Cómo se usa: Instanciar y delegar desde AppContainer; llamar close() al liberar el contenedor.
 */
package ar.carpincho.launcher

import ar.carpincho.launcher.R

import android.content.Context
import android.net.Uri
import ar.carpincho.launcher.data.wallhaven.AndroidNetworkPolicy
import ar.carpincho.launcher.data.wallhaven.WallhavenApi
import ar.carpincho.launcher.data.DeviceProfile
import ar.carpincho.launcher.data.wallhaven.WallhavenCache
import ar.carpincho.launcher.data.wallhaven.WallhavenSyncCoordinator
import ar.carpincho.launcher.data.wallhaven.WallpaperStorage
import ar.carpincho.launcher.domain.model.SavedWallpaperItem
import ar.carpincho.launcher.domain.model.WallhavenFilter
import ar.carpincho.launcher.domain.model.WallhavenPageMeta
import ar.carpincho.launcher.domain.model.WallpaperConfig
import ar.carpincho.launcher.domain.model.WallpaperItem
import ar.carpincho.launcher.domain.model.WallpaperRotationSource
import ar.carpincho.launcher.domain.model.WallpaperSaveResult
import ar.carpincho.launcher.state.LauncherStateManager
import ar.carpincho.launcher.state.PendingWallpaperSave
import ar.carpincho.launcher.state.StateMutation
import ar.carpincho.launcher.data.wallhaven.buildWallpaperDecodeRequest
import ar.carpincho.launcher.data.wallhaven.wallpaperDecodeSize
import coil3.SingletonImageLoader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class WallpaperController(
    private val appContext: Context,
    private val containerScope: CoroutineScope,
    private val stateManager: LauncherStateManager,
    private val networkPolicy: AndroidNetworkPolicy,
    private val showToast: (String) -> Unit
) {
    private val isLowRam: Boolean = DeviceProfile.isLowRamDevice(appContext)

    private val wallhavenCoordinator = WallhavenSyncCoordinator(
        scope = containerScope,
        readCache = { WallhavenCache.read(appContext) },
        writeCache = { queryKey, rawJson, nextPage, seed ->
            WallhavenCache.write(
                context = appContext,
                queryKey = queryKey,
                rawJson = rawJson,
                nextPage = nextPage,
                seed = seed
            )
        },
        fetchRaw = { filter -> WallhavenApi.fetchRaw(filter) },
        onWallpapersLoaded = { items, fromCache, autoApplyFirstIfEmpty ->
            stateManager.setWallpapers(items, fromCache = fromCache)
            if (autoApplyFirstIfEmpty && items.isNotEmpty() &&
                stateManager.state.value.wallpaperConfig.currentWallpaperUrl.isBlank() &&
                stateManager.state.value.wallpaperConfig.defaultWallpaperUri.isBlank()
            ) {
                applyWallpaperUrl(items.first().url)
            }
        }
    )

    val wallpapers: StateFlow<List<WallpaperItem>> = stateManager.wallpapers
    val wallhavenPageMeta: StateFlow<WallhavenPageMeta> = wallhavenCoordinator.pageMeta
    val wallhavenLoading: StateFlow<Boolean> = wallhavenCoordinator.loading
    val wallhavenStatus: StateFlow<String?> = wallhavenCoordinator.status

    private val _savedWallpapers = MutableStateFlow<List<SavedWallpaperItem>>(emptyList())
    val savedWallpapers: StateFlow<List<SavedWallpaperItem>> = _savedWallpapers.asStateFlow()

    private val _wallpaperStorageStats = MutableStateFlow(WallpaperStorage.WallpaperStorageStats())
    val wallpaperStorageStats: StateFlow<WallpaperStorage.WallpaperStorageStats> = _wallpaperStorageStats.asStateFlow()

    private val _pendingWallpaperSaveWarning = MutableStateFlow<PendingWallpaperSave?>(null)
    val pendingWallpaperSaveWarning: StateFlow<PendingWallpaperSave?> = _pendingWallpaperSaveWarning.asStateFlow()

    private var savedWallpapersJob: Job? = null
    private var openHubWallpaperUri: String? = null

    fun localRotationUris(): List<String> =
        _savedWallpapers.value.map { it.uriString }

    fun updateWallpaperConfig(newConfig: WallpaperConfig, resync: Boolean = false) {
        val prev = stateManager.mutateState { current ->
            StateMutation(current.copy(wallpaperConfig = newConfig), current.wallpaperConfig)
        }
        stateManager.onWallpaperConfigChanged(prev, newConfig)
        if (resync) {
            syncWallhaven(forceNetwork = true, respectAutoNetworkPolicy = false)
        }
    }

    fun applyWallhavenFilter(filter: WallhavenFilter) {
        val normalized = filter.normalized()
        val prev = stateManager.mutateState { current ->
            val next = current.wallpaperConfig.copy(filter = normalized)
            StateMutation(current.copy(wallpaperConfig = next), current.wallpaperConfig to next)
        }
        stateManager.onWallpaperConfigChanged(prev.first, prev.second)
        syncWallhaven(forceNetwork = true, respectAutoNetworkPolicy = false)
    }

    fun ensureWallhavenExploreLoaded() {
        if (wallpapers.value.isEmpty() && !wallhavenLoading.value) {
            syncWallhaven(forceNetwork = false, respectAutoNetworkPolicy = false)
        }
    }

    fun updateOpenHubWallpaperUri(uri: String?) {
        openHubWallpaperUri = uri?.trim()?.takeIf { it.isNotBlank() }
    }

    fun onWallpaperLoadFailed(url: String) {
        if (url.trim().startsWith("https://", ignoreCase = true)) {
            wallhavenCoordinator.setStatus("No se pudo descargar el fondo; se conserva el anterior")
        }
    }

    fun preloadWallpaperInBackground(url: String, windowWidthPx: Int = 0, windowHeightPx: Int = 0) {
        val clean = url.trim()
        if (clean.isEmpty()) return
        val cfg = stateManager.state.value.wallpaperConfig
        if (clean.startsWith("https://", ignoreCase = true) &&
            !networkPolicy.currentStatus().isEligibleForAutoOnline(cfg.autoRotateUnmeteredOnly)
        ) {
            return
        }
        val dm = appContext.resources.displayMetrics
        val size = wallpaperDecodeSize(
            screenW = if (windowWidthPx > 0) windowWidthPx else dm.widthPixels,
            screenH = if (windowHeightPx > 0) windowHeightPx else dm.heightPixels,
            pageCount = stateManager.state.value.pages.size,
            tilt = cfg.enableTiltParallax,
            isLowRam = isLowRam
        )
        val req = buildWallpaperDecodeRequest(appContext, clean, size)
        SingletonImageLoader.get(appContext).enqueue(req)
    }

    private fun protectedWallpaperUris(extraUri: String = ""): Set<String> {
        val cfg = stateManager.state.value.wallpaperConfig
        return buildSet {
            cfg.currentWallpaperUrl.takeIf { it.isNotBlank() }?.let(::add)
            cfg.defaultWallpaperUri.takeIf { it.isNotBlank() }?.let(::add)
            addAll(cfg.favoriteWallpaperUris)
            openHubWallpaperUri?.let(::add)
            extraUri.takeIf { it.isNotBlank() }?.let(::add)
        }
    }

    fun applyWallpaperUrl(url: String) {
        stateManager.applyWallpaperUrl(url)
        if (url.trim().startsWith("file:", ignoreCase = true)) {
            containerScope.launch(Dispatchers.IO) {
                WallpaperStorage.markUsedIfLocal(url)
            }
        }
    }

    fun rotateWallpaperNow() {
        if (!stateManager.rotateWallpaperNow()) {
            val msgRes = when (stateManager.state.value.wallpaperConfig.rotationSource) {
                WallpaperRotationSource.FAVORITES -> R.string.toast_wallpaper_no_favorites
                WallpaperRotationSource.SAVED -> R.string.toast_wallpaper_no_saved
                WallpaperRotationSource.WALLHAVEN -> R.string.toast_wallpaper_no_wallhaven
            }
            showToast(appContext.getString(msgRes))
        }
    }

    fun confirmPendingWallpaperSave() {
        val pending = _pendingWallpaperSaveWarning.value ?: return
        _pendingWallpaperSaveWarning.value = null
        when (pending) {
            is PendingWallpaperSave.FromUrl -> saveAndSetDefaultWallpaper(pending.url, forceSave = true)
            is PendingWallpaperSave.FromLocalUri -> importLocalWallpaper(pending.uri, forceSave = true)
        }
    }

    fun dismissPendingWallpaperSave() {
        _pendingWallpaperSaveWarning.value = null
    }

    private suspend fun shouldWarnSavedSpaceLimit(buildPending: (Long) -> PendingWallpaperSave): Boolean {
        val savedBytes = withContext(Dispatchers.IO) {
            WallpaperStorage.totalSavedBytes(appContext)
        }
        if (WallpaperStorage.shouldWarnBeforeSavingMoreWallpapers(savedBytes)) {
            _pendingWallpaperSaveWarning.value = buildPending(savedBytes)
            return true
        }
        return false
    }

    private suspend fun applyAndPruneSavedWallpaper(
        file: File,
        sourceUrl: String = "",
        toastMessage: String
    ) {
        val fileUri = Uri.fromFile(file).toString()
        stateManager.runWhenLoaded {
            stateManager.applySavedWallpaper(
                fileUri = fileUri,
                setAsDefault = true,
                sourceUrl = sourceUrl
            )
        }
        withContext(Dispatchers.IO) {
            WallpaperStorage.markUsed(file)
            WallpaperStorage.pruneOldWallpapers(
                context = appContext,
                keepUris = protectedWallpaperUris(fileUri)
            )
        }
        refreshSavedWallpapers()
        showToast(toastMessage)
    }

    fun saveAndSetDefaultWallpaper(url: String, forceSave: Boolean = false) {
        containerScope.launch {
            if (!forceSave) {
                val alreadySaved = withContext(Dispatchers.IO) {
                    WallpaperStorage.hasSavedWallpaperForUrl(appContext, url)
                }
                if (!alreadySaved && shouldWarnSavedSpaceLimit { PendingWallpaperSave.FromUrl(url, it) }) {
                    return@launch
                }
            }
            when (val saved = WallpaperStorage.saveFromUrl(appContext, url)) {
                is WallpaperSaveResult.Success -> applyAndPruneSavedWallpaper(
                    file = saved.file,
                    sourceUrl = url,
                    toastMessage = appContext.getString(R.string.toast_wallpaper_saved_applied)
                )
                is WallpaperSaveResult.Error -> showToast(saved.message)
            }
        }
    }

    fun refreshSavedWallpapers() {
        savedWallpapersJob?.cancel()
        savedWallpapersJob = containerScope.launch {
            val saved = WallpaperStorage.listSavedDetailed(appContext)
            _savedWallpapers.value = saved
            _wallpaperStorageStats.value = withContext(Dispatchers.IO) {
                WallpaperStorage.storageStatsFromSaved(saved, appContext.cacheDir)
            }
        }
    }

    fun clearWallpaperCaches() {
        containerScope.launch {
            WallpaperStorage.clearWallpaperCaches(appContext)
            _wallpaperStorageStats.value = WallpaperStorage.storageStats(appContext)
            showToast(appContext.getString(R.string.toast_wallpaper_cache_cleared))
        }
    }

    fun applySavedWallpaper(item: SavedWallpaperItem, setAsDefault: Boolean) {
        val uri = item.uriString
        stateManager.applySavedWallpaper(fileUri = uri, setAsDefault = setAsDefault)
        containerScope.launch {
            withContext(Dispatchers.IO) {
                WallpaperStorage.markUsed(item.file)
            }
            refreshSavedWallpapers()
        }
        showToast(
            appContext.getString(
                if (setAsDefault) R.string.toast_wallpaper_local_default else R.string.toast_wallpaper_local_applied
            )
        )
    }

    fun toggleFavoriteWallpaper(item: SavedWallpaperItem) {
        val added = stateManager.toggleFavoriteWallpaper(item.uriString)
        showToast(
            appContext.getString(
                if (added) R.string.toast_wallpaper_fav_added else R.string.toast_wallpaper_fav_removed
            )
        )
    }

    fun deleteSavedWallpaper(item: SavedWallpaperItem) {
        containerScope.launch {
            val deleted = withContext(Dispatchers.IO) {
                WallpaperStorage.delete(appContext, item.file)
            }
            if (!deleted) {
                showToast(appContext.getString(R.string.toast_wallpaper_delete_error))
                return@launch
            }
            val uri = item.uriString
            stateManager.updateState { current ->
                val cfg = current.wallpaperConfig
                val clearCurrent = cfg.currentWallpaperUrl == uri
                val clearDefault = cfg.defaultWallpaperUri == uri
                val clearFav = uri in cfg.favoriteWallpaperUris
                if (!clearCurrent && !clearDefault && !clearFav) {
                    current
                } else {
                    current.copy(
                        wallpaperConfig = cfg.copy(
                            currentWallpaperUrl = if (clearCurrent) "" else cfg.currentWallpaperUrl,
                            defaultWallpaperUri = if (clearDefault) "" else cfg.defaultWallpaperUri,
                            sourceWallpaperUrl = if (clearCurrent) "" else cfg.sourceWallpaperUrl,
                            favoriteWallpaperUris = cfg.favoriteWallpaperUris - uri
                        )
                    )
                }
            }
            refreshSavedWallpapers()
            showToast(appContext.getString(R.string.toast_wallpaper_deleted))
        }
    }

    fun importLocalWallpaper(uri: Uri, forceSave: Boolean = false) {
        containerScope.launch {
            if (!forceSave && shouldWarnSavedSpaceLimit { PendingWallpaperSave.FromLocalUri(uri, it) }) {
                return@launch
            }
            when (val res = WallpaperStorage.importFromUri(appContext, uri)) {
                is WallpaperSaveResult.Success -> applyAndPruneSavedWallpaper(
                    file = res.file,
                    toastMessage = if (res.alreadyExisted) {
                        "Esa imagen ya estaba guardada, aplicada como fondo ✓"
                    } else {
                        "Imagen importada como fondo ✓"
                    }
                )
                is WallpaperSaveResult.Error -> showToast(res.message)
            }
        }
    }

    fun syncWallhaven(
        forceNetwork: Boolean = false,
        respectAutoNetworkPolicy: Boolean = false
    ) {
        val currentCfg = stateManager.state.value.wallpaperConfig
        val allowNetworkFetch = !respectAutoNetworkPolicy ||
            networkPolicy.currentStatus().isEligibleForAutoOnline(currentCfg.autoRotateUnmeteredOnly)
        wallhavenCoordinator.sync(
            filter = currentCfg.filter,
            forceNetwork = forceNetwork,
            allowNetworkFetch = allowNetworkFetch
        )
    }

    fun close() {
        savedWallpapersJob?.cancel()
        wallhavenCoordinator.cancel()
    }
}
