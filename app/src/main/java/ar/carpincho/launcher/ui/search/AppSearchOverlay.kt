/**
 * Qué hace: Buscador rápido de aplicaciones con foco automático, resultados en tiempo real y recientes.
 * Cómo se usa: Abrir mediante gesto hacia arriba o desde el modo edición en LauncherRoot.
 */
package ar.carpincho.launcher.ui.search

import androidx.compose.ui.res.stringResource
import ar.carpincho.launcher.R

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import ar.carpincho.launcher.ui.components.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import ar.carpincho.launcher.data.apps.IconLoadPriority
import ar.carpincho.launcher.data.apps.IconLoader
import ar.carpincho.launcher.domain.model.WindowSpec
import ar.carpincho.launcher.domain.model.AppearanceConfig
import ar.carpincho.launcher.domain.model.IconShape
import ar.carpincho.launcher.domain.model.InstalledApp
import ar.carpincho.launcher.domain.model.SurfaceStyle
import ar.carpincho.launcher.ui.components.AppIconTile
import ar.carpincho.launcher.ui.components.CarpinchoEmptyStateCard
import ar.carpincho.launcher.ui.components.EmptyStateKind
import ar.carpincho.launcher.ui.components.FolderNavDirection
import ar.carpincho.launcher.ui.components.GlassSurfaceContainer
import ar.carpincho.launcher.ui.components.LocalGlassBackdropState
import ar.carpincho.launcher.ui.components.LocalReducedGlassEffects
import ar.carpincho.launcher.ui.components.nextFolderGridIndex
import kotlinx.coroutines.launch

data class SearchCatalogKey(
    val catalogVersion: Long,
    val hiddenPackages: Set<String> = emptySet()
)

data class AppSearchGridSpec(
    val iconSizeDp: Int,
    val minCellWidthDp: Int,
    val labelMaxLines: Int
)

/**
 * Calcula tamaño de ícono, ancho mínimo de celda y líneas de etiqueta para el buscador según pantalla y grilla.
 */
fun computeAppSearchGridSpec(
    availableWidthDp: Float,
    configuredIconSizeDp: Int
): AppSearchGridSpec {
    val isTablet = availableWidthDp >= 600f
    val iconSize = if (isTablet) {
        configuredIconSizeDp.coerceIn(68, 96)
    } else {
        configuredIconSizeDp.coerceIn(54, 72)
    }
    val minCellWidth = if (isTablet) {
        (iconSize + 44).coerceAtLeast(116)
    } else {
        (iconSize + 34).coerceAtLeast(92)
    }
    return AppSearchGridSpec(
        iconSizeDp = iconSize,
        minCellWidthDp = minCellWidth,
        labelMaxLines = 2
    )
}

/**
 * Garantiza opacidad mínima legible para el panel flotante del buscador sobre widgets o fondos claros.
 */
internal fun computeSearchOverlayGlassOpacity(folderOpacityPercent: Int): Int =
    folderOpacityPercent.coerceIn(78, 96)

/**
 * Evita dejar una franja inferior vacía entre la grilla de resultados y el teclado en teléfonos.
 */
internal fun computeSearchPanelBottomPaddingDp(isTablet: Boolean): Int =
    if (isTablet) 14 else 0

/**
 * Calcula la opacidad del scrim del buscador para evitar que los íconos del escritorio sangren detrás de los resultados.
 */
internal fun computeSearchOverlayScrimAlpha(
    isGlass: Boolean,
    hasBackdropBlur: Boolean
): Float = when {
    !isGlass -> 0.95f
    hasBackdropBlur -> 0.85f
    else -> 0.94f
}

internal fun shouldInterceptSearchDirectionKey(
    isHorizontalArrow: Boolean,
    focusedIndex: Int
): Boolean = !isHorizontalArrow || focusedIndex >= 0

internal fun computeAppSearchGridColumns(
    availableWidthDp: Float,
    minCellWidthDp: Int,
    spacingDp: Float = 12f
): Int {
    val safeMin = minCellWidthDp.coerceAtLeast(1).toFloat()
    val safeGap = spacingDp.coerceAtLeast(0f)
    return ((availableWidthDp + safeGap) / (safeMin + safeGap)).toInt().coerceAtLeast(1)
}

