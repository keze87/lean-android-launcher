/**
 * Qué hace: Renderiza una página de la cuadrícula adaptativa con apps, carpetas, widgets nativos,
 * drag-and-drop optimizado con derivedStateOf y redimensionamiento.
 * Cómo se usa: Invocar desde LauncherRoot dentro del HorizontalPager cíclico o vista dual.
 */
package ar.carpincho.launcher.ui.home

import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.res.stringResource
import ar.carpincho.launcher.R

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import ar.carpincho.launcher.ui.components.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import ar.carpincho.launcher.data.apps.IconLoadPriority
import ar.carpincho.launcher.data.apps.IconLoader
import ar.carpincho.launcher.domain.grid.GridEngine
import ar.carpincho.launcher.domain.model.AppSortMode
import ar.carpincho.launcher.domain.model.AppearanceConfig
import ar.carpincho.launcher.domain.model.AdaptiveWindowMetrics
import ar.carpincho.launcher.domain.model.CellBounds
import ar.carpincho.launcher.domain.model.GridConfig
import ar.carpincho.launcher.domain.model.GridItem
import ar.carpincho.launcher.domain.model.HomePageModel
import ar.carpincho.launcher.domain.model.IconShape
import ar.carpincho.launcher.domain.model.InstalledApp
import ar.carpincho.launcher.domain.model.WeatherState
import ar.carpincho.launcher.domain.model.WeatherWidgetConfig
import ar.carpincho.launcher.ui.components.AppIconTile
import ar.carpincho.launcher.ui.components.BuiltInWeatherClockWidget
import ar.carpincho.launcher.ui.components.FolderAnchorBoundsPx
import ar.carpincho.launcher.ui.components.FolderIconTile
import ar.carpincho.launcher.ui.components.LocalReducedMotion
import ar.carpincho.launcher.ui.components.onSecondaryClick
import ar.carpincho.launcher.ui.components.resolveEditJiggleDegrees
import ar.carpincho.launcher.ui.components.strictTapOrLongPress
import ar.carpincho.launcher.ui.theme.LocalWallpaperPalette
import ar.carpincho.launcher.ui.theme.WallpaperColorExtractor
import ar.carpincho.launcher.ui.components.NativeWidgetContainer
import ar.carpincho.launcher.widgets.WidgetHostBridge
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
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
 * Mantiene el contenido interno del widget a escala 1.0f en modo edición (las acciones viven en la barra flotante).
 */
internal fun computeEditModeWidgetContentScale(isEditMode: Boolean): Float = 1.0f

/**
 * Las acciones de configurar y quitar widget viven en la barra flotante y no sobre las esquinas del widget.
 */
internal fun shouldShowWidgetCornerBadges(): Boolean = false

/**
 * Orden fijo de controles en la barra flotante de edición de widgets:
 * primero Quitar, luego Configurar (si aplica), y finalmente Ancho y Alto.
 */
internal fun resolveWidgetToolbarOrder(canConfigure: Boolean): List<String> = buildList {
    add("delete")
    if (canConfigure) add("configure")
    add("width")
    add("height")
}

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

