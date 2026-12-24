/**
 * Qué hace: Motor puro de posicionamiento en cuadrícula, colisiones, reflow, páginas cíclicas, redimensionamiento de widgets y reconciliación de apps.
 * Cómo se usa: Llamar a sus funciones puras desde ViewModel o casos de uso; no depende de Android Framework.
 */
package ar.carpincho.launcher.domain.grid

import ar.carpincho.launcher.domain.model.AppSortMode
import ar.carpincho.launcher.domain.model.CellBounds
import ar.carpincho.launcher.domain.model.DockItem
import ar.carpincho.launcher.domain.model.GridItem
import ar.carpincho.launcher.domain.model.HomePageModel
import ar.carpincho.launcher.domain.model.InstalledApp
import ar.carpincho.launcher.domain.model.ItemPlacement
import ar.carpincho.launcher.domain.model.LauncherPersistedState
import ar.carpincho.launcher.domain.model.LayoutProfile
import ar.carpincho.launcher.domain.model.PageDeletionPolicy
import ar.carpincho.launcher.domain.model.ProfilePlacementOverride
import ar.carpincho.launcher.domain.search.AppSearchEngine
import kotlinx.collections.immutable.toImmutableList
import java.util.UUID

data class ReconcileResult(
    val pages: List<HomePageModel>,
    val dockItems: List<DockItem>
)

object GridEngine {

    const val CYCLIC_VIRTUAL_HALF = 50_000
    const val CYCLIC_VIRTUAL_COUNT = CYCLIC_VIRTUAL_HALF * 2

    fun cyclicPageIndex(virtualIndex: Int, pageCount: Int): Int {
        if (pageCount <= 0) return 0
        return Math.floorMod(virtualIndex, pageCount)
    }

    /**
     * Evita montar dos veces el mismo widget nativo cuando hay exactamente 2 páginas en modo cíclico
     * (las páginas vecinas izquierda y derecha de HorizontalPager apuntan a la misma página real).
     */
    fun shouldHostNativeWidgetsOnVirtualPage(
        virtualIdx: Int,
        currentVirtualPage: Int,
        currentPageOffsetFraction: Float,
        pageCount: Int,
        isCyclic: Boolean
    ): Boolean {
        if (!isCyclic || pageCount != 2) return true
        if (virtualIdx == currentVirtualPage) return true
        return if (currentPageOffsetFraction >= 0f) {
            virtualIdx == currentVirtualPage + 1
        } else {
            virtualIdx == currentVirtualPage - 1
        }
    }

    /**
     * Calcula un índice virtual centrado en CYCLIC_VIRTUAL_HALF que apunte exactamente a targetReal.
     */
    fun recenterCyclicPage(targetReal: Int, pageCount: Int): Int {
        if (pageCount <= 1) return 0
        val safeReal = cyclicPageIndex(targetReal, pageCount)
        val base = CYCLIC_VIRTUAL_HALF - (CYCLIC_VIRTUAL_HALF % pageCount)
        return base + safeReal
    }

    /**
     * Resuelve qué página real debe quedar seleccionada cuando cambia la cantidad de páginas,
     * manteniendo la actual si sigue existiendo o cayendo explícitamente a la última válida.
     */
    fun resolveRealPageAfterCountChange(prevReal: Int, newPageCount: Int): Int {
        if (newPageCount <= 0) return 0
        return prevReal.coerceIn(0, newPageCount - 1)
    }

    /**
     * Mantiene al usuario en la página que contiene el ítem ancla tras rotar, plegar/desplegar o redimensionar.
     */
    fun resolvePageIndexAfterResize(
        anchorItemId: String?,
        previousPageId: String?,
        previousPageIndex: Int,
        newPages: List<HomePageModel>
    ): Int {
        if (newPages.isEmpty()) return 0
        if (!anchorItemId.isNullOrBlank()) {
            val byAnchor = newPages.indexOfFirst { page -> page.items.any { it.id == anchorItemId } }
            if (byAnchor >= 0) return byAnchor
        }
        if (!previousPageId.isNullOrBlank()) {
            val byPageId = newPages.indexOfFirst { it.id == previousPageId }
            if (byPageId >= 0) return byPageId
        }
        return previousPageIndex.coerceIn(0, newPages.lastIndex)
    }

    /**
     * Calcula el índice virtual más cercano al actual para navegar a una página real sin saltos visuales.
     */
    fun virtualPageForReal(currentVirtual: Int, targetReal: Int, pageCount: Int): Int {
        if (pageCount <= 1) return 0
        val currentReal = cyclicPageIndex(currentVirtual, pageCount)
        val safeTarget = cyclicPageIndex(targetReal, pageCount)
        var delta = safeTarget - currentReal
        if (delta > pageCount / 2) delta -= pageCount
        if (delta < -pageCount / 2) delta += pageCount
        return currentVirtual + delta
    }

    fun isWithinBounds(bounds: CellBounds, cols: Int, rows: Int): Boolean {
        if (cols <= 0 || rows <= 0) return false
        if (bounds.colSpan <= 0 || bounds.rowSpan <= 0) return false
        return bounds.col >= 0 &&
            bounds.row >= 0 &&
            bounds.endColExclusive <= cols &&
            bounds.endRowExclusive <= rows
    }

    fun hasCollision(
        bounds: CellBounds,
        existingItems: List<GridItem>,
        ignoreId: String? = null
    ): Boolean = existingItems.any { item ->
        item.id != ignoreId && item.bounds.intersects(bounds)
    }

    fun findFirstFreeCell(
        page: HomePageModel,
        cols: Int,
        rows: Int,
        colSpan: Int = 1,
        rowSpan: Int = 1,
        ignoreId: String? = null
    ): CellBounds? {
        val safeColSpan = colSpan.coerceAtLeast(1)
        val safeRowSpan = rowSpan.coerceAtLeast(1)
        if (safeColSpan > cols || safeRowSpan > rows) return null

        for (r in 0..(rows - safeRowSpan)) {
            for (c in 0..(cols - safeColSpan)) {
                val candidate = CellBounds(c, r, safeColSpan, safeRowSpan)
                if (!hasCollision(candidate, page.items, ignoreId)) {
                    return candidate
                }
            }
        }
        return null
    }

    fun placeItem(
        page: HomePageModel,
        item: GridItem,
        cols: Int,
        rows: Int
    ): HomePageModel? {
        if (!isWithinBounds(item.bounds, cols, rows)) return null
        if (hasCollision(item.bounds, page.items, ignoreId = item.id)) return null
        return page.copy(items = (page.items.filterNot { it.id == item.id } + item).toImmutableList())
    }

