/**
 * Qué hace: Helpers puros de métricas de celda, drag & drop, navegación por teclado y edición de widgets para HomeGridPage.
 * Cómo se usa: Consumidos desde HomeGridPage, WidgetEditChrome y pruebas unitarias en JVM.
 */
package ar.carpincho.launcher.ui.home

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import ar.carpincho.launcher.domain.model.CellBounds
import ar.carpincho.launcher.domain.model.FoldInfo
import ar.carpincho.launcher.domain.model.FoldOrientation
import ar.carpincho.launcher.domain.model.GridItem
import ar.carpincho.launcher.domain.model.InstalledApp
import ar.carpincho.launcher.ui.components.FolderAnchorBoundsPx
import kotlin.math.abs
import kotlin.math.roundToInt

private const val GRID_LABEL_HEIGHT_DP = 18f

data class WidgetLongPressAction(
    val enterEditMode: Boolean,
    val selectedWidgetId: String
)

/**
 * Resuelve si una pulsación larga sobre un widget debe activar el modo edición además de seleccionarlo.
 */
fun resolveWidgetLongPressAction(
    isEditMode: Boolean,
    widgetId: String
): WidgetLongPressAction = WidgetLongPressAction(
    enterEditMode = !isEditMode,
    selectedWidgetId = widgetId
)

/**
 * Resuelve si una pulsación larga sobre una carpeta de la grilla debe activar el modo edición.
 */
fun resolveFolderLongPressAction(isEditMode: Boolean): Boolean = !isEditMode

/**
 * Ubica la barra de edición siempre sobre/arriba del widget: encima si hay lugar arriba, o sobre el borde superior en fila 0.
 */
internal fun resolveWidgetToolbarOffsetY(
    widgetY: Int,
    barHeightPx: Int,
    gapPx: Int
): Int = if (widgetY >= barHeightPx + gapPx) {
    widgetY - barHeightPx - gapPx
} else {
    (widgetY + gapPx / 2).coerceAtLeast(0)
}

/**
 * Centra horizontalmente la barra de edición respecto al widget sin salirse de los bordes de la grilla.
 */
internal fun resolveWidgetToolbarOffsetX(
    widgetX: Int,
    widgetWidthPx: Int,
    barWidthPx: Int,
    gridWidthPx: Int
): Int {
    val maxX = (gridWidthPx - barWidthPx).coerceAtLeast(0)
    return (widgetX + (widgetWidthPx - barWidthPx) / 2).coerceIn(0, maxX)
}

/**
 * Indica si las carpetas en grilla deben mostrar el badge de menú/edición en modo edición.
 */
internal fun shouldShowFolderEditBadge(isEditMode: Boolean): Boolean = isEditMode

/**
 * Ajusta el tiempo de pulsación larga para entrar al modo edición exigiendo una espera sostenida (650–850 ms).
 */
fun resolveEditModeLongPressMs(platformTimeoutMs: Long): Long =
    platformTimeoutMs.coerceIn(650L, 850L)

/**
 * Verifica que el dedo permanezca quieto dentro del umbral estricto antes de disparar long press.
 */
fun isStillWithinStrictLongPressSlop(dx: Float, dy: Float, strictSlopPx: Float): Boolean =
    (dx * dx + dy * dy) <= (strictSlopPx * strictSlopPx)

data class GridCellMetrics(
    val cellWidthDp: Float,
    val cellHeightDp: Float,
    val hGapDp: Float,
    val vGapDp: Float
)

