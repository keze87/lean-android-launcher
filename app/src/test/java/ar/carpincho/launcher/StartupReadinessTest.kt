/**
 * Qué hace: Pruebas TDD de la señal de TTFD (isInitialWorkspaceReady) para no reportar Fully drawn antes de cargar apps.
 * Cómo se usa: ./gradlew testDebugUnitTest --tests "ar.carpincho.launcher.StartupReadinessTest".
 */
package ar.carpincho.launcher

import ar.carpincho.launcher.ui.home.isInitialWorkspaceReady
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StartupReadinessTest {

    @Test
    fun `isInitialWorkspaceReady exige estado persistido y catalogo inicial de apps`() {
        assertFalse(isInitialWorkspaceReady(isPersistedStateLoaded = false, appsCatalogVersion = 0L))
        assertFalse(isInitialWorkspaceReady(isPersistedStateLoaded = true, appsCatalogVersion = 0L))
        assertFalse(isInitialWorkspaceReady(isPersistedStateLoaded = false, appsCatalogVersion = 1L))
        assertTrue(isInitialWorkspaceReady(isPersistedStateLoaded = true, appsCatalogVersion = 1L))
        assertTrue(isInitialWorkspaceReady(isPersistedStateLoaded = true, appsCatalogVersion = 3L))
    }
}
