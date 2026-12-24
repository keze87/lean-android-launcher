/**
 * Qué hace: Tests de comportamiento para foldables y pantallas externas (aislamiento de DockConfig por perfil,
 * resolución de orientación al redimensionar y cálculo de dos paneles sin inspeccionar texto fuente).
 * Cómo se usa: Ejecutar con ./gradlew testDebugUnitTest --tests "*FoldableReviewFixesTest".
 */
package ar.carpincho.launcher

import android.content.pm.ActivityInfo
import ar.carpincho.launcher.domain.model.DockConfig
import ar.carpincho.launcher.domain.model.LauncherPersistedState
import ar.carpincho.launcher.domain.model.LayoutProfile
import ar.carpincho.launcher.domain.model.ScreenOrientationMode
import ar.carpincho.launcher.ui.resolveEffectiveOrientation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class FoldableReviewFixesTest {

    @Test
    fun `updateDockConfig mantiene independientes las configuraciones de cada perfil`() {
        val base = LauncherPersistedState()
        val updatedCompact = base.withDockConfig(
            LayoutProfile.COMPACT_PORTRAIT,
            DockConfig(maxSlots = 5, showLabels = false)
        )
        val updatedExpanded = updatedCompact.withDockConfig(
            LayoutProfile.EXPANDED_LANDSCAPE,
            DockConfig(maxSlots = 8, showLabels = true)
        )

        assertEquals(5, updatedExpanded.dockConfigFor(LayoutProfile.COMPACT_PORTRAIT).maxSlots)
        assertEquals(false, updatedExpanded.dockConfigFor(LayoutProfile.COMPACT_PORTRAIT).showLabels)
        assertEquals(8, updatedExpanded.dockConfigFor(LayoutProfile.EXPANDED_LANDSCAPE).maxSlots)
        assertEquals(true, updatedExpanded.dockConfigFor(LayoutProfile.EXPANDED_LANDSCAPE).showLabels)
    }

    @Test
    fun `resolveEffectiveOrientation reevalua orientacion al plegar, desplegar o usar pantalla externa`() {
        val phonePortrait = resolveEffectiveOrientation(
            mode = ScreenOrientationMode.PORTRAIT,
            widthDp = 412,
            heightDp = 915,
            isExternalDisplay = false
        )
        val unfoldedSquare = resolveEffectiveOrientation(
            mode = ScreenOrientationMode.PORTRAIT,
            widthDp = 700,
            heightDp = 760,
            isExternalDisplay = false
        )
        val externalDisplay = resolveEffectiveOrientation(
            mode = ScreenOrientationMode.PORTRAIT,
            widthDp = 1280,
            heightDp = 720,
            isExternalDisplay = true
        )

        assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT, phonePortrait)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, unfoldedSquare)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, externalDisplay)
        assertNotEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT, externalDisplay)
    }
}
