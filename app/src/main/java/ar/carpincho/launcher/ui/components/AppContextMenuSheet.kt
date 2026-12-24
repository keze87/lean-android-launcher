/**
 * Qué hace: Hoja modal Material 3 con acciones contextuales de una aplicación (abrir, dock, carpeta, info, ocultar, quitar).
 * Cómo se usa: Mostrar al mantener presionada una app en HomeGridPage o en AppSearchOverlay.
 */
package ar.carpincho.launcher.ui.components

import androidx.compose.ui.res.stringResource
import ar.carpincho.launcher.R

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import ar.carpincho.launcher.data.apps.IconLoadPriority
import ar.carpincho.launcher.data.apps.IconLoader
import ar.carpincho.launcher.domain.model.AppShortcutItem
import ar.carpincho.launcher.domain.model.AppearanceConfig
import ar.carpincho.launcher.domain.model.IconShape
import ar.carpincho.launcher.domain.model.InstalledApp
import ar.carpincho.launcher.domain.model.SurfaceStyle
import ar.carpincho.launcher.ui.theme.carpinchoFilterChipColors
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

data class FolderTargetOption(
    val pageId: String,
    val folderId: String,
    val name: String,
    val itemCount: Int
)

fun shouldUseAnchoredContextMenu(viewportWidthDp: Float): Boolean = viewportWidthDp >= 600f

fun computeAnchoredPopoverOffset(
    anchorBounds: FolderAnchorBoundsPx,
    popoverWidthPx: Float,
    popoverHeightPx: Float,
    viewportWidthPx: Float,
    viewportHeightPx: Float,
    marginPx: Float
): IntOffset {
    val maxX = (viewportWidthPx - popoverWidthPx - marginPx).coerceAtLeast(marginPx)
    val maxY = (viewportHeightPx - popoverHeightPx - marginPx).coerceAtLeast(marginPx)
    val anchorCenterX = (anchorBounds.left + anchorBounds.right) * 0.5f
    val desiredX = (anchorCenterX - popoverWidthPx * 0.5f).coerceIn(marginPx, maxX)
    val belowY = anchorBounds.bottom + marginPx * 0.5f
    val aboveY = anchorBounds.top - popoverHeightPx - marginPx * 0.5f
    val desiredY = when {
        belowY <= maxY -> belowY
        aboveY >= marginPx -> aboveY
        else -> maxY
    }.coerceIn(marginPx, maxY)
    return IntOffset(desiredX.roundToInt(), desiredY.roundToInt())
}

/**
 * Indica si el menú contextual omite la acción redundante de abrir la aplicación (tocar el ícono ya la abre).
 */
internal fun resolveAppContextMenuShowsOpenRow(): Boolean = false

/**
 * Indica si el menú contextual muestra acciones de ubicación (dock, carpetas, páginas) incluso en modo rápido.
 */
