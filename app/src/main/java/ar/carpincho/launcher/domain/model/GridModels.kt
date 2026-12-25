/**
 * Qué hace: Define los modelos de cuadrícula, páginas, elementos (apps, carpetas, widgets) y dock
 * usando colecciones inmutables para garantizar composables skippables en Compose.
 * Decisión arquitectónica: Se conserva `@Immutable` de compose-runtime en `domain/model/` de forma pragmática
 * para evitar duplicar modelos espejo sin ganancia real en este proyecto de un solo módulo.
 * Cómo se usa: Importalo desde ar.carpincho.launcher.domain.model para operar con GridEngine, FolderEngine, DockEngine y la UI.
 */
package ar.carpincho.launcher.domain.model

import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList

/**
 * Clasificación de ancho de ventana para adaptar grilla, dock y paneles flotantes sin depender de categoría física.
 */
enum class WindowWidthTier {
    COMPACT,
    MEDIUM,
    EXPANDED
}

/**
 * Perfiles adaptativos según dimensiones reales de la ventana: teléfono vertical/horizontal o tablet vertical/horizontal.
 */
enum class LayoutProfile(val label: String) {
    COMPACT_PORTRAIT("Teléfono vertical"),
    COMPACT_LANDSCAPE("Teléfono horizontal"),
    EXPANDED_PORTRAIT("Tablet vertical"),
    EXPANDED_LANDSCAPE("Tablet horizontal");

    val isExpandedLayout: Boolean
        get() = this == EXPANDED_PORTRAIT || this == EXPANDED_LANDSCAPE

    val isDerivedOnlyLayout: Boolean
        get() = this == COMPACT_LANDSCAPE

    companion object {
        fun resolve(widthDp: Int, heightDp: Int): LayoutProfile {
            val shortestSide = minOf(widthDp, heightDp)
            val safeHeight = heightDp.coerceAtLeast(1).toFloat()
            val ratio = widthDp.toFloat() / safeHeight
            return when {
                shortestSide < 600 && widthDp > heightDp -> COMPACT_LANDSCAPE
                shortestSide < 600 -> COMPACT_PORTRAIT
                // Pantallas casi cuadradas (foldables desplegados) se mantienen en EXPANDED_PORTRAIT al rotar
                ratio >= 1.25f -> EXPANDED_LANDSCAPE
                else -> EXPANDED_PORTRAIT
            }
        }
    }
}

enum class FoldOrientation {
    VERTICAL,
    HORIZONTAL
}

@Immutable
data class FoldBoundsPx(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
)

@Immutable
data class FoldInfo(
    val orientation: FoldOrientation,
    val isSeparating: Boolean,
    val boundsPx: FoldBoundsPx
)

/**
 * Fuente única de información de ventana por Activity: dimensiones, densidad, pantalla externa,
 * postura separadora opcional y cotas adaptativas derivadas sin depender de modelos físicos.
 */
