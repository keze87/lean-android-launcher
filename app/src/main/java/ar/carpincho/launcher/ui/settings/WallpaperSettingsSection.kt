/**
 * Qué hace: Implementa la subpantalla de Fondos de pantalla (Explorar Wallhaven, Galería local y Ajustes de rotación/parallax/almacenamiento).
 * Cómo se usa: Renderizada dentro de SettingsActivity cuando el destino activo es SettingsDestination.WALLPAPERS.
 */
package ar.carpincho.launcher.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import ar.carpincho.launcher.ui.components.Icons
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ar.carpincho.launcher.data.wallhaven.WallpaperStorage
import ar.carpincho.launcher.domain.model.MIN_RESOLUTION_PRESETS
import ar.carpincho.launcher.domain.model.SavedWallpaperItem
import ar.carpincho.launcher.domain.model.VALID_ROTATE_INTERVALS
import ar.carpincho.launcher.domain.model.VALID_WALLHAVEN_SORTINGS
import ar.carpincho.launcher.domain.model.WallhavenCategory
import ar.carpincho.launcher.domain.model.WallhavenFilter
import ar.carpincho.launcher.domain.model.WallhavenPageMeta
import ar.carpincho.launcher.domain.model.WallpaperConfig
import ar.carpincho.launcher.domain.model.WallpaperItem
import ar.carpincho.launcher.domain.model.WallpaperParallaxMode
import ar.carpincho.launcher.domain.model.WallpaperRotationSource
import ar.carpincho.launcher.ui.components.CarpinchoEmptyStateCard
import ar.carpincho.launcher.ui.components.EmptyStateKind
import ar.carpincho.launcher.ui.home.PendingWallpaperSave
import ar.carpincho.launcher.ui.theme.carpinchoFilterChipColors
import coil3.compose.AsyncImage
import java.util.Locale

