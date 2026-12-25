/**
 * Qué hace: Componentes de interfaz para Ajustes (encabezado colapsable grande, tarjetas agrupadas de 26dp, badges redondeados y filas interactivas).
 * Cómo se usa: Consumido por SettingsActivity, SettingsSections y WallpaperSettingsSection.
 */
package ar.carpincho.launcher.ui.settings

import androidx.compose.ui.res.stringResource
import ar.carpincho.launcher.R
import ar.carpincho.launcher.domain.model.WindowSpec
import ar.carpincho.launcher.ui.components.LocalWindowSpec

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.RadioButton
import androidx.compose.material3.TextButton
import androidx.compose.foundation.shape.RoundedCornerShape
import ar.carpincho.launcher.ui.components.Icons
import ar.carpincho.launcher.ui.components.LocalReducedMotion
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.selected as selectedSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * Tokens de diseño compartidos para unificar espaciado, radios, cotas de ancho y accesibilidad en Ajustes.
 */
object SettingsTokens {
    val PageHorizontalPadding = 16.dp
    val ExpandedPageHorizontalPadding = 24.dp
    val SectionSpacing = 20.dp
    val CardRadius = 24.dp
    val RowRadius = 16.dp
    val IconBadgeRadius = 14.dp
    val MinTouchTarget = 48.dp
    val CompactMaxContentWidth = 720.dp
    val ExpandedDetailMaxWidth = 760.dp
    val SidebarWidth = 320.dp
    const val TwoPaneBreakpointDp = WindowSpec.EXPANDED_WIDTH_MIN_DP
    const val TwoPaneMinHeightDp = WindowSpec.COMPACT_HEIGHT_MAX_DP
}

/**
 * Usa diseño de dos paneles en Ajustes cuando el ancho es expandido o en foldable libro (>= 600dp con bisagra vertical),
 * siempre que la altura no sea compacta.
 */
fun shouldUseSettingsTwoPane(windowSpec: WindowSpec): Boolean {
    if (windowSpec.heightDp < SettingsTokens.TwoPaneMinHeightDp) return false
    if (windowSpec.widthDp >= SettingsTokens.TwoPaneBreakpointDp) return true
    return windowSpec.hasVerticalFold && windowSpec.widthDp >= 600
}

/**
 * Habilita el encabezado colapsable grande estilo One UI solo cuando la altura de ventana no es compacta.
 */
fun shouldUseLargeSettingsHeader(windowHeightDp: Int): Boolean = windowHeightDp >= 480

/**
 * Resuelve el margen horizontal exterior de tarjetas de Ajustes: 16dp en compacto y 24dp en pantallas expandidas.
 */
fun resolveSettingsHorizontalPaddingDp(windowWidthDp: Int): Int =
    if (windowWidthDp >= 600) 24 else 16

/**
 * Resuelve los colores de fondo (canvas) y de tarjetas agrupadas de Ajustes
 * manteniendo contraste claro entre tarjetas y fondo en todas las paletas.
 */
@Composable
fun rememberSettingsSurfacePalette(): SettingsSurfacePalette {
    val scheme = MaterialTheme.colorScheme
    val isDark = scheme.background.luminance() < 0.5f
    val canvasColor = if (isDark) {
        scheme.background
    } else {
        if (scheme.surfaceVariant != scheme.background) scheme.surfaceVariant else scheme.surfaceContainerLow
    }
    val cardColor = if (isDark) {
        if (scheme.surface != scheme.background) scheme.surface else scheme.surfaceContainerHigh
    } else {
        scheme.surface
    }
    return SettingsSurfacePalette(canvas = canvasColor, card = cardColor)
}

data class SettingsSurfacePalette(
    val canvas: Color,
    val card: Color
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScaffold(
    title: String,
    subtitle: String? = null,
    snackbarHostState: SnackbarHostState,
    onNavigateBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable (Modifier) -> Unit
) {
    val palette = rememberSettingsSurfacePalette()
    val windowHeightDp = LocalWindowSpec.current?.heightDp ?: LocalConfiguration.current.screenHeightDp
    val useLargeHeader = shouldUseLargeSettingsHeader(windowHeightDp)
    val scrollBehavior = if (useLargeHeader) {
        TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    } else {
        TopAppBarDefaults.pinnedScrollBehavior()
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = palette.canvas,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            if (useLargeHeader) {
                LargeTopAppBar(
                    title = {
                        Column {
                            Text(
                                text = title,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (!subtitle.isNullOrBlank() && scrollBehavior.state.collapsedFraction < 0.4f) {
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onNavigateBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.action_back)
                            )
                        }
                    },
                    actions = actions,
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = palette.canvas,
                        scrolledContainerColor = palette.canvas,
                        titleContentColor = MaterialTheme.colorScheme.onSurface,
                        navigationIconContentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    scrollBehavior = scrollBehavior
                )
            } else {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = title,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (!subtitle.isNullOrBlank()) {
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onNavigateBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.action_back)
                            )
                        }
                    },
                    actions = actions,
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = palette.canvas,
                        scrolledContainerColor = palette.canvas,
                        titleContentColor = MaterialTheme.colorScheme.onSurface,
                        navigationIconContentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    scrollBehavior = scrollBehavior
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            content(
                Modifier
                    .widthIn(max = SettingsTokens.CompactMaxContentWidth)
                    .fillMaxSize()
            )
        }
    }
}

