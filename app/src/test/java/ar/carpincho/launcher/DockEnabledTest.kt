// Qué hace: Pruebas unitarias TDD para habilitar/deshabilitar el dock y su serialización.
// Cómo se usa: ./gradlew testDebugUnitTest --tests "ar.carpincho.launcher.DockEnabledTest".
package ar.carpincho.launcher

import ar.carpincho.launcher.data.persistence.LauncherStateSerializer
import ar.carpincho.launcher.domain.model.DockConfig
import ar.carpincho.launcher.domain.model.LauncherPersistedState
import ar.carpincho.launcher.domain.model.LayoutProfile
import ar.carpincho.launcher.ui.home.LauncherDimens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DockEnabledTest {

    @Test
    fun `DockConfig tiene enabled true por defecto y preserva enabled false al normalizar`() {
        val defaultDock = DockConfig.defaultFor(LayoutProfile.COMPACT_PORTRAIT)
        assertTrue(defaultDock.enabled)

        val disabled = defaultDock.copy(enabled = false).normalized()
        assertFalse(disabled.enabled)
    }

    @Test
    fun `LauncherStateSerializer persiste y restaura dockConfig enabled`() {
        val base = LauncherPersistedState()
        val updated = base.withDockConfig(
            LayoutProfile.COMPACT_PORTRAIT,
            base.dockConfigFor(LayoutProfile.COMPACT_PORTRAIT).copy(enabled = false)
        )
        val json = LauncherStateSerializer.toJson(updated)
        val restored = LauncherStateSerializer.fromJsonOrNull(json)
        requireNotNull(restored)

        assertFalse(restored.dockConfigFor(LayoutProfile.COMPACT_PORTRAIT).enabled)
        assertTrue(restored.dockConfigFor(LayoutProfile.EXPANDED_LANDSCAPE).enabled)
    }

    @Test
    fun `computeSnackbarBottomPaddingDp usa margen minimo cuando el dock esta deshabilitado`() {
        val disabled = DockConfig(enabled = false, iconSizeDp = 60, paddingTopDp = 6, paddingBottomDp = 8)
        assertEquals(24, LauncherDimens.computeSnackbarBottomPaddingDp(disabled))

        val enabled = disabled.copy(enabled = true)
        assertTrue(LauncherDimens.computeSnackbarBottomPaddingDp(enabled) > 24)
    }
}