    /**
     * Coloca un ítem en su posición si está libre o en la primera celda libre de la página;
     * si no entra, devuelve null.
     */
    fun placeItemOrFindFree(
        page: HomePageModel,
        item: GridItem,
        cols: Int,
        rows: Int
    ): HomePageModel? {
        placeItem(page, item, cols, rows)?.let { return it }
        val free = findFirstFreeCell(page, cols, rows, item.colSpan, item.rowSpan, ignoreId = item.id)
            ?: return null
        return page.copy(items = (page.items.filterNot { it.id == item.id } + item.movedTo(free.col, free.row)).toImmutableList())
    }

    /**
     * Mueve un elemento dentro de la misma página o entre páginas.
     * Si el destino está ocupado por otro ítem 1x1 y el origen también es 1x1, los intercambia.
     */
    fun moveItem(
        pages: List<HomePageModel>,
        fromPageId: String,
        itemId: String,
        toPageId: String,
        targetCol: Int,
        targetRow: Int,
        cols: Int,
        rows: Int
    ): List<HomePageModel>? {
        val fromIdx = pages.indexOfFirst { it.id == fromPageId }
        val toIdx = pages.indexOfFirst { it.id == toPageId }
        if (fromIdx == -1 || toIdx == -1) return null

        val fromPage = pages[fromIdx]
        val moving = fromPage.items.firstOrNull { it.id == itemId } ?: return null
        val targetBounds = CellBounds(targetCol, targetRow, moving.colSpan, moving.rowSpan)
        if (!isWithinBounds(targetBounds, cols, rows)) return null

        val toPage = pages[toIdx]
        val colliding = toPage.items.filter { it.id != itemId && it.bounds.intersects(targetBounds) }

        if (colliding.isEmpty()) {
            val updatedItem = moving.movedTo(targetCol, targetRow)
            return pages.mapIndexed { idx, p ->
                when {
                    fromIdx == toIdx && idx == fromIdx -> p.copy(
                        items = (p.items.filterNot { it.id == itemId } + updatedItem).toImmutableList()
                    )
                    idx == fromIdx -> p.copy(items = p.items.filterNot { it.id == itemId }.toImmutableList())
                    idx == toIdx -> p.copy(items = (p.items + updatedItem).toImmutableList())
                    else -> p
                }
            }
        }

        // Swap limpio cuando ambos son 1x1
        if (moving.colSpan == 1 && moving.rowSpan == 1 && colliding.size == 1) {
            val other = colliding.first()
            if (other.colSpan == 1 && other.rowSpan == 1) {
                val movedMain = moving.movedTo(targetCol, targetRow)
                val movedOther = other.movedTo(moving.col, moving.row)
                return pages.mapIndexed { idx, p ->
                    when {
                        fromIdx == toIdx && idx == fromIdx -> p.copy(
                            items = (p.items.filterNot { it.id == moving.id || it.id == other.id } + movedMain + movedOther).toImmutableList()
                        )
                        idx == fromIdx -> p.copy(
                            items = (p.items.filterNot { it.id == moving.id } + movedOther).toImmutableList()
                        )
                        idx == toIdx -> p.copy(
                            items = (p.items.filterNot { it.id == other.id } + movedMain).toImmutableList()
                        )
                        else -> p
                    }
                }
            }
        }

        return null
    }

    /**
     * Redimensiona un widget nativo o el widget de reloj/clima respetando límites min/max.
     * Si colisiona con ítems 1x1, intenta reubicarlos dentro de la misma página antes de rechazar.
     */
    fun resizeWidget(
        page: HomePageModel,
        itemId: String,
        newBounds: CellBounds,
        cols: Int,
        rows: Int
    ): HomePageModel? {
        val target = page.items.firstOrNull { it.id == itemId } ?: return null
        if (!isWithinBounds(newBounds, cols, rows)) return null

        val updatedWidget: GridItem = when (target) {
            is GridItem.NativeWidgetItem -> {
                if (newBounds.colSpan !in target.minColSpan..target.maxColSpan) return null
                if (newBounds.rowSpan !in target.minRowSpan..target.maxRowSpan) return null
                target.copy(
                    col = newBounds.col,
                    row = newBounds.row,
                    colSpan = newBounds.colSpan,
                    rowSpan = newBounds.rowSpan
                )
            }
            is GridItem.WeatherClockWidgetItem -> {
                if (newBounds.colSpan < 2 || newBounds.rowSpan < 1) return null
                target.copy(
                    col = newBounds.col,
                    row = newBounds.row,
                    colSpan = newBounds.colSpan,
                    rowSpan = newBounds.rowSpan
                )
            }
            else -> return null
        }

        val others = page.items.filterNot { it.id == itemId }
        val colliding = others.filter { it.bounds.intersects(newBounds) }
        if (colliding.isEmpty()) {
            return page.copy(items = (others + updatedWidget).toImmutableList())
        }

        // No desplazamos otros widgets multi-celda para no romper diseños complejos
        if (colliding.any { it.colSpan > 1 || it.rowSpan > 1 }) {
            return null
        }

        var workingPage = HomePageModel(
            id = page.id,
            items = others.filterNot { item -> colliding.any { it.id == item.id } } + updatedWidget
        )
        for (displaced in colliding) {
            val free = findFirstFreeCell(workingPage, cols, rows, displaced.colSpan, displaced.rowSpan)
                ?: return null
            workingPage = workingPage.copy(
                items = (workingPage.items + displaced.movedTo(free.col, free.row)).toImmutableList()
            )
        }
        return workingPage
    }

    /**
     * Adapta las páginas al tamaño de grilla actual sin mutar la disposición guardada si ya entra,
     * o calculando un reflow temporal en memoria cuando el perfil tiene menos celdas.
     */
    fun adaptPagesForGrid(
        pages: List<HomePageModel>,
        cols: Int,
        rows: Int
    ): List<HomePageModel> {
        val allFit = pages.all { page ->
            page.items.all { item ->
                isWithinBounds(item.bounds, cols, rows) &&
                    !hasCollision(item.bounds, page.items, ignoreId = item.id)
            }
        }
        return if (allFit) pages else reflowPagesForGridChange(pages, cols, rows)
    }

    /**
     * Extrae las ubicaciones (página, columna, fila y spans) de cada ítem para persistirlas por perfil.
     */
    fun extractPlacementOverride(pages: List<HomePageModel>): ProfilePlacementOverride {
        val pageIds = pages.map { it.id }
        val placements = LinkedHashMap<String, ItemPlacement>()
        for (page in pages) {
            for (item in page.items) {
                placements[item.id] = ItemPlacement(
                    pageId = page.id,
                    col = item.col,
                    row = item.row,
                    colSpan = item.colSpan,
                    rowSpan = item.rowSpan
                )
            }
        }
        return ProfilePlacementOverride(pageIds = pageIds, placements = placements)
    }

