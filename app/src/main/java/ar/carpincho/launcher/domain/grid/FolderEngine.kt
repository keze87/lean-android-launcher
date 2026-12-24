/**
 * Qué hace: Motor puro para crear, editar, renombrar, reordenar y vaciar carpetas dentro de las páginas y el dock.
 * Cómo se usa: Llamar a sus métodos desde LauncherViewModel sin mutar estado directamente en la UI.
 */
package ar.carpincho.launcher.domain.grid

import ar.carpincho.launcher.domain.model.DockItem
import ar.carpincho.launcher.domain.model.GridItem
import ar.carpincho.launcher.domain.model.HomePageModel
import ar.carpincho.launcher.domain.search.AppSearchEngine
import kotlinx.collections.immutable.toImmutableList
import java.util.UUID

object FolderEngine {

    fun createFolderFromApps(
        page: HomePageModel,
        sourceAppId: String,
        targetAppId: String,
        defaultName: String = "Carpeta",
        labelLookup: ((String) -> String)? = null
    ): HomePageModel? {
        if (sourceAppId == targetAppId) return null
        val source = page.items.firstOrNull { it.id == sourceAppId } as? GridItem.AppItem ?: return null
        val target = page.items.firstOrNull { it.id == targetAppId } as? GridItem.AppItem ?: return null

        val rawKeys = listOf(target.componentKey, source.componentKey).distinct()
        val sortedKeys = if (labelLookup != null) {
            rawKeys.sortedBy { AppSearchEngine.normalizeText(labelLookup(it)) }
        } else {
            rawKeys
        }
        val folder = GridItem.FolderItem(
            id = "folder-${UUID.randomUUID().toString().take(8)}",
            name = defaultName.trim().ifEmpty { "Carpeta" },
            appKeys = sortedKeys,
            col = target.col,
            row = target.row
        )
        val remaining = page.items.filterNot { it.id == sourceAppId || it.id == targetAppId }
        return page.copy(items = (remaining + folder).toImmutableList())
    }

    fun createFolderFromContext(
        page: HomePageModel,
        appId: String,
        name: String = "Carpeta"
    ): HomePageModel? {
        val target = page.items.firstOrNull { it.id == appId } as? GridItem.AppItem ?: return null
        val folder = GridItem.FolderItem(
            id = "folder-${UUID.randomUUID().toString().take(8)}",
            name = name.trim().ifEmpty { "Carpeta" },
            appKeys = listOf(target.componentKey),
            col = target.col,
            row = target.row
        )
        return page.copy(items = (page.items.filterNot { it.id == appId } + folder).toImmutableList())
    }

    fun addAppToFolder(
        page: HomePageModel,
        folderId: String,
        componentKey: String,
        labelLookup: ((String) -> String)? = null
    ): HomePageModel =
        page.copy(
            items = page.items.map { item ->
                if (item is GridItem.FolderItem && item.id == folderId && componentKey !in item.appKeys) {
                    val next = item.appKeys + componentKey
                    val sorted = if (labelLookup != null) {
                        next.sortedBy { AppSearchEngine.normalizeText(labelLookup(it)) }
                    } else {
                        next
                    }
                    item.copy(appKeys = sorted.toImmutableList())
                } else {
                    item
                }
            }.toImmutableList()
        )

    /**
     * Mueve una app (desde cualquier página, otra carpeta o buscador) dentro de una carpeta existente en targetPageId,
     * evitando duplicados si ya existía suelta o en otra carpeta de página.
     */
    fun moveAppToFolderAcrossPages(
        pages: List<HomePageModel>,
        sourcePageId: String?,
        sourceAppId: String?,
        componentKey: String,
        targetPageId: String,
        targetFolderId: String,
        labelLookup: ((String) -> String)? = null,
        autoDeleteEmpty: Boolean = true
    ): List<HomePageModel> {
        return pages.map { page ->
            val cleanedItems = page.items.mapNotNull { item ->
                when {
                    sourcePageId != null && sourceAppId != null && page.id == sourcePageId && item.id == sourceAppId -> null
                    sourceAppId == null && item is GridItem.AppItem && item.componentKey == componentKey -> null
                    item is GridItem.FolderItem && !(page.id == targetPageId && item.id == targetFolderId) -> {
                        val nextKeys = item.appKeys.filterNot { it == componentKey }
                        if (nextKeys.isEmpty() && autoDeleteEmpty) null
                        else if (nextKeys.size == item.appKeys.size) item
                        else item.copy(appKeys = nextKeys.toImmutableList())
                    }
                    else -> item
                }
            }
            val cleanedPage = page.copy(items = cleanedItems.toImmutableList())
            if (cleanedPage.id == targetPageId) {
                addAppToFolder(cleanedPage, targetFolderId, componentKey, labelLookup)
            } else {
                cleanedPage
            }
        }
    }

