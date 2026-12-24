/**
 * Qué hace: Estado observable estable del gesto drag-and-drop y acción de borde dentro de una página de la grilla.
 * Cómo se usa: Recordar con remember(page.id) { HomeDragState() } en HomeGridPage.
 */
package ar.carpincho.launcher.ui.home

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset

@Stable
class HomeDragState {
    var draggingItemId by mutableStateOf<String?>(null)
    var dragDelta by mutableStateOf(Offset.Zero)
    var edgeAction by mutableStateOf(EdgeDragAction.NONE)

    fun begin(itemId: String) {
        draggingItemId = itemId
        dragDelta = Offset.Zero
        edgeAction = EdgeDragAction.NONE
    }

    fun addDelta(delta: Offset) {
        dragDelta += delta
    }

    fun reset() {
        draggingItemId = null
        dragDelta = Offset.Zero
        edgeAction = EdgeDragAction.NONE
    }
}