    /**
     * Proyecta las páginas canónicas para un perfil dado usando su override si existe,
     * o haciendo reflow no destructivo si todavía no fue editado en ese perfil.
     */
    fun projectPagesForProfile(
        canonicalPages: List<HomePageModel>,
        override: ProfilePlacementOverride?,
        cols: Int,
        rows: Int
    ): List<HomePageModel> {
        if (override == null) {
            return adaptPagesForGrid(canonicalPages, cols, rows)
        }
        val safeCols = cols.coerceAtLeast(1)
        val safeRows = rows.coerceAtLeast(1)
        val canonicalItemsById = LinkedHashMap<String, GridItem>()
        for (page in canonicalPages) {
            for (item in page.items) {
                canonicalItemsById[item.id] = item
            }
        }

        val orderedPageIds = override.pageIds
            .ifEmpty { canonicalPages.map { it.id } }
            .distinct()
            .ifEmpty { listOf("page-1") }
        val pageBuckets = linkedMapOf<String, MutableList<GridItem>>()
        for (id in orderedPageIds) {
            pageBuckets[id] = mutableListOf()
        }

        val unplacedItems = mutableListOf<GridItem>()
        for ((itemId, item) in canonicalItemsById) {
            val placement = override.placements[itemId]
            if (placement == null) {
                unplacedItems += item
                continue
            }
            val targetBucket = pageBuckets.getOrPut(placement.pageId) { mutableListOf() }
            val positioned = fitItemSpanToGrid(
                withPlacement(item, placement.col, placement.row, placement.colSpan, placement.rowSpan),
                safeCols,
                safeRows
            )
            val currentPage = HomePageModel(id = placement.pageId, items = targetBucket)
            if (isWithinBounds(positioned.bounds, safeCols, safeRows) &&
                !hasCollision(positioned.bounds, targetBucket)
            ) {
                targetBucket += positioned
            } else {
                val fallback = placeItemOrFindFree(currentPage, positioned, safeCols, safeRows)
                if (fallback != null) {
                    targetBucket.clear()
                    targetBucket.addAll(fallback.items)
                } else {
                    unplacedItems += positioned
                }
            }
        }

        val resultPages = pageBuckets.entries.map { (id, items) ->
            HomePageModel(id = id, items = items.toList())
        }.toMutableList()

        for (rawExtra in unplacedItems) {
            val fitted = fitItemSpanToGrid(rawExtra, safeCols, safeRows)
            var placed = false
            for (idx in resultPages.indices) {
                val updated = placeItemOrFindFree(resultPages[idx], fitted, safeCols, safeRows)
                if (updated != null) {
                    resultPages[idx] = updated
                    placed = true
                    break
                }
            }
            if (!placed) {
                var extraIdx = resultPages.size + 1
                var extraId = "page-$extraIdx"
                while (resultPages.any { it.id == extraId }) {
                    extraIdx++
                    extraId = "page-$extraIdx"
                }
                resultPages += HomePageModel(id = extraId, items = listOf(fitted.movedTo(0, 0)))
            }
        }

        return adaptPagesForGrid(
            pages = resultPages.ifEmpty { listOf(HomePageModel(id = "page-1")) },
            cols = safeCols,
            rows = safeRows
        )
    }

    /**
     * Sincroniza altas, bajas y cambios de contenido (ej. carpetas) desde una mutación hecha en
     * otro perfil hacia las páginas canónicas sin alterar las posiciones ya guardadas en el layout canónico.
     */
    fun syncCanonicalMembership(
        canonicalPages: List<HomePageModel>,
        mutatedProfilePages: List<HomePageModel>,
        canonicalCols: Int,
        canonicalRows: Int
    ): List<HomePageModel> {
        val safeCols = canonicalCols.coerceAtLeast(1)
        val safeRows = canonicalRows.coerceAtLeast(1)
        val mutatedById = LinkedHashMap<String, GridItem>()
        val mutatedPageIdByItemId = HashMap<String, String>()
        for (page in mutatedProfilePages) {
            for (item in page.items) {
                mutatedById[item.id] = item
                mutatedPageIdByItemId[item.id] = page.id
            }
        }

        val existingIds = HashSet<String>()
        val updatedCanonical = canonicalPages.map { page ->
            val kept = page.items.mapNotNull { oldItem ->
                val mutated = mutatedById[oldItem.id] ?: return@mapNotNull null
                existingIds += oldItem.id
                // Conservamos col/row/span canónicos y actualizamos solo el contenido del ítem
                withPlacement(mutated, oldItem.col, oldItem.row, oldItem.colSpan, oldItem.rowSpan)
            }
            page.copy(items = kept.toImmutableList())
        }.toMutableList()
        if (updatedCanonical.isEmpty()) {
            updatedCanonical += HomePageModel(id = "page-1")
        }

        val newItems = mutatedById.values.filter { it.id !in existingIds }
        for (newItem in newItems) {
            val preferredPageId = mutatedPageIdByItemId[newItem.id]
            val preferredIdx = updatedCanonical.indexOfFirst { it.id == preferredPageId }
            var placed = false
            if (preferredIdx >= 0) {
                val updated = placeItemOrFindFree(updatedCanonical[preferredIdx], newItem, safeCols, safeRows)
                if (updated != null) {
                    updatedCanonical[preferredIdx] = updated
                    placed = true
                }
            }
            if (!placed) {
                for (idx in updatedCanonical.indices) {
                    val updated = placeItemOrFindFree(updatedCanonical[idx], newItem, safeCols, safeRows)
                    if (updated != null) {
                        updatedCanonical[idx] = updated
                        placed = true
                        break
                    }
                }
            }
            if (!placed) {
                var extraIdx = updatedCanonical.size + 1
                var extraId = "page-$extraIdx"
                while (updatedCanonical.any { it.id == extraId }) {
                    extraIdx++
                    extraId = "page-$extraIdx"
                }
                updatedCanonical += HomePageModel(id = extraId, items = listOf(newItem.movedTo(0, 0)))
            }
        }
        return updatedCanonical.toList()
    }

    fun prunePlacementOverrides(
        overrides: Map<LayoutProfile, ProfilePlacementOverride>,
        validItemIds: Set<String>
    ): Map<LayoutProfile, ProfilePlacementOverride> {
        if (overrides.isEmpty()) return emptyMap()
        return overrides.mapValues { (_, override) ->
            override.copy(placements = override.placements.filterKeys { it in validItemIds })
        }
    }

