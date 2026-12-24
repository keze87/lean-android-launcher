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

    val dragState = remember(page.id) { HomeDragState() }

    LaunchedEffect(isEditMode) {
        if (!isEditMode) {
            dragState.reset()
            onDraggingChanged(false)
        }
    }

    LaunchedEffect(dragState.draggingItemId) {
        onDraggingChanged(dragState.draggingItemId != null)
    }

    DisposableEffect(page.id) {
        onDispose { onDraggingChanged(false) }
    }

    // Si mantenemos un ítem en el borde durante el drag, lo transferimos a la página vecina u ofrecemos crear una nueva
    LaunchedEffect(dragState.draggingItemId, dragState.edgeAction) {
        val activeId = dragState.draggingItemId ?: return@LaunchedEffect
        val action = dragState.edgeAction
        if (action == EdgeDragAction.NONE) return@LaunchedEffect
        delay(450L)
        dragState.reset()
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
        val notificationCounts = if (appearance.showNotificationBadges) {
            ar.carpincho.launcher.data.notifications.NotificationBadgeStore.counts.collectAsStateWithLifecycle().value
        } else {
            emptyMap()
        }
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
                val activeId = dragState.draggingItemId ?: return@derivedStateOf null
                val dragged = currentPageItems.firstOrNull { it.id == activeId } ?: return@derivedStateOf null
                val baseX = cellStepXPx * dragged.col
                val baseY = cellStepYPx * dragged.row
                computeDragTargetCell(
                    baseX = baseX,
                    baseY = baseY,
                    dragDeltaX = dragState.dragDelta.x,
                    dragDeltaY = dragState.dragDelta.y,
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
            if (dragState.draggingItemId != null && dragState.edgeAction != EdgeDragAction.NONE) {
                if (dragState.edgeAction == EdgeDragAction.CREATE_PAGE_NEXT) {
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
                            .align(if (dragState.edgeAction == EdgeDragAction.MOVE_PREV) Alignment.CenterStart else Alignment.CenterEnd)
                            .size(width = 8.dp, height = gridMaxHeight * 0.65f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.72f))
                    )
                }
            }

            // Indicador visual de celda destino durante drag-and-drop
            hoverCell?.let { (hc, hr) ->
                val latestItems = currentPageItems
                val dragged = latestItems.firstOrNull { it.id == dragState.draggingItemId }
                val spanC = dragged?.colSpan ?: 1
                val spanR = dragged?.rowSpan ?: 1
                val previewW = cellWidth * spanC + hGap * (spanC - 1)
                val previewH = cellHeight * spanR + vGap * (spanR - 1)
                val targetState = resolveDragDropState(
                    targetBounds = CellBounds(hc, hr, spanC, spanR),
                    items = latestItems,
                    draggingId = dragState.draggingItemId,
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
            val draggedItem = dragState.draggingItemId?.let { activeId ->
                currentPageItems.firstOrNull { it.id == activeId }
            }
            for (item in page.items) {
                key(item.id) {
                    DisposableEffect(item.id) {
                        onDispose { itemFocusRequesters.remove(item.id) }
                    }
                    val isDragging = dragState.draggingItemId == item.id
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
                                // Leemos dragState.dragDelta en fase de layout para evitar recomponer toda la página al arrastrar
                                if (isDragging) {
                                    IntOffset(baseXInt + dragState.dragDelta.x.roundToInt(), baseYInt + dragState.dragDelta.y.roundToInt())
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
                                val executeGridDrop: () -> Unit = {
                                    when (
                                        val outcome = resolveGridDropOutcome(
                                            item = item,
                                            dest = hoverCellState.value,
                                            pageItems = currentPageItems
                                        )
                                    ) {
                                        is GridDropOutcome.DropIntoFolder -> {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onDropAppIntoFolder(outcome.sourceAppId, outcome.targetFolderId)
                                        }
                                        is GridDropOutcome.MergeIntoFolder -> {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onMergeIntoFolder(outcome.sourceAppId, outcome.targetAppId)
                                        }
                                        is GridDropOutcome.MoveItem -> {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onMoveItem(outcome.itemId, outcome.targetCol, outcome.targetRow)
                                        }
                                        GridDropOutcome.None -> Unit
                                    }
                                }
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
                                                        dragState.begin(item.id)
                                                        lastDragPointerInRoot = itemOriginInRoot + startOffset
                                                    },
                                                    onDrag = { change, amount ->
                                                        if (dragState.draggingItemId != item.id) return@detectDragGestures
                                                        change.consume()
                                                        dragState.addDelta(amount)
                                                        val pointerInRoot = itemOriginInRoot + change.position
                                                        lastDragPointerInRoot = pointerInRoot
                                                        val overDock = isDockEligible && isPointOverDock(pointerInRoot)
                                                        onDockDropHoverChanged(overDock)
                                                        val globalX = baseX + dragState.dragDelta.x + change.position.x
                                                        dragState.edgeAction = if (overDock) {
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
                                                        if (dragState.draggingItemId == item.id &&
                                                            isDockEligible &&
                                                            dropPointer != null &&
                                                            isPointOverDock(dropPointer) &&
                                                            onDropItemToDock?.invoke(item.id) == true
                                                        ) {
                                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                            dragState.reset()
                                                            lastDragPointerInRoot = null
                                                            return@detectDragGestures
                                                        }
                                                        if (dragState.draggingItemId == item.id && dragState.edgeAction == EdgeDragAction.CREATE_PAGE_NEXT) {
                                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                            dragState.reset()
                                                            lastDragPointerInRoot = null
                                                            onMoveItemToPageDelta(item.id, 1)
                                                            return@detectDragGestures
                                                        }
                                                        if (dragState.draggingItemId == item.id) {
                                                            executeGridDrop()
                                                        }
                                                        dragState.reset()
                                                        lastDragPointerInRoot = null
                                                    },
                                                    onDragCancel = {
                                                        onDockDropHoverChanged(false)
                                                        dragState.reset()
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
                                                        dragState.reset()
                                                        lastDragPointerInRoot = itemOriginInRoot + startOffset
                                                    },
                                                    onDrag = { change, amount ->
                                                        change.consume()
                                                        dragState.addDelta(amount)
                                                        val pointerInRoot = itemOriginInRoot + change.position
                                                        lastDragPointerInRoot = pointerInRoot
                                                        if (!directDragStarted && shouldStartDirectDrag(dragState.dragDelta.getDistance(), viewConfiguration.touchSlop)) {
                                                            directDragStarted = true
                                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                            onEnterEditMode()
                                                            dragState.draggingItemId = item.id
                                                        }
                                                        if (directDragStarted && dragState.draggingItemId == item.id) {
                                                            val overDock = isPointOverDock(pointerInRoot)
                                                            onDockDropHoverChanged(overDock)
                                                            val globalX = baseX + dragState.dragDelta.x + change.position.x
                                                            dragState.edgeAction = if (overDock) {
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
                                                        if (directDragStarted && dragState.draggingItemId == item.id) {
                                                            if (dropPointer != null &&
                                                                isPointOverDock(dropPointer) &&
                                                                onDropItemToDock?.invoke(item.id) == true
                                                            ) {
                                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                                dragState.reset()
                                                                directDragStarted = false
                                                                lastDragPointerInRoot = null
                                                                return@detectDragGesturesAfterLongPress
                                                            }
                                                            if (dragState.edgeAction == EdgeDragAction.CREATE_PAGE_NEXT) {
                                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                                dragState.reset()
                                                                directDragStarted = false
                                                                lastDragPointerInRoot = null
                                                                onMoveItemToPageDelta(item.id, 1)
                                                                return@detectDragGesturesAfterLongPress
                                                            }
                                                            executeGridDrop()
                                                        }
                                                        dragState.reset()
                                                        directDragStarted = false
                                                        lastDragPointerInRoot = null
                                                    },
                                                    onDragCancel = {
                                                        onDockDropHoverChanged(false)
                                                        dragState.reset()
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
                                                val dir = resolveGridDirectionKey(keyEvent.key)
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
                                                val dir = resolveGridDirectionKey(keyEvent.key)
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
                                                        var launched = false
                                                        detectVerticalDragGestures(
                                                            onDragStart = { dragY = 0f; launched = false },
                                                            onVerticalDrag = { _, dy ->
                                                                dragY += dy
                                                                if (!launched && dragY < -24.dp.toPx()) {
                                                                    launched = true
                                                                    onLaunchApp(effectiveCoverApp)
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
                                                onClick = { onOpenFolder(item, anchorBoundsHolder[0]) },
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
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .focusRequester(widgetFocusRequester)
                                        .onFocusChanged {
                                            isWidgetFocused = it.isFocused
                                            if (it.isFocused) onGridItemFocused(item.id)
                                        }
                                        .focusable()
                                        .onPreviewKeyEvent { keyEvent ->
                                            if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                            val dir = resolveGridDirectionKey(keyEvent.key)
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
                                    // Usamos onKeyEvent (fase bubble) para que controles internos del widget reciban teclas primero
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .focusRequester(nativeFocusRequester)
                                            .onFocusChanged {
                                                hasNativeFocus = it.hasFocus
                                                if (it.hasFocus) onGridItemFocused(item.id)
                                            }
                                            .focusable()
                                            .onKeyEvent { keyEvent ->
                                                if (keyEvent.type != KeyEventType.KeyDown) return@onKeyEvent false
                                                val dir = resolveGridDirectionKey(keyEvent.key)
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
