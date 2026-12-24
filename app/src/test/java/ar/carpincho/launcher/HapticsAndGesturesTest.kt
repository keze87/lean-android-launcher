// Qué hace: Pruebas unitarias TDD para hapticsEnabled en AppearanceConfig y las nuevas acciones QUICK_SETTINGS y TOGGLE_DOCK.
// Cómo se usa: ./gradlew testDebugUnitTest --tests "ar.carpincho.launcher.HapticsAndGesturesTest".
package ar.carpincho.launcher

import ar.carpincho.launcher.data.persistence.LauncherStateSerializer
import ar.carpincho.launcher.domain.model.AppearanceConfig
import ar.carpincho.launcher.domain.model.GesturesConfig
import ar.carpincho.launcher.domain.model.HomeGestureAction
import ar.carpincho.launcher.domain.model.LauncherPersistedState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HapticsAndGesturesTest {

    @Test
    fun `HomeGestureAction incluye QUICK_SETTINGS y TOGGLE_DOCK`() {
        val names = HomeGestureAction.entries.map { it.name }.toSet()
        assertTrue(names.contains("QUICK_SETTINGS"))
        assertTrue(names.contains("TOGGLE_DOCK"))
    }

    @Test
    fun `AppearanceConfig habilita hapticsEnabled por defecto y persiste junto a los nuevos gestos`() {
        assertTrue(AppearanceConfig().hapticsEnabled)

        val state = LauncherPersistedState(
            appearance = AppearanceConfig(hapticsEnabled = false),
            gestures = GesturesConfig(
                swipeDown = HomeGestureAction.QUICK_SETTINGS,
                doubleTap = HomeGestureAction.TOGGLE_DOCK
            )
        )
        val restored = LauncherStateSerializer.fromJsonOrNull(LauncherStateSerializer.toJson(state))
        requireNotNull(restored)

        assertFalse(restored.appearance.hapticsEnabled)
        assertEquals(HomeGestureAction.QUICK_SETTINGS, restored.gestures.swipeDown)
        assertEquals(HomeGestureAction.TOGGLE_DOCK, restored.gestures.doubleTap)
    }
}
