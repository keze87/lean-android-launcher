/**
 * Qué hace: Overlay modal anclado abajo para abrir una carpeta al alcance del pulgar, renombrarla y gestionar sus apps en hasta 4+ columnas cómodas.
 * Cómo se usa: Mostrar cuando openFolderTarget != null en LauncherRoot.
 */
package ar.carpincho.launcher.ui.components

import androidx.compose.ui.res.stringResource
import ar.carpincho.launcher.R

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.layout.Layout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import ar.carpincho.launcher.data.apps.IconLoadPriority
import ar.carpincho.launcher.data.apps.IconLoader
import ar.carpincho.launcher.domain.model.WindowSpec
import ar.carpincho.launcher.domain.model.AppSortMode
import ar.carpincho.launcher.domain.model.AppearanceConfig
import ar.carpincho.launcher.domain.model.GridItem
import ar.carpincho.launcher.domain.model.IconShape
import ar.carpincho.launcher.domain.model.InstalledApp
import ar.carpincho.launcher.domain.model.SurfaceStyle
import ar.carpincho.launcher.ui.theme.LocalWallpaperPalette
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.launch

enum class FolderNavDirection {
    UP,
    DOWN,
    LEFT,
    RIGHT
}

/**
 * Calcula el siguiente índice seleccionado en la grilla de una carpeta al navegar con teclas de dirección.
 */
fun nextFolderGridIndex(
    currentIndex: Int,
    itemCount: Int,
    columns: Int,
    direction: FolderNavDirection
): Int {
    if (itemCount <= 0) return -1
    if (currentIndex !in 0 until itemCount) return 0
    val safeCols = columns.coerceAtLeast(1)
    return when (direction) {
        FolderNavDirection.LEFT -> (currentIndex - 1).coerceAtLeast(0)
        FolderNavDirection.RIGHT -> (currentIndex + 1).coerceAtMost(itemCount - 1)
        FolderNavDirection.UP -> if (currentIndex - safeCols >= 0) currentIndex - safeCols else currentIndex
        FolderNavDirection.DOWN -> if (currentIndex + safeCols < itemCount) currentIndex + safeCols else currentIndex
    }
}

data class FolderOverlayLayoutSpec(
    val maxCardWidthDp: Int,
    val iconSizeDp: Int,
    val effectiveColumns: Int = 4,
    val horizontalOuterPaddingDp: Int = 12,
    val cardInnerPaddingHorizontalDp: Int = 12,
    val gridHorizontalSpacingDp: Int = 6,
    val cellHorizontalPaddingDp: Int = 2,
    val anchorBottom: Boolean = true
)

/**
 * Calcula dimensiones adaptativas para la carpeta abierta: si tiene menos apps que folderColumns,
 * reduce columnas y ancho de tarjeta para no dejar huecos vacíos ni recortar íconos.
 */
