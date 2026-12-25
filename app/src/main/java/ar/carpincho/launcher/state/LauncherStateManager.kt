/**
 * Qué hace: Coordina el estado persistido con mutaciones puras serializadas, adaptación no destructiva de páginas por perfil y ciclos de foreground (clima/fondos).
 * Cómo se usa: Instanciado por LauncherViewModel con viewModelScope y testeable directamente en JVM con kotlinx-coroutines-test.
 */
package ar.carpincho.launcher.state

import ar.carpincho.launcher.data.persistence.StateStore
import ar.carpincho.launcher.data.wallhaven.MutableNetworkPolicy
import ar.carpincho.launcher.data.wallhaven.NetworkPolicy
import ar.carpincho.launcher.domain.grid.GridEngine
import ar.carpincho.launcher.domain.model.AppSortMode
import ar.carpincho.launcher.domain.model.GridItem
import ar.carpincho.launcher.domain.model.HomePageModel
import ar.carpincho.launcher.domain.model.InstalledApp
import ar.carpincho.launcher.domain.model.LauncherPersistedState
import ar.carpincho.launcher.domain.model.LayoutProfile
import ar.carpincho.launcher.domain.model.WallpaperConfig
import ar.carpincho.launcher.domain.model.WallpaperItem
import ar.carpincho.launcher.domain.model.WallpaperRotationSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

data class StateMutation<R>(
    val nextState: LauncherPersistedState,
    val result: R
)

enum class AddAppOutcome {
    ADDED,
    ALREADY_PLACED,
    PAGE_FULL
}

