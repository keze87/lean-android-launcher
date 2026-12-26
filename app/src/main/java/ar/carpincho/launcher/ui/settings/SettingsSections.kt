/**
 * Qué hace: Implementa el menú principal de Ajustes y todas las subpantallas de configuración (cuadrícula, páginas y dock, apariencia, clima y apps ocultas).
 * Cómo se usa: Invocado desde SettingsActivity según el destino activo de SettingsBackStack.
 */
package ar.carpincho.launcher.ui.settings

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

import androidx.compose.material3.RadioButton
import androidx.compose.ui.res.stringResource
import ar.carpincho.launcher.R

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import ar.carpincho.launcher.ui.components.Icons
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import ar.carpincho.launcher.domain.model.AccentPalette
import ar.carpincho.launcher.domain.model.AppSortMode
import ar.carpincho.launcher.domain.model.AppearanceConfig
import ar.carpincho.launcher.domain.model.DockConfig
import ar.carpincho.launcher.domain.model.GesturesConfig
import ar.carpincho.launcher.domain.model.GridConfig
import ar.carpincho.launcher.domain.model.HomeGestureAction
import ar.carpincho.launcher.domain.model.IconShape
import ar.carpincho.launcher.domain.model.InstalledApp
import ar.carpincho.launcher.domain.model.LauncherPersistedState
import ar.carpincho.launcher.domain.model.LayoutProfile
import ar.carpincho.launcher.domain.model.PageDeletionPolicy
import ar.carpincho.launcher.domain.model.PageIndicatorStyle
import ar.carpincho.launcher.domain.model.SurfaceStyle
import ar.carpincho.launcher.domain.model.ThemeMode
import ar.carpincho.launcher.domain.model.WeatherState
import ar.carpincho.launcher.domain.model.WeatherStatus
import ar.carpincho.launcher.domain.model.WeatherWidgetConfig
import ar.carpincho.launcher.ui.components.CarpinchoBrandSymbol
import ar.carpincho.launcher.ui.components.CarpinchoEmptyStateCard
import ar.carpincho.launcher.ui.components.EmptyStateKind
import ar.carpincho.launcher.ui.components.GlassSurfaceContainer
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import android.Manifest
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import ar.carpincho.launcher.data.weather.DeviceLocationProvider
import androidx.compose.ui.semantics.Role
import ar.carpincho.launcher.ui.components.GlassBackdropState
import ar.carpincho.launcher.ui.components.LocalGlassBackdropState
import ar.carpincho.launcher.ui.components.LocalReducedGlassEffects
import ar.carpincho.launcher.ui.theme.CarpinchoBrandPalette
import kotlinx.coroutines.delay

internal const val SETTINGS_HOME_BOTTOM_PADDING_DP = 96

internal fun resolveSettingsSearchPillMaxWidthDp(isTwoPaneSidebar: Boolean): Int =
    if (isTwoPaneSidebar) 280 else 320

internal fun formatSettingsSearchResultSubtitle(
    summary: String?,
    destinationTitle: String
): String {
    val cleanSummary = summary?.trim().orEmpty()
    val cleanDest = destinationTitle.trim()
    return when {
        cleanSummary.isEmpty() || cleanSummary.equals(cleanDest, ignoreCase = true) -> cleanDest
        cleanDest.isEmpty() -> cleanSummary
        else -> "$cleanSummary • $cleanDest"
    }
}

