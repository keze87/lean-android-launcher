/**
 * Qué hace: Barra superior del modo edición adaptable a teléfonos (dos filas) y tablets (fila única).
 * Cómo se usa: Mostrar dentro de AnimatedVisibility en LauncherRoot cuando isEditMode es verdadero.
 */
package ar.carpincho.launcher.ui.home

import androidx.compose.ui.res.stringResource
import ar.carpincho.launcher.R

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import ar.carpincho.launcher.ui.components.Icons
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ar.carpincho.launcher.domain.model.AppSortMode
import ar.carpincho.launcher.domain.model.AppearanceConfig
import ar.carpincho.launcher.domain.model.SurfaceStyle
import ar.carpincho.launcher.ui.components.GlassSurfaceContainer

data class EditModeTopBarSpec(
    val showAllActionLabels: Boolean,
    val useTwoRowLayout: Boolean,
    val iconButtonSizeDp: Int,
    val iconSizeDp: Int,
    val buttonIconSizeDp: Int,
    val itemSpacingDp: Int,
    val singleRowCompactActions: Boolean = false
)

/**
 * Calcula tamaños de íconos, disposición en 1 o 2 filas y visibilidad de etiquetas de la barra de edición según el ancho disponible.
 */
fun computeEditModeTopBarSpec(availableWidthDp: Float): EditModeTopBarSpec {
    val isTablet = availableWidthDp >= 600f
    return if (isTablet) {
        EditModeTopBarSpec(
            showAllActionLabels = true,
            useTwoRowLayout = false,
            iconButtonSizeDp = 48,
            iconSizeDp = 22,
            buttonIconSizeDp = 20,
            itemSpacingDp = 8,
            singleRowCompactActions = false
        )
    } else {
        EditModeTopBarSpec(
            showAllActionLabels = false,
            useTwoRowLayout = true,
            iconButtonSizeDp = 48,
            iconSizeDp = 22,
            buttonIconSizeDp = 18,
            itemSpacingDp = 4,
            singleRowCompactActions = true
        )
    }
}

