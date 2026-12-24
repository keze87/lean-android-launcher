/**
 * Qué hace: Barra indicadora configurable de páginas (puntos, píldora u oculta) con salto directo al tocar.
 * Cómo se usa: Colocar entre HomeGridPage y PersistentDock en LauncherRoot.
 */
package ar.carpincho.launcher.ui.home

import androidx.compose.ui.res.stringResource
import ar.carpincho.launcher.R

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ar.carpincho.launcher.domain.model.AppearanceConfig
import ar.carpincho.launcher.domain.model.PageIndicatorStyle
import ar.carpincho.launcher.ui.components.GlassSurfaceContainer

/**
 * Cambia automáticamente a PILL cuando hay demasiadas páginas en pantallas angostas para evitar recorte de puntos.
 */
internal fun resolveEffectivePageIndicatorStyle(
    style: PageIndicatorStyle,
    pageCount: Int,
    availableWidthDp: Float
): PageIndicatorStyle = if (style == PageIndicatorStyle.DOTS && pageCount > 7 && availableWidthDp < 400f) {
    PageIndicatorStyle.PILL
} else {
    style
}

/**
 * Compacta la altura del indicador de página durante el modo edición para dar más aire a la cuadrícula.
 */
internal fun resolvePageIndicatorHeightDp(isEditMode: Boolean): Int =
    if (isEditMode) 30 else 48

@Composable
fun PageIndicatorBar(
    pageCount: Int,
    currentPage: Int,
    style: PageIndicatorStyle,
    onSelectPage: (Int) -> Unit,
    modifier: Modifier = Modifier,
    appearance: AppearanceConfig = AppearanceConfig(),
    isEditMode: Boolean = false
) {
    if (style == PageIndicatorStyle.HIDDEN || pageCount <= 1) return

    val indicatorHeight = resolvePageIndicatorHeightDp(isEditMode).dp
    BoxWithConstraints(
        modifier = modifier
            .padding(vertical = if (isEditMode) 0.dp else 4.dp)
            .testTag("launcher_page_indicator")
            .semantics {
                contentDescription = "page-${currentPage + 1}-of-$pageCount"
            },
        contentAlignment = Alignment.Center
    ) {
        val effectiveStyle = resolveEffectivePageIndicatorStyle(style, pageCount, maxWidth.value)
        when (effectiveStyle) {
            PageIndicatorStyle.DOTS -> {
                Row(
                    modifier = Modifier
                        .height(indicatorHeight)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(pageCount) { idx ->
                        val selected = idx == currentPage
                        val width by animateDpAsState(
                            targetValue = if (selected) 20.dp else 8.dp,
                            label = "dotW"
                        )
                        val color by animateColorAsState(
                            targetValue = if (selected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
                            },
                            label = "dotColor"
                        )
                        val pageDesc = stringResource(R.string.page_indicator_desc, idx + 1, pageCount)
                        val goToLabel = stringResource(R.string.page_indicator_go_to, idx + 1)
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .defaultMinSize(minWidth = 24.dp, minHeight = indicatorHeight)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(
                                    role = Role.Tab,
                                    onClickLabel = goToLabel,
                                    onClick = { onSelectPage(idx) }
                                )
                                .semantics {
                                    contentDescription = pageDesc
                                    this.selected = selected
                                }
                                .padding(horizontal = 4.dp, vertical = if (isEditMode) 4.dp else 10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .height(8.dp)
                                    .width(width)
                                    .clip(CircleShape)
                                    .background(color)
                            )
                        }
                    }
                }
            }

            PageIndicatorStyle.PILL -> {
                val pillPageDesc = stringResource(R.string.page_indicator_desc, currentPage + 1, pageCount)
                val pillContent: @Composable () -> Unit = {
                    Text(
                        text = "${currentPage + 1} / $pageCount",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .semantics { contentDescription = pillPageDesc }
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                    )
                }
                GlassSurfaceContainer(
                    appearance = appearance,
                    opacityPercent = appearance.dockOpacityPercent,
                    shape = RoundedCornerShape(16.dp),
                    tonalElevation = 2.dp,
                    shadowElevation = 4.dp
                ) {
                    pillContent()
                }
            }

            PageIndicatorStyle.HIDDEN -> Unit
        }
    }
}
