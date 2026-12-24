/**
 * Qué hace: Selector de widgets nativos agrupados por app con previews, rango de tamaños, elección de página y widget wttr.in.
 * Cómo se usa: Abrir desde la barra de modo edición en LauncherRoot.
 */
package ar.carpincho.launcher.ui.widgets

import androidx.compose.ui.res.stringResource
import ar.carpincho.launcher.R

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import ar.carpincho.launcher.ui.components.Icons
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ar.carpincho.launcher.domain.model.AppearanceConfig
import ar.carpincho.launcher.ui.components.CarpinchoEmptyStateCard
import ar.carpincho.launcher.domain.model.defaultWeatherClockSpanFor
import ar.carpincho.launcher.ui.components.EmptyStateKind
import ar.carpincho.launcher.ui.components.LauncherGlassDialogOverlay
import ar.carpincho.launcher.ui.theme.carpinchoFilterChipColors
import ar.carpincho.launcher.widgets.WidgetAppGroup
import ar.carpincho.launcher.widgets.WidgetProviderOption
import kotlinx.collections.immutable.toImmutableList
import kotlin.math.roundToInt

internal const val WIDGET_PICKER_SEARCH_PLACEHOLDER = "Filtrar widgets..."

data class WidgetPickerLayoutSpec(
    val sheetMaxWidthDp: Int,
    val listMaxHeightDp: Int,
    val gridColumns: Int
)

/**
 * Calcula ancho máximo del sheet, alto máximo de la lista y cantidad de columnas para que el selector sea cómodo en tablets.
 */
fun computeWidgetPickerLayoutSpec(
    screenWidthDp: Float,
    screenHeightDp: Float
): WidgetPickerLayoutSpec {
    val safeW = screenWidthDp.coerceAtLeast(320f)
    val safeH = screenHeightDp.coerceAtLeast(480f)
    val isTablet = safeW >= 600f
    return WidgetPickerLayoutSpec(
        sheetMaxWidthDp = if (isTablet) {
            (safeW * 0.84f).roundToInt().coerceIn(640, 960)
        } else {
            640
        },
        listMaxHeightDp = if (isTablet) {
            (safeH * 0.66f).roundToInt().coerceIn(380, 720)
        } else {
            (safeH * 0.58f).roundToInt().coerceIn(280, 520)
        },
        gridColumns = if (safeW >= 720f) 2 else 1
    )
}