fun computeFolderOverlayLayoutSpec(
    folderColumns: Int,
    gridIconSizeDp: Int,
    availableWidthDp: Float = 840f,
    itemCount: Int = folderColumns,
    isEditMode: Boolean = false
): FolderOverlayLayoutSpec {
    val safeCols = folderColumns.coerceIn(2, 6)
    val effectiveCols = if (itemCount > 0) itemCount.coerceIn(1, safeCols) else safeCols.coerceAtMost(3)
    val safeWidth = availableWidthDp.coerceAtLeast(320f)
    val isTablet = safeWidth >= 600f

    val outerPad = if (isTablet) 24 else 12
    val cardPad = if (isTablet) 20 else 12
    val gridSpacing = if (effectiveCols >= 4 && !isTablet) 6 else 8
    val cellPad = if (effectiveCols >= 4 && !isTablet) 2 else 4

    val windowMetrics = WindowSpec.resolve(safeWidth.toInt(), safeWidth.toInt())
    val desiredIcon = gridIconSizeDp.coerceIn(48, 96)
    val fullMaxCardWidth = maxOf(460, safeCols * (desiredIcon + 38) + 56).coerceAtMost(windowMetrics.folderMaxWidthDp)
    val minCompactWidth = if (isEditMode) 280 else 220
    val maxCardWidth = when {
        itemCount <= 0 -> 280.coerceAtMost(fullMaxCardWidth)
        effectiveCols < safeCols -> {
            // Ajustamos el ancho justo al contenido real sin apretar etiquetas ni recortar la cabecera
            val slotWidth = if (isTablet) desiredIcon + 38 else desiredIcon + 24
            (cardPad * 2 + effectiveCols * slotWidth + (effectiveCols - 1) * gridSpacing)
                .coerceIn(minCompactWidth, fullMaxCardWidth)
        }
        else -> fullMaxCardWidth
    }
    val usableCardWidth = minOf(safeWidth - outerPad * 2f, maxCardWidth.toFloat())
    val gridWidth = (usableCardWidth - cardPad * 2f).coerceAtLeast(180f)
    val cellWidth = (gridWidth - gridSpacing * (effectiveCols - 1)) / effectiveCols
    val maxCellIcon = ((cellWidth - cellPad * 2f) * 0.78f).toInt().coerceAtLeast(42)

    return FolderOverlayLayoutSpec(
        maxCardWidthDp = maxCardWidth,
        iconSizeDp = minOf(desiredIcon, maxCellIcon).coerceIn(42, 96),
        effectiveColumns = effectiveCols,
        horizontalOuterPaddingDp = outerPad,
        cardInnerPaddingHorizontalDp = cardPad,
        gridHorizontalSpacingDp = gridSpacing,
        cellHorizontalPaddingDp = cellPad,
        anchorBottom = true
    )
}

@Immutable
data class FolderAnchorBoundsPx(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val centerX: Float get() = (left + right) / 2f
}

@Immutable
data class FolderOverlayPlacement(
    val anchorBelowIcon: Boolean,
    val offsetXPx: Int,
    val offsetYPx: Int
)

/**
 * Posiciona la carpeta debajo del ícono si entra; si no, cae al fondo de la pantalla cubriendo el ícono.
 */
fun computeFolderOverlayPlacement(
    anchorBounds: FolderAnchorBoundsPx?,
    cardWidthPx: Float,
    estimatedCardHeightPx: Float,
    viewportWidthPx: Float,
    viewportHeightPx: Float,
    topInsetPx: Float,
    bottomInsetPx: Float,
    horizontalOuterPaddingPx: Float,
    verticalOuterPaddingPx: Float,
    anchorGapPx: Float,
    imeBottomInsetPx: Float = 0f
): FolderOverlayPlacement {
    if (anchorBounds == null || viewportWidthPx <= 0f || viewportHeightPx <= 0f) {
        return FolderOverlayPlacement(anchorBelowIcon = false, offsetXPx = 0, offsetYPx = 0)
    }
    val minTopY = topInsetPx + verticalOuterPaddingPx
    val maxBottomNoIme = viewportHeightPx - bottomInsetPx - verticalOuterPaddingPx
    val desiredBelowTopY = (anchorBounds.bottom + anchorGapPx).coerceAtLeast(minTopY)
    if (desiredBelowTopY + estimatedCardHeightPx > maxBottomNoIme) {
        return FolderOverlayPlacement(anchorBelowIcon = false, offsetXPx = 0, offsetYPx = 0)
    }
    val effectiveBottomInset = maxOf(bottomInsetPx, imeBottomInsetPx)
    val maxBottomWithIme = viewportHeightPx - effectiveBottomInset - verticalOuterPaddingPx
    val adjustedTopY = minOf(desiredBelowTopY, maxBottomWithIme - estimatedCardHeightPx)
        .coerceAtLeast(minTopY)
    val maxX = (viewportWidthPx - horizontalOuterPaddingPx - cardWidthPx).coerceAtLeast(horizontalOuterPaddingPx)
    val desiredX = anchorBounds.centerX - cardWidthPx / 2f
    val clampedX = desiredX.coerceIn(horizontalOuterPaddingPx, maxX)
    return FolderOverlayPlacement(
        anchorBelowIcon = true,
        offsetXPx = clampedX.roundToInt(),
        offsetYPx = adjustedTopY.roundToInt()
    )
}

