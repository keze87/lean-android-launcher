/**
 * Qué hace: Pruebas TDD para el modo de ubicación aproximada del clima (coordenadas redondeadas,
 * fallback a ciudad, serialización, WeatherSyncCoordinator y permiso coarse únicamente).
 * Cómo se usa: Ejecutar con ./gradlew testDebugUnitTest --tests "*WeatherLocationTest".
 */
package ar.carpincho.launcher

import ar.carpincho.launcher.data.persistence.LauncherStateSerializer
import ar.carpincho.launcher.data.weather.ApproxCoordinates
import ar.carpincho.launcher.data.weather.WeatherSyncCoordinator
import ar.carpincho.launcher.data.weather.WttrApi
import ar.carpincho.launcher.data.weather.resolveWeatherQuery
import ar.carpincho.launcher.domain.model.LauncherPersistedState
import ar.carpincho.launcher.domain.model.WeatherWidgetConfig
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class WeatherLocationTest {

    @Test
    fun `ApproxCoordinates formatea con 2 decimales en Locale US`() {
        val coords = ApproxCoordinates(lat = -34.6037, lon = -58.3816)
        assertEquals("-34.60,-58.38", coords.toWttrQuery())
    }

    @Test
    fun `resolveWeatherQuery prioriza coordenadas solo cuando useDeviceLocation esta activo`() {
        val coords = ApproxCoordinates(lat = -31.4201, lon = -64.1888)
        val enabled = WeatherWidgetConfig(city = "Salta", useDeviceLocation = true)
        val disabled = WeatherWidgetConfig(city = "Salta", useDeviceLocation = false)

        assertEquals("-31.42,-64.19", resolveWeatherQuery(enabled, coords))
        assertEquals("Salta", resolveWeatherQuery(enabled, null))
        assertEquals("Salta", resolveWeatherQuery(disabled, coords))
    }

    @Test
    fun `LauncherStateSerializer persiste useDeviceLocation con default false`() {
        val state = LauncherPersistedState(
            weatherConfig = WeatherWidgetConfig(city = "Mendoza", useDeviceLocation = true)
        )
        val json = LauncherStateSerializer.toJson(state)
        val decoded = LauncherStateSerializer.fromJsonOrNull(json)
        assertTrue(decoded?.weatherConfig?.useDeviceLocation == true)

        val legacyState = LauncherPersistedState(weatherConfig = WeatherWidgetConfig(city = "Rosario"))
        val legacyJson = LauncherStateSerializer.toJson(legacyState).replace("\"useDeviceLocation\":false,", "")
        val decodedLegacy = LauncherStateSerializer.fromJsonOrNull(legacyJson)
        assertFalse(decodedLegacy?.weatherConfig?.useDeviceLocation ?: true)
    }

    @Test
    fun `WeatherSyncCoordinator consulta coordenadas cuando useDeviceLocation es true y refresca al alternar`() = runTest {
        var config = WeatherWidgetConfig(city = "Córdoba", useDeviceLocation = false)
        var coords: ApproxCoordinates? = ApproxCoordinates(-34.6037, -58.3816)
        val queried = mutableListOf<String>()

        val coordinator = WeatherSyncCoordinator(
            scope = backgroundScope,
            weatherConfigProvider = { config },
            readCache = { null },
            writeCache = { _, _, _ -> },
            fetchRaw = { query ->
                queried += query
                WttrApi.RawResult.Error("stub")
            },
            coordsProvider = { coords },
            computeDispatcher = testScheduler.let { kotlinx.coroutines.test.StandardTestDispatcher(it) }
        )

        coordinator.start(forceRefresh = true)
        runCurrent()
        assertEquals("Córdoba", queried.firstOrNull())

        config = config.copy(useDeviceLocation = true)
        coordinator.onConfigChanged(cityChanged = false, unitChanged = false, locationChanged = true)
        runCurrent()
        assertEquals("-34.60,-58.38", queried.lastOrNull())

        coords = null
        coordinator.onConfigChanged(cityChanged = false, unitChanged = false, locationChanged = true)
        runCurrent()
        assertEquals("Córdoba", queried.lastOrNull())

        coordinator.stop()
        advanceTimeBy(1_000L)
    }

    @Test
    fun `AndroidManifest declara solo ACCESS_COARSE_LOCATION sin fine ni background`() {
        val manifest = File("src/main/AndroidManifest.xml").takeIf { it.isFile }
            ?: File("app/src/main/AndroidManifest.xml")
        assertTrue(manifest.isFile)
        val content = manifest.readText()
        assertTrue(content.contains("android.permission.ACCESS_COARSE_LOCATION"))
        assertFalse(content.contains("android.permission.ACCESS_FINE_LOCATION"))
        assertFalse(content.contains("android.permission.ACCESS_BACKGROUND_LOCATION"))
    }
}
