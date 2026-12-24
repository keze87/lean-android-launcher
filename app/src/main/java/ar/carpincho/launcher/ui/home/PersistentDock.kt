/**
 * Qué hace: Dock persistente inferior con apps y carpetas favoritas, reordenamiento desde menú contextual y adaptación a insets.
 * Cómo se usa: Colocar en la parte inferior de LauncherRoot para mantenerlo visible durante la navegación entre páginas.
 */
package ar.carpincho.launcher.ui.home

import androidx.compose.ui.res.stringResource
import ar.carpincho.launcher.R

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import ar.carpincho.launcher.ui.components.Icons
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt
import ar.carpincho.launcher.data.apps.IconLoadPriority
import ar.carpincho.launcher.data.apps.IconLoader
import ar.carpincho.launcher.domain.model.AdaptiveWindowMetrics
import ar.carpincho.launcher.domain.model.AppSortMode
import ar.carpincho.launcher.domain.model.AppearanceConfig
import ar.carpincho.launcher.domain.model.DockConfig
import ar.carpincho.launcher.domain.model.DockItem
import ar.carpincho.launcher.domain.model.DockPlacement
import ar.carpincho.launcher.domain.model.GridItem
import ar.carpincho.launcher.domain.model.IconShape
import ar.carpincho.launcher.domain.model.InstalledApp
import ar.carpincho.launcher.ui.components.AppIconTile
import ar.carpincho.launcher.ui.components.FolderAnchorBoundsPx
import ar.carpincho.launcher.ui.components.FolderIconTile
import ar.carpincho.launcher.ui.components.GlassBackdropZone
import ar.carpincho.launcher.ui.components.GlassContentKind
import ar.carpincho.launcher.ui.components.GlassSurfaceContainer
import ar.carpincho.launcher.ui.components.onSecondaryClick
import ar.carpincho.launcher.ui.theme.LocalWallpaperPalette
import ar.carpincho.launcher.ui.theme.WallpaperColorExtractor
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentMapOf

data class DockLayoutMetrics(
    val iconSizeDp: Float,
    val spacingDp: Float,
    val slotWidthDp: Float = maxOf(48f, iconSizeDp),
    val isScrollable: Boolean = false
)

/**
 * Calcula el ancho máximo útil del dock para aprovechar tablets apaisadas sin desbordar en pantallas chicas.
 */
fun computeMaxDockWidthDp(availableWidthDp: Float): Float {
    val safe = availableWidthDp.coerceAtLeast(160f)
    return AdaptiveWindowMetrics.resolve(safe.toInt(), safe.toInt()).dockMaxWidthDp.toFloat()
}

/**
 * Descuenta el padding horizontal interno de la cápsula glass antes de calcular métricas del dock.
 */
fun computeEffectiveDockAvailableWidthDp(
    containerWidthDp: Float,
    hasDockSurface: Boolean
): Float {
    val capsulePadding = if (hasDockSurface) 24f else 0f
    return (containerWidthDp - capsulePadding).coerceAtLeast(160f)
}

/**
 * Calcula tamaño de ícono, ancho de cada slot y espaciado para que hasta 12 slots entren en una sola fila sin recorte.
 */