    private fun withPlacement(
        item: GridItem,
        col: Int,
        row: Int,
        colSpan: Int,
        rowSpan: Int
    ): GridItem = when (item) {
        is GridItem.AppItem -> item.copy(col = col, row = row)
        is GridItem.FolderItem -> item.copy(col = col, row = row)
        is GridItem.NativeWidgetItem -> item.copy(
            col = col,
            row = row,
            colSpan = colSpan.coerceAtLeast(1),
            rowSpan = rowSpan.coerceAtLeast(1)
        )
        is GridItem.WeatherClockWidgetItem -> item.copy(
            col = col,
            row = row,
            colSpan = colSpan.coerceAtLeast(1),
            rowSpan = rowSpan.coerceAtLeast(1)
        )
    }

    /**
     * Recalcula distribución al cambiar filas o columnas sin perder ningún elemento.
     */
    fun reflowPagesForGridChange(
        pages: List<HomePageModel>,
        newCols: Int,
        newRows: Int
    ): List<HomePageModel> {
        val safeCols = newCols.coerceAtLeast(1)
        val safeRows = newRows.coerceAtLeast(1)
        val result = pages.map { HomePageModel(id = it.id) }.toMutableList()
        if (result.isEmpty()) result.add(HomePageModel(id = "page-1"))

        val usedIds = result.map { it.id }.toMutableSet()
        pages.forEachIndexed { pageIndex, sourcePage ->
            var extraCounter = 1
            // Widgets primero para asegurarles lugar contiguo
            val sortedItems = sourcePage.items.sortedByDescending { it.colSpan * it.rowSpan }
            for (rawItem in sortedItems) {
                val fitted = fitItemSpanToGrid(rawItem, safeCols, safeRows)
                var placed = false

                // 1. Intentar mantener posición en la página original
                val targetPage = result[pageIndex]
                val tryExact = placeItemOrFindFree(targetPage, fitted, safeCols, safeRows)
                if (tryExact != null) {
                    result[pageIndex] = tryExact
                    placed = true
                }

                // 2. Buscar la primera celda libre en páginas siguientes existentes (sin heredar row/col de la página origen)
                if (!placed) {
                    for (idx in (pageIndex + 1) until result.size) {
                        val free = findFirstFreeCell(
                            page = result[idx],
                            cols = safeCols,
                            rows = safeRows,
                            colSpan = fitted.colSpan,
                            rowSpan = fitted.rowSpan
                        )
                        if (free != null) {
                            val nextTry = placeItem(
                                page = result[idx],
                                item = fitted.movedTo(free.col, free.row),
                                cols = safeCols,
                                rows = safeRows
                            )
                            if (nextTry != null) {
                                result[idx] = nextTry
                                placed = true
                                break
                            }
                        }
                    }
                }

                // 3. Crear página nueva determinista para no perder nunca el elemento
                if (!placed) {
                    var candidateId = "${sourcePage.id}#extra$extraCounter"
                    while (candidateId in usedIds) {
                        extraCounter++
                        candidateId = "${sourcePage.id}#extra$extraCounter"
                    }
                    usedIds += candidateId
                    extraCounter++
                    val extraPage = HomePageModel(
                        id = candidateId,
                        items = listOf(fitted.movedTo(0, 0))
                    )
                    result.add(extraPage)
                }
            }
        }
        return result.filterIndexed { idx, p -> idx == 0 || !p.id.contains("#extra") || p.items.isNotEmpty() }
    }

    private fun fitItemSpanToGrid(item: GridItem, cols: Int, rows: Int): GridItem = when (item) {
        is GridItem.NativeWidgetItem -> {
            val safeMaxCol = maxOf(item.maxColSpan, 1)
            val safeMaxRow = maxOf(item.maxRowSpan, 1)
            val safeMinCol = item.minColSpan.coerceIn(1, minOf(safeMaxCol, cols.coerceAtLeast(1)))
            val safeMinRow = item.minRowSpan.coerceIn(1, minOf(safeMaxRow, rows.coerceAtLeast(1)))
            item.copy(
                col = item.col.coerceIn(0, (cols - 1).coerceAtLeast(0)),
                row = item.row.coerceIn(0, (rows - 1).coerceAtLeast(0)),
                colSpan = item.colSpan.coerceIn(safeMinCol, minOf(safeMaxCol, cols.coerceAtLeast(1))),
                rowSpan = item.rowSpan.coerceIn(safeMinRow, minOf(safeMaxRow, rows.coerceAtLeast(1))),
                minColSpan = safeMinCol,
                minRowSpan = safeMinRow,
                maxColSpan = safeMaxCol,
                maxRowSpan = safeMaxRow
            )
        }
        is GridItem.WeatherClockWidgetItem -> item.copy(
            col = item.col.coerceIn(0, (cols - 1).coerceAtLeast(0)),
            row = item.row.coerceIn(0, (rows - 1).coerceAtLeast(0)),
            colSpan = item.colSpan.coerceIn(1, cols),
            rowSpan = item.rowSpan.coerceIn(1, rows)
        )
        else -> item.movedTo(
            item.col.coerceIn(0, (cols - 1).coerceAtLeast(0)),
            item.row.coerceIn(0, (rows - 1).coerceAtLeast(0))
        )
    }

    fun addPage(pages: List<HomePageModel>): List<HomePageModel> =
        pages + HomePageModel(id = "page-${UUID.randomUUID().toString().take(8)}")

    fun reorderPages(pages: List<HomePageModel>, fromIndex: Int, toIndex: Int): List<HomePageModel> {
        if (fromIndex !in pages.indices || toIndex !in pages.indices || fromIndex == toIndex) return pages
        val mutable = pages.toMutableList()
        val moved = mutable.removeAt(fromIndex)
        mutable.add(toIndex, moved)
        return mutable.toList()
    }