internal fun resolveAppContextMenuShowsQuickPlacementActions(): Boolean = true

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppContextMenuSheet(
    app: InstalledApp,
    shortcuts: ImmutableList<AppShortcutItem> = persistentListOf(),
    iconCache: IconLoader,
    iconShape: IconShape,
    useThemedIcons: Boolean,
    quickMode: Boolean = false,
    showPageActions: Boolean,
    pageCount: Int,
    currentPageIndex: Int,
    availableFolders: ImmutableList<FolderTargetOption> = persistentListOf(),
    anchorBounds: FolderAnchorBoundsPx? = null,
    onLaunchShortcut: (AppShortcutItem) -> Unit = {},
    onEnterEditMode: (() -> Unit)? = null,
    onAddToDock: () -> Unit,
    onRemoveFromDock: (() -> Unit)? = null,
    onCreateFolder: (() -> Unit)?,
    onMoveToFolder: ((FolderTargetOption) -> Unit)? = null,
    onMoveToPage: ((Int) -> Unit)?,
    onOpenInfo: () -> Unit,
    onHideApp: () -> Unit,
    onDismiss: () -> Unit,
    appearance: AppearanceConfig = AppearanceConfig()
) {
    val isGlass = appearance.surfaceStyle != SurfaceStyle.STANDARD
    val sheetBody: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .then(if (isGlass) Modifier.verticalScroll(rememberScrollState()).padding(top = 12.dp, bottom = 12.dp) else Modifier.navigationBarsPadding().padding(bottom = 20.dp))
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp)
            ) {
                AppIconImage(
                    componentKey = app.componentKey,
                    label = app.label,
                    iconCache = iconCache,
                    iconShape = iconShape,
                    useThemedIcons = useThemedIcons,
                    size = 44.dp,
                    priority = IconLoadPriority.FOREGROUND_OVERLAY
                )
                Spacer(modifier = Modifier.width(14.dp))
                Column {
                    Text(
                        text = app.label,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = app.packageName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))

            if (shortcuts.isNotEmpty()) {
                shortcuts.forEach { shortcut ->
                    SheetActionRow(
                        icon = Icons.Rounded.Bolt,
                        title = shortcut.displayLabel,
                        onClick = { onLaunchShortcut(shortcut) },
                        transparentContainer = isGlass
                    )
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
            }

            if (onRemoveFromDock != null) {
                SheetActionRow(Icons.Rounded.DeleteOutline, stringResource(R.string.context_unpin_dock), onRemoveFromDock, isGlass)
            } else {
                SheetActionRow(Icons.Rounded.Dock, stringResource(R.string.context_pin_dock), onAddToDock, isGlass)
            }
            if (quickMode && onEnterEditMode != null) {
                SheetActionRow(Icons.Rounded.Edit, stringResource(R.string.context_edit_home), onEnterEditMode, isGlass)
            }
            if (showPageActions && onMoveToPage != null) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                    Text(
                        text = stringResource(R.string.context_move_to_page),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val chipColors = carpinchoFilterChipColors()
                        repeat(pageCount) { idx ->
                            FilterChip(
                                selected = idx == currentPageIndex,
                                enabled = idx != currentPageIndex,
                                onClick = { onMoveToPage(idx) },
                                colors = chipColors,
                                label = { Text(stringResource(R.string.context_page_short, idx + 1)) }
                            )
                        }
                        FilterChip(
                            selected = false,
                            onClick = { onMoveToPage(pageCount) },
                            colors = chipColors,
                            label = { Text(stringResource(R.string.context_new_short)) }
                        )
                    }
                }
            }
            if (onMoveToFolder != null || onCreateFolder != null) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                    Text(
                        text = stringResource(R.string.context_move_to_folder),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val chipColors = carpinchoFilterChipColors()
                        availableFolders.forEach { folder ->
                            FilterChip(
                                selected = false,
                                onClick = { onMoveToFolder?.invoke(folder) },
                                colors = chipColors,
                                leadingIcon = { Icon(Icons.Rounded.Folder, contentDescription = null) },
                                label = { Text(stringResource(R.string.context_folder_item_count, folder.name, folder.itemCount)) }
                            )
                        }
                        if (onCreateFolder != null) {
                            FilterChip(
                                selected = false,
                                onClick = onCreateFolder,
                                colors = chipColors,
                                leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, contentDescription = null) },
                                label = { Text(stringResource(R.string.context_new_short)) }
                            )
                        }
                    }
                }
            }
            SheetActionRow(Icons.Rounded.Info, stringResource(R.string.context_app_info), onOpenInfo, isGlass)
            SheetActionRow(Icons.Rounded.VisibilityOff, stringResource(R.string.context_hide_app), onHideApp, isGlass)
            Spacer(modifier = Modifier.height(8.dp))
        }
    }

    ContextMenuHostContainer(
        appearance = appearance,
        anchorBounds = anchorBounds,
        onDismiss = onDismiss,
        sheetBody = sheetBody
    )
}