fun computeDockMetrics(
    itemCount: Int,
    availableWidthDp: Float,
    desiredIconDp: Float = 50f
): DockLayoutMetrics {
    val targetIcon = desiredIconDp.coerceIn(40f, 120f)
    if (itemCount <= 1) {
        return DockLayoutMetrics(
            iconSizeDp = targetIcon,
            spacingDp = 14f,
            slotWidthDp = maxOf(48f, targetIcon + 12f),
            isScrollable = false
        )
    }
    val safeWidth = availableWidthDp.coerceAtLeast(160f)
    val desiredSpacing = if (safeWidth >= 600f) 18f else 14f
    val targetSlot = maxOf(48f, targetIcon)
    val needed = itemCount * targetSlot + (itemCount - 1) * desiredSpacing
    if (needed <= safeWidth) {
        val maxSlot = (safeWidth - (itemCount - 1) * desiredSpacing) / itemCount
        return DockLayoutMetrics(
            iconSizeDp = targetIcon,
            spacingDp = desiredSpacing,
            slotWidthDp = maxSlot.coerceIn(targetSlot, targetIcon + 14f),
            isScrollable = false
        )
    }
    val reducedSpacing = (safeWidth - itemCount * targetSlot) / (itemCount - 1)
    if (reducedSpacing >= 6f) {
        return DockLayoutMetrics(
            iconSizeDp = targetIcon,
            spacingDp = reducedSpacing,
            slotWidthDp = targetSlot,
            isScrollable = false
        )
    }
    val minSpacing = 4f
    val minFittedIcon = 40f
    val minTouchSlot = 48f
    val minTotalWith48dpTargets = itemCount * minTouchSlot + (itemCount - 1) * minSpacing
    if (minTotalWith48dpTargets > safeWidth) {
        val scrollIcon = targetIcon.coerceIn(minFittedIcon, 56f)
        return DockLayoutMetrics(
            iconSizeDp = scrollIcon,
            spacingDp = 8f,
            slotWidthDp = maxOf(minTouchSlot, scrollIcon),
            isScrollable = true
        )
    }
    val fittedSlot = ((safeWidth - (itemCount - 1) * minSpacing) / itemCount).coerceIn(minTouchSlot, targetSlot)
    val fittedIcon = fittedSlot.coerceIn(minFittedIcon, targetIcon)
    val finalSpacing = ((safeWidth - itemCount * fittedSlot) / (itemCount - 1)).coerceIn(minSpacing, desiredSpacing)
    return DockLayoutMetrics(
        iconSizeDp = fittedIcon,
        spacingDp = finalSpacing,
        slotWidthDp = fittedSlot,
        isScrollable = false
    )
}

/**
 * Calcula el índice destino al arrastrar horizontalmente un ítem del dock en modo edición.
 */
internal fun resolveDockDragAxisDelta(
    isSideDock: Boolean,
    dragAmountX: Float,
    dragAmountY: Float
): Float = if (isSideDock) dragAmountY else dragAmountX

internal fun computeDockLiveShiftSlots(
    itemIndex: Int,
    draggingIndex: Int,
    targetIndex: Int
): Int = when {
    draggingIndex < 0 || targetIndex < 0 || itemIndex == draggingIndex -> 0
    draggingIndex < targetIndex && itemIndex in (draggingIndex + 1)..targetIndex -> -1
    draggingIndex > targetIndex && itemIndex in targetIndex until draggingIndex -> 1
    else -> 0
}

fun computeDockDragTargetIndex(
    startIndex: Int,
    dragOffsetXPx: Float,
    slotStepPx: Float,
    itemCount: Int
): Int {
    if (itemCount <= 1 || slotStepPx <= 0f) return startIndex.coerceIn(0, (itemCount - 1).coerceAtLeast(0))
    val deltaSlots = (dragOffsetXPx / slotStepPx).roundToInt()
    return (startIndex + deltaSlots).coerceIn(0, itemCount - 1)
}

/**
 * Evita duplicar navigationBarsPadding en el dock inferior cuando la barra de edición ya está debajo con sus insets.
 */
internal fun shouldApplyDockBottomInsets(
    isEditMode: Boolean,
    isSideDock: Boolean
): Boolean = isSideDock || !isEditMode

/**
 * Compacta ligeramente los íconos del dock en modo edición para dejar más altura a la grilla.
 */
