/**
 * Qué hace: Aloja un AppWidgetHostView real de Android dentro de Compose sin envolverlo en marcos falsos, sincroniza su tamaño en dp y maneja proveedores faltantes.
 * Cómo se usa: Renderizar dentro de HomeGridPage para GridItem.NativeWidgetItem.
 */
package ar.carpincho.launcher.ui.components

import androidx.compose.ui.res.stringResource
import ar.carpincho.launcher.R

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import ar.carpincho.launcher.domain.model.AppearanceConfig
import ar.carpincho.launcher.domain.model.GridItem
import ar.carpincho.launcher.domain.model.SurfaceStyle
import ar.carpincho.launcher.ui.home.LauncherDimens
import ar.carpincho.launcher.widgets.WidgetHostBridge

val LocalScrollableWidgetTouchHandler = compositionLocalOf<(Boolean) -> Unit> { {} }

@Composable
fun NativeWidgetContainer(
    item: GridItem.NativeWidgetItem,
    widthDp: Dp,
    heightDp: Dp,
    widgetController: WidgetHostBridge,
    onLongPress: () -> Unit,
    onRemoveBrokenWidget: () -> Unit,
    modifier: Modifier = Modifier,
    appearance: AppearanceConfig = AppearanceConfig(),
    isEditMode: Boolean = false
) {
    var providerMissing by remember(item.appWidgetId, item.providerComponent) {
        mutableStateOf(!widgetController.hasProvider(item.appWidgetId))
    }
    val widgetShape = remember { RoundedCornerShape(LauncherDimens.WIDGET_CORNER_RADIUS_DP.dp) }

    val lastLayoutSize = remember(item.appWidgetId) { intArrayOf(-1, -1) }
    val targetWidthDp = widthDp.value.toInt()
    val targetHeightDp = heightDp.value.toInt()

    LaunchedEffect(item.appWidgetId, targetWidthDp, targetHeightDp, providerMissing, isEditMode) {
        // No enviamos el alto temporal encogido del modo edición para que el proveedor no reinfle RemoteViews en vano
        if (!providerMissing && !isEditMode) {
            widgetController.updateWidgetSizeOptions(
                appWidgetId = item.appWidgetId,
                widthDp = targetWidthDp,
                heightDp = targetHeightDp
            )
        }
    }

    if (providerMissing) {
        // El proveedor fue desinstalado o desapareció antes de crear la vista: degradamos sin crashear
        val isGlass = appearance.surfaceStyle != SurfaceStyle.STANDARD
        val fallbackTextColor = if (isGlass) {
            MaterialTheme.colorScheme.onSurface
        } else {
            MaterialTheme.colorScheme.onErrorContainer
        }
        val fallbackActionColor = if (isGlass) {
            MaterialTheme.colorScheme.error
        } else {
            MaterialTheme.colorScheme.onErrorContainer
        }
        val fallbackContent: @Composable () -> Unit = {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(12.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                CarpinchoEmptyIllustration(
                    kind = EmptyStateKind.MISSING_WIDGET,
                    size = 44.dp
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.widget_unavailable),
                    style = MaterialTheme.typography.labelLarge,
                    color = fallbackTextColor,
                    textAlign = TextAlign.Center
                )
                OutlinedButton(
                    onClick = onRemoveBrokenWidget,
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = fallbackActionColor
                    ),
                    modifier = Modifier.padding(top = 6.dp)
                ) {
                    Text(stringResource(R.string.widget_remove))
                }
            }
        }
        if (!isGlass) {
            Surface(
                shape = widgetShape,
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f),
                modifier = modifier.fillMaxSize()
            ) {
                fallbackContent()
            }
        } else {
            GlassSurfaceContainer(
                appearance = appearance,
                opacityPercent = appearance.widgetOpacityPercent,
                shape = widgetShape,
                tonalElevation = 4.dp,
                shadowElevation = 6.dp,
                modifier = modifier.fillMaxSize()
            ) {
                fallbackContent()
            }
        }
        return
    }

    val scrollableTouchHandler = LocalScrollableWidgetTouchHandler.current
    val hostViewBox: @Composable () -> Unit = {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(widgetShape)
        ) {
            AndroidView(
                factory = { ctx ->
                    widgetController.createHostView(ctx, item.appWidgetId, onLongPress)
                        ?: run {
                            providerMissing = true
                            android.widget.FrameLayout(ctx)
                        }
                },
                update = { view ->
                    if (view is ar.carpincho.launcher.widgets.LauncherAppWidgetHostView) {
                        view.onLongPressWidget = onLongPress
                        view.onScrollableTouchChanged = scrollableTouchHandler
                        if (lastLayoutSize[0] != targetWidthDp || lastLayoutSize[1] != targetHeightDp) {
                            lastLayoutSize[0] = targetWidthDp
                            lastLayoutSize[1] = targetHeightDp
                            view.requestLayout()
                        }
                    }
                },
                onRelease = { view ->
                    if (view is ar.carpincho.launcher.widgets.LauncherAppWidgetHostView) {
                        scrollableTouchHandler(false)
                        view.onScrollableTouchChanged = null
                        widgetController.detachHostView(item.appWidgetId, view)
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }
    }

    // Dejamos que el widget nativo dibuje su propio fondo y forma sin envolverlo en un marco glass falso
    Box(modifier = modifier.fillMaxSize()) {
        hostViewBox()
    }
}
