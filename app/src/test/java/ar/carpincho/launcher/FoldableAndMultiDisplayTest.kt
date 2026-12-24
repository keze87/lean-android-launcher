/**
 * Qué hace: Pruebas TDD para soporte foldable y pantallas externas (ratio 1.25f en LayoutProfile,
 * orientación libre en tablets/externas y tilt desactivado fuera de DEFAULT_DISPLAY).
 * Cómo se usa: Ejecutar con ./gradlew testDebugUnitTest --tests "*FoldableAndMultiDisplayTest".
 */
package ar.carpincho.launcher

import android.content.pm.ActivityInfo
import ar.carpincho.launcher.domain.model.LayoutProfile
import ar.carpincho.launcher.domain.model.ScreenOrientationMode
import ar.carpincho.launcher.ui.home.shouldEnableTiltParallax
import ar.carpincho.launcher.ui.resolveEffectiveOrientation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FoldableAndMultiDisplayTest {

    @Test
    fun `LayoutProfile mantiene estable un foldable desplegado casi cuadrado al rotar`() {
        assertEquals(LayoutProfile.COMPACT_PORTRAIT, LayoutProfile.resolve(widthDp = 412, heightDp = 915))
        assertEquals(LayoutProfile.COMPACT_LANDSCAPE, LayoutProfile.resolve(widthDp = 915, heightDp = 412))
        assertEquals(LayoutProfile.EXPANDED_PORTRAIT, LayoutProfile.resolve(widthDp = 600, heightDp = 600))
        assertEquals(LayoutProfile.EXPANDED_PORTRAIT, LayoutProfile.resolve(widthDp = 700, heightDp = 760))
        // Rotado: ratio 760/700 = 1.085 < 1.25 -> se mantiene en EXPANDED_PORTRAIT sin reflow brusco
        assertEquals(LayoutProfile.EXPANDED_PORTRAIT, LayoutProfile.resolve(widthDp = 760, heightDp = 700))
        // Tablet o monitor real: ratio >= 1.25 -> EXPANDED_LANDSCAPE
        assertEquals(LayoutProfile.EXPANDED_LANDSCAPE, LayoutProfile.resolve(widthDp = 1280, heightDp = 800))
        assertEquals(LayoutProfile.EXPANDED_LANDSCAPE, LayoutProfile.resolve(widthDp = 1024, heightDp = 768))
    }

    @Test
    fun `resolveEffectiveOrientation ignora bloqueo en pantalla externa o grande`() {
        assertEquals(
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT,
            resolveEffectiveOrientation(ScreenOrientationMode.PORTRAIT, widthDp = 412, heightDp = 915, isExternalDisplay = false)
        )
        assertEquals(
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED,
            resolveEffectiveOrientation(ScreenOrientationMode.PORTRAIT, widthDp = 1280, heightDp = 800, isExternalDisplay = false)
        )
        assertEquals(
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED,
            resolveEffectiveOrientation(ScreenOrientationMode.PORTRAIT, widthDp = 700, heightDp = 760, isExternalDisplay = false)
        )
        assertEquals(
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED,
            resolveEffectiveOrientation(ScreenOrientationMode.PORTRAIT, widthDp = 412, heightDp = 915, isExternalDisplay = true)
        )
    }

    @Test
    fun `shouldEnableTiltParallax se desactiva en pantallas externas`() {
        assertTrue(shouldEnableTiltParallax(settingEnabled = true, isExternalDisplay = false))
        assertFalse(shouldEnableTiltParallax(settingEnabled = true, isExternalDisplay = true))
        assertFalse(shouldEnableTiltParallax(settingEnabled = false, isExternalDisplay = false))
    }

    @Test
    fun `transicion de ventana entre plegado, desplegado y pantalla externa baja resuelve perfil y dos paneles`() {
        val folded = ar.carpincho.launcher.domain.model.WindowLayoutInfo.resolve(widthDp = 412, heightDp = 915)
        assertEquals(LayoutProfile.COMPACT_PORTRAIT, folded.layoutProfile)
        assertFalse(ar.carpincho.launcher.ui.settings.shouldUseSettingsTwoPane(folded))

        val unfolded = ar.carpincho.launcher.domain.model.WindowLayoutInfo.resolve(widthDp = 700, heightDp = 760)
        assertEquals(LayoutProfile.EXPANDED_PORTRAIT, unfolded.layoutProfile)
        assertFalse(ar.carpincho.launcher.ui.settings.shouldUseSettingsTwoPane(unfolded))

        val externalWideShort = ar.carpincho.launcher.domain.model.WindowLayoutInfo.resolve(widthDp = 1024, heightDp = 420)
        assertEquals(LayoutProfile.COMPACT_LANDSCAPE, externalWideShort.layoutProfile)
        assertFalse(ar.carpincho.launcher.ui.settings.shouldUseSettingsTwoPane(externalWideShort))

        val externalDesktop = ar.carpincho.launcher.domain.model.WindowLayoutInfo.resolve(widthDp = 1280, heightDp = 800)
        assertEquals(LayoutProfile.EXPANDED_LANDSCAPE, externalDesktop.layoutProfile)
        assertTrue(ar.carpincho.launcher.ui.settings.shouldUseSettingsTwoPane(externalDesktop))
    }
}
