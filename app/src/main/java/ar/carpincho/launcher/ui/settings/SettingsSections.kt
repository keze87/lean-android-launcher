/**
 * Qué hace: Implementa el menú principal de Ajustes y todas las subpantallas de configuración (cuadrícula, páginas y dock, apariencia, clima y apps ocultas).
 * Cómo se usa: Invocado desde SettingsActivity según el destino activo de SettingsBackStack.
 */
package ar.carpincho.launcher.ui.settings

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.RadioButton
import androidx.compose.material3.TextButton
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import ar.carpincho.launcher.R

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import ar.carpincho.launcher.ui.components.Icons
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import ar.carpincho.launcher.ui.components.LocalGlassBackdropLayer
import ar.carpincho.launcher.ui.components.LocalGlassBackdropOrigin
import ar.carpincho.launcher.ui.components.LocalHighContrastText
import ar.carpincho.launcher.ui.components.LocalReducedGlassEffects
import ar.carpincho.launcher.ui.components.LocalReducedMotion
import ar.carpincho.launcher.ui.components.rememberSystemEffectsState
import ar.carpincho.launcher.ui.theme.CarpinchoBrandPalette
import ar.carpincho.launcher.ui.theme.carpinchoFilterChipColors
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SettingsHomeContent(
    state: LauncherPersistedState,
    activeProfile: LayoutProfile,
    hiddenAppsProtected: Boolean = false,
    selectedDestination: SettingsDestination? = null,
    showTrailingChevrons: Boolean = true,
    modifier: Modifier = Modifier,
    onNavigate: (SettingsDestination) -> Unit,
    onOpenDefaultLauncherSettings: () -> Unit
) {
    val gridCfg = state.gridConfigFor(activeProfile)
    val context = LocalContext.current
    var showLanguageDialog by remember { mutableStateOf(false) }
    val currentLanguage = remember(context) { AppLanguageManager.currentOption(context) }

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

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 28.dp)
    ) {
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
}

