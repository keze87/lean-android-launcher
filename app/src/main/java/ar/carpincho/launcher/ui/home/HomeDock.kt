/**
 * Qué hace: Agrupa el dock del escritorio (con manejo de drops hacia la grilla y sugerencias), la píldora de búsqueda y la barra de modo edición.
 * Cómo se usa: Invocar HomeDockBar, HomeSearchPill y HomeEditModeBar desde LauncherRoot.
 */
package ar.carpincho.launcher.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ar.carpincho.launcher.R
import ar.carpincho.launcher.domain.model.AppSortMode
import ar.carpincho.launcher.domain.model.AppearanceConfig
import ar.carpincho.launcher.domain.model.DockConfig
import ar.carpincho.launcher.domain.model.DockItem
import ar.carpincho.launcher.domain.model.DockPlacement
import ar.carpincho.launcher.domain.model.GridConfig
import ar.carpincho.launcher.domain.model.HomePageModel
import ar.carpincho.launcher.domain.model.InstalledApp
import ar.carpincho.launcher.domain.search.AppSuggestionsEngine
import ar.carpincho.launcher.state.AddAppOutcome
import ar.carpincho.launcher.ui.components.GlassBackdropZone
import ar.carpincho.launcher.ui.components.GlassContentKind
import ar.carpincho.launcher.ui.components.GlassSurfaceContainer
import ar.carpincho.launcher.ui.components.Icons
import ar.carpincho.launcher.ui.components.LauncherMotionTokens
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap

@Composable
internal fun HomeDockBar(
    vm: LauncherViewModel,
    overlayState: HomeOverlayState,
    dockImmutableItems: ImmutableList<DockItem>,
    dockConfig: DockConfig,
    gridConfig: GridConfig,
    displayPages: List<HomePageModel>,
    currentRealPage: Int,
    appsByKey: ImmutableMap<String, InstalledApp>,
    appearance: AppearanceConfig,
    sortMode: AppSortMode,
    launchCountsImmutable: ImmutableMap<String, Int>,
    placement: DockPlacement,
    dockCornerDp: Int,
    gridBoundsInRoot: Rect?,
    isDraggingOverDock: Boolean,
    onBoundsChanged: (Rect) -> Unit
) {
    if (!dockConfig.enabled) return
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
        placement = placement,
        dockCornerDp = dockCornerDp,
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
        onPinSuggestedApp = { app, targetIndex ->
            vm.workspace.addAppToDock(app, targetIndex)
        },
        onDropItemToGrid = { dockItemId, dropPointerInRoot ->
            val gridRect = gridBoundsInRoot ?: return@PersistentDock false
            if (!gridRect.contains(dropPointerInRoot)) return@PersistentDock false
            if (AppSuggestionsEngine.isSuggestedDockItemId(dockItemId)) {
                val componentKey = dockItemId.removePrefix(AppSuggestionsEngine.SUGGESTED_ID_PREFIX)
                val suggestedApp = appsByKey[componentKey] ?: return@PersistentDock false
                when (vm.workspace.addAppToPage(suggestedApp, currentRealPage)) {
                    AddAppOutcome.ADDED -> true
                    AddAppOutcome.ALREADY_PLACED -> {
                        vm.showToast("Esa app ya está en tu pantalla o dock")
                        false
                    }
                    AddAppOutcome.PAGE_FULL -> {
                        vm.showToast("Página llena; probá crear o elegir otra")
                        false
                    }
                }
            } else {
                val targetPage = displayPages.getOrNull(currentRealPage) ?: return@PersistentDock false
                val cols = gridConfig.columns.coerceAtLeast(1)
                val rows = gridConfig.rows.coerceAtLeast(1)
                val relX = ((dropPointerInRoot.x - gridRect.left) / gridRect.width.coerceAtLeast(1f)).coerceIn(0f, 0.999f)
                val relY = ((dropPointerInRoot.y - gridRect.top) / gridRect.height.coerceAtLeast(1f)).coerceIn(0f, 0.999f)
                val col = (relX * cols).toInt().coerceIn(0, cols - 1)
                val row = (relY * rows).toInt().coerceIn(0, rows - 1)
                vm.workspace.moveDockItemToPage(dockItemId, targetPage.id, col, row)
            }
        },
        isExternalDropTarget = isDraggingOverDock,
        onBoundsChanged = onBoundsChanged
    )
}

@Composable
internal fun HomeSearchPill(
    dockConfig: DockConfig,
    appearance: AppearanceConfig,
    isEditMode: Boolean,
    isSideDock: Boolean,
    onOpenSearch: () -> Unit
) {
    if (!dockConfig.showSearchPill || isEditMode) return
    GlassSurfaceContainer(
        appearance = appearance,
        opacityPercent = appearance.dockOpacityPercent,
        shape = RoundedCornerShape(22.dp),
        contentKind = GlassContentKind.ICON_CHROME,
        backdropZone = GlassBackdropZone.BOTTOM,
        modifier = Modifier
            .padding(horizontal = 24.dp, vertical = 4.dp)
            .widthIn(max = if (isSideDock) 112.dp else 320.dp)
            .clickable(onClick = onOpenSearch)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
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

@Composable
internal fun HomeEditModeBar(
    visible: Boolean,
    isReducedMotion: Boolean,
    availableWidthDp: Float,
    sortMode: AppSortMode,
    appearance: AppearanceConfig,
    onAddWidget: () -> Unit,
    onAddApp: () -> Unit,
    onSearch: () -> Unit,
    onToggleSort: () -> Unit,
    onWallpapers: () -> Unit,
    onSettings: () -> Unit,
    onDone: () -> Unit
) {
    AnimatedVisibility(
        visible = visible,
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
                availableWidthDp = availableWidthDp,
                sortMode = sortMode,
                onAddWidget = onAddWidget,
                onAddApp = onAddApp,
                onSearch = onSearch,
                onToggleSort = onToggleSort,
                onWallpapers = onWallpapers,
                onSettings = onSettings,
                onDone = onDone,
                appearance = appearance
            )
        }
    }
}
