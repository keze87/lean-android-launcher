/**
 * Qué hace: Encapsula el espacio principal de páginas del escritorio (HorizontalPager, gestos de rueda/pan, grilla por página e indicador).
 * Cómo se usa: Invocar HomePagerWorkspace desde LauncherRoot.
 */
package ar.carpincho.launcher.ui.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.DecayAnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ar.carpincho.launcher.R
import ar.carpincho.launcher.domain.grid.GridEngine
import ar.carpincho.launcher.domain.model.AppSortMode
import ar.carpincho.launcher.domain.model.AppearanceConfig
import ar.carpincho.launcher.domain.model.GridConfig
import ar.carpincho.launcher.domain.model.HomePageModel
import ar.carpincho.launcher.domain.model.InstalledApp
import ar.carpincho.launcher.domain.model.LayoutProfile
import ar.carpincho.launcher.domain.model.WeatherState
import ar.carpincho.launcher.domain.model.WeatherWidgetConfig
import ar.carpincho.launcher.ui.components.Icons
import ar.carpincho.launcher.ui.components.LauncherMotionTokens
import ar.carpincho.launcher.ui.settings.SettingsActivity
import ar.carpincho.launcher.ui.settings.SettingsDestination
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

@Composable
internal fun HomePagerWorkspace(
    vm: LauncherViewModel,
    overlayState: HomeOverlayState,
    scope: CoroutineScope,
    pagerState: PagerState,
    displayPages: List<HomePageModel>,
    activeProfile: LayoutProfile,
    gridConfig: GridConfig,
    appsByKey: ImmutableMap<String, InstalledApp>,
    appearance: AppearanceConfig,
    weather: WeatherState,
    weatherConfig: WeatherWidgetConfig,
    sortMode: AppSortMode,
    launchCountsImmutable: ImmutableMap<String, Int>,
    homeLayout: HomeLayoutSpec,
    pageCount: Int,
    currentRealPage: Int,
    isCyclic: Boolean,
    showAddPageCardInEdit: Boolean,
    isLoaded: Boolean,
    isReducedMotion: Boolean,
    isDraggingOnGrid: Boolean,
    canSinglePagePan: Boolean,
    singlePagePan: Animatable<Float, AnimationVector1D>,
    panDecaySpec: DecayAnimationSpec<Float>,
    dockBoundsInRoot: Rect?,
    lastFocusedGridItemId: String?,
    restoreFocusTrigger: Int,
    onGridBoundsChanged: (Rect) -> Unit,
    onDraggingOnGridChanged: (Boolean) -> Unit,
    onDockDropHoverChanged: (Boolean) -> Unit,
    onFocusedGridItemChanged: (String) -> Unit,
    animateToRealPage: suspend (Int) -> Unit,
    onRequestConfigureNativeWidget: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    Column(modifier = modifier) {
        val panSnapTarget = remember { MutableStateFlow<Float?>(null) }
        LaunchedEffect(canSinglePagePan) {
            if (!canSinglePagePan) {
                panSnapTarget.value = null
                return@LaunchedEffect
            }
            panSnapTarget.filterNotNull().collectLatest { target ->
                singlePagePan.snapTo(target)
            }
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .onGloballyPositioned { coords -> onGridBoundsChanged(coords.boundsInRoot()) }
                .pointerInput(pageCount, isCyclic, currentRealPage, overlayState.isEditMode, isDraggingOnGrid) {
                    if (pageCount <= 1 || isDraggingOnGrid) return@pointerInput
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.type == PointerEventType.Scroll) {
                                val delta = event.changes.firstOrNull()?.scrollDelta ?: Offset.Zero
                                val pageDelta = resolveMouseWheelPageDelta(delta.x, delta.y)
                                if (pageDelta != 0) {
                                    val target = if (isCyclic) {
                                        GridEngine.cyclicPageIndex(currentRealPage + pageDelta, pageCount)
                                    } else {
                                        (currentRealPage + pageDelta).coerceIn(0, pageCount - 1)
                                    }
                                    if (target != currentRealPage) {
                                        scope.launch { animateToRealPage(target) }
                                    }
                                }
                            }
                        }
                    }
                }
                .pointerInput(canSinglePagePan) {
                    if (!canSinglePagePan) return@pointerInput
                    val velocityTracker = VelocityTracker()
                    detectHorizontalDragGestures(
                        onDragStart = { velocityTracker.resetTracking() },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            velocityTracker.addPosition(change.uptimeMillis, change.position)
                            val widthPx = size.width.toFloat().coerceAtLeast(1f)
                            panSnapTarget.value = (singlePagePan.value - dragAmount / widthPx).coerceIn(0f, 1f)
                        },
                        onDragEnd = {
                            val widthPx = size.width.toFloat().coerceAtLeast(1f)
                            val vel = -velocityTracker.calculateVelocity().x / widthPx
                            scope.launch {
                                singlePagePan.updateBounds(0f, 1f)
                                singlePagePan.animateDecay(initialVelocity = vel, animationSpec = panDecaySpec)
                            }
                        },
                        onDragCancel = { velocityTracker.resetTracking() }
                    )
                }
        ) {
            val pageEditScale by animateFloatAsState(
                targetValue = computeEditModePageScale(overlayState.isEditMode),
                animationSpec = if (isReducedMotion) snap() else LauncherMotionTokens.editModeSpring(),
                label = "editPageScale"
            )
            if (isLoaded) {
                HorizontalPager(
                    state = pagerState,
                    beyondViewportPageCount = 1,
                    userScrollEnabled = (pageCount > 1 || showAddPageCardInEdit) && !isDraggingOnGrid,
                    contentPadding = if (overlayState.isEditMode) PaddingValues(horizontal = 12.dp) else PaddingValues(0.dp),
                    pageSpacing = if (overlayState.isEditMode) 8.dp else 0.dp,
                    key = { virtualIdx ->
                        if (showAddPageCardInEdit && virtualIdx == pageCount) {
                            "edit-add-page-card"
                        } else {
                            val realIdx = if (isCyclic) GridEngine.cyclicPageIndex(virtualIdx, pageCount) else virtualIdx
                            val pageId = displayPages.getOrNull(realIdx)?.id ?: "page-$realIdx"
                            if (isCyclic) "cyclic-$virtualIdx-$pageId" else pageId
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                ) { virtualIdx ->
                    if (showAddPageCardInEdit && virtualIdx == pageCount) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = pageEditScale
                                    scaleY = pageEditScale
                                }
                                .clip(RoundedCornerShape(24.dp))
                                .border(1.5.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(24.dp))
                                .background(Color.Black.copy(alpha = 0.16f), RoundedCornerShape(24.dp))
                                .clickable { vm.workspace.addPage() },
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = stringResource(R.string.add_page_label),
                                    tint = Color.White,
                                    modifier = Modifier.size(36.dp)
                                )
                                Text(
                                    text = stringResource(R.string.add_page_label),
                                    color = Color.White,
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                        }
                        return@HorizontalPager
                    }
                    val pageIdx = if (isCyclic) GridEngine.cyclicPageIndex(virtualIdx, pageCount) else virtualIdx
                    val page = displayPages.getOrNull(pageIdx) ?: return@HorizontalPager
                    val allowNativeWidgets by remember(virtualIdx, pageCount, isCyclic, pagerState) {
                        derivedStateOf {
                            if (!isCyclic || pageCount != 2) {
                                true
                            } else {
                                GridEngine.shouldHostNativeWidgetsOnVirtualPage(
                                    virtualIdx = virtualIdx,
                                    currentVirtualPage = pagerState.currentPage,
                                    currentPageOffsetFraction = pagerState.currentPageOffsetFraction,
                                    pageCount = pageCount,
                                    isCyclic = isCyclic
                                )
                            }
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = pageEditScale
                                scaleY = pageEditScale
                            }
                            .then(
                                if (overlayState.isEditMode) {
                                    Modifier
                                        .clip(RoundedCornerShape(24.dp))
                                        .border(1.5.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(24.dp))
                                        .background(Color.Black.copy(alpha = 0.12f), RoundedCornerShape(24.dp))
                                } else {
                                    Modifier
                                }
                            )
                    ) {
                        CompositionLocalProvider(LocalAllowNativeWidgets provides allowNativeWidgets) {
                            HomeGridPage(
                                page = page,
                                gridConfig = gridConfig,
                                appsByKey = appsByKey,
                                iconCache = vm.iconLoader,
                                iconShape = appearance.iconShape,
                                useThemedIcons = appearance.useThemedIcons,
                                appearance = appearance,
                                weather = weather,
                                weatherConfig = weatherConfig,
                                isForegroundFlow = vm.isForeground,
                                isCurrentPage = pageIdx == currentRealPage,
                                isEditMode = overlayState.isEditMode,
                                selectedWidgetId = overlayState.selectedWidgetId,
                                widgetController = vm.widgetHost,
                                callbacks = HomeGridCallbacks(
                                    onEnterEditMode = { overlayState.isEditMode = true },
                                    onExitEditMode = {
                                        overlayState.selectedWidgetId = null
                                        overlayState.isEditMode = false
                                    },
                                    onLaunchApp = vm::launchApp,
                                    onAppQuickMenu = { app, item ->
                                        overlayState.contextMenuTarget = AppMenuRequest(
                                            app,
                                            item,
                                            page.id,
                                            quickMode = true,
                                            anchorBounds = overlayState.pendingAppMenuAnchor
                                        )
                                    },
                                    onAppLongPress = { app, item ->
                                        overlayState.contextMenuTarget = AppMenuRequest(
                                            app,
                                            item,
                                            page.id,
                                            quickMode = false,
                                            anchorBounds = overlayState.pendingAppMenuAnchor
                                        )
                                    },
                                    onOpenFolder = { folder, anchor ->
                                        overlayState.openFolderAnchor = anchor
                                        overlayState.openFolderTarget = page.id to folder.id
                                    },
                                    onFolderEditMenu = { folder, anchor ->
                                        overlayState.folderMenuTarget = FolderMenuRequest(
                                            folder = folder,
                                            pageId = page.id,
                                            pageIndex = pageIdx,
                                            anchorBounds = anchor
                                        )
                                    },
                                    onOpenWeatherDetail = { overlayState.showWeatherDetail = true },
                                    onSelectWidgetForResize = { overlayState.selectedWidgetId = it },
                                    onResizeWidget = { id, bounds -> vm.workspace.resizeWidget(page.id, id, bounds) },
                                    onConfigureWidget = { widget -> onRequestConfigureNativeWidget(widget.appWidgetId) },
                                    onConfigureWeatherWidget = {
                                        context.startActivity(
                                            SettingsActivity.createIntent(context, SettingsDestination.WEATHER)
                                        )
                                    },
                                    onMoveItem = { id, col, row ->
                                        if (!activeProfile.isDerivedOnlyLayout) {
                                            vm.workspace.moveGridItem(page.id, id, page.id, col, row)
                                        }
                                    },
                                    onMoveItemToPageDelta = { id, delta ->
                                        if (!activeProfile.isDerivedOnlyLayout) {
                                            if (shouldOfferNewPageOnEdgeMove(isCyclic, pageCount, pageIdx, delta)) {
                                                overlayState.pendingNewPageMove = PendingNewPageMove(pageId = page.id, itemId = id)
                                            } else {
                                                val targetIdx = if (isCyclic) {
                                                    GridEngine.cyclicPageIndex(pageIdx + delta, displayPages.size)
                                                } else {
                                                    (pageIdx + delta).coerceIn(0, displayPages.lastIndex)
                                                }
                                                if (targetIdx != pageIdx && vm.workspace.moveItemToPage(page.id, id, targetIdx)) {
                                                    scope.launch { animateToRealPage(targetIdx) }
                                                }
                                            }
                                        }
                                    },
                                    onNavigatePageDelta = { delta ->
                                        if (pageCount > 1) {
                                            val targetPage = if (isCyclic) {
                                                GridEngine.cyclicPageIndex(currentRealPage + delta, pageCount)
                                            } else {
                                                (currentRealPage + delta).coerceIn(0, pageCount - 1)
                                            }
                                            scope.launch { animateToRealPage(targetPage) }
                                        }
                                    },
                                    onMergeIntoFolder = { src, dst ->
                                        overlayState.pendingFolderCreation = PendingFolderCreation.Merge(page.id, src, dst)
                                    },
                                    onDropAppIntoFolder = { src, folderId -> vm.workspace.dropAppIntoFolder(page.id, src, folderId) },
                                    onRemoveItem = { id -> vm.workspace.removeGridItem(page.id, id) },
                                    onDraggingChanged = { dragging ->
                                        onDraggingOnGridChanged(dragging)
                                        if (dragging) {
                                            overlayState.contextMenuTarget = null
                                            overlayState.folderMenuTarget = null
                                        }
                                    },
                                    onGridItemFocused = onFocusedGridItemChanged,
                                    onCaptureAppMenuAnchor = { overlayState.pendingAppMenuAnchor = it },
                                    isPointOverDock = { pointer -> dockBoundsInRoot?.contains(pointer) == true },
                                    onDockDropHoverChanged = onDockDropHoverChanged,
                                    onDropItemToDock = { itemId -> vm.workspace.moveGridItemToDock(page.id, itemId) }
                                ),
                                canDragToPrevPage = if (isCyclic) pageCount > 1 else pageIdx > 0,
                                canDragToNextPage = if (isCyclic) pageCount > 1 else pageIdx < displayPages.lastIndex,
                                restoreFocusItemId = lastFocusedGridItemId,
                                restoreFocusTrigger = restoreFocusTrigger,
                                homeLayout = homeLayout,
                                labelFontSp = homeLayout.labelFontSp,
                                sortMode = sortMode,
                                appLaunchCounts = launchCountsImmutable
                            )
                        }
                    }
                }
            }
        }

        PageIndicatorBar(
            pageCount = pageCount,
            currentPage = currentRealPage,
            style = gridConfig.pageIndicatorStyle,
            onSelectPage = { targetReal ->
                scope.launch { animateToRealPage(targetReal) }
            },
            modifier = Modifier.align(Alignment.CenterHorizontally),
            appearance = appearance,
            isEditMode = overlayState.isEditMode
        )
    }
}
