/**
 * Qué hace: Controles visuales de edición de widgets en el home (barra flotante, tiradores de borde y marco de selección).
 * Cómo se usa: Consumido desde HomeGridPage cuando isEditMode está activo.
 */
package ar.carpincho.launcher.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ar.carpincho.launcher.R
import ar.carpincho.launcher.domain.model.CellBounds
import ar.carpincho.launcher.domain.model.GridItem
import ar.carpincho.launcher.ui.components.Icons

@Composable
internal fun WidgetEdgeResizeHandle(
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
internal fun WidgetResizeControlsBar(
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
internal fun WidgetEditOverlay(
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
