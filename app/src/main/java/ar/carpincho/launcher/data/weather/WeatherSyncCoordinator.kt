/**
 * Qué hace: Coordina el ciclo de actualización del clima (caché TTL, backoff ante errores de red, cooldown manual y cambio de unidad).
 * Cómo se usa: Instanciar en LauncherViewModel con viewModelScope y observar weather.
 */
package ar.carpincho.launcher.data.weather

import ar.carpincho.launcher.data.wallhaven.NetworkPolicy
import ar.carpincho.launcher.domain.model.WeatherState
import ar.carpincho.launcher.domain.model.WeatherStatus
import ar.carpincho.launcher.domain.model.WeatherWidgetConfig
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class WeatherSyncCoordinator(
    private val scope: CoroutineScope,
    private val weatherConfigProvider: () -> WeatherWidgetConfig,
    private val readCache: suspend () -> CachedWeatherEntry?,
    private val writeCache: suspend (cityKey: String, rawJson: String, nowMs: Long) -> Unit,
    private val fetchRaw: suspend (String) -> WttrApi.RawResult,
    private val networkPolicy: NetworkPolicy? = null,
    private val coordsProvider: suspend () -> ApproxCoordinates? = { null },
    private val errorMessagesProvider: () -> WttrApi.WeatherErrorMessages = { WttrApi.WeatherErrorMessages.DEFAULT },
    private val computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val nowMs: () -> Long = { System.currentTimeMillis() }
) {
    private val _weather = MutableStateFlow(WeatherState())
    val weather: StateFlow<WeatherState> = _weather.asStateFlow()

    private var weatherJob: Job? = null
    private var reparseJob: Job? = null
    private var lastManualRefreshAtMs: Long = Long.MIN_VALUE / 2

    fun start(forceRefresh: Boolean = false) {
        if (forceRefresh) {
            reparseJob?.cancel()
        } else if (weatherJob?.isActive == true) {
            return
        }
        weatherJob?.cancel()
        weatherJob = scope.launch {
            runWeatherUpdates(forceRefresh)
        }
    }

    fun ensureRunning() {
        if (weatherJob?.isActive != true) {
            start(forceRefresh = false)
        }
    }

    fun stop() {
        weatherJob?.cancel()
        weatherJob = null
        reparseJob?.cancel()
        reparseJob = null
    }

    fun requestManualRefresh(): Boolean {
        val now = nowMs()
        if (now - lastManualRefreshAtMs < WeatherCache.MANUAL_COOLDOWN_MS) {
            return false
        }
        lastManualRefreshAtMs = now
        _weather.value = _weather.value.copy(status = WeatherStatus.LOADING, errorMessage = null)
        start(forceRefresh = true)
        return true
    }

    fun onConfigChanged(cityChanged: Boolean, unitChanged: Boolean, locationChanged: Boolean = false) {
        if (cityChanged || locationChanged) {
            reparseJob?.cancel()
            start(forceRefresh = true)
        } else if (unitChanged) {
            reparseJob?.cancel()
            reparseJob = scope.launch { reparseCached() }
        }
    }

    private suspend fun reparseCached() {
        val cfg = weatherConfigProvider()
        val coords = if (cfg.useDeviceLocation) coordsProvider() else null
        val expectedQuery = resolveWeatherQuery(cfg, coords)
        val expectedCityKey = expectedQuery.lowercase()
        val expectedFahrenheit = cfg.useFahrenheit
        val cached = readCache()
        val isFreshEnough = cached != null &&
            cached.cityKey == expectedCityKey &&
            (nowMs() - cached.fetchedAtMs).coerceAtLeast(0L) < WeatherCache.MAX_STALE_AGE_MS
        if (isFreshEnough) {
            val parsed = withContext(computeDispatcher) {
                WttrApi.parseWeatherJson(cached.rawJson, expectedQuery, expectedFahrenheit, cached.fetchedAtMs)
            }
            val latest = weatherConfigProvider()
            val latestCoords = if (latest.useDeviceLocation) coordsProvider() else null
            if (resolveEffectiveCityKey(latest, latestCoords) == expectedCityKey && latest.useFahrenheit == expectedFahrenheit) {
                _weather.value = parsed
            }
        }
    }

    private suspend fun runWeatherUpdates(forceImmediate: Boolean) {
        var retryStep = 0
        var forceNext = forceImmediate

        while (true) {
            val cfg = weatherConfigProvider()
            val coords = if (cfg.useDeviceLocation) coordsProvider() else null
            val effectiveQuery = resolveWeatherQuery(cfg, coords)
            val cityKey = effectiveQuery.lowercase()
            val cached = readCache()
            val cacheMatchesCity = cached != null && cached.cityKey == cityKey
            val ageMs = if (cacheMatchesCity) {
                (nowMs() - cached.fetchedAtMs).coerceAtLeast(0L)
            } else {
                Long.MAX_VALUE
            }
            val cacheMatches = cacheMatchesCity && ageMs < WeatherCache.MAX_STALE_AGE_MS
            if (cacheMatchesCity && !cacheMatches) {
                // Más de 24h sin actualizar: limpiamos la info meteorológica vieja
                _weather.value = WttrApi.errorState(effectiveQuery, "Los datos del clima tienen más de 24 horas")
            }

            val isForcedFetch = forceNext
            if (cacheMatches) {
                val cachedState = withContext(computeDispatcher) {
                    WttrApi.parseWeatherJson(
                        jsonText = cached.rawJson,
                        requestedCity = effectiveQuery,
                        useFahrenheit = cfg.useFahrenheit,
                        updatedAtMs = cached.fetchedAtMs
                    )
                }
                _weather.value = if (isForcedFetch) {
                    // En refrescos forzados preservamos LOADING sobre los datos cacheados hasta recibir red
                    cachedState.copy(status = WeatherStatus.LOADING, errorMessage = null)
                } else {
                    cachedState
                }
            }

            val needsFetch = !cacheMatches || isForcedFetch || ageMs >= WeatherCache.DEFAULT_TTL_MS
            forceNext = false

            if (!needsFetch) {
                delay((WeatherCache.DEFAULT_TTL_MS - ageMs).coerceAtLeast(1_000L))
                continue
            }

            if (networkPolicy != null && !networkPolicy.currentStatus().isConnected) {
                if (!cacheMatches) {
                    _weather.value = WttrApi.errorState(effectiveQuery, errorMessagesProvider().noInternet)
                }
                networkPolicy.status.first { it.isConnected }
                retryStep = 0
                continue
            }

            if (!cacheMatches || isForcedFetch) {
                _weather.value = _weather.value.copy(status = WeatherStatus.LOADING, errorMessage = null)
            }
            val rawResult = fetchRaw(effectiveQuery)
            val afterFetchCfg = weatherConfigProvider()
            val afterFetchCoords = if (afterFetchCfg.useDeviceLocation) coordsProvider() else null
            val afterFetchQuery = resolveWeatherQuery(afterFetchCfg, afterFetchCoords)
            if (afterFetchQuery.lowercase() != cityKey) {
                // La ciudad o ubicación cambió mientras la petición estaba en vuelo: descartamos la respuesta vieja
                forceNext = true
                continue
            }

            val err: String? = when (rawResult) {
                is WttrApi.RawResult.Error -> {
                    if (!cacheMatches) _weather.value = WttrApi.errorState(afterFetchQuery, rawResult.message)
                    rawResult.message
                }

                is WttrApi.RawResult.Ok -> {
                    val now = nowMs()
                    val parsed = withContext(computeDispatcher) {
                        WttrApi.parseWeatherJson(rawResult.json, afterFetchQuery, afterFetchCfg.useFahrenheit, now)
                    }
                    val latestCfg = weatherConfigProvider()
                    val latestCoords = if (latestCfg.useDeviceLocation) coordsProvider() else null
                    if (resolveEffectiveCityKey(latestCfg, latestCoords) != cityKey) {
                        forceNext = true
                        continue
                    }
                    if (parsed.errorMessage == null) {
                        writeCache(cityKey, rawResult.json, now)
                        _weather.value = parsed
                        null
                    } else {
                        if (!cacheMatches) _weather.value = parsed
                        parsed.errorMessage
                    }
                }
            }

            if (err == null) {
                retryStep = 0
                delay(WeatherCache.DEFAULT_TTL_MS)
            } else {
                if (cacheMatches) {
                    _weather.value = _weather.value.copy(status = WeatherStatus.ERROR, errorMessage = err)
                }
                if (networkPolicy != null && !networkPolicy.currentStatus().isConnected) {
                    networkPolicy.status.first { it.isConnected }
                    retryStep = 0
                } else {
                    delay(BACKOFF_MS[retryStep.coerceAtMost(BACKOFF_MS.lastIndex)])
                    retryStep++
                }
            }
        }
    }

    companion object {
        private val BACKOFF_MS = longArrayOf(15_000L, 30_000L, 60_000L, 5 * 60_000L, 20 * 60_000L)
    }
}