/**
 * Resuelve la cantidad de columnas del buscador igualando la grilla del inicio en teléfonos (4 columnas por defecto).
 */
internal fun resolveAppSearchGridColumns(
    availableWidthDp: Float,
    preferredColumns: Int,
    minCellWidthDp: Int,
    spacingDp: Float = 8f
): Int = if (availableWidthDp in 300f..599.9f) {
    preferredColumns.coerceIn(4, 5)
} else {
    computeAppSearchGridColumns(
        availableWidthDp = availableWidthDp,
        minCellWidthDp = minCellWidthDp,
        spacingDp = spacingDp
    )
}

/**
 * Ajusta el tamaño de ícono en el buscador para que todas las columnas entren sin apretarse encima del teclado.
 */
internal fun resolveAppSearchTileIconSizeDp(
    gridWidthDp: Float,
    columns: Int,
    baseIconSizeDp: Int,
    spacingDp: Float = 8f
): Int {
    val safeCols = columns.coerceAtLeast(1)
    val cellWidth = (gridWidthDp - spacingDp * (safeCols - 1)) / safeCols
    val maxForCell = (cellWidth - 22f).toInt().coerceAtLeast(46)
    return baseIconSizeDp.coerceIn(46, maxForCell)
}

internal fun nextSearchGridIndex(
    currentIndex: Int,
    itemCount: Int,
    columns: Int,
    direction: FolderNavDirection
): Int {
    if (itemCount <= 0) return -1
    if (direction == FolderNavDirection.UP && currentIndex in 0 until columns.coerceAtLeast(1)) {
        return -1
    }
    return nextFolderGridIndex(
        currentIndex = currentIndex,
        itemCount = itemCount,
        columns = columns,
        direction = direction
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppSearchOverlay(
    searchApps: suspend (String) -> List<InstalledApp>,
    catalogVersion: Long = 0L,
    hiddenPackages: Set<String> = emptySet(),
    iconCache: IconLoader,
    iconShape: IconShape,
    useThemedIcons: Boolean,
    appearance: AppearanceConfig = AppearanceConfig(),
    preferredIconSizeDp: Int = 54,
    preferredColumns: Int = 4,
    initialQuery: String = "",
    onLaunchApp: (InstalledApp) -> Unit,
    onAppLongPress: (InstalledApp) -> Unit,
    onDismiss: () -> Unit
) {
    var queryField by remember(initialQuery) {
        mutableStateOf(
            TextFieldValue(
                text = initialQuery,
                selection = TextRange(initialQuery.length)
            )
        )
    }
    val query = queryField.text
    var results by remember { mutableStateOf<List<InstalledApp>>(emptyList()) }
    var focusedIndex by remember { mutableIntStateOf(-1) }
    val gridState = rememberLazyGridState()
    val coroutineScope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        try {
            focusRequester.requestFocus()
        } catch (_: Throwable) {
            // El campo todavía no está acoplado al árbol de foco
        }
    }

    val catalogKey = remember(catalogVersion, hiddenPackages) {
        SearchCatalogKey(catalogVersion = catalogVersion, hiddenPackages = hiddenPackages)
    }

    LaunchedEffect(query, catalogKey) {
        results = searchApps(query)
        focusedIndex = -1
    }

    val isGlass = appearance.surfaceStyle != SurfaceStyle.STANDARD
    val hasBackdropBlur = !LocalReducedGlassEffects.current || LocalGlassBackdropState.current?.layer != null
    val overlayBgAlpha = computeSearchOverlayScrimAlpha(
        isGlass = isGlass,
        hasBackdropBlur = hasBackdropBlur
    )
    val scrimInteraction = remember { MutableInteractionSource() }
    val panelInteraction = remember { MutableInteractionSource() }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .testTag("launcher_search_overlay")
    ) {
        val containerWidthDp = maxWidth.value
        val windowMetrics = WindowSpec.resolve(containerWidthDp.toInt(), maxHeight.value.toInt())
        val isTablet = containerWidthDp >= 600f
        val searchSpec = remember(containerWidthDp, preferredIconSizeDp) {
            computeAppSearchGridSpec(
                availableWidthDp = containerWidthDp,
                configuredIconSizeDp = preferredIconSizeDp
            )
        }
        val gridSpacingDp = if (isTablet) 12f else 8f
        val gridWidthDp = if (isTablet) {
            minOf(containerWidthDp - 48f, windowMetrics.searchMaxWidthDp.toFloat()) - 40f
        } else {
            containerWidthDp - 32f
        }.coerceAtLeast(120f)
        val computedCols = resolveAppSearchGridColumns(
            availableWidthDp = gridWidthDp,
            preferredColumns = preferredColumns,
            minCellWidthDp = searchSpec.minCellWidthDp,
            spacingDp = gridSpacingDp
        )
        val tileIconSizeDp = if (isTablet) {
            searchSpec.iconSizeDp
        } else {
            resolveAppSearchTileIconSizeDp(
                gridWidthDp = gridWidthDp,
                columns = computedCols,
                baseIconSizeDp = searchSpec.iconSizeDp,
                spacingDp = gridSpacingDp
            )
        }

        val searchPanelContent: @Composable (Modifier) -> Unit = { containerModifier ->
            Column(
                modifier = containerModifier
                    .onPreviewKeyEvent { keyEvent ->
                        if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        val dir = when (keyEvent.key) {
                            Key.DirectionUp -> FolderNavDirection.UP
                            Key.DirectionDown -> FolderNavDirection.DOWN
                            Key.DirectionLeft -> FolderNavDirection.LEFT
                            Key.DirectionRight -> FolderNavDirection.RIGHT
                            else -> null
                        }
                        if (dir != null && results.isNotEmpty()) {
                            val isHorizontal = dir == FolderNavDirection.LEFT || dir == FolderNavDirection.RIGHT
                            if (!shouldInterceptSearchDirectionKey(isHorizontal, focusedIndex)) {
                                return@onPreviewKeyEvent false
                            }
                            val next = nextSearchGridIndex(
                                currentIndex = focusedIndex,
                                itemCount = results.size,
                                columns = computedCols,
                                direction = dir
                            )
                            focusedIndex = next
                            if (next >= 0) {
                                coroutineScope.launch { gridState.animateScrollToItem(next) }
                            }
                            return@onPreviewKeyEvent true
                        }
                        if (keyEvent.key == Key.Enter || keyEvent.key == Key.NumPadEnter || keyEvent.key == Key.DirectionCenter) {
                            val targetApp = results.getOrNull(focusedIndex) ?: results.firstOrNull()
                            if (targetApp != null) {
                                onDismiss()
                                onLaunchApp(targetApp)
                                return@onPreviewKeyEvent true
                            }
                        }
                        if (keyEvent.key == Key.Menu) {
                            val targetApp = results.getOrNull(focusedIndex) ?: results.firstOrNull()
                            if (targetApp != null) {
                                onAppLongPress(targetApp)
                                return@onPreviewKeyEvent true
                            }
                        }
                        if (keyEvent.key == Key.Escape) {
                            onDismiss()
                            return@onPreviewKeyEvent true
                        }
                        false
                    }
                    .padding(
                        start = if (isTablet) 20.dp else 16.dp,
                        end = if (isTablet) 20.dp else 16.dp,
                        top = 14.dp,
                        bottom = computeSearchPanelBottomPaddingDp(isTablet).dp
                    )
            ) {
                val searchRow: @Composable () -> Unit = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedTextField(
                            value = queryField,
                            onValueChange = { queryField = it },
                            placeholder = { Text(stringResource(R.string.search_app_placeholder)) },
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                            trailingIcon = {
                                if (query.isNotEmpty()) {
                                    IconButton(onClick = { queryField = TextFieldValue("") }) {
                                        Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.search_clear_desc))
                                    }
                                }
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = {
                                    val targetApp = results.getOrNull(focusedIndex) ?: results.firstOrNull()
                                    targetApp?.let { app ->
                                        onDismiss()
                                        onLaunchApp(app)
                                    }
                                }
                            ),
                            colors = if (isGlass) {
                                OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.78f),
                                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f),
                                    focusedTextColor = MaterialTheme.colorScheme.onSurface,
                                    unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                                    focusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unfocusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    focusedLeadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unfocusedLeadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    focusedBorderColor = Color.Transparent,
                                    unfocusedBorderColor = Color.Transparent
                                )
                            } else {
                                OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.90f),
                                    focusedTextColor = MaterialTheme.colorScheme.onSurface,
                                    unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                                    focusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unfocusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    focusedLeadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unfocusedLeadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    focusedBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                                    unfocusedBorderColor = Color.Transparent
                                )
                            },
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(focusRequester)
                        )
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.search_close_desc))
                        }
                    }
                }
                if (isGlass && !isTablet) {
                    GlassSurfaceContainer(
                        appearance = appearance,
                        opacityPercent = appearance.folderOpacityPercent,
                        shape = RoundedCornerShape(26.dp),
                        tonalElevation = 4.dp,
                        shadowElevation = 8.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        searchRow()
                    }
                } else {
                    searchRow()
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = if (query.isBlank()) {
                        stringResource(R.string.search_recent_and_suggested)
                    } else {
                        stringResource(R.string.search_results_count, results.size)
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.86f)
                )

                Spacer(modifier = Modifier.height(10.dp))

                if (results.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = !isTablet)
                            .padding(horizontal = 12.dp, vertical = 24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CarpinchoEmptyStateCard(
                            kind = EmptyStateKind.NO_SEARCH_RESULTS,
                            title = stringResource(R.string.search_no_matches_title),
                            description = if (query.isBlank()) {
                                "Todavía no hay aplicaciones disponibles para mostrar."
                            } else {
                                "No encontramos aplicaciones para \"$query\"."
                            }
                        )
                    }
                } else {
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Fixed(computedCols),
                        contentPadding = PaddingValues(bottom = if (isTablet) 16.dp else 24.dp),
                        verticalArrangement = Arrangement.spacedBy(if (isTablet) 16.dp else 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(gridSpacingDp.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = !isTablet)
                    ) {
                        itemsIndexed(results, key = { _, it -> it.componentKey }) { index, app ->
                            val isFocused = index == focusedIndex
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(16.dp))
                                    .then(
                                        if (isFocused) {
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
                                    .combinedClickable(
                                        onClick = {
                                            onDismiss()
                                            onLaunchApp(app)
                                        },
                                        onLongClick = { onAppLongPress(app) }
                                    )
                                    .padding(if (isTablet) 6.dp else 4.dp),
                                contentAlignment = Alignment.TopCenter
                            ) {
                                AppIconTile(
                                    componentKey = app.componentKey,
                                    label = app.label,
                                    iconCache = iconCache,
                                    iconShape = iconShape,
                                    useThemedIcons = useThemedIcons,
                                    iconSize = tileIconSizeDp.dp,
                                    labelGap = 5.dp,
                                    showLabel = true,
                                    labelColor = MaterialTheme.colorScheme.onSurface,
                                    labelMaxLines = searchSpec.labelMaxLines,
                                    priority = IconLoadPriority.FOREGROUND_OVERLAY
                                )
                            }
                        }
                    }
                }
            }
        }

        if (isTablet) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.45f))
                    .clickable(
                        interactionSource = scrimInteraction,
                        indication = null,
                        onClick = onDismiss
                    )
                    .statusBarsPadding()
                    .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
                    .padding(horizontal = 24.dp, vertical = 20.dp),
                contentAlignment = Alignment.Center
            ) {
                val panelModifier = Modifier
                    .widthIn(max = windowMetrics.searchMaxWidthDp.dp)
                    .heightIn(max = 640.dp)
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = panelInteraction,
                        indication = null,
                        onClick = {}
                    )
                if (isGlass) {
                    GlassSurfaceContainer(
                        appearance = appearance,
                        opacityPercent = computeSearchOverlayGlassOpacity(appearance.folderOpacityPercent),
                        shape = RoundedCornerShape(28.dp),
                        tonalElevation = 8.dp,
                        shadowElevation = 18.dp,
                        modifier = panelModifier
                    ) {
                        searchPanelContent(Modifier.fillMaxWidth())
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(28.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.98f),
                        tonalElevation = 8.dp,
                        shadowElevation = 18.dp,
                        modifier = panelModifier
                    ) {
                        searchPanelContent(Modifier.fillMaxWidth())
                    }
                }
            }
        } else {
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = overlayBgAlpha),
                modifier = Modifier.fillMaxSize()
            ) {
                searchPanelContent(
                    Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
                )
            }
        }
    }
}