@Immutable
data class HomeGridCallbacks(
    val onEnterEditMode: () -> Unit,
    val onExitEditMode: () -> Unit = {},
    val onLaunchApp: (InstalledApp) -> Unit,
    val onAppQuickMenu: ((InstalledApp, GridItem.AppItem) -> Unit)? = null,
    val onAppLongPress: (InstalledApp, GridItem.AppItem) -> Unit,
    val onOpenFolder: (GridItem.FolderItem, FolderAnchorBoundsPx?) -> Unit,
    val onFolderEditMenu: ((GridItem.FolderItem, FolderAnchorBoundsPx?) -> Unit)? = null,
    val onOpenWeatherDetail: () -> Unit,
    val onSelectWidgetForResize: (String?) -> Unit,
    val onResizeWidget: (String, CellBounds) -> Boolean,
    val onConfigureWidget: (GridItem.NativeWidgetItem) -> Unit = {},
    val onConfigureWeatherWidget: () -> Unit = {},
    val onMoveItem: (String, Int, Int) -> Unit,
    val onMoveItemToPageDelta: (String, Int) -> Unit,
    val onNavigatePageDelta: (Int) -> Unit = {},
    val onMergeIntoFolder: (String, String) -> Unit,
    val onDropAppIntoFolder: (String, String) -> Unit,
    val onRemoveItem: (String) -> Unit,
    val onDraggingChanged: (Boolean) -> Unit = {},
    val onGridItemFocused: (String) -> Unit = {},
    val onCaptureAppMenuAnchor: (FolderAnchorBoundsPx?) -> Unit = {},
    val isPointOverDock: (Offset) -> Boolean = { false },
    val onDockDropHoverChanged: (Boolean) -> Unit = {},
    val onDropItemToDock: ((String) -> Boolean)? = null
)

/**
 * Calcula ancho/alto de celda y espaciados garantizando que la grilla nunca desborde el espacio disponible.
 */
fun computeGridCellMetrics(
    maxWidthDp: Float,
    maxHeightDp: Float,
    columns: Int,
    rows: Int,
    desiredHGapDp: Float,
    desiredVGapDp: Float
): GridCellMetrics {
    val safeCols = columns.coerceAtLeast(1)
    val safeRows = rows.coerceAtLeast(1)
    val safeW = maxWidthDp.coerceAtLeast(1f)
    val safeH = maxHeightDp.coerceAtLeast(1f)

    val hGap = if (safeCols <= 1) 0f else {
        val maxGapForMinCells = ((safeW - safeCols * 36f) / (safeCols - 1)).coerceAtLeast(0f)
        desiredHGapDp.coerceAtLeast(0f).coerceAtMost(maxGapForMinCells)
    }
    val vGap = if (safeRows <= 1) 0f else {
        val maxGapForMinCells = ((safeH - safeRows * 40f) / (safeRows - 1)).coerceAtLeast(0f)
        desiredVGapDp.coerceAtLeast(0f).coerceAtMost(maxGapForMinCells)
    }
    val cellW = ((safeW - hGap * (safeCols - 1)) / safeCols).coerceAtLeast(1f)
    val cellH = ((safeH - vGap * (safeRows - 1)) / safeRows).coerceAtLeast(1f)
    return GridCellMetrics(cellWidthDp = cellW, cellHeightDp = cellH, hGapDp = hGap, vGapDp = vGap)
}

/**
 * Calcula el tamaño efectivo del ícono en la grilla evitando desbordes cuando las celdas son más chicas que el valor configurado.
 */
fun computeEffectiveGridIconSizeDp(
    configuredIconSizeDp: Int,
    cellWidthDp: Float,
    cellHeightDp: Float,
    showLabels: Boolean,
    labelGapDp: Int,
    fontScale: Float = 1f
): Float {
    val scaledLabelHeight = GRID_LABEL_HEIGHT_DP * fontScale.coerceAtLeast(1f)
    val maxHeightForIcon = if (showLabels) {
        val availableAfterLabel = cellHeightDp - scaledLabelHeight
        val effectiveGap = labelGapDp.coerceAtLeast(0).toFloat().coerceAtMost((availableAfterLabel - 20f).coerceAtLeast(0f))
        availableAfterLabel - effectiveGap
    } else {
        cellHeightDp
    }
    val minIcon = if (showLabels && fontScale > 1.2f) 18f else 24f
    val maxAllowed = minOf(cellWidthDp, maxHeightForIcon).coerceAtLeast(minIcon)
    return configuredIconSizeDp.toFloat().coerceIn(minIcon, maxAllowed)
}

