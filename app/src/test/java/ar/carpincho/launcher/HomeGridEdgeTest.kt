/**
 * Qué hace: Pruebas TDD para detección de bordes en HomeGridPage con 1 página y múltiples páginas.
 * Cómo se usa: Ejecutar con ./gradlew testDebugUnitTest.
 */
package ar.carpincho.launcher

import ar.carpincho.launcher.ui.home.DragDropTargetState
import ar.carpincho.launcher.ui.home.EdgeDragAction
import ar.carpincho.launcher.ui.home.computeDragTargetCell
import ar.carpincho.launcher.ui.home.computeEffectiveGridIconSizeDp
import ar.carpincho.launcher.ui.home.resolveDragDropState
import ar.carpincho.launcher.ui.home.resolveEdgeDragAction
import ar.carpincho.launcher.ui.home.isStillWithinStrictLongPressSlop
import ar.carpincho.launcher.ui.home.resolveEditModeLongPressMs
import ar.carpincho.launcher.ui.home.resolveFolderLongPressAction
import ar.carpincho.launcher.ui.home.resolveWidgetLongPressAction
import ar.carpincho.launcher.ui.home.shouldOfferNewPageOnEdgeMove
import ar.carpincho.launcher.ui.home.shouldStartDirectDrag
import ar.carpincho.launcher.ui.home.shouldTriggerHomeVerticalGesture
import ar.carpincho.launcher.widgets.isWidgetLongPressMovedBeyondSlop
import ar.carpincho.launcher.widgets.resolveWidgetLongPressTimeoutMs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeGridEdgeTest {

    @Test
    fun `computeDragTargetCell calcula la celda destino desde la posicion actual del item`() {
        // Grilla 4x5 con step 200x200; item movido previamente a (1, 4) -> baseX=200, baseY=800
        val cell = computeDragTargetCell(
            baseX = 200f,
            baseY = 800f,
            dragDeltaX = 190f,
            dragDeltaY = -210f,
            cellStepXPx = 200f,
            cellStepYPx = 200f,
            columns = 4,
            rows = 5,
            colSpan = 1,
            rowSpan = 1
        )
        assertEquals(2 to 3, cell)
    }

    @Test
    fun `resolveEditModeLongPressMs acota el timeout de plataforma entre 650 y 850 ms`() {
        assertEquals(650L, resolveEditModeLongPressMs(250L))
        assertEquals(700L, resolveEditModeLongPressMs(700L))
        assertEquals(850L, resolveEditModeLongPressMs(1100L))
    }

    @Test
    fun `isStillWithinStrictLongPressSlop rechaza desplazamientos verticales u horizontales mayores al umbral`() {
        assertTrue(isStillWithinStrictLongPressSlop(dx = 2f, dy = -3f, strictSlopPx = 6f))
        assertFalse(isStillWithinStrictLongPressSlop(dx = 0f, dy = -8f, strictSlopPx = 6f))
        assertFalse(isStillWithinStrictLongPressSlop(dx = 7f, dy = 1f, strictSlopPx = 6f))
    }

    @Test
    fun `shouldTriggerHomeVerticalGesture bloquea gestos del home cuando se toca un widget scrolleable`() {
        assertFalse(
            shouldTriggerHomeVerticalGesture(
                isEditMode = false,
                isTouchingScrollableWidget = true,
                alreadyTriggered = false
            )
        )
        assertTrue(
            shouldTriggerHomeVerticalGesture(
                isEditMode = false,
                isTouchingScrollableWidget = false,
                alreadyTriggered = false
            )
        )
    }

    @Test
    fun `computeEffectiveGridIconSizeDp escala altura de etiqueta con fontScale accesible`() {
        val normal = computeEffectiveGridIconSizeDp(
            configuredIconSizeDp = 64,
            cellWidthDp = 80f,
            cellHeightDp = 82f,
            showLabels = true,
            labelGapDp = 4,
            fontScale = 1f
        )
        val largeFont = computeEffectiveGridIconSizeDp(
            configuredIconSizeDp = 64,
            cellWidthDp = 80f,
            cellHeightDp = 82f,
            showLabels = true,
            labelGapDp = 4,
            fontScale = 1.5f
        )
        assertEquals(60f, normal, 0.1f)
        assertEquals(51f, largeFont, 0.1f)
    }

    @Test
    fun `resolveWidgetLongPressAction entra en modo edicion y selecciona el widget si no estaba editando`() {
        val fromNormal = resolveWidgetLongPressAction(isEditMode = false, widgetId = "widget-clima")
        assertTrue(fromNormal.enterEditMode)
        assertEquals("widget-clima", fromNormal.selectedWidgetId)

        val fromEdit = resolveWidgetLongPressAction(isEditMode = true, widgetId = "widget-nativo-7")
        assertFalse(fromEdit.enterEditMode)
        assertEquals("widget-nativo-7", fromEdit.selectedWidgetId)
    }

    @Test
    fun `resolveFolderLongPressAction entra en modo edicion fuera de edicion y cede al drag en modo edicion`() {
        assertTrue(resolveFolderLongPressAction(isEditMode = false))
        assertFalse(resolveFolderLongPressAction(isEditMode = true))
    }

    @Test
    fun `resolveEdgeDragAction ofrece crear pagina en borde derecho cuando no hay pagina siguiente`() {
        assertEquals(
            EdgeDragAction.CREATE_PAGE_NEXT,
            resolveEdgeDragAction(
                globalX = 990f,
                gridWidthPx = 1000f,
                edgeZonePx = 60f,
                canMovePrev = false,
                canMoveNext = false
            )
        )
        assertEquals(
            EdgeDragAction.MOVE_NEXT,
            resolveEdgeDragAction(
                globalX = 990f,
                gridWidthPx = 1000f,
                edgeZonePx = 60f,
                canMovePrev = false,
                canMoveNext = true
            )
        )
        assertEquals(
            EdgeDragAction.NONE,
            resolveEdgeDragAction(
                globalX = 10f,
                gridWidthPx = 1000f,
                edgeZonePx = 60f,
                canMovePrev = false,
                canMoveNext = false
            )
        )
    }

    @Test
    fun `shouldOfferNewPageOnEdgeMove detecta cuando el borde excede las paginas existentes`() {
        assertTrue(shouldOfferNewPageOnEdgeMove(isCyclic = false, pageCount = 1, currentPageIndex = 0, delta = 1))
        assertTrue(shouldOfferNewPageOnEdgeMove(isCyclic = false, pageCount = 3, currentPageIndex = 2, delta = 1))
        assertFalse(shouldOfferNewPageOnEdgeMove(isCyclic = false, pageCount = 3, currentPageIndex = 1, delta = 1))
        assertFalse(shouldOfferNewPageOnEdgeMove(isCyclic = false, pageCount = 3, currentPageIndex = 0, delta = -1))
        assertTrue(shouldOfferNewPageOnEdgeMove(isCyclic = true, pageCount = 1, currentPageIndex = 0, delta = 1))
        assertFalse(shouldOfferNewPageOnEdgeMove(isCyclic = true, pageCount = 3, currentPageIndex = 2, delta = 1))
    }

    @Test
    fun `resolveWidgetLongPressTimeoutMs exige pulsacion mas celosa en widgets`() {
        assertEquals(3000L, resolveWidgetLongPressTimeoutMs(400L))
        assertEquals(3000L, resolveWidgetLongPressTimeoutMs(1500L))
        assertEquals(3200L, resolveWidgetLongPressTimeoutMs(3200L))
        assertEquals(3500L, resolveWidgetLongPressTimeoutMs(5000L))
    }

    @Test
    fun `isWidgetLongPressMovedBeyondSlop cancela por movimiento en rawX aunque x local no cambie`() {
        assertFalse(
            isWidgetLongPressMovedBeyondSlop(
                downX = 100f,
                downY = 100f,
                downRawX = 300f,
                downRawY = 400f,
                currentX = 101f,
                currentY = 101f,
                currentRawX = 302f,
                currentRawY = 401f,
                slopPx = 4f
            )
        )
        // Al hacer swipe horizontal despacio en el pager, un micro-desplazamiento en rawX debe cancelar el longpress
        assertTrue(
            isWidgetLongPressMovedBeyondSlop(
                downX = 100f,
                downY = 100f,
                downRawX = 300f,
                downRawY = 400f,
                currentX = 101f,
                currentY = 100f,
                currentRawX = 306f,
                currentRawY = 400f,
                slopPx = 4f
            )
        )
    }

    @Test
    fun `resolveDragDropState distingue celda valida fusion en carpeta y colision invalida`() {
        val items = listOf(
            ar.carpincho.launcher.domain.model.GridItem.AppItem("a1", "pkg.a/.Main", "pkg.a", col = 0, row = 0),
            ar.carpincho.launcher.domain.model.GridItem.FolderItem("f1", "Carpeta", listOf("pkg.c/.Main"), col = 1, row = 0),
            ar.carpincho.launcher.domain.model.GridItem.NativeWidgetItem("w1", 10, "pkg.w/.Widget", col = 0, row = 1, colSpan = 2, rowSpan = 1)
        )
        assertEquals(
            DragDropTargetState.VALID,
            resolveDragDropState(
                targetBounds = ar.carpincho.launcher.domain.model.CellBounds(2, 0),
                items = items,
                draggingId = "a1",
                isDraggingApp = true,
                cols = 4,
                rows = 5
            )
        )
        assertEquals(
            DragDropTargetState.MERGE_FOLDER,
            resolveDragDropState(
                targetBounds = ar.carpincho.launcher.domain.model.CellBounds(1, 0),
                items = items,
                draggingId = "a1",
                isDraggingApp = true,
                cols = 4,
                rows = 5
            )
        )
        assertEquals(
            DragDropTargetState.COLLISION,
            resolveDragDropState(
                targetBounds = ar.carpincho.launcher.domain.model.CellBounds(0, 1),
                items = items,
                draggingId = "a1",
                isDraggingApp = true,
                cols = 4,
                rows = 5
            )
        )
        assertTrue(shouldStartDirectDrag(dragDistancePx = 12f, touchSlopPx = 8f))
        assertFalse(shouldStartDirectDrag(dragDistancePx = 4f, touchSlopPx = 8f))
    }
}