val LocalAllowNativeWidgets = compositionLocalOf { true }

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeGridPage(
    page: HomePageModel,
    gridConfig: GridConfig,
    appsByKey: ImmutableMap<String, InstalledApp>,
    iconCache: IconLoader,
    iconShape: IconShape,
    useThemedIcons: Boolean,
    appearance: AppearanceConfig = AppearanceConfig(),
    weather: WeatherState,
    weatherConfig: WeatherWidgetConfig,
    isForegroundFlow: StateFlow<Boolean>,
    isCurrentPage: Boolean = true,
    isEditMode: Boolean,
    selectedWidgetId: String?,
    widgetController: WidgetHostBridge,
    callbacks: HomeGridCallbacks,
    canDragToPrevPage: Boolean = false,
    canDragToNextPage: Boolean = false,
    sortMode: AppSortMode = AppSortMode.MANUAL,
    appLaunchCounts: ImmutableMap<String, Int> = persistentMapOf(),
    restoreFocusItemId: String? = null,
    restoreFocusTrigger: Int = 0,
    labelFontSp: Float = 12f,
    modifier: Modifier = Modifier
) {
    val onEnterEditMode = callbacks.onEnterEditMode
    val onExitEditMode = callbacks.onExitEditMode
    val onLaunchApp = callbacks.onLaunchApp
    val onAppQuickMenu = callbacks.onAppQuickMenu
    val onAppLongPress = callbacks.onAppLongPress
    val onOpenFolder = callbacks.onOpenFolder
    val onFolderEditMenu = callbacks.onFolderEditMenu
    val onOpenWeatherDetail = callbacks.onOpenWeatherDetail
    val onSelectWidgetForResize = callbacks.onSelectWidgetForResize
    val onResizeWidget = callbacks.onResizeWidget
    val onConfigureWidget = callbacks.onConfigureWidget
    val onConfigureWeatherWidget = callbacks.onConfigureWeatherWidget
    val onMoveItem = callbacks.onMoveItem
    val onMoveItemToPageDelta = callbacks.onMoveItemToPageDelta
    val onNavigatePageDelta = callbacks.onNavigatePageDelta
    val onMergeIntoFolder = callbacks.onMergeIntoFolder
    val onDropAppIntoFolder = callbacks.onDropAppIntoFolder
    val onRemoveItem = callbacks.onRemoveItem
    val onDraggingChanged = callbacks.onDraggingChanged
    val onGridItemFocused = callbacks.onGridItemFocused
    val onCaptureAppMenuAnchor = callbacks.onCaptureAppMenuAnchor
    val isPointOverDock = callbacks.isPointOverDock
    val onDockDropHoverChanged = callbacks.onDockDropHoverChanged
    val onDropItemToDock = callbacks.onDropItemToDock
    val cfg = remember(gridConfig) { gridConfig.normalized() }
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val editInteractionSource = remember { MutableInteractionSource() }
    val reducedMotion = LocalReducedMotion.current

    val jiggleAngleState: State<Float>? = if (isEditMode && isCurrentPage && !reducedMotion) {
        val transition = rememberInfiniteTransition(label = "editJiggle")
        transition.animateFloat(
            initialValue = -1.4f,
            targetValue = 1.4f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 140, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "jiggleDeg"
        )
    } else {
        null
    }

    val currentPageItems by rememberUpdatedState(page.items)
    val currentIsEditMode by rememberUpdatedState(isEditMode)

    var draggingItemId by remember(page.id) { mutableStateOf<String?>(null) }
    var dragDelta by remember(page.id) { mutableStateOf(Offset.Zero) }
    var edgeAction by remember(page.id) { mutableStateOf(EdgeDragAction.NONE) }

    LaunchedEffect(isEditMode) {
        if (!isEditMode) {
            draggingItemId = null
            dragDelta = Offset.Zero
            edgeAction = EdgeDragAction.NONE
            onDraggingChanged(false)
        }
    }

    LaunchedEffect(draggingItemId) {
        onDraggingChanged(draggingItemId != null)
    }

    DisposableEffect(page.id) {
        onDispose { onDraggingChanged(false) }
    }

    // Si mantenemos un ítem en el borde durante el drag, lo transferimos a la página vecina u ofrecemos crear una nueva
    LaunchedEffect(draggingItemId, edgeAction) {
        val activeId = draggingItemId ?: return@LaunchedEffect
        val action = edgeAction
        if (action == EdgeDragAction.NONE) return@LaunchedEffect
        delay(450L)
        draggingItemId = null
        dragDelta = Offset.Zero
        edgeAction = EdgeDragAction.NONE
        val delta = when (action) {
            EdgeDragAction.MOVE_PREV -> -1
            EdgeDragAction.MOVE_NEXT, EdgeDragAction.CREATE_PAGE_NEXT -> 1
            EdgeDragAction.NONE -> 0
        }
        if (delta != 0) onMoveItemToPageDelta(activeId, delta)
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = cfg.marginHorizontalDp.dp, vertical = cfg.marginVerticalDp.dp)
            .then(
                if (isEditMode) {
                    Modifier.clickable(
                        indication = null,
                        interactionSource = editInteractionSource
                    ) {
                        if (selectedWidgetId != null) {
                            onSelectWidgetForResize(null)
                        } else {
                            onExitEditMode()
                        }
                    }
                } else {
                    Modifier
                }
            ),
        contentAlignment = Alignment.TopCenter
    ) {
        val windowMetrics = AdaptiveWindowMetrics.resolve(maxWidth.value.toInt(), maxHeight.value.toInt())
        val notificationCounts by ar.carpincho.launcher.data.notifications.NotificationBadgeStore.counts.collectAsStateWithLifecycle()
        val boundedMaxWidth = minOf(maxWidth, windowMetrics.maxGridWidthDp.dp)
        val cellMetrics = computeGridCellMetrics(
            maxWidthDp = boundedMaxWidth.value,
            maxHeightDp = maxHeight.value,
            columns = cfg.columns,
            rows = cfg.rows,
            desiredHGapDp = cfg.horizontalSpacingDp.toFloat(),
            desiredVGapDp = cfg.verticalSpacingDp.toFloat()
        )
        val hGap = cellMetrics.hGapDp.dp
        val vGap = cellMetrics.vGapDp.dp
        val cellWidth = cellMetrics.cellWidthDp.dp
        val cellHeight = cellMetrics.cellHeightDp.dp
        val effectiveIconSize = computeEffectiveGridIconSizeDp(
            configuredIconSizeDp = cfg.iconSizeDp,
            cellWidthDp = cellWidth.value,
            cellHeightDp = cellHeight.value,
            showLabels = cfg.showLabels,
            labelGapDp = cfg.iconLabelGapDp,
            fontScale = density.fontScale
        ).dp

        val cellStepXPx = with(density) { (cellWidth + hGap).toPx() }
        val cellStepYPx = with(density) { (cellHeight + vGap).toPx() }
        val gridWidthPx = with(density) { boundedMaxWidth.toPx() }
        val edgeZoneDp = if (maxWidth.value >= 900f) 48.dp else 28.dp
        val edgeZonePx = with(density) { edgeZoneDp.toPx() }
        val itemFocusRequesters = remember(page.id) { HashMap<String, FocusRequester>() }
        fun handleGridDirection(itemId: String, dir: GridNavDirection): Boolean {
            val nextIdx = findNextGridItemIndex(currentPageItems, itemId, dir)
            if (nextIdx >= 0) {
                val targetId = currentPageItems[nextIdx].id
                itemFocusRequesters[targetId]?.let { req ->
                    try {
                        req.requestFocus()
                    } catch (_: Throwable) {}
                }
                return true
            }
            if (dir == GridNavDirection.LEFT && canDragToPrevPage) {
                onNavigatePageDelta(-1)
                return true
            }
            if (dir == GridNavDirection.RIGHT && canDragToNextPage) {
                onNavigatePageDelta(1)
                return true
            }
            return false
        }

        LaunchedEffect(restoreFocusTrigger, restoreFocusItemId, isCurrentPage) {
            if (isCurrentPage && restoreFocusTrigger > 0 && restoreFocusItemId != null) {
                itemFocusRequesters[restoreFocusItemId]?.let { req ->
                    try {
                        req.requestFocus()
                    } catch (_: Throwable) {}
                }
            }
        }

        // Solo recomponemos el recuadro de destino cuando el arrastre cruza a otra celda lógica
        val hoverCellState = remember(page.id, cfg.columns, cfg.rows, cellStepXPx, cellStepYPx) {
            derivedStateOf {
                val activeId = draggingItemId ?: return@derivedStateOf null
                val dragged = currentPageItems.firstOrNull { it.id == activeId } ?: return@derivedStateOf null
                val baseX = cellStepXPx * dragged.col
                val baseY = cellStepYPx * dragged.row
                computeDragTargetCell(
                    baseX = baseX,
                    baseY = baseY,
                    dragDeltaX = dragDelta.x,
                    dragDeltaY = dragDelta.y,
                    cellStepXPx = cellStepXPx,
                    cellStepYPx = cellStepYPx,
                    columns = cfg.columns,
                    rows = cfg.rows,
                    colSpan = dragged.colSpan,
                    rowSpan = dragged.rowSpan
                )
            }
        }
        val hoverCell by hoverCellState

        val gridMaxHeight = maxHeight
        Box(
            modifier = Modifier
                .width(boundedMaxWidth)
                .fillMaxHeight()
                .then(
                    if (!isEditMode) {
                        // Exigimos una pulsación larga y quieta solo sobre espacio vacío (nunca sobre apps o widgets)
                        Modifier.pointerInput(page.id, cfg.columns, cfg.rows, cellStepXPx, cellStepYPx) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val downPos = down.position
                                val downCol = (downPos.x / cellStepXPx).toInt().coerceIn(0, cfg.columns - 1)
                                val downRow = (downPos.y / cellStepYPx).toInt().coerceIn(0, cfg.rows - 1)
                                if (GridEngine.hasCollision(CellBounds(downCol, downRow, 1, 1), currentPageItems)) {
                                    return@awaitEachGesture
                                }
                                val slop = minOf(viewConfiguration.touchSlop, with(density) { 4.dp.toPx() })
                                val longPressMs = resolveEditModeLongPressMs(viewConfiguration.longPressTimeoutMillis)
                                val cancelled = withTimeoutOrNull(longPressMs) {
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        if (event.changes.size > 1 ||
                                            event.changes.any {
                                                val delta = it.position - downPos
                                                !it.pressed ||
                                                    it.isConsumed ||
                                                    !isStillWithinStrictLongPressSlop(delta.x, delta.y, slop)
                                            }
                                        ) {
                                            return@withTimeoutOrNull true
                                        }
                                    }
                                    @Suppress("UNREACHABLE_CODE")
                                    false
                                }
                                if (cancelled == null) {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onEnterEditMode()
                                }
                            }
                        }
                    } else {
                        Modifier
                    }
                )
        ) {
            // Indicador de borde al arrastrar hacia otra página o para ofrecer una nueva pantalla
            if (draggingItemId != null && edgeAction != EdgeDragAction.NONE) {
                if (edgeAction == EdgeDragAction.CREATE_PAGE_NEXT) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.94f),
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = stringResource(R.string.home_new_page_desc),
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = stringResource(R.string.home_new_page_short),
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .align(if (edgeAction == EdgeDragAction.MOVE_PREV) Alignment.CenterStart else Alignment.CenterEnd)
                            .size(width = 8.dp, height = gridMaxHeight * 0.65f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.72f))
                    )
                }
            }

            // Indicador visual de celda destino durante drag-and-drop
            hoverCell?.let { (hc, hr) ->
                val latestItems = currentPageItems
                val dragged = latestItems.firstOrNull { it.id == draggingItemId }
                val spanC = dragged?.colSpan ?: 1
                val spanR = dragged?.rowSpan ?: 1
                val previewW = cellWidth * spanC + hGap * (spanC - 1)
                val previewH = cellHeight * spanR + vGap * (spanR - 1)
                val targetState = resolveDragDropState(
                    targetBounds = CellBounds(hc, hr, spanC, spanR),
                    items = latestItems,
                    draggingId = draggingItemId,
                    isDraggingApp = dragged is GridItem.AppItem,
                    cols = cfg.columns,
                    rows = cfg.rows
                )
                val borderColor = when (targetState) {
                    DragDropTargetState.VALID -> MaterialTheme.colorScheme.primary
                    DragDropTargetState.MERGE_FOLDER -> MaterialTheme.colorScheme.tertiary
                    DragDropTargetState.COLLISION -> MaterialTheme.colorScheme.error
                }

                Box(
                    modifier = Modifier
                        .offset(x = (cellWidth + hGap) * hc, y = (cellHeight + vGap) * hr)
                        .size(previewW, previewH)
                        .clip(RoundedCornerShape(18.dp))
                        .background(borderColor.copy(alpha = 0.22f))
                        .border(2.dp, borderColor, RoundedCornerShape(18.dp))
                )
            }

            // Renderizado de cada elemento en su posición exacta de cuadrícula con key estable
            val zonePalette = LocalWallpaperPalette.current
            val iconPriority = if (isCurrentPage) IconLoadPriority.VISIBLE_HOME else IconLoadPriority.ADJACENT_PAGE
            val draggedItem = draggingItemId?.let { activeId ->
                currentPageItems.firstOrNull { it.id == activeId }
            }
            for (item in page.items) {
                key(item.id) {
                    DisposableEffect(item.id) {
                        onDispose { itemFocusRequesters.remove(item.id) }
                    }
                    val isDragging = draggingItemId == item.id
                    val itemWidth = cellWidth * item.colSpan + hGap * (item.colSpan - 1)
                    val itemHeight = cellHeight * item.rowSpan + vGap * (item.rowSpan - 1)
                    val baseX = cellStepXPx * item.col
                    val baseY = cellStepYPx * item.row
                    val baseXInt = baseX.roundToInt()
                    val baseYInt = baseY.roundToInt()

                    val isSelectedWidget = selectedWidgetId == item.id
                    val jiggleSign = remember(item.id) { if (item.id.hashCode() % 2 == 0) 1f else -1f }
                    val isFolderMergeTarget = draggedItem is GridItem.AppItem &&
                        (item is GridItem.AppItem || item is GridItem.FolderItem) &&
                        item.id != draggedItem.id &&
                        hoverCell?.let { (hc, hr) -> item.col == hc && item.row == hr } == true
                    val targetScale by animateFloatAsState(
                        targetValue = when {
                            isDragging -> 1.07f
                            isFolderMergeTarget -> 1.12f
                            else -> 1f
                        },
                        animationSpec = tween(durationMillis = 120),
                        label = "gridItemScale"
                    )

                    Box(
                        modifier = Modifier
                            .zIndex(if (isDragging || isSelectedWidget) 10f else 1f)
                            .offset {
                                // Leemos dragDelta en fase de layout para evitar recomponer toda la página al arrastrar
                                if (isDragging) {
                                    IntOffset(baseXInt + dragDelta.x.roundToInt(), baseYInt + dragDelta.y.roundToInt())
                                } else {
                                    IntOffset(baseXInt, baseYInt)
                                }
                            }
                            .graphicsLayer {
                                scaleX = targetScale
                                scaleY = targetScale
                                rotationZ = if (!isDragging && !isFolderMergeTarget && (item is GridItem.AppItem || item is GridItem.FolderItem)) {
                                    resolveEditJiggleDegrees(
                                        isEditMode = isEditMode,
                                        isCurrentPage = isCurrentPage,
                                        isReducedMotion = reducedMotion,
                                        rawAngle = (jiggleAngleState?.value ?: 0f) * jiggleSign
                                    )
                                } else {
                                    0f
                                }
                            }
                            .size(itemWidth, itemHeight)
                            .let { baseMod ->
                                val isDockEligible = item is GridItem.AppItem || item is GridItem.FolderItem
                                var itemOriginInRoot by remember(item.id) { mutableStateOf(Offset.Zero) }
                                var lastDragPointerInRoot by remember(item.id) { mutableStateOf<Offset?>(null) }
                                baseMod
                                    .onGloballyPositioned { coords -> itemOriginInRoot = coords.positionInRoot() }
                                    .then(
                                        if (isEditMode) {
                                            Modifier.pointerInput(
                                                item.id,
                                                item.col,
                                                item.row,
                                                item.colSpan,
                                                item.rowSpan,
                                                cfg.columns,
                                                cfg.rows,
                                                cellStepXPx,
                                                cellStepYPx,
                                                gridWidthPx,
                                                canDragToPrevPage,
                                                canDragToNextPage
                                            ) {
                                                detectDragGestures(
                                                    onDragStart = { startOffset ->
                                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                        draggingItemId = item.id
                                                        dragDelta = Offset.Zero
                                                        edgeAction = EdgeDragAction.NONE
                                                        lastDragPointerInRoot = itemOriginInRoot + startOffset
                                                    },
                                                    onDrag = { change, amount ->
                                                        if (draggingItemId != item.id) return@detectDragGestures
                                                        change.consume()
                                                        dragDelta += amount
                                                        val pointerInRoot = itemOriginInRoot + change.position
                                                        lastDragPointerInRoot = pointerInRoot
                                                        val overDock = isDockEligible && isPointOverDock(pointerInRoot)
                                                        onDockDropHoverChanged(overDock)
                                                        val globalX = baseX + dragDelta.x + change.position.x
                                                        edgeAction = if (overDock) {
                                                            EdgeDragAction.NONE
                                                        } else {
                                                            resolveEdgeDragAction(
                                                                globalX = globalX,
                                                                gridWidthPx = gridWidthPx,
                                                                edgeZonePx = edgeZonePx,
                                                                canMovePrev = canDragToPrevPage,
                                                                canMoveNext = canDragToNextPage
                                                            )
                                                        }
                                                    },
                                                    onDragEnd = {
                                                        onDockDropHoverChanged(false)
                                                        val dropPointer = lastDragPointerInRoot
                                                        if (draggingItemId == item.id &&
                                                            isDockEligible &&
                                                            dropPointer != null &&
                                                            isPointOverDock(dropPointer) &&
                                                            onDropItemToDock?.invoke(item.id) == true
                                                        ) {
                                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                            draggingItemId = null
                                                            dragDelta = Offset.Zero
                                                            edgeAction = EdgeDragAction.NONE
                                                            lastDragPointerInRoot = null
                                                            return@detectDragGestures
                                                        }
                                                        if (draggingItemId == item.id && edgeAction == EdgeDragAction.CREATE_PAGE_NEXT) {
                                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                            draggingItemId = null
                                                            dragDelta = Offset.Zero
                                                            edgeAction = EdgeDragAction.NONE
                                                            lastDragPointerInRoot = null
                                                            onMoveItemToPageDelta(item.id, 1)
                                                            return@detectDragGestures
                                                        }
                                                        val dest = hoverCellState.value
                                                        val latestItems = currentPageItems
                                                        if (draggingItemId == item.id && dest != null && (dest.first != item.col || dest.second != item.row)) {
                                                            val targetFolder = latestItems.firstOrNull {
                                                                it is GridItem.FolderItem &&
                                                                        it.id != item.id &&
                                                                        it.col == dest.first &&
                                                                        it.row == dest.second
                                                            }
                                                            val targetApp = latestItems.firstOrNull {
                                                                it is GridItem.AppItem &&
                                                                        it.id != item.id &&
                                                                        it.col == dest.first &&
                                                                        it.row == dest.second
                                                            }
                                                            when {
                                                                item is GridItem.AppItem && targetFolder != null -> {
                                                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                                    onDropAppIntoFolder(item.id, targetFolder.id)
                                                                }

                                                                item is GridItem.AppItem && targetApp != null -> {
                                                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                                    onMergeIntoFolder(item.id, targetApp.id)
                                                                }

                                                                else -> {
                                                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                                    onMoveItem(item.id, dest.first, dest.second)
                                                                }
                                                            }
                                                        }
                                                        draggingItemId = null
                                                        dragDelta = Offset.Zero
                                                        edgeAction = EdgeDragAction.NONE
                                                        lastDragPointerInRoot = null
                                                    },
                                                    onDragCancel = {
                                                        onDockDropHoverChanged(false)
                                                        draggingItemId = null
                                                        dragDelta = Offset.Zero
                                                        edgeAction = EdgeDragAction.NONE
                                                        lastDragPointerInRoot = null
                                                    }
                                                )
                                            }
                                        } else if (isDockEligible) {
                                            Modifier.pointerInput(
                                                item.id,
                                                item.col,
                                                item.row,
                                                cfg.columns,
                                                cfg.rows,
                                                cellStepXPx,
                                                cellStepYPx,
                                                gridWidthPx,
                                                canDragToPrevPage,
                                                canDragToNextPage
                                            ) {
                                                var directDragStarted = false
                                                detectDragGesturesAfterLongPress(
                                                    onDragStart = { startOffset ->
                                                        directDragStarted = false
                                                        dragDelta = Offset.Zero
                                                        edgeAction = EdgeDragAction.NONE
                                                        lastDragPointerInRoot = itemOriginInRoot + startOffset
                                                    },
                                                    onDrag = { change, amount ->
                                                        change.consume()
                                                        dragDelta += amount
                                                        val pointerInRoot = itemOriginInRoot + change.position
                                                        lastDragPointerInRoot = pointerInRoot
                                                        if (!directDragStarted && shouldStartDirectDrag(dragDelta.getDistance(), viewConfiguration.touchSlop)) {
                                                            directDragStarted = true
                                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                            onEnterEditMode()
                                                            draggingItemId = item.id
                                                        }
                                                        if (directDragStarted && draggingItemId == item.id) {
                                                            val overDock = isPointOverDock(pointerInRoot)
                                                            onDockDropHoverChanged(overDock)
                                                            val globalX = baseX + dragDelta.x + change.position.x
                                                            edgeAction = if (overDock) {
                                                                EdgeDragAction.NONE
                                                            } else {
                                                                resolveEdgeDragAction(
                                                                    globalX = globalX,
                                                                    gridWidthPx = gridWidthPx,
                                                                    edgeZonePx = edgeZonePx,
                                                                    canMovePrev = canDragToPrevPage,
                                                                    canMoveNext = canDragToNextPage
                                                                )
                                                            }
                                                        }
                                                    },
                                                    onDragEnd = {
                                                        onDockDropHoverChanged(false)
                                                        val dropPointer = lastDragPointerInRoot
                                                        if (directDragStarted && draggingItemId == item.id) {
                                                            if (dropPointer != null &&
                                                                isPointOverDock(dropPointer) &&
                                                                onDropItemToDock?.invoke(item.id) == true
                                                            ) {
                                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                                draggingItemId = null
                                                                dragDelta = Offset.Zero
                                                                edgeAction = EdgeDragAction.NONE
                                                                directDragStarted = false
                                                                lastDragPointerInRoot = null
                                                                return@detectDragGesturesAfterLongPress
                                                            }
                                                            if (edgeAction == EdgeDragAction.CREATE_PAGE_NEXT) {
                                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                                draggingItemId = null
                                                                dragDelta = Offset.Zero
                                                                edgeAction = EdgeDragAction.NONE
                                                                directDragStarted = false
                                                                lastDragPointerInRoot = null
                                                                onMoveItemToPageDelta(item.id, 1)
                                                                return@detectDragGesturesAfterLongPress
                                                            }
                                                            val dest = hoverCellState.value
                                                            val latestItems = currentPageItems
                                                            if (dest != null && (dest.first != item.col || dest.second != item.row)) {
                                                                val targetFolder = latestItems.firstOrNull {
                                                                    it is GridItem.FolderItem && it.id != item.id && it.col == dest.first && it.row == dest.second
                                                                }
                                                                val targetApp = latestItems.firstOrNull {
                                                                    it is GridItem.AppItem && it.id != item.id && it.col == dest.first && it.row == dest.second
                                                                }
                                                                when {
                                                                    item is GridItem.AppItem && targetFolder != null -> {
                                                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                                        onDropAppIntoFolder(item.id, targetFolder.id)
                                                                    }
                                                                    item is GridItem.AppItem && targetApp != null -> {
                                                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                                        onMergeIntoFolder(item.id, targetApp.id)
                                                                    }
                                                                    else -> {
                                                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                                        onMoveItem(item.id, dest.first, dest.second)
                                                                    }
                                                                }
                                                            }
                                                        }
                                                        draggingItemId = null
                                                        dragDelta = Offset.Zero
                                                        edgeAction = EdgeDragAction.NONE
                                                        directDragStarted = false
                                                        lastDragPointerInRoot = null
                                                    },
                                                    onDragCancel = {
                                                        onDockDropHoverChanged(false)
                                                        draggingItemId = null
                                                        dragDelta = Offset.Zero
                                                        edgeAction = EdgeDragAction.NONE
                                                        directDragStarted = false
                                                        lastDragPointerInRoot = null
                                                    }
                                                )
                                            }
                                        } else {
                                            Modifier
                                        }
                                    )
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        val zoneShadowAlpha = zonePalette?.let {
                            WallpaperColorExtractor.adaptiveTextShadowAlpha(it.luminanceForRow(item.row, cfg.rows))
                        } ?: 0.75f
                        when (item) {
                            is GridItem.AppItem -> {
                                val app = appsByKey[item.componentKey]
                                val displayLabel = app?.label ?: item.packageName
                                val itemFocusRequester = remember(item.id) {
                                    itemFocusRequesters.getOrPut(item.id) { FocusRequester() }
                                }
                                var isFocused by remember(item.id) { mutableStateOf(false) }
                                Box(contentAlignment = Alignment.TopEnd) {
                                    val tileHoverSource = remember { MutableInteractionSource() }
                                    val isTileHovered by tileHoverSource.collectIsHoveredAsState()
                                    val appAnchorHolder = remember(item.id) { arrayOfNulls<FolderAnchorBoundsPx>(1) }
                                    AppIconTile(
                                        componentKey = item.componentKey,
                                        label = displayLabel,
                                        iconCache = iconCache,
                                        iconShape = iconShape,
                                        useThemedIcons = useThemedIcons,
                                        iconSize = effectiveIconSize,
                                        labelGap = cfg.iconLabelGapDp.dp,
                                        showLabel = cfg.showLabels,
                                        shadowAlpha = zoneShadowAlpha,
                                        labelFontSp = labelFontSp,
                                        priority = iconPriority,
                                        modifier = Modifier
                                            .onGloballyPositioned { coords ->
                                                val r = coords.boundsInRoot()
                                                appAnchorHolder[0] = FolderAnchorBoundsPx(
                                                    left = r.left,
                                                    top = r.top,
                                                    right = r.right,
                                                    bottom = r.bottom
                                                )
                                            }
                                            .hoverable(tileHoverSource)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(
                                                if (isTileHovered) Color.White.copy(alpha = 0.14f) else Color.Transparent
                                            )
                                            .focusRequester(itemFocusRequester)
                                            .onFocusChanged {
                                                isFocused = it.isFocused
                                                if (it.isFocused) onGridItemFocused(item.id)
                                            }
                                            .focusable()
                                            .onPreviewKeyEvent { keyEvent ->
                                                if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                                val dir = when (keyEvent.key) {
                                                    Key.DirectionUp -> GridNavDirection.UP
                                                    Key.DirectionDown -> GridNavDirection.DOWN
                                                    Key.DirectionLeft -> GridNavDirection.LEFT
                                                    Key.DirectionRight -> GridNavDirection.RIGHT
                                                    else -> null
                                                }
                                                if (dir != null) {
                                                    return@onPreviewKeyEvent handleGridDirection(item.id, dir)
                                                }
                                                if (keyEvent.key == Key.Enter || keyEvent.key == Key.NumPadEnter || keyEvent.key == Key.DirectionCenter || keyEvent.key == Key.Spacebar) {
                                                    if (isEditMode) {
                                                        if (app != null) {
                                                            onCaptureAppMenuAnchor(appAnchorHolder[0])
                                                            onAppLongPress(app, item)
                                                        }
                                                    } else if (app != null) {
                                                        onLaunchApp(app)
                                                    }
                                                    return@onPreviewKeyEvent true
                                                }
                                                if (keyEvent.key == Key.Menu && app != null) {
                                                    onCaptureAppMenuAnchor(appAnchorHolder[0])
                                                    if (!isEditMode && onAppQuickMenu != null) {
                                                        onAppQuickMenu(app, item)
                                                    } else {
                                                        onAppLongPress(app, item)
                                                    }
                                                    return@onPreviewKeyEvent true
                                                }
                                                false
                                            }
                                            .then(
                                                if (isFocused) {
                                                    Modifier.border(
                                                        BorderStroke(2.dp, MaterialTheme.colorScheme.primary),
                                                        RoundedCornerShape(14.dp)
                                                    )
                                                } else {
                                                    Modifier
                                                }
                                            )
                                            .semantics {
                                                customActions = listOfNotNull(
                                                    app?.let {
                                                        CustomAccessibilityAction("Opciones de $displayLabel") {
                                                            onAppLongPress(it, item)
                                                            true
                                                        }
                                                    },
                                                    if (canDragToPrevPage) {
                                                        CustomAccessibilityAction("Mover a página anterior") {
                                                            onMoveItemToPageDelta(item.id, -1)
                                                            true
                                                        }
                                                    } else null,
                                                    if (canDragToNextPage) {
                                                        CustomAccessibilityAction("Mover a página siguiente") {
                                                            onMoveItemToPageDelta(item.id, 1)
                                                            true
                                                        }
                                                    } else null
                                                )
                                            }
                                            .then(
                                                if (app != null) {
                                                    Modifier.onSecondaryClick(item.id) {
                                                        onCaptureAppMenuAnchor(appAnchorHolder[0])
                                                        if (!isEditMode && onAppQuickMenu != null) {
                                                            onAppQuickMenu(app, item)
                                                        } else {
                                                            onAppLongPress(app, item)
                                                        }
                                                    }
                                                } else {
                                                    Modifier
                                                }
                                            )
                                            .combinedClickable(
                                                onClickLabel = if (isEditMode) "Opciones de $displayLabel" else "Abrir $displayLabel",
                                                onClick = {
                                                    if (isEditMode) {
                                                        if (app != null) {
                                                            onCaptureAppMenuAnchor(appAnchorHolder[0])
                                                            onAppLongPress(app, item)
                                                        }
                                                    } else if (app != null) {
                                                        onLaunchApp(app)
                                                    }
                                                },
                                                onLongClickLabel = if (isEditMode) null else "Atajos y opciones",
                                                onLongClick = {
                                                    if (!isEditMode && app != null && onAppQuickMenu != null) {
                                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                        onCaptureAppMenuAnchor(appAnchorHolder[0])
                                                        onAppQuickMenu(app, item)
                                                    }
                                                }
                                            )
                                    )
                                    if (isEditMode && app != null) {
                                        Box(
                                            modifier = Modifier
                                                .size(48.dp)
                                                .clickable { onAppLongPress(app, item) },
                                            contentAlignment = Alignment.TopEnd
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(22.dp)
                                                    .clip(CircleShape)
                                                    .background(MaterialTheme.colorScheme.secondaryContainer),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.MoreHoriz,
                                                    contentDescription = stringResource(R.string.home_item_options_desc, displayLabel),
                                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                            }
                                        }
                                    } else if (appearance.showNotificationBadges && !isEditMode) {
                                        ar.carpincho.launcher.ui.components.NotificationBadgeDot(
                                            count = ar.carpincho.launcher.domain.model.NotificationBadgeHelper.countForComponentKey(
                                                notificationCounts,
                                                item.componentKey
                                            )
                                        )
                                    }
                                }
                            }

                            is GridItem.FolderItem -> {
                                val anchorBoundsHolder = remember(item.id) { arrayOfNulls<FolderAnchorBoundsPx>(1) }
                                val folderFocusRequester = remember(item.id) {
                                    itemFocusRequesters.getOrPut(item.id) { FocusRequester() }
                                }
                                var isFolderFocused by remember(item.id) { mutableStateOf(false) }
                                val effectiveCoverApp = remember(item.appKeys, item.coverAppKey, appsByKey) {
                                    ar.carpincho.launcher.domain.model.resolveEffectiveCoverAppKey(item.appKeys, item.coverAppKey)
                                        ?.let { appsByKey[it] }
                                }
                                Box(contentAlignment = Alignment.TopEnd) {
                                    FolderIconTile(
                                        name = item.name,
                                        appKeys = item.appKeys,
                                        appsByKey = appsByKey,
                                        iconCache = iconCache,
                                        iconShape = iconShape,
                                        useThemedIcons = useThemedIcons,
                                        iconSize = effectiveIconSize,
                                        labelGap = cfg.iconLabelGapDp.dp,
                                        showLabel = cfg.showLabels,
                                        appearance = appearance,
                                        sortMode = sortMode,
                                        appLaunchCounts = appLaunchCounts,
                                        shadowAlpha = zoneShadowAlpha,
                                        priority = iconPriority,
                                        coverAppKey = item.coverAppKey,
                                        modifier = Modifier
                                            .focusRequester(folderFocusRequester)
                                            .onFocusChanged {
                                                isFolderFocused = it.isFocused
                                                if (it.isFocused) onGridItemFocused(item.id)
                                            }
                                            .focusable()
                                            .onPreviewKeyEvent { keyEvent ->
                                                if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                                val dir = when (keyEvent.key) {
                                                    Key.DirectionUp -> GridNavDirection.UP
                                                    Key.DirectionDown -> GridNavDirection.DOWN
                                                    Key.DirectionLeft -> GridNavDirection.LEFT
                                                    Key.DirectionRight -> GridNavDirection.RIGHT
                                                    else -> null
                                                }
                                                if (dir != null) {
                                                    return@onPreviewKeyEvent handleGridDirection(item.id, dir)
                                                }
                                                if (keyEvent.key == Key.Enter || keyEvent.key == Key.NumPadEnter || keyEvent.key == Key.DirectionCenter || keyEvent.key == Key.Spacebar) {
                                                    onOpenFolder(item, anchorBoundsHolder[0])
                                                    return@onPreviewKeyEvent true
                                                }
                                                false
                                            }
                                            .then(
                                                if (isFolderFocused) {
                                                    Modifier.border(
                                                        BorderStroke(2.dp, MaterialTheme.colorScheme.primary),
                                                        RoundedCornerShape(14.dp)
                                                    )
                                                } else {
                                                    Modifier
                                                }
                                            )
                                            .onGloballyPositioned { coords ->
                                                val r = coords.boundsInRoot()
                                                anchorBoundsHolder[0] = FolderAnchorBoundsPx(
                                                    left = r.left,
                                                    top = r.top,
                                                    right = r.right,
                                                    bottom = r.bottom
                                                )
                                            }
                                            .semantics {
                                                customActions = listOfNotNull(
                                                    if (isEditMode && onFolderEditMenu != null) {
                                                        CustomAccessibilityAction("Opciones de carpeta ${item.name}") {
                                                            onFolderEditMenu(item, anchorBoundsHolder[0])
                                                            true
                                                        }
                                                    } else null,
                                                    if (!isEditMode) {
                                                        CustomAccessibilityAction("Editar pantalla") {
                                                            onEnterEditMode()
                                                            true
                                                        }
                                                    } else null,
                                                    if (canDragToPrevPage) {
                                                        CustomAccessibilityAction("Mover a página anterior") {
                                                            onMoveItemToPageDelta(item.id, -1)
                                                            true
                                                        }
                                                    } else null,
                                                    if (canDragToNextPage) {
                                                        CustomAccessibilityAction("Mover a página siguiente") {
                                                            onMoveItemToPageDelta(item.id, 1)
                                                            true
                                                        }
                                                    } else null
                                                )
                                            }
                                            .then(
                                                if (effectiveCoverApp != null && !isEditMode) {
                                                    Modifier.pointerInput(item.id, effectiveCoverApp.componentKey) {
                                                        var dragY = 0f
                                                        var opened = false
                                                        detectVerticalDragGestures(
                                                            onDragStart = { dragY = 0f; opened = false },
                                                            onVerticalDrag = { _, dy ->
                                                                dragY += dy
                                                                if (!opened && dragY < -24.dp.toPx()) {
                                                                    opened = true
                                                                    onOpenFolder(item, anchorBoundsHolder[0])
                                                                }
                                                            }
                                                        )
                                                    }
                                                } else {
                                                    Modifier
                                                }
                                            )
                                            .combinedClickable(
                                                onClickLabel = "Abrir carpeta ${item.name}",
                                                onClick = {
                                                    if (!isEditMode && effectiveCoverApp != null) {
                                                        onLaunchApp(effectiveCoverApp)
                                                    } else {
                                                        onOpenFolder(item, anchorBoundsHolder[0])
                                                    }
                                                },
                                                onLongClickLabel = if (isEditMode) null else "Editar pantalla",
                                                onLongClick = {
                                                    if (resolveFolderLongPressAction(currentIsEditMode)) {
                                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                        onEnterEditMode()
                                                    }
                                                }
                                            )
                                    )
                                    if (shouldShowFolderEditBadge(isEditMode)) {
                                        Box(
                                            modifier = Modifier
                                                .size(48.dp)
                                                .clickable {
                                                    onFolderEditMenu?.invoke(item, anchorBoundsHolder[0])
                                                        ?: onOpenFolder(item, anchorBoundsHolder[0])
                                                },
                                            contentAlignment = Alignment.TopEnd
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(22.dp)
                                                    .clip(CircleShape)
                                                    .background(MaterialTheme.colorScheme.secondaryContainer),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.MoreHoriz,
                                                    contentDescription = stringResource(R.string.home_folder_options_desc, item.name),
                                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                            }
                                        }
                                    } else if (appearance.showNotificationBadges && !isEditMode) {
                                        ar.carpincho.launcher.ui.components.NotificationBadgeDot(
                                            count = ar.carpincho.launcher.domain.model.NotificationBadgeHelper.countForFolder(
                                                notificationCounts,
                                                item.appKeys
                                            )
                                        )
                                    }
                                }
                            }

                            is GridItem.WeatherClockWidgetItem -> {
                                val handleWidgetLongPress = {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    val action = resolveWidgetLongPressAction(currentIsEditMode, item.id)
                                    if (action.enterEditMode) onEnterEditMode()
                                    onSelectWidgetForResize(action.selectedWidgetId)
                                }
                                val widgetFocusRequester = remember(item.id) {
                                    itemFocusRequesters.getOrPut(item.id) { FocusRequester() }
                                }
                                var isWidgetFocused by remember(item.id) { mutableStateOf(false) }
                                val widgetContentScale by animateFloatAsState(
                                    targetValue = computeEditModeWidgetContentScale(isEditMode),
                                    animationSpec = tween(durationMillis = 140),
                                    label = "weatherWidgetEditScale"
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer {
                                            scaleX = widgetContentScale
                                            scaleY = widgetContentScale
                                        }
                                        .focusRequester(widgetFocusRequester)
                                        .onFocusChanged {
                                            isWidgetFocused = it.isFocused
                                            if (it.isFocused) onGridItemFocused(item.id)
                                        }
                                        .focusable()
                                        .onPreviewKeyEvent { keyEvent ->
                                            if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                            val dir = when (keyEvent.key) {
                                                Key.DirectionUp -> GridNavDirection.UP
                                                Key.DirectionDown -> GridNavDirection.DOWN
                                                Key.DirectionLeft -> GridNavDirection.LEFT
                                                Key.DirectionRight -> GridNavDirection.RIGHT
                                                else -> null
                                            }
                                            if (dir != null) {
                                                return@onPreviewKeyEvent handleGridDirection(item.id, dir)
                                            }
                                            if (keyEvent.key == Key.Enter || keyEvent.key == Key.NumPadEnter || keyEvent.key == Key.DirectionCenter || keyEvent.key == Key.Spacebar) {
                                                if (isEditMode) onSelectWidgetForResize(item.id)
                                                else onOpenWeatherDetail()
                                                return@onPreviewKeyEvent true
                                            }
                                            false
                                        }
                                        .then(
                                            if (isWidgetFocused) {
                                                Modifier.border(
                                                    BorderStroke(2.dp, MaterialTheme.colorScheme.primary),
                                                    RoundedCornerShape(LauncherDimens.WIDGET_CORNER_RADIUS_DP.dp)
                                                )
                                            } else {
                                                Modifier
                                            }
                                        )
                                ) {
                                    BuiltInWeatherClockWidget(
                                        weather = weather,
                                        config = weatherConfig,
                                        isForegroundFlow = isForegroundFlow,
                                        isEditMode = isEditMode,
                                        appearance = appearance,
                                        onClick = {
                                            if (isEditMode) onSelectWidgetForResize(item.id)
                                            else onOpenWeatherDetail()
                                        },
                                        onLongClick = handleWidgetLongPress
                                    )
                                }
                            }

                            is GridItem.NativeWidgetItem -> {
                                val allowNativeWidgets = LocalAllowNativeWidgets.current
                                val handleWidgetLongPress = {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    val action = resolveWidgetLongPressAction(currentIsEditMode, item.id)
                                    if (action.enterEditMode) onEnterEditMode()
                                    onSelectWidgetForResize(action.selectedWidgetId)
                                }
                                if (allowNativeWidgets) {
                                    val nativeFocusRequester = remember(item.id) {
                                        itemFocusRequesters.getOrPut(item.id) { FocusRequester() }
                                    }
                                    var hasNativeFocus by remember(item.id) { mutableStateOf(false) }
                                    val widgetContentScale by animateFloatAsState(
                                        targetValue = computeEditModeWidgetContentScale(isEditMode),
                                        animationSpec = tween(durationMillis = 140),
                                        label = "nativeWidgetEditScale"
                                    )
                                    // Usamos onKeyEvent (fase bubble) para que controles internos del widget reciban teclas primero
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .graphicsLayer {
                                                scaleX = widgetContentScale
                                                scaleY = widgetContentScale
                                            }
                                            .focusRequester(nativeFocusRequester)
                                            .onFocusChanged {
                                                hasNativeFocus = it.hasFocus
                                                if (it.hasFocus) onGridItemFocused(item.id)
                                            }
                                            .focusable()
                                            .onKeyEvent { keyEvent ->
                                                if (keyEvent.type != KeyEventType.KeyDown) return@onKeyEvent false
                                                val dir = when (keyEvent.key) {
                                                    Key.DirectionUp -> GridNavDirection.UP
                                                    Key.DirectionDown -> GridNavDirection.DOWN
                                                    Key.DirectionLeft -> GridNavDirection.LEFT
                                                    Key.DirectionRight -> GridNavDirection.RIGHT
                                                    else -> null
                                                }
                                                if (dir != null) {
                                                    val nextIdx = findNextGridItemIndex(currentPageItems, item.id, dir)
                                                    if (nextIdx >= 0) {
                                                        val targetId = currentPageItems[nextIdx].id
                                                        itemFocusRequesters[targetId]?.let { req ->
                                                            try {
                                                                req.requestFocus()
                                                            } catch (_: Throwable) {}
                                                        }
                                                        return@onKeyEvent true
                                                    }
                                                }
                                                false
                                            }
                                            .then(
                                                if (hasNativeFocus) {
                                                    Modifier.border(
                                                        BorderStroke(2.dp, MaterialTheme.colorScheme.primary),
                                                        RoundedCornerShape(LauncherDimens.WIDGET_CORNER_RADIUS_DP.dp)
                                                    )
                                                } else {
                                                    Modifier
                                                }
                                            )
                                    ) {
                                        NativeWidgetContainer(
                                            item = item,
                                            widthDp = itemWidth,
                                            heightDp = itemHeight,
                                            widgetController = widgetController,
                                            onLongPress = handleWidgetLongPress,
                                            onRemoveBrokenWidget = { onRemoveItem(item.id) },
                                            appearance = appearance,
                                            isEditMode = isEditMode
                                        )
                                    }
                                }
                            }
                        }

                        // Controles visuales de edición / redimensionamiento de widgets (borde + tiradores sin tapar esquinas)
                        if (isEditMode && (item is GridItem.NativeWidgetItem || item is GridItem.WeatherClockWidgetItem)) {
                            WidgetEditOverlay(
                                item = item,
                                isSelected = isSelectedWidget,
                                cols = cfg.columns,
                                rows = cfg.rows,
                                cellStepXPx = cellStepXPx,
                                cellStepYPx = cellStepYPx,
                                onSelect = { onSelectWidgetForResize(item.id) },
                                onResize = { nextBounds -> onResizeWidget(item.id, nextBounds) }
                            )
                        }
                    }
                }
            }

            // Barra flotante de tamaño (+ / -) renderizada a nivel de grilla para evitar recorte o pérdida de toque fuera del widget
            if (isEditMode && selectedWidgetId != null) {
                val selectedWidget = page.items.firstOrNull {
                    it.id == selectedWidgetId && (it is GridItem.NativeWidgetItem || it is GridItem.WeatherClockWidgetItem)
                }
                if (selectedWidget != null) {
                    val minCol = if (selectedWidget is GridItem.NativeWidgetItem) selectedWidget.minColSpan else 2
                    val minRow = if (selectedWidget is GridItem.NativeWidgetItem) selectedWidget.minRowSpan else 1
                    val maxCol = if (selectedWidget is GridItem.NativeWidgetItem) selectedWidget.maxColSpan.coerceAtMost(cfg.columns) else cfg.columns
                    val maxRow = if (selectedWidget is GridItem.NativeWidgetItem) selectedWidget.maxRowSpan.coerceAtMost(cfg.rows) else cfg.rows
                    val widgetX = (cellStepXPx * selectedWidget.col).roundToInt()
                    val widgetY = (cellStepYPx * selectedWidget.row).roundToInt()
                    val widgetW = cellWidth * selectedWidget.colSpan + hGap * (selectedWidget.colSpan - 1)
                    val desiredBarWidthDp = minOf(boundedMaxWidth, maxOf(widgetW, 304.dp))
                    val barWidthPx = with(density) { desiredBarWidthDp.roundToPx() }
                    val widgetWidthPx = with(density) { widgetW.roundToPx() }
                    val gridWidthPxInt = with(density) { boundedMaxWidth.roundToPx() }
                    val pillOffsetY = with(density) { 8.dp.roundToPx() }
                    val approxBarH = with(density) { 48.dp.roundToPx() }
                    var canConfigure by remember(selectedWidget.id) {
                        mutableStateOf(selectedWidget is GridItem.WeatherClockWidgetItem)
                    }
                    if (selectedWidget is GridItem.NativeWidgetItem) {
                        LaunchedEffect(selectedWidget.appWidgetId, selectedWidget.providerComponent) {
                            canConfigure = withContext(Dispatchers.IO) {
                                widgetController.canConfigure(selectedWidget.appWidgetId)
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .zIndex(25f)
                            .offset {
                                val targetY = resolveWidgetToolbarOffsetY(
                                    widgetY = widgetY,
                                    barHeightPx = approxBarH,
                                    gapPx = pillOffsetY
                                )
                                val targetX = resolveWidgetToolbarOffsetX(
                                    widgetX = widgetX,
                                    widgetWidthPx = widgetWidthPx,
                                    barWidthPx = barWidthPx,
                                    gridWidthPx = gridWidthPxInt
                                )
                                IntOffset(targetX, targetY)
                            }
                            .width(desiredBarWidthDp),
                        contentAlignment = Alignment.Center
                    ) {
                        WidgetResizeControlsBar(
                            item = selectedWidget,
                            cols = cfg.columns,
                            rows = cfg.rows,
                            minCol = minCol,
                            maxCol = maxCol,
                            minRow = minRow,
                            maxRow = maxRow,
                            canConfigure = canConfigure,
                            onConfigure = {
                                when (selectedWidget) {
                                    is GridItem.NativeWidgetItem -> onConfigureWidget(selectedWidget)
                                    is GridItem.WeatherClockWidgetItem -> onConfigureWeatherWidget()
                                    else -> Unit
                                }
                            },
                            onDelete = {
                                onSelectWidgetForResize(null)
                                onRemoveItem(selectedWidget.id)
                            },
                            onResize = { nextBounds -> onResizeWidget(selectedWidget.id, nextBounds) }
                        )
                    }
                }
            }
        }
    }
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

