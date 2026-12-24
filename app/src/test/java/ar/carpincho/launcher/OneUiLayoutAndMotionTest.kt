/**
 * Qué hace: Pruebas TDD para tokens de movimiento, encabezado colapsable en pantallas bajas, márgenes de tarjetas y modo edición con zoom-out.
 * Cómo se usa: Ejecutar con ./gradlew testDebugUnitTest --tests "*OneUiLayoutAndMotionTest".
 */
package ar.carpincho.launcher

import ar.carpincho.launcher.ui.components.LauncherMotionTokens
import ar.carpincho.launcher.ui.components.resolveEditJiggleDegrees
import ar.carpincho.launcher.ui.home.computeEditModePageScale
import ar.carpincho.launcher.ui.settings.resolveSettingsHorizontalPaddingDp
import ar.carpincho.launcher.ui.settings.shouldUseLargeSettingsHeader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OneUiLayoutAndMotionTest {

    @Test
    fun `shouldUseLargeSettingsHeader se desactiva en altura compacta y se activa en altura normal`() {
        assertFalse(shouldUseLargeSettingsHeader(windowHeightDp = 400))
        assertFalse(shouldUseLargeSettingsHeader(windowHeightDp = 479))
        assertTrue(shouldUseLargeSettingsHeader(windowHeightDp = 480))
        assertTrue(shouldUseLargeSettingsHeader(windowHeightDp = 900))
    }

    @Test
    fun `resolveSettingsHorizontalPaddingDp usa 16dp en compacto y 24dp en expandido`() {
        assertEquals(16, resolveSettingsHorizontalPaddingDp(360))
        assertEquals(16, resolveSettingsHorizontalPaddingDp(599))
        assertEquals(24, resolveSettingsHorizontalPaddingDp(600))
        assertEquals(24, resolveSettingsHorizontalPaddingDp(1280))
    }

    @Test
    fun `resolveEditJiggleDegrees respeta LocalReducedMotion anulando el temblor`() {
        assertEquals(0f, resolveEditJiggleDegrees(isEditMode = true, isCurrentPage = true, isReducedMotion = true, rawAngle = 1.4f), 0.001f)
        assertEquals(1.4f, resolveEditJiggleDegrees(isEditMode = true, isCurrentPage = true, isReducedMotion = false, rawAngle = 1.4f), 0.001f)
        assertEquals(0f, resolveEditJiggleDegrees(isEditMode = false, isCurrentPage = true, isReducedMotion = false, rawAngle = 1.4f), 0.001f)
        assertEquals(0f, resolveEditJiggleDegrees(isEditMode = true, isCurrentPage = false, isReducedMotion = false, rawAngle = 1.4f), 0.001f)
    }

    @Test
    fun `computeEditModePageScale aplica zoom out 0_88f solo en modo edicion`() {
        assertEquals(1f, computeEditModePageScale(isEditMode = false), 0.001f)
        assertEquals(0.88f, computeEditModePageScale(isEditMode = true), 0.001f)
    }

    @Test
    fun `LauncherMotionTokens expone specs consistentes de resorte`() {
        assertTrue(LauncherMotionTokens.FolderSpringDamping > 0f)
        assertTrue(LauncherMotionTokens.EditModeSpringDamping > 0f)
        assertTrue(LauncherMotionTokens.SheetSpringDamping > 0f)
    }
}