@Composable
fun FolderContextMenuSheet(
    folderName: String,
    itemCount: Int,
    pageCount: Int,
    currentPageIndex: Int,
    anchorBounds: FolderAnchorBoundsPx? = null,
    onOpenFolder: () -> Unit,
    onRenameFolder: () -> Unit,
    onPinToDock: () -> Unit,
    onMoveToPage: (Int) -> Unit,
    onRemoveFolder: () -> Unit,
    onDismiss: () -> Unit,
    appearance: AppearanceConfig = AppearanceConfig()
) {
    val isGlass = appearance.surfaceStyle != SurfaceStyle.STANDARD
    val countLabel = if (itemCount == 1) "1 app" else "$itemCount apps"
    val sheetBody: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .then(if (isGlass) Modifier.verticalScroll(rememberScrollState()).padding(top = 12.dp, bottom = 12.dp) else Modifier.navigationBarsPadding().padding(bottom = 20.dp))
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.padding(2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Folder,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(10.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = folderName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = stringResource(R.string.context_folder_header, countLabel),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
            SheetActionRow(Icons.Rounded.FolderOpen, stringResource(R.string.context_open_folder), onOpenFolder, isGlass)
            SheetActionRow(Icons.Rounded.Edit, stringResource(R.string.context_rename_folder), onRenameFolder, isGlass)
            SheetActionRow(Icons.Rounded.Dock, stringResource(R.string.context_pin_dock), onPinToDock, isGlass)
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                Text(
                    text = stringResource(R.string.context_move_to_page),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val chipColors = carpinchoFilterChipColors()
                    repeat(pageCount) { idx ->
                        FilterChip(
                            selected = idx == currentPageIndex,
                            enabled = idx != currentPageIndex,
                            onClick = { onMoveToPage(idx) },
                            colors = chipColors,
                            label = { Text(stringResource(R.string.context_page_short, idx + 1)) }
                        )
                    }
                    FilterChip(
                        selected = false,
                        onClick = { onMoveToPage(pageCount) },
                        colors = chipColors,
                        label = { Text(stringResource(R.string.context_new_short)) }
                    )
                }
            }
            SheetActionRow(Icons.Rounded.DeleteOutline, stringResource(R.string.context_remove_folder), onRemoveFolder, isGlass)
            Spacer(modifier = Modifier.height(8.dp))
        }
    }

    ContextMenuHostContainer(
        appearance = appearance,
        anchorBounds = anchorBounds,
        onDismiss = onDismiss,
        sheetBody = sheetBody
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ContextMenuHostContainer(
    appearance: AppearanceConfig,
    anchorBounds: FolderAnchorBoundsPx?,
    onDismiss: () -> Unit,
    sheetBody: @Composable () -> Unit
) {
    val isGlass = appearance.surfaceStyle != SurfaceStyle.STANDARD

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        if (shouldUseAnchoredContextMenu(maxWidth.value) && anchorBounds != null) {
            val density = LocalDensity.current
            val marginPx = with(density) { 16.dp.toPx() }
            val popoverWidthPx = with(density) { 360.dp.toPx() }.roundToInt()
            val scrimInteraction = remember { MutableInteractionSource() }
            val panelInteraction = remember { MutableInteractionSource() }
            val popoverShape = remember { RoundedCornerShape(24.dp) }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.28f))
                    .clickable(
                        interactionSource = scrimInteraction,
                        indication = null,
                        onClick = onDismiss
                    )
            ) {
                Layout(
                    modifier = Modifier.fillMaxSize(),
                    content = {
                        val panelModifier = Modifier
                            .widthIn(max = 360.dp)
                            .fillMaxWidth()
                            .clickable(
                                interactionSource = panelInteraction,
                                indication = null,
                                onClick = {}
                            )
                        if (isGlass) {
                            GlassSurfaceContainer(
                                appearance = appearance,
                                opacityPercent = appearance.folderOpacityPercent.coerceIn(80, 96),
                                shape = popoverShape,
                                tonalElevation = 8.dp,
                                shadowElevation = 18.dp,
                                modifier = panelModifier
                            ) {
                                sheetBody()
                            }
                        } else {
                            Surface(
                                shape = popoverShape,
                                color = MaterialTheme.colorScheme.surface,
                                tonalElevation = 6.dp,
                                shadowElevation = 18.dp,
                                modifier = panelModifier
                            ) {
                                sheetBody()
                            }
                        }
                    },
                    measurePolicy = { measurables, constraints ->
                        val childConstraints = constraints.copy(
                            minWidth = popoverWidthPx.coerceAtMost(constraints.maxWidth),
                            maxWidth = popoverWidthPx.coerceAtMost(constraints.maxWidth),
                            minHeight = 0,
                            maxHeight = (constraints.maxHeight - marginPx * 2f).roundToInt().coerceAtLeast(160)
                        )
                        val placeable = measurables.first().measure(childConstraints)
                        val pos = computeAnchoredPopoverOffset(
                            anchorBounds = anchorBounds,
                            popoverWidthPx = placeable.width.toFloat(),
                            popoverHeightPx = placeable.height.toFloat(),
                            viewportWidthPx = constraints.maxWidth.toFloat(),
                            viewportHeightPx = constraints.maxHeight.toFloat(),
                            marginPx = marginPx
                        )
                        layout(constraints.maxWidth, constraints.maxHeight) {
                            placeable.placeRelative(pos.x, pos.y)
                        }
                    }
                )
            }
        } else if (isGlass) {
            LauncherGlassDialogOverlay(
                appearance = appearance,
                onDismiss = onDismiss,
                maxWidthDp = 640.dp,
                maxHeightDp = 640.dp,
                contentAlignment = Alignment.BottomCenter
            ) {
                sheetBody()
            }
        } else {
            val sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden)
            ModalBottomSheet(
                onDismissRequest = onDismiss,
                sheetState = sheetState,
                sheetMaxWidth = 640.dp
            ) {
                sheetBody()
            }
        }
    }
}

@Composable
private fun SheetActionRow(
    icon: ImageVector,
    title: String,
    onClick: () -> Unit,
    transparentContainer: Boolean = false
) {
    ListItem(
        leadingContent = { Icon(icon, contentDescription = null) },
        colors = if (transparentContainer) {
            ListItemDefaults.colors(containerColor = Color.Transparent)
        } else {
            ListItemDefaults.colors()
        },
        modifier = Modifier.clickable(onClick = onClick),
        content = { Text(title) }
    )
}
