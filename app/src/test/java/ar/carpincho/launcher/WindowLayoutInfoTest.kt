/**
 * Qué hace: Pruebas TDD de WindowLayoutInfo y de la regla de dos paneles en Ajustes considerando ancho y alto.
 * Cómo se usa: ./gradlew testDebugUnitTest --tests "ar.carpincho.launcher.WindowLayoutInfoTest".
 */
package ar.carpincho.launcher

import ar.carpincho.launcher.domain.model.FoldBoundsPx
import ar.carpincho.launcher.domain.model.FoldInfo
import ar.carpincho.launcher.domain.model.FoldOrientation
import ar.carpincho.launcher.domain.model.LayoutProfile
import ar.carpincho.launcher.domain.model.WindowLayoutInfo
import ar.carpincho.launcher.ui.settings.shouldUseSettingsTwoPane
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WindowLayoutInfoTest {

    @Test
    fun `resolve clasifica ancho expandido, altura compacta y perfil de layout`() {
        val phonePortrait = WindowLayoutInfo.resolve(widthDp = 412, heightDp = 915)
        assertFalse(phonePortrait.isExpandedWidth)
        assertFalse(phonePortrait.isCompactHeight)
        assertEquals(LayoutProfile.COMPACT_PORTRAIT, phonePortrait.layoutProfile)
        assertNull(phonePortrait.separatingFold)

        val phoneLandscape = WindowLayoutInfo.resolve(widthDp = 915, heightDp = 412)
        assertTrue(phoneLandscape.isExpandedWidth)
        assertTrue(phoneLandscape.isCompactHeight)
        assertEquals(LayoutProfile.COMPACT_LANDSCAPE, phoneLandscape.layoutProfile)

        val tabletLandscape = WindowLayoutInfo.resolve(widthDp = 1280, heightDp = 800)
        assertTrue(tabletLandscape.isExpandedWidth)
        assertFalse(tabletLandscape.isCompactHeight)
        assertEquals(LayoutProfile.EXPANDED_LANDSCAPE, tabletLandscape.layoutProfile)
    }

    @Test
    fun `ventana ancha pero de altura compacta no usa dos paneles en Ajustes`() {
        val wideShortExternal = WindowLayoutInfo.resolve(widthDp = 1024, heightDp = 440)
        assertFalse(shouldUseSettingsTwoPane(wideShortExternal))

        val narrowTall = WindowLayoutInfo.resolve(widthDp = 768, heightDp = 1024)
        assertFalse(shouldUseSettingsTwoPane(narrowTall))

        val boundaryTwoPane = WindowLayoutInfo.resolve(widthDp = 840, heightDp = 480)
        assertTrue(shouldUseSettingsTwoPane(boundaryTwoPane))

        val expandedTablet = WindowLayoutInfo.resolve(widthDp = 1280, heightDp = 800)
        assertTrue(shouldUseSettingsTwoPane(expandedTablet))
    }

    @Test
    fun `conserva la informacion de bisagra separadora opcional`() {
        val fold = FoldInfo(
            orientation = FoldOrientation.VERTICAL,
            isSeparating = true,
            boundsPx = FoldBoundsPx(left = 900, top = 0, right = 924, bottom = 1800)
        )
        val info = WindowLayoutInfo.resolve(widthDp = 700, heightDp = 760, separatingFold = fold)
        assertEquals(fold, info.separatingFold)
        assertEquals(LayoutProfile.EXPANDED_PORTRAIT, info.layoutProfile)
    }
}