class LauncherStateManager(
    private val store: StateStore,
    private val scope: CoroutineScope,
    private val onStartWeatherLoop: () -> Unit,
    private val onStopWeatherLoop: () -> Unit = {},
    private val nowMs: () -> Long = { System.currentTimeMillis() },
    initialProfile: LayoutProfile = LayoutProfile.COMPACT_PORTRAIT,
    private val networkPolicy: NetworkPolicy = MutableNetworkPolicy(),
    private val localRotationUrisProvider: () -> List<String> = { emptyList() },
    private val isScreenInteractive: () -> Boolean = { true },
    private val onPreloadWallpaper: (String) -> Unit = {},
    private val onRetrySyncWallhaven: suspend () -> Unit = {},
    private val onSaveFailed: () -> Unit = {}
) {
    private val stateLock = Any()

    private val _state = MutableStateFlow(LauncherPersistedState())
    val state: StateFlow<LauncherPersistedState> = _state.asStateFlow()

    private val _displayPages = MutableStateFlow(LauncherPersistedState().pages)
    val displayPages: StateFlow<List<HomePageModel>> = _displayPages.asStateFlow()
    private var lastDisplayPagesKey: DisplayPagesKey? = null

    private val _isLoaded = MutableStateFlow(false)
    val isLoaded: StateFlow<Boolean> = _isLoaded.asStateFlow()

    private val _activeProfile = MutableStateFlow(initialProfile)
    val activeProfile: StateFlow<LayoutProfile> = _activeProfile.asStateFlow()

    // Arranca en false para que MainActivity.onStart() dispare clima y rotación en frío
    private val _isForeground = MutableStateFlow(false)
    val isForeground: StateFlow<Boolean> = _isForeground.asStateFlow()
    private var foregroundClients = 0

    private val _wallpapers = MutableStateFlow<List<WallpaperItem>>(emptyList())
    val wallpapers: StateFlow<List<WallpaperItem>> = _wallpapers.asStateFlow()

    private var saveJob: Job? = null
    private var rotateJob: Job? = null
    private var refreshAppsJob: Job? = null
    @Volatile
    private var lastRotateAtMs: Long = nowMs()
    @Volatile
    private var pendingAutoRotate: Boolean = false
    private var stateVersion: Long = 0L
    private var persistedVersion: Long = 0L
    private val pendingLoadedActions = mutableListOf<() -> Unit>()

    fun markLoaded(loaded: LauncherPersistedState) {
        val safeLoaded = if (loaded.pages.isEmpty()) {
            loaded.copy(pages = listOf(HomePageModel(id = "page-1")))
        } else {
            loaded
        }
        val (shouldStartLoops, deferredActions) = synchronized(stateLock) {
            _state.value = safeLoaded
            _isLoaded.value = true
            stateVersion = 0L
            persistedVersion = 0L
            recomputeDisplayPagesLocked(safeLoaded)
            val actions = pendingLoadedActions.toList()
            pendingLoadedActions.clear()
            _isForeground.value to actions
        }
        deferredActions.forEach { it.invoke() }
        if (shouldStartLoops) {
            onStartWeatherLoop()
            ensureWallpaperRotateLoop()
        }
    }

    /**
     * Ejecuta una mutación de forma inmediata si el estado ya terminó de cargar, o la encola
     * para aplicarla sobre el estado cargado sin que markLoaded la pise tras recreación de proceso.
     */
    fun runWhenLoaded(action: () -> Unit) {
        val runNow = synchronized(stateLock) {
            if (_isLoaded.value) {
                true
            } else {
                pendingLoadedActions += action
                false
            }
        }
        if (runNow) {
            action()
        }
    }

    fun updateWindowMetrics(widthDp: Int, heightDp: Int) {
        val resolved = LayoutProfile.resolve(widthDp, heightDp)
        synchronized(stateLock) {
            if (_activeProfile.value != resolved) {
                _activeProfile.value = resolved
                if (_isLoaded.value) {
                    recomputeDisplayPagesLocked(_state.value)
                }
            }
        }
    }

    fun <R> mutateState(
        immediate: Boolean = true,
        transform: (LauncherPersistedState) -> StateMutation<R>
    ): R = synchronized(stateLock) {
        val before = _state.value
        val mutation = transform(before)
        val updated = mutation.nextState
        if (updated != before) {
            _state.value = updated
            stateVersion++
            recomputeDisplayPagesLocked(updated)
            scheduleSaveLocked(immediate)
        }
        mutation.result
    }

    fun updateState(
        immediate: Boolean = true,
        transform: (LauncherPersistedState) -> LauncherPersistedState
    ): LauncherPersistedState = mutateState(immediate = immediate) { current ->
        val next = transform(current)
        StateMutation(nextState = next, result = next)
    }

    /**
     * Aplica una mutación sobre el diseño guardado correspondiente al perfil activo (compacto o expandido)
     * sin persistir jamás el reflow temporal de vistas derivadas como COMPACT_LANDSCAPE.
     */
    fun <R> mutatePagesAtomically(
        targetDisplayPageId: String,
        itemId: String? = null,
        immediate: Boolean = true,
        transform: (LauncherPersistedState, resolvedPageId: String) -> StateMutation<R>
    ): R {
        return mutateState(immediate = immediate) { current ->
            val profile = _activeProfile.value
            val isExpanded = profile.isExpandedLayout
            val baseState = if (targetDisplayPageId != "dock" && isExpanded) {
                val cfg = current.gridConfigFor(profile)
                val baseExpanded = current.expandedPages
                    ?: GridEngine.adaptPagesForGrid(current.pages, cfg.columns, cfg.rows)
                current.copy(pages = baseExpanded)
            } else {
                current
            }
            val resolvedId = when {
                targetDisplayPageId == "dock" -> "dock"
                itemId != null -> baseState.pages.firstOrNull { p -> p.items.any { it.id == itemId } }?.id
                    ?: baseState.pages.firstOrNull { it.id == targetDisplayPageId }?.id
                    ?: baseState.pages.firstOrNull()?.id
                    ?: targetDisplayPageId
                baseState.pages.any { it.id == targetDisplayPageId } -> targetDisplayPageId
                else -> baseState.pages.firstOrNull()?.id ?: targetDisplayPageId
            }
            val mutation = transform(baseState, resolvedId)
            val nextState = if (targetDisplayPageId != "dock" && isExpanded) {
                if (mutation.nextState == baseState) {
                    current
                } else {
                    mutation.nextState.copy(
                        pages = current.pages,
                        expandedPages = mutation.nextState.pages
                    )
                }
            } else {
                mutation.nextState
            }
            StateMutation(nextState = nextState, result = mutation.result)
        }
    }

    fun updatePagesAtomically(
        targetDisplayPageId: String,
        itemId: String? = null,
        immediate: Boolean = true,
        transform: (LauncherPersistedState, resolvedPageId: String) -> LauncherPersistedState
    ): LauncherPersistedState = mutatePagesAtomically(
        targetDisplayPageId = targetDisplayPageId,
        itemId = itemId,
        immediate = immediate
    ) { current, resolvedId ->
        val next = transform(current, resolvedId)
        StateMutation(nextState = next, result = next)
    }

    fun <R> mutatePagesByIndexAtomically(
        targetDisplayPageIndex: Int,
        immediate: Boolean = true,
        transform: (LauncherPersistedState, resolvedIndex: Int) -> StateMutation<R>
    ): R {
        return mutateState(immediate = immediate) { current ->
            val profile = _activeProfile.value
            val isExpanded = profile.isExpandedLayout
            val baseState = if (isExpanded) {
                val cfg = current.gridConfigFor(profile)
                val baseExpanded = current.expandedPages
                    ?: GridEngine.adaptPagesForGrid(current.pages, cfg.columns, cfg.rows)
                current.copy(pages = baseExpanded)
            } else {
                current
            }
            val safeIdx = targetDisplayPageIndex.coerceIn(0, (baseState.pages.size - 1).coerceAtLeast(0))
            val mutation = transform(baseState, safeIdx)
            val nextState = if (isExpanded) {
                if (mutation.nextState == baseState) {
                    current
                } else {
                    mutation.nextState.copy(
                        pages = current.pages,
                        expandedPages = mutation.nextState.pages
                    )
                }
            } else {
                mutation.nextState
            }
            StateMutation(nextState = nextState, result = mutation.result)
        }
    }

    fun updatePagesByIndexAtomically(
        targetDisplayPageIndex: Int,
        immediate: Boolean = true,
        transform: (LauncherPersistedState, resolvedIndex: Int) -> LauncherPersistedState
    ): LauncherPersistedState = mutatePagesByIndexAtomically(
        targetDisplayPageIndex = targetDisplayPageIndex,
        immediate = immediate
    ) { current, safeIdx ->
        val next = transform(current, safeIdx)
        StateMutation(nextState = next, result = next)
    }

    /**
     * Agrega una app a la página indicada solo si no está ya ubicada en páginas, carpetas ni dock.
     */
    fun addAppToPageIfAbsent(
        app: InstalledApp,
        pageIndex: Int,
        appsByKey: Map<String, InstalledApp> = emptyMap()
    ): AddAppOutcome {
        val candidateId = "app-${UUID.randomUUID().toString().take(8)}"
        return mutatePagesByIndexAtomically(pageIndex) { current, safeIdx ->
            if (app.packageName in current.hiddenPackages ||
                GridEngine.isAppPlaced(current.pages, current.dockItems, app.componentKey)
            ) {
                return@mutatePagesByIndexAtomically StateMutation(current, AddAppOutcome.ALREADY_PLACED)
            }
            val cfg = current.gridConfigFor(_activeProfile.value)
            val item = GridItem.AppItem(
                id = candidateId,
                componentKey = app.componentKey,
                packageName = app.packageName,
                col = 0,
                row = 0
            )
            val updated = GridEngine.placeItemOrFindFree(current.pages[safeIdx], item, cfg.columns, cfg.rows)
                ?: return@mutatePagesByIndexAtomically StateMutation(current, AddAppOutcome.PAGE_FULL)
            val nextPages = current.pages.toMutableList().apply { set(safeIdx, updated) }
            val finalPages = if (current.sortMode == AppSortMode.MANUAL) {
                nextPages
            } else {
                GridEngine.sortAllPages(
                    pages = nextPages,
                    appsByKey = appsByKey,
                    cols = cfg.columns,
                    rows = cfg.rows,
                    sortMode = current.sortMode,
                    launchCounts = current.appLaunchCounts
                )
            }
            StateMutation(current.copy(pages = finalPages), AddAppOutcome.ADDED)
        }
    }

    /**
     * Recarga las apps instaladas con debounce opcional y reconcilia atómicamente sobre el último estado
     * sin pisar mutaciones concurrentes ocurridas mientras se leía PackageManager.
     */
    fun requestRefreshApps(
        debounceMs: Long = 0L,
        loadApps: suspend () -> List<InstalledApp>,
        onAppsLoaded: (List<InstalledApp>) -> Unit = {},
        afterReconcile: suspend (LauncherPersistedState) -> Unit = {}
    ) {
        refreshAppsJob?.cancel()
        refreshAppsJob = scope.launch {
            if (debounceMs > 0L) {
                delay(debounceMs)
            }
            val apps = loadApps()
            onAppsLoaded(apps)
            if (!_isLoaded.value) {
                isLoaded.first { it }
            }
            val snapshotAfterReconcile = updateState { latest ->
                val canonicalCols = LayoutProfile.entries.maxOf { latest.gridConfigFor(it).columns }.coerceAtLeast(4)
                val canonicalRows = LayoutProfile.entries.maxOf { latest.gridConfigFor(it).rows }.coerceAtLeast(5)
                val autoDeleteEmpty = latest.gridConfigFor(_activeProfile.value).autoDeleteEmptyFolders
                val reconciled = GridEngine.reconcileInstalledApps(
                    pages = latest.pages,
                    dockItems = latest.dockItems,
                    installedApps = apps,
                    hiddenPackages = latest.hiddenPackages,
                    cols = canonicalCols,
                    rows = canonicalRows,
                    autoDeleteEmptyFolders = autoDeleteEmpty
                )
                val finalPages = if (latest.sortMode == AppSortMode.MANUAL) {
                    reconciled.pages
                } else {
                    GridEngine.sortAllPages(
                        pages = reconciled.pages,
                        appsByKey = apps.associateBy { it.componentKey },
                        cols = canonicalCols,
                        rows = canonicalRows,
                        sortMode = latest.sortMode,
                        launchCounts = latest.appLaunchCounts
                    )
                }
                val nextExpandedPages = latest.expandedPages?.let { expanded ->
                    val reconciledExpanded = GridEngine.reconcileInstalledApps(
                        pages = expanded,
                        dockItems = reconciled.dockItems,
                        installedApps = apps,
                        hiddenPackages = latest.hiddenPackages,
                        cols = canonicalCols,
                        rows = canonicalRows,
                        autoDeleteEmptyFolders = autoDeleteEmpty
                    )
                    if (latest.sortMode == AppSortMode.MANUAL) {
                        reconciledExpanded.pages
                    } else {
                        GridEngine.sortAllPages(
                            pages = reconciledExpanded.pages,
                            appsByKey = apps.associateBy { it.componentKey },
                            cols = canonicalCols,
                            rows = canonicalRows,
                            sortMode = latest.sortMode,
                            launchCounts = latest.appLaunchCounts
                        )
                    }
                }
                if (finalPages == latest.pages &&
                    nextExpandedPages == latest.expandedPages &&
                    reconciled.dockItems == latest.dockItems
                ) {
                    latest
                } else {
                    latest.copy(
                        pages = finalPages,
                        expandedPages = nextExpandedPages,
                        dockItems = reconciled.dockItems
                    )
                }
            }
            afterReconcile(snapshotAfterReconcile)
        }
    }

    fun hasPendingSave(): Boolean = synchronized(stateLock) {
        persistedVersion < stateVersion
    }

    fun flushPendingSave() {
        if (!scope.isActive) return
        synchronized(stateLock) {
            if (persistedVersion >= stateVersion) return
            scheduleSaveLocked(immediate = true)
        }
    }

    /**
     * Se ejecuta en onCleared() sin bloquear el hilo principal; persiste cambios pendientes en un scope de IO de aplicación.
     */
    fun flushPendingSaveAsync(persistScope: CoroutineScope): Job? {
        val pending: Pair<LauncherPersistedState, Long>? = synchronized(stateLock) {
            if (persistedVersion >= stateVersion) {
                null
            } else {
                saveJob?.cancel()
                saveJob = null
                _state.value to stateVersion
            }
        }
        if (pending == null) return null
        val (snapshot, version) = pending
        return persistScope.launch(Dispatchers.IO) {
            val ok = withTimeoutOrNull(FLUSH_ON_CLEAR_TIMEOUT_MS) { store.save(snapshot) } == true
            if (ok) {
                synchronized(stateLock) {
                    if (version > persistedVersion) {
                        persistedVersion = version
                    }
                }
            } else {
                onSaveFailed()
            }
        }
    }

    /**
     * Se ejecuta antes de cancelar viewModelScope en onCleared() para persistir cualquier cambio debounced pendiente.
     */
    fun flushPendingSaveOnClear(
        blockingSave: (LauncherPersistedState) -> Boolean = { snapshot ->
            runBlocking(Dispatchers.IO) {
                withTimeoutOrNull(FLUSH_ON_CLEAR_TIMEOUT_MS) { store.save(snapshot) } == true
            }
        }
    ) {
        val pending: Pair<LauncherPersistedState, Long>? = synchronized(stateLock) {
            if (persistedVersion >= stateVersion) {
                null
            } else {
                saveJob?.cancel()
                saveJob = null
                _state.value to stateVersion
            }
        }
        if (pending == null) return
        val (snapshot, version) = pending
        val ok = blockingSave(snapshot)
        if (ok) {
            synchronized(stateLock) {
                if (version > persistedVersion) {
                    persistedVersion = version
                }
            }
        } else {
            onSaveFailed()
        }
    }

    fun acquireForeground() {
        val (transitioned, loadedNow) = synchronized(stateLock) {
            foregroundClients++
            if (!_isForeground.value) {
                _isForeground.value = true
                true to _isLoaded.value
            } else {
                false to false
            }
        }
        if (transitioned) {
            applyForegroundTransition(foreground = true, loadedNow = loadedNow)
        }
    }

    fun releaseForeground() {
        val transitioned = synchronized(stateLock) {
            if (foregroundClients > 0) {
                foregroundClients--
            }
            if (foregroundClients == 0 && _isForeground.value) {
                _isForeground.value = false
                true
            } else {
                false
            }
        }
        if (transitioned) {
            applyForegroundTransition(foreground = false, loadedNow = false)
        }
    }

    fun setForeground(foreground: Boolean) {
        val (changed, loadedNow) = synchronized(stateLock) {
            foregroundClients = if (foreground) maxOf(foregroundClients, 1) else 0
            if (_isForeground.value == foreground) {
                false to false
            } else {
                _isForeground.value = foreground
                true to _isLoaded.value
            }
        }
        if (!changed) return
        applyForegroundTransition(foreground = foreground, loadedNow = loadedNow)
    }

    private fun applyForegroundTransition(foreground: Boolean, loadedNow: Boolean) {
        if (foreground) {
            networkPolicy.startObserving()
            if (loadedNow) {
                onStartWeatherLoop()
                ensureWallpaperRotateLoop()
            }
        } else {
            rotateJob?.cancel()
            rotateJob = null
            flushPendingAutoRotationIfDue()
            networkPolicy.stopObserving()
            onStopWeatherLoop()
        }
    }

    fun setWallpapers(items: List<WallpaperItem>, fromCache: Boolean) {
        _wallpapers.value = items
        if (fromCache || items.size > 1) {
            ensureWallpaperRotateLoop()
        }
        val next = items.getOrNull(1)?.url
        val cfg = _state.value.wallpaperConfig
        if (!next.isNullOrBlank() && networkPolicy.currentStatus().isEligibleForAutoOnline(cfg.autoRotateUnmeteredOnly)) {
            onPreloadWallpaper(next)
        }
    }

    fun onWallpaperConfigChanged(previous: WallpaperConfig, next: WallpaperConfig) {
        if (previous.autoRotateMinutes != next.autoRotateMinutes ||
            previous.autoRotateUnmeteredOnly != next.autoRotateUnmeteredOnly ||
            previous.rotationSource != next.rotationSource
        ) {
            pendingAutoRotate = false
            lastRotateAtMs = nowMs()
            ensureWallpaperRotateLoop(restart = true)
        }
    }

    fun applyWallpaperUrl(url: String) {
        pendingAutoRotate = false
        lastRotateAtMs = nowMs()
        updateState { current ->
            current.copy(
                wallpaperConfig = current.wallpaperConfig.copy(
                    currentWallpaperUrl = url,
                    sourceWallpaperUrl = "",
                    useSystemWallpaper = false
                )
            )
        }
        ensureWallpaperRotateLoop()
    }

    /**
     * Aplica un fondo ya guardado localmente como activo (y opcionalmente por defecto),
     * preservando sourceUrl aparte sin usarlo para renderizar.
     */
    fun applySavedWallpaper(
        fileUri: String,
        setAsDefault: Boolean = true,
        sourceUrl: String = ""
    ) {
        pendingAutoRotate = false
        lastRotateAtMs = nowMs()
        updateState { current ->
            current.copy(
                wallpaperConfig = current.wallpaperConfig.copy(
                    currentWallpaperUrl = fileUri,
                    defaultWallpaperUri = if (setAsDefault) fileUri else current.wallpaperConfig.defaultWallpaperUri,
                    sourceWallpaperUrl = sourceUrl.trim(),
                    useSystemWallpaper = false
                )
            )
        }
        ensureWallpaperRotateLoop()
    }

    fun toggleFavoriteWallpaper(uri: String): Boolean {
        val clean = uri.trim()
        if (clean.isEmpty()) return false
        return mutateState { current ->
            val currentFavs = current.wallpaperConfig.favoriteWallpaperUris
            val added = clean !in currentFavs
            val nextFavs = if (added) currentFavs + clean else currentFavs - clean
            StateMutation(
                nextState = current.copy(
                    wallpaperConfig = current.wallpaperConfig.copy(favoriteWallpaperUris = nextFavs)
                ),
                result = added
            )
        }
    }

    private fun rotationCandidates(): List<String> {
        val cfg = _state.value.wallpaperConfig
        return when (cfg.rotationSource) {
            WallpaperRotationSource.SAVED -> localRotationUrisProvider().distinct()
            WallpaperRotationSource.FAVORITES -> cfg.favoriteWallpaperUris.filter { it.isNotBlank() }.sorted()
            WallpaperRotationSource.WALLHAVEN -> {
                if (!networkPolicy.currentStatus().isEligibleForAutoOnline(cfg.autoRotateUnmeteredOnly)) {
                    localRotationUrisProvider().distinct()
                } else {
                    _wallpapers.value.map { it.url }.distinct()
                }
            }
        }
    }

    private fun shouldDeferAutoRotate(): Boolean = _isForeground.value && isScreenInteractive()

    private fun peekNextRotationCandidate(): String? {
        val list = rotationCandidates()
        if (list.isEmpty()) return null
        if (list.size == 1) {
            val only = list.first()
            return only.takeIf { it != _state.value.wallpaperConfig.currentWallpaperUrl }
        }
        val currentUrl = _state.value.wallpaperConfig.currentWallpaperUrl
        val idx = list.indexOfFirst { it == currentUrl }
        return list[(idx + 1) % list.size]
    }

    private fun flushPendingAutoRotationIfDue() {
        if (!_isLoaded.value) return
        val cfg = _state.value.wallpaperConfig
        val intervalMins = cfg.autoRotateMinutes
        if (intervalMins <= 0) {
            pendingAutoRotate = false
            return
        }
        val elapsed = (nowMs() - lastRotateAtMs).coerceAtLeast(0L)
        val intervalMs = intervalMins * 60_000L
        if (!pendingAutoRotate && elapsed < intervalMs) return

        val candidates = rotationCandidates()
        if (candidates.size > 1) {
            rotateWallpaperNow()
        } else if (candidates.size == 1 && candidates.first() != cfg.currentWallpaperUrl) {
            applyWallpaperUrl(candidates.first())
            onPreloadWallpaper(candidates.first())
        } else {
            pendingAutoRotate = false
        }
    }

    fun rotateWallpaperNow(): Boolean {
        val list = rotationCandidates()
        if (list.isEmpty()) return false
        if (list.size == 1) {
            applyWallpaperUrl(list.first())
            onPreloadWallpaper(list.first())
            return true
        }
        val currentUrl = _state.value.wallpaperConfig.currentWallpaperUrl
        val idx = list.indexOfFirst { it == currentUrl }
        val nextIdx = (idx + 1) % list.size
        val nextUrl = list[nextIdx]
        applyWallpaperUrl(nextUrl)
        onPreloadWallpaper(nextUrl)
        val upcomingUrl = list[(nextIdx + 1) % list.size]
        onPreloadWallpaper(upcomingUrl)
        return true
    }

    fun ensureWallpaperRotateLoop(restart: Boolean = false) {
        if (restart) {
            rotateJob?.cancel()
            rotateJob = null
        }
        if (!_isForeground.value || rotateJob?.isActive == true || pendingAutoRotate) return
        val mins = _state.value.wallpaperConfig.autoRotateMinutes
        if (mins <= 0) return

        rotateJob = scope.launch {
            var retryStep = 0
            while (_isForeground.value && !pendingAutoRotate) {
                val cfg = _state.value.wallpaperConfig
                val intervalMins = cfg.autoRotateMinutes
                if (intervalMins <= 0) break
                val intervalMs = intervalMins * 60_000L
                val elapsed = (nowMs() - lastRotateAtMs).coerceAtLeast(0L)
                val remaining = intervalMs - elapsed
                if (remaining > 0L) {
                    delay(remaining)
                }
                if (!_isForeground.value) break

                val candidates = rotationCandidates()
                if (candidates.size > 1) {
                    retryStep = 0
                    if (shouldDeferAutoRotate()) {
                        // Diferimos el cambio hasta salir del launcher o apagar pantalla y cortamos el loop hasta entonces
                        pendingAutoRotate = true
                        peekNextRotationCandidate()?.let { onPreloadWallpaper(it) }
                        break
                    }
                    rotateWallpaperNow()
                    continue
                }

                if (candidates.size == 1 &&
                    candidates.first() != _state.value.wallpaperConfig.currentWallpaperUrl
                ) {
                    if (shouldDeferAutoRotate()) {
                        pendingAutoRotate = true
                        onPreloadWallpaper(candidates.first())
                        break
                    }
                    applyWallpaperUrl(candidates.first())
                    onPreloadWallpaper(candidates.first())
                }

                val latestCfg = _state.value.wallpaperConfig
                if (latestCfg.rotationSource != WallpaperRotationSource.WALLHAVEN) {
                    // Sin fuente online ni múltiples candidatos locales: esperamos el intervalo configurado
                    lastRotateAtMs = nowMs()
                    delay(intervalMs)
                    continue
                }

                if (!networkPolicy.currentStatus().isEligibleForAutoOnline(latestCfg.autoRotateUnmeteredOnly)) {
                    // Esperamos pasivamente una conexión elegible sin polling periódico desperdiciado
                    retryStep = 0
                    networkPolicy.status.first { status ->
                        val activeCfg = _state.value.wallpaperConfig
                        !_isForeground.value ||
                            activeCfg.autoRotateMinutes <= 0 ||
                            activeCfg.rotationSource != WallpaperRotationSource.WALLHAVEN ||
                            status.isEligibleForAutoOnline(activeCfg.autoRotateUnmeteredOnly)
                    }
                    continue
                }

                onRetrySyncWallhaven()
                val backoffMs = ROTATE_BACKOFF_MS[retryStep.coerceAtMost(ROTATE_BACKOFF_MS.lastIndex)]
                retryStep++
                delay(backoffMs)
            }
        }
    }

    companion object {
        private const val FLUSH_ON_CLEAR_TIMEOUT_MS = 2_000L
        private val ROTATE_BACKOFF_MS = longArrayOf(15_000L, 30_000L, 60_000L, 120_000L, 300_000L)
    }

    private data class DisplayPagesKey(
        val pages: List<HomePageModel>,
        val columns: Int,
        val rows: Int
    )

    private fun recomputeDisplayPagesLocked(current: LauncherPersistedState) {
        val profile = _activeProfile.value
        val cfg = current.gridConfigFor(profile)
        val sourcePages = current.pagesFor(profile)
        val key = DisplayPagesKey(pages = sourcePages, columns = cfg.columns, rows = cfg.rows)
        val prev = lastDisplayPagesKey
        if (prev != null && prev.columns == key.columns && prev.rows == key.rows &&
            (prev.pages === key.pages || prev.pages == key.pages)
        ) {
            return
        }
        lastDisplayPagesKey = key
        _displayPages.value = GridEngine.adaptPagesForGrid(sourcePages, cfg.columns, cfg.rows)
    }

    private fun scheduleSaveLocked(immediate: Boolean) {
        if (!scope.isActive) return
        val previousJob = saveJob
        saveJob = scope.launch {
            previousJob?.cancelAndJoin()
            if (!immediate) delay(250L)
            val (snapshot, targetVersion) = synchronized(stateLock) {
                _state.value to stateVersion
            }
            val savedOk = store.save(snapshot)
            if (savedOk) {
                synchronized(stateLock) {
                    if (targetVersion > persistedVersion) {
                        persistedVersion = targetVersion
                    }
                }
            } else {
                onSaveFailed()
            }
        }
    }
}