    fun deletePage(
        pages: List<HomePageModel>,
        pageId: String,
        policy: PageDeletionPolicy,
        cols: Int,
        rows: Int
    ): List<HomePageModel> {
        if (pages.size <= 1) return pages
        val idx = pages.indexOfFirst { it.id == pageId }
        if (idx == -1) return pages

        val removed = pages[idx]
        val remaining = pages.filterNot { it.id == pageId }.toMutableList()

        if (policy == PageDeletionPolicy.DELETE_ITEMS || removed.items.isEmpty()) {
            return remaining.toList()
        }

        val preferredIdx = when (policy) {
            PageDeletionPolicy.MOVE_TO_ADJACENT -> (idx - 1).coerceIn(0, remaining.lastIndex)
            PageDeletionPolicy.MOVE_TO_FIRST -> 0
            PageDeletionPolicy.DELETE_ITEMS -> 0
        }

        for (item in removed.items) {
            var placed = false
            // Empezar por la página preferida y luego recorrer las demás
            val order = listOf(preferredIdx) + remaining.indices.filter { it != preferredIdx }
            for (targetIdx in order) {
                val updated = placeItemOrFindFree(remaining[targetIdx], item, cols, rows)
                if (updated != null) {
                    remaining[targetIdx] = updated
                    placed = true
                    break
                }
            }
            if (!placed) {
                val fitted = fitItemSpanToGrid(item, cols.coerceAtLeast(1), rows.coerceAtLeast(1))
                remaining.add(
                    HomePageModel(
                        id = "page-${UUID.randomUUID().toString().take(8)}",
                        items = listOf(fitted.movedTo(0, 0))
                    )
                )
            }
        }
        return remaining.toList()
    }

    /**
     * Sincroniza apps instaladas con las páginas y el dock:
     * - Quita apps desinstaladas u ocultas de páginas, carpetas y dock.
     * - Agrega apps recién instaladas (que no estén en dock, páginas, carpetas ni ocultas) en la primera celda libre.
     */
    fun reconcileInstalledApps(
        pages: List<HomePageModel>,
        dockItems: List<DockItem>,
        installedApps: List<InstalledApp>,
        hiddenPackages: Set<String>,
        cols: Int,
        rows: Int,
        autoDeleteEmptyFolders: Boolean = true
    ): ReconcileResult {
        // Si PackageManager devolvió vacío por un fallo transitorio, no destruimos la disposición guardada
        if (installedApps.isEmpty()) {
            return ReconcileResult(pages = pages, dockItems = dockItems)
        }
        val appByKey = installedApps.associateBy { it.componentKey }
        val appByPkg = installedApps.groupBy { it.packageName }

        fun isAvailable(componentKey: String, packageName: String): Boolean {
            if (packageName in hiddenPackages) return false
            return if ('/' in componentKey) {
                appByKey.containsKey(componentKey)
            } else {
                // Fallback para claves legacy v1 sin clase de actividad
                appByPkg.containsKey(packageName)
            }
        }

        fun resolveComponentKey(componentKey: String, packageName: String): String {
            if (appByKey.containsKey(componentKey)) return componentKey
            if ('/' !in componentKey) {
                return appByPkg[packageName]?.firstOrNull()?.componentKey ?: componentKey
            }
            return componentKey
        }

        val dockKeys = mutableSetOf<String>()
        val cleanedDock = dockItems.mapNotNull { item ->
            when (item) {
                is DockItem.DockApp -> {
                    if (!isAvailable(item.componentKey, item.packageName)) null
                    else {
                        val resolved = resolveComponentKey(item.componentKey, item.packageName)
                        if (!dockKeys.add(resolved)) null
                        else item.copy(componentKey = resolved)
                    }
                }
                is DockItem.DockFolder -> {
                    val validKeys = item.appKeys.mapNotNull { key ->
                        val pkg = key.substringBefore('/')
                        if (!isAvailable(key, pkg)) null
                        else resolveComponentKey(key, pkg).takeIf { dockKeys.add(it) }
                    }
                    if (validKeys.isEmpty() && autoDeleteEmptyFolders) null else item.copy(appKeys = validKeys)
                }
            }
        }

        val placedKeys = dockKeys.toMutableSet()
        val cleanedPages = pages.map { page ->
            val validItems = page.items.mapNotNull { item ->
                when (item) {
                    is GridItem.AppItem -> {
                        if (!isAvailable(item.componentKey, item.packageName)) null
                        else {
                            val resolved = resolveComponentKey(item.componentKey, item.packageName)
                            // Las actividades fijadas en el dock o ya presentes en otra celda no deben duplicarse
                            if (!placedKeys.add(resolved)) null
                            else item.copy(componentKey = resolved)
                        }
                    }
                    is GridItem.FolderItem -> {
                        val validKeys = item.appKeys.mapNotNull { key ->
                            val pkg = key.substringBefore('/')
                            if (!isAvailable(key, pkg)) null
                            else resolveComponentKey(key, pkg).takeIf { placedKeys.add(it) }
                        }
                        if (validKeys.isEmpty() && autoDeleteEmptyFolders) null else item.copy(appKeys = validKeys.toImmutableList())
                    }
                    is GridItem.NativeWidgetItem,
                    is GridItem.WeatherClockWidgetItem -> item
                }
            }
            page.copy(items = validItems.toImmutableList())
        }.ifEmpty { listOf(HomePageModel(id = "page-1")) }.toMutableList()

        val missingApps = installedApps.filter { app ->
            app.packageName !in hiddenPackages && app.componentKey !in placedKeys
        }

        for (app in missingApps) {
            val newItem = GridItem.AppItem(
                id = "app-${UUID.randomUUID().toString().take(8)}",
                componentKey = app.componentKey,
                packageName = app.packageName,
                col = 0,
                row = 0
            )
            var placed = false
            for (i in cleanedPages.indices) {
                val free = findFirstFreeCell(cleanedPages[i], cols, rows, 1, 1)
                if (free != null) {
                    cleanedPages[i] = cleanedPages[i].copy(
                        items = (cleanedPages[i].items + newItem.movedTo(free.col, free.row)).toImmutableList()
                    )
                    placed = true
                    break
                }
            }
            if (!placed) {
                cleanedPages.add(
                    HomePageModel(
                        id = "page-${UUID.randomUUID().toString().take(8)}",
                        items = listOf(newItem.movedTo(0, 0))
                    )
                )
            }
        }

        return ReconcileResult(
            pages = cleanedPages.toList(),
            dockItems = cleanedDock
        )
    }

    /**
     * Reúne todas las claves componentKey ya ubicadas en páginas, carpetas de página, dock y carpetas del dock.
     */
    fun collectPlacedComponentKeys(
        pages: List<HomePageModel>,
        dockItems: List<DockItem>
    ): Set<String> = buildSet {
        for (page in pages) {
            for (item in page.items) {
                when (item) {
                    is GridItem.AppItem -> add(item.componentKey)
                    is GridItem.FolderItem -> addAll(item.appKeys)
                    is GridItem.NativeWidgetItem,
                    is GridItem.WeatherClockWidgetItem -> Unit
                }
            }
        }
        for (dockItem in dockItems) {
            when (dockItem) {
                is DockItem.DockApp -> add(dockItem.componentKey)
                is DockItem.DockFolder -> addAll(dockItem.appKeys)
            }
        }
    }

