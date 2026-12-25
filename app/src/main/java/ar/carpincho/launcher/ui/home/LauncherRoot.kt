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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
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
    val needsLaunchCounts = sortMode == AppSortMode.MOST_USED || (dockConfig.enabled && dockConfig.useSuggestedApps)
    val appLaunchCounts = if (needsLaunchCounts) {
        remember(vm) { vm.state.map { it.appLaunchCounts }.distinctUntilChanged() }
            .collectAsStateWithLifecycle(initialValue = initialSnapshot.appLaunchCounts).value
    } else {
        emptyMap()
    }
    val recentAppKeys = if (dockConfig.enabled && dockConfig.useSuggestedApps) {
        remember(vm) { vm.state.map { it.recentAppKeys }.distinctUntilChanged() }
            .collectAsStateWithLifecycle(initialValue = initialSnapshot.recentAppKeys).value
    } else {
        emptyList()
    }
    val isForeground by vm.isForeground.collectAsStateWithLifecycle()
    var suggestionRefreshToken by remember { mutableIntStateOf(0) }
    var wasForegroundForSuggestions by remember { mutableStateOf(isForeground) }
    LaunchedEffect(isForeground) {
        if (isForeground && !wasForegroundForSuggestions) {
            suggestionRefreshToken++
        }
        wasForegroundForSuggestions = isForeground
    }
    val dockImmutableItems = rememberDockPresentation(
        displayPages = displayPages,
        dockItems = dockItems,
        dockConfig = dockConfig,
        visibleApps = visibleApps,
        recentAppKeys = recentAppKeys,
        appLaunchCounts = appLaunchCounts,
        refreshToken = suggestionRefreshToken,
        isLoaded = isLoaded
    )
    val pageCount = displayPages.size.coerceAtLeast(1)
    val isCyclic = cyclicPages && pageCount > 1
    val showAddPageCardInEdit = overlayState.isEditMode && !isCyclic
    val pagerPageCount = if (isCyclic) GridEngine.CYCLIC_VIRTUAL_COUNT else pageCount + (if (showAddPageCardInEdit) 1 else 0)
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { pagerPageCount })
    val currentRealPage by remember(pagerState, pageCount, isCyclic) {
        derivedStateOf {
            if (isCyclic) {
                GridEngine.cyclicPageIndex(pagerState.currentPage, pageCount)
            } else {
                pagerState.currentPage.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
            }
        }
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

    val workspaceReady = isInitialWorkspaceReady(isLoaded, appsCatalogVersion)
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .semantics { testTagsAsResourceId = true }
            .then(if (workspaceReady) Modifier.testTag("launcher_workspace_ready") else Modifier)
    ) {
        val wDp = maxWidth.value.toInt()
        val hDp = maxHeight.value.toInt()
        val windowSpec = ar.carpincho.launcher.ui.components.rememberWindowSpec(wDp, hDp)
        LaunchedEffect(windowSpec.widthDp, windowSpec.heightDp) {
            vm.updateWindowMetrics(windowSpec.widthDp, windowSpec.heightDp)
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
            dockImmutableItems,
            lastRealPage,
            isCyclic,
            openFolderKeys,
            effectiveGridIconPx,
            dockIconPx,
            folderIconPx
        ) {
            buildPrewarmRequests(
                pages = displayPages,
                dockItems = dockImmutableItems,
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
        val backdropModifier = Modifier
            .fillMaxSize()
            .recordBackdropLayer(
                enabled = needsGlassBackdrop,
                backdropState = homeBackdropState,
                sourceLayer = wallpaperBackdropLayer,
                blurredLayer = blurredWallpaperLayer,
                downscaleFactor = sharedBlurDownscale,
                postTick = { hostView.post(homeBackdropBumpRunnable) }
            )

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
        val sceneBackdropModifier = Modifier
            .fillMaxSize()
            .recordBackdropLayer(
                enabled = recordSceneBackdrop,
                backdropState = sceneBackdropState,
                sourceLayer = sceneBackdropLayer,
                blurredLayer = blurredSceneLayer,
                downscaleFactor = sharedBlurDownscale,
                postTick = { hostView.post(sceneBackdropBumpRunnable) },
                shouldRecordFrame = { !sceneFrozenForOverlay },
                onFrameRecorded = { sceneFrozenForOverlay = true }
            )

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
            ar.carpincho.launcher.ui.components.LocalWindowSpec provides windowSpec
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
            var dockBoundsInRoot by remember { mutableStateOf<Rect?>(null) }
            var gridBoundsInRoot by remember { mutableStateOf<Rect?>(null) }
            var isDraggingOverDock by remember { mutableStateOf(false) }
            val dockBlock: @Composable () -> Unit = {
                HomeDockBar(
                    vm = vm,
                    overlayState = overlayState,
                    dockImmutableItems = dockImmutableItems,
                    dockConfig = dockConfig,
                    gridConfig = gridConfig,
                    displayPages = displayPages,
                    currentRealPage = currentRealPage,
                    appsByKey = appsByKey,
                    appearance = appearance,
                    sortMode = sortMode,
                    launchCountsImmutable = launchCountsImmutable,
                    placement = homeLayout.dockPlacement,
                    dockCornerDp = homeLayout.shapes.dockCornerDp,
                    gridBoundsInRoot = gridBoundsInRoot,
                    isDraggingOverDock = isDraggingOverDock,
                    onBoundsChanged = { dockBoundsInRoot = it }
                )
            }
            val pagerAndIndicatorBlock: @Composable (Modifier) -> Unit = { containerModifier ->
                HomePagerWorkspace(
                    vm = vm,
                    overlayState = overlayState,
                    scope = scope,
                    pagerState = pagerState,
                    displayPages = displayPages,
                    gridConfig = gridConfig,
                    appsByKey = appsByKey,
                    appearance = appearance,
                    weather = weather,
                    weatherConfig = weatherConfig,
                    sortMode = sortMode,
                    launchCountsImmutable = launchCountsImmutable,
                    homeLayout = homeLayout,
                    pageCount = pageCount,
                    currentRealPage = currentRealPage,
                    isCyclic = isCyclic,
                    showAddPageCardInEdit = showAddPageCardInEdit,
                    isLoaded = isLoaded,
                    isReducedMotion = isReducedMotion,
                    isDraggingOnGrid = isDraggingOnGrid,
                    canSinglePagePan = canSinglePagePan,
                    singlePagePan = singlePagePan,
                    panDecaySpec = panDecaySpec,
                    dockBoundsInRoot = dockBoundsInRoot,
                    lastFocusedGridItemId = lastFocusedGridItemId,
                    restoreFocusTrigger = restoreFocusTrigger,
                    onGridBoundsChanged = { gridBoundsInRoot = it },
                    onDraggingOnGridChanged = { isDraggingOnGrid = it },
                    onDockDropHoverChanged = { isDraggingOverDock = it },
                    onFocusedGridItemChanged = { lastFocusedGridItemId = it },
                    animateToRealPage = ::animateToRealPage,
                    onRequestConfigureNativeWidget = onRequestConfigureNativeWidget,
                    modifier = containerModifier
                )
            }

            val searchPillBlock: @Composable () -> Unit = {
                HomeSearchPill(
                    dockConfig = dockConfig,
                    appearance = appearance,
                    isEditMode = overlayState.isEditMode,
                    isSideDock = isSideDock,
                    onOpenSearch = { overlayState.showSearch = true }
                )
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
                val horizontalFoldSplit = ar.carpincho.launcher.ui.components.resolveHorizontalFoldSplitDp(
                    fold = windowSpec.fold,
                    density = windowSpec.density
                )
                if (horizontalFoldSplit != null) {
                    val (foldTopDp, foldHingeDp) = horizontalFoldSplit
                    pagerAndIndicatorBlock(
                        Modifier
                            .fillMaxWidth()
                            .height(foldTopDp.coerceAtLeast(160).dp)
                    )
                    if (foldHingeDp > 0) {
                        Spacer(modifier = Modifier.height(foldHingeDp.dp))
                    }
                    Spacer(modifier = Modifier.weight(1f))
                } else {
                    pagerAndIndicatorBlock(Modifier.weight(1f).fillMaxWidth())
                }
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    searchPillBlock()
                }
                dockBlock()
            }

            HomeEditModeBar(
                visible = overlayState.isEditMode,
                isReducedMotion = isReducedMotion,
                availableWidthDp = wDp.toFloat(),
                sortMode = sortMode,
                appearance = appearance,
                onAddWidget = { overlayState.showWidgetPicker = true },
                onAddApp = { overlayState.showAddAppDialog = true },
                onSearch = { overlayState.showSearch = true },
                onToggleSort = vm.workspace::toggleSortMode,
                onWallpapers = onOpenWallpapers,
                onSettings = onOpenSettings,
                onDone = {
                    overlayState.selectedWidgetId = null
                    overlayState.isEditMode = false
                }
            )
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
            ar.carpincho.launcher.ui.components.LocalWindowSpec provides windowSpec
        ) {
        HomeOverlayGlassHost(
            vm = vm,
            overlayState = overlayState,
            scope = scope,
            displayPages = displayPages,
            dockItems = dockItems,
            visibleApps = visibleApps,
            appsByKey = appsByKey,
            hiddenPackages = hiddenPackages,
            appsCatalogVersion = appsCatalogVersion,
            gridConfig = gridConfig,
            dockConfig = dockConfig,
            appearance = appearance,
            weather = weather,
            weatherConfig = weatherConfig,
            sortMode = sortMode,
            launchCountsImmutable = launchCountsImmutable,
            initialPages = initialSnapshot.pages,
            pageCount = pageCount,
            currentRealPage = currentRealPage,
            approxCellWidthDp = approxCellWidthDp,
            approxCellHeightDp = approxCellHeightDp,
            isReducedMotion = isReducedMotion,
            isFolderOpen = isFolderOpen,
            currentOpenTarget = currentOpenTarget,
            resolvedOpenFolder = resolvedOpenFolder,
            lastValidFolderRender = lastValidFolderRender,
            lastValidFolderAnchor = lastValidFolderAnchor,
            animateToRealPage = ::animateToRealPage,
            onRequestAddNativeWidget = onRequestAddNativeWidget
        )
        }

        LaunchedEffect(pendingScrollToPage, pageCount) {
            val target = pendingScrollToPage ?: return@LaunchedEffect
            if (target < pageCount) {
                pendingScrollToPage = null
                animateToRealPage(target)
            }
        }

        HomePendingDialogs(
            vm = vm,
            overlayState = overlayState,
            displayPages = displayPages,
            pageCount = pageCount,
            onRequestScrollToPage = { pendingScrollToPage = it }
        )

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = LauncherDimens.computeSnackbarBottomPaddingDp(dockConfig).dp)
        )
    }
}
