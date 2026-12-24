/**
 * Qué hace: Coordina la sincronización caché-primero con Wallhaven garantizando limpieza segura de loading ante cancelación o solapamiento.
 * Cómo se usa: Instanciar desde LauncherViewModel con viewModelScope y llamar sync(filter, forceNetwork).
 */
package ar.carpincho.launcher.data.wallhaven

import ar.carpincho.launcher.domain.model.WallhavenFilter
import ar.carpincho.launcher.domain.model.WallhavenPageMeta
import ar.carpincho.launcher.domain.model.WallhavenResult
import ar.carpincho.launcher.domain.model.WallpaperItem
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong

class WallhavenSyncCoordinator(
    private val scope: CoroutineScope,
    private val readCache: suspend () -> CachedWallhavenEntry?,
    private val writeCache: suspend (queryKey: String, rawJson: String, nextPage: Int, seed: String) -> Unit,
    private val fetchRaw: suspend (WallhavenFilter) -> WallhavenApi.RawResult,
    private val computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val parseJson: suspend (String) -> WallhavenResult = { json ->
        withContext(computeDispatcher) { WallhavenApi.parseSearchJson(json) }
    },
    private val nowMs: () -> Long = { System.currentTimeMillis() },
    private val onWallpapersLoaded: (items: List<WallpaperItem>, fromCache: Boolean, autoApplyFirstIfEmpty: Boolean) -> Unit
) {
    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _status = MutableStateFlow<String?>(null)
    val status: StateFlow<String?> = _status.asStateFlow()

    private val _pageMeta = MutableStateFlow(WallhavenPageMeta())
    val pageMeta: StateFlow<WallhavenPageMeta> = _pageMeta.asStateFlow()

    private val requestGen = AtomicLong(0L)
    private var activeJob: Job? = null

    fun setStatus(message: String?) {
        _status.value = message
    }

    fun cancel() {
        requestGen.incrementAndGet()
        activeJob?.cancel()
        activeJob = null
        _loading.value = false
    }

    fun sync(
        filter: WallhavenFilter,
        forceNetwork: Boolean = false,
        allowNetworkFetch: Boolean = true
    ): Job {
        val token = requestGen.incrementAndGet()
        activeJob?.cancel()
        val job = scope.launch {
            try {
                val normalized = filter.normalized()
                val queryKey = WallhavenApi.buildCacheQueryKey(normalized)

                val cached = readCache()
                val cacheMatches = cached != null && cached.queryKey == queryKey
                if (!forceNetwork && cached != null && cacheMatches) {
                    val parsed = parseJson(cached.rawJson)
                    if (parsed is WallhavenResult.Success) {
                        if (requestGen.get() != token) return@launch
                        onWallpapersLoaded(parsed.page.items, true, false)
                        _pageMeta.value = WallhavenPageMeta(
                            currentPage = parsed.page.currentPage,
                            lastPage = parsed.page.lastPage,
                            total = parsed.page.total,
                            fromCache = true,
                            seed = parsed.page.seed.ifBlank { cached.seed }
                        )
                        _status.value = null
                        val fresh = (nowMs() - cached.fetchedAtMs) in 0 until WallhavenCache.DEFAULT_TTL_MS
                        if (fresh || !allowNetworkFetch) return@launch
                    }
                }

                if (!allowNetworkFetch) return@launch

                // Si el caché venció y el filtro usa página 1, rotamos a la siguiente página guardada preservando el seed
                val fetchFilter = if (!forceNetwork && cached != null && cacheMatches && normalized.page == 1 && cached.nextPage > 1) {
                    normalized.copy(
                        page = cached.nextPage,
                        seed = if (normalized.sorting == "random") cached.seed else ""
                    )
                } else {
                    normalized
                }

                if (requestGen.get() != token) return@launch
                _loading.value = true
                _status.value = null

                when (val raw = fetchRaw(fetchFilter)) {
                    is WallhavenApi.RawResult.Error -> {
                        if (requestGen.get() == token) {
                            _status.value = raw.message
                        }
                    }

                    is WallhavenApi.RawResult.Ok -> {
                        when (val parsed = parseJson(raw.json)) {
                            is WallhavenResult.Success -> {
                                val nextPage = WallhavenCache.nextRotatingPage(fetchFilter.page, parsed.page.lastPage)
                                val effectiveSeed = parsed.page.seed.ifBlank { fetchFilter.seed }
                                writeCache(
                                    queryKey,
                                    raw.json,
                                    nextPage,
                                    if (nextPage > 1) effectiveSeed else ""
                                )
                                if (requestGen.get() != token) return@launch
                                onWallpapersLoaded(parsed.page.items, false, true)
                                _pageMeta.value = WallhavenPageMeta(
                                    currentPage = parsed.page.currentPage,
                                    lastPage = parsed.page.lastPage,
                                    total = parsed.page.total,
                                    fromCache = false,
                                    seed = effectiveSeed
                                )
                                _status.value = null
                            }

                            WallhavenResult.Empty -> {
                                if (requestGen.get() == token) {
                                    onWallpapersLoaded(emptyList(), false, false)
                                    _status.value = "Wallhaven no devolvió resultados con esos filtros"
                                }
                            }

                            is WallhavenResult.Error -> {
                                if (requestGen.get() == token) {
                                    _status.value = parsed.message
                                }
                            }
                        }
                    }
                }
            } finally {
                if (requestGen.get() == token) {
                    _loading.value = false
                }
            }
        }
        activeJob = job
        return job
    }
}
