/**
 * Qué hace: Centraliza dimensiones y cálculos de layout compartidos para el home, grilla y dock.
 * Cómo se usa: Importar LauncherDimens desde LauncherRoot y componentes de UI para evitar valores mágicos.
 */
package ar.carpincho.launcher.ui.home

import androidx.compose.runtime.Immutable
import ar.carpincho.launcher.domain.model.DockConfig
import ar.carpincho.launcher.domain.model.DockPlacement
import ar.carpincho.launcher.domain.model.GridConfig
import ar.carpincho.launcher.domain.model.WindowSpec
import ar.carpincho.launcher.domain.model.resolveEffectiveDockPlacement

@Immutable
data class HomeWindowInsetsDp(
    val top: Float = 0f,
    val bottom: Float = 0f,
    val start: Float = 0f,
    val end: Float = 0f
)

@Immutable
data class LauncherShapeTokens(
    val cardCornerDp: Int,
    val dialogCornerDp: Int,
    val dockCornerDp: Int,
    val widgetCornerDp: Int,
    val tileCornerDp: Int
) {
    companion object {
        fun forWidth(widthDp: Float): LauncherShapeTokens = if (widthDp >= 600f) {
            LauncherShapeTokens(
                cardCornerDp = 28,
                dialogCornerDp = 30,
                dockCornerDp = 32,
                widgetCornerDp = 26,
                tileCornerDp = 18
            )
        } else {
            LauncherShapeTokens(
                cardCornerDp = 22,
                dialogCornerDp = 26,
                dockCornerDp = 28,
                widgetCornerDp = 24,
                tileCornerDp = 16
            )
        }
    }
}

@Immutable
data class HomeLayoutSpec(
    val gridWidthDp: Float,
    val gridHeightDp: Float,
    val cellWidthDp: Float,
    val cellHeightDp: Float,
    val hGapDp: Float,
    val vGapDp: Float,
    val effectiveIconSizeDp: Float,
    val labelFontSp: Float,
    val labelSlotHeightDp: Float,
    val dockPlacement: DockPlacement,
    val dockThicknessDp: Float,
    val dockMaxSpanDp: Float,
    val folderMaxWidthDp: Float,
    val searchMaxWidthDp: Float,
    val shapes: LauncherShapeTokens
)

/**
 * Fuente única de verdad para la geometría del home: unifica ventana, insets (incluido displayCutout),
 * colocación del dock (abajo o lateral en paisaje), grilla, tamaños de ícono/etiqueta y tokens de forma.
 */
fun computeHomeLayout(
    windowWidthDp: Float,
    windowHeightDp: Float,
    insets: HomeWindowInsetsDp = HomeWindowInsetsDp(),
    gridConfig: GridConfig,
    dockConfig: DockConfig,
    fontScale: Float = 1f,
    isEditMode: Boolean = false,
    showPageIndicator: Boolean = true
): HomeLayoutSpec {
    val safeW = (windowWidthDp - insets.start - insets.end).coerceAtLeast(160f)
    val safeH = (windowHeightDp - insets.top - insets.bottom).coerceAtLeast(160f)
    val normalizedGrid = gridConfig.normalized()
    val normalizedDock = dockConfig.normalized()
    val windowMetrics = WindowSpec.resolve(
        widthDp = safeW.toInt(),
        heightDp = safeH.toInt()
    )
    val dockPlacement = resolveEffectiveDockPlacement(
        position = normalizedDock.position,
        widthDp = safeW,
        heightDp = safeH
    )
    val isSideDock = dockPlacement == DockPlacement.START || dockPlacement == DockPlacement.END
    val dockThicknessDp = if (isSideDock) {
        (normalizedDock.iconSizeDp + 32f).coerceIn(76f, 116f)
    } else {
        LauncherDimens.computeDockReservedHeightDp(normalizedDock, fontScale)
    }
    val editReserveDp = if (isEditMode) 56f else 0f
    val indicatorReserveDp = if (showPageIndicator) 28f else 0f

    val rawGridW = if (isSideDock) {
        safeW - dockThicknessDp - normalizedGrid.marginHorizontalDp * 2f
    } else {
        minOf(safeW, windowMetrics.maxGridWidthDp.toFloat()) - normalizedGrid.marginHorizontalDp * 2f
    }
    val gridWidthDp = rawGridW.coerceAtLeast(160f)

    val rawGridH = if (isSideDock) {
        safeH - editReserveDp - indicatorReserveDp - normalizedGrid.marginVerticalDp * 2f
    } else {
        safeH - dockThicknessDp - editReserveDp - indicatorReserveDp - normalizedGrid.marginVerticalDp * 2f
    }
    val gridHeightDp = rawGridH.coerceAtLeast(140f)

    val cellMetrics = computeGridCellMetrics(
        maxWidthDp = gridWidthDp,
        maxHeightDp = gridHeightDp,
        columns = normalizedGrid.columns,
        rows = normalizedGrid.rows,
        desiredHGapDp = normalizedGrid.horizontalSpacingDp.toFloat(),
        desiredVGapDp = normalizedGrid.verticalSpacingDp.toFloat()
    )
    val effectiveIconSizeDp = computeEffectiveGridIconSizeDp(
        configuredIconSizeDp = normalizedGrid.iconSizeDp,
        cellWidthDp = cellMetrics.cellWidthDp,
        cellHeightDp = cellMetrics.cellHeightDp,
        showLabels = normalizedGrid.showLabels,
        labelGapDp = normalizedGrid.iconLabelGapDp,
        fontScale = fontScale
    )
    val labelFontSp = ((cellMetrics.cellWidthDp / 86f) * 12.5f).coerceIn(12f, 15f)
    val safeFontScale = fontScale.coerceIn(1f, 2f)
    val labelSlotHeightDp = (labelFontSp * 1.45f * safeFontScale).coerceAtLeast(18f)
    val dockMaxSpanDp = if (isSideDock) {
        (safeH - 24f).coerceAtLeast(160f)
    } else {
        minOf(safeW, windowMetrics.dockMaxWidthDp.toFloat())
    }

    return HomeLayoutSpec(
        gridWidthDp = gridWidthDp,
        gridHeightDp = gridHeightDp,
        cellWidthDp = cellMetrics.cellWidthDp,
        cellHeightDp = cellMetrics.cellHeightDp,
        hGapDp = cellMetrics.hGapDp,
        vGapDp = cellMetrics.vGapDp,
        effectiveIconSizeDp = effectiveIconSizeDp,
        labelFontSp = labelFontSp,
        labelSlotHeightDp = labelSlotHeightDp,
        dockPlacement = dockPlacement,
        dockThicknessDp = dockThicknessDp,
        dockMaxSpanDp = dockMaxSpanDp,
        folderMaxWidthDp = windowMetrics.folderMaxWidthDp.toFloat(),
        searchMaxWidthDp = windowMetrics.searchMaxWidthDp.toFloat(),
        shapes = LauncherShapeTokens.forWidth(safeW)
    )
}