    /**
     * Indica si una app ya está colocada en cualquier página, carpeta de página, dock o carpeta del dock.
     */
    fun isAppPlaced(
        pages: List<HomePageModel>,
        dockItems: List<DockItem>,
        componentKey: String
    ): Boolean = componentKey in collectPlacedComponentKeys(pages, dockItems)

    /**
     * Filtra las apps visibles dejando únicamente aquellas que todavía no están ubicadas en ningún lugar del launcher.
     */
    fun filterAddableApps(
        visibleApps: List<InstalledApp>,
        pages: List<HomePageModel>,
        dockItems: List<DockItem>
    ): List<InstalledApp> {
        val placed = collectPlacedComponentKeys(pages, dockItems)
        return visibleApps.filter { it.componentKey !in placed }
    }

    /**
     * Garantiza invariantes estructurales de persistencia sin destruir layouts válidos de otros perfiles:
     * IDs únicos, widgets válidos, coordenadas no negativas, spans válidos, apps sin duplicar y cero superposiciones.
     */
    fun sanitizeStateInvariants(
        state: LauncherPersistedState,
        activeProfile: LayoutProfile? = null
    ): LauncherPersistedState {
        val targetProfile = activeProfile ?: LayoutProfile.COMPACT_PORTRAIT
        val normDockConfig = state.dockConfigFor(targetProfile).normalized()
        val normDockConfigs = LayoutProfile.entries.associateWith { state.dockConfigFor(it).normalized() }
        val seenDockIds = mutableSetOf<String>()
        val seenAppKeys = mutableSetOf<String>()

        val maxDockSlotsAcrossProfiles = maxOf(
            normDockConfig.maxSlots,
            normDockConfigs.values.maxOfOrNull { it.maxSlots } ?: normDockConfig.maxSlots
        )

        val sanitizedDock = state.dockItems
            .take(maxDockSlotsAcrossProfiles)
            .mapNotNull { item ->
                val safeId = uniqueId(item.id, "dock", seenDockIds)
                when (item) {
                    is DockItem.DockApp -> {
                        val key = item.componentKey.trim()
                        val pkg = item.packageName.trim().ifBlank { key.substringBefore('/') }
                        if (key.isEmpty() || pkg.isEmpty() || !seenAppKeys.add(key)) null
                        else item.copy(id = safeId, componentKey = key, packageName = pkg)
                    }
                    is DockItem.DockFolder -> {
                        val keys = item.appKeys.asSequence()
                            .map { it.trim() }
                            .filter { it.isNotEmpty() && seenAppKeys.add(it) }
                            .toList()
                        item.copy(
                            id = safeId,
                            name = item.name.trim().ifEmpty { "Carpeta" },
                            appKeys = keys
                        )
                    }
                }
            }

        val seenPageIds = mutableSetOf<String>()
        val seenItemIds = mutableSetOf<String>()
        val seenWidgetIds = mutableSetOf<Int>()
        val maxProfileCols = LayoutProfile.entries.maxOf { state.gridConfigFor(it).columns }.coerceAtLeast(4)
        val maxProfileRows = LayoutProfile.entries.maxOf { state.gridConfigFor(it).rows }.coerceAtLeast(5)
        // Sin perfil activo explícito, solo auto-eliminamos carpetas vacías si todos los perfiles lo tienen activado
        val autoDeleteEmpty = activeProfile?.let { state.gridConfigFor(it).autoDeleteEmptyFolders }
            ?: LayoutProfile.entries.all { state.gridConfigFor(it).autoDeleteEmptyFolders }

        val overflowItems = mutableListOf<GridItem>()
        val sanitizedPages = state.pages.ifEmpty { listOf(HomePageModel(id = "page-1")) }.map { page ->
            val safePageId = uniqueId(page.id, "page", seenPageIds)
            val placedOnPage = mutableListOf<GridItem>()
            val pageCols = maxOf(maxProfileCols, page.items.maxOfOrNull { it.col + it.colSpan } ?: maxProfileCols)
            val pageRows = maxOf(maxProfileRows, page.items.maxOfOrNull { it.row + it.rowSpan } ?: maxProfileRows)

            for (rawItem in page.items) {
                val normalized = sanitizeGridItem(
                    item = rawItem,
                    seenItemIds = seenItemIds,
                    seenAppKeys = seenAppKeys,
                    seenWidgetIds = seenWidgetIds,
                    autoDeleteEmptyFolders = autoDeleteEmpty
                ) ?: continue

                if (!hasCollision(normalized.bounds, placedOnPage)) {
                    placedOnPage += normalized
                } else {
                    val free = findFirstFreeCell(
                        page = HomePageModel(safePageId, placedOnPage),
                        cols = pageCols,
                        rows = pageRows,
                        colSpan = normalized.colSpan,
                        rowSpan = normalized.rowSpan
                    )
                    if (free != null) {
                        placedOnPage += normalized.movedTo(free.col, free.row)
                    } else {
                        overflowItems += normalized
                    }
                }
            }
            HomePageModel(id = safePageId, items = placedOnPage.toList())
        }.toMutableList()

        for (extra in overflowItems) {
            var placed = false
            for (idx in sanitizedPages.indices) {
                val updated = placeItemOrFindFree(sanitizedPages[idx], extra, maxProfileCols, maxProfileRows)
                if (updated != null) {
                    sanitizedPages[idx] = updated
                    placed = true
                    break
                }
            }
            if (!placed) {
                val pageId = uniqueId("", "page", seenPageIds)
                sanitizedPages.add(HomePageModel(id = pageId, items = listOf(extra.movedTo(0, 0))))
            }
        }

        val finalPages = sanitizedPages.toList().ifEmpty { listOf(HomePageModel(id = "page-1")) }
        val validItemIds = finalPages.asSequence().flatMap { it.items.asSequence() }.map { it.id }.toSet()
        return state.copy(
            pages = finalPages,
            placementOverridesByProfile = prunePlacementOverrides(state.placementOverridesByProfile, validItemIds),
            dockItems = sanitizedDock,
            dockConfigsByProfile = normDockConfigs
        )
    }

    private fun uniqueId(rawId: String, prefix: String, seen: MutableSet<String>): String {
        val candidate = rawId.trim()
        if (candidate.isNotEmpty() && seen.add(candidate)) return candidate
        var generated: String
        do {
            generated = "$prefix-${UUID.randomUUID().toString().take(8)}"
        } while (!seen.add(generated))
        return generated
    }

