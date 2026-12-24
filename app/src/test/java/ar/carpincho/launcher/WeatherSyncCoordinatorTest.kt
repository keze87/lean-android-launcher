/**
 * Qué hace: Pruebas TDD para WeatherSyncCoordinator (caché TTL, refresco manual con cooldown, cambio de unidad y backoff).
 * Cómo se usa: Ejecutar con ./gradlew testDebugUnitTest.
 */
package ar.carpincho.launcher

import ar.carpincho.launcher.data.wallhaven.MutableNetworkPolicy
import ar.carpincho.launcher.data.wallhaven.NetworkStatus
import ar.carpincho.launcher.data.weather.CachedWeatherEntry
import ar.carpincho.launcher.data.weather.WeatherCache
import ar.carpincho.launcher.data.weather.WeatherSyncCoordinator
import ar.carpincho.launcher.data.weather.WttrApi
import ar.carpincho.launcher.domain.model.WeatherStatus
import ar.carpincho.launcher.domain.model.WeatherWidgetConfig
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WeatherSyncCoordinatorTest {

    private fun sampleWttrJson(tempC: String = "24", tempF: String = "75"): String = """
        {
          "current_condition": [{
            "temp_C": "$tempC",
            "temp_F": "$tempF",
            "FeelsLikeC": "$tempC",
            "FeelsLikeF": "$tempF",
            "humidity": "60",
            "windspeedKmph": "12",
            "windspeedMiles": "7",
            "winddir16Point": "SE",
            "pressure": "1015",
            "visibility": "10",
            "visibilityMiles": "6",
            "uvIndex": "4",
            "cloudcover": "20",
            "precipMM": "0.0",
            "weatherCode": "113",
            "lang_es": [{"value": "Despejado"}]
          }],
          "nearest_area": [{"areaName": [{"value": "Buenos Aires"}]}],
          "weather": []
        }
    """.trimIndent()

    @Test
    fun `usa cache fresco sin llamar red y reparsea unidad sin red`() = runTest {
        var config = WeatherWidgetConfig(city = "Buenos Aires", useFahrenheit = false)
        var cached: CachedWeatherEntry? = CachedWeatherEntry(
            cityKey = "buenos aires",
            rawJson = sampleWttrJson("24", "75"),
            fetchedAtMs = 10_000L
        )
        var fetchCalls = 0
        val dispatcher = StandardTestDispatcher(testScheduler)
        val coordinator = WeatherSyncCoordinator(
            scope = backgroundScope,
            weatherConfigProvider = { config },
            readCache = { cached },
            writeCache = { key, raw, now -> cached = CachedWeatherEntry(key, raw, now) },
            fetchRaw = {
                fetchCalls++
                WttrApi.RawResult.Ok(sampleWttrJson("30", "86"))
            },
            computeDispatcher = dispatcher,
            nowMs = { 10_000L + 60_000L }
        )

        coordinator.start(forceRefresh = false)
        runCurrent()

        assertEquals(0, fetchCalls)
        assertEquals(WeatherStatus.READY, coordinator.weather.value.status)
        assertEquals("24°C", coordinator.weather.value.temp)

        config = config.copy(useFahrenheit = true)
        coordinator.onConfigChanged(cityChanged = false, unitChanged = true)
        runCurrent()

        assertEquals(0, fetchCalls)
        assertEquals("75°F", coordinator.weather.value.temp)
        coordinator.stop()
    }

    @Test
    fun `refresco manual respeta cooldown y error de red conserva datos cacheados`() = runTest {
        var now = 100_000L
        var config = WeatherWidgetConfig(city = "Salta", useFahrenheit = false)
        var cached: CachedWeatherEntry? = CachedWeatherEntry(
            cityKey = "salta",
            rawJson = sampleWttrJson("19", "66"),
            fetchedAtMs = now - WeatherCache.DEFAULT_TTL_MS - 1_000L
        )
        var fetchCalls = 0
        val coordinator = WeatherSyncCoordinator(
            scope = backgroundScope,
            weatherConfigProvider = { config },
            readCache = { cached },
            writeCache = { key, raw, ts -> cached = CachedWeatherEntry(key, raw, ts) },
            fetchRaw = {
                fetchCalls++
                WttrApi.RawResult.Error("Sin conexión")
            },
            computeDispatcher = StandardTestDispatcher(testScheduler),
            nowMs = { now }
        )

        assertTrue(coordinator.requestManualRefresh())
        runCurrent()
        assertEquals(1, fetchCalls)
        assertEquals(WeatherStatus.ERROR, coordinator.weather.value.status)
        assertEquals("19°C", coordinator.weather.value.temp)

        // Dentro del cooldown debe rechazar
        now += 10_000L
        assertFalse(coordinator.requestManualRefresh())

        // Luego de pasar el cooldown permite reintentar
        now += WeatherCache.MANUAL_COOLDOWN_MS
        assertTrue(coordinator.requestManualRefresh())
        advanceTimeBy(1L)
        runCurrent()
        assertEquals(2, fetchCalls)
        coordinator.stop()
    }

    @Test
    fun `cambio de ciudad o unidad durante fetch en vuelo descarta respuesta obsoleta y usa la unidad vigente`() = runTest {
        var config = WeatherWidgetConfig(city = "Cordoba", useFahrenheit = false)
        var cached: CachedWeatherEntry? = null
        val cordobaGate = CompletableDeferred<WttrApi.RawResult>()
        val saltaGate = CompletableDeferred<WttrApi.RawResult>()
        val cordobaStarted = CompletableDeferred<Unit>()
        val saltaStarted = CompletableDeferred<Unit>()

        val coordinator = WeatherSyncCoordinator(
            scope = backgroundScope,
            weatherConfigProvider = { config },
            readCache = { cached },
            writeCache = { key, raw, ts -> cached = CachedWeatherEntry(key, raw, ts) },
            fetchRaw = { city ->
                if (city == "Cordoba") {
                    cordobaStarted.complete(Unit)
                    cordobaGate.await()
                } else {
                    saltaStarted.complete(Unit)
                    saltaGate.await()
                }
            },
            computeDispatcher = StandardTestDispatcher(testScheduler),
            nowMs = { 50_000L }
        )

        coordinator.start(forceRefresh = true)
        runCurrent()
        cordobaStarted.await()

        // Cambiamos a Salta y a Fahrenheit mientras Cordoba sigue en vuelo
        config = WeatherWidgetConfig(city = "Salta", useFahrenheit = true)
        coordinator.onConfigChanged(cityChanged = true, unitChanged = true)
        runCurrent()
        saltaStarted.await()

        // Si Cordoba hubiera respondido tarde antes de cancelarse, nunca debe pisar Salta ni el caché
        cordobaGate.complete(WttrApi.RawResult.Ok(sampleWttrJson("10", "50")))
        saltaGate.complete(WttrApi.RawResult.Ok(sampleWttrJson("22", "72")))
        runCurrent()

        assertEquals("salta", cached?.cityKey)
        assertEquals("72°F", coordinator.weather.value.temp)

        // Detener y reiniciar el loop con error consecutivo aplica backoff sin perder el último caché válido
        coordinator.stop()
        config = WeatherWidgetConfig(city = "Salta", useFahrenheit = false)
        var failCount = 0
        val backoffCoordinator = WeatherSyncCoordinator(
            scope = backgroundScope,
            weatherConfigProvider = { config },
            readCache = { cached?.copy(fetchedAtMs = 100_000_000L - WeatherCache.DEFAULT_TTL_MS - 1_000L) },
            writeCache = { key, raw, ts -> cached = CachedWeatherEntry(key, raw, ts) },
            fetchRaw = {
                failCount++
                WttrApi.RawResult.Error("Timeout")
            },
            computeDispatcher = StandardTestDispatcher(testScheduler),
            nowMs = { 100_000_000L }
        )
        backoffCoordinator.start(forceRefresh = false)
        runCurrent()
        assertEquals(1, failCount)
        assertEquals(WeatherStatus.ERROR, backoffCoordinator.weather.value.status)
        assertEquals("22°C", backoffCoordinator.weather.value.temp)

        advanceTimeBy(15_000L)
        runCurrent()
        assertEquals(2, failCount)
        backoffCoordinator.stop()
    }

    @Test
    fun `al cambiar a una ciudad sin cache pasa a LOADING hasta que wttr responda`() = runTest {
        var config = WeatherWidgetConfig(city = "Buenos Aires", useFahrenheit = false)
        val cached: CachedWeatherEntry = CachedWeatherEntry(
            cityKey = "buenos aires",
            rawJson = sampleWttrJson("24", "75"),
            fetchedAtMs = 10_000L
        )
        val cordobaGate = CompletableDeferred<WttrApi.RawResult>()
        val cordobaStarted = CompletableDeferred<Unit>()
        val coordinator = WeatherSyncCoordinator(
            scope = backgroundScope,
            weatherConfigProvider = { config },
            readCache = { cached },
            writeCache = { _, _, _ -> },
            fetchRaw = { city ->
                if (city == "Cordoba") {
                    cordobaStarted.complete(Unit)
                    cordobaGate.await()
                } else {
                    WttrApi.RawResult.Ok(sampleWttrJson("24", "75"))
                }
            },
            computeDispatcher = StandardTestDispatcher(testScheduler),
            nowMs = { 20_000L }
        )

        coordinator.start(forceRefresh = false)
        runCurrent()
        assertEquals(WeatherStatus.READY, coordinator.weather.value.status)
        assertEquals("Buenos Aires", coordinator.weather.value.city)

        config = WeatherWidgetConfig(city = "Cordoba", useFahrenheit = false)
        coordinator.onConfigChanged(cityChanged = true, unitChanged = false)
        runCurrent()
        cordobaStarted.await()

        assertEquals(WeatherStatus.LOADING, coordinator.weather.value.status)

        cordobaGate.complete(WttrApi.RawResult.Ok(sampleWttrJson("18", "64")))
        runCurrent()
        assertEquals(WeatherStatus.READY, coordinator.weather.value.status)
        coordinator.stop()
    }

    @Test
    fun `requestManualRefresh con cache valido mantiene WeatherStatus LOADING mientras fetchRaw esta en vuelo`() = runTest {
        var now = 100_000L
        val config = WeatherWidgetConfig(city = "Salta", useFahrenheit = false)
        val cached = CachedWeatherEntry(
            cityKey = "salta",
            rawJson = sampleWttrJson("19", "66"),
            fetchedAtMs = now - 5_000L
        )
        val gate = CompletableDeferred<WttrApi.RawResult>()
        val started = CompletableDeferred<Unit>()
        val coordinator = WeatherSyncCoordinator(
            scope = backgroundScope,
            weatherConfigProvider = { config },
            readCache = { cached },
            writeCache = { _, _, _ -> },
            fetchRaw = {
                started.complete(Unit)
                gate.await()
            },
            computeDispatcher = StandardTestDispatcher(testScheduler),
            nowMs = { now }
        )

        coordinator.start(forceRefresh = false)
        runCurrent()
        assertEquals(WeatherStatus.READY, coordinator.weather.value.status)

        now += WeatherCache.MANUAL_COOLDOWN_MS + 1_000L
        assertTrue(coordinator.requestManualRefresh())
        runCurrent()
        started.await()

        assertEquals(
            "Durante requestManualRefresh con caché válido debe mantenerse LOADING hasta que responda fetchRaw",
            WeatherStatus.LOADING,
            coordinator.weather.value.status
        )

        gate.complete(WttrApi.RawResult.Ok(sampleWttrJson("25", "77")))
        runCurrent()
        assertEquals(WeatherStatus.READY, coordinator.weather.value.status)
        assertEquals("25°C", coordinator.weather.value.temp)
        coordinator.stop()
    }

    @Test
    fun `WeatherSyncCoordinator suspende reintentos sin conexion y despierta inmediatamente al reconectar`() = runTest {
        val policy = MutableNetworkPolicy(
            NetworkStatus(isConnected = false, isUnmetered = false, isWifi = false)
        )
        var fetchCalls = 0
        val coordinator = WeatherSyncCoordinator(
            scope = backgroundScope,
            weatherConfigProvider = { WeatherWidgetConfig(city = "Salta", useFahrenheit = false) },
            readCache = { null },
            writeCache = { _, _, _ -> },
            fetchRaw = {
                fetchCalls++
                WttrApi.RawResult.Ok(sampleWttrJson("23", "73"))
            },
            networkPolicy = policy,
            computeDispatcher = StandardTestDispatcher(testScheduler),
            nowMs = { 100_000L }
        )

        coordinator.start(forceRefresh = false)
        runCurrent()
        advanceTimeBy(120_000L)
        runCurrent()
        assertEquals("Sin conexión no debe quemar reintentos", 0, fetchCalls)

        policy.update(NetworkStatus(isConnected = true, isUnmetered = true, isWifi = true))
        runCurrent()
        assertEquals(1, fetchCalls)
        assertEquals(WeatherStatus.READY, coordinator.weather.value.status)
        assertEquals("23°C", coordinator.weather.value.temp)
        coordinator.stop()
    }

    @Test
    fun `descarta cache con mas de un dia de antiguedad y limpia el estado si falla la red`() = runTest {
        val now = 200_000_000L
        val staleCache = CachedWeatherEntry(
            cityKey = "salta",
            rawJson = sampleWttrJson("19", "66"),
            fetchedAtMs = now - WeatherCache.MAX_STALE_AGE_MS - 1_000L
        )
        val coordinator = WeatherSyncCoordinator(
            scope = backgroundScope,
            weatherConfigProvider = { WeatherWidgetConfig(city = "Salta", useFahrenheit = false) },
            readCache = { staleCache },
            writeCache = { _, _, _ -> },
            fetchRaw = { WttrApi.RawResult.Error("Sin internet") },
            computeDispatcher = StandardTestDispatcher(testScheduler),
            nowMs = { now }
        )

        coordinator.start(forceRefresh = false)
        runCurrent()

        assertEquals(WeatherStatus.ERROR, coordinator.weather.value.status)
        assertEquals("--°", coordinator.weather.value.temp)
        assertEquals(0L, coordinator.weather.value.lastUpdatedMs)
        assertTrue(coordinator.weather.value.days.isEmpty())
        coordinator.stop()
    }

    @Test
    fun `usa mensaje offline localizado desde WeatherErrorMessages cuando no hay red`() = runTest {
        val networkPolicy = ar.carpincho.launcher.data.wallhaven.MutableNetworkPolicy().apply {
            update(ar.carpincho.launcher.data.wallhaven.NetworkStatus(isConnected = false, isUnmetered = false))
        }
        val messages = WttrApi.WeatherErrorMessages(
            http = { code -> "Weather HTTP $code" },
            noInternet = "No internet connection",
            timeout = "Request timed out",
            network = "Network connection error"
        )
        val coordinator = WeatherSyncCoordinator(
            scope = backgroundScope,
            weatherConfigProvider = { WeatherWidgetConfig(city = "Salta", useFahrenheit = false) },
            readCache = { null },
            writeCache = { _, _, _ -> },
            fetchRaw = { WttrApi.RawResult.Ok("") },
            networkPolicy = networkPolicy,
            errorMessagesProvider = { messages },
            computeDispatcher = StandardTestDispatcher(testScheduler)
        )

        coordinator.start(forceRefresh = false)
        runCurrent()

        assertEquals(WeatherStatus.ERROR, coordinator.weather.value.status)
        assertEquals("No internet connection", coordinator.weather.value.errorMessage)
        coordinator.stop()
    }
}
