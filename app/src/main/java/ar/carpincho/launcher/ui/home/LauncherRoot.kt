/**
 * Qué hace: Orquestador raíz de la interfaz Material 3 del launcher: pager cíclico, modo edición, dock adaptativo y sheets.
 * Cómo se usa: Invocar desde MainActivity dentro de CarpinchoTheme pasando el LauncherViewModel y callbacks de ActivityResult.
 */
package ar.carpincho.launcher.ui.home

import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.rememberSplineBasedDecay
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import ar.carpincho.launcher.ui.components.Icons
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ar.carpincho.launcher.R
import ar.carpincho.launcher.data.apps.AppRepository
import ar.carpincho.launcher.data.apps.IconLoadPriority
import ar.carpincho.launcher.data.apps.AdaptiveIconCache
import ar.carpincho.launcher.data.apps.buildPrewarmRequests
import ar.carpincho.launcher.data.persistence.SystemWallpaperBootMirror
import ar.carpincho.launcher.domain.grid.GridEngine
import ar.carpincho.launcher.domain.model.AppearanceConfig
import ar.carpincho.launcher.domain.model.GridItem
import ar.carpincho.launcher.domain.model.HomeGestureAction
import ar.carpincho.launcher.domain.model.IconShape
import ar.carpincho.launcher.domain.model.InstalledApp
import ar.carpincho.launcher.domain.model.AppSortMode
import ar.carpincho.launcher.domain.model.SurfaceStyle
import ar.carpincho.launcher.state.AddAppOutcome
import ar.carpincho.launcher.ui.components.AppContextMenuSheet
import ar.carpincho.launcher.ui.components.AppIconTile
import ar.carpincho.launcher.ui.components.FolderContextMenuSheet
import ar.carpincho.launcher.ui.components.IconThemeColors
import ar.carpincho.launcher.ui.components.LocalIconThemeColors
import ar.carpincho.launcher.ui.components.CarpinchoEmptyStateCard
import ar.carpincho.launcher.ui.components.EmptyStateKind
import ar.carpincho.launcher.ui.components.FolderAnchorBoundsPx
import ar.carpincho.launcher.ui.components.FolderOverlay
import ar.carpincho.launcher.ui.components.LauncherGlassDialogOverlay
import ar.carpincho.launcher.ui.components.GlassBackdropState
import ar.carpincho.launcher.ui.components.GlassBackdropZone
import ar.carpincho.launcher.ui.components.GlassContentKind
import ar.carpincho.launcher.ui.components.GlassSurfaceContainer
import ar.carpincho.launcher.ui.components.LauncherMotionTokens
import ar.carpincho.launcher.ui.components.LocalGlassBackdropState
import ar.carpincho.launcher.ui.components.buildSharedBackdropBlurRenderEffect
import ar.carpincho.launcher.ui.components.LocalHighContrastText
import ar.carpincho.launcher.ui.components.LocalReducedGlassEffects
import ar.carpincho.launcher.ui.components.LocalReducedMotion
import ar.carpincho.launcher.ui.components.rememberSystemEffectsState
import ar.carpincho.launcher.ui.components.LocalScrollableWidgetTouchHandler
import ar.carpincho.launcher.ui.components.FolderTargetOption
import ar.carpincho.launcher.ui.components.computeFolderOverlayLayoutSpec
import ar.carpincho.launcher.ui.search.AppSearchOverlay
import ar.carpincho.launcher.ui.settings.SettingsActivity
import ar.carpincho.launcher.ui.settings.SettingsDestination
import ar.carpincho.launcher.ui.weather.WeatherDetailSheet
import ar.carpincho.launcher.ui.widgets.WidgetPickerSheet
import ar.carpincho.launcher.widgets.WidgetProviderOption
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

internal fun computeEditModePageScale(isEditMode: Boolean): Float = if (isEditMode) 0.88f else 1f

internal fun resolveMouseWheelPageDelta(scrollDeltaX: Float, scrollDeltaY: Float): Int = when {
    scrollDeltaX > 0.2f -> 1
    scrollDeltaX < -0.2f -> -1
    else -> 0
}

internal fun isSearchShortcut(key: Key, isCtrlPressed: Boolean): Boolean =
    isCtrlPressed && key == Key.F