/**
 * Adapta la opacidad del scrim detrás de la carpeta abierta para sostener contraste sobre fondos claros.
 */
fun computeFolderScrimAlpha(isLightWallpaper: Boolean): Float =
    if (isLightWallpaper) 0.48f else 0.36f

/**
 * Resuelve el orden de las apps dentro de la carpeta abierta respetando el modo de orden activo
 * (en modo manual conserva el orden exacto de la vista previa del ícono).
 */
internal fun resolveFolderDisplayKeys(
    appKeys: List<String>,
    appsByKey: Map<String, InstalledApp>,
    sortMode: AppSortMode,
    launchCounts: Map<String, Int>
): List<String> = when (sortMode) {
    AppSortMode.MANUAL -> appKeys
    AppSortMode.ALPHABETICAL_ASC -> appKeys.sortedBy { key ->
        appsByKey[key]?.normalizedLabel ?: key.lowercase()
    }
    AppSortMode.ALPHABETICAL_DESC -> appKeys.sortedByDescending { key ->
        appsByKey[key]?.normalizedLabel ?: key.lowercase()
    }
    AppSortMode.MOST_USED -> appKeys.sortedWith(
        compareByDescending<String> { key -> launchCounts[key] ?: 0 }
            .thenBy { key -> appsByKey[key]?.normalizedLabel ?: key.lowercase() }
    )
}