@Composable
private fun SettingsFloatingSearchPill(
    searchFieldState: androidx.compose.foundation.text.input.TextFieldState,
    isTwoPaneSidebar: Boolean,
    canvasColor: Color,
    pillColor: Color,
    modifier: Modifier = Modifier
) {
    val focusManager = LocalFocusManager.current
    val maxWidthDp = resolveSettingsSearchPillMaxWidthDp(isTwoPaneSidebar).dp
    val hasQuery = searchFieldState.text.isNotEmpty()

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.0f to Color.Transparent,
                        0.42f to canvasColor.copy(alpha = 0.86f),
                        1.0f to canvasColor
                    )
                )
            )
            .padding(
                start = if (isTwoPaneSidebar) 20.dp else 28.dp,
                end = if (isTwoPaneSidebar) 20.dp else 28.dp,
                top = 24.dp,
                bottom = 16.dp
            ),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(percent = 50),
            color = pillColor.copy(alpha = 0.94f),
            tonalElevation = 3.dp,
            shadowElevation = 6.dp,
            border = BorderStroke(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
            ),
            modifier = Modifier
                .widthIn(max = maxWidthDp)
                .fillMaxWidth()
                .height(52.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 18.dp, end = 6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Box(
                    contentAlignment = Alignment.CenterStart,
                    modifier = Modifier.weight(1f)
                ) {
                    if (!hasQuery) {
                        Text(
                            text = stringResource(R.string.settings_search_hint),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                    BasicTextField(
                        state = searchFieldState,
                        lineLimits = TextFieldLineLimits.SingleLine,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        onKeyboardAction = { focusManager.clearFocus() },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (hasQuery) {
                    IconButton(onClick = { searchFieldState.clearText() }) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.search_clear_desc),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsHomeContent(
    state: LauncherPersistedState,
    activeProfile: LayoutProfile,
    hiddenAppsProtected: Boolean = false,
    selectedDestination: SettingsDestination? = null,
    showTrailingChevrons: Boolean = true,
    modifier: Modifier = Modifier,
    onNavigate: (SettingsDestination) -> Unit,
    onNavigateToTarget: (SettingsDestination, WallpaperHubTab?, String?) -> Unit = { dest, _, _ -> onNavigate(dest) },
    onOpenDefaultLauncherSettings: () -> Unit
) {
    val gridCfg = state.gridConfigFor(activeProfile)
    val context = LocalContext.current
    val resources = LocalResources.current
    val palette = rememberSettingsSurfacePalette()
    val isTwoPaneSidebar = !showTrailingChevrons
    var showLanguageDialog by remember { mutableStateOf(false) }
    val searchFieldState = rememberTextFieldState()
    val searchQuery = searchFieldState.text.toString()
    val currentLanguage = remember(context) { AppLanguageManager.currentOption(context) }
    val searchResults = remember(searchQuery, resources) {
        searchSettings(searchQuery, SettingsSearchCatalog.entries) { resId -> resources.getString(resId) }
    }

    if (showLanguageDialog) {
        val options = listOf(
            AppLanguageOption.SYSTEM to stringResource(R.string.settings_language_system),
            AppLanguageOption.ENGLISH to stringResource(R.string.settings_language_english),
            AppLanguageOption.SPANISH to stringResource(R.string.settings_language_spanish_ar)
        )
        AlertDialog(
            onDismissRequest = { showLanguageDialog = false },
            title = { Text(stringResource(R.string.settings_language_dialog_title)) },
            text = {
                Column {
                    options.forEach { (option, label) ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showLanguageDialog = false
                                    AppLanguageManager.applyOption(context, option)
                                }
                                .padding(vertical = 8.dp)
                        ) {
                            RadioButton(
                                selected = option == currentLanguage,
                                onClick = {
                                    showLanguageDialog = false
                                    AppLanguageManager.applyOption(context, option)
                                }
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(label)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLanguageDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 8.dp, bottom = SETTINGS_HOME_BOTTOM_PADDING_DP.dp)
        ) {
            if (searchQuery.isNotBlank()) {
                if (searchResults.isEmpty()) {
                    item {
                        CarpinchoEmptyStateCard(
                            kind = EmptyStateKind.NO_SEARCH_RESULTS,
                            title = stringResource(R.string.settings_search_empty),
                            description = "",
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 20.dp)
                        )
                    }
                } else {
                    item {
                        SettingsCard {
                            searchResults.forEachIndexed { idx, entry ->
                                if (idx > 0) SettingsInsetDivider(startIndent = 72.dp)
                                val title = stringResource(entry.titleResId)
                                val destinationTitle = stringResource(entry.destination.titleResId())
                                val rawSummary = entry.summaryResId?.let { stringResource(it) }
                                val summary = formatSettingsSearchResultSubtitle(rawSummary, destinationTitle)
                                SettingsCategoryRow(
                                    icon = when (entry.destination) {
                                        SettingsDestination.GRID -> Icons.Rounded.GridView
                                        SettingsDestination.PAGES_DOCK -> Icons.Rounded.Dock
                                        SettingsDestination.GESTURES -> Icons.Rounded.TouchApp
                                        SettingsDestination.APPEARANCE -> Icons.Rounded.Palette
                                        SettingsDestination.WALLPAPERS -> Icons.Rounded.Wallpaper
                                        SettingsDestination.WALLPAPER_SETTINGS -> Icons.Rounded.Tune
                                        SettingsDestination.WEATHER -> Icons.Rounded.WbSunny
                                        SettingsDestination.HIDDEN_APPS -> Icons.Rounded.VisibilityOff
                                        SettingsDestination.PRIVACY -> Icons.Rounded.Shield
                                        SettingsDestination.BACKUP -> Icons.Rounded.Sync
                                        SettingsDestination.ABOUT -> Icons.Rounded.Info
                                        SettingsDestination.HOME -> Icons.Rounded.Tune
                                    },
                                    title = title,
                                    summary = summary,
                                    selected = false,
                                    showTrailingChevron = showTrailingChevrons,
                                    onClick = {
                                        when {
                                            entry.opensLanguageDialog -> showLanguageDialog = true
                                            entry.opensDefaultLauncher -> onOpenDefaultLauncherSettings()
                                            else -> onNavigateToTarget(
                                                entry.destination,
                                                entry.wallpaperTab,
                                                entry.targetId
                                            )
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
                return@LazyColumn
            }
        item { SettingsSectionHeader(stringResource(R.string.settings_section_home)) }
        item {
            SettingsCard {
                SettingsCategoryRow(
                    icon = Icons.Rounded.GridView,
                    title = stringResource(R.string.settings_grid_title),
                    summary = SettingsSummaryFormatter.gridSummary(gridCfg, activeProfile),
                    selected = selectedDestination == SettingsDestination.GRID,
                    showTrailingChevron = showTrailingChevrons,
                    onClick = { onNavigate(SettingsDestination.GRID) }
                )
                SettingsInsetDivider(startIndent = 72.dp)
                SettingsCategoryRow(
                    icon = Icons.Rounded.Dock,
                    title = stringResource(R.string.settings_pages_dock_title),
                    summary = SettingsSummaryFormatter.pagesDockSummary(state, activeProfile),
                    selected = selectedDestination == SettingsDestination.PAGES_DOCK,
                    showTrailingChevron = showTrailingChevrons,
                    onClick = { onNavigate(SettingsDestination.PAGES_DOCK) }
                )
                SettingsInsetDivider(startIndent = 72.dp)
                SettingsCategoryRow(
                    icon = Icons.Rounded.TouchApp,
                    title = stringResource(R.string.settings_gestures_title),
                    summary = SettingsSummaryFormatter.gesturesSummary(state.gestures),
                    selected = selectedDestination == SettingsDestination.GESTURES,
                    showTrailingChevron = showTrailingChevrons,
                    onClick = { onNavigate(SettingsDestination.GESTURES) }
                )
            }
        }

        item { SettingsSectionHeader(stringResource(R.string.settings_section_personalization)) }
        item {
            SettingsCard {
                SettingsCategoryRow(
                    icon = Icons.Rounded.Palette,
                    title = stringResource(R.string.settings_appearance_title),
                    summary = SettingsSummaryFormatter.appearanceSummary(state.appearance),
                    selected = selectedDestination == SettingsDestination.APPEARANCE,
                    showTrailingChevron = showTrailingChevrons,
                    onClick = { onNavigate(SettingsDestination.APPEARANCE) }
                )
                SettingsInsetDivider(startIndent = 72.dp)
                SettingsCategoryRow(
                    icon = Icons.Rounded.Wallpaper,
                    title = stringResource(R.string.settings_wallpapers_title),
                    summary = SettingsSummaryFormatter.wallpaperSummary(state.wallpaperConfig),
                    selected = selectedDestination == SettingsDestination.WALLPAPERS,
                    showTrailingChevron = showTrailingChevrons,
                    onClick = { onNavigate(SettingsDestination.WALLPAPERS) }
                )
                SettingsInsetDivider(startIndent = 72.dp)
                SettingsCategoryRow(
                    icon = Icons.Rounded.Tune,
                    title = stringResource(R.string.settings_wallpaper_prefs_title),
                    summary = SettingsSummaryFormatter.wallpaperSettingsSummary(state.wallpaperConfig),
                    selected = selectedDestination == SettingsDestination.WALLPAPER_SETTINGS,
                    showTrailingChevron = showTrailingChevrons,
                    onClick = { onNavigate(SettingsDestination.WALLPAPER_SETTINGS) }
                )
                SettingsInsetDivider(startIndent = 72.dp)
                SettingsCategoryRow(
                    icon = Icons.Rounded.WbSunny,
                    title = stringResource(R.string.settings_weather_title),
                    summary = SettingsSummaryFormatter.weatherSummary(state.weatherConfig),
                    selected = selectedDestination == SettingsDestination.WEATHER,
                    showTrailingChevron = showTrailingChevrons,
                    onClick = { onNavigate(SettingsDestination.WEATHER) }
                )
            }
        }

        item { SettingsSectionHeader(stringResource(R.string.settings_section_apps)) }
        item {
            SettingsCard {
                SettingsCategoryRow(
                    icon = Icons.Rounded.VisibilityOff,
                    title = stringResource(R.string.settings_hidden_apps_title),
                    summary = SettingsSummaryFormatter.hiddenAppsSummary(
                        count = state.hiddenPackages.size,
                        isProtected = hiddenAppsProtected
                    ),
                    selected = selectedDestination == SettingsDestination.HIDDEN_APPS,
                    showTrailingChevron = showTrailingChevrons,
                    onClick = { onNavigate(SettingsDestination.HIDDEN_APPS) }
                )
                SettingsInsetDivider(startIndent = 72.dp)
                SettingsCategoryRow(
                    icon = Icons.Rounded.Shield,
                    title = stringResource(R.string.settings_privacy_title),
                    summary = SettingsSummaryFormatter.privacySummary(
                        recentCount = state.recentAppKeys.size,
                        statsCount = state.appLaunchCounts.size,
                        trackingEnabled = state.trackAppUsageStats
                    ),
                    selected = selectedDestination == SettingsDestination.PRIVACY,
                    showTrailingChevron = showTrailingChevrons,
                    onClick = { onNavigate(SettingsDestination.PRIVACY) }
                )
            }
        }

        item { SettingsSectionHeader(stringResource(R.string.settings_section_system_backup)) }
        item {
            SettingsCard {
                SettingsActionRow(
                    icon = Icons.Rounded.Tune,
                    title = stringResource(R.string.settings_language_title),
                    subtitle = when (currentLanguage) {
                        AppLanguageOption.SYSTEM -> stringResource(R.string.settings_language_system)
                        AppLanguageOption.ENGLISH -> stringResource(R.string.settings_language_english)
                        AppLanguageOption.SPANISH -> stringResource(R.string.settings_language_spanish_ar)
                    },
                    onClick = { showLanguageDialog = true }
                )
                SettingsInsetDivider(startIndent = 72.dp)
                SettingsActionRow(
                    icon = Icons.Rounded.Home,
                    title = stringResource(R.string.settings_default_launcher_title),
                    subtitle = stringResource(R.string.settings_default_launcher_subtitle),
                    onClick = onOpenDefaultLauncherSettings
                )
                SettingsInsetDivider(startIndent = 72.dp)
                SettingsCategoryRow(
                    icon = Icons.Rounded.Sync,
                    title = stringResource(R.string.settings_backup_title),
                    summary = stringResource(R.string.settings_backup_summary),
                    selected = selectedDestination == SettingsDestination.BACKUP,
                    showTrailingChevron = showTrailingChevrons,
                    onClick = { onNavigate(SettingsDestination.BACKUP) }
                )
            }
        }

        item { SettingsSectionHeader(stringResource(R.string.settings_section_info)) }
        item {
            SettingsCard {
                SettingsCategoryRow(
                    icon = Icons.Rounded.Info,
                    title = stringResource(R.string.settings_about_title),
                    summary = SettingsSummaryFormatter.aboutSummary(),
                    selected = selectedDestination == SettingsDestination.ABOUT,
                    showTrailingChevron = showTrailingChevrons,
                    onClick = { onNavigate(SettingsDestination.ABOUT) }
                )
            }
        }
        }

        SettingsFloatingSearchPill(
            searchFieldState = searchFieldState,
            isTwoPaneSidebar = isTwoPaneSidebar,
            canvasColor = palette.canvas,
            pillColor = palette.card,
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }
}

@Composable
fun GridSettingsContent(
    activeProfile: LayoutProfile,
    gridConfig: GridConfig,
    modifier: Modifier = Modifier,
    onUpdateGrid: (GridConfig) -> Unit
) {
    val listState = rememberLazyListState()
    ScrollToSettingsTargetEffect(listState) { targetId ->
        when (targetId) {
            SettingsTargetIds.GRID_COLUMNS,
            SettingsTargetIds.GRID_ROWS -> 1
            SettingsTargetIds.FOLDER_COLUMNS,
            SettingsTargetIds.FOLDER_ROWS,
            SettingsTargetIds.FOLDER_AUTO_DELETE -> 3
            SettingsTargetIds.ICON_SIZE,
            SettingsTargetIds.SPACING_HORIZONTAL,
            SettingsTargetIds.SPACING_VERTICAL,
            SettingsTargetIds.ICON_LABEL_GAP,
            SettingsTargetIds.MARGIN_HORIZONTAL,
            SettingsTargetIds.MARGIN_VERTICAL -> 5
            SettingsTargetIds.SHOW_LABELS -> 7
            else -> null
        }
    }
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 28.dp)
    ) {
        item { SettingsSectionHeader(resolveGridSectionTitle()) }
        item {
            SettingsCard {
                SettingsTargetAnchor(SettingsTargetIds.GRID_COLUMNS) {
                    SettingsSliderRow(
                        label = stringResource(R.string.settings_grid_columns),
                        value = gridConfig.columns,
                        range = 3..10,
                        onValueChangeFinished = { onUpdateGrid(gridConfig.copy(columns = it)) }
                    )
                }
                SettingsInsetDivider()
                SettingsTargetAnchor(SettingsTargetIds.GRID_ROWS) {
                    SettingsSliderRow(
                        label = stringResource(R.string.settings_grid_rows),
                        value = gridConfig.rows,
                        range = 3..10,
                        onValueChangeFinished = { onUpdateGrid(gridConfig.copy(rows = it)) }
                    )
                }
            }
        }

        item { SettingsSectionHeader(stringResource(R.string.settings_folders_section)) }
        item {
            SettingsCard {
                SettingsTargetAnchor(SettingsTargetIds.FOLDER_COLUMNS) {
                    SettingsSliderRow(
                        label = stringResource(R.string.settings_folders_columns),
                        value = gridConfig.folderColumns,
                        range = 2..6,
                        onValueChange = { onUpdateGrid(gridConfig.copy(folderColumns = it)) }
                    )
                }
                SettingsInsetDivider()
                SettingsTargetAnchor(SettingsTargetIds.FOLDER_ROWS) {
                    SettingsSliderRow(
                        label = stringResource(R.string.settings_folders_rows),
                        value = gridConfig.folderRows,
                        range = 2..6,
                        onValueChange = { onUpdateGrid(gridConfig.copy(folderRows = it)) }
                    )
                }
                SettingsInsetDivider()
                SettingsTargetAnchor(SettingsTargetIds.FOLDER_AUTO_DELETE) {
                    SettingsSwitchRow(
                        title = stringResource(R.string.settings_folders_auto_delete),
                        checked = gridConfig.autoDeleteEmptyFolders,
                        onCheckedChange = { onUpdateGrid(gridConfig.copy(autoDeleteEmptyFolders = it)) }
                    )
                }
            }
        }

        item { SettingsSectionHeader(stringResource(R.string.settings_icons_spacing_section)) }
        item {
            SettingsCard {
                SettingsTargetAnchor(SettingsTargetIds.ICON_SIZE) {
                    SettingsSliderRow(
                        label = stringResource(R.string.settings_icon_size),
                        value = gridConfig.iconSizeDp,
                        range = 36..120,
                        unitSuffix = "dp",
                        onValueChange = { onUpdateGrid(gridConfig.copy(iconSizeDp = it)) }
                    )
                }
                SettingsInsetDivider()
                SettingsTargetAnchor(SettingsTargetIds.SPACING_HORIZONTAL) {
                    SettingsSliderRow(
                        label = stringResource(R.string.settings_spacing_horizontal),
                        value = gridConfig.horizontalSpacingDp,
                        range = 2..32,
                        unitSuffix = "dp",
                        onValueChange = { onUpdateGrid(gridConfig.copy(horizontalSpacingDp = it)) }
                    )
                }
                SettingsInsetDivider()
                SettingsTargetAnchor(SettingsTargetIds.SPACING_VERTICAL) {
                    SettingsSliderRow(
                        label = stringResource(R.string.settings_spacing_vertical),
                        value = gridConfig.verticalSpacingDp,
                        range = 2..32,
                        unitSuffix = "dp",
                        onValueChange = { onUpdateGrid(gridConfig.copy(verticalSpacingDp = it)) }
                    )
                }
                SettingsInsetDivider()
                SettingsTargetAnchor(SettingsTargetIds.ICON_LABEL_GAP) {
                    SettingsSliderRow(
                        label = stringResource(R.string.settings_icon_label_gap),
                        value = gridConfig.iconLabelGapDp,
                        range = 0..16,
                        unitSuffix = "dp",
                        onValueChange = { onUpdateGrid(gridConfig.copy(iconLabelGapDp = it)) }
                    )
                }
                SettingsInsetDivider()
                SettingsTargetAnchor(SettingsTargetIds.MARGIN_HORIZONTAL) {
                    SettingsSliderRow(
                        label = stringResource(R.string.settings_margin_horizontal),
                        value = gridConfig.marginHorizontalDp,
                        range = 4..48,
                        unitSuffix = "dp",
                        onValueChange = { onUpdateGrid(gridConfig.copy(marginHorizontalDp = it)) }
                    )
                }
                SettingsInsetDivider()
                SettingsTargetAnchor(SettingsTargetIds.MARGIN_VERTICAL) {
                    SettingsSliderRow(
                        label = stringResource(R.string.settings_margin_vertical),
                        value = gridConfig.marginVerticalDp,
                        range = 4..48,
                        unitSuffix = "dp",
                        onValueChange = { onUpdateGrid(gridConfig.copy(marginVerticalDp = it)) }
                    )
                }
            }
        }

        item { SettingsSectionHeader(stringResource(R.string.settings_labels_section)) }
        item {
            SettingsCard {
                SettingsTargetAnchor(SettingsTargetIds.SHOW_LABELS) {
                    SettingsSwitchRow(
                        title = stringResource(R.string.settings_labels_show),
                        checked = gridConfig.showLabels,
                        onCheckedChange = { onUpdateGrid(gridConfig.copy(showLabels = it)) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PagesAndDockSettingsContent(
    state: LauncherPersistedState,
    activeProfile: LayoutProfile = LayoutProfile.COMPACT_PORTRAIT,
    modifier: Modifier = Modifier,
    onUpdateDock: (DockConfig) -> Unit,
    onAddPage: () -> Unit,
    onReorderPages: (Int, Int) -> Unit,
    onDeletePage: (String, PageDeletionPolicy) -> Unit,
    onUpdateCyclicPages: (Boolean) -> Unit,
    onSelectSortMode: (AppSortMode) -> Unit,
    onUpdatePageIndicatorStyle: (PageIndicatorStyle) -> Unit = {}
) {
    var deletionPolicy by remember { mutableStateOf(PageDeletionPolicy.MOVE_TO_ADJACENT) }
    val listState = rememberLazyListState()
    ScrollToSettingsTargetEffect(listState) { targetId ->
        when (targetId) {
            SettingsTargetIds.SORT_MODE -> 1
            SettingsTargetIds.DOCK_ENABLED,
            SettingsTargetIds.DOCK_COUNT,
            SettingsTargetIds.DOCK_ICON_SIZE,
            SettingsTargetIds.DOCK_PADDING_TOP,
            SettingsTargetIds.DOCK_PADDING_BOTTOM,
            SettingsTargetIds.DOCK_SHOW_LABELS,
            SettingsTargetIds.DOCK_POSITION,
            SettingsTargetIds.DOCK_SEARCH_PILL,
            SettingsTargetIds.DOCK_SUGGESTED_APPS -> 3
            SettingsTargetIds.PAGES_MANAGE,
            SettingsTargetIds.PAGES_INFINITE,
            SettingsTargetIds.PAGES_INDICATOR,
            SettingsTargetIds.PAGES_ON_DELETE -> 5
            else -> null
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 28.dp)
    ) {
        item { SettingsSectionHeader(stringResource(R.string.settings_auto_sort_section)) }
        item {
            SettingsCard {
                SettingsTargetAnchor(SettingsTargetIds.SORT_MODE) {
                    SettingsPickerRow(
                        title = stringResource(R.string.settings_auto_sort_criteria),
                        selectedLabel = stringResource(state.sortMode.labelRes()),
                        options = AppSortMode.entries,
                        selectedOption = state.sortMode,
                        optionLabel = { stringResource(it.labelRes()) },
                        onSelect = onSelectSortMode
                    )
                }
            }
        }

        item { SettingsSectionHeader(stringResource(R.string.settings_dock_section, activeProfile.label)) }
        item {
            val activeDock = state.dockConfigFor(activeProfile)
            SettingsCard {
                SettingsTargetAnchor(SettingsTargetIds.DOCK_ENABLED) {
                    SettingsSwitchRow(
                        title = stringResource(R.string.settings_dock_enabled),
                        subtitle = stringResource(R.string.settings_dock_enabled_sub),
                        checked = activeDock.enabled,
                        onCheckedChange = { onUpdateDock(activeDock.copy(enabled = it)) }
                    )
                }
                SettingsInsetDivider()
                SettingsTargetAnchor(SettingsTargetIds.DOCK_COUNT) {
                    SettingsSliderRow(
                        label = stringResource(R.string.settings_dock_count),
                        value = activeDock.maxSlots,
                        range = 1..12,
                        onValueChangeFinished = { onUpdateDock(activeDock.copy(maxSlots = it)) }
                    )
                }
                SettingsInsetDivider()
                SettingsTargetAnchor(SettingsTargetIds.DOCK_ICON_SIZE) {
                    SettingsSliderRow(
                        label = stringResource(R.string.settings_dock_icon_size),
                        value = activeDock.iconSizeDp,
                        range = 32..120,
                        unitSuffix = "dp",
                        onValueChange = { onUpdateDock(activeDock.copy(iconSizeDp = it)) }
                    )
                }
                SettingsInsetDivider()
                SettingsTargetAnchor(SettingsTargetIds.DOCK_PADDING_TOP) {
                    SettingsSliderRow(
                        label = stringResource(R.string.settings_dock_padding_top),
                        value = activeDock.paddingTopDp,
                        range = 0..48,
                        unitSuffix = "dp",
                        onValueChange = { onUpdateDock(activeDock.copy(paddingTopDp = it)) }
                    )
                }
                SettingsInsetDivider()
                SettingsTargetAnchor(SettingsTargetIds.DOCK_PADDING_BOTTOM) {
                    SettingsSliderRow(
                        label = stringResource(R.string.settings_dock_padding_bottom),
                        value = activeDock.paddingBottomDp,
                        range = 0..48,
                        unitSuffix = "dp",
                        onValueChange = { onUpdateDock(activeDock.copy(paddingBottomDp = it)) }
                    )
                }
                SettingsInsetDivider()
                SettingsTargetAnchor(SettingsTargetIds.DOCK_SHOW_LABELS) {
                    SettingsSwitchRow(
                        title = stringResource(R.string.settings_dock_show_labels),
                        checked = activeDock.showLabels,
                        onCheckedChange = { onUpdateDock(activeDock.copy(showLabels = it)) }
                    )
                }
                SettingsInsetDivider()
                SettingsTargetAnchor(SettingsTargetIds.DOCK_POSITION) {
                    SettingsPickerRow(
                        title = stringResource(R.string.settings_dock_position),
                        subtitle = stringResource(R.string.settings_dock_position_hint),
                        selectedLabel = stringResource(activeDock.position.labelRes()),
                        options = ar.carpincho.launcher.domain.model.DockPosition.entries,
                        selectedOption = activeDock.position,
                        optionLabel = { stringResource(it.labelRes()) },
                        onSelect = { onUpdateDock(activeDock.copy(position = it)) }
                    )
                }
                SettingsInsetDivider()
                SettingsTargetAnchor(SettingsTargetIds.DOCK_SEARCH_PILL) {
                    SettingsSwitchRow(
                        title = stringResource(R.string.settings_dock_search_pill),
                        subtitle = stringResource(R.string.settings_dock_search_pill_sub),
                        checked = activeDock.showSearchPill,
                        onCheckedChange = { onUpdateDock(activeDock.copy(showSearchPill = it)) }
                    )
                }
                SettingsInsetDivider()
                SettingsTargetAnchor(SettingsTargetIds.DOCK_SUGGESTED_APPS) {
                    SettingsSwitchRow(
                        title = stringResource(R.string.settings_dock_suggested_apps),
                        subtitle = stringResource(R.string.settings_dock_suggested_apps_sub),
                        checked = activeDock.useSuggestedApps,
                        onCheckedChange = { onUpdateDock(activeDock.copy(useSuggestedApps = it)) }
                    )
                }
            }
        }

        item { SettingsSectionHeader(stringResource(R.string.settings_pages_section, state.pages.size)) }
        item {
            SettingsCard {
                SettingsTargetAnchor(SettingsTargetIds.PAGES_MANAGE) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.settings_pages_manage),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = stringResource(R.string.settings_pages_count_desc, state.pages.size),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Button(onClick = onAddPage) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.settings_pages_new))
                        }
                    }
                }
                SettingsInsetDivider()
                SettingsTargetAnchor(SettingsTargetIds.PAGES_INFINITE) {
                    SettingsSwitchRow(
                        title = stringResource(R.string.settings_pages_infinite),
                        checked = state.cyclicPages,
                        onCheckedChange = onUpdateCyclicPages
                    )
                }
                SettingsInsetDivider()
                val activeGrid = state.gridConfigFor(activeProfile)
                SettingsTargetAnchor(SettingsTargetIds.PAGES_INDICATOR) {
                    SettingsPickerRow(
                        title = stringResource(R.string.settings_pages_indicator),
                        selectedLabel = stringResource(activeGrid.pageIndicatorStyle.labelRes()),
                        options = PageIndicatorStyle.entries,
                        selectedOption = activeGrid.pageIndicatorStyle,
                        optionLabel = { stringResource(it.labelRes()) },
                        onSelect = onUpdatePageIndicatorStyle
                    )
                }
                SettingsInsetDivider()
                SettingsTargetAnchor(SettingsTargetIds.PAGES_ON_DELETE) {
                    SettingsPickerRow(
                        title = stringResource(R.string.settings_pages_on_delete),
                        selectedLabel = stringResource(deletionPolicy.labelRes()),
                        options = PageDeletionPolicy.entries,
                        selectedOption = deletionPolicy,
                        optionLabel = { stringResource(it.labelRes()) },
                        onSelect = { deletionPolicy = it }
                    )
                }
                state.pages.forEachIndexed { idx, page ->
                    SettingsInsetDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.settings_page_item_count, idx + 1, page.items.size),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                        Row {
                            IconButton(enabled = idx > 0, onClick = { onReorderPages(idx, idx - 1) }) {
                                Icon(Icons.Rounded.ArrowUpward, contentDescription = stringResource(R.string.settings_page_move_up, idx + 1))
                            }
                            IconButton(enabled = idx < state.pages.lastIndex, onClick = { onReorderPages(idx, idx + 1) }) {
                                Icon(Icons.Rounded.ArrowDownward, contentDescription = stringResource(R.string.settings_page_move_down, idx + 1))
                            }
                            IconButton(
                                enabled = state.pages.size > 1,
                                onClick = { onDeletePage(page.id, deletionPolicy) }
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.settings_page_delete, idx + 1))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AppearanceSettingsContent(
    appearance: AppearanceConfig,
    modifier: Modifier = Modifier,
    onUpdateAppearance: (AppearanceConfig) -> Unit
) {
    val listState = rememberLazyListState()
    ScrollToSettingsTargetEffect(listState) { targetId ->
        when (targetId) {
            SettingsTargetIds.THEME_MODE,
            SettingsTargetIds.ACCENT_PALETTE,
            SettingsTargetIds.ORIENTATION_MODE -> 1
            SettingsTargetIds.ICON_SHAPE,
            SettingsTargetIds.FOLDER_SHAPE,
            SettingsTargetIds.THEMED_ICONS,
            SettingsTargetIds.NOTIFICATION_BADGES -> 3
            SettingsTargetIds.SURFACE_STYLE,
            SettingsTargetIds.OPACITY_DOCK,
            SettingsTargetIds.OPACITY_FOLDERS,
            SettingsTargetIds.OPACITY_WIDGETS,
            SettingsTargetIds.GLASS_BLUR,
            SettingsTargetIds.REDUCE_GLASS,
            SettingsTargetIds.HAPTICS -> 5
            else -> null
        }
    }
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 28.dp)
    ) {
        item { SettingsSectionHeader(stringResource(R.string.settings_colors_theme_section)) }
        item {
            SettingsCard {
                SettingsTargetAnchor(SettingsTargetIds.THEME_MODE) {
                    SettingsPickerRow(
                        title = stringResource(R.string.settings_theme),
                        selectedLabel = stringResource(appearance.themeMode.labelRes()),
                        options = ThemeMode.entries,
                        selectedOption = appearance.themeMode,
                        optionLabel = { stringResource(it.labelRes()) },
                        onSelect = { onUpdateAppearance(appearance.copy(themeMode = it)) }
                    )
                }
                SettingsInsetDivider()
                SettingsTargetAnchor(SettingsTargetIds.ACCENT_PALETTE) {
                    SettingsPickerRow(
                        title = stringResource(R.string.settings_color_palette),
                        selectedLabel = appearance.accentPalette.label,
                        options = AccentPalette.entries,
                        selectedOption = appearance.accentPalette,
                        optionLabel = { it.label },
                        onSelect = { onUpdateAppearance(appearance.copy(accentPalette = it)) }
                    )
                }
                SettingsInsetDivider()
                SettingsTargetAnchor(SettingsTargetIds.ORIENTATION_MODE) {
                    SettingsPickerRow(
                        title = stringResource(R.string.settings_orientation_title),
                        subtitle = stringResource(R.string.settings_orientation_sub),
                        selectedLabel = stringResource(appearance.orientationMode.labelRes()),
                        options = ar.carpincho.launcher.domain.model.ScreenOrientationMode.entries,
                        selectedOption = appearance.orientationMode,
                        optionLabel = { stringResource(it.labelRes()) },
                        onSelect = { onUpdateAppearance(appearance.copy(orientationMode = it)) }
                    )
                }
            }
        }

        item { SettingsSectionHeader(stringResource(R.string.settings_icons_section)) }
        item {
            SettingsCard {
                SettingsTargetAnchor(SettingsTargetIds.ICON_SHAPE) {
                    SettingsPickerRow(
                        title = stringResource(R.string.settings_icon_shape),
                        selectedLabel = stringResource(appearance.iconShape.labelRes()),
                        options = IconShape.entries,
                        selectedOption = appearance.iconShape,
                        optionLabel = { stringResource(it.labelRes()) },
                        optionLeading = { shape ->
                            val previewShape = ar.carpincho.launcher.ui.components.iconShapeToComposeShape(shape)
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(previewShape)
                                    .background(
                                        if (appearance.iconShape == shape) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.24f)
                                    )
                            )
                        },
                        onSelect = { onUpdateAppearance(appearance.copy(iconShape = it)) }
                    )
                }
                SettingsInsetDivider()
                val folderShapeOptions = listOf<IconShape?>(null) + IconShape.entries
                SettingsTargetAnchor(SettingsTargetIds.FOLDER_SHAPE) {
                    SettingsPickerRow(
                        title = stringResource(R.string.settings_folder_shape),
                        selectedLabel = appearance.folderIconShape?.let { stringResource(it.labelRes()) }
                            ?: stringResource(R.string.settings_folder_shape_same),
                        options = folderShapeOptions,
                        selectedOption = appearance.folderIconShape,
                        optionLabel = { shape ->
                            shape?.let { stringResource(it.labelRes()) }
                                ?: stringResource(R.string.settings_folder_shape_same)
                        },
                        optionLeading = { shape ->
                            val previewShape = ar.carpincho.launcher.ui.components.iconShapeToComposeShape(
                                shape ?: appearance.iconShape
                            )
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(previewShape)
                                    .background(
                                        if (appearance.folderIconShape == shape) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.24f)
                                    )
                            )
                        },
                        onSelect = { onUpdateAppearance(appearance.copy(folderIconShape = it)) }
                    )
                }
                SettingsInsetDivider()
                SettingsTargetAnchor(SettingsTargetIds.THEMED_ICONS) {
                    SettingsSwitchRow(
                        title = stringResource(R.string.settings_themed_icons),
                        subtitle = stringResource(R.string.settings_themed_icons_sub),
                        checked = appearance.useThemedIcons,
                        onCheckedChange = { onUpdateAppearance(appearance.copy(useThemedIcons = it)) }
                    )
                }
                SettingsInsetDivider()
                val badgesContext = LocalContext.current
                val badgesLifecycleOwner = LocalLifecycleOwner.current
                var badgeAccessGranted by remember(badgesContext) {
                    mutableStateOf(
                        ar.carpincho.launcher.data.notifications.NotificationBadgeService.isAccessGranted(badgesContext)
                    )
                }
                DisposableEffect(badgesLifecycleOwner, badgesContext) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            badgeAccessGranted =
                                ar.carpincho.launcher.data.notifications.NotificationBadgeService.isAccessGranted(badgesContext)
                        }
                    }
                    badgesLifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { badgesLifecycleOwner.lifecycle.removeObserver(observer) }
                }
                SettingsTargetAnchor(SettingsTargetIds.NOTIFICATION_BADGES) {
                    SettingsSwitchRow(
                        title = stringResource(R.string.settings_notification_badges),
                        subtitle = stringResource(
                            if (badgeAccessGranted) {
                                R.string.settings_notification_badges_sub
                            } else {
                                R.string.settings_notification_access_sub
                            }
                        ),
                        checked = appearance.showNotificationBadges && badgeAccessGranted,
                        onCheckedChange = { enabled ->
                            if (enabled) {
                                onUpdateAppearance(appearance.copy(showNotificationBadges = true))
                                if (!badgeAccessGranted) {
                                    ar.carpincho.launcher.data.notifications.NotificationBadgeService.openAccessSettings(badgesContext)
                                }
                            } else {
                                onUpdateAppearance(appearance.copy(showNotificationBadges = false))
                            }
                        }
                    )
                }
            }
        }

        item { SettingsSectionHeader(stringResource(R.string.settings_glass_section)) }
        item {
            SettingsCard {
                GlassSurfacePreviewCard(appearance = appearance)
                SettingsInsetDivider()
                SettingsTargetAnchor(SettingsTargetIds.SURFACE_STYLE) {
                    SettingsPickerRow(
                        title = stringResource(R.string.settings_surface_style),
                        subtitle = stringResource(R.string.settings_surface_style_sub),
                        selectedLabel = stringResource(appearance.surfaceStyle.labelRes()),
                        options = SurfaceStyle.entries,
                        selectedOption = appearance.surfaceStyle,
                        optionLabel = { stringResource(it.labelRes()) },
                        onSelect = { style ->
                            val suggestedDockOpacity = if (
                                style != SurfaceStyle.STANDARD && appearance.dockOpacityPercent == 0
                            ) {
                                38
                            } else {
                                appearance.dockOpacityPercent
                            }
                            onUpdateAppearance(
                                appearance.copy(
                                    surfaceStyle = style,
                                    dockOpacityPercent = suggestedDockOpacity
                                )
                            )
                        }
                    )
                }
                SettingsInsetDivider()
                SettingsTargetAnchor(SettingsTargetIds.OPACITY_DOCK) {
                    SettingsSliderRow(
                        label = stringResource(R.string.settings_opacity_dock),
                        value = appearance.dockOpacityPercent,
                        range = 0..100,
                        unitSuffix = "%",
                        onValueChange = { onUpdateAppearance(appearance.copy(dockOpacityPercent = it)) }
                    )
                }
                SettingsInsetDivider()
                SettingsTargetAnchor(SettingsTargetIds.OPACITY_FOLDERS) {
                    SettingsSliderRow(
                        label = stringResource(R.string.settings_opacity_folders),
                        value = appearance.folderOpacityPercent,
                        range = 20..100,
                        unitSuffix = "%",
                        onValueChange = { onUpdateAppearance(appearance.copy(folderOpacityPercent = it)) }
                    )
                }
                SettingsInsetDivider()
                SettingsTargetAnchor(SettingsTargetIds.OPACITY_WIDGETS) {
                    SettingsSliderRow(
                        label = stringResource(R.string.settings_opacity_widgets),
                        value = appearance.widgetOpacityPercent,
                        range = 20..100,
                        unitSuffix = "%",
                        onValueChange = { onUpdateAppearance(appearance.copy(widgetOpacityPercent = it)) }
                    )
                }
                if (appearance.surfaceStyle != SurfaceStyle.STANDARD) {
                    SettingsInsetDivider()
                    SettingsTargetAnchor(SettingsTargetIds.GLASS_BLUR) {
                        SettingsSliderRow(
                            label = stringResource(R.string.settings_glass_blur),
                            value = appearance.glassBlurDp,
                            range = 0..32,
                            unitSuffix = "dp",
                            onValueChange = { onUpdateAppearance(appearance.copy(glassBlurDp = it)) }
                        )
                    }
                    SettingsInsetDivider()
                    SettingsTargetAnchor(SettingsTargetIds.REDUCE_GLASS) {
                        SettingsSwitchRow(
                            title = stringResource(R.string.settings_reduce_glass),
                            subtitle = stringResource(R.string.settings_reduce_glass_sub),
                            checked = appearance.reduceGlassEffects,
                            onCheckedChange = { onUpdateAppearance(appearance.copy(reduceGlassEffects = it)) }
                        )
                    }
                }
                SettingsInsetDivider()
                SettingsTargetAnchor(SettingsTargetIds.HAPTICS) {
                    SettingsSwitchRow(
                        title = stringResource(R.string.settings_haptics_title),
                        subtitle = stringResource(R.string.settings_haptics_sub),
                        checked = appearance.hapticsEnabled,
                        onCheckedChange = { onUpdateAppearance(appearance.copy(hapticsEnabled = it)) }
                    )
                }
            }
        }
    }
}

@Composable
private fun GlassSurfacePreviewCard(appearance: AppearanceConfig) {
    val previewBackdropLayer = rememberGraphicsLayer()
    val previewBackdropState = remember { GlassBackdropState() }
    val hostView = LocalView.current
    val previewBumpRunnable = remember(hostView, previewBackdropState) {
        Runnable { previewBackdropState.bumpVersionIfDue(SystemClock.uptimeMillis()) }
    }
    val previewReducedGlass = LocalReducedGlassEffects.current
    previewBackdropState.layer = if (previewReducedGlass) null else previewBackdropLayer
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 14.dp)
            .clip(RoundedCornerShape(20.dp)),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .onGloballyPositioned { coords ->
                    val next = coords.positionInRoot()
                    if (previewBackdropState.originInRoot != next) {
                        previewBackdropState.originInRoot = next
                    }
                }
                .drawWithContent {
                    previewBackdropLayer.record {
                        this@drawWithContent.drawContent()
                    }
                    hostView.post(previewBumpRunnable)
                    drawLayer(previewBackdropLayer)
                }
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            CarpinchoBrandPalette.DeepEspresso,
                            CarpinchoBrandPalette.Caramel,
                            CarpinchoBrandPalette.SoftAmber
                        )
                    )
                )
        )
        Box(modifier = Modifier.padding(14.dp)) {
            CompositionLocalProvider(
                LocalGlassBackdropState provides previewBackdropState,
                LocalReducedGlassEffects provides previewReducedGlass
            ) {
                GlassSurfaceContainer(
                    appearance = appearance,
                    opacityPercent = appearance.widgetOpacityPercent,
                    shape = RoundedCornerShape(16.dp),
                    tonalElevation = 4.dp,
                    shadowElevation = 6.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(appearance.surfaceStyle.labelRes()),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(
                                    R.string.settings_opacity_summary,
                                    appearance.dockOpacityPercent,
                                    appearance.folderOpacityPercent,
                                    appearance.widgetOpacityPercent
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.Palette,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}

/**
 * Normaliza el patrón de fecha elegido devolviendo el default cuando queda vacío al confirmar.
 */
fun resolveCommittedDatePattern(rawPattern: String): String =
    rawPattern.trim().ifEmpty { "EEE d MMM" }

@Composable
fun WeatherSettingsContent(
    weatherConfig: WeatherWidgetConfig,
    weather: WeatherState = WeatherState(),
    modifier: Modifier = Modifier,
    onUpdateWeather: (WeatherWidgetConfig) -> Unit
) {
    var cityDraft by remember { mutableStateOf(weatherConfig.city) }
    var dateDraft by remember { mutableStateOf(weatherConfig.dateFormatPattern) }
    var cityFocused by remember { mutableStateOf(false) }
    var dateFocused by remember { mutableStateOf(false) }

    val latestConfig by rememberUpdatedState(weatherConfig)
    val latestOnUpdateWeather by rememberUpdatedState(onUpdateWeather)
    val latestCityDraft by rememberUpdatedState(cityDraft)
    val latestDateDraft by rememberUpdatedState(dateDraft)

    val datePreview = remember(dateDraft) { formatDatePatternPreview(dateDraft) }
    val datePatternValid = remember(dateDraft, datePreview) {
        dateDraft.trim().isEmpty() || datePreview != null
    }

    LaunchedEffect(weatherConfig.city) {
        if (!cityFocused && cityDraft.trim() != weatherConfig.city.trim()) {
            cityDraft = weatherConfig.city
        }
    }
    LaunchedEffect(weatherConfig.dateFormatPattern) {
        if (!dateFocused && dateDraft.trim() != weatherConfig.dateFormatPattern.trim()) {
            dateDraft = weatherConfig.dateFormatPattern
        }
    }

    fun commitDraftsIfNeeded(allowEmptyDateFallback: Boolean) {
        val current = latestConfig
        val nextCity = latestCityDraft.trim()
        val rawDate = latestDateDraft.trim()
        val nextDate = when {
            rawDate.isEmpty() && allowEmptyDateFallback -> resolveCommittedDatePattern(rawDate)
            rawDate.isNotEmpty() && formatDatePatternPreview(rawDate) != null -> rawDate
            else -> current.dateFormatPattern
        }
        if (nextCity != current.city.trim() || nextDate != current.dateFormatPattern) {
            latestOnUpdateWeather(
                current.copy(
                    city = nextCity,
                    dateFormatPattern = nextDate
                )
            )
        }
    }

    // Autoguardado con debounce para no spamear wttr.in letra por letra
    LaunchedEffect(cityDraft) {
        val trimmed = cityDraft.trim()
        if (trimmed == latestConfig.city.trim()) return@LaunchedEffect
        delay(650L)
        commitDraftsIfNeeded(allowEmptyDateFallback = false)
    }

    LaunchedEffect(dateDraft, datePatternValid) {
        val trimmed = dateDraft.trim()
        if (trimmed.isEmpty() || !datePatternValid || trimmed == latestConfig.dateFormatPattern) {
            return@LaunchedEffect
        }
        delay(250L)
        commitDraftsIfNeeded(allowEmptyDateFallback = false)
    }

    DisposableEffect(Unit) {
        onDispose {
            commitDraftsIfNeeded(allowEmptyDateFallback = true)
        }
    }

    val areaFeedback = remember(weather) { formatWttrAreaFeedback(weather) }
    val context = LocalContext.current
    var locationDeniedHint by remember { mutableStateOf(false) }
    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            locationDeniedHint = false
            latestOnUpdateWeather(latestConfig.copy(useDeviceLocation = true))
        } else {
            locationDeniedHint = true
            latestOnUpdateWeather(latestConfig.copy(useDeviceLocation = false))
        }
    }

    val listState = rememberLazyListState()
    ScrollToSettingsTargetEffect(listState) { targetId ->
        when (targetId) {
            SettingsTargetIds.WEATHER_DEVICE_LOCATION,
            SettingsTargetIds.WEATHER_CITY,
            SettingsTargetIds.WEATHER_DATE_FORMAT -> 1
            SettingsTargetIds.WEATHER_FAHRENHEIT,
            SettingsTargetIds.WEATHER_24H,
            SettingsTargetIds.WEATHER_FORECAST -> 3
            else -> null
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 28.dp)
    ) {
        item { SettingsSectionHeader(stringResource(R.string.settings_weather_location_date)) }
        item {
            SettingsCard {
                SettingsTargetAnchor(SettingsTargetIds.WEATHER_DEVICE_LOCATION) {
                    SettingsSwitchRow(
                        title = stringResource(R.string.settings_weather_use_device_location),
                        subtitle = stringResource(
                            if (locationDeniedHint) {
                                R.string.settings_weather_location_denied
                            } else {
                                R.string.settings_weather_use_device_location_sub
                            }
                        ),
                        checked = weatherConfig.useDeviceLocation &&
                            DeviceLocationProvider.hasCoarseLocationPermission(context),
                        onCheckedChange = { enable ->
                            if (enable) {
                                if (DeviceLocationProvider.hasCoarseLocationPermission(context)) {
                                    locationDeniedHint = false
                                    latestOnUpdateWeather(latestConfig.copy(useDeviceLocation = true))
                                } else {
                                    locationPermissionLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                                }
                            } else {
                                locationDeniedHint = false
                                latestOnUpdateWeather(latestConfig.copy(useDeviceLocation = false))
                            }
                        }
                    )
                }
                SettingsInsetDivider()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SettingsTargetAnchor(SettingsTargetIds.WEATHER_CITY) {
                        OutlinedTextField(
                            value = cityDraft,
                            onValueChange = { cityDraft = it },
                            enabled = !weatherConfig.useDeviceLocation,
                            label = {
                                Text(
                                    stringResource(
                                        if (weatherConfig.useDeviceLocation) {
                                            R.string.settings_weather_location_active_city_hint
                                        } else {
                                            R.string.settings_weather_city_label
                                        }
                                    )
                                )
                            },
                            trailingIcon = if (cityDraft.isNotEmpty()) {
                                {
                                    IconButton(
                                        onClick = {
                                            cityDraft = ""
                                            if (latestConfig.city.isNotEmpty()) {
                                                latestOnUpdateWeather(latestConfig.copy(city = ""))
                                            }
                                        }
                                    ) {
                                        Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.settings_weather_auto_location_desc))
                                    }
                                }
                            } else null,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(
                                onDone = { commitDraftsIfNeeded(allowEmptyDateFallback = true) }
                            ),
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .onFocusChanged { focus ->
                                    cityFocused = focus.isFocused
                                    if (!focus.isFocused) {
                                        commitDraftsIfNeeded(allowEmptyDateFallback = false)
                                    }
                                }
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (weather.status == WeatherStatus.ERROR) {
                            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            when (weather.status) {
                                WeatherStatus.LOADING -> CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp
                                )
                                WeatherStatus.ERROR -> Icon(
                                    imageVector = Icons.Rounded.ErrorOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp)
                                )
                                WeatherStatus.READY -> Icon(
                                    imageVector = Icons.Rounded.Place,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = stringResource(R.string.settings_weather_detected_area),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = areaFeedback,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (weather.status == WeatherStatus.ERROR) {
                                        MaterialTheme.colorScheme.onErrorContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
                                )
                            }
                        }
                    }

                    SettingsTargetAnchor(SettingsTargetIds.WEATHER_DATE_FORMAT) {
                        OutlinedTextField(
                            value = dateDraft,
                            onValueChange = { dateDraft = it },
                            label = { Text(stringResource(R.string.settings_weather_date_format_label)) },
                            isError = !datePatternValid,
                            supportingText = {
                                if (!datePatternValid) {
                                    Text(stringResource(R.string.settings_weather_date_format_invalid))
                                } else {
                                    val effectivePreview = datePreview ?: formatDatePatternPreview("EEE d MMM").orEmpty()
                                    Text(stringResource(R.string.settings_weather_date_format_preview, effectivePreview))
                                }
                            },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(
                                onDone = {
                                    commitDraftsIfNeeded(allowEmptyDateFallback = true)
                                    if (dateDraft.trim().isEmpty()) {
                                        dateDraft = resolveCommittedDatePattern(dateDraft)
                                    }
                                }
                            ),
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .onFocusChanged { focus ->
                                    dateFocused = focus.isFocused
                                    if (!focus.isFocused) {
                                        commitDraftsIfNeeded(allowEmptyDateFallback = true)
                                        if (dateDraft.trim().isEmpty()) {
                                            dateDraft = resolveCommittedDatePattern(dateDraft)
                                        }
                                    }
                                }
                        )
                    }
                }
            }
        }

        item { SettingsSectionHeader(stringResource(R.string.settings_weather_units_section)) }
        item {
            SettingsCard {
                SettingsTargetAnchor(SettingsTargetIds.WEATHER_FAHRENHEIT) {
                    SettingsSwitchRow(
                        title = stringResource(R.string.settings_weather_use_fahrenheit),
                        checked = weatherConfig.useFahrenheit,
                        onCheckedChange = { onUpdateWeather(weatherConfig.copy(useFahrenheit = it)) }
                    )
                }
                SettingsInsetDivider()
                SettingsTargetAnchor(SettingsTargetIds.WEATHER_24H) {
                    SettingsSwitchRow(
                        title = stringResource(R.string.settings_weather_24h),
                        checked = weatherConfig.use24HourFormat,
                        onCheckedChange = { onUpdateWeather(weatherConfig.copy(use24HourFormat = it)) }
                    )
                }
                SettingsInsetDivider()
                SettingsTargetAnchor(SettingsTargetIds.WEATHER_FORECAST) {
                    SettingsSwitchRow(
                        title = stringResource(R.string.settings_weather_show_minmax),
                        checked = weatherConfig.showForecast,
                        onCheckedChange = { onUpdateWeather(weatherConfig.copy(showForecast = it)) }
                    )
                }
            }
        }
    }
}

@Composable
fun HiddenAppsLockedContent(
    modifier: Modifier = Modifier,
    onRequestDeviceUnlock: () -> Unit
) {
    LaunchedEffect(Unit) {
        onRequestDeviceUnlock()
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp)
    ) {
        item {
            SettingsCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 22.dp, vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    SettingsIconBadge(
                        icon = Icons.Rounded.Lock,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        text = stringResource(R.string.settings_hidden_locked_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = stringResource(R.string.settings_hidden_locked_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = onRequestDeviceUnlock,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.settings_hidden_unlock))
                    }
                }
            }
        }
    }
}

