/**
 * Qué hace: Motor puro para administrar el dock persistente (agregar, quitar, reordenar y redimensionar slots).
 * Cómo se usa: Llamar a sus funciones puras desde LauncherViewModel al editar el dock.
 */
package ar.carpincho.launcher.domain.grid

import ar.carpincho.launcher.domain.model.DockItem
import ar.carpincho.launcher.domain.model.GridItem
import ar.carpincho.launcher.domain.model.HomePageModel
import ar.carpincho.launcher.domain.search.AppSearchEngine
import java.util.UUID

object DockEngine {

    fun isAppInDock(dockItems: List<DockItem>, componentKey: String): Boolean =
        dockItems.any { item ->
            when (item) {
                is DockItem.DockApp -> item.componentKey == componentKey
                is DockItem.DockFolder -> componentKey in item.appKeys
            }
        }

    fun addItemToDock(
        dockItems: List<DockItem>,
        item: DockItem,
        maxSlots: Int
    ): List<DockItem> {
        if (dockItems.size >= maxSlots) return dockItems
        val duplicate = when (item) {
            is DockItem.DockApp -> isAppInDock(dockItems, item.componentKey)
            is DockItem.DockFolder -> dockItems.any { it.id == item.id }
        }
        if (duplicate) return dockItems
        return dockItems + item
    }

    fun removeItemFromDock(dockItems: List<DockItem>, itemId: String): List<DockItem> =
        dockItems.filterNot { it.id == itemId }

    fun reorderDockItems(dockItems: List<DockItem>, fromIndex: Int, toIndex: Int): List<DockItem> {
        if (fromIndex !in dockItems.indices || toIndex !in dockItems.indices || fromIndex == toIndex) {
            return dockItems
        }
        val mutable = dockItems.toMutableList()
        val moved = mutable.removeAt(fromIndex)
        mutable.add(toIndex, moved)
        return mutable.toList()
    }

    /**
     * Ajusta la cantidad máxima de slots del dock y devuelve los ítems excedentes para reubicarlos en páginas.
     */
    fun resizeDock(
        dockItems: List<DockItem>,
        newMaxSlots: Int
    ): Pair<List<DockItem>, List<DockItem>> {
        val safeMax = newMaxSlots.coerceIn(1, 12)
        if (dockItems.size <= safeMax) return dockItems to emptyList()
        return dockItems.take(safeMax) to dockItems.drop(safeMax)
    }

    fun renameDockFolder(dockItems: List<DockItem>, folderId: String, newName: String): List<DockItem> {
        val clean = newName.trim().ifEmpty { "Carpeta" }
        return dockItems.map { item ->
            if (item is DockItem.DockFolder && item.id == folderId) item.copy(name = clean) else item
        }
    }

    fun reorderDockFolderApps(
        dockItems: List<DockItem>,
        folderId: String,
        fromIndex: Int,
        toIndex: Int
    ): List<DockItem> = dockItems.map { item ->
        if (item is DockItem.DockFolder && item.id == folderId) {
            if (fromIndex !in item.appKeys.indices || toIndex !in item.appKeys.indices || fromIndex == toIndex) {
                item
            } else {
                val mutable = item.appKeys.toMutableList()
                val moved = mutable.removeAt(fromIndex)
                mutable.add(toIndex, moved)
                item.copy(appKeys = mutable.toList())
            }
        } else {
            item
        }
    }

    fun addAppToDockFolder(
        dockItems: List<DockItem>,
        folderId: String,
        componentKey: String,
        labelLookup: ((String) -> String)? = null
    ): List<DockItem> = dockItems.map { item ->
        if (item is DockItem.DockFolder && item.id == folderId && componentKey !in item.appKeys) {
            val next = item.appKeys + componentKey
            val sorted = if (labelLookup != null) next.sortedBy { AppSearchEngine.normalizeText(labelLookup(it)) } else next
            item.copy(appKeys = sorted)
        } else {
            item
        }
    }

    fun removeAppFromDockFolder(
        dockItems: List<DockItem>,
        folderId: String,
        componentKey: String,
        autoDeleteEmpty: Boolean
    ): List<DockItem> = dockItems.mapNotNull { item ->
        if (item is DockItem.DockFolder && item.id == folderId) {
            val next = item.appKeys.filterNot { it == componentKey }
            if (next.isEmpty() && autoDeleteEmpty) null else item.copy(appKeys = next)
        } else {
            item
        }
    }

    /**
     * Achica el dock y reubica todo el overflow (apps y carpetas) buscando lugar en todas las páginas o creando una nueva.
     */
    fun applyDockResizeWithOverflow(
        pages: List<HomePageModel>,
        dockItems: List<DockItem>,
        newMaxSlots: Int,
        cols: Int,
        rows: Int
    ): ReconcileResult {
        val (keptDock, overflow) = resizeDock(dockItems, newMaxSlots)
        if (overflow.isEmpty()) {
            return ReconcileResult(pages = pages, dockItems = keptDock)
        }
        val working = pages.ifEmpty { listOf(HomePageModel(id = "page-1")) }.toMutableList()
        for (item in overflow) {
            val gridItem: GridItem = when (item) {
                is DockItem.DockApp -> GridItem.AppItem(
                    id = "app-${UUID.randomUUID().toString().take(8)}",
                    componentKey = item.componentKey,
                    packageName = item.packageName,
                    col = 0,
                    row = 0
                )
                is DockItem.DockFolder -> GridItem.FolderItem(
                    id = "folder-${UUID.randomUUID().toString().take(8)}",
                    name = item.name,
                    appKeys = item.appKeys,
                    col = 0,
                    row = 0
                )
            }
            var placed = false
            for (i in working.indices) {
                val updated = GridEngine.placeItemOrFindFree(working[i], gridItem, cols, rows)
                if (updated != null) {
                    working[i] = updated
                    placed = true
                    break
                }
            }
            if (!placed) {
                working.add(
                    HomePageModel(
                        id = "page-${UUID.randomUUID().toString().take(8)}",
                        items = listOf(gridItem)
                    )
                )
            }
        }
        return ReconcileResult(pages = working.toList(), dockItems = keptDock)
    }
}