@Composable
fun SettingsSectionHeader(
    title: String,
    modifier: Modifier = Modifier
) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier
            .semantics { heading() }
            .padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 6.dp)
    )
}

@Composable
fun SettingsCard(
    modifier: Modifier = Modifier,
    horizontalPadding: Dp = Dp.Unspecified,
    content: @Composable ColumnScope.() -> Unit
) {
    val palette = rememberSettingsSurfacePalette()
    val effectivePadding = if (horizontalPadding == Dp.Unspecified) {
        val windowWidthDp = LocalWindowSpec.current?.widthDp ?: LocalConfiguration.current.screenWidthDp
        resolveSettingsHorizontalPaddingDp(windowWidthDp).dp
    } else {
        horizontalPadding
    }
    Surface(
        shape = RoundedCornerShape(SettingsTokens.CardRadius),
        color = palette.card,
        tonalElevation = 1.dp,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = effectivePadding)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            content = content
        )
    }
}

@Composable
fun SettingsInsetDivider(
    startIndent: Dp = 20.dp
) {
    HorizontalDivider(
        modifier = Modifier.padding(start = startIndent, end = 20.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    )
}

@Composable
fun SettingsIconBadge(
    icon: ImageVector,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(SettingsTokens.IconBadgeRadius))
            .background(containerColor),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
fun SettingsCategoryRow(
    icon: ImageVector,
    title: String,
    summary: String,
    badgeContainerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    badgeContentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    selected: Boolean = false,
    showTrailingChevron: Boolean = true,
    onClick: () -> Unit
) {
    val rowModifier = Modifier
        .fillMaxWidth()
        .heightIn(min = SettingsTokens.MinTouchTarget)
        .padding(horizontal = if (selected) 6.dp else 0.dp, vertical = if (selected) 2.dp else 0.dp)
        .clip(RoundedCornerShape(SettingsTokens.RowRadius))
        .then(
            if (selected) {
                Modifier.background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f))
            } else {
                Modifier
            }
        )
        .semantics { selectedSemantics = selected }
        .clickable(
            role = if (selected) Role.Tab else Role.Button,
            onClick = onClick
        )
        .padding(horizontal = if (selected) 12.dp else 18.dp, vertical = 14.dp)

    Row(
        modifier = rowModifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (selected) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(24.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(MaterialTheme.colorScheme.primary)
            )
        }
        SettingsIconBadge(
            icon = icon,
            containerColor = badgeContainerColor,
            contentColor = badgeContentColor
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (showTrailingChevron) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun SettingsActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    badgeContainerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    badgeContentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    trailing: (@Composable () -> Unit)? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = SettingsTokens.MinTouchTarget)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SettingsIconBadge(
            icon = icon,
            containerColor = badgeContainerColor,
            contentColor = badgeContentColor
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (trailing != null) {
            trailing()
        } else {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun SettingsSwitchRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = SettingsTokens.MinTouchTarget)
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = onCheckedChange
            )
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = null
        )
    }
}

/**
 * Oculta los puntos de división en sliders finos (> 12 valores) para evitar una línea punteada ruidosa.
 */
internal fun resolveSliderSteps(range: IntRange): Int {
    val valueCount = (range.last - range.first + 1).coerceAtLeast(1)
    return if (valueCount <= 12) (valueCount - 2).coerceAtLeast(0) else 0
}