@Composable
fun HiddenAppsSettingsContent(
    hiddenPackages: ImmutableSet<String>,
    installedApps: ImmutableList<InstalledApp>,
    lockEnabled: Boolean,
    deviceSecurityAvailable: Boolean,
    modifier: Modifier = Modifier,
    onToggleLock: (Boolean) -> Unit,
    onLaunchApp: (InstalledApp) -> Unit = {},
    onUnhidePackage: (String) -> Unit
) {
    val appByPkg = remember(installedApps) {
        installedApps.associateBy { it.packageName }
    }
    val sortedPackages = remember(hiddenPackages) { hiddenPackages.sorted() }

    val listState = rememberLazyListState()
    ScrollToSettingsTargetEffect(listState) { targetId ->
        when (targetId) {
            SettingsTargetIds.HIDDEN_APPS_LOCK -> 1
            SettingsTargetIds.HIDDEN_APPS_LIST -> if (sortedPackages.isEmpty()) 2 else 3
            else -> null
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 28.dp)
    ) {
        item { SettingsSectionHeader(stringResource(R.string.settings_device_security_section)) }
        item {
            SettingsCard {
                SettingsTargetAnchor(SettingsTargetIds.HIDDEN_APPS_LOCK) {
                    SettingsSwitchRow(
                        title = stringResource(R.string.settings_protect_with_device_lock),
                        subtitle = if (deviceSecurityAvailable) {
                            "Usa huella, rostro, PIN o patrón configurado en Android"
                        } else {
                            "Configurá un bloqueo de pantalla en Ajustes de Android para activar esta opción"
                        },
                        checked = lockEnabled,
                        enabled = deviceSecurityAvailable || lockEnabled,
                        onCheckedChange = onToggleLock
                    )
                }
            }
        }

        if (sortedPackages.isEmpty()) {
            item {
                SettingsTargetAnchor(SettingsTargetIds.HIDDEN_APPS_LIST) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                        CarpinchoEmptyStateCard(
                            kind = EmptyStateKind.EMPTY_COLLECTION,
                            title = stringResource(R.string.settings_hidden_empty),
                            description = "Mantené presionada cualquier app en tu pantalla o buscador para ocultarla de la vista."
                        )
                    }
                }
            }
            return@LazyColumn
        }

        item { SettingsSectionHeader(stringResource(R.string.settings_hidden_list_section)) }
        item {
            SettingsTargetAnchor(SettingsTargetIds.HIDDEN_APPS_LIST) {
                SettingsCard {
                sortedPackages.forEachIndexed { idx, pkg ->
                    if (idx > 0) SettingsInsetDivider()
                    val app = appByPkg[pkg]
                    val displayName = app?.label ?: pkg
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = SettingsTokens.MinTouchTarget)
                            .padding(horizontal = 20.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = displayName,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = pkg,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (app != null) {
                                IconButton(
                                    onClick = { onLaunchApp(app) },
                                    modifier = Modifier.size(SettingsTokens.MinTouchTarget)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                        contentDescription = stringResource(R.string.settings_hidden_open_desc, displayName),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            IconButton(
                                onClick = { onUnhidePackage(pkg) },
                                modifier = Modifier.size(SettingsTokens.MinTouchTarget)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Visibility,
                                    contentDescription = stringResource(R.string.settings_hidden_unhide_desc, displayName),
                                    tint = MaterialTheme.colorScheme.secondary
                                )
                            }
                        }
                    }
                }
            }
            }
        }
    }
}

