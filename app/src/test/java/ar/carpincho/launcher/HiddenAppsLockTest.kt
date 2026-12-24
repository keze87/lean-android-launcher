/**
 * Qué hace: Pruebas TDD para la protección de Apps ocultas usando únicamente credenciales nativas del dispositivo.
 * Cómo se usa: Ejecutar con ./gradlew testDebugUnitTest.
 */
package ar.carpincho.launcher

import android.os.Build
import androidx.biometric.BiometricManager
import ar.carpincho.launcher.data.security.BiometricAuthHelper
import ar.carpincho.launcher.data.security.HiddenAppsLockStore
import ar.carpincho.launcher.data.security.LockStorage
import ar.carpincho.launcher.ui.settings.SettingsSummaryFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private class InMemoryDeviceLockStorage : LockStorage {
    private val booleans = mutableMapOf<String, Boolean>()

    override fun getBoolean(key: String, defaultValue: Boolean): Boolean =
        booleans[key] ?: defaultValue

    override fun putBoolean(key: String, value: Boolean) {
        booleans[key] = value
    }
}

class HiddenAppsLockTest {

    @Test
    fun `HiddenAppsLockStore guarda el flag de proteccion sin almacenar PIN ni biometria`() {
        val store = HiddenAppsLockStore(InMemoryDeviceLockStorage())

        assertFalse(store.isLockEnabled())
        store.setLockEnabled(true)
        assertTrue(store.isLockEnabled())
        store.setLockEnabled(false)
        assertFalse(store.isLockEnabled())
    }

    @Test
    fun `BiometricAuthHelper usa autenticadores modernos compatibles con minSdk 33`() {
        val authenticators = BiometricAuthHelper.allowedDeviceAuthenticators()
        assertEquals(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.BIOMETRIC_WEAK or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL,
            authenticators
        )
    }

    @Test
    fun `resumen de apps ocultas oculta el conteo cuando hay proteccion`() {
        assertEquals("Protegido", SettingsSummaryFormatter.hiddenAppsSummary(count = 3, isProtected = true))
        assertEquals("Protegido", SettingsSummaryFormatter.hiddenAppsSummary(count = 0, isProtected = true))
        assertEquals("3 apps ocultas", SettingsSummaryFormatter.hiddenAppsSummary(count = 3, isProtected = false))
    }
}
