/**
 * Qué hace: Orquestador raíz de la interfaz Material 3 del launcher: pager cíclico, modo edición, dock adaptativo y sheets.
 * Cómo se usa: Invocar desde MainActivity dentro de CarpinchoTheme pasando el LauncherViewModel y callbacks de ActivityResult.
 */
package ar.carpincho.launcher.ui.home

import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.os.PowerManager
import android.util.Log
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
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
import ar.carpincho.launcher.domain.model.SurfaceStyle
import ar.carpincho.launcher.ui.components.AppContextMenuSheet
import ar.carpincho.launcher.ui.components.AppIconTile
import ar.carpincho.launcher.ui.components.FolderContextMenuSheet
import ar.carpincho.launcher.ui.components.IconThemeColors
import ar.carpincho.launcher.ui.components.LocalIconRevisions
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
    val scope = rememberCoroutineScope()

    val state by vm.state.collectAsStateWithLifecycle()
    val displayPages by vm.displayPages.collectAsStateWithLifecycle()
    val isLoaded by vm.isLoaded.collectAsStateWithLifecycle()
    val installedApps by vm.installedApps.collectAsStateWithLifecycle()
    val appsByKey by vm.appsByKey.collectAsStateWithLifecycle()
    val appsCatalogVersion by vm.appsCatalogVersion.collectAsStateWithLifecycle()
    val weather by vm.weather.collectAsStateWithLifecycle()
    val activeProfile by vm.activeProfile.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }

    var isEditMode by remember { mutableStateOf(false) }
    var selectedWidgetId by remember { mutableStateOf<String?>(null) }
    var showSearch by remember { mutableStateOf(false) }
    var searchInitialQuery by remember { mutableStateOf("") }
    var showWidgetPicker by remember { mutableStateOf(false) }
    var showAddAppDialog by remember { mutableStateOf(false) }
    var showWeatherDetail by remember { mutableStateOf(false) }
    var openFolderTarget by remember { mutableStateOf<Pair<String, String>?>(null) } // pageId to folderId
    var openFolderAnchor by remember { mutableStateOf<FolderAnchorBoundsPx?>(null) }
    var contextMenuTarget by remember { mutableStateOf<AppMenuRequest?>(null) }
    var folderMenuTarget by remember { mutableStateOf<FolderMenuRequest?>(null) }
    var pendingFolderRename by remember { mutableStateOf<PendingFolderRename?>(null) }
    var pendingAppMenuAnchor by remember { mutableStateOf<FolderAnchorBoundsPx?>(null) }
    var pendingFolderCreation by remember { mutableStateOf<PendingFolderCreation?>(null) }
    var pendingNewPageMove by remember { mutableStateOf<PendingNewPageMove?>(null) }
    var pendingScrollToPage by remember { mutableStateOf<Int?>(null) }

    val hasAnyOverlayOpen = isEditMode ||
        selectedWidgetId != null ||
        showSearch ||
        showWidgetPicker ||
        showAddAppDialog ||
        showWeatherDetail ||
        openFolderTarget != null ||
        contextMenuTarget != null ||
        folderMenuTarget != null ||
        pendingFolderRename != null ||
        pendingFolderCreation != null ||
        pendingNewPageMove != null

    LaunchedEffect(hasAnyOverlayOpen) {
        onOverlayVisibilityChanged(hasAnyOverlayOpen)
    }

    LaunchedEffect(physicalKeyboardSearchTrigger) {
        val trigger = physicalKeyboardSearchTrigger ?: return@LaunchedEffect
        if (!hasAnyOverlayOpen && trigger.second.isNotEmpty()) {
            searchInitialQuery = trigger.second
            showSearch = true
        }
    }

    val visibleApps = remember(installedApps, state.hiddenPackages) {
        installedApps.filter { it.packageName !in state.hiddenPackages }.toImmutableList()
    }
    val gridConfig = state.gridConfigFor(activeProfile)
    val dockConfig = state.dockConfigFor(activeProfile)
    val pageCount = displayPages.size.coerceAtLeast(1)
    val isCyclic = state.cyclicPages && pageCount > 1
    val showAddPageCardInEdit = isEditMode && !isCyclic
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

    val useThemedIcons = state.appearance.useThemedIcons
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
        showSearch = false
        showWidgetPicker = false
        showAddAppDialog = false
        showWeatherDetail = false
        openFolderTarget = null
        openFolderAnchor = null
        contextMenuTarget = null
        folderMenuTarget = null
        pendingFolderRename = null
        isEditMode = false
        selectedWidgetId = null
        if (currentRealPage != 0) {
            animateToRealPage(0)
        }
    }

    BackHandler(enabled = true) {
        when {
            pendingNewPageMove != null -> pendingNewPageMove = null
            pendingFolderRename != null -> pendingFolderRename = null
            pendingFolderCreation != null -> pendingFolderCreation = null
            folderMenuTarget != null -> folderMenuTarget = null
            contextMenuTarget != null -> contextMenuTarget = null
            openFolderTarget != null -> {
                openFolderTarget = null
                openFolderAnchor = null
            }
            showAddAppDialog -> showAddAppDialog = false
            showWidgetPicker -> showWidgetPicker = false
            showWeatherDetail -> showWeatherDetail = false
            showSearch -> showSearch = false
            selectedWidgetId != null -> selectedWidgetId = null
            isEditMode -> isEditMode = false
            currentRealPage != 0 -> scope.launch {
                animateToRealPage(0)
            }
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val wDp = maxWidth.value.toInt()
        val hDp = maxHeight.value.toInt()
        LaunchedEffect(wDp, hDp) {
            vm.updateWindowMetrics(wDp, hDp)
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
            isEditMode = isEditMode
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
        val openFolderKeys = remember(openFolderTarget, displayPages, state.dockItems) {
            val (pageId, folderId) = openFolderTarget ?: return@remember emptyList()
            if (pageId == "dock") {
                state.dockItems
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
            state.dockItems,
            lastRealPage,
            isCyclic,
            openFolderKeys,
            effectiveGridIconPx,
            dockIconPx,
            folderIconPx
        ) {
            buildPrewarmRequests(
                pages = displayPages,
                dockItems = state.dockItems,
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
            state.appearance.iconShape,
            useThemedIcons,
            effectiveThemedBg,
            effectiveThemedFg,
            legacyBg
        ) {
            if (!isLoaded || !isForeground || prewarmRequests.isEmpty()) return@LaunchedEffect
            delay(200L)
            vm.prewarmIconsWithSizes(
                items = prewarmRequests,
                shape = state.appearance.iconShape,
                useThemedIcons = useThemedIcons,
                themedBgColor = effectiveThemedBg,
                themedFgColor = effectiveThemedFg,
                legacyBgColor = legacyBg
            )
        }

        // 1. Fondo Wallhaven / local con parallax (multi-página o 1 página)
        val activeWallUrl = state.wallpaperConfig.currentWallpaperUrl.takeIf { it.isNotBlank() }
            ?: state.wallpaperConfig.defaultWallpaperUri.takeIf { it.isNotBlank() }
        val fallbackWallUrl = state.wallpaperConfig.defaultWallpaperUri.takeIf { it.isNotBlank() }
        val singlePagePan = remember { Animatable(0.5f) }
        val panDecaySpec = rememberSplineBasedDecay<Float>()

        val effectiveUseSystemWallpaper = SystemWallpaperBootMirror.resolveEffectiveUseSystemWallpaper(
            isLoaded = isLoaded,
            persistedValue = state.wallpaperConfig.useSystemWallpaper,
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
        val isReducedGlass = systemEffects.reducedGlass(state.appearance.reduceGlassEffects)
        val isReducedMotion = systemEffects.reducedMotion
        val isHighContrastText = systemEffects.isHighContrastTextEnabled
        val sharedBlurDownscale = 0.25f
        val effectiveBlurDp = if (isReducedGlass) minOf(state.appearance.glassBlurDp, 8) else state.appearance.glassBlurDp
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
        val iconRevisions by vm.iconLoader.observeAllRevisions().collectAsStateWithLifecycle()
        val needsGlassBackdrop = !effectiveUseSystemWallpaper &&
            state.appearance.surfaceStyle != SurfaceStyle.STANDARD &&
            !isReducedGlass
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
                    homeBackdropState.bumpVersion()
                    drawLayer(wallpaperBackdropLayer)
                }
        } else {
            Modifier.fillMaxSize()
        }

        val resolvedOpenFolder = remember(openFolderTarget, displayPages, state.dockItems) {
            openFolderTarget?.let { (pageId, folderId) ->
                if (pageId == "dock") {
                    state.dockItems.filterIsInstance<ar.carpincho.launcher.domain.model.DockItem.DockFolder>()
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

        LaunchedEffect(openFolderTarget, resolvedOpenFolder) {
            if (openFolderTarget != null && resolvedOpenFolder == null) {
                openFolderTarget = null
                openFolderAnchor = null
            }
        }

        var lastValidFolderRender by remember {
            mutableStateOf<Pair<Pair<String, String>, GridItem.FolderItem>?>(null)
        }
        var lastValidFolderAnchor by remember {
            mutableStateOf<FolderAnchorBoundsPx?>(null)
        }
        val currentOpenTarget = openFolderTarget
        if (currentOpenTarget != null && resolvedOpenFolder != null) {
            lastValidFolderRender = currentOpenTarget to resolvedOpenFolder
            lastValidFolderAnchor = openFolderAnchor
        }

        val isFolderOpen = openFolderTarget != null && resolvedOpenFolder != null
        val anyOverlayOpen = isFolderOpen || showSearch || showWeatherDetail || showWidgetPicker ||
            contextMenuTarget != null || folderMenuTarget != null || showAddAppDialog
        val recordSceneBackdrop = shouldRecordSceneBackdrop(
            needsGlassBackdrop = needsGlassBackdrop,
            isFolderOpen = isFolderOpen,
            isSearchOpen = showSearch,
            isWeatherOpen = showWeatherDetail,
            isWidgetPickerOpen = showWidgetPicker,
            isContextMenuOpen = contextMenuTarget != null || folderMenuTarget != null,
            isAddAppOpen = showAddAppDialog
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
                        sceneBackdropState.bumpVersion()
                        drawLayer(sceneBackdropLayer)
                    } else {
                        drawContent()
                    }
                }
        } else {
            Modifier.fillMaxSize()
        }

        val launchCountsImmutable = remember(state.appLaunchCounts) { state.appLaunchCounts.toImmutableMap() }
        var isTouchingScrollableWidget by remember { mutableStateOf(false) }

        val searchBlurEffect = remember(showSearch, isReducedGlass, density.density) {
            if (showSearch && !isReducedGlass) {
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
                    enableParallax = state.wallpaperConfig.enableParallax,
                    allowSinglePageParallax = state.wallpaperConfig.enableSinglePageScrollParallax,
                    enableTiltParallax = state.wallpaperConfig.enableTiltParallax,
                    useSystemWallpaper = effectiveUseSystemWallpaper,
                    onPaletteExtracted = vm::updateWallpaperPalette,
                    onWallpaperLoadFailed = vm.wallpaper::onWallpaperLoadFailed,
                    onBackdropTransformTick = { homeBackdropState.bumpVersion() },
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
                    searchInitialQuery = ""
                    showSearch = true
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
        val effectiveHapticFeedback = remember(activeHapticFeedback, state.appearance.hapticsEnabled) {
            if (state.appearance.hapticsEnabled) {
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
            LocalIconRevisions provides iconRevisions
        ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onPreviewKeyEvent { keyEvent ->
                    if (keyEvent.type == KeyEventType.KeyDown &&
                        isSearchShortcut(keyEvent.key, keyEvent.isCtrlPressed) &&
                        !hasAnyOverlayOpen
                    ) {
                        searchInitialQuery = ""
                        showSearch = true
                        return@onPreviewKeyEvent true
                    }
                    if (keyEvent.type == KeyEventType.KeyDown && keyEvent.key == Key.Escape) {
                        when {
                            selectedWidgetId != null -> {
                                selectedWidgetId = null
                                true
                            }
                            isEditMode -> {
                                isEditMode = false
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
                .pointerInput(isEditMode, state.gestures.doubleTap) {
                    if (!isEditMode && state.gestures.doubleTap != HomeGestureAction.NONE) {
                        detectTapGestures(
                            onDoubleTap = { executeHomeGesture(state.gestures.doubleTap) }
                        )
                    }
                }
                .pointerInput(isEditMode, verticalSwipeThresholdPx, state.gestures) {
                    if (!isEditMode) {
                        var verticalDragAccumulated = 0f
                        var verticalGestureTriggered = false
                        detectVerticalDragGestures(
                            onDragStart = {
                                verticalDragAccumulated = 0f
                                verticalGestureTriggered = false
                            },
                            onVerticalDrag = { _, dragAmount ->
                                if (!shouldTriggerHomeVerticalGesture(
                                        isEditMode = isEditMode,
                                        isTouchingScrollableWidget = isTouchingScrollableWidget,
                                        alreadyTriggered = verticalGestureTriggered
                                    )
                                ) {
                                    return@detectVerticalDragGestures
                                }
                                verticalDragAccumulated += dragAmount
                                if (verticalDragAccumulated > verticalSwipeThresholdPx) {
                                    verticalGestureTriggered = true
                                    executeHomeGesture(state.gestures.swipeDown)
                                } else if (verticalDragAccumulated < -verticalSwipeThresholdPx) {
                                    verticalGestureTriggered = true
                                    executeHomeGesture(state.gestures.swipeUp)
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
            val anyOverlayOpen = isFolderOpen || showSearch || showWeatherDetail || showWidgetPicker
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
            LaunchedEffect(isEditMode) {
                if (!isEditMode) {
                    isDraggingOnGrid = false
                }
            }
            val canSinglePagePan = pageCount == 1 &&
                state.wallpaperConfig.enableParallax &&
                !state.wallpaperConfig.enableTiltParallax &&
                state.wallpaperConfig.enableSinglePageScrollParallax &&
                !isEditMode &&
                !isDraggingOnGrid
            val isSideDock = dockConfig.enabled && (
                homeLayout.dockPlacement == ar.carpincho.launcher.domain.model.DockPlacement.START ||
                    homeLayout.dockPlacement == ar.carpincho.launcher.domain.model.DockPlacement.END
                )
            val dockImmutableItems = remember(
                state.dockItems,
                dockConfig.useSuggestedApps,
                dockConfig.maxSlots,
                isEditMode,
                visibleApps,
                state.recentAppKeys,
                state.appLaunchCounts,
                state.hiddenPackages
            ) {
                if (dockConfig.useSuggestedApps && !isEditMode) {
                    ar.carpincho.launcher.domain.search.AppSuggestionsEngine.suggest(
                        visibleApps = visibleApps,
                        recentAppKeys = state.recentAppKeys,
                        launchCounts = state.appLaunchCounts,
                        hiddenPackages = state.hiddenPackages,
                        limit = dockConfig.maxSlots
                    ).map { app ->
                        ar.carpincho.launcher.domain.model.DockItem.DockApp(
                            id = "suggested-${app.componentKey}",
                            componentKey = app.componentKey,
                            packageName = app.packageName
                        )
                    }.toImmutableList()
                } else {
                    state.dockItems.toImmutableList()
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
                    iconShape = state.appearance.iconShape,
                    useThemedIcons = state.appearance.useThemedIcons,
                    appearance = state.appearance,
                    isEditMode = isEditMode,
                    onLaunchApp = vm::launchApp,
                    onOpenDockFolder = { folder, anchor ->
                        openFolderAnchor = anchor
                        openFolderTarget = "dock" to folder.id
                    },
                    onReorder = vm.workspace::reorderDock,
                    onRemove = vm.workspace::removeFromDock,
                    sortMode = state.sortMode,
                    appLaunchCounts = launchCountsImmutable,
                    placement = homeLayout.dockPlacement,
                    dockCornerDp = homeLayout.shapes.dockCornerDp,
                    onAppLongPress = { app, dockApp, anchor ->
                        contextMenuTarget = AppMenuRequest(
                            app = app,
                            gridItem = null,
                            pageId = "dock",
                            quickMode = !isEditMode,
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
                            .pointerInput(pageCount, isCyclic, currentRealPage, isEditMode, isDraggingOnGrid) {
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
                            targetValue = computeEditModePageScale(isEditMode),
                            animationSpec = if (isReducedMotion) snap() else LauncherMotionTokens.editModeSpring(),
                            label = "editPageScale"
                        )
                        if (isLoaded) {
                            HorizontalPager(
                                state = pagerState,
                                beyondViewportPageCount = 1,
                                userScrollEnabled = (pageCount > 1 || showAddPageCardInEdit) && !isDraggingOnGrid,
                                contentPadding = if (isEditMode) PaddingValues(horizontal = 12.dp) else PaddingValues(0.dp),
                                pageSpacing = if (isEditMode) 8.dp else 0.dp,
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
                                            if (isEditMode) {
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
                                        iconShape = state.appearance.iconShape,
                                        useThemedIcons = state.appearance.useThemedIcons,
                                        appearance = state.appearance,
                                        weather = weather,
                                        weatherConfig = state.weatherConfig,
                                        isForegroundFlow = vm.isForeground,
                                        isCurrentPage = pageIdx == currentRealPage,
                                        isEditMode = isEditMode,
                                        selectedWidgetId = selectedWidgetId,
                                        widgetController = vm.widgetHost,
                                        callbacks = HomeGridCallbacks(
                                            onEnterEditMode = { isEditMode = true },
                                            onExitEditMode = {
                                                selectedWidgetId = null
                                                isEditMode = false
                                            },
                                            onLaunchApp = vm::launchApp,
                                            onAppQuickMenu = { app, item ->
                                                contextMenuTarget = AppMenuRequest(app, item, page.id, quickMode = true, anchorBounds = pendingAppMenuAnchor)
                                            },
                                            onAppLongPress = { app, item ->
                                                contextMenuTarget = AppMenuRequest(app, item, page.id, quickMode = false, anchorBounds = pendingAppMenuAnchor)
                                            },
                                            onOpenFolder = { folder, anchor ->
                                                openFolderAnchor = anchor
                                                openFolderTarget = page.id to folder.id
                                            },
                                            onFolderEditMenu = { folder, anchor ->
                                                folderMenuTarget = FolderMenuRequest(
                                                    folder = folder,
                                                    pageId = page.id,
                                                    pageIndex = pageIdx,
                                                    anchorBounds = anchor
                                                )
                                            },
                                            onOpenWeatherDetail = { showWeatherDetail = true },
                                            onSelectWidgetForResize = { selectedWidgetId = it },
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
                                                    pendingNewPageMove = PendingNewPageMove(pageId = page.id, itemId = id)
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
                                                pendingFolderCreation = PendingFolderCreation.Merge(page.id, src, dst)
                                            },
                                            onDropAppIntoFolder = { src, folderId -> vm.workspace.dropAppIntoFolder(page.id, src, folderId) },
                                            onRemoveItem = { id -> vm.workspace.removeGridItem(page.id, id) },
                                            onDraggingChanged = { dragging ->
                                                isDraggingOnGrid = dragging
                                                if (dragging) {
                                                    contextMenuTarget = null
                                                    folderMenuTarget = null
                                                }
                                            },
                                            onGridItemFocused = { itemId -> lastFocusedGridItemId = itemId },
                                            onCaptureAppMenuAnchor = { pendingAppMenuAnchor = it },
                                            isPointOverDock = { pointer -> dockBoundsInRoot?.contains(pointer) == true },
                                            onDockDropHoverChanged = { isDraggingOverDock = it },
                                            onDropItemToDock = { itemId -> vm.workspace.moveGridItemToDock(page.id, itemId) }
                                        ),
                                        canDragToPrevPage = if (isCyclic) pageCount > 1 else pageIdx > 0,
                                        canDragToNextPage = if (isCyclic) pageCount > 1 else pageIdx < displayPages.lastIndex,
                                        restoreFocusItemId = lastFocusedGridItemId,
                                        restoreFocusTrigger = restoreFocusTrigger,
                                        labelFontSp = homeLayout.labelFontSp,
                                        sortMode = state.sortMode,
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
                        appearance = state.appearance,
                        isEditMode = isEditMode
                    )
                }
            }

            val searchPillBlock: @Composable () -> Unit = {
                if (dockConfig.showSearchPill && !isEditMode) {
                    GlassSurfaceContainer(
                        appearance = state.appearance,
                        opacityPercent = state.appearance.dockOpacityPercent,
                        shape = RoundedCornerShape(22.dp),
                        contentKind = GlassContentKind.ICON_CHROME,
                        backdropZone = GlassBackdropZone.BOTTOM,
                        modifier = Modifier
                            .padding(horizontal = 24.dp, vertical = 4.dp)
                            .widthIn(max = if (isSideDock) 112.dp else 320.dp)
                            .clickable { showSearch = true }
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
                visible = isEditMode,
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
                        sortMode = state.sortMode,
                        onAddWidget = { showWidgetPicker = true },
                        onAddApp = { showAddAppDialog = true },
                        onSearch = { showSearch = true },
                        onToggleSort = vm.workspace::toggleSortMode,
                        onWallpapers = onOpenWallpapers,
                        onSettings = onOpenSettings,
                        onDone = {
                            selectedWidgetId = null
                            isEditMode = false
                        },
                        appearance = state.appearance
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
            LocalIconRevisions provides iconRevisions
        ) {
        // Carpeta abierta dentro de la misma ventana para heredar LocalGlassBackdropLayer sin escalar el scrim ni el fondo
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
                openFolderAnchor
            } else {
                lastValidFolderAnchor
            }
            if (activeRender != null) {
                val (targetPair, folderToRender) = activeRender
                val (pageId, folderId) = targetPair
                val activeGridConfig = state.gridConfigFor(activeProfile)
                FolderOverlay(
                    folder = folderToRender,
                    appsByKey = appsByKey,
                    allVisibleApps = visibleApps,
                    iconCache = vm.iconLoader,
                    iconShape = state.appearance.iconShape,
                    useThemedIcons = state.appearance.useThemedIcons,
                    appearance = state.appearance,
                    isEditMode = isEditMode,
                    isDockFolder = pageId == "dock",
                    folderColumns = activeGridConfig.folderColumns,
                    folderRows = activeGridConfig.folderRows,
                    gridIconSizeDp = activeGridConfig.iconSizeDp,
                    sortMode = state.sortMode,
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
                        contextMenuTarget = AppMenuRequest(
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
                        openFolderTarget = null
                        openFolderAnchor = null
                    }
                )
            }
        }

        AnimatedVisibility(
            visible = showSearch,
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
                hiddenPackages = state.hiddenPackages,
                iconCache = vm.iconLoader,
                iconShape = state.appearance.iconShape,
                useThemedIcons = state.appearance.useThemedIcons,
                appearance = state.appearance,
                preferredIconSizeDp = gridConfig.iconSizeDp,
                preferredColumns = gridConfig.columns,
                initialQuery = searchInitialQuery,
                onLaunchApp = vm::launchApp,
                onAppLongPress = { app ->
                    contextMenuTarget = AppMenuRequest(app, gridItem = null, pageId = null, quickMode = false)
                },
                onDismiss = {
                    showSearch = false
                    searchInitialQuery = ""
                }
            )
        }

        AnimatedVisibility(
            visible = showWidgetPicker,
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
                onDismiss = { showWidgetPicker = false },
                appearance = state.appearance
            )
        }

        AnimatedVisibility(
            visible = showWeatherDetail,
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
                config = state.weatherConfig,
                onRefresh = vm::requestManualWeatherRefresh,
                onOpenSettings = {
                    showWeatherDetail = false
                    try {
                        context.startActivity(
                            SettingsActivity.createIntent(context, SettingsDestination.WEATHER)
                        )
                    } catch (_: Throwable) {
                        // Sin Activity de ajustes disponible
                    }
                },
                onDismiss = { showWeatherDetail = false },
                appearance = state.appearance
            )
        }

        val suggestedDisabledMsg = stringResource(R.string.dock_suggested_disabled_on_pin)
        val dockHiddenMsg = stringResource(R.string.dock_currently_disabled_hint)
        contextMenuTarget?.let { req ->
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
            val availableFolders = remember(displayPages, state.dockItems) {
                buildList {
                    displayPages.forEach { p ->
                        p.items.filterIsInstance<GridItem.FolderItem>().forEach { f ->
                            add(FolderTargetOption(p.id, f.id, f.name, f.appKeys.size))
                        }
                    }
                    state.dockItems.filterIsInstance<ar.carpincho.launcher.domain.model.DockItem.DockFolder>().forEach { df ->
                        add(FolderTargetOption("dock", df.id, "${df.name} (Dock)", df.appKeys.size))
                    }
                }
            }
            AppContextMenuSheet(
                app = app,
                shortcuts = shortcuts.toImmutableList(),
                iconCache = vm.iconLoader,
                iconShape = state.appearance.iconShape,
                useThemedIcons = state.appearance.useThemedIcons,
                quickMode = req.quickMode,
                showPageActions = gridItem != null,
                pageCount = pageCount,
                currentPageIndex = currentRealPage,
                availableFolders = availableFolders.toImmutableList(),
                anchorBounds = req.anchorBounds,
                onOpen = {
                    contextMenuTarget = null
                    vm.launchApp(app)
                },
                onLaunchShortcut = { shortcut ->
                    contextMenuTarget = null
                    vm.launchAppShortcut(shortcut)
                },
                onEnterEditMode = {
                    contextMenuTarget = null
                    isEditMode = true
                },
                onAddToDock = {
                    contextMenuTarget = null
                    if (dockConfig.useSuggestedApps) {
                        vm.workspace.updateDockConfig(activeProfile, dockConfig.copy(useSuggestedApps = false))
                        vm.showToast(suggestedDisabledMsg)
                    }
                    vm.workspace.addAppToDock(app)
                    if (!dockConfig.enabled) {
                        vm.showToast(dockHiddenMsg)
                    }
                },
                onRemoveFromDock = req.dockItemId?.let { dockId ->
                    {
                        contextMenuTarget = null
                        vm.workspace.removeFromDock(dockId)
                    }
                },
                onCreateFolder = gridItem?.let { item ->
                    {
                        contextMenuTarget = null
                        pendingFolderCreation = PendingFolderCreation.Wrap(currentPageId, item.id)
                    }
                },
                onMoveToFolder = { target ->
                    contextMenuTarget = null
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
                        contextMenuTarget = null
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
                    contextMenuTarget = null
                    if (!AppRepository.openAppSettings(context, app.packageName)) {
                        vm.showToast("No se pudo abrir la info de ${app.label}")
                    }
                },
                onHideApp = {
                    contextMenuTarget = null
                    vm.workspace.hidePackage(app.packageName)
                },
                onDismiss = { contextMenuTarget = null },
                appearance = state.appearance
            )
        }

        folderMenuTarget?.let { req ->
            val folder = req.folder
            FolderContextMenuSheet(
                folderName = folder.name,
                itemCount = folder.appKeys.size,
                pageCount = pageCount,
                currentPageIndex = req.pageIndex,
                anchorBounds = req.anchorBounds,
                onOpenFolder = {
                    folderMenuTarget = null
                    openFolderAnchor = req.anchorBounds
                    openFolderTarget = req.pageId to folder.id
                },
                onRenameFolder = {
                    folderMenuTarget = null
                    pendingFolderRename = PendingFolderRename(
                        pageId = req.pageId,
                        folderId = folder.id,
                        currentName = folder.name
                    )
                },
                onPinToDock = {
                    folderMenuTarget = null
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
                    folderMenuTarget = null
                    if (vm.workspace.moveItemToPage(req.pageId, folder.id, targetIdx)) {
                        scope.launch {
                            val nextPagesSize = vm.displayPages.value.size
                            val safeTarget = targetIdx.coerceIn(0, (nextPagesSize - 1).coerceAtLeast(0))
                            animateToRealPage(safeTarget)
                        }
                    }
                },
                onRemoveFolder = {
                    folderMenuTarget = null
                    vm.workspace.removeGridItem(req.pageId, folder.id)
                },
                onDismiss = { folderMenuTarget = null },
                appearance = state.appearance
            )
        }

        if (showAddAppDialog) {
            val addableApps = remember(visibleApps, state.pages, state.dockItems) {
                GridEngine.filterAddableApps(visibleApps, state.pages, state.dockItems).toImmutableList()
            }
            AddAppPickerDialog(
                pageNumber = currentRealPage + 1,
                addableApps = addableApps,
                iconLoader = vm.iconLoader,
                iconShape = state.appearance.iconShape,
                useThemedIcons = state.appearance.useThemedIcons,
                appearance = state.appearance,
                onSelectApp = { app ->
                    when (vm.workspace.addAppToPage(app, currentRealPage)) {
                        AddAppOutcome.ADDED -> showAddAppDialog = false
                        AddAppOutcome.ALREADY_PLACED -> {
                            showAddAppDialog = false
                            vm.showToast("Esa app ya está en tu pantalla o dock")
                        }
                        AddAppOutcome.PAGE_FULL -> {
                            vm.showToast("Página llena; probá crear o elegir otra")
                        }
                    }
                },
                onDismiss = { showAddAppDialog = false }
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

        pendingNewPageMove?.let { req ->
            AlertDialog(
                onDismissRequest = { pendingNewPageMove = null },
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
                            pendingNewPageMove = null
                        }
                    ) {
                        Text(stringResource(R.string.dialog_create_page_confirm))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { pendingNewPageMove = null }) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            )
        }

        pendingFolderRename?.let { req ->
            RenameFolderDialog(
                initialName = req.currentName,
                onRename = { nextName ->
                    vm.workspace.renameFolder(req.pageId, req.folderId, nextName)
                    pendingFolderRename = null
                },
                onDismiss = { pendingFolderRename = null }
            )
        }

        pendingFolderCreation?.let { req ->
            CreateFolderDialog(
                request = req,
                onCreate = { chosenName ->
                    when (req) {
                        is PendingFolderCreation.Merge ->
                            vm.workspace.mergeAppsIntoFolder(req.pageId, req.sourceId, req.targetId, chosenName)
                        is PendingFolderCreation.Wrap ->
                            vm.workspace.wrapAppInFolder(req.pageId, req.appId, chosenName)
                    }
                    pendingFolderCreation = null
                },
                onDismiss = { pendingFolderCreation = null }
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

private sealed interface PendingFolderCreation {
    data class Merge(val pageId: String, val sourceId: String, val targetId: String) : PendingFolderCreation
    data class Wrap(val pageId: String, val appId: String) : PendingFolderCreation
}

private data class PendingNewPageMove(
    val pageId: String,
    val itemId: String
)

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

private data class AppMenuRequest(
    val app: InstalledApp,
    val gridItem: GridItem.AppItem?,
    val pageId: String?,
    val quickMode: Boolean,
    val anchorBounds: FolderAnchorBoundsPx? = null,
    val dockItemId: String? = null
)

private data class FolderMenuRequest(
    val folder: GridItem.FolderItem,
    val pageId: String,
    val pageIndex: Int,
    val anchorBounds: FolderAnchorBoundsPx? = null
)

private data class PendingFolderRename(
    val pageId: String,
    val folderId: String,
    val currentName: String
)
