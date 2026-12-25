/**
 * Qué hace: Pruebas TDD de WindowSpec unificado (métricas adaptativas, postura plegable y pantalla externa)
 * y de la regla de dos paneles en Ajustes considerando ancho y alto.
 * Cómo se usa: ./gradlew testDebugUnitTest --tests "ar.carpincho.launcher.WindowLayoutInfoTest".
 */
package ar.carpincho.launcher

import ar.carpincho.launcher.domain.model.FoldBoundsPx
import ar.carpincho.launcher.domain.model.FoldInfo
import ar.carpincho.launcher.domain.model.FoldOrientation
import ar.carpincho.launcher.domain.model.LayoutProfile
import ar.carpincho.launcher.domain.model.WindowSpec
import ar.carpincho.launcher.domain.model.WindowWidthTier
import ar.carpincho.launcher.ui.settings.shouldUseSettingsTwoPane
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WindowLayoutInfoTest {

    @Test
    fun `resolve clasifica ancho expandido, altura compacta, tier y perfil de layout`() {
        val phonePortrait = WindowSpec.resolve(widthDp = 412, heightDp = 915)
        assertFalse(phonePortrait.isExpandedWidth)
        assertFalse(phonePortrait.isCompactHeight)
        assertFalse(phonePortrait.isExternalDisplay)
        assertEquals(WindowWidthTier.COMPACT, phonePortrait.widthTier)
        assertEquals(LayoutProfile.COMPACT_PORTRAIT, phonePortrait.profile)
        assertEquals(412, phonePortrait.maxGridWidthDp)
        assertEquals(412, phonePortrait.dockMaxWidthDp)
        assertEquals(380, phonePortrait.folderMaxWidthDp)
        assertEquals(412, phonePortrait.searchMaxWidthDp)
        assertNull(phonePortrait.fold)

        val phoneLandscape = WindowSpec.resolve(widthDp = 915, heightDp = 412)
        assertTrue(phoneLandscape.isExpandedWidth)
        assertTrue(phoneLandscape.isCompactHeight)
        assertEquals(WindowWidthTier.COMPACT, phoneLandscape.widthTier)
        assertEquals(LayoutProfile.COMPACT_LANDSCAPE, phoneLandscape.profile)

        val mediumTablet = WindowSpec.resolve(widthDp = 768, heightDp = 1024)
        assertEquals(WindowWidthTier.MEDIUM, mediumTablet.widthTier)
        assertEquals(768, mediumTablet.maxGridWidthDp)
        assertEquals(760, mediumTablet.dockMaxWidthDp)
        assertEquals(640, mediumTablet.folderMaxWidthDp)
        assertEquals(720, mediumTablet.searchMaxWidthDp)

        val tabletLandscape = WindowSpec.resolve(widthDp = 1280, heightDp = 800, isExternalDisplay = true)
        assertTrue(tabletLandscape.isExpandedWidth)
        assertFalse(tabletLandscape.isCompactHeight)
        assertTrue(tabletLandscape.isExternalDisplay)
        assertEquals(WindowWidthTier.EXPANDED, tabletLandscape.widthTier)
        assertEquals(1120, tabletLandscape.maxGridWidthDp)
        assertEquals(1120, tabletLandscape.dockMaxWidthDp)
        assertEquals(760, tabletLandscape.folderMaxWidthDp)
        assertEquals(860, tabletLandscape.searchMaxWidthDp)
        assertEquals(LayoutProfile.EXPANDED_LANDSCAPE, tabletLandscape.profile)
    }

    @Test
    fun `ventana ancha pero de altura compacta no usa dos paneles en Ajustes`() {
        val wideShortExternal = WindowSpec.resolve(widthDp = 1024, heightDp = 440)
        assertFalse(shouldUseSettingsTwoPane(wideShortExternal))

        val narrowTall = WindowSpec.resolve(widthDp = 768, heightDp = 1024)
        assertFalse(shouldUseSettingsTwoPane(narrowTall))

        val boundaryTwoPane = WindowSpec.resolve(widthDp = 840, heightDp = 480)
        assertTrue(shouldUseSettingsTwoPane(boundaryTwoPane))

        val expandedTablet = WindowSpec.resolve(widthDp = 1280, heightDp = 800)
        assertTrue(shouldUseSettingsTwoPane(expandedTablet))
    }

    @Test
    fun `conserva la informacion de bisagra separadora opcional y expone helpers de orientacion`() {
        val verticalFold = FoldInfo(
            orientation = FoldOrientation.VERTICAL,
            isSeparating = true,
            boundsPx = FoldBoundsPx(left = 900, top = 0, right = 924, bottom = 1800)
        )
        val bookSpec = WindowSpec.resolve(widthDp = 700, heightDp = 760, density = 2f, fold = verticalFold)
        assertEquals(verticalFold, bookSpec.fold)
        assertEquals(2f, bookSpec.density, 0.0001f)
        assertTrue(bookSpec.hasVerticalFold)
        assertFalse(bookSpec.hasHorizontalFold)
        assertEquals(LayoutProfile.EXPANDED_PORTRAIT, bookSpec.profile)

        val horizontalFold = FoldInfo(
            orientation = FoldOrientation.HORIZONTAL,
            isSeparating = true,
            boundsPx = FoldBoundsPx(left = 0, top = 800, right = 1400, bottom = 840)
        )
        val tabletopSpec = WindowSpec.resolve(widthDp = 700, heightDp = 820, density = 2f, fold = horizontalFold)
        assertFalse(tabletopSpec.hasVerticalFold)
        assertTrue(tabletopSpec.hasHorizontalFold)
    }

    @Test
    fun `foldable libro de 700 a 820dp con bisagra vertical activa dos paneles en Ajustes`() {
        val verticalFold = FoldInfo(
            orientation = FoldOrientation.VERTICAL,
            isSeparating = true,
            boundsPx = FoldBoundsPx(left = 700, top = 0, right = 740, bottom = 1800)
        )
        val bookFoldable = WindowSpec.resolve(widthDp = 720, heightDp = 780, density = 2f, fold = verticalFold)
        assertTrue(shouldUseSettingsTwoPane(bookFoldable))

        // Si es altura compacta, sigue en single-pane
        val shortBook = WindowSpec.resolve(widthDp = 720, heightDp = 420, density = 2f, fold = verticalFold)
        assertFalse(shouldUseSettingsTwoPane(shortBook))

        // Sin bisagra vertical y < 840dp sigue en single-pane
        val flatMedium = WindowSpec.resolve(widthDp = 720, heightDp = 780, density = 2f, fold = null)
        assertFalse(shouldUseSettingsTwoPane(flatMedium))
    }
}
