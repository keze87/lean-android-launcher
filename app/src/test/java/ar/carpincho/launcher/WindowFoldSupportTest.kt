/**
 * Qué hace: Pruebas TDD del mapeo de FoldingFeature a FoldInfo y del cálculo de áreas seguras para bisagras verticales y horizontales.
 * Cómo se usa: ./gradlew testDebugUnitTest --tests "ar.carpincho.launcher.WindowFoldSupportTest".
 */
package ar.carpincho.launcher

import ar.carpincho.launcher.domain.model.FoldBoundsPx
import ar.carpincho.launcher.domain.model.FoldInfo
import ar.carpincho.launcher.domain.model.FoldOrientation
import ar.carpincho.launcher.ui.components.SettingsTwoPaneMetrics
import ar.carpincho.launcher.ui.components.mapSeparatingFold
import ar.carpincho.launcher.ui.components.resolveHorizontalFoldSplitDp
import ar.carpincho.launcher.ui.components.resolveSettingsPaneLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WindowFoldSupportTest {

    @Test
    fun `mapSeparatingFold ignora bisagras planas no separadoras`() {
        val flat = mapSeparatingFold(
            isVertical = true,
            isSeparating = false,
            isHalfOpened = false,
            left = 900,
            top = 0,
            right = 900,
            bottom = 1800
        )
        assertNull(flat)
    }

    @Test
    fun `mapSeparatingFold mapea postura libro y tabletop`() {
        val book = mapSeparatingFold(
            isVertical = true,
            isSeparating = true,
            isHalfOpened = true,
            left = 900,
            top = 0,
            right = 948,
            bottom = 1800
        )
        assertNotNull(book)
        assertEquals(FoldOrientation.VERTICAL, book!!.orientation)
        assertTrue(book.isSeparating)
        assertEquals(FoldBoundsPx(900, 0, 948, 1800), book.boundsPx)

        val tabletop = mapSeparatingFold(
            isVertical = false,
            isSeparating = false,
            isHalfOpened = true,
            left = 0,
            top = 880,
            right = 1800,
            bottom = 920
        )
        assertNotNull(tabletop)
        assertEquals(FoldOrientation.HORIZONTAL, tabletop!!.orientation)
        assertTrue(tabletop.isSeparating)
    }

    @Test
    fun `resolveSettingsPaneLayout alinea sidebar con bisagra vertical y respeta gap`() {
        val noFold = resolveSettingsPaneLayout(windowWidthDp = 1280, fold = null, density = 2f)
        assertEquals(SettingsTwoPaneMetrics(sidebarWidthDp = 320, hingeGapDp = 0), noFold)

        val bookFold = FoldInfo(
            orientation = FoldOrientation.VERTICAL,
            isSeparating = true,
            boundsPx = FoldBoundsPx(left = 880, top = 0, right = 928, bottom = 1800)
        )
        val bookMetrics = resolveSettingsPaneLayout(windowWidthDp = 900, fold = bookFold, density = 2f)
        assertEquals(440, bookMetrics.sidebarWidthDp)
        assertEquals(24, bookMetrics.hingeGapDp)

        // Bisagra horizontal no altera el ancho del sidebar
        val tabletopFold = FoldInfo(
            orientation = FoldOrientation.HORIZONTAL,
            isSeparating = true,
            boundsPx = FoldBoundsPx(left = 0, top = 800, right = 1800, bottom = 840)
        )
        val tabletopMetrics = resolveSettingsPaneLayout(windowWidthDp = 900, fold = tabletopFold, density = 2f)
        assertEquals(SettingsTwoPaneMetrics(sidebarWidthDp = 320, hingeGapDp = 0), tabletopMetrics)
    }

    @Test
    fun `resolveSettingsPaneLayout acota sidebar cuando el espacio restante es estrecho`() {
        val rightEdgeFold = FoldInfo(
            orientation = FoldOrientation.VERTICAL,
            isSeparating = true,
            boundsPx = FoldBoundsPx(left = 1400, top = 0, right = 1440, bottom = 1800)
        )
        val clamped = resolveSettingsPaneLayout(
            windowWidthDp = 840,
            fold = rightEdgeFold,
            density = 2f,
            minSidebarDp = 280,
            minDetailDp = 360
        )
        assertEquals(460, clamped.sidebarWidthDp)
        assertEquals(20, clamped.hingeGapDp)
    }

    @Test
    fun `resolveHorizontalFoldSplitDp devuelve inicio y alto de bisagra solo en horizontal`() {
        val vertical = FoldInfo(
            orientation = FoldOrientation.VERTICAL,
            isSeparating = true,
            boundsPx = FoldBoundsPx(left = 900, top = 0, right = 940, bottom = 1800)
        )
        assertNull(resolveHorizontalFoldSplitDp(vertical, density = 2f))

        val horizontal = FoldInfo(
            orientation = FoldOrientation.HORIZONTAL,
            isSeparating = true,
            boundsPx = FoldBoundsPx(left = 0, top = 800, right = 1800, bottom = 848)
        )
        assertEquals(400 to 24, resolveHorizontalFoldSplitDp(horizontal, density = 2f))
    }

    @Test
    fun `resolveSafeOverlayBounds evita partir dialogos en bisagra vertical y respeta el anchor`() {
        val vertical = FoldInfo(
            orientation = FoldOrientation.VERTICAL,
            isSeparating = true,
            boundsPx = FoldBoundsPx(left = 700, top = 0, right = 740, bottom = 1800)
        )
        // Sin anchor -> panel derecho
        val defaultPane = ar.carpincho.launcher.ui.components.resolveSafeOverlayBounds(
            viewportWidthDp = 720f,
            fold = vertical,
            density = 2f
        )
        assertEquals(370f, defaultPane.startPaddingDp, 0.1f)
        assertEquals(0f, defaultPane.endPaddingDp, 0.1f)
        assertEquals(350f, defaultPane.maxWidthDp, 0.1f)

        // Con anchor a la izquierda -> panel izquierdo
        val leftPane = ar.carpincho.launcher.ui.components.resolveSafeOverlayBounds(
            viewportWidthDp = 720f,
            fold = vertical,
            density = 2f,
            anchorCenterXDp = 150f
        )
        assertEquals(0f, leftPane.startPaddingDp, 0.1f)
        assertEquals(370f, leftPane.endPaddingDp, 0.1f)
        assertEquals(350f, leftPane.maxWidthDp, 0.1f)

        // Sin bisagra vertical -> pantalla completa
        val noFold = ar.carpincho.launcher.ui.components.resolveSafeOverlayBounds(
            viewportWidthDp = 720f,
            fold = null,
            density = 2f
        )
        assertEquals(0f, noFold.startPaddingDp, 0.1f)
        assertEquals(0f, noFold.endPaddingDp, 0.1f)
        assertEquals(720f, noFold.maxWidthDp, 0.1f)
    }

    @Test
    fun `resolveGridItemBaseXPx desplaza solo la segunda mitad cuando hay bisagra vertical`() {
        val gap = ar.carpincho.launcher.ui.home.resolveVerticalFoldGapPx(
            fold = FoldInfo(
                orientation = FoldOrientation.VERTICAL,
                isSeparating = true,
                boundsPx = FoldBoundsPx(left = 600, top = 0, right = 648, bottom = 1800)
            ),
            gridWidthPx = 1248f,
            columns = 6
        )
        assertEquals(48f, gap, 0.1f)
        assertEquals(200f, ar.carpincho.launcher.ui.home.resolveGridItemBaseXPx(col = 2, cellStepXPx = 100f, columns = 6, hingeGapPx = gap), 0.1f)
        assertEquals(348f, ar.carpincho.launcher.ui.home.resolveGridItemBaseXPx(col = 3, cellStepXPx = 100f, columns = 6, hingeGapPx = gap), 0.1f)
    }
}