@Immutable
data class WindowSpec(
    val widthDp: Int,
    val heightDp: Int,
    val density: Float = 1f,
    val isExternalDisplay: Boolean = false,
    val fold: FoldInfo? = null
) {
    val profile: LayoutProfile
        get() = LayoutProfile.resolve(widthDp, heightDp)

    val isExpandedWidth: Boolean
        get() = widthDp >= EXPANDED_WIDTH_MIN_DP

    val isCompactHeight: Boolean
        get() = heightDp < COMPACT_HEIGHT_MAX_DP

    val hasVerticalFold: Boolean
        get() = fold?.orientation == FoldOrientation.VERTICAL

    val hasHorizontalFold: Boolean
        get() = fold?.orientation == FoldOrientation.HORIZONTAL

    private val safeWidthDp: Int
        get() = widthDp.coerceAtLeast(320)

    private val safeHeightDp: Int
        get() = heightDp.coerceAtLeast(320)

    val widthTier: WindowWidthTier
        get() {
            val shortestSide = minOf(safeWidthDp, safeHeightDp)
            return when {
                shortestSide < 600 -> WindowWidthTier.COMPACT
                safeWidthDp < EXPANDED_WIDTH_MIN_DP -> WindowWidthTier.MEDIUM
                else -> WindowWidthTier.EXPANDED
            }
        }

    val maxGridWidthDp: Int
        get() = when (widthTier) {
            WindowWidthTier.COMPACT -> safeWidthDp
            WindowWidthTier.MEDIUM -> minOf(safeWidthDp, 800)
            WindowWidthTier.EXPANDED -> minOf(safeWidthDp, 1120)
        }

    val dockMaxWidthDp: Int
        get() = when (widthTier) {
            WindowWidthTier.COMPACT -> minOf(safeWidthDp, 580)
            WindowWidthTier.MEDIUM -> minOf(safeWidthDp, 760)
            WindowWidthTier.EXPANDED -> minOf(safeWidthDp, 1120)
        }

    val folderMaxWidthDp: Int
        get() = when (widthTier) {
            WindowWidthTier.COMPACT -> minOf(safeWidthDp - 32, 560)
            WindowWidthTier.MEDIUM -> 640
            WindowWidthTier.EXPANDED -> 760
        }

    val searchMaxWidthDp: Int
        get() = when (widthTier) {
            WindowWidthTier.COMPACT -> safeWidthDp
            WindowWidthTier.MEDIUM -> 720
            WindowWidthTier.EXPANDED -> 860
        }

    companion object {
        const val EXPANDED_WIDTH_MIN_DP = 840
        const val COMPACT_HEIGHT_MAX_DP = 480

        fun resolve(
            widthDp: Int,
            heightDp: Int,
            density: Float = 1f,
            isExternalDisplay: Boolean = false,
            fold: FoldInfo? = null
        ): WindowSpec = WindowSpec(
            widthDp = widthDp.coerceAtLeast(0),
            heightDp = heightDp.coerceAtLeast(0),
            density = density.coerceAtLeast(0f),
            isExternalDisplay = isExternalDisplay,
            fold = fold
        )
    }
}

fun defaultWeatherClockSpanFor(columns: Int): Pair<Int, Int> {
    val safeCols = columns.coerceAtLeast(1)
    val colSpan = minOf(4, safeCols)
    val rowSpan = if (safeCols >= 6) 2 else 1
    return colSpan to rowSpan
}

enum class PageIndicatorStyle(val label: String) {
    DOTS("Puntos"),
    PILL("Píldora"),
    HIDDEN("Oculto")
}

enum class PageDeletionPolicy(val label: String) {
    MOVE_TO_ADJACENT("Mover a página vecina"),
    MOVE_TO_FIRST("Mover a primera página"),
    DELETE_ITEMS("Eliminar elementos")
}