@Composable
fun GesturesSettingsContent(
    gestures: GesturesConfig,
    modifier: Modifier = Modifier,
    onUpdateGestures: (GesturesConfig) -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val notificationsSupported = remember(context) {
        ar.carpincho.launcher.ui.home.ReflectionNotificationShadeController(context).isSupported()
    }
    val availableActions = remember(notificationsSupported) {
        if (notificationsSupported) HomeGestureAction.entries
        else HomeGestureAction.entries.filter { it != HomeGestureAction.NOTIFICATIONS }
    }
    val listState = rememberLazyListState()
    ScrollToSettingsTargetEffect(listState) { targetId ->
        when (targetId) {
            SettingsTargetIds.GESTURE_SWIPE_DOWN,
            SettingsTargetIds.GESTURE_SWIPE_UP,
            SettingsTargetIds.GESTURE_DOUBLE_TAP -> 1
            else -> null
        }
    }
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 28.dp)
    ) {
        item { SettingsSectionHeader(stringResource(R.string.settings_gestures_section)) }
        item {
            SettingsCard {
                SettingsTargetAnchor(SettingsTargetIds.GESTURE_SWIPE_DOWN) {
                    SettingsPickerRow(
                        title = stringResource(R.string.settings_gesture_swipe_down),
                        subtitle = stringResource(R.string.settings_gesture_swipe_down_sub),
                        selectedLabel = stringResource(gestures.swipeDown.labelRes()),
                        options = availableActions,
                        selectedOption = gestures.swipeDown,
                        optionLabel = { stringResource(it.labelRes()) },
                        onSelect = { onUpdateGestures(gestures.copy(swipeDown = it)) }
                    )
                }
                SettingsInsetDivider()
                SettingsTargetAnchor(SettingsTargetIds.GESTURE_SWIPE_UP) {
                    SettingsPickerRow(
                        title = stringResource(R.string.settings_gesture_swipe_up),
                        subtitle = stringResource(R.string.settings_gesture_swipe_up_sub),
                        selectedLabel = stringResource(gestures.swipeUp.labelRes()),
                        options = availableActions,
                        selectedOption = gestures.swipeUp,
                        optionLabel = { stringResource(it.labelRes()) },
                        onSelect = { onUpdateGestures(gestures.copy(swipeUp = it)) }
                    )
                }
                SettingsInsetDivider()
                SettingsTargetAnchor(SettingsTargetIds.GESTURE_DOUBLE_TAP) {
                    SettingsPickerRow(
                        title = stringResource(R.string.settings_gesture_double_tap),
                        subtitle = stringResource(R.string.settings_gesture_double_tap_sub),
                        selectedLabel = stringResource(gestures.doubleTap.labelRes()),
                        options = availableActions,
                        selectedOption = gestures.doubleTap,
                        optionLabel = { stringResource(it.labelRes()) },
                        onSelect = { onUpdateGestures(gestures.copy(doubleTap = it)) }
                    )
                }
            }
        }
    }
}

