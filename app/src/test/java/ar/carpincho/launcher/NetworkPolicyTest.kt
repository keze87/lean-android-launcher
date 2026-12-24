/**
 * Qué hace: Pruebas TDD para política de red no medida (unmetered) y observación lifecycle-aware de conectividad (Ítem F).
 * Cómo se usa: Ejecutar con ./gradlew testDebugUnitTest.
 */
package ar.carpincho.launcher

import ar.carpincho.launcher.data.wallhaven.MutableNetworkPolicy
import ar.carpincho.launcher.data.wallhaven.NetworkStatus
import ar.carpincho.launcher.data.wallhaven.resolveNetworkStatusFromFlags
import ar.carpincho.launcher.data.persistence.StateStore
import ar.carpincho.launcher.domain.model.LauncherPersistedState
import ar.carpincho.launcher.domain.model.WallpaperConfig
import ar.carpincho.launcher.domain.model.WallpaperRotationSource
import ar.carpincho.launcher.ui.home.LauncherStateManager
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NetworkPolicyTest {

    private class FakeStateStore(var stored: LauncherPersistedState) : StateStore {
        override suspend fun load(): LauncherPersistedState = stored
        override suspend fun save(state: LauncherPersistedState): Boolean {
            stored = state
            return true
        }
    }

    @Test
    fun `distingue transporte Wi-Fi de red no medida correctamente`() {
        // Wi-Fi medido (hotspot): es Wi-Fi, pero NO es red no medida -> debe bloquear auto-sync si autoRotateUnmeteredOnly=true
        val meteredWifi = resolveNetworkStatusFromFlags(
            hasInternet = true,
            isNotMetered = false,
            isTemporarilyNotMetered = false,
            isWifiTransport = true
        )
        assertTrue(meteredWifi.isConnected)
        assertTrue(meteredWifi.isWifi)
        assertFalse(meteredWifi.isUnmetered)
        assertFalse(meteredWifi.isEligibleForAutoOnline(requireUnmeteredOnly = true))
        assertTrue(meteredWifi.isEligibleForAutoOnline(requireUnmeteredOnly = false))

        // Ethernet no medido: no es Wi-Fi, pero SÍ es red no medida -> permitido
        val unmeteredEthernet = resolveNetworkStatusFromFlags(
            hasInternet = true,
            isNotMetered = true,
            isTemporarilyNotMetered = false,
            isWifiTransport = false
        )
        assertTrue(unmeteredEthernet.isConnected)
        assertFalse(unmeteredEthernet.isWifi)
        assertTrue(unmeteredEthernet.isUnmetered)
        assertTrue(unmeteredEthernet.isEligibleForAutoOnline(requireUnmeteredOnly = true))

        // Celular medido
        val meteredCellular = resolveNetworkStatusFromFlags(
            hasInternet = true,
            isNotMetered = false,
            isTemporarilyNotMetered = false,
            isWifiTransport = false
        )
        assertFalse(meteredCellular.isEligibleForAutoOnline(requireUnmeteredOnly = true))
        assertTrue(meteredCellular.isEligibleForAutoOnline(requireUnmeteredOnly = false))

        // Sin internet
        val offline = resolveNetworkStatusFromFlags(
            hasInternet = false,
            isNotMetered = true,
            isTemporarilyNotMetered = false,
            isWifiTransport = true
        )
        assertFalse(offline.isConnected)
        assertFalse(offline.isEligibleForAutoOnline(requireUnmeteredOnly = false))
    }

    @Test
    fun `reintentos automaticos de Wallhaven no hacen polling cuando red no es elegible y despiertan al conectarse`() = runTest {
        val store = FakeStateStore(
            LauncherPersistedState(
                wallpaperConfig = WallpaperConfig(
                    autoRotateMinutes = 5,
                    autoRotateUnmeteredOnly = true,
                    rotationSource = WallpaperRotationSource.WALLHAVEN
                )
            )
        )
        val policy = MutableNetworkPolicy(
            NetworkStatus(isConnected = true, isUnmetered = false, isWifi = true) // Wi-Fi medido!
        )
        var retryCalls = 0
        val manager = LauncherStateManager(
            store = store,
            scope = backgroundScope,
            onStartWeatherLoop = {},
            nowMs = { testScheduler.currentTime },
            networkPolicy = policy,
            localRotationUrisProvider = { emptyList() },
            onRetrySyncWallhaven = { retryCalls++ }
        )

        manager.markLoaded(store.load())
        manager.setForeground(true)
        assertEquals(1, policy.startObserveCount)

        // Avanzamos mucho tiempo mientras seguimos en red medida: NO debe haber polling periódico ni llamadas de red
        advanceTimeBy(20 * 60_000L)
        runCurrent()
        assertEquals("En red medida con autoRotateUnmeteredOnly=true no debe intentar sync automático", 0, retryCalls)

        // Cambia a red no medida -> debe despertar inmediatamente y reintentar
        policy.update(NetworkStatus(isConnected = true, isUnmetered = true, isWifi = false))
        runCurrent()
        assertEquals(1, retryCalls)

        // Al pasar a background debe detener observación lifecycle-aware
        manager.setForeground(false)
        assertEquals(1, policy.stopObserveCount)
    }

    @Test
    fun `rotacion local funciona sin red mientras Wallhaven espera conexion elegible`() = runTest {
        val store = FakeStateStore(
            LauncherPersistedState(
                wallpaperConfig = WallpaperConfig(
                    autoRotateMinutes = 5,
                    autoRotateUnmeteredOnly = true,
                    rotationSource = WallpaperRotationSource.WALLHAVEN,
                    currentWallpaperUrl = "file:///local/1.jpg"
                )
            )
        )
        val policy = MutableNetworkPolicy(NetworkStatus(isConnected = false, isUnmetered = false, isWifi = false))
        var retryCalls = 0
        val manager = LauncherStateManager(
            store = store,
            scope = backgroundScope,
            onStartWeatherLoop = {},
            nowMs = { testScheduler.currentTime },
            networkPolicy = policy,
            localRotationUrisProvider = { listOf("file:///local/1.jpg", "file:///local/2.jpg") },
            onRetrySyncWallhaven = { retryCalls++ }
        )

        manager.markLoaded(store.load())
        manager.setForeground(true)
        advanceTimeBy(5 * 60_000L + 100L)
        runCurrent()

        // No cambia delante del usuario mientras está activo con pantalla prendida
        assertEquals("file:///local/1.jpg", manager.state.value.wallpaperConfig.currentWallpaperUrl)

        // Al salir del launcher (onStop) aplica la rotación local pendiente sin red
        manager.setForeground(false)
        assertEquals("file:///local/2.jpg", manager.state.value.wallpaperConfig.currentWallpaperUrl)
        assertEquals(0, retryCalls)
    }

    @Test
    fun `red sin NET_CAPABILITY_VALIDATED no se considera conectada`() {
        val unvalidated = resolveNetworkStatusFromFlags(
            hasInternet = true,
            isValidated = false,
            isNotMetered = true,
            isTemporarilyNotMetered = false,
            isWifiTransport = true
        )
        assertFalse(unvalidated.isConnected)
        assertFalse(unvalidated.isUnmetered)
        assertFalse(unvalidated.isEligibleForAutoOnline(requireUnmeteredOnly = false))
    }
}