enum class DragDropTargetState {
    VALID,
    MERGE_FOLDER,
    COLLISION
}

internal fun resolveDragDropState(
    targetBounds: CellBounds,
    items: List<GridItem>,
    draggingId: String?,
    isDraggingApp: Boolean,
    cols: Int,
    rows: Int
): DragDropTargetState {
    if (targetBounds.col < 0 || targetBounds.row < 0 ||
        targetBounds.col + targetBounds.colSpan > cols ||
        targetBounds.row + targetBounds.rowSpan > rows
    ) {
        return DragDropTargetState.COLLISION
    }
    val colliding = items.filter { it.id != draggingId && it.bounds.intersects(targetBounds) }
    if (colliding.isEmpty()) return DragDropTargetState.VALID
    if (isDraggingApp &&
        targetBounds.colSpan == 1 &&
        targetBounds.rowSpan == 1 &&
        colliding.size == 1 &&
        (colliding[0] is GridItem.AppItem || colliding[0] is GridItem.FolderItem)
    ) {
        return DragDropTargetState.MERGE_FOLDER
    }
    return DragDropTargetState.COLLISION
}

internal fun shouldStartDirectDrag(dragDistancePx: Float, touchSlopPx: Float): Boolean =
    dragDistancePx >= touchSlopPx.coerceAtLeast(1f)

enum class EdgeDragAction {
    NONE,
    MOVE_PREV,
    MOVE_NEXT,
    CREATE_PAGE_NEXT
}

/**
 * Resuelve la acción de borde al arrastrar un ítem: mover a página vecina u ofrecer crear página nueva al final.
 */
fun resolveEdgeDragAction(
    globalX: Float,
    gridWidthPx: Float,
    edgeZonePx: Float,
    canMovePrev: Boolean,
    canMoveNext: Boolean,
    canCreatePageNext: Boolean = !canMoveNext
): EdgeDragAction = when {
    canMovePrev && globalX < edgeZonePx -> EdgeDragAction.MOVE_PREV
    canMoveNext && globalX > gridWidthPx - edgeZonePx -> EdgeDragAction.MOVE_NEXT
    !canMoveNext && canCreatePageNext && globalX > gridWidthPx - edgeZonePx -> EdgeDragAction.CREATE_PAGE_NEXT
    else -> EdgeDragAction.NONE
}

internal enum class WidgetResizeEdge { TOP, BOTTOM, LEFT, RIGHT }