@Composable
fun LauncherRoot(
    vm: LauncherViewModel,
    homeIntentTrigger: Int,
    initialUseSystemWallpaper: Boolean = false,
    physicalKeyboardSearchTrigger: Pair<Int, String>? = null,
    onOverlayVisibilityChanged: (Boolean) -> Unit = {},
    onRequestAddNativeWidget: (WidgetProviderOption, Int, Int, Int) -> Unit,
    onRequestConfigureNativeWidget: (Int) -> Unit = {},
    onOpenSettings: () -> Unit,
    onOpenWallpapers: () -> Unit
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val scope = rememberCoroutineScope()

    val initialSnapshot = remember(vm) { vm.currentStateSnapshot() }
    val appearance by remember(vm) { vm.state.map { it.appearance }.distinctUntilChanged() }
        .collectAsStateWithLifecycle(initialValue = initialSnapshot.appearance)
    val wallpaperConfig by remember(vm) { vm.state.wallpaperSliceFlow() }
        .collectAsStateWithLifecycle(initialValue = HomeWallpaperSlice.from(initialSnapshot.wallpaperConfig))
    val weatherConfig by remember(vm) { vm.state.map { it.weatherConfig }.distinctUntilChanged() }
        .collectAsStateWithLifecycle(initialValue = initialSnapshot.weatherConfig)
    val gestures by remember(vm) { vm.state.map { it.gestures }.distinctUntilChanged() }
        .collectAsStateWithLifecycle(initialValue = initialSnapshot.gestures)
    val dockItems by remember(vm) { vm.state.map { it.dockItems }.distinctUntilChanged() }
        .collectAsStateWithLifecycle(initialValue = initialSnapshot.dockItems)
    val hiddenPackages by remember(vm) { vm.state.map { it.hiddenPackages }.distinctUntilChanged() }
        .collectAsStateWithLifecycle(initialValue = initialSnapshot.hiddenPackages)
    val sortMode by remember(vm) { vm.state.map { it.sortMode }.distinctUntilChanged() }
        .collectAsStateWithLifecycle(initialValue = initialSnapshot.sortMode)
    val cyclicPages by remember(vm) { vm.state.map { it.cyclicPages }.distinctUntilChanged() }
        .collectAsStateWithLifecycle(initialValue = initialSnapshot.cyclicPages)
    val displayPages by vm.displayPages.collectAsStateWithLifecycle()
    val isLoaded by vm.isLoaded.collectAsStateWithLifecycle()
    val installedApps by vm.installedApps.collectAsStateWithLifecycle()
    val appsByKey by vm.appsByKey.collectAsStateWithLifecycle()
    val appsCatalogVersion by vm.appsCatalogVersion.collectAsStateWithLifecycle()
    val weather by vm.weather.collectAsStateWithLifecycle()
    val activeProfile by vm.activeProfile.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }

    val overlayState = remember { HomeOverlayState() }
    var pendingScrollToPage by remember { mutableStateOf<Int?>(null) }
    val hasAnyOverlayOpen by remember(overlayState) { derivedStateOf { overlayState.hasAnyOverlayOpen } }

    LaunchedEffect(hasAnyOverlayOpen) {
        onOverlayVisibilityChanged(hasAnyOverlayOpen)
    }

    LaunchedEffect(physicalKeyboardSearchTrigger) {
        val trigger = physicalKeyboardSearchTrigger ?: return@LaunchedEffect
        if (!hasAnyOverlayOpen && trigger.second.isNotEmpty()) {
            overlayState.searchInitialQuery = trigger.second
            overlayState.showSearch = true
        }
    }

    val visibleApps = remember(installedApps, hiddenPackages) {
        installedApps.filter { it.packageName !in hiddenPackages }.toImmutableList()
    }
    val gridConfig by remember(vm, activeProfile) { vm.state.map { it.gridConfigFor(activeProfile) }.distinctUntilChanged() }
        .collectAsStateWithLifecycle(initialValue = initialSnapshot.gridConfigFor(activeProfile))
    val dockConfig by remember(vm, activeProfile) { vm.state.map { it.dockConfigFor(activeProfile) }.distinctUntilChanged() }
        .collectAsStateWithLifecycle(initialValue = initialSnapshot.dockConfigFor(activeProfile))
    val pageCount = displayPages.size.coerceAtLeast(1)
    val isCyclic = cyclicPages && pageCount > 1
    val showAddPageCardInEdit = overlayState.isEditMode && !isCyclic
    val pagerPageCount = if (isCyclic) GridEngine.CYCLIC_VIRTUAL_COUNT else pageCount + (if (showAddPageCardInEdit) 1 else 0)
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { pagerPageCount })
    val currentRealPage = if (isCyclic) {
        GridEngine.cyclicPageIndex(pagerState.currentPage, pageCount)
    } else {
        pagerState.currentPage.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
    }

    var lastRealPage by remember { mutableIntStateOf(0) }
    var lastVisiblePageId by remember { mutableStateOf<String?>(null) }
    var lastVisibleAnchorItemId by remember { mutableStateOf<String?>(null) }
    var syncedPageCount by remember { mutableIntStateOf(pageCount) }
    var syncedIsCyclic by remember { mutableStateOf(isCyclic) }
    var isRecentering by remember { mutableStateOf(false) }

    val useThemedIcons = appearance.useThemedIcons
    val effectiveThemedBg = if (useThemedIcons) MaterialTheme.colorScheme.primaryContainer.toArgb() else 0
    val effectiveThemedFg = if (useThemedIcons) MaterialTheme.colorScheme.onPrimaryContainer.toArgb() else 0
    val legacyBg = MaterialTheme.colorScheme.surfaceVariant.toArgb()
    val density = LocalDensity.current
    val isForeground by vm.isForeground.collectAsStateWithLifecycle()

    LaunchedEffect(pagerState.settledPage, pagerState.isScrollInProgress) {
        if (!pagerState.isScrollInProgress && !isRecentering &&
            syncedPageCount == pageCount && syncedIsCyclic == isCyclic
        ) {
            lastRealPage = if (isCyclic) {
                GridEngine.cyclicPageIndex(pagerState.settledPage, pageCount)
            } else {
                pagerState.settledPage.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
            }
            val settledPageModel = displayPages.getOrNull(lastRealPage)
            lastVisiblePageId = settledPageModel?.id
            lastVisibleAnchorItemId = settledPageModel?.items?.firstOrNull()?.id
        }
    }

    suspend fun animateToRealPage(targetReal: Int) {
        val target = if (isCyclic) {
            GridEngine.virtualPageForReal(pagerState.currentPage, targetReal, pageCount)
        } else {
            targetReal.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
        }
        pagerState.animateScrollToPage(target)
    }

    // Al cargar, rotar o redimensionar, mantenemos al usuario en la página del ítem que estaba viendo
    LaunchedEffect(isLoaded, isCyclic, pageCount, activeProfile, displayPages) {
        isRecentering = true
        try {
            val resolvedReal = GridEngine.resolvePageIndexAfterResize(
                anchorItemId = lastVisibleAnchorItemId,
                previousPageId = lastVisiblePageId,
                previousPageIndex = lastRealPage,
                newPages = displayPages
            )
            lastRealPage = resolvedReal
            val target = if (isCyclic) {
                GridEngine.recenterCyclicPage(resolvedReal, pageCount)
            } else {
                resolvedReal
            }
            if (pagerState.currentPage != target) {
                pagerState.scrollToPage(target)
            }
            syncedPageCount = pageCount
            syncedIsCyclic = isCyclic
        } finally {
            isRecentering = false
        }
    }

    // Mostrar mensajes con Snackbar usando flujo de eventos únicos
    LaunchedEffect(vm) {
        vm.toastEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    // Volver al inicio ante pulsación del botón HOME del sistema
    LaunchedEffect(homeIntentTrigger) {
        if (homeIntentTrigger == 0) return@LaunchedEffect
        overlayState.dismissAllOverlays()
        overlayState.isEditMode = false
        overlayState.selectedWidgetId = null
        if (currentRealPage != 0) {
            animateToRealPage(0)
        }
    }

    BackHandler(enabled = true) {
        when {
            overlayState.pendingNewPageMove != null -> overlayState.pendingNewPageMove = null
            overlayState.pendingFolderRename != null -> overlayState.pendingFolderRename = null
            overlayState.pendingFolderCreation != null -> overlayState.pendingFolderCreation = null
            overlayState.folderMenuTarget != null -> overlayState.folderMenuTarget = null
            overlayState.contextMenuTarget != null -> overlayState.contextMenuTarget = null
            overlayState.openFolderTarget != null -> {
                overlayState.openFolderTarget = null
                overlayState.openFolderAnchor = null
            }
            overlayState.showAddAppDialog -> overlayState.showAddAppDialog = false
            overlayState.showWidgetPicker -> overlayState.showWidgetPicker = false
            overlayState.showWeatherDetail -> overlayState.showWeatherDetail = false
            overlayState.showSearch -> overlayState.showSearch = false
            overlayState.selectedWidgetId != null -> overlayState.selectedWidgetId = null
            overlayState.isEditMode -> overlayState.isEditMode = false
            currentRealPage != 0 -> scope.launch {
                animateToRealPage(0)
            }
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val wDp = maxWidth.value.toInt()
        val hDp = maxHeight.value.toInt()
        val separatingFold = ar.carpincho.launcher.ui.components.rememberSeparatingFoldInfo()
        val windowLayoutInfo = remember(wDp, hDp, separatingFold) {
            ar.carpincho.launcher.domain.model.WindowLayoutInfo.resolve(wDp, hDp, separatingFold)
        }
        LaunchedEffect(windowLayoutInfo.widthDp, windowLayoutInfo.heightDp) {
            vm.updateWindowMetrics(windowLayoutInfo.widthDp, windowLayoutInfo.heightDp)
        }

        val layoutDir = LocalLayoutDirection.current
        val combinedInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
        val homeInsets = HomeWindowInsetsDp(
            top = with(density) { combinedInsets.getTop(density).toDp().value },
            bottom = with(density) { combinedInsets.getBottom(density).toDp().value },
            start = with(density) { combinedInsets.getLeft(density, layoutDir).toDp().value },
            end = with(density) { combinedInsets.getRight(density, layoutDir).toDp().value }
        )
        val homeLayout = computeHomeLayout(
            windowWidthDp = maxWidth.value,
            windowHeightDp = maxHeight.value,
            insets = homeInsets,
            gridConfig = gridConfig,
            dockConfig = dockConfig,
            fontScale = density.fontScale,
            isEditMode = overlayState.isEditMode
        )
        val approxCellWidthDp = homeLayout.cellWidthDp
        val approxCellHeightDp = homeLayout.cellHeightDp

        val effectiveGridIconDp = homeLayout.effectiveIconSizeDp
        val effectiveGridIconPx = AdaptiveIconCache.quantizeSizePx(
            with(density) { effectiveGridIconDp.dp.roundToPx() }
        )
        val dockIconPx = AdaptiveIconCache.quantizeSizePx(
            with(density) { dockConfig.iconSizeDp.dp.roundToPx() }
        )
        val folderIconPx = AdaptiveIconCache.quantizeSizePx(
            with(density) {
                computeFolderOverlayLayoutSpec(
                    folderColumns = gridConfig.folderColumns,
                    gridIconSizeDp = gridConfig.iconSizeDp,
                    availableWidthDp = maxWidth.value
                ).iconSizeDp.dp.roundToPx()
            }.coerceAtMost(256)
        )
        val openFolderKeys = remember(overlayState.openFolderTarget, displayPages, dockItems) {
            val (pageId, folderId) = overlayState.openFolderTarget ?: return@remember emptyList()
            if (pageId == "dock") {
                dockItems
                    .filterIsInstance<ar.carpincho.launcher.domain.model.DockItem.DockFolder>()
                    .firstOrNull { it.id == folderId }
                    ?.appKeys
                    .orEmpty()
            } else {
                displayPages
                    .firstOrNull { it.id == pageId }
                    ?.items
                    ?.filterIsInstance<GridItem.FolderItem>()
                    ?.firstOrNull { it.id == folderId }
                    ?.appKeys
                    .orEmpty()
            }
        }
        val prewarmRequests = remember(
            displayPages,
            dockItems,
            lastRealPage,
            isCyclic,
            openFolderKeys,
            effectiveGridIconPx,
            dockIconPx,
            folderIconPx
        ) {
            buildPrewarmRequests(
                pages = displayPages,
                dockItems = dockItems,
                currentPageIndex = lastRealPage,
                isCyclic = isCyclic,
                openFolderAppKeys = openFolderKeys,
                gridIconPx = effectiveGridIconPx,
                dockIconPx = dockIconPx,
                folderIconPx = folderIconPx
            )
        }
        LaunchedEffect(
            isLoaded,
            isForeground,
            prewarmRequests,
            appearance.iconShape,
            useThemedIcons,
            effectiveThemedBg,
            effectiveThemedFg,
            legacyBg
        ) {
            if (!isLoaded || !isForeground || prewarmRequests.isEmpty()) return@LaunchedEffect
            delay(200L)
            vm.prewarmIconsWithSizes(
                items = prewarmRequests,
                shape = appearance.iconShape,
                useThemedIcons = useThemedIcons,
                themedBgColor = effectiveThemedBg,
                themedFgColor = effectiveThemedFg,
                legacyBgColor = legacyBg
            )
        }

        // 1. Fondo Wallhaven / local con parallax (multi-página o 1 página)
        val activeWallUrl = wallpaperConfig.currentWallpaperUrl.takeIf { it.isNotBlank() }
            ?: wallpaperConfig.defaultWallpaperUri.takeIf { it.isNotBlank() }
        val fallbackWallUrl = wallpaperConfig.defaultWallpaperUri.takeIf { it.isNotBlank() }
        val singlePagePan = remember { Animatable(0.5f) }
        val panDecaySpec = rememberSplineBasedDecay<Float>()

        val effectiveUseSystemWallpaper = SystemWallpaperBootMirror.resolveEffectiveUseSystemWallpaper(
            isLoaded = isLoaded,
            persistedValue = wallpaperConfig.useSystemWallpaper,
            bootMirrorValue = initialUseSystemWallpaper
        )

        val wallpaperBackdropLayer = rememberGraphicsLayer()
        val blurredWallpaperLayer = rememberGraphicsLayer()
        val sceneBackdropLayer = rememberGraphicsLayer()
        val blurredSceneLayer = rememberGraphicsLayer()
        val homeBackdropState = remember { GlassBackdropState() }
        val sceneBackdropState = remember { GlassBackdropState() }
        val tiltOffsetState = remember { mutableStateOf(Offset.Zero) }
        val systemEffects = rememberSystemEffectsState(context)
        val isReducedGlass = systemEffects.reducedGlass(appearance.reduceGlassEffects)
        val isReducedMotion = systemEffects.reducedMotion
        val isHighContrastText = systemEffects.isHighContrastTextEnabled
        val sharedBlurDownscale = 0.25f
        val effectiveBlurDp = if (isReducedGlass) minOf(appearance.glassBlurDp, 8) else appearance.glassBlurDp
        val sharedBlurEffect = remember(effectiveBlurDp, density.density) {
            buildSharedBackdropBlurRenderEffect(
                blurDp = effectiveBlurDp,
                density = density.density,
                downscaleFactor = sharedBlurDownscale
            )
        }
        blurredWallpaperLayer.renderEffect = sharedBlurEffect
        blurredSceneLayer.renderEffect = sharedBlurEffect
        val colorScheme = MaterialTheme.colorScheme
        val iconThemeColors = remember(
            colorScheme.primaryContainer,
            colorScheme.onPrimaryContainer,
            colorScheme.surfaceVariant
        ) {
            IconThemeColors(
                themedBgColor = colorScheme.primaryContainer.toArgb(),
                themedFgColor = colorScheme.onPrimaryContainer.toArgb(),
                legacyBgColor = colorScheme.surfaceVariant.toArgb()
            )
        }
        val needsGlassBackdrop = !effectiveUseSystemWallpaper &&
            appearance.surfaceStyle != SurfaceStyle.STANDARD &&
            !isReducedGlass
        val homeBackdropBumpRunnable = remember(hostView, homeBackdropState) {
            Runnable { homeBackdropState.bumpVersionIfDue(SystemClock.uptimeMillis()) }
        }
        val sceneBackdropBumpRunnable = remember(hostView, sceneBackdropState) {
            Runnable { sceneBackdropState.bumpVersionIfDue(SystemClock.uptimeMillis()) }
        }
        homeBackdropState.layer = if (needsGlassBackdrop) blurredWallpaperLayer else null
        homeBackdropState.downscaleFactor = sharedBlurDownscale
        homeBackdropState.isPreBlurred = true
        val backdropModifier = if (needsGlassBackdrop) {
            Modifier
                .fillMaxSize()
                .onGloballyPositioned { coords ->
                    val next = coords.positionInRoot()
                    if (homeBackdropState.originInRoot != next) {
                        homeBackdropState.originInRoot = next
                    }
                }
                .drawWithContent {
                    wallpaperBackdropLayer.record {
                        this@drawWithContent.drawContent()
                    }
                    val scaledSize = androidx.compose.ui.unit.IntSize(
                        width = (size.width * sharedBlurDownscale).toInt().coerceAtLeast(1),
                        height = (size.height * sharedBlurDownscale).toInt().coerceAtLeast(1)
                    )
                    blurredWallpaperLayer.record(size = scaledSize) {
                        scale(scale = sharedBlurDownscale, pivot = Offset.Zero) {
                            drawLayer(wallpaperBackdropLayer)
                        }
                    }
                    hostView.post(homeBackdropBumpRunnable)
                    drawLayer(wallpaperBackdropLayer)
                }
        } else {
            Modifier.fillMaxSize()
        }

        val resolvedOpenFolder = remember(overlayState.openFolderTarget, displayPages, dockItems) {
            overlayState.openFolderTarget?.let { (pageId, folderId) ->
                if (pageId == "dock") {
                    dockItems.filterIsInstance<ar.carpincho.launcher.domain.model.DockItem.DockFolder>()
                        .firstOrNull { it.id == folderId }
                        ?.let { df ->
                            GridItem.FolderItem(
                                id = df.id,
                                name = df.name,
                                appKeys = df.appKeys,
                                col = 0,
                                row = 0,
                                coverAppKey = df.coverAppKey
                            )
                        }
                } else {
                    displayPages.firstOrNull { it.id == pageId }
                        ?.items?.firstOrNull { it.id == folderId } as? GridItem.FolderItem
                }
            }
        }

        LaunchedEffect(overlayState.openFolderTarget, resolvedOpenFolder) {
            if (overlayState.openFolderTarget != null && resolvedOpenFolder == null) {
                overlayState.openFolderTarget = null
                overlayState.openFolderAnchor = null
            }
        }

        var lastValidFolderRender by remember {
            mutableStateOf<Pair<Pair<String, String>, GridItem.FolderItem>?>(null)
        }
        var lastValidFolderAnchor by remember {
            mutableStateOf<FolderAnchorBoundsPx?>(null)
        }
        val currentOpenTarget = overlayState.openFolderTarget
        if (currentOpenTarget != null && resolvedOpenFolder != null) {
            lastValidFolderRender = currentOpenTarget to resolvedOpenFolder
            lastValidFolderAnchor = overlayState.openFolderAnchor
        }

        val isFolderOpen = overlayState.openFolderTarget != null && resolvedOpenFolder != null
        val recordSceneBackdrop = shouldRecordSceneBackdrop(
            needsGlassBackdrop = needsGlassBackdrop,
            isFolderOpen = isFolderOpen,
            isSearchOpen = overlayState.showSearch,
            isWeatherOpen = overlayState.showWeatherDetail,
            isWidgetPickerOpen = overlayState.showWidgetPicker,
            isContextMenuOpen = overlayState.contextMenuTarget != null || overlayState.folderMenuTarget != null,
            isAddAppOpen = overlayState.showAddAppDialog
        )
        var sceneFrozenForOverlay by remember { mutableStateOf(false) }
        LaunchedEffect(recordSceneBackdrop) {
            if (!recordSceneBackdrop) {
                sceneFrozenForOverlay = false
            }
        }
        val sceneBackdropModifier = if (recordSceneBackdrop) {
            Modifier
                .fillMaxSize()
                .onGloballyPositioned { coords ->
                    val next = coords.positionInRoot()
                    if (sceneBackdropState.originInRoot != next) {
                        sceneBackdropState.originInRoot = next
                    }
                }
                .drawWithContent {
                    if (!sceneFrozenForOverlay) {
                        sceneBackdropLayer.record {
                            this@drawWithContent.drawContent()
                        }
                        val scaledSize = androidx.compose.ui.unit.IntSize(
                            width = (size.width * sharedBlurDownscale).toInt().coerceAtLeast(1),
                            height = (size.height * sharedBlurDownscale).toInt().coerceAtLeast(1)
                        )
                        blurredSceneLayer.record(size = scaledSize) {
                            scale(scale = sharedBlurDownscale, pivot = Offset.Zero) {
                                drawLayer(sceneBackdropLayer)
                            }
                        }
                        sceneFrozenForOverlay = true
                        hostView.post(sceneBackdropBumpRunnable)
                        drawLayer(sceneBackdropLayer)
                    } else {
                        drawContent()
                    }
                }
        } else {
            Modifier.fillMaxSize()
        }

        val needsLaunchCounts = sortMode == AppSortMode.MOST_USED || (dockConfig.enabled && dockConfig.useSuggestedApps)
        val appLaunchCounts = if (needsLaunchCounts) {
            remember(vm) { vm.state.map { it.appLaunchCounts }.distinctUntilChanged() }
                .collectAsStateWithLifecycle(initialValue = initialSnapshot.appLaunchCounts).value
        } else {
            emptyMap()
        }
        val launchCountsImmutable = remember(appLaunchCounts) { appLaunchCounts.toImmutableMap() }
        var isTouchingScrollableWidget by remember { mutableStateOf(false) }

        val searchBlurEffect = remember(overlayState.showSearch, isReducedGlass, density.density) {
            if (overlayState.showSearch && !isReducedGlass) {
                buildSharedBackdropBlurRenderEffect(
                    blurDp = 22,
                    density = density.density,
                    downscaleFactor = 1f
                )
            } else {
                null
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { renderEffect = searchBlurEffect }
        ) {
        Box(modifier = sceneBackdropModifier) {
            Box(modifier = backdropModifier) {
                WallpaperParallaxLayer(
                    wallpaperUrl = activeWallUrl,
                    fallbackUrl = fallbackWallUrl,
                    pageFractionProvider = {
                        computePagerPageFraction(
                            currentPage = pagerState.currentPage,
                            currentPageOffsetFraction = pagerState.currentPageOffsetFraction,
                            pageCount = pageCount,
                            isCyclic = isCyclic,
                            singlePagePan = singlePagePan.value
                        )
                    },
                    pageCount = pageCount,
                    enableParallax = wallpaperConfig.enableParallax,
                    allowSinglePageParallax = wallpaperConfig.enableSinglePageScrollParallax,
                    enableTiltParallax = wallpaperConfig.enableTiltParallax,
                    useSystemWallpaper = effectiveUseSystemWallpaper,
                    onPaletteExtracted = vm::updateWallpaperPalette,
                    onWallpaperLoadFailed = vm.wallpaper::onWallpaperLoadFailed,
                    onBackdropTransformTick = { hostView.post(homeBackdropBumpRunnable) },
                    externalTiltState = tiltOffsetState,
                    pauseTilt = false,
                    isPowerSaveMode = systemEffects.isPowerSaveMode
                )
            }

        // 2. Contenido principal: barra superior (edición) + páginas + indicador + dock
        val verticalSwipeThresholdPx = with(LocalDensity.current) { 48.dp.toPx() }
        val shadeController = remember(context) { ReflectionNotificationShadeController(context) }
        fun executeHomeGesture(action: HomeGestureAction) {
            when (action) {
                HomeGestureAction.NONE -> Unit
                HomeGestureAction.NOTIFICATIONS -> {
                    if (!shadeController.expandNotificationsPanel()) {
                        vm.showToast("No se pudo abrir el panel de notificaciones en este dispositivo")
                    }
                }
                HomeGestureAction.SEARCH -> {
                    overlayState.searchInitialQuery = ""
                    overlayState.showSearch = true
                }
                HomeGestureAction.ROTATE_WALLPAPER -> vm.wallpaper.rotateWallpaperNow()
                HomeGestureAction.OPEN_SETTINGS -> onOpenSettings()
                HomeGestureAction.OPEN_WALLPAPERS -> onOpenWallpapers()
                HomeGestureAction.QUICK_SETTINGS -> {
                    if (!shadeController.expandSettingsPanel()) {
                        vm.showToast("No se pudo abrir ajustes rápidos en este dispositivo")
                    }
                }
                HomeGestureAction.TOGGLE_DOCK -> {
                    vm.workspace.updateDockConfig(activeProfile, dockConfig.copy(enabled = !dockConfig.enabled))
                }
            }
        }

        val scrollableWidgetTouchHandler = remember {
            { touching: Boolean -> isTouchingScrollableWidget = touching }
        }
        val activeHapticFeedback = LocalHapticFeedback.current
        val effectiveHapticFeedback = remember(activeHapticFeedback, appearance.hapticsEnabled) {
            if (appearance.hapticsEnabled) {
                activeHapticFeedback
            } else {
                object : HapticFeedback {
                    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) = Unit
                }
            }
        }
        CompositionLocalProvider(
            LocalHapticFeedback provides effectiveHapticFeedback,
            LocalGlassBackdropState provides homeBackdropState,
            LocalReducedGlassEffects provides isReducedGlass,
            LocalReducedMotion provides isReducedMotion,
            LocalHighContrastText provides isHighContrastText,
            LocalScrollableWidgetTouchHandler provides scrollableWidgetTouchHandler,
            LocalIconThemeColors provides iconThemeColors,
            ar.carpincho.launcher.ui.components.LocalWindowLayoutInfo provides windowLayoutInfo
        ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onPreviewKeyEvent { keyEvent ->
                    if (keyEvent.type == KeyEventType.KeyDown &&
                        isSearchShortcut(keyEvent.key, keyEvent.isCtrlPressed) &&
                        !hasAnyOverlayOpen
                    ) {
                        overlayState.searchInitialQuery = ""
                        overlayState.showSearch = true
                        return@onPreviewKeyEvent true
                    }
                    if (keyEvent.type == KeyEventType.KeyDown && keyEvent.key == Key.Escape) {
                        when {
                            overlayState.selectedWidgetId != null -> {
                                overlayState.selectedWidgetId = null
                                true
                            }
                            overlayState.isEditMode -> {
                                overlayState.isEditMode = false
                                true
                            }
                            else -> false
                        }
                    } else {
                        false
                    }
                }
        ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal))
                .pointerInput(overlayState.isEditMode, gestures.doubleTap) {
                    if (!overlayState.isEditMode && gestures.doubleTap != HomeGestureAction.NONE) {
                        detectTapGestures(
                            onDoubleTap = { executeHomeGesture(gestures.doubleTap) }
                        )
                    }
                }
                .pointerInput(overlayState.isEditMode, verticalSwipeThresholdPx, gestures) {
                    if (!overlayState.isEditMode) {
                        var verticalDragAccumulated = 0f
                        var verticalGestureTriggered = false
                        detectVerticalDragGestures(
                            onDragStart = {
                                verticalDragAccumulated = 0f
                                verticalGestureTriggered = false
                            },
                            onVerticalDrag = { _, dragAmount ->
                                if (!shouldTriggerHomeVerticalGesture(
                                        isEditMode = overlayState.isEditMode,
                                        isTouchingScrollableWidget = isTouchingScrollableWidget,
                                        alreadyTriggered = verticalGestureTriggered
                                    )
                                ) {
                                    return@detectVerticalDragGestures
                                }
                                verticalDragAccumulated += dragAmount
                                if (verticalDragAccumulated > verticalSwipeThresholdPx) {
                                    verticalGestureTriggered = true
                                    executeHomeGesture(gestures.swipeDown)
                                } else if (verticalDragAccumulated < -verticalSwipeThresholdPx) {
                                    verticalGestureTriggered = true
                                    executeHomeGesture(gestures.swipeUp)
                                }
                            }
                        )
                    }
                }
        ) {
            // Área de páginas (una página a la vez en todos los factores de forma)
            var isDraggingOnGrid by remember { mutableStateOf(false) }
            var lastFocusedGridItemId by remember { mutableStateOf<String?>(null) }
            var restoreFocusTrigger by remember { mutableIntStateOf(0) }
            var hadOverlayOpen by remember { mutableStateOf(false) }
            val anyOverlayOpen = isFolderOpen || overlayState.showSearch || overlayState.showWeatherDetail || overlayState.showWidgetPicker
            LaunchedEffect(anyOverlayOpen) {
                if (anyOverlayOpen) {
                    hadOverlayOpen = true
                } else if (hadOverlayOpen) {
                    hadOverlayOpen = false
                    if (lastFocusedGridItemId != null) {
                        restoreFocusTrigger++
                    }
                }
            }
            LaunchedEffect(overlayState.isEditMode) {
                if (!overlayState.isEditMode) {
                    isDraggingOnGrid = false
                }
            }
            val canSinglePagePan = pageCount == 1 &&
                wallpaperConfig.enableParallax &&
                !wallpaperConfig.enableTiltParallax &&
                wallpaperConfig.enableSinglePageScrollParallax &&
                !overlayState.isEditMode &&
                !isDraggingOnGrid
            val isSideDock = dockConfig.enabled && (
                homeLayout.dockPlacement == ar.carpincho.launcher.domain.model.DockPlacement.START ||
                    homeLayout.dockPlacement == ar.carpincho.launcher.domain.model.DockPlacement.END
                )
            val recentAppKeys = if (dockConfig.enabled && dockConfig.useSuggestedApps && !overlayState.isEditMode) {
                remember(vm) { vm.state.map { it.recentAppKeys }.distinctUntilChanged() }
                    .collectAsStateWithLifecycle(initialValue = initialSnapshot.recentAppKeys).value
            } else {
                emptyList()
            }
            val suggestedApps = remember(
                dockItems,
                dockConfig.useSuggestedApps,
                dockConfig.maxSlots,
                overlayState.isEditMode,
                visibleApps,
                recentAppKeys,
                appLaunchCounts
            ) {
                if (dockConfig.useSuggestedApps && !overlayState.isEditMode) {
                    val pinnedDockKeys = ar.carpincho.launcher.domain.search.AppSuggestionsEngine
                        .pinnedDockComponentKeys(dockItems)
                    ar.carpincho.launcher.domain.search.AppSuggestionsEngine.suggest(
                        visibleApps = visibleApps,
                        recentAppKeys = recentAppKeys,
                        launchCounts = appLaunchCounts,
                        excludedComponentKeys = pinnedDockKeys,
                        limit = dockConfig.maxSlots
                    )
                } else {
                    emptyList()
                }
            }
            val suggestedComponentKeys = remember(suggestedApps) {
                suggestedApps.mapTo(mutableSetOf()) { it.componentKey }
            }
            val projectedDisplayPages = remember(displayPages, suggestedComponentKeys, overlayState.isEditMode) {
                ar.carpincho.launcher.domain.search.AppSuggestionsEngine.projectPagesForSuggestedDock(
                    pages = displayPages,
                    suggestedComponentKeys = suggestedComponentKeys,
                    isEditMode = overlayState.isEditMode
                )
            }
            val dockImmutableItems = remember(
                dockItems,
                dockConfig.useSuggestedApps,
                overlayState.isEditMode,
                suggestedApps
            ) {
                if (dockConfig.useSuggestedApps && !overlayState.isEditMode) {
                    suggestedApps.map { app ->
                        ar.carpincho.launcher.domain.model.DockItem.DockApp(
                            id = ar.carpincho.launcher.domain.search.AppSuggestionsEngine
                                .suggestedDockItemId(app.componentKey),
                            componentKey = app.componentKey,
                            packageName = app.packageName
                        )
                    }.toImmutableList()
                } else {
                    dockItems.toImmutableList()
                }
            }
            var dockBoundsInRoot by remember { mutableStateOf<Rect?>(null) }
            var gridBoundsInRoot by remember { mutableStateOf<Rect?>(null) }
            var isDraggingOverDock by remember { mutableStateOf(false) }
            val dockBlock: @Composable () -> Unit = {
                if (dockConfig.enabled) {
                    PersistentDock(
                    dockItems = dockImmutableItems,
                    dockConfig = dockConfig,
                    appsByKey = appsByKey,
                    iconCache = vm.iconLoader,
                    iconShape = appearance.iconShape,
                    useThemedIcons = appearance.useThemedIcons,
                    appearance = appearance,
                    isEditMode = overlayState.isEditMode,
                    onLaunchApp = vm::launchApp,
                    onOpenDockFolder = { folder, anchor ->
                        overlayState.openFolderAnchor = anchor
                        overlayState.openFolderTarget = "dock" to folder.id
                    },
                    onReorder = vm.workspace::reorderDock,
                    onRemove = vm.workspace::removeFromDock,
                    sortMode = sortMode,
                    appLaunchCounts = launchCountsImmutable,
                    placement = homeLayout.dockPlacement,
                    dockCornerDp = homeLayout.shapes.dockCornerDp,
                    onAppLongPress = { app, dockApp, anchor ->
                        overlayState.contextMenuTarget = AppMenuRequest(
                            app = app,
                            gridItem = null,
                            pageId = "dock",
                            quickMode = !overlayState.isEditMode,
                            anchorBounds = anchor,
                            dockItemId = dockApp.id
                        )
                    },
                    onDropItemToGrid = { dockItemId, dropPointerInRoot ->
                        val gridRect = gridBoundsInRoot ?: return@PersistentDock false
                        if (!gridRect.contains(dropPointerInRoot)) return@PersistentDock false
                        val targetPage = displayPages.getOrNull(currentRealPage) ?: return@PersistentDock false
                        val cols = gridConfig.columns.coerceAtLeast(1)
                        val rows = gridConfig.rows.coerceAtLeast(1)
                        val relX = ((dropPointerInRoot.x - gridRect.left) / gridRect.width.coerceAtLeast(1f)).coerceIn(0f, 0.999f)
                        val relY = ((dropPointerInRoot.y - gridRect.top) / gridRect.height.coerceAtLeast(1f)).coerceIn(0f, 0.999f)
                        val col = (relX * cols).toInt().coerceIn(0, cols - 1)
                        val row = (relY * rows).toInt().coerceIn(0, rows - 1)
                        vm.workspace.moveDockItemToPage(dockItemId, targetPage.id, col, row)
                    },
                    isExternalDropTarget = isDraggingOverDock,
                    onBoundsChanged = { dockBoundsInRoot = it }
                    )
                }
            }
            val pagerAndIndicatorBlock: @Composable (Modifier) -> Unit = { containerModifier ->
                Column(modifier = containerModifier) {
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
                            .onGloballyPositioned { coords -> gridBoundsInRoot = coords.boundsInRoot() }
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
                                val page = projectedDisplayPages.getOrNull(pageIdx) ?: return@HorizontalPager
                                val allowNativeWidgets = GridEngine.shouldHostNativeWidgetsOnVirtualPage(
                                    virtualIdx = virtualIdx,
                                    currentVirtualPage = pagerState.currentPage,
                                    currentPageOffsetFraction = pagerState.currentPageOffsetFraction,
                                    pageCount = pageCount,
                                    isCyclic = isCyclic
                                )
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
                                                overlayState.contextMenuTarget = AppMenuRequest(app, item, page.id, quickMode = true, anchorBounds = overlayState.pendingAppMenuAnchor)
                                            },
                                            onAppLongPress = { app, item ->
                                                overlayState.contextMenuTarget = AppMenuRequest(app, item, page.id, quickMode = false, anchorBounds = overlayState.pendingAppMenuAnchor)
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
                                            onMoveItem = { id, col, row -> vm.workspace.moveGridItem(page.id, id, page.id, col, row) },
                                            onMoveItemToPageDelta = { id, delta ->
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
                                                isDraggingOnGrid = dragging
                                                if (dragging) {
                                                    overlayState.contextMenuTarget = null
                                                    overlayState.folderMenuTarget = null
                                                }
                                            },
                                            onGridItemFocused = { itemId -> lastFocusedGridItemId = itemId },
                                            onCaptureAppMenuAnchor = { overlayState.pendingAppMenuAnchor = it },
                                            isPointOverDock = { pointer -> dockBoundsInRoot?.contains(pointer) == true },
                                            onDockDropHoverChanged = { isDraggingOverDock = it },
                                            onDropItemToDock = { itemId -> vm.workspace.moveGridItemToDock(page.id, itemId) }
                                        ),
                                        canDragToPrevPage = if (isCyclic) pageCount > 1 else pageIdx > 0,
                                        canDragToNextPage = if (isCyclic) pageCount > 1 else pageIdx < displayPages.lastIndex,
                                        restoreFocusItemId = lastFocusedGridItemId,
                                        restoreFocusTrigger = restoreFocusTrigger,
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

            val searchPillBlock: @Composable () -> Unit = {
                if (dockConfig.showSearchPill && !overlayState.isEditMode) {
                    GlassSurfaceContainer(
                        appearance = appearance,
                        opacityPercent = appearance.dockOpacityPercent,
                        shape = RoundedCornerShape(22.dp),
                        contentKind = GlassContentKind.ICON_CHROME,
                        backdropZone = GlassBackdropZone.BOTTOM,
                        modifier = Modifier
                            .padding(horizontal = 24.dp, vertical = 4.dp)
                            .widthIn(max = if (isSideDock) 112.dp else 320.dp)
                            .clickable { overlayState.showSearch = true }
                    ) {
                        Row(
                            modifier = Modifier
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = stringResource(R.string.edit_action_search_apps),
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(18.dp)
                            )
                            if (!isSideDock) {
                                Text(
                                    text = stringResource(R.string.search_apps_hint),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            if (isSideDock) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    if (homeLayout.dockPlacement == ar.carpincho.launcher.domain.model.DockPlacement.START) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            searchPillBlock()
                            dockBlock()
                        }
                    }
                    pagerAndIndicatorBlock(Modifier.weight(1f))
                    if (homeLayout.dockPlacement == ar.carpincho.launcher.domain.model.DockPlacement.END) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            searchPillBlock()
                            dockBlock()
                        }
                    }
                }
            } else {
                pagerAndIndicatorBlock(Modifier.weight(1f).fillMaxWidth())
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    searchPillBlock()
                }
                dockBlock()
            }

            AnimatedVisibility(
                visible = overlayState.isEditMode,
                enter = if (isReducedMotion) fadeIn(snap()) else fadeIn(LauncherMotionTokens.sheetSpring()) + slideInVertically(
                    initialOffsetY = { it / 3 },
                    animationSpec = LauncherMotionTokens.sheetSpring()
                ),
                exit = if (isReducedMotion) fadeOut(snap()) else fadeOut(tween(140)) + slideOutVertically(
                    targetOffsetY = { it / 3 },
                    animationSpec = tween(140)
                )
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding(),
                    contentAlignment = Alignment.Center
                ) {
                    EditModeTopBar(
                        availableWidthDp = wDp.toFloat(),
                        sortMode = sortMode,
                        onAddWidget = { overlayState.showWidgetPicker = true },
                        onAddApp = { overlayState.showAddAppDialog = true },
                        onSearch = { overlayState.showSearch = true },
                        onToggleSort = vm.workspace::toggleSortMode,
                        onWallpapers = onOpenWallpapers,
                        onSettings = onOpenSettings,
                        onDone = {
                            overlayState.selectedWidgetId = null
                            overlayState.isEditMode = false
                        },
                        appearance = appearance
                    )
                }
            }
        }
        }
        }
        }

        // Los overlays flotantes refractan/desenfocan la escena completa (fondo + íconos + widgets + dock)
        }
        sceneBackdropState.layer = if (recordSceneBackdrop) blurredSceneLayer else null
        sceneBackdropState.downscaleFactor = sharedBlurDownscale
        sceneBackdropState.isPreBlurred = true
        CompositionLocalProvider(
            LocalGlassBackdropState provides sceneBackdropState,
            LocalReducedGlassEffects provides isReducedGlass,
            LocalReducedMotion provides isReducedMotion,
            LocalHighContrastText provides isHighContrastText,
            LocalIconThemeColors provides iconThemeColors,
            ar.carpincho.launcher.ui.components.LocalWindowLayoutInfo provides windowLayoutInfo
        ) {
        // Carpeta abierta dentro de la misma ventana para heredar LocalGlassBackdropState sin escalar el scrim ni el fondo
        AnimatedVisibility(
            visible = isFolderOpen,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(150))
        ) {
            val activeRender = if (currentOpenTarget != null && resolvedOpenFolder != null) {
                currentOpenTarget to resolvedOpenFolder
            } else {
                lastValidFolderRender
            }
            val activeAnchor = if (currentOpenTarget != null && resolvedOpenFolder != null) {
                overlayState.openFolderAnchor
            } else {
                lastValidFolderAnchor
            }
            if (activeRender != null) {
                val (targetPair, folderToRender) = activeRender
                val (pageId, folderId) = targetPair
                val activeGridConfig = gridConfig
                FolderOverlay(
                    folder = folderToRender,
                    appsByKey = appsByKey,
                    allVisibleApps = visibleApps,
                    iconCache = vm.iconLoader,
                    iconShape = appearance.iconShape,
                    useThemedIcons = appearance.useThemedIcons,
                    appearance = appearance,
                    isEditMode = overlayState.isEditMode,
                    isDockFolder = pageId == "dock",
                    folderColumns = activeGridConfig.folderColumns,
                    folderRows = activeGridConfig.folderRows,
                    gridIconSizeDp = activeGridConfig.iconSizeDp,
                    sortMode = sortMode,
                    appLaunchCounts = launchCountsImmutable,
                    anchorBounds = activeAnchor,
                    contentModifier = Modifier.animateEnterExit(
                        enter = slideInVertically(
                            initialOffsetY = { it / 12 },
                            animationSpec = spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMedium)
                        ) + fadeIn(tween(160)),
                        exit = slideOutVertically(
                            targetOffsetY = { it / 14 },
                            animationSpec = tween(140)
                        ) + fadeOut(tween(120))
                    ),
                    onLaunchApp = vm::launchApp,
                    onAppLongPress = { app ->
                        overlayState.contextMenuTarget = AppMenuRequest(
                            app = app,
                            gridItem = null,
                            pageId = pageId.takeUnless { it == "dock" },
                            quickMode = true
                        )
                    },
                    onRename = { vm.workspace.renameFolder(pageId, folderId, it) },
                    onAddApp = { key -> vm.workspace.addAppToFolder(pageId, folderId, key) },
                    onExtractToPage = { key -> vm.workspace.extractFolderAppToPage(pageId, folderId, key) },
                    onExtractToDock = { key -> vm.workspace.extractFolderAppToDock(pageId, folderId, key) },
                    onReorderApp = { fromIdx, toIdx -> vm.workspace.reorderFolderApps(pageId, folderId, fromIdx, toIdx) },
                    onSetCoverApp = { key -> vm.workspace.setFolderCoverApp(pageId, folderId, key) },
                    onDismiss = {
                        overlayState.openFolderTarget = null
                        overlayState.openFolderAnchor = null
                    }
                )
            }
        }

        AnimatedVisibility(
            visible = overlayState.showSearch,
            enter = if (isReducedMotion) fadeIn(snap()) else fadeIn(tween(180)) + scaleIn(
                initialScale = 0.95f,
                animationSpec = LauncherMotionTokens.searchSpring()
            ) + slideInVertically(
                initialOffsetY = { it / 16 },
                animationSpec = LauncherMotionTokens.searchSpring()
            ),
            exit = if (isReducedMotion) fadeOut(snap()) else fadeOut(tween(140)) + scaleOut(
                targetScale = 0.97f,
                animationSpec = tween(140)
            ) + slideOutVertically(
                targetOffsetY = { it / 20 },
                animationSpec = tween(140)
            )
        ) {
            AppSearchOverlay(
                searchApps = vm::searchApps,
                catalogVersion = appsCatalogVersion,
                hiddenPackages = hiddenPackages,
                iconCache = vm.iconLoader,
                iconShape = appearance.iconShape,
                useThemedIcons = appearance.useThemedIcons,
                appearance = appearance,
                preferredIconSizeDp = gridConfig.iconSizeDp,
                preferredColumns = gridConfig.columns,
                initialQuery = overlayState.searchInitialQuery,
                onLaunchApp = vm::launchApp,
                onAppLongPress = { app ->
                    overlayState.contextMenuTarget = AppMenuRequest(app, gridItem = null, pageId = null, quickMode = false)
                },
                onDismiss = {
                    overlayState.showSearch = false
                    overlayState.searchInitialQuery = ""
                }
            )
        }

        AnimatedVisibility(
            visible = overlayState.showWidgetPicker,
            enter = if (isReducedMotion) fadeIn(snap()) else fadeIn(tween(180)) + scaleIn(
                initialScale = 0.95f,
                animationSpec = LauncherMotionTokens.sheetSpring()
            ),
            exit = if (isReducedMotion) fadeOut(snap()) else fadeOut(tween(140)) + scaleOut(
                targetScale = 0.97f,
                animationSpec = tween(140)
            )
        ) {
            WidgetPickerSheet(
                onLoadProviders = vm::loadGroupedWidgetProviders,
                onLoadPreview = vm::loadWidgetPreviewBitmap,
                gridCols = gridConfig.columns,
                gridRows = gridConfig.rows,
                cellWidthDp = approxCellWidthDp,
                cellHeightDp = approxCellHeightDp,
                pageCount = pageCount,
                currentPageIndex = currentRealPage,
                onAddNativeWidget = { option, cols, rows, targetPage ->
                    onRequestAddNativeWidget(option, cols, rows, targetPage)
                },
                onAddBuiltInWeatherWidget = { targetPage ->
                    if (!vm.workspace.addBuiltInWeatherWidget(targetPage)) {
                        vm.showToast("No hay espacio libre en esa página")
                    }
                },
                onDismiss = { overlayState.showWidgetPicker = false },
                appearance = appearance
            )
        }

        AnimatedVisibility(
            visible = overlayState.showWeatherDetail,
            enter = fadeIn(tween(180)) + scaleIn(
                initialScale = 0.95f,
                animationSpec = spring(dampingRatio = 0.88f, stiffness = Spring.StiffnessMediumLow)
            ),
            exit = fadeOut(tween(140)) + scaleOut(
                targetScale = 0.97f,
                animationSpec = tween(140)
            )
        ) {
            WeatherDetailSheet(
                weather = weather,
                config = weatherConfig,
                onRefresh = vm::requestManualWeatherRefresh,
                onOpenSettings = {
                    overlayState.showWeatherDetail = false
                    try {
                        context.startActivity(
                            SettingsActivity.createIntent(context, SettingsDestination.WEATHER)
                        )
                    } catch (_: Throwable) {
                        // Sin Activity de ajustes disponible
                    }
                },
                onDismiss = { overlayState.showWeatherDetail = false },
                appearance = appearance
            )
        }

        val suggestedDisabledMsg = stringResource(R.string.dock_suggested_disabled_on_pin)
        val dockHiddenMsg = stringResource(R.string.dock_currently_disabled_hint)
        overlayState.contextMenuTarget?.let { req ->
            val app = req.app
            val gridItem = req.gridItem
            var shortcuts by remember(app.packageName) {
                mutableStateOf<List<ar.carpincho.launcher.domain.model.AppShortcutItem>>(emptyList())
            }
            LaunchedEffect(app.packageName) {
                shortcuts = vm.loadAppShortcuts(app.packageName)
            }
            val safePage = req.pageId?.let { id -> displayPages.firstOrNull { it.id == id } }
                ?: displayPages.getOrNull(currentRealPage)
                ?: displayPages.firstOrNull()
                ?: ar.carpincho.launcher.domain.model.HomePageModel(id = "page-1")
            val currentPageId = safePage.id
            val availableFolders = remember(displayPages, dockItems) {
                buildList {
                    displayPages.forEach { p ->
                        p.items.filterIsInstance<GridItem.FolderItem>().forEach { f ->
                            add(FolderTargetOption(p.id, f.id, f.name, f.appKeys.size))
                        }
                    }
                    dockItems.filterIsInstance<ar.carpincho.launcher.domain.model.DockItem.DockFolder>().forEach { df ->
                        add(FolderTargetOption("dock", df.id, "${df.name} (Dock)", df.appKeys.size))
                    }
                }
            }
            AppContextMenuSheet(
                app = app,
                shortcuts = shortcuts.toImmutableList(),
                iconCache = vm.iconLoader,
                iconShape = appearance.iconShape,
                useThemedIcons = appearance.useThemedIcons,
                quickMode = req.quickMode,
                showPageActions = gridItem != null,
                pageCount = pageCount,
                currentPageIndex = currentRealPage,
                availableFolders = availableFolders.toImmutableList(),
                anchorBounds = req.anchorBounds,
                onLaunchShortcut = { shortcut ->
                    overlayState.contextMenuTarget = null
                    vm.launchAppShortcut(shortcut)
                },
                onEnterEditMode = {
                    overlayState.contextMenuTarget = null
                    overlayState.isEditMode = true
                },
                onAddToDock = {
                    overlayState.contextMenuTarget = null
                    if (dockConfig.useSuggestedApps) {
                        vm.workspace.updateDockConfig(activeProfile, dockConfig.copy(useSuggestedApps = false))
                        vm.showToast(suggestedDisabledMsg)
                    }
                    vm.workspace.addAppToDock(app)
                    if (!dockConfig.enabled) {
                        vm.showToast(dockHiddenMsg)
                    }
                },
                onRemoveFromDock = ar.carpincho.launcher.domain.search.AppSuggestionsEngine
                    .removableDockItemId(req.dockItemId)?.let { dockId ->
                        {
                            overlayState.contextMenuTarget = null
                            vm.workspace.removeFromDock(dockId)
                        }
                    },
                onCreateFolder = gridItem?.let { item ->
                    {
                        overlayState.contextMenuTarget = null
                        overlayState.pendingFolderCreation = PendingFolderCreation.Wrap(currentPageId, item.id)
                    }
                },
                onMoveToFolder = { target ->
                    overlayState.contextMenuTarget = null
                    vm.workspace.moveAppToExistingFolder(
                        sourcePageId = req.pageId,
                        sourceAppId = gridItem?.id,
                        componentKey = app.componentKey,
                        targetPageId = target.pageId,
                        targetFolderId = target.folderId
                    )
                },
                onMoveToPage = gridItem?.let { item ->
                    { targetIdx ->
                        overlayState.contextMenuTarget = null
                        if (vm.workspace.moveItemToPage(currentPageId, item.id, targetIdx)) {
                            scope.launch {
                                val nextPagesSize = vm.displayPages.value.size
                                val safeTarget = targetIdx.coerceIn(0, (nextPagesSize - 1).coerceAtLeast(0))
                                animateToRealPage(safeTarget)
                            }
                        }
                    }
                },
                onOpenInfo = {
                    overlayState.contextMenuTarget = null
                    if (!AppRepository.openAppSettings(context, app.packageName)) {
                        vm.showToast("No se pudo abrir la info de ${app.label}")
                    }
                },
                onHideApp = {
                    overlayState.contextMenuTarget = null
                    vm.workspace.hidePackage(app.packageName)
                },
                onDismiss = { overlayState.contextMenuTarget = null },
                appearance = appearance
            )
        }

        overlayState.folderMenuTarget?.let { req ->
            val folder = req.folder
            FolderContextMenuSheet(
                folderName = folder.name,
                itemCount = folder.appKeys.size,
                pageCount = pageCount,
                currentPageIndex = req.pageIndex,
                anchorBounds = req.anchorBounds,
                onOpenFolder = {
                    overlayState.folderMenuTarget = null
                    overlayState.openFolderAnchor = req.anchorBounds
                    overlayState.openFolderTarget = req.pageId to folder.id
                },
                onRenameFolder = {
                    overlayState.folderMenuTarget = null
                    overlayState.pendingFolderRename = PendingFolderRename(
                        pageId = req.pageId,
                        folderId = folder.id,
                        currentName = folder.name
                    )
                },
                onPinToDock = {
                    overlayState.folderMenuTarget = null
                    if (dockConfig.useSuggestedApps) {
                        vm.workspace.updateDockConfig(activeProfile, dockConfig.copy(useSuggestedApps = false))
                        vm.showToast(suggestedDisabledMsg)
                    }
                    vm.workspace.moveGridItemToDock(req.pageId, folder.id)
                    if (!dockConfig.enabled) {
                        vm.showToast(dockHiddenMsg)
                    }
                },
                onMoveToPage = { targetIdx ->
                    overlayState.folderMenuTarget = null
                    if (vm.workspace.moveItemToPage(req.pageId, folder.id, targetIdx)) {
                        scope.launch {
                            val nextPagesSize = vm.displayPages.value.size
                            val safeTarget = targetIdx.coerceIn(0, (nextPagesSize - 1).coerceAtLeast(0))
                            animateToRealPage(safeTarget)
                        }
                    }
                },
                onRemoveFolder = {
                    overlayState.folderMenuTarget = null
                    vm.workspace.removeGridItem(req.pageId, folder.id)
                },
                onDismiss = { overlayState.folderMenuTarget = null },
                appearance = appearance
            )
        }

        if (overlayState.showAddAppDialog) {
            val statePages by remember(vm) { vm.state.map { it.pages }.distinctUntilChanged() }
                .collectAsStateWithLifecycle(initialValue = initialSnapshot.pages)
            val addableApps = remember(visibleApps, statePages, dockItems) {
                GridEngine.filterAddableApps(visibleApps, statePages, dockItems).toImmutableList()
            }
            AddAppPickerDialog(
                pageNumber = currentRealPage + 1,
                addableApps = addableApps,
                iconLoader = vm.iconLoader,
                iconShape = appearance.iconShape,
                useThemedIcons = appearance.useThemedIcons,
                appearance = appearance,
                onSelectApp = { app ->
                    when (vm.workspace.addAppToPage(app, currentRealPage)) {
                        AddAppOutcome.ADDED -> overlayState.showAddAppDialog = false
                        AddAppOutcome.ALREADY_PLACED -> {
                            overlayState.showAddAppDialog = false
                            vm.showToast("Esa app ya está en tu pantalla o dock")
                        }
                        AddAppOutcome.PAGE_FULL -> {
                            vm.showToast("Página llena; probá crear o elegir otra")
                        }
                    }
                },
                onDismiss = { overlayState.showAddAppDialog = false }
            )
        }
        }

        LaunchedEffect(pendingScrollToPage, pageCount) {
            val target = pendingScrollToPage ?: return@LaunchedEffect
            if (target < pageCount) {
                pendingScrollToPage = null
                animateToRealPage(target)
            }
        }

        overlayState.pendingNewPageMove?.let { req ->
            AlertDialog(
                onDismissRequest = { overlayState.pendingNewPageMove = null },
                title = { Text(stringResource(R.string.dialog_create_page_title)) },
                text = {
                    Text(stringResource(R.string.dialog_create_page_body, pageCount + 1))
                },
                confirmButton = {
                    Button(
                        onClick = {
                            val newPageIndex = displayPages.size
                            if (vm.workspace.moveItemToPage(req.pageId, req.itemId, newPageIndex)) {
                                pendingScrollToPage = newPageIndex
                            }
                            overlayState.pendingNewPageMove = null
                        }
                    ) {
                        Text(stringResource(R.string.dialog_create_page_confirm))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { overlayState.pendingNewPageMove = null }) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            )
        }

        overlayState.pendingFolderRename?.let { req ->
            RenameFolderDialog(
                initialName = req.currentName,
                onRename = { nextName ->
                    vm.workspace.renameFolder(req.pageId, req.folderId, nextName)
                    overlayState.pendingFolderRename = null
                },
                onDismiss = { overlayState.pendingFolderRename = null }
            )
        }

        overlayState.pendingFolderCreation?.let { req ->
            CreateFolderDialog(
                request = req,
                onCreate = { chosenName ->
                    when (req) {
                        is PendingFolderCreation.Merge ->
                            vm.workspace.mergeAppsIntoFolder(req.pageId, req.sourceId, req.targetId, chosenName)
                        is PendingFolderCreation.Wrap ->
                            vm.workspace.wrapAppInFolder(req.pageId, req.appId, chosenName)
                    }
                    overlayState.pendingFolderCreation = null
                },
                onDismiss = { overlayState.pendingFolderCreation = null }
            )
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = LauncherDimens.computeSnackbarBottomPaddingDp(dockConfig).dp)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddAppPickerDialog(
    pageNumber: Int,
    addableApps: ImmutableList<InstalledApp>,
    iconLoader: ar.carpincho.launcher.data.apps.IconLoader,
    iconShape: IconShape,
    useThemedIcons: Boolean,
    appearance: AppearanceConfig,
    onSelectApp: (InstalledApp) -> Unit,
    onDismiss: () -> Unit
) {
    val isGlass = appearance.surfaceStyle != SurfaceStyle.STANDARD
    val contentBody: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (isGlass) Modifier.padding(horizontal = 20.dp, vertical = 16.dp) else Modifier.navigationBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp)),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.home_add_app_to_page, pageNumber),
                style = MaterialTheme.typography.titleMedium
            )
            if (addableApps.isEmpty()) {
                CarpinchoEmptyStateCard(
                    kind = EmptyStateKind.EMPTY_COLLECTION,
                    title = stringResource(R.string.home_all_organized_title),
                    description = stringResource(R.string.home_all_organized_desc)
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 84.dp),
                    contentPadding = PaddingValues(vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.heightIn(max = 420.dp)
                ) {
                    items(addableApps, key = { it.componentKey }) { app ->
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (isGlass) androidx.compose.ui.graphics.Color.Transparent else MaterialTheme.colorScheme.surface,
                                onClick = { onSelectApp(app) }
                            ) {
                                AppIconTile(
                                    componentKey = app.componentKey,
                                    label = app.label,
                                    iconCache = iconLoader,
                                    iconShape = iconShape,
                                    useThemedIcons = useThemedIcons,
                                    iconSize = 52.dp,
                                    labelGap = 4.dp,
                                    showLabel = true,
                                    labelColor = MaterialTheme.colorScheme.onSurface,
                                    priority = IconLoadPriority.FOREGROUND_OVERLAY,
                                    modifier = Modifier.padding(6.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (isGlass) {
        LauncherGlassDialogOverlay(
            appearance = appearance,
            onDismiss = onDismiss,
            maxWidthDp = 680.dp,
            maxHeightDp = 560.dp,
            contentAlignment = Alignment.BottomCenter
        ) {
            contentBody()
        }
    } else {
        val sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden)
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = sheetState,
            sheetMaxWidth = 680.dp
        ) {
            contentBody()
        }
    }
}

@Composable
private fun RenameFolderDialog(
    initialName: String,
    onRename: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var folderName by remember(initialName) { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.folder_rename_title)) },
        text = {
            OutlinedTextField(
                value = folderName,
                onValueChange = { folderName = it },
                placeholder = { Text(stringResource(R.string.folder_default_name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(onClick = { onRename(folderName.trim().ifEmpty { "Carpeta" }) }) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
private fun CreateFolderDialog(
    request: PendingFolderCreation,
    onCreate: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var folderName by remember(request) { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.folder_create_title)) },
        text = {
            OutlinedTextField(
                value = folderName,
                onValueChange = { folderName = it },
                placeholder = { Text(stringResource(R.string.folder_default_name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(onClick = { onCreate(folderName.trim().ifEmpty { "Carpeta" }) }) {
                Text(stringResource(R.string.folder_create_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

/**
 * Indica si arrastrar al borde derecho debe ofrecer crear una nueva pantalla al final.
 */
internal fun shouldOfferNewPageOnEdgeMove(
    isCyclic: Boolean,
    pageCount: Int,
    currentPageIndex: Int,
    delta: Int
): Boolean {
    if (delta <= 0 || pageCount <= 0) return false
    return if (isCyclic) pageCount <= 1 else currentPageIndex + delta >= pageCount
}

/**
 * Indica si conviene grabar la escena completa (fondo + íconos + widgets) para overlays glass flotantes.
 */
internal fun shouldRecordSceneBackdrop(
    needsGlassBackdrop: Boolean,
    isFolderOpen: Boolean,
    isSearchOpen: Boolean,
    isWeatherOpen: Boolean = false,
    isWidgetPickerOpen: Boolean = false,
    isContextMenuOpen: Boolean = false,
    isAddAppOpen: Boolean = false
): Boolean = needsGlassBackdrop && (
    isFolderOpen || isSearchOpen || isWeatherOpen || isWidgetPickerOpen || isContextMenuOpen || isAddAppOpen
)

/**
 * Evita disparar gestos verticales del home (buscador/notificaciones) cuando se interactúa con un widget scrolleable.
 */
internal fun shouldTriggerHomeVerticalGesture(
    isEditMode: Boolean,
    isTouchingScrollableWidget: Boolean,
    alreadyTriggered: Boolean
): Boolean = !isEditMode && !isTouchingScrollableWidget && !alreadyTriggered