@Immutable
data class GridConfig(
    val columns: Int = 4,
    val rows: Int = 5,
    val folderColumns: Int = 4,
    val folderRows: Int = 4,
    val horizontalSpacingDp: Int = 8,
    val verticalSpacingDp: Int = 10,
    val iconSizeDp: Int = 62,
    val iconLabelGapDp: Int = 4,
    val showLabels: Boolean = true,
    val marginHorizontalDp: Int = 14,
    val marginVerticalDp: Int = 8,
    val pageIndicatorStyle: PageIndicatorStyle = PageIndicatorStyle.DOTS,
    val autoDeleteEmptyFolders: Boolean = true
) {
    fun normalized(): GridConfig = copy(
        columns = columns.coerceIn(3, 10),
        rows = rows.coerceIn(3, 10),
        folderColumns = folderColumns.coerceIn(2, 6),
        folderRows = folderRows.coerceIn(2, 6),
        horizontalSpacingDp = horizontalSpacingDp.coerceIn(2, 32),
        verticalSpacingDp = verticalSpacingDp.coerceIn(2, 32),
        iconSizeDp = iconSizeDp.coerceIn(36, 120),
        iconLabelGapDp = iconLabelGapDp.coerceIn(0, 16),
        marginHorizontalDp = marginHorizontalDp.coerceIn(4, 48),
        marginVerticalDp = marginVerticalDp.coerceIn(4, 48)
    )

    companion object {
        fun defaultFor(profile: LayoutProfile): GridConfig = when (profile) {
            LayoutProfile.COMPACT_PORTRAIT -> GridConfig(
                columns = 4,
                rows = 5,
                iconSizeDp = 62,
                horizontalSpacingDp = 8,
                verticalSpacingDp = 10,
                iconLabelGapDp = 4,
                marginHorizontalDp = 14,
                marginVerticalDp = 8,
                folderColumns = 4,
                folderRows = 4
            )

            LayoutProfile.COMPACT_LANDSCAPE -> GridConfig(
                columns = 6,
                rows = 3,
                iconSizeDp = 54,
                horizontalSpacingDp = 8,
                verticalSpacingDp = 6,
                iconLabelGapDp = 2,
                marginHorizontalDp = 16,
                marginVerticalDp = 6,
                folderColumns = 5,
                folderRows = 3
            )

            LayoutProfile.EXPANDED_PORTRAIT -> GridConfig(
                columns = 6,
                rows = 6,
                iconSizeDp = 68,
                horizontalSpacingDp = 12,
                verticalSpacingDp = 12,
                iconLabelGapDp = 4,
                marginHorizontalDp = 24,
                marginVerticalDp = 12,
                folderColumns = 5,
                folderRows = 5
            )

            LayoutProfile.EXPANDED_LANDSCAPE -> GridConfig(
                columns = 8,
                rows = 4,
                iconSizeDp = 72,
                horizontalSpacingDp = 12,
                verticalSpacingDp = 12,
                iconLabelGapDp = 4,
                marginHorizontalDp = 28,
                marginVerticalDp = 10,
                folderColumns = 5,
                folderRows = 4
            )
        }

        fun defaultMap(): Map<LayoutProfile, GridConfig> =
            LayoutProfile.entries.associateWith { defaultFor(it) }
    }
}

@Immutable
data class CellBounds(
    val col: Int,
    val row: Int,
    val colSpan: Int = 1,
    val rowSpan: Int = 1
) {
    val endColExclusive: Int get() = col + colSpan
    val endRowExclusive: Int get() = row + rowSpan

    fun intersects(other: CellBounds): Boolean =
        col < other.endColExclusive &&
                endColExclusive > other.col &&
                row < other.endRowExclusive &&
                endRowExclusive > other.row
}

@Immutable
sealed interface GridItem {
    val id: String
    val col: Int
    val row: Int
    val colSpan: Int
    val rowSpan: Int

    val bounds: CellBounds
        get() = CellBounds(col, row, colSpan, rowSpan)

    fun movedTo(newCol: Int, newRow: Int): GridItem

    @Immutable
    data class AppItem(
        override val id: String,
        val componentKey: String,
        val packageName: String,
        override val col: Int,
        override val row: Int
    ) : GridItem {
        override val colSpan: Int = 1
        override val rowSpan: Int = 1
        override fun movedTo(newCol: Int, newRow: Int): AppItem = copy(col = newCol, row = newRow)
    }

    @Immutable
    data class FolderItem(
        override val id: String,
        val name: String,
        val appKeys: ImmutableList<String>,
        override val col: Int,
        override val row: Int,
        val coverAppKey: String? = null
    ) : GridItem {
        constructor(
            id: String,
            name: String,
            appKeys: List<String>,
            col: Int,
            row: Int,
            coverAppKey: String? = null
        ) : this(id, name, appKeys.toImmutableList(), col, row, coverAppKey)

        override val colSpan: Int = 1
        override val rowSpan: Int = 1
        override fun movedTo(newCol: Int, newRow: Int): FolderItem = copy(col = newCol, row = newRow)
    }

    @Immutable
    data class NativeWidgetItem(
        override val id: String,
        val appWidgetId: Int,
        val providerComponent: String,
        override val col: Int,
        override val row: Int,
        override val colSpan: Int,
        override val rowSpan: Int,
        val minColSpan: Int = 1,
        val minRowSpan: Int = 1,
        val maxColSpan: Int = 6,
        val maxRowSpan: Int = 6
    ) : GridItem {
        override fun movedTo(newCol: Int, newRow: Int): NativeWidgetItem = copy(col = newCol, row = newRow)
    }

