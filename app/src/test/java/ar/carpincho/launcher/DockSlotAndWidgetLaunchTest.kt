/**
 * Qué hace: Tests del paso entre slots del dock (inferior y lateral) y del permiso para abrir la
 * configuración de un widget.
 * Cómo se usa: ./gradlew testDebugUnitTest --tests "ar.carpincho.launcher.DockSlotAndWidgetLaunchTest"
 */
package ar.carpincho.launcher

import android.app.ActivityOptions
import ar.carpincho.launcher.ui.home.resolveDockSlotStepPx
import ar.carpincho.launcher.widgets.resolveConfigureLaunchStartMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DockSlotAndWidgetLaunchTest {

    @Test
    fun `el dock inferior avanza por el ancho del slot`() {
        assertEquals(110f, resolveDockSlotStepPx(false, slotWidthPx = 100f, slotHeightPx = 160f, spacingPx = 10f), 0.001f)
    }

    @Test
    fun `el dock lateral avanza por el alto medido del slot`() {
        assertEquals(170f, resolveDockSlotStepPx(true, slotWidthPx = 100f, slotHeightPx = 160f, spacingPx = 10f), 0.001f)
    }

    @Test
    fun `el dock lateral usa el ancho hasta que el slot se mide`() {
        assertEquals(110f, resolveDockSlotStepPx(true, slotWidthPx = 100f, slotHeightPx = 0f, spacingPx = 10f), 0.001f)
    }

    @Test
    fun `la configuracion de widgets pide permiso de lanzamiento desde Android 14`() {
        assertNull(resolveConfigureLaunchStartMode(33))
        @Suppress("DEPRECATION")
        val allowed = ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
        assertEquals(allowed, resolveConfigureLaunchStartMode(34))
        assertEquals(allowed, resolveConfigureLaunchStartMode(35))
        assertEquals(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE, resolveConfigureLaunchStartMode(36))
    }
}