@Composable
fun WidgetPickerSheet(
    onLoadProviders: suspend (gridCols: Int, gridRows: Int, cellWidthDp: Float, cellHeightDp: Float) -> List<WidgetAppGroup>,
    onLoadPreview: suspend (providerComponent: String) -> ImageBitmap?,
    gridCols: Int,
    gridRows: Int,
    cellWidthDp: Float = 82f,
    cellHeightDp: Float = 96f,
    pageCount: Int,
    currentPageIndex: Int,
    onAddNativeWidget: (WidgetProviderOption, Int, Int, Int) -> Unit,
    onAddBuiltInWeatherWidget: (Int) -> Unit,
    onDismiss: () -> Unit,
    appearance: AppearanceConfig = AppearanceConfig()
) {
    var groups by remember { mutableStateOf<List<WidgetAppGroup>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var filterQuery by remember { mutableStateOf("") }
    var selectedOption by remember { mutableStateOf<WidgetProviderOption?>(null) }
    var selectedPageIndex by remember(currentPageIndex) { mutableIntStateOf(currentPageIndex) }

    LaunchedEffect(gridCols, gridRows, cellWidthDp, cellHeightDp) {
        isLoading = true
        groups = onLoadProviders(
            gridCols,
            gridRows,
            cellWidthDp.coerceAtLeast(48f),
            cellHeightDp.coerceAtLeast(48f)
        )
        isLoading = false
    }

    val showBuiltInWeather = remember(filterQuery) {
        val q = filterQuery.trim().lowercase()
        q.isEmpty() || "reloj".contains(q) || "clima".contains(q) || "fecha".contains(q) || "wttr".contains(q) || "carpincho".contains(q)
    }

    val filteredGroups = remember(groups, filterQuery) {
        val q = filterQuery.trim().lowercase()
        if (q.isEmpty()) groups
        else groups.mapNotNull { group ->
            val matching = group.widgets.filter {
                it.widgetLabel.lowercase().contains(q) || group.appLabel.lowercase().contains(q)
            }
            if (matching.isEmpty()) null else group.copy(widgets = matching.toImmutableList())
        }
    }

    val density = LocalDensity.current
    val containerSize = LocalWindowInfo.current.containerSize
    val screenWidthDp = with(density) { containerSize.width.toDp().value }
    val screenHeightDp = with(density) { containerSize.height.toDp().value }
    val layoutSpec = remember(screenWidthDp, screenHeightDp) {
        computeWidgetPickerLayoutSpec(
            screenWidthDp = screenWidthDp,
            screenHeightDp = screenHeightDp
        )
    }
    val gridState = rememberLazyGridState()
    LauncherGlassDialogOverlay(
        appearance = appearance,
        onDismiss = onDismiss,
        maxWidthDp = layoutSpec.sheetMaxWidthDp.dp,
        maxHeightDp = (screenHeightDp * 0.88f).coerceAtLeast(360f).dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(R.string.widget_picker_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.widget_picker_close_desc)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Selector rápido de página destino
            if (pageCount > 1) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.widget_picker_page_label), style = MaterialTheme.typography.labelLarge)
                    val chipColors = carpinchoFilterChipColors()
                    repeat(pageCount) { idx ->
                        FilterChip(
                            selected = selectedPageIndex == idx,
                            onClick = { selectedPageIndex = idx },
                            colors = chipColors,
                            label = { Text("${idx + 1}") }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
            }

            OutlinedTextField(
                value = filterQuery,
                onValueChange = { filterQuery = it },
                placeholder = { Text(WIDGET_PICKER_SEARCH_PLACEHOLDER) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (filterQuery.isNotEmpty()) {
                        IconButton(onClick = { filterQuery = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.widget_picker_clear_filter_desc))
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(12.dp))

            if (isLoading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            } else {
                val fullSpan = GridItemSpan(layoutSpec.gridColumns)
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Fixed(layoutSpec.gridColumns),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 240.dp, max = layoutSpec.listMaxHeightDp.dp)
                ) {
                    if (showBuiltInWeather) {
                        item(key = "builtin_weather_clock", span = { fullSpan }) {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onAddBuiltInWeatherWidget(selectedPageIndex)
                                        onDismiss()
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.WbSunny,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(32.dp)
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = stringResource(R.string.widget_picker_builtin_title),
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                        val (weatherCols, weatherRows) = defaultWeatherClockSpanFor(gridCols)
                                        Text(
                                            text = stringResource(R.string.widget_picker_builtin_subtitle, weatherCols, weatherRows),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (!showBuiltInWeather && filteredGroups.isEmpty()) {
                        item(key = "empty_widgets", span = { fullSpan }) {
                            CarpinchoEmptyStateCard(
                                kind = EmptyStateKind.MISSING_WIDGET,
                                title = stringResource(R.string.widget_picker_empty_title),
                                description = if (filterQuery.isBlank()) {
                                    "No hay proveedores de widgets disponibles en este dispositivo."
                                } else {
                                    "No hay widgets que coincidan con \"$filterQuery\"."
                                }
                            )
                        }
                    }

                    filteredGroups.forEach { group ->
                        item(key = "header_${group.packageName}", span = { fullSpan }) {
                            Text(
                                text = group.appLabel,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 6.dp)
                            )
                        }
                        items(
                            items = group.widgets,
                            key = { it.providerComponent }
                        ) { option ->
                            WidgetOptionCard(
                                option = option,
                                onLoadPreview = onLoadPreview,
                                onClick = { selectedOption = option }
                            )
                        }
                        item(key = "divider_${group.packageName}", span = { fullSpan }) {
                            HorizontalDivider(modifier = Modifier.padding(top = 2.dp))
                        }
                    }
                }
            }
        }
    }

    selectedOption?.let { option ->
        var chosenCols by remember(option) {
            mutableIntStateOf(option.defaultColSpan.coerceIn(option.minColSpan, option.maxColSpan))
        }
        var chosenRows by remember(option) {
            mutableIntStateOf(option.defaultRowSpan.coerceIn(option.minRowSpan, option.maxRowSpan))
        }

        AlertDialog(
            onDismissRequest = { selectedOption = null },
            title = { Text(option.widgetLabel) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(
                            R.string.widget_picker_range_info,
                            option.appLabel,
                            option.minColSpan,
                            option.minRowSpan,
                            option.maxColSpan,
                            option.maxRowSpan
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.widget_picker_columns, chosenCols))
                        Row {
                            IconButton(
                                enabled = chosenCols > option.minColSpan,
                                onClick = { chosenCols-- }
                            ) { Icon(Icons.Rounded.Remove, "Menos columnas") }
                            IconButton(
                                enabled = chosenCols < option.maxColSpan,
                                onClick = { chosenCols++ }
                            ) { Icon(Icons.Rounded.Add, "Más columnas") }
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.widget_picker_rows, chosenRows))
                        Row {
                            IconButton(
                                enabled = chosenRows > option.minRowSpan,
                                onClick = { chosenRows-- }
                            ) { Icon(Icons.Rounded.Remove, "Menos filas") }
                            IconButton(
                                enabled = chosenRows < option.maxRowSpan,
                                onClick = { chosenRows++ }
                            ) { Icon(Icons.Rounded.Add, "Más filas") }
                        }
                    }
                    if (option.needsConfiguration) {
                        Text(
                            text = stringResource(R.string.widget_picker_config_notice),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onAddNativeWidget(option, chosenCols, chosenRows, selectedPageIndex)
                        selectedOption = null
                        onDismiss()
                    }
                ) {
                    Text(stringResource(R.string.widget_picker_place))
                }
            },
            dismissButton = {
                TextButton(onClick = { selectedOption = null }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }
}

@Composable
private fun WidgetOptionCard(
    option: WidgetProviderOption,
    onLoadPreview: suspend (providerComponent: String) -> ImageBitmap?,
    onClick: () -> Unit
) {
    var preview by remember(option.providerComponent) { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(option.providerComponent) {
        preview = onLoadPreview(option.providerComponent)
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(width = 88.dp, height = 64.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surface),
                contentAlignment = Alignment.Center
            ) {
                val bmp = preview
                if (bmp != null) {
                    Image(
                        bitmap = bmp,
                        contentDescription = option.widgetLabel,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.padding(4.dp)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Widgets,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = option.widgetLabel,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = stringResource(
                        R.string.widget_picker_suggested_size,
                        option.defaultColSpan,
                        option.defaultRowSpan,
                        option.minColSpan,
                        option.minRowSpan,
                        option.maxColSpan,
                        option.maxRowSpan
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