    private fun sanitizeGridItem(
        item: GridItem,
        seenItemIds: MutableSet<String>,
        seenAppKeys: MutableSet<String>,
        seenWidgetIds: MutableSet<Int>,
        autoDeleteEmptyFolders: Boolean
    ): GridItem? {
        val safeCol = item.col.coerceAtLeast(0)
        val safeRow = item.row.coerceAtLeast(0)
        return when (item) {
            is GridItem.AppItem -> {
                val key = item.componentKey.trim()
                val pkg = item.packageName.trim().ifBlank { key.substringBefore('/') }
                if (key.isEmpty() || pkg.isEmpty() || !seenAppKeys.add(key)) return null
                item.copy(
                    id = uniqueId(item.id, "app", seenItemIds),
                    componentKey = key,
                    packageName = pkg,
                    col = safeCol,
                    row = safeRow
                )
            }
            is GridItem.FolderItem -> {
                val keys = item.appKeys.asSequence()
                    .map { it.trim() }
                    .filter { it.isNotEmpty() && seenAppKeys.add(it) }
                    .toList()
                if (keys.isEmpty() && autoDeleteEmptyFolders && item.appKeys.isNotEmpty()) return null
                item.copy(
                    id = uniqueId(item.id, "folder", seenItemIds),
                    name = item.name.trim().ifEmpty { "Carpeta" },
                    appKeys = keys.toImmutableList(),
                    col = safeCol,
                    row = safeRow
                )
            }
            is GridItem.NativeWidgetItem -> {
                if (item.appWidgetId < 0 || item.providerComponent.isBlank() || !seenWidgetIds.add(item.appWidgetId)) {
                    return null
                }
                val safeMinCol = item.minColSpan.coerceAtLeast(1)
                val safeMinRow = item.minRowSpan.coerceAtLeast(1)
                val safeMaxCol = maxOf(item.maxColSpan.coerceAtLeast(1), safeMinCol)
                val safeMaxRow = maxOf(item.maxRowSpan.coerceAtLeast(1), safeMinRow)
                item.copy(
                    id = uniqueId(item.id, "widget", seenItemIds),
                    providerComponent = item.providerComponent.trim(),
                    col = safeCol,
                    row = safeRow,
                    colSpan = item.colSpan.coerceIn(safeMinCol, safeMaxCol),
                    rowSpan = item.rowSpan.coerceIn(safeMinRow, safeMaxRow),
                    minColSpan = safeMinCol,
                    minRowSpan = safeMinRow,
                    maxColSpan = safeMaxCol,
                    maxRowSpan = safeMaxRow
                )
            }
            is GridItem.WeatherClockWidgetItem -> item.copy(
                id = uniqueId(item.id, "weather-clock", seenItemIds),
                col = safeCol,
                row = safeRow,
                colSpan = item.colSpan.coerceAtLeast(1),
                rowSpan = item.rowSpan.coerceAtLeast(1)
            )
        }
    }

    /**
     * Indica si una celda puntual de la página está libre de ítems (apps, carpetas o widgets).
     */
    fun isCellEmpty(page: HomePageModel, col: Int, row: Int): Boolean {
        if (col < 0 || row < 0) return false
        val target = CellBounds(col = col, row = row, colSpan = 1, rowSpan = 1)
        return page.items.none { it.bounds.intersects(target) }
    }

    /**
     * Ordena carpetas y apps en una página según [sortMode], manteniendo los widgets en su lugar.
     */
    fun sortPageItems(
        page: HomePageModel,
        appsByKey: Map<String, InstalledApp>,
        cols: Int,
        rows: Int,
        descending: Boolean = false,
        sortMode: AppSortMode = if (descending) AppSortMode.ALPHABETICAL_DESC else AppSortMode.ALPHABETICAL_ASC,
        launchCounts: Map<String, Int> = emptyMap()
    ): HomePageModel = sortAllPages(
        pages = listOf(page),
        appsByKey = appsByKey,
        cols = cols,
        rows = rows,
        descending = descending,
        sortMode = sortMode,
        launchCounts = launchCounts
    ).first()

    /**
     * Ordena globalmente carpetas y apps de todas las páginas según [sortMode] y las compacta sin dejar
     * espacios vacíos, manteniendo los widgets en sus páginas y celdas originales.
     */
    fun sortAllPages(
        pages: List<HomePageModel>,
        appsByKey: Map<String, InstalledApp>,
        cols: Int,
        rows: Int,
        descending: Boolean = false,
        sortMode: AppSortMode = if (descending) AppSortMode.ALPHABETICAL_DESC else AppSortMode.ALPHABETICAL_ASC,
        launchCounts: Map<String, Int> = emptyMap()
    ): List<HomePageModel> {
        if (sortMode == AppSortMode.MANUAL) return pages
        val safePages = pages.ifEmpty { listOf(HomePageModel(id = "page-1")) }
        val workingPages = safePages.map { page ->
            val widgets = page.items.filter {
                it is GridItem.NativeWidgetItem || it is GridItem.WeatherClockWidgetItem
            }
            HomePageModel(id = page.id, items = widgets)
        }.toMutableList()

        val allSortable = safePages.flatMap { page ->
            page.items.filter { it is GridItem.AppItem || it is GridItem.FolderItem }
        }

        val comparator = Comparator<GridItem> { a, b ->
            val labelA = when (a) {
                is GridItem.FolderItem -> AppSearchEngine.normalizeText(a.name)
                is GridItem.AppItem -> appsByKey[a.componentKey]?.normalizedLabel
                    ?: AppSearchEngine.normalizeText(a.packageName)
                else -> ""
            }
            val labelB = when (b) {
                is GridItem.FolderItem -> AppSearchEngine.normalizeText(b.name)
                is GridItem.AppItem -> appsByKey[b.componentKey]?.normalizedLabel
                    ?: AppSearchEngine.normalizeText(b.packageName)
                else -> ""
            }
            val groupA = if (a is GridItem.FolderItem) 0 else 1
            val groupB = if (b is GridItem.FolderItem) 0 else 1
            if (groupA != groupB) {
                groupA.compareTo(groupB)
            } else if (sortMode == AppSortMode.MOST_USED) {
                val usageA = when (a) {
                    is GridItem.AppItem -> launchCounts[a.componentKey] ?: 0
                    is GridItem.FolderItem -> a.appKeys.sumOf { launchCounts[it] ?: 0 }
                    else -> 0
                }
                val usageB = when (b) {
                    is GridItem.AppItem -> launchCounts[b.componentKey] ?: 0
                    is GridItem.FolderItem -> b.appKeys.sumOf { launchCounts[it] ?: 0 }
                    else -> 0
                }
                val usageCmp = usageB.compareTo(usageA)
                if (usageCmp != 0) usageCmp else labelA.compareTo(labelB)
            } else {
                val cmp = labelA.compareTo(labelB)
                if (sortMode == AppSortMode.ALPHABETICAL_DESC) -cmp else cmp
            }
        }

        for (item in allSortable.sortedWith(comparator)) {
            var placed = false
            for (i in workingPages.indices) {
                val free = findFirstFreeCell(workingPages[i], cols, rows, item.colSpan, item.rowSpan)
                if (free != null) {
                    workingPages[i] = workingPages[i].copy(
                        items = (workingPages[i].items + item.movedTo(free.col, free.row)).toImmutableList()
                    )
                    placed = true
                    break
                }
            }
            if (!placed) {
                workingPages.add(
                    HomePageModel(
                        id = "page-${UUID.randomUUID().toString().take(8)}",
                        items = listOf(item.movedTo(0, 0))
                    )
                )
            }
        }

        // Eliminamos páginas que hayan quedado completamente vacías (conservando al menos 1)
        val compacted = workingPages.filterIndexed { idx, p -> idx == 0 || p.items.isNotEmpty() }
        return compacted.ifEmpty { listOf(HomePageModel(id = "page-1")) }
    }

