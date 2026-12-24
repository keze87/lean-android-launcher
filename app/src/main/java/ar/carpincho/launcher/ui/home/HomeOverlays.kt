/**
 * Qué hace: Agrupa los overlays con desenfoque de escena (carpeta, buscador, selector de widgets, clima, menús contextuales y diálogo de agregar app) y los diálogos modales del escritorio.
 * Cómo se usa: Invocar HomeOverlayGlassHost y HomePendingDialogs desde LauncherRoot dentro del CompositionLocalProvider del backdrop.
 */
package ar.carpincho.launcher.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ar.carpincho.launcher.R
import ar.carpincho.launcher.data.apps.AppRepository
import ar.carpincho.launcher.domain.grid.GridEngine
import ar.carpincho.launcher.domain.model.AppShortcutItem
import ar.carpincho.launcher.domain.model.AppSortMode
import ar.carpincho.launcher.domain.model.AppearanceConfig
import ar.carpincho.launcher.domain.model.DockConfig
import ar.carpincho.launcher.domain.model.DockItem
import ar.carpincho.launcher.domain.model.GridConfig
import ar.carpincho.launcher.domain.model.GridItem
import ar.carpincho.launcher.domain.model.HomePageModel
import ar.carpincho.launcher.domain.model.InstalledApp
import ar.carpincho.launcher.domain.model.WeatherState
import ar.carpincho.launcher.domain.model.WeatherWidgetConfig
import ar.carpincho.launcher.domain.search.AppSuggestionsEngine
import ar.carpincho.launcher.state.AddAppOutcome
import ar.carpincho.launcher.ui.components.AppContextMenuSheet
import ar.carpincho.launcher.ui.components.FolderAnchorBoundsPx
import ar.carpincho.launcher.ui.components.FolderContextMenuSheet
import ar.carpincho.launcher.ui.components.FolderOverlay
import ar.carpincho.launcher.ui.components.FolderTargetOption
import ar.carpincho.launcher.ui.components.LauncherMotionTokens
import ar.carpincho.launcher.ui.search.AppSearchOverlay
import ar.carpincho.launcher.ui.settings.SettingsActivity
import ar.carpincho.launcher.ui.settings.SettingsDestination
import ar.carpincho.launcher.ui.weather.WeatherDetailSheet
import ar.carpincho.launcher.ui.widgets.WidgetPickerSheet
import ar.carpincho.launcher.widgets.WidgetProviderOption
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@Composable
internal fun HomeOverlayGlassHost(
    vm: LauncherViewModel,
    overlayState: HomeOverlayState,
    scope: CoroutineScope,
    displayPages: List<HomePageModel>,
    dockItems: List<DockItem>,
    visibleApps: ImmutableList<InstalledApp>,
    appsByKey: ImmutableMap<String, InstalledApp>,
    hiddenPackages: Set<String>,
    appsCatalogVersion: Long,
    gridConfig: GridConfig,
    dockConfig: DockConfig,
    appearance: AppearanceConfig,
    weather: WeatherState,
    weatherConfig: WeatherWidgetConfig,
    sortMode: AppSortMode,
    launchCountsImmutable: ImmutableMap<String, Int>,
    initialPages: List<HomePageModel>,
    pageCount: Int,
    currentRealPage: Int,
    approxCellWidthDp: Float,
    approxCellHeightDp: Float,
    isReducedMotion: Boolean,
    isFolderOpen: Boolean,
    currentOpenTarget: Pair<String, String>?,
    resolvedOpenFolder: GridItem.FolderItem?,
    lastValidFolderRender: Pair<Pair<String, String>, GridItem.FolderItem>?,
    lastValidFolderAnchor: FolderAnchorBoundsPx?,
    animateToRealPage: suspend (Int) -> Unit,
    onRequestAddNativeWidget: (WidgetProviderOption, Int, Int, Int) -> Unit
) {
    val context = LocalContext.current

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
                folderColumns = gridConfig.folderColumns,
                folderRows = gridConfig.folderRows,
                gridIconSizeDp = gridConfig.iconSizeDp,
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

    val dockHiddenMsg = stringResource(R.string.dock_currently_disabled_hint)
    overlayState.contextMenuTarget?.let { req ->
        val app = req.app
        val gridItem = req.gridItem
        var shortcuts by remember(app.packageName) {
            mutableStateOf<List<AppShortcutItem>>(emptyList())
        }
        LaunchedEffect(app.packageName) {
            shortcuts = vm.loadAppShortcuts(app.packageName)
        }
        val safePage = req.pageId?.let { id -> displayPages.firstOrNull { it.id == id } }
            ?: displayPages.getOrNull(currentRealPage)
            ?: displayPages.firstOrNull()
            ?: HomePageModel(id = "page-1")
        val currentPageId = safePage.id
        val availableFolders = remember(displayPages, dockItems) {
            buildList {
                displayPages.forEach { p ->
                    p.items.filterIsInstance<GridItem.FolderItem>().forEach { f ->
                        add(FolderTargetOption(p.id, f.id, f.name, f.appKeys.size))
                    }
                }
                dockItems.filterIsInstance<DockItem.DockFolder>().forEach { df ->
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
                vm.workspace.addAppToDock(app)
                if (!dockConfig.enabled) {
                    vm.showToast(dockHiddenMsg)
                }
            },
            onRemoveFromDock = AppSuggestionsEngine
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
            .collectAsStateWithLifecycle(initialValue = initialPages)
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

@Composable
internal fun HomePendingDialogs(
    vm: LauncherViewModel,
    overlayState: HomeOverlayState,
    displayPages: List<HomePageModel>,
    pageCount: Int,
    onRequestScrollToPage: (Int) -> Unit
) {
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
                            onRequestScrollToPage(newPageIndex)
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
}
