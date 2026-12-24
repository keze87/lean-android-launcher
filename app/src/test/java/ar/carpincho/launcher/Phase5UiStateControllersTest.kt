/**
 * Qué hace: Pruebas TDD de la Fase 5 para HomeOverlayState, HomeDragState y el throttling de versión en GlassBackdropState.
 * Cómo se usa: Ejecutar con ./gradlew testDebugUnitTest --tests "*Phase5UiStateControllersTest".
 */
package ar.carpincho.launcher

import androidx.compose.ui.geometry.Offset
import ar.carpincho.launcher.ui.components.GlassBackdropState
import ar.carpincho.launcher.ui.home.EdgeDragAction
import ar.carpincho.launcher.ui.home.HomeDragState
import ar.carpincho.launcher.ui.home.HomeOverlayState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase5UiStateControllersTest {

    @Test
    fun `HomeOverlayState calcula hasAnyOverlayOpen y limpia overlays`() {
        val state = HomeOverlayState()
        assertFalse(state.hasAnyOverlayOpen)

        state.showSearch = true
        assertTrue(state.hasAnyOverlayOpen)

        state.openFolderTarget = "page-1" to "folder-1"
        state.showWidgetPicker = true
        state.dismissAllOverlays()
        assertFalse(state.hasAnyOverlayOpen)
        assertNull(state.openFolderTarget)
        assertFalse(state.showWidgetPicker)

        state.isEditMode = true
        assertTrue(state.hasAnyOverlayOpen)
    }

    @Test
    fun `HomeDragState gestiona ciclo begin update y reset`() {
        val drag = HomeDragState()
        assertNull(drag.draggingItemId)
        assertEquals(Offset.Zero, drag.dragDelta)
        assertEquals(EdgeDragAction.NONE, drag.edgeAction)

        drag.begin("item-1")
        assertEquals("item-1", drag.draggingItemId)

        drag.addDelta(Offset(12f, -4f))
        drag.addDelta(Offset(8f, 10f))
        drag.edgeAction = EdgeDragAction.CREATE_PAGE_NEXT
        assertEquals(Offset(20f, 6f), drag.dragDelta)

        drag.reset()
        assertNull(drag.draggingItemId)
        assertEquals(Offset.Zero, drag.dragDelta)
        assertEquals(EdgeDragAction.NONE, drag.edgeAction)
    }

    @Test
    fun `GlassBackdropState aplica throttle en bumpVersionIfDue`() {
        val backdrop = GlassBackdropState()
        assertEquals(0L, backdrop.version)

        assertTrue(backdrop.bumpVersionIfDue(nowMs = 1_000L, minIntervalMs = 33L))
        assertEquals(1L, backdrop.version)

        assertFalse("No debe invalidar antes del intervalo mínimo", backdrop.bumpVersionIfDue(nowMs = 1_016L, minIntervalMs = 33L))
        assertEquals(1L, backdrop.version)

        assertTrue(backdrop.bumpVersionIfDue(nowMs = 1_040L, minIntervalMs = 33L))
        assertEquals(2L, backdrop.version)
    }
}