    /**
     * Mueve un ítem a targetPageIndex; si esa página está llena, desplaza los ítems 1x1 necesarios
     * hacia las páginas siguientes en cascada sin dejar widgets multicelda fuera de límites ni superpuestos.
     */
    fun moveItemToPageWithCascade(
        pages: List<HomePageModel>,
        fromPageId: String,
        itemId: String,
        targetPageIndex: Int,
        cols: Int,
        rows: Int
    ): List<HomePageModel> {
        if (targetPageIndex < 0) return pages
        val fromPage = pages.firstOrNull { it.id == fromPageId } ?: return pages
        val moving = fromPage.items.firstOrNull { it.id == itemId } ?: return pages
        if (pages.getOrNull(targetPageIndex)?.id == fromPageId) return pages

        val working = pages.map { p ->
            if (p.id == fromPageId) p.copy(items = p.items.filterNot { it.id == itemId }.toImmutableList()) else p
        }.toMutableList()

        val clampedMoving = clampItemSpans(moving, cols, rows)
        if (targetPageIndex !in working.indices) {
            working.add(
                HomePageModel(
                    id = "page-${UUID.randomUUID().toString().take(8)}",
                    items = listOf(clampedMoving.movedTo(0, 0))
                )
            )
            return working.toList()
        }

        val queue = ArrayDeque<Pair<GridItem, Int>>()
        queue.addLast(clampedMoving to targetPageIndex)

        while (queue.isNotEmpty()) {
            val (rawCarry, startIdx) = queue.removeFirst()
            val carry = clampItemSpans(rawCarry, cols, rows)

            var idx = startIdx
            var handled = false
            while (!handled) {
                if (idx >= working.size) {
                    working.add(
                        HomePageModel(
                            id = "page-${UUID.randomUUID().toString().take(8)}",
                            items = listOf(carry.movedTo(0, 0))
                        )
                    )
                    handled = true
                    continue
                }

                val current = working[idx]
                val placed = placeItemOrFindFree(current, carry, cols, rows)
                if (placed != null) {
                    working[idx] = placed
                    handled = true
                } else if (carry.colSpan == 1 && carry.rowSpan == 1) {
                    // Página llena: desplazamos el último ítem 1x1 (abajo a la derecha) hacia la página siguiente
                    val victim = current.items
                        .filter { it.colSpan == 1 && it.rowSpan == 1 }
                        .maxWithOrNull(compareBy<GridItem> { it.row }.thenBy { it.col })
                    if (victim != null) {
                        working[idx] = current.copy(
                            items = (current.items.filterNot { it.id == victim.id } +
                                carry.movedTo(victim.col, victim.row)).toImmutableList()
                        )
                        queue.addLast(victim to (idx + 1))
                        handled = true
                    } else {
                        // Si solo hay widgets multicelda en esa página, probamos en la siguiente
                        idx++
                    }
                } else {
                    // Ítem multicelda en página llena: buscamos una posición válida dentro de la grilla
                    // desplazando únicamente ítems 1x1 que se superpongan; si choca con otro widget, pasamos de página.
                    val displacement = findMultiCellDisplacement(current, carry, cols, rows)
                    if (displacement != null) {
                        val (targetBounds, victims) = displacement
                        val victimIds = victims.mapTo(mutableSetOf()) { it.id }
                        working[idx] = current.copy(
                            items = (current.items.filterNot { it.id in victimIds } +
                                carry.movedTo(targetBounds.col, targetBounds.row)).toImmutableList()
                        )
                        victims.forEach { v -> queue.addLast(v to (idx + 1)) }
                        handled = true
                    } else {
                        idx++
                    }
                }
            }
        }
        return pruneEmptyPages(working)
    }

    /**
     * Elimina páginas que quedaron vacías al sacar o borrar su último elemento, conservando siempre al menos una.
     */
    fun pruneEmptyPages(pages: List<HomePageModel>): List<HomePageModel> {
        if (pages.size <= 1) return pages
        val nonEmpty = pages.filter { it.items.isNotEmpty() }
        return if (nonEmpty.isNotEmpty()) nonEmpty else listOf(pages.first())
    }

    private fun clampItemSpans(item: GridItem, cols: Int, rows: Int): GridItem {
        val maxCols = cols.coerceAtLeast(1)
        val maxRows = rows.coerceAtLeast(1)
        if (item.colSpan <= maxCols && item.rowSpan <= maxRows) return item
        val newColSpan = item.colSpan.coerceIn(1, maxCols)
        val newRowSpan = item.rowSpan.coerceIn(1, maxRows)
        return when (item) {
            is GridItem.NativeWidgetItem -> item.copy(colSpan = newColSpan, rowSpan = newRowSpan)
            is GridItem.WeatherClockWidgetItem -> item.copy(colSpan = newColSpan, rowSpan = newRowSpan)
            is GridItem.AppItem, is GridItem.FolderItem -> item
        }
    }

    private fun findMultiCellDisplacement(
        page: HomePageModel,
        carry: GridItem,
        cols: Int,
        rows: Int
    ): Pair<CellBounds, List<GridItem>>? {
        for (row in (rows - carry.rowSpan) downTo 0) {
            for (col in (cols - carry.colSpan) downTo 0) {
                val candidate = CellBounds(col, row, carry.colSpan, carry.rowSpan)
                if (!isWithinBounds(candidate, cols, rows)) continue
                val colliding = page.items.filter { it.bounds.intersects(candidate) }
                if (colliding.all { it.colSpan == 1 && it.rowSpan == 1 }) {
                    return candidate to colliding
                }
            }
        }
        return null
    }
}