@Composable
private fun WidgetEdgeResizeHandle(
    edge: WidgetResizeEdge,
    itemBounds: CellBounds,
    isSelected: Boolean,
    cellStepXPx: Float,
    cellStepYPx: Float,
    minColSpan: Int,
    maxColSpan: Int,
    minRowSpan: Int,
    maxRowSpan: Int,
    cols: Int,
    rows: Int,
    onSelect: () -> Unit,
    onResize: (CellBounds) -> Boolean,
    modifier: Modifier = Modifier
) {
    val latestBounds by rememberUpdatedState(itemBounds)
    val latestOnSelect by rememberUpdatedState(onSelect)
    val latestOnResize by rememberUpdatedState(onResize)
    val isHorizontalEdge = edge == WidgetResizeEdge.TOP || edge == WidgetResizeEdge.BOTTOM
    val pillWidth = if (isHorizontalEdge) 44.dp else 6.dp
    val pillHeight = if (isHorizontalEdge) 6.dp else 44.dp
    val touchWidth = if (isHorizontalEdge) 64.dp else 32.dp
    val touchHeight = if (isHorizontalEdge) 32.dp else 64.dp
    val haptics = LocalHapticFeedback.current

    Box(
        modifier = modifier
            .size(width = touchWidth, height = touchHeight)
            .pointerInput(edge, cellStepXPx, cellStepYPx, minColSpan, maxColSpan, minRowSpan, maxRowSpan, cols, rows) {
                var startBounds = latestBounds
                var dragAccumulated = Offset.Zero
                detectDragGestures(
                    onDragStart = {
                        latestOnSelect()
                        startBounds = latestBounds
                        dragAccumulated = Offset.Zero
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        dragAccumulated += dragAmount
                        val candidate = computeEdgeResizeBounds(
                            edge = edge,
                            startBounds = startBounds,
                            dragDeltaX = dragAccumulated.x,
                            dragDeltaY = dragAccumulated.y,
                            cellStepXPx = cellStepXPx,
                            cellStepYPx = cellStepYPx,
                            minColSpan = minColSpan,
                            maxColSpan = maxColSpan,
                            minRowSpan = minRowSpan,
                            maxRowSpan = maxRowSpan,
                            cols = cols,
                            rows = rows
                        )
                        if (candidate != latestBounds) {
                            if (latestOnResize(candidate)) Unit
                        }
                    }
                )
            },
        contentAlignment = when (edge) {
            WidgetResizeEdge.TOP -> Alignment.TopCenter
            WidgetResizeEdge.BOTTOM -> Alignment.BottomCenter
            WidgetResizeEdge.LEFT -> Alignment.CenterStart
            WidgetResizeEdge.RIGHT -> Alignment.CenterEnd
        }
    ) {
        Surface(
            shape = CircleShape,
            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
            shadowElevation = 2.dp,
            modifier = Modifier
                .padding(3.dp)
                .size(width = pillWidth, height = pillHeight)
                .border(1.dp, MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f), CircleShape)
        ) {}
    }
}