@Composable
fun EditModeTopBar(
    availableWidthDp: Float,
    sortMode: AppSortMode,
    onAddWidget: () -> Unit,
    onAddApp: () -> Unit,
    onSearch: () -> Unit,
    onToggleSort: () -> Unit,
    onWallpapers: () -> Unit,
    onSettings: () -> Unit,
    onDone: () -> Unit,
    appearance: AppearanceConfig = AppearanceConfig()
) {
    val spec = remember(availableWidthDp) { computeEditModeTopBarSpec(availableWidthDp) }
    val isAutoSortActive = sortMode != AppSortMode.MANUAL
    val sortDescription = if (isAutoSortActive) {
        "Orden automático (${sortMode.label})"
    } else {
        "Activar orden automático"
    }

    val barShape = RoundedCornerShape(22.dp)
    val barModifier = Modifier
        .widthIn(max = 860.dp)
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 4.dp)
    val barContent: @Composable () -> Unit = {
        if (spec.useTwoRowLayout) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.edit_mode_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Button(
                        onClick = onDone,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier.heightIn(min = 34.dp)
                    ) {
                        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.action_done), fontSize = 13.sp, maxLines = 1, softWrap = false)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    EditBarCompactTile(
                        icon = Icons.Rounded.Widgets,
                        label = stringResource(R.string.edit_action_widget),
                        highlighted = false,
                        modifier = Modifier.weight(1f),
                        onClick = onAddWidget
                    )
                    EditBarCompactTile(
                        icon = Icons.Rounded.Add,
                        label = stringResource(R.string.edit_action_app),
                        highlighted = false,
                        modifier = Modifier.weight(1f),
                        onClick = onAddApp
                    )
                    EditBarCompactTile(
                        icon = Icons.Rounded.Search,
                        label = stringResource(R.string.edit_action_search),
                        highlighted = false,
                        modifier = Modifier.weight(1f),
                        onClick = onSearch
                    )
                    EditBarCompactTile(
                        icon = Icons.Rounded.SortByAlpha,
                        label = stringResource(R.string.edit_action_order),
                        highlighted = isAutoSortActive,
                        modifier = Modifier.weight(1f),
                        onClick = onToggleSort
                    )
                    EditBarCompactTile(
                        icon = Icons.Rounded.Wallpaper,
                        label = stringResource(R.string.edit_action_wallpapers),
                        highlighted = false,
                        modifier = Modifier.weight(1f),
                        onClick = onWallpapers
                    )
                    EditBarCompactTile(
                        icon = Icons.Rounded.Settings,
                        label = stringResource(R.string.edit_action_settings),
                        highlighted = false,
                        modifier = Modifier.weight(1f),
                        onClick = onSettings
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(spec.itemSpacingDp.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledTonalButton(
                        onClick = onAddWidget,
                        contentPadding = PaddingValues(horizontal = 14.dp)
                    ) {
                        Icon(Icons.Rounded.Widgets, contentDescription = null, modifier = Modifier.size(spec.buttonIconSizeDp.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.edit_action_widget), maxLines = 1, softWrap = false)
                    }
                    FilledTonalButton(
                        onClick = onAddApp,
                        contentPadding = PaddingValues(horizontal = 14.dp)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(spec.buttonIconSizeDp.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.edit_action_app), maxLines = 1, softWrap = false)
                    }
                    EditBarActionButton(
                        icon = Icons.Rounded.Search,
                        label = stringResource(R.string.edit_action_search),
                        contentDescription = stringResource(R.string.edit_action_search_apps),
                        showLabel = spec.showAllActionLabels,
                        highlighted = false,
                        iconButtonSizeDp = spec.iconButtonSizeDp,
                        iconSizeDp = spec.iconSizeDp,
                        buttonIconSizeDp = spec.buttonIconSizeDp,
                        onClick = onSearch
                    )
                    EditBarActionButton(
                        icon = Icons.Rounded.SortByAlpha,
                        label = if (isAutoSortActive) "Auto (${sortMode.label})" else "Ordenar",
                        contentDescription = sortDescription,
                        showLabel = spec.showAllActionLabels,
                        highlighted = isAutoSortActive,
                        iconButtonSizeDp = spec.iconButtonSizeDp,
                        iconSizeDp = spec.iconSizeDp,
                        buttonIconSizeDp = spec.buttonIconSizeDp,
                        onClick = onToggleSort
                    )
                    EditBarActionButton(
                        icon = Icons.Rounded.Wallpaper,
                        label = stringResource(R.string.edit_action_wallpapers),
                        contentDescription = stringResource(R.string.edit_action_wallpapers),
                        showLabel = spec.showAllActionLabels,
                        highlighted = false,
                        iconButtonSizeDp = spec.iconButtonSizeDp,
                        iconSizeDp = spec.iconSizeDp,
                        buttonIconSizeDp = spec.buttonIconSizeDp,
                        onClick = onWallpapers
                    )
                    EditBarActionButton(
                        icon = Icons.Rounded.Settings,
                        label = stringResource(R.string.edit_action_settings),
                        contentDescription = stringResource(R.string.edit_action_settings),
                        showLabel = spec.showAllActionLabels,
                        highlighted = false,
                        iconButtonSizeDp = spec.iconButtonSizeDp,
                        iconSizeDp = spec.iconSizeDp,
                        buttonIconSizeDp = spec.buttonIconSizeDp,
                        onClick = onSettings
                    )
                }
                Button(
                    onClick = onDone,
                    contentPadding = PaddingValues(horizontal = 16.dp)
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(spec.buttonIconSizeDp.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.action_done), maxLines = 1, softWrap = false)
                }
            }
        }
    }

    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        if (appearance.surfaceStyle == SurfaceStyle.STANDARD) {
            Surface(
                shape = barShape,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                tonalElevation = 6.dp,
                modifier = barModifier
            ) {
                barContent()
            }
        } else {
            GlassSurfaceContainer(
                appearance = appearance,
                opacityPercent = appearance.folderOpacityPercent,
                shape = barShape,
                tonalElevation = 6.dp,
                shadowElevation = 8.dp,
                modifier = barModifier
            ) {
                barContent()
            }
        }
    }
}

@Composable
private fun EditBarCompactTile(
    icon: ImageVector,
    label: String,
    highlighted: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (highlighted) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        contentColor = if (highlighted) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        modifier = modifier.heightIn(min = 48.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 2.dp, vertical = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                fontSize = 10.sp,
                lineHeight = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun EditBarActionButton(
    icon: ImageVector,
    label: String,
    contentDescription: String,
    showLabel: Boolean,
    highlighted: Boolean,
    iconButtonSizeDp: Int,
    iconSizeDp: Int,
    buttonIconSizeDp: Int,
    onClick: () -> Unit
) {
    if (showLabel) {
        FilledTonalButton(
            onClick = onClick,
            colors = if (highlighted) {
                ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            } else {
                ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface
                )
            },
            contentPadding = PaddingValues(horizontal = 14.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(buttonIconSizeDp.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(label, maxLines = 1, softWrap = false)
        }
    } else {
        IconButton(
            onClick = onClick,
            colors = IconButtonDefaults.iconButtonColors(
                containerColor = if (highlighted) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    Color.Transparent
                },
                contentColor = if (highlighted) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                }
            ),
            modifier = Modifier.size(iconButtonSizeDp.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                modifier = Modifier.size(iconSizeDp.dp)
            )
        }
    }
}