@Immutable
data class GridRenderMetrics(
    val cellWidthDp: Float,
    val cellHeightDp: Float,
    val hGapDp: Float,
    val vGapDp: Float,
    val effectiveIconSizeDp: Float
)

/**
 * Reutiliza el HomeLayoutSpec precalculado en LauncherRoot cuando cabe dentro del contenedor real
 * de la página, y solo recomputa si el alto/ancho medido es menor (por ejemplo con la barra de búsqueda visible).
 */
fun resolveGridRenderMetrics(
    maxWidthDp: Float,
    maxHeightDp: Float,
    gridConfig: GridConfig,
    homeLayout: HomeLayoutSpec?,
    fontScale: Float
): GridRenderMetrics {
    val cfg = gridConfig.normalized()
    if (homeLayout != null) {
        val requiredW = homeLayout.cellWidthDp * cfg.columns + homeLayout.hGapDp * (cfg.columns - 1).coerceAtLeast(0)
        val requiredH = homeLayout.cellHeightDp * cfg.rows + homeLayout.vGapDp * (cfg.rows - 1).coerceAtLeast(0)
        if (kotlin.math.abs(requiredW - maxWidthDp) <= 8f && kotlin.math.abs(requiredH - maxHeightDp) <= 8f) {
            return GridRenderMetrics(
                cellWidthDp = homeLayout.cellWidthDp,
                cellHeightDp = homeLayout.cellHeightDp,
                hGapDp = homeLayout.hGapDp,
                vGapDp = homeLayout.vGapDp,
                effectiveIconSizeDp = homeLayout.effectiveIconSizeDp
            )
        }
    }
    val cellMetrics = computeGridCellMetrics(
        maxWidthDp = maxWidthDp,
        maxHeightDp = maxHeightDp,
        columns = cfg.columns,
        rows = cfg.rows,
        desiredHGapDp = cfg.horizontalSpacingDp.toFloat(),
        desiredVGapDp = cfg.verticalSpacingDp.toFloat()
    )
    val effectiveIconSizeDp = computeEffectiveGridIconSizeDp(
        configuredIconSizeDp = cfg.iconSizeDp,
        cellWidthDp = cellMetrics.cellWidthDp,
        cellHeightDp = cellMetrics.cellHeightDp,
        showLabels = cfg.showLabels,
        labelGapDp = cfg.iconLabelGapDp,
        fontScale = fontScale
    )
    return GridRenderMetrics(
        cellWidthDp = cellMetrics.cellWidthDp,
        cellHeightDp = cellMetrics.cellHeightDp,
        hGapDp = cellMetrics.hGapDp,
        vGapDp = cellMetrics.vGapDp,
        effectiveIconSizeDp = effectiveIconSizeDp
    )
}

object LauncherDimens {
    const val DOCK_RESERVED_HEIGHT_DP = 112f
    const val WIDGET_CORNER_RADIUS_DP = 24

    /**
     * Estima la altura reservada del dock según su tamaño de ícono, padding, etiquetas y escala tipográfica.
     */
    fun computeDockReservedHeightDp(dockConfig: DockConfig, fontScale: Float = 1f): Float {
        val normalized = dockConfig.normalized()
        val labelExtra = if (normalized.showLabels) (20f * fontScale.coerceAtLeast(1f)) else 0f
        val estimated = normalized.iconSizeDp + normalized.paddingTopDp + normalized.paddingBottomDp + 34f + labelExtra
        return estimated.coerceAtLeast(DOCK_RESERVED_HEIGHT_DP)
    }

    /**
     * Calcula el margen inferior del Snackbar por encima del dock actual para evitar superposiciones.
     */
    fun computeSnackbarBottomPaddingDp(dockConfig: DockConfig, fontScale: Float = 1f): Int {
        val normalized = dockConfig.normalized()
        if (!normalized.enabled) return 24
        val labelExtra = if (normalized.showLabels) (20f * fontScale.coerceAtLeast(1f)).toInt() else 0
        return normalized.iconSizeDp + normalized.paddingTopDp + normalized.paddingBottomDp + 24 + labelExtra
    }
}