@Composable
fun FolderOverlay(
    folder: GridItem.FolderItem,
    appsByKey: ImmutableMap<String, InstalledApp>,
    allVisibleApps: ImmutableList<InstalledApp>,
    iconCache: IconLoader,
    iconShape: IconShape,
    useThemedIcons: Boolean,
    appearance: AppearanceConfig = AppearanceConfig(),
    isEditMode: Boolean,
    isDockFolder: Boolean = false,
    folderColumns: Int = 4,
    folderRows: Int = 4,
    gridIconSizeDp: Int = 62,
    sortMode: AppSortMode = AppSortMode.MANUAL,
    appLaunchCounts: ImmutableMap<String, Int> = persistentMapOf(),
    anchorBounds: FolderAnchorBoundsPx? = null,
    contentModifier: Modifier = Modifier,
    onLaunchApp: (InstalledApp) -> Unit,
    onAppLongPress: (InstalledApp) -> Unit = {},
    onRename: (String) -> Unit,
    onAddApp: (String) -> Unit,
    onExtractToPage: (String) -> Unit,
    onExtractToDock: (String) -> Unit,
    onReorderApp: (Int, Int) -> Unit = { _, _ -> },
    onSetCoverApp: ((String?) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    var isEditingName by remember { mutableStateOf(false) }
    var draftName by remember(folder.name) { mutableStateOf(folder.name) }
    var showAddAppPicker by remember { mutableStateOf(false) }
    var menuForKey by remember { mutableStateOf<String?>(null) }
    var focusedIndex by remember(folder.id) { mutableIntStateOf(-1) }
    val haptics = LocalHapticFeedback.current
    val backdropInteraction = remember { MutableInteractionSource() }
    val cardInteraction = remember { MutableInteractionSource() }
    val gridState = rememberLazyGridState()
    val keyFocusRequester = remember { FocusRequester() }
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val sortedKeys = remember(folder.appKeys, appsByKey, sortMode, appLaunchCounts) {
        resolveFolderDisplayKeys(
            appKeys = folder.appKeys,
            appsByKey = appsByKey,
            sortMode = sortMode,
            launchCounts = appLaunchCounts
        )
    }
    val isDarkSurface = MaterialTheme.colorScheme.surface.luminance() < 0.5f

    LaunchedEffect(folder.id, isEditingName, showAddAppPicker, menuForKey) {
        if (!isEditingName && !showAddAppPicker && menuForKey == null) {
            try {
                keyFocusRequester.requestFocus()
            } catch (_: Throwable) {
                // El foco puede no estar listo durante la animación de entrada
            }
        }
    }

    LaunchedEffect(sortedKeys.size) {
        if (sortedKeys.isEmpty()) {
            focusedIndex = -1
        } else if (focusedIndex >= sortedKeys.size) {
            focusedIndex = sortedKeys.lastIndex
        }
    }

    BackHandler(enabled = !showAddAppPicker && menuForKey == null) {
        if (isEditingName) {
            isEditingName = false
            draftName = folder.name
        } else {
            onDismiss()
        }
    }

    // Overlay en la misma ventana para heredar LocalGlassBackdropState y lograr refracción/blur real sobre el fondo
    val isLightWallpaper = LocalWallpaperPalette.current?.isLightWallpaper == true
    val scrimAlpha = computeFolderScrimAlpha(isLightWallpaper)
    val topInsetPx = WindowInsets.statusBars.getTop(density).toFloat()
    val bottomInsetPx = WindowInsets.navigationBars.getBottom(density).toFloat()
    val imeBottomInsetPx = WindowInsets.ime.getBottom(density).toFloat()
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = scrimAlpha))
            .clickable(
                interactionSource = backdropInteraction,
                indication = null,
                onClick = onDismiss
            )
    ) {
        val viewportWidthPx = constraints.maxWidth.toFloat()
        val viewportHeightPx = constraints.maxHeight.toFloat()
        val viewportWidthDp = with(density) { viewportWidthPx.toDp().value }
        val folderLayoutSpec = remember(folderColumns, gridIconSizeDp, viewportWidthDp, sortedKeys.size, isEditMode) {
            computeFolderOverlayLayoutSpec(
                folderColumns = folderColumns,
                gridIconSizeDp = gridIconSizeDp,
                availableWidthDp = viewportWidthDp,
                itemCount = sortedKeys.size,
                isEditMode = isEditMode
            )
        }
        val displayCols = folderLayoutSpec.effectiveColumns
        val horizontalOuterPaddingPx = with(density) { folderLayoutSpec.horizontalOuterPaddingDp.dp.toPx() }
        val verticalOuterPaddingPx = with(density) { 14.dp.toPx() }
        val anchorGapPx = with(density) { 10.dp.toPx() }
        val maxCardWidthPx = with(density) { folderLayoutSpec.maxCardWidthDp.dp.toPx() }
        val windowSpec = LocalWindowSpec.current
        val safeOverlayBounds = if (windowSpec?.hasVerticalFold == true) {
            val anchorCenterXDp = anchorBounds?.let { ((it.left + it.right) * 0.5f) / windowSpec.density.coerceAtLeast(1f) }
            resolveSafeOverlayBounds(
                viewportWidthDp = windowSpec.widthDp.toFloat(),
                fold = windowSpec.fold,
                density = windowSpec.density,
                anchorCenterXDp = anchorCenterXDp
            )
        } else {
            null
        }
        val safeStartPx = safeOverlayBounds?.let { with(density) { it.startPaddingDp.dp.toPx() } } ?: 0f
        val safeEndPx = safeOverlayBounds?.let { viewportWidthPx - with(density) { it.endPaddingDp.dp.toPx() } } ?: viewportWidthPx
        val safeViewportSpanPx = (safeEndPx - safeStartPx).coerceAtLeast(180f)
        val effectiveCardWidthPx = minOf(
            (safeViewportSpanPx - horizontalOuterPaddingPx * 2f).coerceAtLeast(180f),
            maxCardWidthPx
        )
        val effectiveCardWidthDp = with(density) { effectiveCardWidthPx.toDp() }
        val cardWidthInt = effectiveCardWidthPx.roundToInt().coerceAtLeast(1)
        val maxContentHeightInt = (viewportHeightPx - topInsetPx - bottomInsetPx - imeBottomInsetPx - verticalOuterPaddingPx * 2f)
            .roundToInt()
            .coerceAtLeast(120)

        Layout(
            modifier = Modifier.fillMaxSize(),
            content = {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .width(effectiveCardWidthDp)
                        .then(contentModifier)
                        .focusRequester(keyFocusRequester)
                    .focusable()
                    .onPreviewKeyEvent { keyEvent ->
                        if (keyEvent.type != KeyEventType.KeyDown || showAddAppPicker || menuForKey != null) {
                            return@onPreviewKeyEvent false
                        }
                        if (isEditingName) {
                            if (keyEvent.key == Key.Escape) {
                                isEditingName = false
                                return@onPreviewKeyEvent true
                            }
                            return@onPreviewKeyEvent false
                        }
                        val dir = when (keyEvent.key) {
                            Key.DirectionUp -> FolderNavDirection.UP
                            Key.DirectionDown -> FolderNavDirection.DOWN
                            Key.DirectionLeft -> FolderNavDirection.LEFT
                            Key.DirectionRight -> FolderNavDirection.RIGHT
                            else -> null
                        }
                        if (dir != null) {
                            val next = nextFolderGridIndex(
                                currentIndex = focusedIndex,
                                itemCount = sortedKeys.size,
                                columns = displayCols,
                                direction = dir
                            )
                            focusedIndex = next
                            if (next >= 0) {
                                coroutineScope.launch { gridState.animateScrollToItem(next) }
                            }
                            return@onPreviewKeyEvent true
                        }
                        if (keyEvent.key == Key.Enter || keyEvent.key == Key.NumPadEnter || keyEvent.key == Key.DirectionCenter) {
                            val selectedKey = sortedKeys.getOrNull(focusedIndex)
                            val app = selectedKey?.let { appsByKey[it] }
                            if (app != null) {
                                onDismiss()
                                onLaunchApp(app)
                                return@onPreviewKeyEvent true
                            }
                        }
                        if (keyEvent.key == Key.Escape) {
                            onDismiss()
                            return@onPreviewKeyEvent true
                        }
                        false
                    }
                    .clickable(
                        interactionSource = cardInteraction,
                        indication = null,
                        onClick = {}
                    )
            ) {
                // Encabezado con título grande sobre la tarjeta para alcanzar apps sin estirar el pulgar
                FolderOverlayHeader(
                    folderName = folder.name,
                    draftName = draftName,
                    isEditMode = isEditMode,
                    isEditingName = isEditingName,
                    appearance = appearance,
                    onDraftNameChange = { draftName = it },
                    onStartEditName = { isEditingName = true },
                    onSaveName = {
                        onRename(draftName)
                        isEditingName = false
                    },
                    onAddAppClick = { showAddAppPicker = true },
                    onDismiss = onDismiss
                )

                GlassSurfaceContainer(
                    appearance = appearance,
                    opacityPercent = appearance.folderOpacityPercent,
                    shape = RoundedCornerShape(30.dp),
                    tonalElevation = 0.dp,
                    shadowElevation = 0.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (sortedKeys.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(R.string.folder_empty_hint),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    } else {
                        val safeRows = folderRows.coerceIn(2, 6)
                        val rowCellHeightDp = ((folderLayoutSpec.iconSizeDp + if (isEditMode) 46 else 42) * density.fontScale.coerceAtLeast(1f)).roundToInt()
                        LazyVerticalGrid(
                            state = gridState,
                            columns = GridCells.Fixed(displayCols),
                            contentPadding = PaddingValues(
                                horizontal = folderLayoutSpec.cardInnerPaddingHorizontalDp.dp,
                                vertical = 16.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(folderLayoutSpec.gridHorizontalSpacingDp.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = (rowCellHeightDp * safeRows + 32).dp)
                        ) {
                            itemsIndexed(sortedKeys, key = { _, key -> key }) { index, key ->
                                val app = appsByKey[key]
                                val isKeyFocused = index == focusedIndex
                                Box(contentAlignment = Alignment.TopCenter) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(16.dp))
                                            .then(
                                                if (isKeyFocused) {
                                                    Modifier
                                                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f))
                                                        .border(
                                                            width = 1.5.dp,
                                                            color = MaterialTheme.colorScheme.primary,
                                                            shape = RoundedCornerShape(16.dp)
                                                        )
                                                } else {
                                                    Modifier
                                                }
                                            )
                                            .onSecondaryClick(key) {
                                                if (isEditMode) {
                                                    menuForKey = key
                                                } else if (app != null) {
                                                    onDismiss()
                                                    onAppLongPress(app)
                                                }
                                            }
                                            .combinedClickable(
                                                onClickLabel = "Abrir ${app?.label ?: key.substringBefore('/')}",
                                                onClick = {
                                                    if (app != null) {
                                                        onDismiss()
                                                        onLaunchApp(app)
                                                    }
                                                },
                                                onLongClickLabel = if (isEditMode) "Opciones en carpeta" else "Atajos y opciones",
                                                onLongClick = {
                                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    if (isEditMode) {
                                                        menuForKey = key
                                                    } else if (app != null) {
                                                        onDismiss()
                                                        onAppLongPress(app)
                                                    }
                                                }
                                            )
                                            .padding(
                                                horizontal = folderLayoutSpec.cellHorizontalPaddingDp.dp,
                                                vertical = 4.dp
                                            )
                                    ) {
                                        AppIconTile(
                                            componentKey = key,
                                            label = app?.label ?: key.substringBefore('/'),
                                            iconCache = iconCache,
                                            iconShape = iconShape,
                                            useThemedIcons = useThemedIcons,
                                            iconSize = folderLayoutSpec.iconSizeDp.dp,
                                            labelGap = 5.dp,
                                            showLabel = true,
                                            labelColor = MaterialTheme.colorScheme.onSurface,
                                            shadowAlpha = if (isDarkSurface) 0.45f else 0f,
                                            priority = IconLoadPriority.OPEN_FOLDER
                                        )
                                    }

                                    if (isEditMode) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .size(48.dp)
                                                .clickable { menuForKey = key },
                                            contentAlignment = Alignment.TopEnd
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(22.dp)
                                                    .clip(CircleShape)
                                                    .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.92f))
                                                    .border(0.75.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.MoreHoriz,
                                                    contentDescription = stringResource(R.string.home_item_options_desc, app?.label ?: key.substringBefore('/')),
                                                    modifier = Modifier.size(14.dp),
                                                    tint = MaterialTheme.colorScheme.onSurface
                                                )
                                            }
                                        }
                                    } else if (appearance.showNotificationBadges) {
                                        AppNotificationBadgeDot(
                                            componentKey = key,
                                            enabled = true,
                                            modifier = Modifier.align(Alignment.TopEnd)
                                        )
                                    }

                                    DropdownMenu(
                                        expanded = menuForKey == key,
                                        onDismissRequest = { menuForKey = null }
                                    ) {
                                        if (sortMode == AppSortMode.MANUAL && index > 0) {
                                            DropdownMenuItem(
                                                text = { Text(stringResource(R.string.folder_move_back)) },
                                                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null) },
                                                onClick = {
                                                    menuForKey = null
                                                    onReorderApp(index, index - 1)
                                                }
                                            )
                                        }
                                        if (sortMode == AppSortMode.MANUAL && index < sortedKeys.lastIndex) {
                                            DropdownMenuItem(
                                                text = { Text(stringResource(R.string.folder_move_forward)) },
                                                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.ArrowForward, null) },
                                                onClick = {
                                                    menuForKey = null
                                                    onReorderApp(index, index + 1)
                                                }
                                            )
                                        }
                                        if (onSetCoverApp != null) {
                                            val isCurrentCover = folder.coverAppKey == key
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        stringResource(
                                                            if (isCurrentCover) R.string.folder_remove_cover
                                                            else R.string.folder_use_as_cover
                                                        )
                                                    )
                                                },
                                                leadingIcon = { Icon(Icons.Rounded.Folder, null) },
                                                onClick = {
                                                    menuForKey = null
                                                    onSetCoverApp(if (isCurrentCover) null else key)
                                                }
                                            )
                                        }
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.folder_move_to_page)) },
                                            leadingIcon = { Icon(Icons.Rounded.Output, null) },
                                            onClick = {
                                                menuForKey = null
                                                onExtractToPage(key)
                                            }
                                        )
                                        if (!isDockFolder) {
                                            DropdownMenuItem(
                                                text = { Text(stringResource(R.string.folder_send_to_dock)) },
                                                leadingIcon = { Icon(Icons.Rounded.Dock, null) },
                                                onClick = {
                                                    menuForKey = null
                                                    onExtractToDock(key)
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        measurePolicy = { measurables, constraints ->
            val childConstraints = constraints.copy(
                minWidth = cardWidthInt.coerceAtMost(constraints.maxWidth),
                maxWidth = cardWidthInt.coerceAtMost(constraints.maxWidth),
                minHeight = 0,
                maxHeight = maxContentHeightInt.coerceAtMost(constraints.maxHeight)
            )
            val placeable = measurables.first().measure(childConstraints)
            val measuredPlacement = computeFolderOverlayPlacement(
                anchorBounds = anchorBounds,
                cardWidthPx = placeable.width.toFloat(),
                estimatedCardHeightPx = placeable.height.toFloat(),
                viewportWidthPx = constraints.maxWidth.toFloat(),
                viewportHeightPx = constraints.maxHeight.toFloat(),
                topInsetPx = topInsetPx,
                bottomInsetPx = bottomInsetPx,
                horizontalOuterPaddingPx = horizontalOuterPaddingPx,
                verticalOuterPaddingPx = verticalOuterPaddingPx,
                anchorGapPx = anchorGapPx,
                imeBottomInsetPx = imeBottomInsetPx
            )
            val rawX = if (measuredPlacement.anchorBelowIcon) {
                measuredPlacement.offsetXPx
            } else {
                (safeStartPx + (safeViewportSpanPx - placeable.width) / 2f).roundToInt()
            }
            val x = if (safeOverlayBounds != null) {
                val minX = (safeStartPx + horizontalOuterPaddingPx).roundToInt()
                val maxX = (safeEndPx - horizontalOuterPaddingPx - placeable.width).roundToInt().coerceAtLeast(minX)
                rawX.coerceIn(minX, maxX)
            } else {
                rawX.coerceAtLeast(0)
            }
            val y = if (measuredPlacement.anchorBelowIcon) {
                measuredPlacement.offsetYPx
            } else {
                (constraints.maxHeight - bottomInsetPx - imeBottomInsetPx - verticalOuterPaddingPx - placeable.height)
                    .roundToInt()
                    .coerceAtLeast(topInsetPx.roundToInt())
            }
            layout(constraints.maxWidth, constraints.maxHeight) {
                placeable.placeRelative(x, y)
            }
        }
        )
    }

    if (showAddAppPicker) {
        val candidates = remember(allVisibleApps, folder.appKeys) {
            allVisibleApps.filter { it.componentKey !in folder.appKeys }
        }
        var pickerQuery by remember { mutableStateOf("") }
        var selectedKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
        val filteredCandidates = remember(candidates, pickerQuery) {
            val q = pickerQuery.trim().lowercase()
            if (q.isEmpty()) {
                candidates
            } else {
                candidates.filter {
                    it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q)
                }
            }
        }
        LauncherGlassDialogOverlay(
            appearance = appearance,
            onDismiss = { showAddAppPicker = false },
            maxWidthDp = 640.dp,
            maxHeightDp = 560.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = stringResource(R.string.folder_add_apps_to, folder.name),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                OutlinedTextField(
                    value = pickerQuery,
                    onValueChange = { pickerQuery = it },
                    singleLine = true,
                    placeholder = { Text(stringResource(R.string.folder_search_app_hint)) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp)
                )
                if (filteredCandidates.isEmpty()) {
                    Text(
                        text = if (candidates.isEmpty()) {
                            stringResource(R.string.folder_picker_no_apps)
                        } else {
                            stringResource(R.string.folder_picker_no_matches, pickerQuery)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 88.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        itemsIndexed(filteredCandidates, key = { _, app -> app.componentKey }) { _, app ->
                            val isSelected = app.componentKey in selectedKeys
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        if (isSelected) {
                                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                        } else {
                                            Color.Transparent
                                        }
                                    )
                                    .clickable {
                                        selectedKeys = if (isSelected) {
                                            selectedKeys - app.componentKey
                                        } else {
                                            selectedKeys + app.componentKey
                                        }
                                    }
                                    .padding(6.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                AppIconTile(
                                    componentKey = app.componentKey,
                                    label = app.label,
                                    iconCache = iconCache,
                                    iconShape = iconShape,
                                    useThemedIcons = useThemedIcons,
                                    iconSize = 48.dp,
                                    labelGap = 4.dp,
                                    showLabel = true,
                                    labelColor = MaterialTheme.colorScheme.onSurface,
                                    shadowAlpha = if (isDarkSurface) 0.45f else 0f,
                                    priority = IconLoadPriority.FOREGROUND_OVERLAY
                                )
                                Checkbox(
                                    checked = isSelected,
                                    onCheckedChange = null,
                                    modifier = Modifier.align(Alignment.TopEnd)
                                )
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = { showAddAppPicker = false }) {
                        Text(stringResource(R.string.action_cancel))
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        enabled = selectedKeys.isNotEmpty(),
                        onClick = {
                            selectedKeys.forEach { onAddApp(it) }
                            showAddAppPicker = false
                        }
                    ) {
                        Text(
                            if (selectedKeys.isEmpty()) {
                                stringResource(R.string.folder_add_action)
                            } else {
                                stringResource(R.string.folder_add_action_count, selectedKeys.size)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FolderOverlayHeader(
    folderName: String,
    draftName: String,
    isEditMode: Boolean,
    isEditingName: Boolean,
    appearance: AppearanceConfig,
    onDraftNameChange: (String) -> Unit,
    onStartEditName: () -> Unit,
    onSaveName: () -> Unit,
    onAddAppClick: () -> Unit,
    onDismiss: () -> Unit
) {
    if (isEditingName) {
        val renameFocusRequester = remember { FocusRequester() }
        val keyboardController = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
        LaunchedEffect(Unit) {
            renameFocusRequester.requestFocus()
            keyboardController?.show()
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = draftName,
                onValueChange = onDraftNameChange,
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = { onSaveName() }),
                shape = RoundedCornerShape(20.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = MaterialTheme.colorScheme.onSurface,
                    unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                    focusedContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.84f),
                    focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f),
                    cursorColor = MaterialTheme.colorScheme.primary
                ),
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(renameFocusRequester)
            )
            HeaderActionPill(appearance = appearance, onClick = onSaveName) {
                Icon(
                    Icons.Rounded.Check,
                    contentDescription = stringResource(R.string.folder_save_name_desc),
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    } else {
        val sideReservation = if (isEditMode) 82.dp else 44.dp
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = sideReservation)
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(onClick = onStartEditName)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = folderName,
                    style = MaterialTheme.typography.headlineSmall.copy(
                        shadow = Shadow(
                            color = Color.Black.copy(alpha = 0.48f),
                            offset = Offset(0f, 1.5f),
                            blurRadius = 6f
                        )
                    ),
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.size(6.dp))
                Icon(
                    imageVector = Icons.Rounded.Edit,
                    contentDescription = stringResource(R.string.folder_rename_desc),
                    tint = Color.White.copy(alpha = 0.88f),
                    modifier = Modifier.size(18.dp)
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.align(Alignment.CenterEnd)
            ) {
                if (isEditMode) {
                    HeaderActionPill(appearance = appearance, onClick = onAddAppClick) {
                        Icon(
                            Icons.Rounded.Add,
                            contentDescription = stringResource(R.string.folder_add_app_desc),
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                HeaderActionPill(appearance = appearance, onClick = onDismiss) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.folder_close_desc),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun HeaderActionPill(
    appearance: AppearanceConfig,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    GlassSurfaceContainer(
        appearance = appearance,
        opacityPercent = appearance.folderOpacityPercent,
        shape = CircleShape,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            content()
        }
    }
}