@Composable
fun WallpaperSettingsContent(
    wallpaperConfig: WallpaperConfig,
    wallpapers: List<WallpaperItem>,
    savedWallpapers: List<SavedWallpaperItem>,
    storageStats: WallpaperStorage.WallpaperStorageStats,
    pageMeta: WallhavenPageMeta,
    isLoading: Boolean,
    statusMessage: String?,
    activeTab: WallpaperHubTab,
    pendingWallpaperSaveWarning: PendingWallpaperSave?,
    modifier: Modifier = Modifier,
    onSelectTab: (WallpaperHubTab) -> Unit,
    onApplyFilter: (WallhavenFilter) -> Unit,
    onApplyWallpaperUrl: (String) -> Unit,
    onSaveAndSetDefault: (String) -> Unit,
    onApplySavedWallpaper: (SavedWallpaperItem, Boolean) -> Unit,
    onDeleteSavedWallpaper: (SavedWallpaperItem) -> Unit,
    onToggleFavoriteWallpaper: (SavedWallpaperItem) -> Unit,
    onImportLocal: () -> Unit,
    onUpdateWallpaperConfig: (WallpaperConfig) -> Unit,
    onRotateWallpaperNow: () -> Unit,
    onRefreshGallery: () -> Unit,
    onEnsureExploreLoaded: () -> Unit,
    onClearWallpaperCache: () -> Unit,
    onOpenPreviewUriChanged: (String?) -> Unit,
    onConfirmPendingWallpaperSave: () -> Unit,
    onDismissPendingWallpaperSave: () -> Unit
) {
    var selectedWallhavenIndex by remember { mutableStateOf<Int?>(null) }
    var selectedSavedIndex by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(activeTab) {
        when (activeTab) {
            WallpaperHubTab.EXPLORE -> onEnsureExploreLoaded()
            WallpaperHubTab.GALLERY -> onRefreshGallery()
            WallpaperHubTab.SETTINGS -> Unit
        }
    }

    val openPreviewUri = if (activeTab == WallpaperHubTab.GALLERY) {
        selectedSavedIndex?.let { idx -> savedWallpapers.getOrNull(idx)?.uriString }
    } else {
        null
    }
    LaunchedEffect(openPreviewUri) {
        onOpenPreviewUriChanged(openPreviewUri)
    }
    DisposableEffect(Unit) {
        onDispose { onOpenPreviewUriChanged(null) }
    }

    Column(modifier = modifier.fillMaxSize()) {
        WallpaperHubHeaderCard(
            wallpaperConfig = wallpaperConfig,
            savedCount = savedWallpapers.size,
            canRotateNow = wallpapers.isNotEmpty() || savedWallpapers.isNotEmpty(),
            activeTab = activeTab,
            onSelectTab = onSelectTab,
            onRotateWallpaperNow = onRotateWallpaperNow
        )
        Spacer(modifier = Modifier.height(10.dp))

        when (activeTab) {
            WallpaperHubTab.EXPLORE -> ExploreWallhavenGrid(
                wallpaperConfig = wallpaperConfig,
                wallpapers = wallpapers,
                pageMeta = pageMeta,
                isLoading = isLoading,
                statusMessage = statusMessage,
                modifier = Modifier.weight(1f),
                onApplyFilter = onApplyFilter,
                onSelectIndex = { selectedWallhavenIndex = it }
            )

            WallpaperHubTab.GALLERY -> LocalGalleryGrid(
                wallpaperConfig = wallpaperConfig,
                savedWallpapers = savedWallpapers,
                modifier = Modifier.weight(1f),
                onImportLocal = onImportLocal,
                onSelectIndex = { selectedSavedIndex = it }
            )

            WallpaperHubTab.SETTINGS -> WallpaperPreferencesColumn(
                wallpaperConfig = wallpaperConfig,
                storageStats = storageStats,
                modifier = Modifier.weight(1f),
                onUpdateWallpaper = onUpdateWallpaperConfig,
                onClearWallpaperCache = onClearWallpaperCache
            )
        }
    }

    // Vista previa deslizable para resultados de Wallhaven
    selectedWallhavenIndex?.let { startIndex ->
        if (wallpapers.isNotEmpty()) {
            val safeStart = startIndex.coerceIn(0, wallpapers.lastIndex)
            val pagerState = rememberPagerState(initialPage = safeStart, pageCount = { wallpapers.size })
            val currentItem = wallpapers.getOrNull(pagerState.currentPage)
            if (currentItem == null) {
                selectedWallhavenIndex = null
            } else {
            val mb = if (currentItem.fileSizeBytes > 0) {
                String.format(Locale.US, "%.1f MB", currentItem.fileSizeBytes / (1024f * 1024f))
            } else {
                "--"
            }
            AlertDialog(
                onDismissRequest = { selectedWallhavenIndex = null },
                title = {
                    Text("Wallhaven (${pagerState.currentPage + 1}/${wallpapers.size}) • ${currentItem.resolutionLabel}")
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        WallpaperPreviewPager(
                            pagerState = pagerState,
                            imageModelAt = { wallpapers[it].thumbUrl },
                            descriptionAt = { wallpapers[it].resolutionLabel }
                        )
                        Text(
                            text = "Categoría: ${currentItem.category} • Ratio: ${String.format(Locale.US, "%.2f", currentItem.ratio)} • Peso: $mb",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "Deslizá la imagen para recorrer la galería de esta página.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            onSaveAndSetDefault(currentItem.url)
                            selectedWallhavenIndex = null
                        }
                    ) {
                        Icon(Icons.Rounded.Download, null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Guardar y fijar")
                    }
                },
                dismissButton = {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(
                            onClick = {
                                onApplyWallpaperUrl(currentItem.url)
                                selectedWallhavenIndex = null
                            }
                        ) { Text("Aplicar ahora") }
                        TextButton(onClick = { selectedWallhavenIndex = null }) { Text("Cerrar") }
                    }
                }
            )
            }
        }
    }

    // Vista previa deslizable para la Galería local
    selectedSavedIndex?.let { startIndex ->
        if (savedWallpapers.isNotEmpty()) {
            val safeStart = startIndex.coerceIn(0, savedWallpapers.lastIndex)
            val pagerState = rememberPagerState(initialPage = safeStart, pageCount = { savedWallpapers.size })
            val currentItem = savedWallpapers.getOrNull(pagerState.currentPage)
            if (currentItem == null) {
                selectedSavedIndex = null
            } else {
            val mb = String.format(Locale.US, "%.1f MB", currentItem.fileSizeBytes / (1024f * 1024f))
            AlertDialog(
                onDismissRequest = { selectedSavedIndex = null },
                title = {
                    Text("Galería (${pagerState.currentPage + 1}/${savedWallpapers.size}) • ${currentItem.resolutionLabel}")
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        WallpaperPreviewPager(
                            pagerState = pagerState,
                            imageModelAt = { savedWallpapers[it].uriString },
                            descriptionAt = { savedWallpapers[it].file.name }
                        )
                        Text(
                            text = "Archivo: ${currentItem.file.name} • Peso: $mb",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val isFav = currentItem.uriString in wallpaperConfig.favoriteWallpaperUris
                        OutlinedButton(onClick = { onToggleFavoriteWallpaper(currentItem) }) {
                            Icon(
                                imageVector = if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (isFav) "En favoritos (protegido)" else "Marcar favorito")
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            onApplySavedWallpaper(currentItem, true)
                            selectedSavedIndex = null
                        }
                    ) {
                        Icon(Icons.Rounded.CheckCircle, null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Fijar fondo")
                    }
                },
                dismissButton = {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(
                            onClick = {
                                onApplySavedWallpaper(currentItem, false)
                                selectedSavedIndex = null
                            }
                        ) { Text("Aplicar") }
                        TextButton(
                            onClick = {
                                onDeleteSavedWallpaper(currentItem)
                                selectedSavedIndex = null
                            }
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(2.dp))
                            Text("Borrar")
                        }
                        TextButton(onClick = { selectedSavedIndex = null }) { Text("Cerrar") }
                    }
                }
            )
            }
        }
    }

    pendingWallpaperSaveWarning?.let { pending ->
        val savedMb = (pending.currentSavedBytes / (1024L * 1024L)).coerceAtLeast(1L)
        AlertDialog(
            onDismissRequest = onDismissPendingWallpaperSave,
            title = { Text("Galería cerca del límite (500 MB)") },
            text = {
                Text(
                    "Tus fondos guardados ya ocupan $savedMb MB. " +
                        "Los fondos de Wallhaven sin uso reciente se podan automáticamente, " +
                        "pero las imágenes importadas se conservan hasta que las borres."
                )
            },
            confirmButton = {
                Button(onClick = onConfirmPendingWallpaperSave) {
                    Text("Guardar igual")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = {
                            onDismissPendingWallpaperSave()
                            onSelectTab(WallpaperHubTab.GALLERY)
                        }
                    ) {
                        Text("Ir a la Galería")
                    }
                    TextButton(onClick = onDismissPendingWallpaperSave) {
                        Text("Cancelar")
                    }
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WallpaperHubHeaderCard(
    wallpaperConfig: WallpaperConfig,
    savedCount: Int,
    canRotateNow: Boolean,
    activeTab: WallpaperHubTab,
    onSelectTab: (WallpaperHubTab) -> Unit,
    onRotateWallpaperNow: () -> Unit
) {
    val activePreview = if (!wallpaperConfig.useSystemWallpaper) {
        wallpaperConfig.currentWallpaperUrl.ifBlank { wallpaperConfig.defaultWallpaperUri }
    } else {
        ""
    }
    SettingsCard(modifier = Modifier.padding(top = 4.dp)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    if (activePreview.isNotBlank()) {
                        AsyncImage(
                            model = activePreview,
                            contentDescription = "Fondo activo",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Wallpaper,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "Qué se muestra ahora",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = describeActiveWallpaper(wallpaperConfig),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (wallpaperConfig.defaultWallpaperUri.isNotBlank() && !wallpaperConfig.useSystemWallpaper) {
                        Text(
                            text = "Respaldo: ${wallpaperConfig.defaultWallpaperUri.substringAfterLast('/')}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (canRotateNow) {
                    FilledTonalButton(
                        onClick = onRotateWallpaperNow,
                        contentPadding = PaddingValues(horizontal = 12.dp)
                    ) {
                        Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Rotar", maxLines = 1, softWrap = false)
                    }
                }
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val chipColors = carpinchoFilterChipColors()
                WallpaperHubTab.entries.forEach { tab ->
                    val label = if (tab == WallpaperHubTab.GALLERY) "${tab.label} ($savedCount)" else tab.label
                    FilterChip(
                        selected = activeTab == tab,
                        onClick = { onSelectTab(tab) },
                        colors = chipColors,
                        leadingIcon = {
                            Icon(
                                imageVector = when (tab) {
                                    WallpaperHubTab.EXPLORE -> Icons.Rounded.Wallpaper
                                    WallpaperHubTab.GALLERY -> Icons.Rounded.PhotoLibrary
                                    WallpaperHubTab.SETTINGS -> Icons.Rounded.Settings
                                },
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = { Text(label) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExploreWallhavenGrid(
    wallpaperConfig: WallpaperConfig,
    wallpapers: List<WallpaperItem>,
    pageMeta: WallhavenPageMeta,
    isLoading: Boolean,
    statusMessage: String?,
    modifier: Modifier = Modifier,
    onApplyFilter: (WallhavenFilter) -> Unit,
    onSelectIndex: (Int) -> Unit
) {
    val currentFilter = wallpaperConfig.filter
    var draftFilter by remember(currentFilter) { mutableStateOf(currentFilter) }
    var minDimensionText by remember(currentFilter) { mutableStateOf(currentFilter.minDimension.toString()) }

    fun submitFilter(pageOverride: Int = 1, sortingOverride: String? = null) {
        val nextSorting = sortingOverride ?: draftFilter.sorting
        val nextSeed = if (nextSorting == "random" && pageOverride > 1) pageMeta.seed else ""
        val next = draftFilter.copy(
            minDimension = minDimensionText.toIntOrNull() ?: draftFilter.minDimension,
            sorting = nextSorting,
            page = pageOverride,
            seed = nextSeed
        ).normalized()
        draftFilter = next
        onApplyFilter(next)
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 148.dp),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = SettingsTokens.PageHorizontalPadding,
            end = SettingsTokens.PageHorizontalPadding,
            bottom = 28.dp
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            SettingsCard(horizontalPadding = 0.dp) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = draftFilter.query,
                            onValueChange = { draftFilter = draftFilter.copy(query = it) },
                            placeholder = { Text("Buscar en Wallhaven (ej. nature, cyberpunk)...") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { submitFilter(pageOverride = 1) }),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.weight(1f)
                        )
                        Button(onClick = { submitFilter(pageOverride = 1) }) {
                            Icon(Icons.Rounded.Search, contentDescription = "Buscar")
                        }
                        FilledTonalButton(
                            onClick = { submitFilter(pageOverride = 1, sortingOverride = "random") },
                            contentPadding = PaddingValues(horizontal = 10.dp)
                        ) {
                            Icon(Icons.Rounded.Casino, contentDescription = "Aleatorio", modifier = Modifier.size(18.dp))
                        }
                    }

                    Text("Categorías a incluir", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    val exploreChipColors = carpinchoFilterChipColors()
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        WallhavenCategory.entries.forEach { cat ->
                            val selected = cat in draftFilter.categories
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    val nextCats = if (selected && draftFilter.categories.size > 1) {
                                        draftFilter.categories - cat
                                    } else {
                                        draftFilter.categories + cat
                                    }
                                    draftFilter = draftFilter.copy(categories = nextCats)
                                    submitFilter(pageOverride = 1)
                                },
                                colors = exploreChipColors,
                                label = { Text(cat.label) }
                            )
                        }
                    }

                    Text("Orden de resultados", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        VALID_WALLHAVEN_SORTINGS.forEach { (key, label) ->
                            FilterChip(
                                selected = draftFilter.sorting == key,
                                onClick = { submitFilter(pageOverride = 1, sortingOverride = key) },
                                colors = exploreChipColors,
                                label = { Text(label) }
                            )
                        }
                    }

                    Text("Lado mínimo (compatible con vertical y horizontal)", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        MIN_RESOLUTION_PRESETS.forEach { (label, dim) ->
                            FilterChip(
                                selected = draftFilter.minDimension == dim,
                                onClick = {
                                    minDimensionText = dim.toString()
                                    draftFilter = draftFilter.copy(minDimension = dim)
                                    submitFilter(pageOverride = 1)
                                },
                                colors = exploreChipColors,
                                label = { Text(label) }
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = minDimensionText,
                            onValueChange = { minDimensionText = it.filter(Char::isDigit) },
                            label = { Text("Lado mínimo (px)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(onClick = { submitFilter(pageOverride = 1) }) {
                            Text("Aplicar")
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            val origin = if (pageMeta.fromCache) "Caché local" else "Wallhaven en vivo"
                            val countText = if (wallpapers.isNotEmpty()) {
                                "Mostrando ${wallpapers.size} fondos de ${pageMeta.total} resultados ($origin)"
                            } else {
                                "Sin resultados visibles ($origin)"
                            }
                            Text(
                                text = countText,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = currentFilter.describeSummary(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (statusMessage != null) {
                        Text(
                            text = statusMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }

        if (isLoading) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(200.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            }
        } else if (wallpapers.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                CarpinchoEmptyStateCard(
                    kind = EmptyStateKind.MISSING_WALLPAPER,
                    title = "Sin fondos para mostrar",
                    description = "Probá ajustar los filtros o tocar Aleatorio para explorar nuevas imágenes."
                )
            }
        } else {
            itemsIndexed(wallpapers, key = { _, item -> item.id }) { idx, item ->
                val isActive = !wallpaperConfig.useSystemWallpaper &&
                    (wallpaperConfig.currentWallpaperUrl == item.url || wallpaperConfig.sourceWallpaperUrl == item.url)
                WallpaperGridTile(
                    imageModel = item.thumbUrl,
                    bottomLabel = item.resolutionLabel,
                    badge = if (isActive) "Activo" else null,
                    onClick = { onSelectIndex(idx) }
                )
            }
        }

        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    enabled = pageMeta.currentPage > 1 && !isLoading,
                    onClick = { submitFilter(pageOverride = pageMeta.currentPage - 1) }
                ) {
                    Icon(Icons.AutoMirrored.Rounded.NavigateBefore, contentDescription = "Página anterior")
                }
                Text(
                    "Página ${pageMeta.currentPage} de ${pageMeta.lastPage}",
                    style = MaterialTheme.typography.labelLarge
                )
                IconButton(
                    enabled = pageMeta.currentPage < pageMeta.lastPage && !isLoading,
                    onClick = { submitFilter(pageOverride = pageMeta.currentPage + 1) }
                ) {
                    Icon(Icons.AutoMirrored.Rounded.NavigateNext, contentDescription = "Página siguiente")
                }
            }
        }
    }
}

@Composable
private fun LocalGalleryGrid(
    wallpaperConfig: WallpaperConfig,
    savedWallpapers: List<SavedWallpaperItem>,
    modifier: Modifier = Modifier,
    onImportLocal: () -> Unit,
    onSelectIndex: (Int) -> Unit
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 148.dp),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = SettingsTokens.PageHorizontalPadding,
            end = SettingsTokens.PageHorizontalPadding,
            bottom = 28.dp
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            SettingsCard(horizontalPadding = 0.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Galería guardada en el dispositivo",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Mostrando ${savedWallpapers.size} imágenes locales (descargadas o importadas)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    FilledTonalButton(onClick = onImportLocal) {
                        Icon(Icons.Rounded.FolderOpen, null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Importar", maxLines = 1, softWrap = false)
                    }
                }
            }
        }

        if (savedWallpapers.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                CarpinchoEmptyStateCard(
                    kind = EmptyStateKind.MISSING_WALLPAPER,
                    title = "Tu galería de fondos está vacía",
                    description = "Guardá cualquier fondo desde Explorar o importá una foto de tu teléfono para verla acá.",
                    action = {
                        FilledTonalButton(onClick = onImportLocal) {
                            Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Importar imagen")
                        }
                    }
                )
            }
        } else {
            itemsIndexed(savedWallpapers, key = { _, item -> item.uriString }) { idx, item ->
                val isActive = !wallpaperConfig.useSystemWallpaper && wallpaperConfig.currentWallpaperUrl == item.uriString
                val isDefault = wallpaperConfig.defaultWallpaperUri == item.uriString
                val isFav = item.uriString in wallpaperConfig.favoriteWallpaperUris
                val badge = when {
                    isActive -> "Activo"
                    isFav -> "Favorito"
                    isDefault -> "Por defecto"
                    else -> null
                }
                WallpaperGridTile(
                    imageModel = item.uriString,
                    bottomLabel = item.resolutionLabel,
                    badge = badge,
                    onClick = { onSelectIndex(idx) }
                )
            }
        }
    }
}

@Composable
private fun WallpaperPreferencesColumn(
    wallpaperConfig: WallpaperConfig,
    storageStats: WallpaperStorage.WallpaperStorageStats,
    modifier: Modifier = Modifier,
    onUpdateWallpaper: (WallpaperConfig) -> Unit,
    onClearWallpaperCache: () -> Unit
) {
    var apiKeyDraft by remember(wallpaperConfig.filter.apiKey) { mutableStateOf(wallpaperConfig.filter.apiKey) }
    var showApiKey by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 28.dp)
    ) {

        item { SettingsSectionHeader("Rotación automática") }
        item {
            SettingsCard {
                SettingsChipGroupRow(title = "Fuente de rotación") {
                    val chipColors = carpinchoFilterChipColors()
                    WallpaperRotationSource.entries.forEach { source ->
                        FilterChip(
                            selected = wallpaperConfig.rotationSource == source,
                            onClick = { onUpdateWallpaper(wallpaperConfig.copy(rotationSource = source)) },
                            colors = chipColors,
                            label = { Text(source.label) }
                        )
                    }
                }
                SettingsInsetDivider()
                SettingsChipGroupRow(title = "Frecuencia de rotación") {
                    val chipColors = carpinchoFilterChipColors()
                    VALID_ROTATE_INTERVALS.forEach { (minutes, label) ->
                        FilterChip(
                            selected = wallpaperConfig.autoRotateMinutes == minutes,
                            onClick = { onUpdateWallpaper(wallpaperConfig.copy(autoRotateMinutes = minutes)) },
                            colors = chipColors,
                            label = { Text(label) }
                        )
                    }
                }
                SettingsInsetDivider()
                SettingsSwitchRow(
                    title = "Solo en red no medida para rotación online",
                    subtitle = "En Wi-Fi/Ethernet sin costo usa Wallhaven; en redes medidas rotan los guardados",
                    checked = wallpaperConfig.autoRotateUnmeteredOnly,
                    onCheckedChange = { onUpdateWallpaper(wallpaperConfig.copy(autoRotateUnmeteredOnly = it)) }
                )
            }
        }

        item { SettingsSectionHeader("Parallax y fondo del sistema") }
        item {
            SettingsCard {
                SettingsSwitchRow(
                    title = "Efecto parallax habilitado",
                    checked = wallpaperConfig.enableParallax,
                    onCheckedChange = { onUpdateWallpaper(wallpaperConfig.copy(enableParallax = it)) }
                )
                SettingsInsetDivider()
                SettingsChipGroupRow(
                    title = "Modo de parallax"
                ) {
                    val chipColors = carpinchoFilterChipColors()
                    WallpaperParallaxMode.entries.forEach { mode ->
                        val chipEnabled = wallpaperConfig.enableParallax &&
                            (mode == WallpaperParallaxMode.SWIPE || !wallpaperConfig.useSystemWallpaper)
                        FilterChip(
                            selected = wallpaperConfig.parallaxMode == mode,
                            enabled = chipEnabled,
                            onClick = { onUpdateWallpaper(wallpaperConfig.withParallaxMode(mode)) },
                            colors = chipColors,
                            label = { Text(mode.label) }
                        )
                    }
                }
                SettingsInsetDivider()
                SettingsSwitchRow(
                    title = "Scroll horizontal con 1 sola página",
                    subtitle = "Desliza el fondo cuando solo tenés una pantalla (modo Deslizamiento)",
                    checked = wallpaperConfig.enableSinglePageScrollParallax,
                    enabled = wallpaperConfig.enableParallax && !wallpaperConfig.enableTiltParallax,
                    onCheckedChange = {
                        onUpdateWallpaper(wallpaperConfig.copy(enableSinglePageScrollParallax = it))
                    }
                )
                SettingsInsetDivider()
                SettingsSwitchRow(
                    title = "Usar fondo actual del sistema Android",
                    subtitle = "Sin fondo propio, Cristal y Vidrio usan un material translúcido adaptativo (sin blur en vivo)",
                    checked = wallpaperConfig.useSystemWallpaper,
                    onCheckedChange = { onUpdateWallpaper(wallpaperConfig.copy(useSystemWallpaper = it)) }
                )
            }
        }

        item { SettingsSectionHeader("Wallhaven API") }
        item {
            SettingsCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = apiKeyDraft,
                        onValueChange = { apiKeyDraft = it },
                        label = { Text("API Key de Wallhaven (opcional)") },
                        singleLine = true,
                        visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showApiKey = !showApiKey }) {
                                Icon(
                                    imageVector = if (showApiKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = if (showApiKey) "Ocultar API key" else "Mostrar API key"
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    FilledTonalButton(
                        onClick = {
                            onUpdateWallpaper(
                                wallpaperConfig.copy(
                                    filter = wallpaperConfig.filter.copy(apiKey = apiKeyDraft.trim())
                                )
                            )
                        }
                    ) {
                        Text("Guardar API Key")
                    }
                }
            }
        }

        item { SettingsSectionHeader("Almacenamiento de fondos") }
        item {
            SettingsCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val savedMb = String.format(Locale.US, "%.1f MB", storageStats.savedBytes / (1024f * 1024f))
                    val cacheMb = String.format(Locale.US, "%.1f MB", storageStats.cacheBytes / (1024f * 1024f))
                    Text(
                        text = "Galería guardada: $savedMb (${storageStats.savedCount} archivos, tope 500 MB)",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "Caché temporal (Coil y Wallhaven): $cacheMb",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(onClick = onClearWallpaperCache) {
                        Icon(Icons.Rounded.DeleteOutline, null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Limpiar caché de fondos")
                    }
                }
            }
        }
    }
}

@Composable
private fun WallpaperPreviewPager(
    pagerState: androidx.compose.foundation.pager.PagerState,
    imageModelAt: (Int) -> Any,
    descriptionAt: (Int) -> String
) {
    HorizontalPager(
        state = pagerState,
        modifier = Modifier
            .fillMaxWidth()
            .height(210.dp)
            .clip(RoundedCornerShape(14.dp))
    ) { page ->
        AsyncImage(
            model = imageModelAt(page),
            contentDescription = descriptionAt(page),
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
private fun WallpaperGridTile(
    imageModel: Any,
    bottomLabel: String,
    badge: String?,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        tonalElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1.45f)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            AsyncImage(
                model = imageModel,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            if (badge != null) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.92f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                ) {
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp)
            ) {
                Text(
                    text = bottomLabel,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
    }
}