    @Immutable
    data class WeatherClockWidgetItem(
        override val id: String,
        override val col: Int,
        override val row: Int,
        override val colSpan: Int = 4,
        override val rowSpan: Int = 1
    ) : GridItem {
        override fun movedTo(newCol: Int, newRow: Int): WeatherClockWidgetItem = copy(col = newCol, row = newRow)
    }
}

@Immutable
data class HomePageModel(
    val id: String,
    val items: ImmutableList<GridItem> = persistentListOf()
) {
    constructor(id: String, items: List<GridItem>) : this(id, items.toImmutableList())
}

@Immutable
sealed interface DockItem {
    val id: String

    @Immutable
    data class DockApp(
        override val id: String,
        val componentKey: String,
        val packageName: String
    ) : DockItem

    @Immutable
    data class DockFolder(
        override val id: String,
        val name: String,
        val appKeys: List<String>,
        val coverAppKey: String? = null
    ) : DockItem
}

/**
 * Convierte una carpeta del dock en GridItem.FolderItem conservando coverAppKey en todos los accesos (click y teclado).
 */
fun DockItem.DockFolder.toFolderItem(): GridItem.FolderItem = GridItem.FolderItem(
    id = id,
    name = name,
    appKeys = appKeys,
    col = 0,
    row = 0,
    coverAppKey = coverAppKey
)

fun resolveEffectiveCoverAppKey(appKeys: List<String>, coverAppKey: String?): String? =
    coverAppKey?.takeIf { it.isNotBlank() && it in appKeys }

@Immutable
enum class DockPosition(val label: String) {
    AUTO("Automático"),
    BOTTOM("Abajo"),
    START("Izquierda"),
    END("Derecha")
}

@Immutable
enum class DockPlacement {
    BOTTOM,
    START,
    END
}

fun resolveEffectiveDockPlacement(
    position: DockPosition,
    widthDp: Float,
    heightDp: Float
): DockPlacement = when (position) {
    DockPosition.BOTTOM -> DockPlacement.BOTTOM
    DockPosition.START -> DockPlacement.START
    DockPosition.END -> DockPlacement.END
    DockPosition.AUTO -> {
        val ratio = widthDp / heightDp.coerceAtLeast(1f)
        if (ratio > 1.3f) DockPlacement.END else DockPlacement.BOTTOM
    }
}

@Immutable
data class DockConfig(
    val enabled: Boolean = true,
    val maxSlots: Int = 5,
    val iconSizeDp: Int = 60,
    val showLabels: Boolean = false,
    val paddingTopDp: Int = 6,
    val paddingBottomDp: Int = 8,
    val position: DockPosition = DockPosition.BOTTOM,
    val showSearchPill: Boolean = false,
    val useSuggestedApps: Boolean = false
) {
    fun normalized(): DockConfig = copy(
        maxSlots = maxSlots.coerceIn(1, 12),
        iconSizeDp = iconSizeDp.coerceIn(32, 120),
        paddingTopDp = paddingTopDp.coerceIn(0, 48),
        paddingBottomDp = paddingBottomDp.coerceIn(0, 48)
    )

    companion object {
        fun defaultFor(profile: LayoutProfile): DockConfig = when (profile) {
            LayoutProfile.COMPACT_PORTRAIT -> DockConfig(
                maxSlots = 5,
                iconSizeDp = 60,
                showLabels = false,
                paddingTopDp = 6,
                paddingBottomDp = 8
            )

            LayoutProfile.COMPACT_LANDSCAPE -> DockConfig(
                maxSlots = 5,
                iconSizeDp = 50,
                showLabels = false,
                paddingTopDp = 6,
                paddingBottomDp = 6
            )

            LayoutProfile.EXPANDED_PORTRAIT -> DockConfig(
                maxSlots = 7,
                iconSizeDp = 64,
                showLabels = false,
                paddingTopDp = 8,
                paddingBottomDp = 10
            )

            LayoutProfile.EXPANDED_LANDSCAPE -> DockConfig(
                maxSlots = 8,
                iconSizeDp = 68,
                showLabels = false,
                paddingTopDp = 8,
                paddingBottomDp = 10
            )
        }

        fun defaultMap(): Map<LayoutProfile, DockConfig> =
            LayoutProfile.entries.associateWith { defaultFor(it) }
    }
}