@Composable
fun PrivacySettingsContent(
    trackAppUsageStats: Boolean,
    recentCount: Int,
    launchCountEntries: Int,
    modifier: Modifier = Modifier,
    onToggleTracking: (Boolean) -> Unit,
    onClearHistoryAndStats: () -> Unit
) {
    val listState = rememberLazyListState()
    ScrollToSettingsTargetEffect(listState) { targetId ->
        when (targetId) {
            SettingsTargetIds.PRIVACY_TRACKING -> 1
            SettingsTargetIds.PRIVACY_CLEAR_HISTORY -> 3
            else -> null
        }
    }
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 28.dp)
    ) {
        item { SettingsSectionHeader(stringResource(R.string.settings_privacy_tracking_section)) }
        item {
            SettingsCard {
                SettingsTargetAnchor(SettingsTargetIds.PRIVACY_TRACKING) {
                    SettingsSwitchRow(
                        title = stringResource(R.string.settings_privacy_tracking_title),
                        subtitle = stringResource(R.string.settings_privacy_tracking_sub),
                        checked = trackAppUsageStats,
                        onCheckedChange = onToggleTracking
                    )
                }
            }
        }

        item { SettingsSectionHeader(stringResource(R.string.settings_privacy_local_section)) }
        item {
            SettingsCard {
                SettingsTargetAnchor(SettingsTargetIds.PRIVACY_CLEAR_HISTORY) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.settings_privacy_stats_summary, recentCount, launchCountEntries),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = stringResource(R.string.settings_privacy_local_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedButton(
                            enabled = recentCount > 0 || launchCountEntries > 0,
                            onClick = onClearHistoryAndStats
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.settings_privacy_clear))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun BackupSettingsContent(
    modifier: Modifier = Modifier,
    onExportLayout: () -> Unit,
    onImportLayout: () -> Unit
) {
    val listState = rememberLazyListState()
    ScrollToSettingsTargetEffect(listState) { targetId ->
        when (targetId) {
            SettingsTargetIds.BACKUP_EXPORT,
            SettingsTargetIds.BACKUP_IMPORT -> 1
            else -> null
        }
    }
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 28.dp)
    ) {
        item { SettingsSectionHeader(stringResource(R.string.settings_backup_actions_section)) }
        item {
            SettingsCard {
                SettingsTargetAnchor(SettingsTargetIds.BACKUP_EXPORT) {
                    SettingsActionRow(
                        icon = Icons.Rounded.Upload,
                        title = stringResource(R.string.settings_backup_export),
                        subtitle = stringResource(R.string.settings_backup_export_sub),
                        onClick = onExportLayout
                    )
                }
                SettingsInsetDivider(startIndent = 72.dp)
                SettingsTargetAnchor(SettingsTargetIds.BACKUP_IMPORT) {
                    SettingsActionRow(
                        icon = Icons.Rounded.Download,
                        title = stringResource(R.string.settings_backup_import),
                        subtitle = stringResource(R.string.settings_backup_import_sub),
                        onClick = onImportLayout
                    )
                }
            }
        }

        item { SettingsSectionHeader(stringResource(R.string.settings_backup_details_section)) }
        item {
            SettingsCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = stringResource(R.string.settings_backup_whats_exported),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = stringResource(R.string.settings_backup_whats_exported_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
fun AboutSettingsContent(
    versionName: String = "",
    modifier: Modifier = Modifier
) {
    var showLicenseDialog by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    ScrollToSettingsTargetEffect(listState) { targetId ->
        when (targetId) {
            SettingsTargetIds.ABOUT_VERSION,
            SettingsTargetIds.ABOUT_LICENSE -> 2
            SettingsTargetIds.ABOUT_ATTRIBUTIONS -> 4
            else -> null
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 28.dp)
    ) {
        item {
            SettingsCard(modifier = Modifier.padding(top = 4.dp)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(
                            width = 1.5.dp,
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.30f)
                        ),
                        modifier = Modifier.size(156.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(CircleShape)
                                .background(
                                    Brush.radialGradient(
                                        colors = listOf(
                                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.62f),
                                            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.15f)
                                        )
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            CarpinchoBrandSymbol(size = 118.dp)
                        }
                    }

                    Text(
                        text = buildAnnotatedString {
                            withStyle(
                                SpanStyle(
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            ) {
                                append("Carpincho ")
                            }
                            withStyle(
                                SpanStyle(
                                    fontWeight = FontWeight.Normal,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            ) {
                                append("Launcher")
                            }
                        },
                        style = MaterialTheme.typography.headlineSmall,
                        textAlign = TextAlign.Center
                    )

                    Text(
                        text = stringResource(R.string.settings_about_tagline),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        item { SettingsSectionHeader(stringResource(R.string.settings_about_details_section)) }
        item {
            SettingsCard {
                if (versionName.isNotBlank()) {
                    SettingsTargetAnchor(SettingsTargetIds.ABOUT_VERSION) {
                        AboutInfoRow(
                            label = stringResource(R.string.settings_about_version),
                            value = versionName
                        )
                    }
                    SettingsInsetDivider()
                }
                SettingsTargetAnchor(SettingsTargetIds.ABOUT_LICENSE) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = SettingsTokens.MinTouchTarget)
                            .clickable(
                                role = Role.Button,
                                onClickLabel = "Leer licencia MIT",
                                onClick = { showLicenseDialog = true }
                            )
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.settings_about_license),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = stringResource(R.string.settings_about_mit_license),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                SettingsInsetDivider()
                AboutInfoRow(
                    label = stringResource(R.string.settings_about_author),
                    value = "keze87"
                )
            }
        }

        item { SettingsSectionHeader(stringResource(R.string.settings_about_attributions)) }
        item {
            SettingsTargetAnchor(SettingsTargetIds.ABOUT_ATTRIBUTIONS) {
                SettingsCard {
                    ABOUT_ATTRIBUTIONS.forEachIndexed { idx, entry ->
                        if (idx > 0) SettingsInsetDivider()
                        AboutInfoRow(
                            label = entry.name,
                            value = entry.detail
                        )
                    }
                }
            }
        }
    }

    if (showLicenseDialog) {
        AlertDialog(
            onDismissRequest = { showLicenseDialog = false },
            title = { Text(stringResource(R.string.settings_about_mit_license)) },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 380.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = MIT_LICENSE_TEXT,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showLicenseDialog = false }) {
                    Text(stringResource(R.string.action_close))
                }
            }
        )
    }
}

@Composable
private fun AboutInfoRow(
    label: String,
    value: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