@Composable
fun GridSettingsContent(
    activeProfile: LayoutProfile,
    gridConfig: GridConfig,
    modifier: Modifier = Modifier,
    onUpdateGrid: (GridConfig) -> Unit
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 28.dp)
    ) {
        item { SettingsSectionHeader(resolveGridSectionTitle()) }
        item {
            SettingsCard {
                SettingsSliderRow(
                    label = "Columnas",
                    value = gridConfig.columns,
                    range = 3..10,
                    onValueChangeFinished = { onUpdateGrid(gridConfig.copy(columns = it)) }
                )
                SettingsInsetDivider()
                SettingsSliderRow(
                    label = "Filas",
                    value = gridConfig.rows,
                    range = 3..10,
                    onValueChangeFinished = { onUpdateGrid(gridConfig.copy(rows = it)) }
                )
            }
        }

        item { SettingsSectionHeader("Carpetas") }
        item {
            SettingsCard {
                SettingsSliderRow(
                    label = "Columnas dentro de carpetas",
                    value = gridConfig.folderColumns,
                    range = 2..6,
                    onValueChange = { onUpdateGrid(gridConfig.copy(folderColumns = it)) }
                )
                SettingsInsetDivider()
                SettingsSliderRow(
                    label = "Filas visibles en carpetas",
                    value = gridConfig.folderRows,
                    range = 2..6,
                    onValueChange = { onUpdateGrid(gridConfig.copy(folderRows = it)) }
                )
                SettingsInsetDivider()
                SettingsSwitchRow(
                    title = "Eliminar carpetas vacías automáticamente",
                    checked = gridConfig.autoDeleteEmptyFolders,
                    onCheckedChange = { onUpdateGrid(gridConfig.copy(autoDeleteEmptyFolders = it)) }
                )
            }
        }

        item { SettingsSectionHeader("Íconos y espaciado") }
        item {
            SettingsCard {
                SettingsSliderRow(
                    label = "Tamaño de íconos",
                    value = gridConfig.iconSizeDp,
                    range = 36..120,
                    unitSuffix = "dp",
                    onValueChange = { onUpdateGrid(gridConfig.copy(iconSizeDp = it)) }
                )
                SettingsInsetDivider()
                SettingsSliderRow(
                    label = "Espaciado horizontal",
                    value = gridConfig.horizontalSpacingDp,
                    range = 2..32,
                    unitSuffix = "dp",
                    onValueChange = { onUpdateGrid(gridConfig.copy(horizontalSpacingDp = it)) }
                )
                SettingsInsetDivider()
                SettingsSliderRow(
                    label = "Espaciado vertical",
                    value = gridConfig.verticalSpacingDp,
                    range = 2..32,
                    unitSuffix = "dp",
                    onValueChange = { onUpdateGrid(gridConfig.copy(verticalSpacingDp = it)) }
                )
                SettingsInsetDivider()
                SettingsSliderRow(
                    label = "Separación ícono-etiqueta",
                    value = gridConfig.iconLabelGapDp,
                    range = 0..16,
                    unitSuffix = "dp",
                    onValueChange = { onUpdateGrid(gridConfig.copy(iconLabelGapDp = it)) }
                )
                SettingsInsetDivider()
                SettingsSliderRow(
                    label = "Margen horizontal",
                    value = gridConfig.marginHorizontalDp,
                    range = 4..48,
                    unitSuffix = "dp",
                    onValueChange = { onUpdateGrid(gridConfig.copy(marginHorizontalDp = it)) }
                )
                SettingsInsetDivider()
                SettingsSliderRow(
                    label = "Margen vertical",
                    value = gridConfig.marginVerticalDp,
                    range = 4..48,
                    unitSuffix = "dp",
                    onValueChange = { onUpdateGrid(gridConfig.copy(marginVerticalDp = it)) }
                )
            }
        }

        item { SettingsSectionHeader("Etiquetas") }
        item {
            SettingsCard {
                SettingsSwitchRow(
                    title = "Mostrar etiquetas",
                    checked = gridConfig.showLabels,
                    onCheckedChange = { onUpdateGrid(gridConfig.copy(showLabels = it)) }
                )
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

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 28.dp)
    ) {
        item { SettingsSectionHeader("Orden automático de íconos") }
        item {
            SettingsCard {
                SettingsChipGroupRow(title = "Criterio de orden") {
                    val chipColors = carpinchoFilterChipColors()
                    AppSortMode.entries.forEach { mode ->
                        FilterChip(
                            selected = state.sortMode == mode,
                            onClick = { onSelectSortMode(mode) },
                            colors = chipColors,
                            label = { Text(mode.label) }
                        )
                    }
                }
            }
        }

        item { SettingsSectionHeader("Dock persistente (${activeProfile.label})") }
        item {
            val activeDock = state.dockConfigFor(activeProfile)
            SettingsCard {
                SettingsSliderRow(
                    label = "Cantidad de apps en dock",
                    value = activeDock.maxSlots,
                    range = 1..12,
                    onValueChangeFinished = { onUpdateDock(activeDock.copy(maxSlots = it)) }
                )
                SettingsInsetDivider()
                SettingsSliderRow(
                    label = "Tamaño de íconos del dock",
                    value = activeDock.iconSizeDp,
                    range = 32..120,
                    unitSuffix = "dp",
                    onValueChange = { onUpdateDock(activeDock.copy(iconSizeDp = it)) }
                )
                SettingsInsetDivider()
                SettingsSliderRow(
                    label = "Padding superior del dock",
                    value = activeDock.paddingTopDp,
                    range = 0..48,
                    unitSuffix = "dp",
                    onValueChange = { onUpdateDock(activeDock.copy(paddingTopDp = it)) }
                )
                SettingsInsetDivider()
                SettingsSliderRow(
                    label = "Padding inferior del dock",
                    value = activeDock.paddingBottomDp,
                    range = 0..48,
                    unitSuffix = "dp",
                    onValueChange = { onUpdateDock(activeDock.copy(paddingBottomDp = it)) }
                )
                SettingsInsetDivider()
                SettingsSwitchRow(
                    title = "Mostrar etiquetas en el dock",
                    checked = activeDock.showLabels,
                    onCheckedChange = { onUpdateDock(activeDock.copy(showLabels = it)) }
                )
                SettingsInsetDivider()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Posición del dock",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "En Automático pasa al costado cuando la pantalla es apaisada",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val chipColors = carpinchoFilterChipColors()
                        ar.carpincho.launcher.domain.model.DockPosition.entries.forEach { pos ->
                            FilterChip(
                                selected = activeDock.position == pos,
                                onClick = { onUpdateDock(activeDock.copy(position = pos)) },
                                colors = chipColors,
                                label = { Text(pos.label, maxLines = 1) }
                            )
                        }
                    }
                }
                SettingsInsetDivider()
                SettingsSwitchRow(
                    title = "Píldora de búsqueda en el dock",
                    subtitle = "Muestra un acceso rápido al buscador arriba del dock",
                    checked = activeDock.showSearchPill,
                    onCheckedChange = { onUpdateDock(activeDock.copy(showSearchPill = it)) }
                )
            }
        }

        item { SettingsSectionHeader("Páginas (${state.pages.size})") }
        item {
            SettingsCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Administrar páginas",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "${state.pages.size} páginas en el escritorio",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Button(onClick = onAddPage) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Nueva página")
                    }
                }
                SettingsInsetDivider()
                SettingsSwitchRow(
                    title = "Páginas cíclicas (scroll infinito)",
                    checked = state.cyclicPages,
                    onCheckedChange = onUpdateCyclicPages
                )
                SettingsInsetDivider()
                val activeGrid = state.gridConfigFor(activeProfile)
                SettingsChipGroupRow(title = "Indicador de páginas") {
                    val chipColors = carpinchoFilterChipColors()
                    PageIndicatorStyle.entries.forEach { style ->
                        FilterChip(
                            selected = activeGrid.pageIndicatorStyle == style,
                            onClick = { onUpdatePageIndicatorStyle(style) },
                            colors = chipColors,
                            label = { Text(style.label) }
                        )
                    }
                }
                SettingsInsetDivider()
                SettingsChipGroupRow(title = "Al borrar una página") {
                    val chipColors = carpinchoFilterChipColors()
                    PageDeletionPolicy.entries.forEach { policy ->
                        FilterChip(
                            selected = deletionPolicy == policy,
                            onClick = { deletionPolicy = policy },
                            colors = chipColors,
                            label = { Text(policy.label) }
                        )
                    }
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
                            text = "Página ${idx + 1} (${page.items.size} elementos)",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                        Row {
                            IconButton(enabled = idx > 0, onClick = { onReorderPages(idx, idx - 1) }) {
                                Icon(Icons.Rounded.ArrowUpward, contentDescription = "Subir Página ${idx + 1}")
                            }
                            IconButton(enabled = idx < state.pages.lastIndex, onClick = { onReorderPages(idx, idx + 1) }) {
                                Icon(Icons.Rounded.ArrowDownward, contentDescription = "Bajar Página ${idx + 1}")
                            }
                            IconButton(
                                enabled = state.pages.size > 1,
                                onClick = { onDeletePage(page.id, deletionPolicy) }
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Eliminar Página ${idx + 1}")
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
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 28.dp)
    ) {
        item { SettingsSectionHeader("Colores y tema") }
        item {
            SettingsCard {
                SettingsChipGroupRow(title = "Tema") {
                    val chipColors = carpinchoFilterChipColors()
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = appearance.themeMode == mode,
                            onClick = { onUpdateAppearance(appearance.copy(themeMode = mode)) },
                            colors = chipColors,
                            label = { Text(mode.label) }
                        )
                    }
                }
                SettingsInsetDivider()
                SettingsChipGroupRow(title = "Paleta de color") {
                    val chipColors = carpinchoFilterChipColors()
                    AccentPalette.entries.forEach { palette ->
                        FilterChip(
                            selected = appearance.accentPalette == palette,
                            onClick = { onUpdateAppearance(appearance.copy(accentPalette = palette)) },
                            colors = chipColors,
                            label = { Text(palette.label) }
                        )
                    }
                }
                SettingsInsetDivider()
                SettingsChipGroupRow(
                    title = "Orientación de pantalla",
                    subtitle = "Elegí si querés permitir rotación o fijar vertical u horizontal"
                ) {
                    val chipColors = carpinchoFilterChipColors()
                    ar.carpincho.launcher.domain.model.ScreenOrientationMode.entries.forEach { mode ->
                        FilterChip(
                            selected = appearance.orientationMode == mode,
                            onClick = { onUpdateAppearance(appearance.copy(orientationMode = mode)) },
                            colors = chipColors,
                            label = { Text(mode.label) }
                        )
                    }
                }
            }
        }

        item { SettingsSectionHeader("Íconos") }
        item {
            SettingsCard {
                SettingsChipGroupRow(title = "Forma uniforme de íconos") {
                    val chipColors = carpinchoFilterChipColors()
                    IconShape.entries.forEach { shape ->
                        FilterChip(
                            selected = appearance.iconShape == shape,
                            onClick = { onUpdateAppearance(appearance.copy(iconShape = shape)) },
                            colors = chipColors,
                            label = { Text(shape.label) }
                        )
                    }
                }
                SettingsInsetDivider()
                SettingsSwitchRow(
                    title = "Íconos temáticos",
                    subtitle = "Tiñe los íconos compatibles con la paleta activa",
                    checked = appearance.useThemedIcons,
                    onCheckedChange = { onUpdateAppearance(appearance.copy(useThemedIcons = it)) }
                )
            }
        }

        item { SettingsSectionHeader("Superficies glass (Dock, carpetas y widgets)") }
        item {
            SettingsCard {
                GlassSurfacePreviewCard(appearance = appearance)
                SettingsInsetDivider()
                SettingsChipGroupRow(
                    title = "Estilo de superficie",
                    subtitle = "Elegí entre estilo clásico, vidrio esmerilado o cristal líquido"
                ) {
                    val chipColors = carpinchoFilterChipColors()
                    SurfaceStyle.entries.forEach { style ->
                        FilterChip(
                            selected = appearance.surfaceStyle == style,
                            onClick = {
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
                            },
                            colors = chipColors,
                            label = { Text(style.label) }
                        )
                    }
                }
                SettingsInsetDivider()
                SettingsSliderRow(
                    label = "Opacidad del dock",
                    value = appearance.dockOpacityPercent,
                    range = 0..100,
                    unitSuffix = "%",
                    onValueChange = { onUpdateAppearance(appearance.copy(dockOpacityPercent = it)) }
                )
                SettingsInsetDivider()
                SettingsSliderRow(
                    label = "Opacidad de carpetas",
                    value = appearance.folderOpacityPercent,
                    range = 20..100,
                    unitSuffix = "%",
                    onValueChange = { onUpdateAppearance(appearance.copy(folderOpacityPercent = it)) }
                )
                SettingsInsetDivider()
                SettingsSliderRow(
                    label = "Opacidad de widgets",
                    value = appearance.widgetOpacityPercent,
                    range = 20..100,
                    unitSuffix = "%",
                    onValueChange = { onUpdateAppearance(appearance.copy(widgetOpacityPercent = it)) }
                )
                if (appearance.surfaceStyle != SurfaceStyle.STANDARD) {
                    SettingsInsetDivider()
                    SettingsSliderRow(
                        label = "Desenfoque glass",
                        value = appearance.glassBlurDp,
                        range = 0..32,
                        unitSuffix = "dp",
                        onValueChange = { onUpdateAppearance(appearance.copy(glassBlurDp = it)) }
                    )
                    SettingsInsetDivider()
                    SettingsSwitchRow(
                        title = "Reducir efectos de vidrio",
                        subtitle = "Desactiva desenfoque en vivo y refracción para mayor fluidez y contraste",
                        checked = appearance.reduceGlassEffects,
                        onCheckedChange = { onUpdateAppearance(appearance.copy(reduceGlassEffects = it)) }
                    )
                }
            }
        }
    }
}