internal fun computeEdgeResizeBounds(
    edge: WidgetResizeEdge,
    startBounds: CellBounds,
    dragDeltaX: Float,
    dragDeltaY: Float,
    cellStepXPx: Float,
    cellStepYPx: Float,
    minColSpan: Int,
    maxColSpan: Int,
    minRowSpan: Int,
    maxRowSpan: Int,
    cols: Int,
    rows: Int
): CellBounds {
    val safeStepX = cellStepXPx.coerceAtLeast(1f)
    val safeStepY = cellStepYPx.coerceAtLeast(1f)
    val safeMinCol = minColSpan.coerceIn(1, cols)
    val safeMaxCol = maxColSpan.coerceIn(safeMinCol, cols)
    val safeMinRow = minRowSpan.coerceIn(1, rows)
    val safeMaxRow = maxRowSpan.coerceIn(safeMinRow, rows)

    return when (edge) {
        WidgetResizeEdge.RIGHT -> {
            val deltaCols = (dragDeltaX / safeStepX).roundToInt()
            val maxAllowedSpan = (cols - startBounds.col).coerceAtMost(safeMaxCol).coerceAtLeast(safeMinCol)
            val nextColSpan = (startBounds.colSpan + deltaCols).coerceIn(safeMinCol, maxAllowedSpan)
            startBounds.copy(colSpan = nextColSpan)
        }
        WidgetResizeEdge.LEFT -> {
            val deltaCols = (dragDeltaX / safeStepX).roundToInt()
            val rightEdge = startBounds.col + startBounds.colSpan
            val maxAllowedSpan = rightEdge.coerceAtMost(safeMaxCol).coerceAtLeast(safeMinCol)
            val nextColSpan = (startBounds.colSpan - deltaCols).coerceIn(safeMinCol, maxAllowedSpan)
            val nextCol = (rightEdge - nextColSpan).coerceIn(0, cols - nextColSpan)
            startBounds.copy(col = nextCol, colSpan = nextColSpan)
        }
        WidgetResizeEdge.BOTTOM -> {
            val deltaRows = (dragDeltaY / safeStepY).roundToInt()
            val maxAllowedSpan = (rows - startBounds.row).coerceAtMost(safeMaxRow).coerceAtLeast(safeMinRow)
            val nextRowSpan = (startBounds.rowSpan + deltaRows).coerceIn(safeMinRow, maxAllowedSpan)
            startBounds.copy(rowSpan = nextRowSpan)
        }
        WidgetResizeEdge.TOP -> {
            val deltaRows = (dragDeltaY / safeStepY).roundToInt()
            val bottomEdge = startBounds.row + startBounds.rowSpan
            val maxAllowedSpan = bottomEdge.coerceAtMost(safeMaxRow).coerceAtLeast(safeMinRow)
            val nextRowSpan = (startBounds.rowSpan - deltaRows).coerceIn(safeMinRow, maxAllowedSpan)
            val nextRow = (bottomEdge - nextRowSpan).coerceIn(0, rows - nextRowSpan)
            startBounds.copy(row = nextRow, rowSpan = nextRowSpan)
        }
    }
}

internal fun computeDragTargetCell(
    baseX: Float,
    baseY: Float,
    dragDeltaX: Float,
    dragDeltaY: Float,
    cellStepXPx: Float,
    cellStepYPx: Float,
    columns: Int,
    rows: Int,
    colSpan: Int,
    rowSpan: Int
): Pair<Int, Int> {
    val safeStepX = cellStepXPx.coerceAtLeast(1f)
    val safeStepY = cellStepYPx.coerceAtLeast(1f)
    val targetCol = ((baseX + dragDeltaX) / safeStepX)
        .roundToInt()
        .coerceIn(0, (columns - colSpan).coerceAtLeast(0))
    val targetRow = ((baseY + dragDeltaY) / safeStepY)
        .roundToInt()
        .coerceIn(0, (rows - rowSpan).coerceAtLeast(0))
    return targetCol to targetRow
}

/**
 * Calcula el espacio horizontal en píxeles a insertar en medio de la grilla cuando hay una bisagra vertical
 * separadora que cae dentro de la ventana y hay al menos 2 columnas.
 */
fun resolveVerticalFoldGapPx(
    fold: FoldInfo?,
    gridWidthPx: Float,
    columns: Int,
    gridLeftInRootPx: Float = 0f
): Float {
    if (fold == null || fold.orientation != FoldOrientation.VERTICAL || columns < 2 || gridWidthPx <= 0f) {
        return 0f
    }
    val foldWidth = (fold.boundsPx.right - fold.boundsPx.left).toFloat()
    if (foldWidth <= 0f) return 0f
    val gridRight = gridLeftInRootPx + gridWidthPx
    val intersects = fold.boundsPx.right > gridLeftInRootPx && fold.boundsPx.left < gridRight
    return if (intersects) foldWidth.coerceAtMost(gridWidthPx * 0.25f) else 0f
}

/**
 * Devuelve la coordenada X base de una columna desplazando la segunda mitad si existe bisagra vertical.
 */