@Composable
private fun WidgetResizeControlsBar(
    item: GridItem,
    cols: Int,
    rows: Int,
    minCol: Int,
    maxCol: Int,
    minRow: Int,
    maxRow: Int,
    canConfigure: Boolean = false,
    onConfigure: () -> Unit = {},
    onDelete: () -> Unit = {},
    onResize: (CellBounds) -> Boolean
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
        tonalElevation = 6.dp,
        shadowElevation = 6.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
        ) {
            // 1. Quitar widget
            Surface(
                onClick = onDelete,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f),
                modifier = Modifier.size(36.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = stringResource(R.string.widget_remove_desc),
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // 2. Configurar widget (si el proveedor o el widget de clima tiene ajustes)
            if (canConfigure) {
                Surface(
                    onClick = onConfigure,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.8f),
                    modifier = Modifier.size(36.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = stringResource(R.string.widget_configure_desc),
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .padding(horizontal = 3.dp)
                    .width(1.dp)
                    .height(22.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
            )

            // 3. Ancho (- N +)
            IconButton(
                enabled = item.colSpan > minCol,
                onClick = { if (onResize(item.bounds.copy(colSpan = item.colSpan - 1))) Unit },
                modifier = Modifier.size(34.dp)
            ) {
                Icon(Icons.Rounded.Remove, contentDescription = stringResource(R.string.widget_decrease_width_desc), modifier = Modifier.size(16.dp))
            }
            Text(
                text = "↔${item.colSpan}",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.widthIn(min = 24.dp)
            )
            IconButton(
                enabled = item.colSpan < maxCol && (item.col + item.colSpan < cols || item.col > 0),
                onClick = {
                    val nextCol = if (item.col + item.colSpan < cols) item.col else (item.col - 1).coerceAtLeast(0)
                    if (onResize(item.bounds.copy(col = nextCol, colSpan = item.colSpan + 1))) Unit
                },
                modifier = Modifier.size(34.dp)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.widget_increase_width_desc), modifier = Modifier.size(16.dp))
            }

            // 4. Alto (- N +)
            IconButton(
                enabled = item.rowSpan > minRow,
                onClick = { if (onResize(item.bounds.copy(rowSpan = item.rowSpan - 1))) Unit },
                modifier = Modifier.size(34.dp)
            ) {
                Icon(Icons.Rounded.Remove, contentDescription = stringResource(R.string.widget_decrease_height_desc), modifier = Modifier.size(16.dp))
            }
            Text(
                text = "↕${item.rowSpan}",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.widthIn(min = 24.dp)
            )
            IconButton(
                enabled = item.rowSpan < maxRow && (item.row + item.rowSpan < rows || item.row > 0),
                onClick = {
                    val nextRow = if (item.row + item.rowSpan < rows) item.row else (item.row - 1).coerceAtLeast(0)
                    if (onResize(item.bounds.copy(row = nextRow, rowSpan = item.rowSpan + 1))) Unit
                },
                modifier = Modifier.size(34.dp)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.widget_increase_height_desc), modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun WidgetEditOverlay(
    item: GridItem,
    isSelected: Boolean,
    cols: Int,
    rows: Int,
    cellStepXPx: Float,
    cellStepYPx: Float,
    onSelect: () -> Unit,
    onResize: (CellBounds) -> Boolean
) {
    val minCol = if (item is GridItem.NativeWidgetItem) item.minColSpan else 2
    val minRow = if (item is GridItem.NativeWidgetItem) item.minRowSpan else 1
    val maxCol = if (item is GridItem.NativeWidgetItem) item.maxColSpan.coerceAtMost(cols) else cols
    val maxRow = if (item is GridItem.NativeWidgetItem) item.maxRowSpan.coerceAtMost(rows) else rows

    val borderColor = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline

    Box(
        modifier = Modifier
            .fillMaxSize()
            .border(
                BorderStroke(if (isSelected) 2.5.dp else 1.5.dp, borderColor),
                RoundedCornerShape(LauncherDimens.WIDGET_CORNER_RADIUS_DP.dp)
            )
            .clickable(onClick = onSelect)
    ) {

        // Tiradores arrastrables dentro de los límites del widget para garantizar recepción táctil en Compose
        WidgetEdgeResizeHandle(
            edge = WidgetResizeEdge.TOP,
            itemBounds = item.bounds,
            isSelected = isSelected,
            cellStepXPx = cellStepXPx,
            cellStepYPx = cellStepYPx,
            minColSpan = minCol,
            maxColSpan = maxCol,
            minRowSpan = minRow,
            maxRowSpan = maxRow,
            cols = cols,
            rows = rows,
            onSelect = onSelect,
            onResize = onResize,
            modifier = Modifier.align(Alignment.TopCenter)
        )
        WidgetEdgeResizeHandle(
            edge = WidgetResizeEdge.BOTTOM,
            itemBounds = item.bounds,
            isSelected = isSelected,
            cellStepXPx = cellStepXPx,
            cellStepYPx = cellStepYPx,
            minColSpan = minCol,
            maxColSpan = maxCol,
            minRowSpan = minRow,
            maxRowSpan = maxRow,
            cols = cols,
            rows = rows,
            onSelect = onSelect,
            onResize = onResize,
            modifier = Modifier.align(Alignment.BottomCenter)
        )
        WidgetEdgeResizeHandle(
            edge = WidgetResizeEdge.LEFT,
            itemBounds = item.bounds,
            isSelected = isSelected,
            cellStepXPx = cellStepXPx,
            cellStepYPx = cellStepYPx,
            minColSpan = minCol,
            maxColSpan = maxCol,
            minRowSpan = minRow,
            maxRowSpan = maxRow,
            cols = cols,
            rows = rows,
            onSelect = onSelect,
            onResize = onResize,
            modifier = Modifier.align(Alignment.CenterStart)
        )
        WidgetEdgeResizeHandle(
            edge = WidgetResizeEdge.RIGHT,
            itemBounds = item.bounds,
            isSelected = isSelected,
            cellStepXPx = cellStepXPx,
            cellStepYPx = cellStepYPx,
            minColSpan = minCol,
            maxColSpan = maxCol,
            minRowSpan = minRow,
            maxRowSpan = maxRow,
            cols = cols,
            rows = rows,
            onSelect = onSelect,
            onResize = onResize,
            modifier = Modifier.align(Alignment.CenterEnd)
        )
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

enum class GridNavDirection {
    UP,
    DOWN,
    LEFT,
    RIGHT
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
            GridNavDirection.LEFT, GridNavDirection.RIGHT -> kotlin.math.abs(dx)
            GridNavDirection.UP, GridNavDirection.DOWN -> kotlin.math.abs(dy)
        }
        val secondaryDist = when (direction) {
            GridNavDirection.LEFT, GridNavDirection.RIGHT -> kotlin.math.abs(dy)
            GridNavDirection.UP, GridNavDirection.DOWN -> kotlin.math.abs(dx)
        }
        val score = primaryDist * 100f + secondaryDist
        if (score < bestScore) {
            bestScore = score
            bestIdx = idx
        }
    }
    return bestIdx
}