@Composable
private fun GlassSurfacePreviewCard(appearance: AppearanceConfig) {
    val previewBackdropLayer = rememberGraphicsLayer()
    val previewOriginState = remember { mutableStateOf(Offset.Zero) }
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
                    if (previewOriginState.value != next) {
                        previewOriginState.value = next
                    }
                }
                .drawWithContent {
                    previewBackdropLayer.record {
                        this@drawWithContent.drawContent()
                    }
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
        val previewReducedGlass = LocalReducedGlassEffects.current
        Box(modifier = Modifier.padding(14.dp)) {
            CompositionLocalProvider(
                LocalGlassBackdropLayer provides if (previewReducedGlass) null else previewBackdropLayer,
                LocalGlassBackdropOrigin provides { previewOriginState.value },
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
                                text = appearance.surfaceStyle.label,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Dock ${appearance.dockOpacityPercent}% · Carpetas ${appearance.folderOpacityPercent}% · Widgets ${appearance.widgetOpacityPercent}%",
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

/**
 * Formatea una vista previa de ejemplo para el patrón SimpleDateFormat o null si es inválido.
 */
fun formatDatePatternPreview(
    pattern: String,
    nowMs: Long = System.currentTimeMillis()
): String? {
    if (!ar.carpincho.launcher.domain.model.isSupportedDateFormatPattern(pattern)) return null
    val normalized = ar.carpincho.launcher.domain.model.normalizeDateFormatPattern(pattern)
    if (normalized.isEmpty()) return null
    return runCatching {
        SimpleDateFormat(normalized, Locale.forLanguageTag("es-AR")).format(Date(nowMs))
    }.getOrNull()
}

/**
 * Resume el área resuelta por wttr.in o el estado de consulta para mostrarlo en vivo en Ajustes.
 */
fun formatWttrAreaFeedback(weather: WeatherState): String = when (weather.status) {
    WeatherStatus.LOADING -> "Consultando ubicación en wttr.in..."
    WeatherStatus.ERROR -> weather.errorMessage?.takeIf { it.isNotBlank() }
        ?: "No se pudo consultar wttr.in"
    WeatherStatus.READY -> {
        val location = weather.areaLabel.ifBlank { weather.city }.trim().ifBlank { "Ubicación actual" }
        val summary = listOfNotNull(
            weather.temp.takeIf { it.isNotBlank() && it != "--°" },
            weather.description.takeIf { it.isNotBlank() }
        ).joinToString(", ")
        if (summary.isNotEmpty()) "$location · $summary" else location
    }
}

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

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 28.dp)
    ) {
        item { SettingsSectionHeader("Ubicación y fecha") }
        item {
            SettingsCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = cityDraft,
                        onValueChange = { cityDraft = it },
                        label = { Text("Ciudad para wttr.in (vacío = automática)") },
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
                                    Icon(Icons.Rounded.Close, contentDescription = "Usar ubicación automática")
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
                                    text = "Área detectada por wttr.in",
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

                    OutlinedTextField(
                        value = dateDraft,
                        onValueChange = { dateDraft = it },
                        label = { Text("""Formato de fecha (ej. dd "de" MMM o dd/MM/yyyy)""") },
                        isError = !datePatternValid,
                        supportingText = {
                            if (!datePatternValid) {
                                Text("Patrón de fecha inválido para SimpleDateFormat")
                            } else {
                                val effectivePreview = datePreview ?: formatDatePatternPreview("EEE d MMM").orEmpty()
                                Text("Vista previa: $effectivePreview")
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

        item { SettingsSectionHeader("Unidades y presentación") }
        item {
            SettingsCard {
                SettingsSwitchRow(
                    title = "Usar Fahrenheit (°F)",
                    checked = weatherConfig.useFahrenheit,
                    onCheckedChange = { onUpdateWeather(weatherConfig.copy(useFahrenheit = it)) }
                )
                SettingsInsetDivider()
                SettingsSwitchRow(
                    title = "Formato de 24 horas",
                    checked = weatherConfig.use24HourFormat,
                    onCheckedChange = { onUpdateWeather(weatherConfig.copy(use24HourFormat = it)) }
                )
                SettingsInsetDivider()
                SettingsSwitchRow(
                    title = "Mostrar mín/máx en el widget",
                    checked = weatherConfig.showForecast,
                    onCheckedChange = { onUpdateWeather(weatherConfig.copy(showForecast = it)) }
                )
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
                        text = "Apps ocultas bloqueadas",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Confirmá tu identidad con el bloqueo de tu teléfono (huella, rostro, PIN o patrón) para ver esta sección.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = onRequestDeviceUnlock,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Desbloquear")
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

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 28.dp)
    ) {
        item { SettingsSectionHeader("Seguridad del dispositivo") }
        item {
            SettingsCard {
                SettingsSwitchRow(
                    title = "Proteger con seguridad del dispositivo",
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

        if (sortedPackages.isEmpty()) {
            item {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    CarpinchoEmptyStateCard(
                        kind = EmptyStateKind.EMPTY_COLLECTION,
                        title = "Sin aplicaciones ocultas",
                        description = "Mantené presionada cualquier app en tu pantalla o buscador para ocultarla de la vista."
                    )
                }
            }
            return@LazyColumn
        }

        item { SettingsSectionHeader("Apps ocultas (abrí o volvé a mostrar)") }
        item {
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
                                        contentDescription = "Abrir $displayName",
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
                                    contentDescription = "Mostrar $displayName",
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
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 28.dp)
    ) {
        item { SettingsSectionHeader("Gestos en la pantalla de inicio") }
        item {
            SettingsCard {
                SettingsChipGroupRow(
                    title = "Deslizar hacia abajo",
                    subtitle = "Acción al deslizar un dedo hacia abajo en el escritorio"
                ) {
                    val chipColors = carpinchoFilterChipColors()
                    availableActions.forEach { action ->
                        FilterChip(
                            selected = gestures.swipeDown == action,
                            onClick = { onUpdateGestures(gestures.copy(swipeDown = action)) },
                            colors = chipColors,
                            label = { Text(action.label) }
                        )
                    }
                }
                SettingsInsetDivider()
                SettingsChipGroupRow(
                    title = "Deslizar hacia arriba",
                    subtitle = "Acción al deslizar un dedo hacia arriba en el escritorio"
                ) {
                    val chipColors = carpinchoFilterChipColors()
                    availableActions.forEach { action ->
                        FilterChip(
                            selected = gestures.swipeUp == action,
                            onClick = { onUpdateGestures(gestures.copy(swipeUp = action)) },
                            colors = chipColors,
                            label = { Text(action.label) }
                        )
                    }
                }
                SettingsInsetDivider()
                SettingsChipGroupRow(
                    title = "Doble toque",
                    subtitle = "Acción al tocar dos veces un espacio libre del escritorio"
                ) {
                    val chipColors = carpinchoFilterChipColors()
                    availableActions.forEach { action ->
                        FilterChip(
                            selected = gestures.doubleTap == action,
                            onClick = { onUpdateGestures(gestures.copy(doubleTap = action)) },
                            colors = chipColors,
                            label = { Text(action.label) }
                        )
                    }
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
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 28.dp)
    ) {
        item { SettingsSectionHeader("Registro de uso y buscador") }
        item {
            SettingsCard {
                SettingsSwitchRow(
                    title = "Registrar apps recientes y más usadas",
                    subtitle = "Alimenta la fila de recientes en el buscador y el orden automático por Más usadas",
                    checked = trackAppUsageStats,
                    onCheckedChange = onToggleTracking
                )
            }
        }

        item { SettingsSectionHeader("Datos almacenados localmente") }
        item {
            SettingsCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "$recentCount apps recientes • $launchCountEntries apps con contador de apertura",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "Estos datos solo se guardan en este teléfono para agilizar tus búsquedas.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(
                        enabled = recentCount > 0 || launchCountEntries > 0,
                        onClick = onClearHistoryAndStats
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Limpiar historial y estadísticas")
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
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 28.dp)
    ) {
        item { SettingsSectionHeader("Acciones de respaldo") }
        item {
            SettingsCard {
                SettingsActionRow(
                    icon = Icons.Rounded.Upload,
                    title = "Exportar layout",
                    subtitle = "Guardá tus páginas, carpetas, dock, gestos y apariencia en un JSON",
                    onClick = onExportLayout
                )
                SettingsInsetDivider(startIndent = 72.dp)
                SettingsActionRow(
                    icon = Icons.Rounded.Download,
                    title = "Importar layout",
                    subtitle = "Restaurá tu diseño desde un archivo JSON",
                    onClick = onImportLayout
                )
            }
        }

        item { SettingsSectionHeader("Detalles del archivo") }
        item {
            SettingsCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Qué se exporta",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "Se incluyen páginas, carpetas, dock, cuadrículas por perfil, gestos, apariencia y apps ocultas. Las API keys, fotos locales y la protección del dispositivo permanecen solo en este teléfono.",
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

    LazyColumn(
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
                        text = "Tu pantalla de inicio, liviana y bien nuestra",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        item { SettingsSectionHeader("Detalles de la aplicación") }
        item {
            SettingsCard {
                if (versionName.isNotBlank()) {
                    AboutInfoRow(
                        label = "Versión",
                        value = versionName
                    )
                    SettingsInsetDivider()
                }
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
                            text = "Licencia",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "MIT License",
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
                SettingsInsetDivider()
                AboutInfoRow(
                    label = "Autor",
                    value = "keze87"
                )
            }
        }

        item { SettingsSectionHeader("Atribuciones") }
        item {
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

    if (showLicenseDialog) {
        AlertDialog(
            onDismissRequest = { showLicenseDialog = false },
            title = { Text("Licencia MIT") },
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
                    Text("Cerrar")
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