@Composable
fun SettingsSliderRow(
    label: String,
    value: Int,
    range: IntRange,
    unitSuffix: String = "",
    onValueChangeFinished: ((Int) -> Unit)? = null,
    onValueChange: (Int) -> Unit = {}
) {
    var draftValue by remember(value) { mutableIntStateOf(value) }
    val shown = if (onValueChangeFinished != null) draftValue else value
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Text(
                    text = if (unitSuffix.isNotEmpty()) "$shown $unitSuffix" else "$shown",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(2.dp))
        val displayText = if (unitSuffix.isNotEmpty()) "$shown $unitSuffix" else "$shown"
        val sliderState = rememberSliderState(
            shown.toFloat(),
            resolveSliderSteps(range),
            range.first.toFloat()..range.last.toFloat()
        )
        LaunchedEffect(shown) {
            if (sliderState.value != shown.toFloat()) {
                sliderState.value = shown.toFloat()
            }
        }
        Slider(
            state = sliderState,
            onValueChange = { raw ->
                val clamped = raw.roundToInt().coerceIn(range.first, range.last)
                if (onValueChangeFinished != null) {
                    draftValue = clamped
                } else {
                    onValueChange(clamped)
                }
            },
            onValueChangeFinished = onValueChangeFinished?.let { finish ->
                {
                    if (draftValue != value) {
                        finish(draftValue)
                    }
                }
            },
            modifier = Modifier.semantics {
                contentDescription = label
                stateDescription = displayText
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsChipGroupRow(
    title: String,
    subtitle: String? = null,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            content()
        }
    }
}

@Composable
fun <T> SettingsPickerRow(
    title: String,
    selectedLabel: String,
    options: List<T>,
    selectedOption: T,
    optionLabel: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    subtitle: String? = null,
    optionLeading: (@Composable (T) -> Unit)? = null
) {
    var showDialog by remember { mutableStateOf(false) }

    if (showDialog) {
        val optionLabels = options.map { optionLabel(it) }
        val labeledOptions = remember(options, optionLabels) {
            options.zip(optionLabels)
                .sortedWith(
                    compareBy<Pair<T, String>> { if (it.first == null) 0 else 1 }
                        .thenBy { it.second.lowercase() }
                )
        }
        val scrollState = rememberScrollState()
        val dialogBg = MaterialTheme.colorScheme.surfaceContainerHigh
        AlertDialog(
            onDismissRequest = { showDialog = false },
            containerColor = dialogBg,
            title = { Text(title) },
            text = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(scrollState)
                    ) {
                        labeledOptions.forEach { (option, label) ->
                            val isSelected = option == selectedOption
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 44.dp)
                                    .clickable {
                                        showDialog = false
                                        onSelect(option)
                                    }
                                    .padding(vertical = 2.dp)
                            ) {
                                RadioButton(
                                    selected = isSelected,
                                    onClick = null
                                )
                                if (optionLeading != null) {
                                    Spacer(modifier = Modifier.width(12.dp))
                                    optionLeading(option)
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
                                )
                            }
                        }
                    }
                    if (scrollState.canScrollBackward) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(20.dp)
                                .align(Alignment.TopCenter)
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(dialogBg, Color.Transparent)
                                    )
                                )
                        )
                    }
                    if (scrollState.canScrollForward) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(28.dp)
                                .align(Alignment.BottomCenter)
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(Color.Transparent, dialogBg)
                                    )
                                )
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .clickable { showDialog = true }
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = selectedLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.NavigateNext,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * Estado local de resaltado temporal al saltar desde el buscador de Ajustes a un control específico.
 */
data class SettingsHighlightState(
    val targetId: String? = null,
    val onConsumed: (String) -> Unit = {}
)

val LocalSettingsHighlight = compositionLocalOf { SettingsHighlightState() }

/**
 * Desplaza una LazyColumn hasta la tarjeta que contiene el control buscado antes de pedir bringIntoView.
 */
@Composable
fun ScrollToSettingsTargetEffect(
    listState: LazyListState,
    cardIndexForTarget: (String) -> Int?
) {
    val targetId = LocalSettingsHighlight.current.targetId ?: return
    LaunchedEffect(targetId) {
        val index = cardIndexForTarget(targetId) ?: return@LaunchedEffect
        listState.animateScrollToItem(index)
    }
}

/**
 * Ancla un control individual de Ajustes para traerlo a pantalla y resaltarlo brevemente cuando coincide con targetId.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SettingsTargetAnchor(
    targetId: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val highlight = LocalSettingsHighlight.current
    val isActive = highlight.targetId == targetId
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    val pulseAlpha = remember { Animatable(0f) }
    val reducedMotion = LocalReducedMotion.current
    val highlightColor = MaterialTheme.colorScheme.primary

    LaunchedEffect(isActive, targetId, reducedMotion) {
        if (!isActive) {
            pulseAlpha.snapTo(0f)
            return@LaunchedEffect
        }
        bringIntoViewRequester.bringIntoView()
        if (reducedMotion) {
            pulseAlpha.snapTo(0.18f)
            kotlinx.coroutines.delay(1200L)
            pulseAlpha.snapTo(0f)
        } else {
            pulseAlpha.snapTo(0.24f)
            pulseAlpha.animateTo(
                targetValue = 0.08f,
                animationSpec = tween(durationMillis = 450)
            )
            pulseAlpha.animateTo(
                targetValue = 0.22f,
                animationSpec = tween(durationMillis = 400)
            )
            pulseAlpha.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 650)
            )
        }
        highlight.onConsumed(targetId)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .bringIntoViewRequester(bringIntoViewRequester)
            .drawBehind {
                val alpha = pulseAlpha.value
                if (alpha > 0f) {
                    drawRect(color = highlightColor.copy(alpha = alpha))
                }
            }
    ) {
        content()
    }
}