fun resolveGridItemBaseXPx(
    col: Int,
    cellStepXPx: Float,
    columns: Int,
    hingeGapPx: Float
): Float {
    val base = cellStepXPx * col
    return if (hingeGapPx > 0f && columns >= 2 && col >= columns / 2) base + hingeGapPx else base
}

enum class GridNavDirection {
    UP,
    DOWN,
    LEFT,
    RIGHT
}

internal sealed interface GridDropOutcome {
    data object None : GridDropOutcome
    data class DropIntoFolder(val sourceAppId: String, val targetFolderId: String) : GridDropOutcome
    data class MergeIntoFolder(val sourceAppId: String, val targetAppId: String) : GridDropOutcome
    data class MoveItem(val itemId: String, val targetCol: Int, val targetRow: Int) : GridDropOutcome
}

internal fun resolveGridDirectionKey(key: Key): GridNavDirection? = when (key) {
    Key.DirectionUp -> GridNavDirection.UP
    Key.DirectionDown -> GridNavDirection.DOWN
    Key.DirectionLeft -> GridNavDirection.LEFT
    Key.DirectionRight -> GridNavDirection.RIGHT
    else -> null
}

internal fun resolveGridDropOutcome(
    item: GridItem,
    dest: Pair<Int, Int>?,
    pageItems: List<GridItem>
): GridDropOutcome {
    if (dest == null || (dest.first == item.col && dest.second == item.row)) {
        return GridDropOutcome.None
    }
    val targetFolder = pageItems.firstOrNull {
        it is GridItem.FolderItem && it.id != item.id && it.col == dest.first && it.row == dest.second
    }
    val targetApp = pageItems.firstOrNull {
        it is GridItem.AppItem && it.id != item.id && it.col == dest.first && it.row == dest.second
    }
    return when {
        item is GridItem.AppItem && targetFolder != null -> GridDropOutcome.DropIntoFolder(item.id, targetFolder.id)
        item is GridItem.AppItem && targetApp != null -> GridDropOutcome.MergeIntoFolder(item.id, targetApp.id)
        else -> GridDropOutcome.MoveItem(item.id, dest.first, dest.second)
    }
}

/**
 * Encuentra el índice del elemento más cercano en la dirección solicitada sobre la grilla espacial.
 */
fun findNextGridItemIndex(
    items: List<GridItem>,
    currentItemId: String,
    direction: GridNavDirection
): Int {
    val current = items.firstOrNull { it.id == currentItemId } ?: return -1
    val currentCenterX = current.col + current.colSpan / 2f
    val currentCenterY = current.row + current.rowSpan / 2f
    var bestIdx = -1
    var bestScore = Float.MAX_VALUE
    for ((idx, candidate) in items.withIndex()) {
        if (candidate.id == currentItemId) continue
        val dx = (candidate.col + candidate.colSpan / 2f) - currentCenterX
        val dy = (candidate.row + candidate.rowSpan / 2f) - currentCenterY
        val matchesDirection = when (direction) {
            GridNavDirection.LEFT -> dx < -0.01f
            GridNavDirection.RIGHT -> dx > 0.01f
            GridNavDirection.UP -> dy < -0.01f
            GridNavDirection.DOWN -> dy > 0.01f
        }
        if (!matchesDirection) continue
        val primaryDist = when (direction) {
            GridNavDirection.LEFT, GridNavDirection.RIGHT -> abs(dx)
            GridNavDirection.UP, GridNavDirection.DOWN -> abs(dy)
        }
        val secondaryDist = when (direction) {
            GridNavDirection.LEFT, GridNavDirection.RIGHT -> abs(dy)
            GridNavDirection.UP, GridNavDirection.DOWN -> abs(dx)
        }
        val score = primaryDist * 100f + secondaryDist
        if (score < bestScore) {
            bestScore = score
            bestIdx = idx
        }
    }
    return bestIdx
}