    fun removeAppFromFolder(
        page: HomePageModel,
        folderId: String,
        componentKey: String,
        autoDeleteEmpty: Boolean
    ): HomePageModel {
        val updatedItems = page.items.mapNotNull { item ->
            if (item is GridItem.FolderItem && item.id == folderId) {
                val nextKeys = item.appKeys.filterNot { it == componentKey }
                if (nextKeys.isEmpty() && autoDeleteEmpty) null else item.copy(appKeys = nextKeys.toImmutableList())
            } else {
                item
            }
        }
        return page.copy(items = updatedItems.toImmutableList())
    }

    fun reorderFolderApps(
        page: HomePageModel,
        folderId: String,
        fromIndex: Int,
        toIndex: Int
    ): HomePageModel = page.copy(
        items = page.items.map { item ->
            if (item is GridItem.FolderItem &&
                item.id == folderId &&
                fromIndex in item.appKeys.indices &&
                toIndex in item.appKeys.indices &&
                fromIndex != toIndex
            ) {
                val mutable = item.appKeys.toMutableList()
                val moved = mutable.removeAt(fromIndex)
                mutable.add(toIndex, moved)
                item.copy(appKeys = mutable.toImmutableList())
            } else {
                item
            }
        }.toImmutableList()
    )

    fun renameFolder(page: HomePageModel, folderId: String, newName: String): HomePageModel {
        val clean = newName.trim().ifEmpty { "Carpeta" }
        return page.copy(
            items = page.items.map { item ->
                if (item is GridItem.FolderItem && item.id == folderId) item.copy(name = clean) else item
            }.toImmutableList()
        )
    }

    fun extractAppToPage(
        page: HomePageModel,
        folderId: String,
        componentKey: String,
        cols: Int,
        rows: Int,
        autoDeleteEmpty: Boolean
    ): HomePageModel {
        val folder = page.items.firstOrNull { it.id == folderId } as? GridItem.FolderItem ?: return page
        if (componentKey !in folder.appKeys) return page

        val pageWithoutApp = removeAppFromFolder(page, folderId, componentKey, autoDeleteEmpty)
        val free = GridEngine.findFirstFreeCell(pageWithoutApp, cols, rows, 1, 1) ?: return page
        val extracted = GridItem.AppItem(
            id = "app-${UUID.randomUUID().toString().take(8)}",
            componentKey = componentKey,
            packageName = componentKey.substringBefore('/'),
            col = free.col,
            row = free.row
        )
        return pageWithoutApp.copy(items = (pageWithoutApp.items + extracted).toImmutableList())
    }

    fun extractAppToDock(
        page: HomePageModel,
        folderId: String,
        componentKey: String,
        dockItems: List<DockItem>,
        maxDockSlots: Int,
        autoDeleteEmpty: Boolean
    ): Pair<HomePageModel, List<DockItem>> {
        if (dockItems.size >= maxDockSlots) return page to dockItems
        val folder = page.items.firstOrNull { it.id == folderId } as? GridItem.FolderItem ?: return page to dockItems
        if (componentKey !in folder.appKeys) return page to dockItems

        val dockApp = DockItem.DockApp(
            id = "dock-${UUID.randomUUID().toString().take(8)}",
            componentKey = componentKey,
            packageName = componentKey.substringBefore('/')
        )
        val updatedDock = DockEngine.addItemToDock(dockItems, dockApp, maxDockSlots)
        if (updatedDock == dockItems) return page to dockItems

        val updatedPage = removeAppFromFolder(page, folderId, componentKey, autoDeleteEmpty)
        return updatedPage to updatedDock
    }
}
