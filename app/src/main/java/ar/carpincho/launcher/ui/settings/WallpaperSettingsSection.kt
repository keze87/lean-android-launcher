/**
 * Qué hace: Implementa la subpantalla de Fondos de pantalla (Explorar Wallhaven, Galería local y Ajustes de rotación/parallax/almacenamiento).
 * Cómo se usa: Renderizada dentro de SettingsActivity cuando el destino activo es SettingsDestination.WALLPAPERS.
 */
package ar.carpincho.launcher.ui.settings

import androidx.compose.ui.res.stringResource
import ar.carpincho.launcher.R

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
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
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
import ar.carpincho.launcher.state.PendingWallpaperSave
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
                    Text(stringResource(R.string.wallpaper_preview_wallhaven_title, pagerState.currentPage + 1, wallpapers.size, currentItem.resolutionLabel))
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        WallpaperPreviewPager(
                            pagerState = pagerState,
                            imageModelAt = { wallpapers[it].thumbUrl },
                            descriptionAt = { wallpapers[it].resolutionLabel }
                        )
                        Text(
                            text = stringResource(R.string.wallpaper_preview_wallhaven_meta, currentItem.category, String.format(Locale.US, "%.2f", currentItem.ratio), mb),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = stringResource(R.string.wallpaper_preview_swipe_hint),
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
                        Text(stringResource(R.string.wallpaper_action_save_and_set))
                    }
                },
                dismissButton = {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(
                            onClick = {
                                onApplyWallpaperUrl(currentItem.url)
                                selectedWallhavenIndex = null
                            }
                        ) { Text(stringResource(R.string.wallpaper_action_apply_now)) }
                        TextButton(onClick = { selectedWallhavenIndex = null }) { Text(stringResource(R.string.action_close)) }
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
                    Text(stringResource(R.string.wallpaper_preview_gallery_title, pagerState.currentPage + 1, savedWallpapers.size, currentItem.resolutionLabel))
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        WallpaperPreviewPager(
                            pagerState = pagerState,
                            imageModelAt = { savedWallpapers[it].uriString },
                            descriptionAt = { savedWallpapers[it].file.name }
                        )
                        Text(
                            text = stringResource(R.string.wallpaper_preview_gallery_meta, currentItem.file.name, mb),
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
                        Text(stringResource(R.string.wallpaper_action_set))
                    }
                },
                dismissButton = {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(
                            onClick = {
                                onApplySavedWallpaper(currentItem, false)
                                selectedSavedIndex = null
                            }
                        ) { Text(stringResource(R.string.wallpaper_action_apply)) }
                        TextButton(
                            onClick = {
                                onDeleteSavedWallpaper(currentItem)
                                selectedSavedIndex = null
                            }
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(2.dp))
                            Text(stringResource(R.string.action_delete))
                        }
                        TextButton(onClick = { selectedSavedIndex = null }) { Text(stringResource(R.string.action_close)) }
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
            title = { Text(stringResource(R.string.wallpaper_gallery_limit_title)) },
            text = {
                Text(
                    "Tus fondos guardados ya ocupan $savedMb MB. " +
                        "Los fondos de Wallhaven sin uso reciente se podan automáticamente, " +
                        "pero las imágenes importadas se conservan hasta que las borres."
                )
            },
            confirmButton = {
                Button(onClick = onConfirmPendingWallpaperSave) {
                    Text(stringResource(R.string.wallpaper_gallery_limit_save_anyway))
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
                        Text(stringResource(R.string.wallpaper_gallery_limit_open_gallery))
                    }
                    TextButton(onClick = onDismissPendingWallpaperSave) {
                        Text(stringResource(R.string.action_cancel))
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
                            contentDescription = stringResource(R.string.wallpaper_active_desc),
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
                        text = stringResource(R.string.wallpaper_active_heading),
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
                            text = stringResource(R.string.wallpaper_fallback_label, wallpaperConfig.defaultWallpaperUri.substringAfterLast('/')),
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
                        Text(stringResource(R.string.wallpaper_action_rotate), maxLines = 1, softWrap = false)
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(SettingsTokens.RowRadius),
                color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.72f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    WallpaperHubTab.entries.forEach { tab ->
                        val isSelected = activeTab == tab
                        val tabLabel = stringResource(tab.labelResId())
                        val label = if (tab == WallpaperHubTab.GALLERY) "$tabLabel ($savedCount)" else tabLabel
                        Surface(
                            onClick = { onSelectTab(tab) },
                            shape = RoundedCornerShape(12.dp),
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                androidx.compose.ui.graphics.Color.Transparent
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = when (tab) {
                                        WallpaperHubTab.EXPLORE -> Icons.Rounded.Wallpaper
                                        WallpaperHubTab.GALLERY -> Icons.Rounded.PhotoLibrary
                                        WallpaperHubTab.SETTINGS -> Icons.Rounded.Tune
                                    },
                                    contentDescription = null,
                                    tint = if (isSelected) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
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
                            placeholder = { Text(stringResource(R.string.wallpaper_search_placeholder)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { submitFilter(pageOverride = 1) }),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.weight(1f)
                        )
                        Button(onClick = { submitFilter(pageOverride = 1) }) {
                            Icon(Icons.Rounded.Search, contentDescription = stringResource(R.string.wallpaper_search_desc))
                        }
                        FilledTonalButton(
                            onClick = { submitFilter(pageOverride = 1, sortingOverride = "random") },
                            contentPadding = PaddingValues(horizontal = 10.dp)
                        ) {
                            Icon(Icons.Rounded.Casino, contentDescription = stringResource(R.string.wallpaper_random_desc), modifier = Modifier.size(18.dp))
                        }
                    }

                    Text(stringResource(R.string.wallpaper_categories_label), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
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

                    Text(stringResource(R.string.wallpaper_sort_label), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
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

                    Text(stringResource(R.string.wallpaper_min_side_label), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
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
                            label = { Text(stringResource(R.string.wallpaper_min_side_px_label)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(onClick = { submitFilter(pageOverride = 1) }) {
                            Text(stringResource(R.string.wallpaper_action_apply))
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
                    title = stringResource(R.string.wallpaper_empty_explore),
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
                    Icon(Icons.AutoMirrored.Rounded.NavigateBefore, contentDescription = stringResource(R.string.wallpaper_prev_page_desc))
                }
                Text(
                    "Página ${pageMeta.currentPage} de ${pageMeta.lastPage}",
                    style = MaterialTheme.typography.labelLarge
                )
                IconButton(
                    enabled = pageMeta.currentPage < pageMeta.lastPage && !isLoading,
                    onClick = { submitFilter(pageOverride = pageMeta.currentPage + 1) }
                ) {
                    Icon(Icons.AutoMirrored.Rounded.NavigateNext, contentDescription = stringResource(R.string.wallpaper_next_page_desc))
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
                            text = stringResource(R.string.wallpaper_gallery_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = stringResource(R.string.wallpaper_gallery_count, savedWallpapers.size),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    FilledTonalButton(onClick = onImportLocal) {
                        Icon(Icons.Rounded.FolderOpen, null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.wallpaper_action_import), maxLines = 1, softWrap = false)
                    }
                }
            }
        }

        if (savedWallpapers.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                CarpinchoEmptyStateCard(
                    kind = EmptyStateKind.MISSING_WALLPAPER,
                    title = stringResource(R.string.wallpaper_gallery_empty_title),
                    description = "Guardá cualquier fondo desde Explorar o importá una foto de tu teléfono para verla acá.",
                    action = {
                        FilledTonalButton(onClick = onImportLocal) {
                            Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.wallpaper_action_import_image))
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
    val apiKeyState = rememberTextFieldState(initialText = wallpaperConfig.filter.apiKey)
    LaunchedEffect(wallpaperConfig.filter.apiKey) {
        if (apiKeyState.text.toString() != wallpaperConfig.filter.apiKey) {
            apiKeyState.setTextAndPlaceCursorAtEnd(wallpaperConfig.filter.apiKey)
        }
    }
    var showApiKey by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    ScrollToSettingsTargetEffect(listState) { targetId ->
        when (targetId) {
            SettingsTargetIds.WALLPAPER_ROTATION_SOURCE,
            SettingsTargetIds.WALLPAPER_ROTATION_FREQUENCY,
            SettingsTargetIds.WALLPAPER_ROTATION_UNMETERED -> 1
            SettingsTargetIds.WALLPAPER_PARALLAX_ENABLED,
            SettingsTargetIds.WALLPAPER_PARALLAX_MODE,
            SettingsTargetIds.WALLPAPER_PARALLAX_SINGLE_PAGE,
            SettingsTargetIds.WALLPAPER_USE_SYSTEM -> 3
            SettingsTargetIds.WALLPAPER_API_KEY -> 5
            SettingsTargetIds.WALLPAPER_STORAGE -> 7
            else -> null
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 8.dp, bottom = 28.dp)
    ) {

        item { SettingsSectionHeader(stringResource(R.string.wallpaper_rotation_section)) }
        item {
            SettingsCard {
                SettingsTargetAnchor(SettingsTargetIds.WALLPAPER_ROTATION_SOURCE) {
                    SettingsChipGroupRow(title = stringResource(R.string.wallpaper_rotation_source)) {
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
                }
                SettingsInsetDivider()
                SettingsTargetAnchor(SettingsTargetIds.WALLPAPER_ROTATION_FREQUENCY) {
                    SettingsChipGroupRow(title = stringResource(R.string.wallpaper_rotation_frequency)) {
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
                }
                SettingsInsetDivider()
                SettingsTargetAnchor(SettingsTargetIds.WALLPAPER_ROTATION_UNMETERED) {
                    SettingsSwitchRow(
                        title = stringResource(R.string.wallpaper_rotation_unmetered_only),
                        subtitle = stringResource(R.string.wallpaper_rotation_unmetered_sub),
                        checked = wallpaperConfig.autoRotateUnmeteredOnly,
                        onCheckedChange = { onUpdateWallpaper(wallpaperConfig.copy(autoRotateUnmeteredOnly = it)) }
                    )
                }
            }
        }

        item { SettingsSectionHeader(stringResource(R.string.wallpaper_parallax_section)) }
        item {
            SettingsCard {
                SettingsTargetAnchor(SettingsTargetIds.WALLPAPER_PARALLAX_ENABLED) {
                    SettingsSwitchRow(
                        title = stringResource(R.string.wallpaper_parallax_enabled),
                        checked = wallpaperConfig.enableParallax,
                        onCheckedChange = { onUpdateWallpaper(wallpaperConfig.copy(enableParallax = it)) }
                    )
                }
                SettingsInsetDivider()
                SettingsTargetAnchor(SettingsTargetIds.WALLPAPER_PARALLAX_MODE) {
                    SettingsChipGroupRow(
                        title = stringResource(R.string.wallpaper_parallax_mode)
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
                }
                SettingsInsetDivider()
                SettingsTargetAnchor(SettingsTargetIds.WALLPAPER_PARALLAX_SINGLE_PAGE) {
                    SettingsSwitchRow(
                        title = stringResource(R.string.wallpaper_parallax_single_page),
                        subtitle = stringResource(R.string.wallpaper_parallax_single_page_sub),
                        checked = wallpaperConfig.enableSinglePageScrollParallax,
                        enabled = wallpaperConfig.enableParallax && !wallpaperConfig.enableTiltParallax,
                        onCheckedChange = {
                            onUpdateWallpaper(wallpaperConfig.copy(enableSinglePageScrollParallax = it))
                        }
                    )
                }
                SettingsInsetDivider()
                SettingsTargetAnchor(SettingsTargetIds.WALLPAPER_USE_SYSTEM) {
                    SettingsSwitchRow(
                        title = stringResource(R.string.wallpaper_use_system),
                        subtitle = stringResource(R.string.wallpaper_use_system_sub),
                        checked = wallpaperConfig.useSystemWallpaper,
                        onCheckedChange = { onUpdateWallpaper(wallpaperConfig.copy(useSystemWallpaper = it)) }
                    )
                }
            }
        }

        item { SettingsSectionHeader(stringResource(R.string.wallpaper_api_section)) }
        item {
            SettingsCard {
                SettingsTargetAnchor(SettingsTargetIds.WALLPAPER_API_KEY) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedSecureTextField(
                            state = apiKeyState,
                            label = { Text(stringResource(R.string.wallpaper_api_key_label)) },
                            textObfuscationMode = if (showApiKey) {
                                TextObfuscationMode.Visible
                            } else {
                                TextObfuscationMode.RevealLastTyped
                            },
                            trailingIcon = {
                                IconButton(onClick = { showApiKey = !showApiKey }) {
                                    Icon(
                                        imageVector = if (showApiKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = stringResource(
                                            if (showApiKey) R.string.wallpaper_api_key_hide else R.string.wallpaper_api_key_show
                                        )
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                        FilledTonalButton(
                            onClick = {
                                onUpdateWallpaper(
                                    wallpaperConfig.copy(
                                        filter = wallpaperConfig.filter.copy(apiKey = apiKeyState.text.toString().trim())
                                    )
                                )
                            }
                        ) {
                            Text(stringResource(R.string.wallpaper_api_key_save))
                        }
                    }
                }
            }
        }

        item { SettingsSectionHeader(stringResource(R.string.wallpaper_storage_section)) }
        item {
            SettingsCard {
                SettingsTargetAnchor(SettingsTargetIds.WALLPAPER_STORAGE) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val savedMb = String.format(Locale.US, "%.1f MB", storageStats.savedBytes / (1024f * 1024f))
                        val cacheMb = String.format(Locale.US, "%.1f MB", storageStats.cacheBytes / (1024f * 1024f))
                        Text(
                            text = stringResource(R.string.wallpaper_storage_saved, savedMb, storageStats.savedCount),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = stringResource(R.string.wallpaper_storage_cache, cacheMb),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedButton(onClick = onClearWallpaperCache) {
                            Icon(Icons.Rounded.DeleteOutline, null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.wallpaper_storage_clear_cache))
                        }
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