internal fun computeEditModeDockIconScale(isEditMode: Boolean): Float =
    if (isEditMode) 0.80f else 1.0f

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PersistentDock(
    dockItems: ImmutableList<DockItem>,
    dockConfig: DockConfig,
    appsByKey: ImmutableMap<String, InstalledApp>,
    iconCache: IconLoader,
    iconShape: IconShape,
    useThemedIcons: Boolean,
    appearance: AppearanceConfig = AppearanceConfig(),
    isEditMode: Boolean,
    onLaunchApp: (InstalledApp) -> Unit,
    onOpenDockFolder: (GridItem.FolderItem, FolderAnchorBoundsPx?) -> Unit,
    onReorder: (Int, Int) -> Unit,
    onRemove: (String) -> Unit,
    sortMode: AppSortMode = AppSortMode.MANUAL,
    appLaunchCounts: ImmutableMap<String, Int> = persistentMapOf(),
    placement: DockPlacement = DockPlacement.BOTTOM,
    dockCornerDp: Int = 30,
    onAppLongPress: ((InstalledApp, DockItem.DockApp, FolderAnchorBoundsPx?) -> Unit)? = null,
    onPinSuggestedApp: ((InstalledApp, Int?) -> Unit)? = null,
    onDropItemToGrid: ((String, Offset) -> Boolean)? = null,
    isExternalDropTarget: Boolean = false,
    onBoundsChanged: (Rect) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var menuForDockId by remember { mutableStateOf<String?>(null) }
    var dockBoundsInRoot by remember { mutableStateOf<Rect?>(null) }
    val pinnedCount = remember(dockItems) {
        dockItems.count { !ar.carpincho.launcher.domain.search.AppSuggestionsEngine.isSuggestedDockItemId(it.id) }
    }

    val normalizedDock = dockConfig.normalized()
    val isSideDock = placement == DockPlacement.START || placement == DockPlacement.END
    val applyBottomInsets = shouldApplyDockBottomInsets(isEditMode = isEditMode, isSideDock = isSideDock)
    val dockEditScale = computeEditModeDockIconScale(isEditMode = isEditMode)

    Box(
        modifier = modifier
            .onGloballyPositioned { coords ->
                val bounds = coords.boundsInRoot()
                dockBoundsInRoot = bounds
                onBoundsChanged(bounds)
            }
            .then(
                when {
                    isSideDock -> Modifier.fillMaxHeight().statusBarsPadding().navigationBarsPadding()
                    applyBottomInsets -> Modifier.fillMaxWidth().navigationBarsPadding()
                    else -> Modifier.fillMaxWidth()
                }
            )
            .padding(
                start = if (isSideDock) 8.dp else 12.dp,
                end = if (isSideDock) 8.dp else 12.dp,
                top = if (isEditMode && !isSideDock) 2.dp else normalizedDock.paddingTopDp.dp,
                bottom = if (isEditMode && !isSideDock) 2.dp else normalizedDock.paddingBottomDp.dp
            )
            .then(
                if (isExternalDropTarget) {
                    Modifier.border(
                        width = 2.dp,
                        color = MaterialTheme.colorScheme.primary,
                        shape = RoundedCornerShape(dockCornerDp.dp)
                    )
                } else {
                    Modifier
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        val notificationCounts = if (appearance.showNotificationBadges) {
            ar.carpincho.launcher.data.notifications.NotificationBadgeStore.counts.collectAsStateWithLifecycle().value
        } else {
            emptyMap()
        }
        if (dockItems.isEmpty()) {
            val emptyHintContent: @Composable () -> Unit = {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Dock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.dock_empty_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            GlassSurfaceContainer(
                appearance = appearance,
                opacityPercent = appearance.dockOpacityPercent,
                shape = RoundedCornerShape(14.dp),
                tonalElevation = 2.dp,
                shadowElevation = 4.dp,
                backdropZone = GlassBackdropZone.BOTTOM
            ) {
                emptyHintContent()
            }
        } else {
            BoxWithConstraints(
                modifier = Modifier
                    .then(if (isSideDock) Modifier.fillMaxHeight() else Modifier.fillMaxWidth())
                    .padding(vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                val maxDockSpan = if (isSideDock) maxHeight else computeMaxDockWidthDp(maxWidth.value).dp
                val containerSpan = if (isSideDock) maxHeight else maxWidth.coerceAtMost(maxDockSpan)
                val hasDockSurface = appearance.dockOpacityPercent > 0
                val rawAvailableSpanDp = computeEffectiveDockAvailableWidthDp(
                    containerWidthDp = containerSpan.value,
                    hasDockSurface = hasDockSurface
                )
                val effectiveAvailableSpanDp = if (isSideDock && normalizedDock.showLabels && dockItems.isNotEmpty()) {
                    (rawAvailableSpanDp - dockItems.size * 22f).coerceAtLeast(160f)
                } else {
                    rawAvailableSpanDp
                }
                val desiredDockIconDp = normalizedDock.iconSizeDp.toFloat() * dockEditScale
                val metrics = remember(dockItems.size, effectiveAvailableSpanDp, desiredDockIconDp) {
                    computeDockMetrics(
                        itemCount = dockItems.size,
                        availableWidthDp = effectiveAvailableSpanDp,
                        desiredIconDp = desiredDockIconDp
                    )
                }
                GlassSurfaceContainer(
                    appearance = appearance,
                    opacityPercent = appearance.dockOpacityPercent,
                    shape = RoundedCornerShape(dockCornerDp.dp),
                    contentKind = if (normalizedDock.showLabels) GlassContentKind.TEXT_SURFACE else GlassContentKind.ICON_CHROME,
                    backdropZone = GlassBackdropZone.BOTTOM,
                    modifier = if (isSideDock) Modifier.heightIn(max = maxDockSpan) else Modifier.widthIn(max = maxDockSpan)
                ) {
                    val scrollState = rememberScrollState()
                    val containerContentModifier = Modifier
                        .padding(
                            horizontal = if (hasDockSurface) 12.dp else 0.dp,
                            vertical = if (hasDockSurface) (if (isEditMode) 4.dp else 8.dp) else 0.dp
                        )
                        .then(
                            when {
                                !metrics.isScrollable -> Modifier
                                isSideDock -> Modifier.verticalScroll(scrollState)
                                else -> Modifier.horizontalScroll(scrollState)
                            }
                        )
                    val dockItemsContent: @Composable () -> Unit = {
                    val dockShadowAlpha = LocalWallpaperPalette.current?.let {
                        WallpaperColorExtractor.adaptiveTextShadowAlpha(it.bottomLuminance)
                    } ?: 0.75f
                    val density = LocalDensity.current
                    val haptics = LocalHapticFeedback.current
                    val slotStepPx = with(density) { (metrics.slotWidthDp + metrics.spacingDp).dp.toPx() }
                    var draggingItemId by remember { mutableStateOf<String?>(null) }
                    var dragOffsetAxis by remember { mutableFloatStateOf(0f) }
                    val currentOnReorder by rememberUpdatedState(onReorder)
                    LaunchedEffect(isEditMode) {
                        if (!isEditMode) {
                            draggingItemId = null
                            dragOffsetAxis = 0f
                        }
                    }
                    val dragTargetIdx by remember(dockItems, slotStepPx, isSideDock) {
                        derivedStateOf {
                            val startIdx = draggingItemId?.let { id -> dockItems.indexOfFirst { it.id == id } } ?: -1
                            if (startIdx >= 0) {
                                computeDockDragTargetIndex(
                                    startIndex = startIdx,
                                    dragOffsetXPx = dragOffsetAxis,
                                    slotStepPx = slotStepPx,
                                    itemCount = dockItems.size
                                )
                            } else {
                                -1
                            }
                        }
                    }
                    val draggingIndex = draggingItemId?.let { id -> dockItems.indexOfFirst { it.id == id } } ?: -1
                    dockItems.forEachIndexed { index, item ->
                        key(item.id) {
                        val isSuggested = ar.carpincho.launcher.domain.search.AppSuggestionsEngine.isSuggestedDockItemId(item.id)
                        val isDraggingThis = isEditMode && draggingItemId == item.id
                        val isDropTarget = isEditMode && draggingItemId != null && !isDraggingThis && index == dragTargetIdx
                        val shiftSlots = if (isEditMode && draggingIndex >= 0 && !isDraggingThis) {
                            computeDockLiveShiftSlots(
                                itemIndex = index,
                                draggingIndex = draggingIndex,
                                targetIndex = dragTargetIdx
                            )
                        } else {
                            0
                        }
                        val animatedShiftPx by animateFloatAsState(
                            targetValue = shiftSlots * slotStepPx,
                            animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMedium),
                            label = "dockLiveShift"
                        )
                        var itemOriginInRoot by remember(item.id) { mutableStateOf(Offset.Zero) }
                        var lastDragPointerInRoot by remember(item.id) { mutableStateOf<Offset?>(null) }
                        val dragReorderModifier = if (isEditMode && dockItems.size > 1 || isEditMode && onDropItemToGrid != null) {
                            Modifier
                                .onGloballyPositioned { coords ->
                                    itemOriginInRoot = coords.positionInRoot()
                                }
                                .zIndex(if (isDraggingThis) 10f else 0f)
                                .graphicsLayer {
                                    if (isDraggingThis) {
                                        if (isSideDock) {
                                            translationY = dragOffsetAxis
                                        } else {
                                            translationX = dragOffsetAxis
                                        }
                                        scaleX = 1.06f
                                        scaleY = 1.06f
                                    } else if (animatedShiftPx != 0f) {
                                        if (isSideDock) {
                                            translationY = animatedShiftPx
                                        } else {
                                            translationX = animatedShiftPx
                                        }
                                    }
                                }
                                .pointerInput(isEditMode, isSideDock, item.id, index, dockItems.size, slotStepPx) {
                                    detectDragGestures(
                                        onDragStart = { startOffset ->
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            draggingItemId = item.id
                                            dragOffsetAxis = 0f
                                            lastDragPointerInRoot = itemOriginInRoot + startOffset
                                        },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            dragOffsetAxis += resolveDockDragAxisDelta(
                                                isSideDock = isSideDock,
                                                dragAmountX = dragAmount.x,
                                                dragAmountY = dragAmount.y
                                            )
                                            lastDragPointerInRoot = itemOriginInRoot + change.position
                                        },
                                        onDragEnd = {
                                            val dropPointer = lastDragPointerInRoot
                                            val handledExternal = if (
                                                dropPointer != null &&
                                                dockBoundsInRoot?.contains(dropPointer) == false
                                            ) {
                                                onDropItemToGrid?.invoke(item.id, dropPointer) == true
                                            } else {
                                                false
                                            }
                                            if (!handledExternal) {
                                                val targetIdx = computeDockDragTargetIndex(
                                                    startIndex = index,
                                                    dragOffsetXPx = dragOffsetAxis,
                                                    slotStepPx = slotStepPx,
                                                    itemCount = dockItems.size
                                                )
                                                if (isSuggested) {
                                                    val suggestedApp = (item as? DockItem.DockApp)?.let { appsByKey[it.componentKey] }
                                                    if (suggestedApp != null) {
                                                        onPinSuggestedApp?.invoke(suggestedApp, targetIdx.coerceAtMost(pinnedCount))
                                                    }
                                                } else {
                                                    val clampedTarget = targetIdx.coerceAtMost((pinnedCount - 1).coerceAtLeast(0))
                                                    if (clampedTarget != index) {
                                                        currentOnReorder(index, clampedTarget)
                                                    }
                                                }
                                            }
                                            draggingItemId = null
                                            dragOffsetAxis = 0f
                                            lastDragPointerInRoot = null
                                        },
                                        onDragCancel = {
                                            draggingItemId = null
                                            dragOffsetAxis = 0f
                                            lastDragPointerInRoot = null
                                        }
                                    )
                                }
                        } else {
                            Modifier
                        }
                        Box(
                            modifier = Modifier
                                .width(metrics.slotWidthDp.dp)
                                .then(
                                    if (isDropTarget) {
                                        Modifier.border(
                                            width = 1.5.dp,
                                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.75f),
                                            shape = RoundedCornerShape(14.dp)
                                        )
                                    } else {
                                        Modifier
                                    }
                                )
                                .then(dragReorderModifier),
                            contentAlignment = Alignment.TopEnd
                        ) {
                            when (item) {
                                is DockItem.DockApp -> {
                                    val app = appsByKey[item.componentKey]
                                    val appLabel = app?.label ?: item.packageName
                                    var isFocused by remember(item.id) { mutableStateOf(false) }
                                    val dockHoverSource = remember(item.id) { MutableInteractionSource() }
                                    val isHovered by dockHoverSource.collectIsHoveredAsState()
                                    val dockAppAnchorHolder = remember(item.id) {
                                        arrayOfNulls<FolderAnchorBoundsPx>(1)
                                    }
                                    val openDockAppMenu: () -> Unit = {
                                        if (app != null && onAppLongPress != null) {
                                            onAppLongPress(app, item, dockAppAnchorHolder[0])
                                        } else if (!ar.carpincho.launcher.domain.search.AppSuggestionsEngine.isSuggestedDockItemId(item.id)) {
                                            menuForDockId = item.id
                                        }
                                    }
                                    AppIconTile(
                                        componentKey = item.componentKey,
                                        label = appLabel,
                                        iconCache = iconCache,
                                        iconShape = iconShape,
                                        useThemedIcons = useThemedIcons,
                                        iconSize = metrics.iconSizeDp.dp,
                                        labelGap = 4.dp,
                                        showLabel = normalizedDock.showLabels,
                                        shadowAlpha = dockShadowAlpha,
                                        priority = IconLoadPriority.DOCK,
                                        modifier = Modifier
                                            .onGloballyPositioned { coords ->
                                                val r = coords.boundsInRoot()
                                                dockAppAnchorHolder[0] = FolderAnchorBoundsPx(
                                                    left = r.left,
                                                    top = r.top,
                                                    right = r.right,
                                                    bottom = r.bottom
                                                )
                                            }
                                            .clip(RoundedCornerShape(14.dp))
                                            .hoverable(dockHoverSource)
                                            .background(
                                                if (isHovered) Color.White.copy(alpha = 0.14f) else Color.Transparent,
                                                RoundedCornerShape(14.dp)
                                            )
                                            .onFocusChanged { isFocused = it.isFocused }
                                            .focusable()
                                            .onPreviewKeyEvent { keyEvent ->
                                                if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                                when (keyEvent.key) {
                                                    Key.Enter, Key.NumPadEnter, Key.DirectionCenter, Key.Spacebar -> {
                                                        if (isEditMode) openDockAppMenu()
                                                        else if (app != null) onLaunchApp(app)
                                                        true
                                                    }
                                                    Key.Menu -> {
                                                        openDockAppMenu()
                                                        true
                                                    }
                                                    else -> false
                                                }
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
                                            .onSecondaryClick(item.id) { openDockAppMenu() }
                                            .combinedClickable(
                                                onClickLabel = if (isEditMode) "Opciones de $appLabel" else "Abrir $appLabel",
                                                onLongClickLabel = "Opciones de $appLabel",
                                                onClick = {
                                                    if (isEditMode) openDockAppMenu()
                                                    else if (app != null) onLaunchApp(app)
                                                },
                                                onLongClick = { openDockAppMenu() }
                                            )
                                    )
                                }

                                is DockItem.DockFolder -> {
                                    val dockFolderAnchorHolder = remember(item.id) {
                                        arrayOfNulls<FolderAnchorBoundsPx>(1)
                                    }
                                    var isFocused by remember(item.id) { mutableStateOf(false) }
                                    val folderHoverSource = remember(item.id) { MutableInteractionSource() }
                                    val isFolderHovered by folderHoverSource.collectIsHoveredAsState()
                                    val dockCoverApp = remember(item.appKeys, item.coverAppKey, appsByKey) {
                                        ar.carpincho.launcher.domain.model.resolveEffectiveCoverAppKey(item.appKeys, item.coverAppKey)
                                            ?.let { appsByKey[it] }
                                    }
                                    FolderIconTile(
                                        name = item.name,
                                        appKeys = item.appKeys,
                                        appsByKey = appsByKey,
                                        iconCache = iconCache,
                                        iconShape = iconShape,
                                        coverAppKey = item.coverAppKey,
                                        useThemedIcons = useThemedIcons,
                                        iconSize = metrics.iconSizeDp.dp,
                                        labelGap = 4.dp,
                                        showLabel = normalizedDock.showLabels,
                                        appearance = appearance,
                                        sortMode = sortMode,
                                        appLaunchCounts = appLaunchCounts,
                                        shadowAlpha = dockShadowAlpha,
                                        priority = IconLoadPriority.DOCK,
                                        modifier = Modifier
                                            .onGloballyPositioned { coords ->
                                                val r = coords.boundsInRoot()
                                                dockFolderAnchorHolder[0] = FolderAnchorBoundsPx(
                                                    left = r.left,
                                                    top = r.top,
                                                    right = r.right,
                                                    bottom = r.bottom
                                                )
                                            }
                                            .clip(RoundedCornerShape(14.dp))
                                            .hoverable(folderHoverSource)
                                            .background(
                                                if (isFolderHovered) Color.White.copy(alpha = 0.14f) else Color.Transparent,
                                                RoundedCornerShape(14.dp)
                                            )
                                            .onFocusChanged { isFocused = it.isFocused }
                                            .focusable()
                                            .onPreviewKeyEvent { keyEvent ->
                                                if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                                when (keyEvent.key) {
                                                    Key.Enter, Key.NumPadEnter, Key.DirectionCenter, Key.Spacebar -> {
                                                        onOpenDockFolder(
                                                            GridItem.FolderItem(
                                                                id = item.id,
                                                                name = item.name,
                                                                appKeys = item.appKeys,
                                                                col = 0,
                                                                row = 0
                                                            ),
                                                            dockFolderAnchorHolder[0]
                                                        )
                                                        true
                                                    }
                                                    Key.Menu -> {
                                                        menuForDockId = item.id
                                                        true
                                                    }
                                                    else -> false
                                                }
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
                                            .onSecondaryClick(item.id) { menuForDockId = item.id }
                                            .then(
                                                if (dockCoverApp != null && !isEditMode) {
                                                    Modifier.pointerInput(item.id, dockCoverApp.componentKey) {
                                                        var dragY = 0f
                                                        var launched = false
                                                        detectVerticalDragGestures(
                                                            onDragStart = { dragY = 0f; launched = false },
                                                            onVerticalDrag = { _, dy ->
                                                                dragY += dy
                                                                if (!launched && dragY < -24.dp.toPx()) {
                                                                    launched = true
                                                                    onLaunchApp(dockCoverApp)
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
                                                onLongClickLabel = "Opciones de carpeta ${item.name}",
                                                onClick = {
                                                    onOpenDockFolder(
                                                        GridItem.FolderItem(
                                                            id = item.id,
                                                            name = item.name,
                                                            appKeys = item.appKeys,
                                                            col = 0,
                                                            row = 0,
                                                            coverAppKey = item.coverAppKey
                                                        ),
                                                        dockFolderAnchorHolder[0]
                                                    )
                                                },
                                                onLongClick = { menuForDockId = item.id }
                                            )
                                    )
                                }
                            }

                            if (isEditMode && isSuggested) {
                                val suggestedApp = (item as? DockItem.DockApp)?.let { appsByKey[it.componentKey] }
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clickable(enabled = suggestedApp != null) {
                                            if (suggestedApp != null) {
                                                onPinSuggestedApp?.invoke(suggestedApp, null)
                                            }
                                        },
                                    contentAlignment = Alignment.TopEnd
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(20.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.secondaryContainer),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Add,
                                            contentDescription = stringResource(R.string.context_pin_dock),
                                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
                                }
                            } else if (isEditMode) {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clickable { onRemove(item.id) },
                                    contentAlignment = Alignment.TopEnd
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(20.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.errorContainer),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = stringResource(R.string.dock_remove),
                                            tint = MaterialTheme.colorScheme.onErrorContainer,
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
                                }
                            } else if (appearance.showNotificationBadges) {
                                val badgeCount = when (item) {
                                    is DockItem.DockApp -> ar.carpincho.launcher.domain.model.NotificationBadgeHelper.countForComponentKey(
                                        notificationCounts,
                                        item.componentKey
                                    )
                                    is DockItem.DockFolder -> ar.carpincho.launcher.domain.model.NotificationBadgeHelper.countForFolder(
                                        notificationCounts,
                                        item.appKeys
                                    )
                                }
                                if (badgeCount > 0) {
                                    ar.carpincho.launcher.ui.components.NotificationBadgeDot(count = badgeCount)
                                } else if (isSuggested) {
                                    Box(
                                        modifier = Modifier
                                            .padding(top = 2.dp, end = 4.dp)
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.85f))
                                            .border(1.dp, MaterialTheme.colorScheme.surface.copy(alpha = 0.9f), CircleShape)
                                    )
                                }
                            } else if (isSuggested) {
                                Box(
                                    modifier = Modifier
                                        .padding(top = 2.dp, end = 4.dp)
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.85f))
                                        .border(1.dp, MaterialTheme.colorScheme.surface.copy(alpha = 0.9f), CircleShape)
                                )
                            }

                            DropdownMenu(
                                expanded = menuForDockId == item.id && !isSuggested,
                                onDismissRequest = { menuForDockId = null }
                            ) {
                                if (index > 0) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.dock_move_left)) },
                                        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null) },
                                        onClick = {
                                            menuForDockId = null
                                            onReorder(index, index - 1)
                                        }
                                    )
                                }
                                if (index < pinnedCount - 1) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.dock_move_right)) },
                                        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.ArrowForward, null) },
                                        onClick = {
                                            menuForDockId = null
                                            onReorder(index, index + 1)
                                        }
                                    )
                                }
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.dock_remove)) },
                                        leadingIcon = { Icon(Icons.Rounded.DeleteOutline, null) },
                                        onClick = {
                                            menuForDockId = null
                                            onRemove(item.id)
                                        }
                                    )
                                }
                            }
                        }
                    }
                    }
                    if (isSideDock) {
                        Column(
                            modifier = containerContentModifier,
                            verticalArrangement = Arrangement.spacedBy(metrics.spacingDp.dp, Alignment.CenterVertically),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            dockItemsContent()
                        }
                    } else {
                        Row(
                            modifier = containerContentModifier,
                            horizontalArrangement = Arrangement.spacedBy(metrics.spacingDp.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            dockItemsContent()
                        }
                    }
                }
            }
        }
    }
}
