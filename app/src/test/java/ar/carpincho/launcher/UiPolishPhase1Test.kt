/**
 * Qué hace: Pruebas TDD de Fase 1 para modo edición de widgets/carpetas, contraste en fondos claros y menú contextual útil.
 * Cómo se usa: Ejecutar con ./gradlew testDebugUnitTest --tests "*UiPolishPhase1Test".
 */
package ar.carpincho.launcher

import androidx.compose.ui.graphics.Color
import ar.carpincho.launcher.domain.model.AppearanceConfig
import ar.carpincho.launcher.domain.model.SurfaceStyle
import ar.carpincho.launcher.ui.components.resolveAppContextMenuShowsOpenRow
import ar.carpincho.launcher.ui.components.resolveAppContextMenuShowsQuickPlacementActions
import ar.carpincho.launcher.ui.components.resolveFolderTileContrastSpec
import ar.carpincho.launcher.ui.components.resolveLabelHaloAlpha
import ar.carpincho.launcher.ui.home.computeEditModeWidgetContentScale
import ar.carpincho.launcher.ui.home.shouldShowWidgetCornerBadges
import ar.carpincho.launcher.ui.home.shouldShowFolderEditBadge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UiPolishPhase1Test {

    @Test
    fun `modo edicion mantiene escala 1 en widgets y mueve acciones a la barra flotante sin badges en esquinas`() {
        assertEquals(1.0f, computeEditModeWidgetContentScale(isEditMode = false), 0.001f)
        assertEquals(1.0f, computeEditModeWidgetContentScale(isEditMode = true), 0.001f)
        assertFalse(shouldShowWidgetCornerBadges())
    }

    @Test
    fun `carpetas en grilla muestran badge de edicion solo en modo edicion`() {
        assertFalse(shouldShowFolderEditBadge(isEditMode = false))
        assertTrue(shouldShowFolderEditBadge(isEditMode = true))
    }

    @Test
    fun `resolveFolderTileContrastSpec refuerza opacidad y borde visible sobre fondos claros como nieve`() {
        val standardLight = resolveFolderTileContrastSpec(
            appearance = AppearanceConfig(surfaceStyle = SurfaceStyle.STANDARD),
            isDarkTheme = false,
            isLightWallpaper = true,
            baseCoreAlpha = 0.44f
        )
        assertTrue("En Estándar sobre fondo claro la carpeta debe tener opacidad sólida (>= 0.62)", standardLight.effectiveCoreAlpha >= 0.62f)
        assertTrue("Debe tener borde de 1dp visible", standardLight.borderWidthDp >= 1f)
        assertTrue("Sobre nieve debe usar borde oscuro sutil", standardLight.borderColor.red < 0.2f)

        val liquidLight = resolveFolderTileContrastSpec(
            appearance = AppearanceConfig(surfaceStyle = SurfaceStyle.LIQUID_CRYSTAL, folderOpacityPercent = 82),
            isDarkTheme = false,
            isLightWallpaper = true,
            baseCoreAlpha = 0.34f
        )
        assertTrue("Cristal líquido sobre fondo claro debe reforzar opacidad sin empastar ($liquidLight)", liquidLight.effectiveCoreAlpha in 0.50f..0.64f)
        assertTrue("Debe incluir borde exterior de 1dp para definir el squircle", liquidLight.borderWidthDp >= 1f)
    }

    @Test
    fun `resolveLabelHaloAlpha agrega halo oscuro solo a etiquetas claras y escala con shadowAlpha`() {
        val onSnow = resolveLabelHaloAlpha(textColor = Color.White, shadowAlpha = 0.92f)
        val onDark = resolveLabelHaloAlpha(textColor = Color.White, shadowAlpha = 0.58f)
        val darkLabelInSearch = resolveLabelHaloAlpha(textColor = Color(0xFF1B1917), shadowAlpha = 0.92f)

        assertTrue("Sobre nieve debe aplicar halo oscuro legible", onSnow >= 0.42f)
        assertTrue("En fondos oscuros el halo debe ser mucho más sutil", onDark < onSnow)
        assertEquals("Las etiquetas oscuras (buscador/carpetas claras) no llevan halo negro", 0f, darkLabelInSearch, 0.001f)
    }

    @Test
    fun `menu contextual omite Abrir aplicacion redundante y ofrece fijar o mover en modo rapido`() {
        assertFalse(resolveAppContextMenuShowsOpenRow())
        assertTrue(resolveAppContextMenuShowsQuickPlacementActions())
    }
}
