/**
 * Qué hace: Mutador de espacio de trabajo (páginas, grilla, carpetas, dock, ordenamiento y apps ocultas).
 * Cómo se usa: Instanciar y delegar desde AppContainer para mantener el contenedor principal liviano.
 */
package ar.carpincho.launcher

import ar.carpincho.launcher.R

import ar.carpincho.launcher.domain.grid.DockEngine
import ar.carpincho.launcher.domain.grid.FolderEngine
import ar.carpincho.launcher.domain.grid.GridEngine
import ar.carpincho.launcher.domain.model.AppSortMode
import ar.carpincho.launcher.domain.model.CellBounds
import ar.carpincho.launcher.domain.model.DockConfig
import ar.carpincho.launcher.domain.model.DockItem
import ar.carpincho.launcher.domain.model.GridConfig
import ar.carpincho.launcher.domain.model.GridItem
import ar.carpincho.launcher.domain.model.HomePageModel
import ar.carpincho.launcher.domain.model.InstalledApp
import ar.carpincho.launcher.domain.model.LauncherPersistedState
import ar.carpincho.launcher.domain.model.LayoutProfile
import ar.carpincho.launcher.domain.model.PageDeletionPolicy
import ar.carpincho.launcher.domain.model.defaultWeatherClockSpanFor
import ar.carpincho.launcher.domain.model.normalizeHiddenPackages
import ar.carpincho.launcher.state.AddAppOutcome
import ar.carpincho.launcher.state.LauncherStateManager
import ar.carpincho.launcher.state.StateMutation
import ar.carpincho.launcher.widgets.WidgetManagerController
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.coroutines.flow.StateFlow
import java.util.UUID

class WorkspaceMutator(
    private val stateManager: LauncherStateManager,
    private val activeProfile: StateFlow<LayoutProfile>,
    private val installedApps: StateFlow<List<InstalledApp>>,
    private val appsByKey: StateFlow<ImmutableMap<String, InstalledApp>>,
    private val widgetController: WidgetManagerController,
    private val showToast: (String) -> Unit,
    private val resolveString: (Int, Array<out Any>) -> String = { _, _ -> "" }
) {
    private fun showToastRes(resId: Int, vararg args: Any) {
        val text = resolveString(resId, args)
        if (text.isNotEmpty()) showToast(text)
    }

    fun hidePackage(packageName: String) {
        stateManager.updateState { current ->
            val nextHidden = normalizeHiddenPackages(current.hiddenPackages + packageName)
            reconcileAndSort(
                current = current,
                nextPages = current.pages,
                nextDock = current.dockItems,
                nextHidden = nextHidden,
                reconcileBothLayouts = true
            )
        }
        showToastRes(R.string.toast_app_hidden)
    }

    fun unhidePackage(packageName: String) {
        stateManager.updateState { current ->
            val nextHidden = current.hiddenPackages - packageName
            reconcileAndSort(
                current = current,
                nextPages = current.pages,
                nextDock = current.dockItems,
                nextHidden = nextHidden,
                reconcileBothLayouts = true
            )
        }
    }

    private fun reconcileInactiveLayoutIfPresent(
        state: LauncherPersistedState,
        hiddenPackages: Set<String>,
        inactiveIsExpanded: Boolean
    ): LauncherPersistedState {
        val targetPages = if (inactiveIsExpanded) {
            state.expandedPages ?: return state
        } else {
            if (state.expandedPages == null) return state
            state.pages
        }
        val profile = if (inactiveIsExpanded) {
            if (activeProfile.value.isExpandedLayout) activeProfile.value else LayoutProfile.EXPANDED_LANDSCAPE
        } else {
            if (activeProfile.value.isExpandedLayout) LayoutProfile.COMPACT_PORTRAIT else activeProfile.value
        }
        val cfg = state.gridConfigFor(profile)
        val reconciled = GridEngine.reconcileInstalledApps(
            pages = targetPages,
            dockItems = state.dockItems,
            installedApps = installedApps.value,
            hiddenPackages = hiddenPackages,
            cols = cfg.columns,
            rows = cfg.rows,
            autoDeleteEmptyFolders = cfg.autoDeleteEmptyFolders
        )
        val pruned = GridEngine.pruneEmptyPages(reconciled.pages)
        val sorted = if (state.sortMode == AppSortMode.MANUAL) {
            pruned
        } else {
            GridEngine.sortAllPages(
                pages = pruned,
                appsByKey = this.appsByKey.value,
                cols = cfg.columns,
                rows = cfg.rows,
                sortMode = state.sortMode,
                launchCounts = state.appLaunchCounts
            )
        }
        return if (inactiveIsExpanded) {
            state.copy(expandedPages = sorted)
        } else {
            state.copy(pages = sorted)
        }
    }

    private fun reconcileExpandedLayoutIfPresent(
        state: LauncherPersistedState,
        hiddenPackages: Set<String>
    ): LauncherPersistedState = reconcileInactiveLayoutIfPresent(
        state = state,
        hiddenPackages = hiddenPackages,
        inactiveIsExpanded = true
    )

    fun addPage() {
        stateManager.updateState { current ->
            val profile = activeProfile.value
            current.withPagesFor(profile, GridEngine.addPage(current.pagesFor(profile)))
        }
    }

    fun reorderPages(fromIndex: Int, toIndex: Int) {
        stateManager.updateState { current ->
            val profile = activeProfile.value
            current.withPagesFor(profile, GridEngine.reorderPages(current.pagesFor(profile), fromIndex, toIndex))
        }
    }

    fun deletePage(pageId: String, policy: PageDeletionPolicy) {
        val outcome = stateManager.mutatePagesAtomically(targetDisplayPageId = pageId) { current, resolvedId ->
            if (current.pages.size <= 1) {
                return@mutatePagesAtomically StateMutation(current, DeletePageOutcome(emptyList(), rejected = true))
            }
            val targetPage = current.pages.firstOrNull { it.id == resolvedId }
            val widgetsToDelete = if (policy == PageDeletionPolicy.DELETE_ITEMS && targetPage != null) {
                targetPage.items.filterIsInstance<GridItem.NativeWidgetItem>().map { it.appWidgetId }
            } else {
                emptyList()
            }
            val cfg = current.gridConfigFor(activeProfile.value)
            val nextPages = GridEngine.deletePage(current.pages, resolvedId, policy, cfg.columns, cfg.rows)
            StateMutation(
                nextState = current.copy(pages = nextPages),
                result = DeletePageOutcome(widgetsToDelete, rejected = false)
            )
        }
        outcome.deletedWidgetIds.forEach { widgetController.deleteWidgetId(it) }
        if (outcome.rejected) {
            showToastRes(R.string.toast_cannot_delete_only_page)
        }
    }

    fun moveGridItem(
        fromPageId: String,
        itemId: String,
        toPageId: String,
        targetCol: Int,
        targetRow: Int
    ): Boolean {
        if (activeProfile.value.isDerivedOnlyLayout) {
            showToastRes(R.string.toast_edit_disabled_compact_landscape)
            return false
        }
        var previousSortMode = AppSortMode.MANUAL
        val moved = stateManager.mutatePagesAtomically(
            targetDisplayPageId = fromPageId,
            itemId = itemId
        ) { current, resolvedFromId ->
            previousSortMode = current.sortMode
            val resolvedToId = if (toPageId == fromPageId) resolvedFromId else toPageId
            val cfg = current.gridConfigFor(activeProfile.value)
            val nextPages = GridEngine.moveItem(
                pages = current.pages,
                fromPageId = resolvedFromId,
                itemId = itemId,
                toPageId = resolvedToId,
                targetCol = targetCol,
                targetRow = targetRow,
                cols = cfg.columns,
                rows = cfg.rows
            ) ?: return@mutatePagesAtomically StateMutation(current, false)
            val prunedPages = if (resolvedFromId != resolvedToId) GridEngine.pruneEmptyPages(nextPages) else nextPages
            StateMutation(
                nextState = current.copy(pages = prunedPages, sortMode = AppSortMode.MANUAL),
                result = true
            )
        }
        if (moved) notifyAutoSortDisabledIfNeeded(previousSortMode)
        return moved
    }

    fun moveItemToPage(
        fromPageId: String,
        itemId: String,
        targetPageIndex: Int
    ): Boolean {
        if (activeProfile.value.isDerivedOnlyLayout) {
            showToastRes(R.string.toast_edit_disabled_compact_landscape)
            return false
        }
        var previousSortMode = AppSortMode.MANUAL
        val outcome = stateManager.mutatePagesAtomically(
            targetDisplayPageId = fromPageId,
            itemId = itemId
        ) { current, resolvedFromId ->
            previousSortMode = current.sortMode
            val cfg = current.gridConfigFor(activeProfile.value)
            val nextPages = GridEngine.moveItemToPageWithCascade(
                pages = current.pages,
                fromPageId = resolvedFromId,
                itemId = itemId,
                targetPageIndex = targetPageIndex,
                cols = cfg.columns,
                rows = cfg.rows
            )
            if (nextPages == current.pages) {
                StateMutation(current, MovePageOutcome(moved = false, finalPageCount = current.pages.size))
            } else {
                StateMutation(
                    nextState = current.copy(pages = nextPages, sortMode = AppSortMode.MANUAL),
                    result = MovePageOutcome(moved = true, finalPageCount = nextPages.size)
                )
            }
        }
        if (outcome.moved) {
            if (previousSortMode != AppSortMode.MANUAL) {
                showToastRes(R.string.toast_sort_manual)
            } else {
                showToastRes(R.string.toast_moved_to_page, targetPageIndex.coerceIn(0, outcome.finalPageCount - 1) + 1)
            }
        }
        return outcome.moved
    }

    fun removeGridItem(pageId: String, itemId: String) {
        val removedWidgetId = stateManager.mutatePagesAtomically(
            targetDisplayPageId = pageId,
            itemId = itemId
        ) { current, resolvedId ->
            val page = current.pages.firstOrNull { it.id == resolvedId }
                ?: return@mutatePagesAtomically StateMutation(current, null)
            val item = page.items.firstOrNull { it.id == itemId }
                ?: return@mutatePagesAtomically StateMutation(current, null)
            val widgetId = (item as? GridItem.NativeWidgetItem)?.appWidgetId
            val nextPages = GridEngine.pruneEmptyPages(
                current.pages.map {
                    if (it.id == resolvedId) it.copy(items = it.items.filterNot { g -> g.id == itemId }.toImmutableList()) else it
                }
            )
            StateMutation(applyAutoSort(current.copy(pages = nextPages)), widgetId)
        }
        removedWidgetId?.let { widgetController.deleteWidgetId(it) }
    }

    fun addAppToPage(app: InstalledApp, pageIndex: Int): AddAppOutcome {
        val appsByKey = this.appsByKey.value
        return stateManager.addAppToPageIfAbsent(app, pageIndex, appsByKey)
    }

    fun addBuiltInWeatherWidget(pageIndex: Int): Boolean {
        val candidateId = "weather-clock-${UUID.randomUUID().toString().take(6)}"
        return stateManager.mutatePagesByIndexAtomically(pageIndex) { current, safeIdx ->
            val cfg = current.gridConfigFor(activeProfile.value)
            val (colSpan, rowSpan) = defaultWeatherClockSpanFor(cfg.columns)
            val widget = GridItem.WeatherClockWidgetItem(
                id = candidateId,
                col = 0,
                row = 0,
                colSpan = colSpan,
                rowSpan = rowSpan
            )
            val updated = GridEngine.placeItemOrFindFree(current.pages[safeIdx], widget, cfg.columns, cfg.rows)
                ?: return@mutatePagesByIndexAtomically StateMutation(current, false)
            val nextPages = current.pages.toMutableList().apply { set(safeIdx, updated) }
            StateMutation(
            nextState = current.copy(pages = nextPages, sortMode = AppSortMode.MANUAL),
            result = true
        )
        }
    }

    fun placeNativeWidget(
        appWidgetId: Int,
        providerComponent: String,
        colSpan: Int,
        rowSpan: Int,
        minColSpan: Int,
        minRowSpan: Int,
        maxColSpan: Int,
        maxRowSpan: Int,
        targetPageIndex: Int
    ): Boolean {
        val fallbackPageId = "page-${UUID.randomUUID().toString().take(8)}"
        stateManager.runWhenLoaded {
            stateManager.updatePagesByIndexAtomically(targetPageIndex) { current, safeIdx ->
                val cfg = current.gridConfigFor(activeProfile.value)
                val safeMinCol = minColSpan.coerceIn(1, cfg.columns)
                val safeMinRow = minRowSpan.coerceIn(1, cfg.rows)
                val widget = GridItem.NativeWidgetItem(
                    id = "widget-$appWidgetId",
                    appWidgetId = appWidgetId,
                    providerComponent = providerComponent,
                    col = 0,
                    row = 0,
                    colSpan = colSpan.coerceIn(safeMinCol, cfg.columns),
                    rowSpan = rowSpan.coerceIn(safeMinRow, cfg.rows),
                    minColSpan = minColSpan.coerceAtLeast(1),
                    minRowSpan = minRowSpan.coerceAtLeast(1),
                    maxColSpan = maxOf(maxColSpan, minColSpan).coerceAtLeast(1),
                    maxRowSpan = maxOf(maxRowSpan, minRowSpan).coerceAtLeast(1)
                )
                val updated = GridEngine.placeItemOrFindFree(current.pages[safeIdx], widget, cfg.columns, cfg.rows)
                val nextPages = if (updated != null) {
                    current.pages.toMutableList().apply { set(safeIdx, updated) }
                } else {
                    current.pages + HomePageModel(
                        id = fallbackPageId,
                        items = listOf(widget)
                    )
                }
                current.copy(pages = nextPages)
            }
        }
        return true
    }

    fun resizeWidget(pageId: String, itemId: String, newBounds: CellBounds): Boolean =
        stateManager.mutatePagesAtomically(
            targetDisplayPageId = pageId,
            itemId = itemId
        ) { current, resolvedId ->
            val cfg = current.gridConfigFor(activeProfile.value)
            val targetPage = current.pages.firstOrNull { it.id == resolvedId }
                ?: return@mutatePagesAtomically StateMutation(current, false)
            val resizedPage = GridEngine.resizeWidget(targetPage, itemId, newBounds, cfg.columns, cfg.rows)
                ?: return@mutatePagesAtomically StateMutation(current, false)
            val nextPages = current.pages.map { if (it.id == resolvedId) resizedPage else it }
            StateMutation(
            nextState = current.copy(pages = nextPages, sortMode = AppSortMode.MANUAL),
            result = true
        )
        }

    fun updateGridConfig(profile: LayoutProfile, newConfig: GridConfig) {
        val normalized = newConfig.normalized()
        stateManager.updateState(immediate = false) { current ->
            val nextMap = current.gridConfigsByProfile + (profile to normalized)
            when {
                profile.isDerivedOnlyLayout -> current.copy(gridConfigsByProfile = nextMap)
                profile.isExpandedLayout -> {
                    val nextExpanded = current.expandedPages?.let { expanded ->
                        GridEngine.reflowPagesForGridChange(expanded, normalized.columns, normalized.rows)
                    }
                    current.copy(expandedPages = nextExpanded, gridConfigsByProfile = nextMap)
                }
                else -> {
                    val nextPages = GridEngine.reflowPagesForGridChange(
                        current.pages,
                        normalized.columns,
                        normalized.rows
                    )
                    applyAutoSort(current.copy(pages = nextPages, gridConfigsByProfile = nextMap))
                }
            }
        }
    }

    fun mergeAppsIntoFolder(pageId: String, sourceAppId: String, targetAppId: String, name: String = "Carpeta") {
        val appsByKey = this.appsByKey.value
        stateManager.updatePagesAtomically(targetDisplayPageId = pageId, itemId = targetAppId) { current, resolvedId ->
            val page = current.pages.firstOrNull { it.id == resolvedId } ?: return@updatePagesAtomically current
            val lookup: ((String) -> String)? = if (current.sortMode == AppSortMode.MANUAL) {
                null
            } else {
                { key -> appsByKey[key]?.normalizedLabel ?: key }
            }
            val updated = FolderEngine.createFolderFromApps(
                page = page,
                sourceAppId = sourceAppId,
                targetAppId = targetAppId,
                defaultName = name,
                labelLookup = lookup
            ) ?: return@updatePagesAtomically current
            applyAutoSort(current.copy(pages = current.pages.map { if (it.id == resolvedId) updated else it }))
        }
    }

    fun dropAppIntoFolder(pageId: String, sourceAppId: String, targetFolderId: String) {
        val appsByKey = this.appsByKey.value
        stateManager.updatePagesAtomically(targetDisplayPageId = pageId, itemId = targetFolderId) { current, resolvedId ->
            val page = current.pages.firstOrNull { it.id == resolvedId } ?: return@updatePagesAtomically current
            val sourceApp = page.items.firstOrNull { it.id == sourceAppId } as? GridItem.AppItem
                ?: return@updatePagesAtomically current
            val lookup: ((String) -> String)? = if (current.sortMode == AppSortMode.MANUAL) {
                null
            } else {
                { key -> appsByKey[key]?.normalizedLabel ?: key }
            }
            val withAdded = FolderEngine.addAppToFolder(
                page = page,
                folderId = targetFolderId,
                componentKey = sourceApp.componentKey,
                labelLookup = lookup
            )
            val cleaned = withAdded.copy(items = withAdded.items.filterNot { it.id == sourceAppId }.toImmutableList())
            applyAutoSort(current.copy(pages = current.pages.map { if (it.id == resolvedId) cleaned else it }))
        }
    }

    fun wrapAppInFolder(pageId: String, appId: String, name: String = "Carpeta") {
        stateManager.updatePagesAtomically(targetDisplayPageId = pageId, itemId = appId) { current, resolvedId ->
            val page = current.pages.firstOrNull { it.id == resolvedId } ?: return@updatePagesAtomically current
            val updated = FolderEngine.createFolderFromContext(page, appId, name) ?: return@updatePagesAtomically current
            applyAutoSort(current.copy(pages = current.pages.map { if (it.id == resolvedId) updated else it }))
        }
    }

    fun moveAppToExistingFolder(
        sourcePageId: String?,
        sourceAppId: String?,
        componentKey: String,
        targetPageId: String,
        targetFolderId: String
    ) {
        if (targetPageId == "dock") {
            addAppToFolder("dock", targetFolderId, componentKey)
            return
        }
        val appsByKey = this.appsByKey.value
        stateManager.updatePagesAtomically(
            targetDisplayPageId = targetPageId,
            itemId = targetFolderId
        ) { current, resolvedTargetPageId ->
            val autoDelete = current.gridConfigFor(activeProfile.value).autoDeleteEmptyFolders
            val cleanedDock = removeAppFromDockPlacements(current.dockItems, componentKey, autoDelete)
            val lookup: ((String) -> String)? = if (current.sortMode == AppSortMode.MANUAL) {
                null
            } else {
                { key -> appsByKey[key]?.normalizedLabel ?: key }
            }
            val nextPages = GridEngine.pruneEmptyPages(
                FolderEngine.moveAppToFolderAcrossPages(
                    pages = current.pages,
                    sourcePageId = sourcePageId,
                    sourceAppId = sourceAppId,
                    componentKey = componentKey,
                    targetPageId = resolvedTargetPageId,
                    targetFolderId = targetFolderId,
                    labelLookup = lookup,
                    autoDeleteEmpty = autoDelete
                )
            )
            applyAutoSort(current.copy(pages = nextPages, dockItems = cleanedDock))
        }
    }

    fun renameFolder(pageId: String, folderId: String, newName: String) {
        stateManager.updatePagesAtomically(targetDisplayPageId = pageId, itemId = folderId) { current, resolvedId ->
            if (resolvedId == "dock") {
                return@updatePagesAtomically current.copy(
                    dockItems = DockEngine.renameDockFolder(current.dockItems, folderId, newName)
                )
            }
            val nextPages = current.pages.map { page ->
                if (page.id == resolvedId) FolderEngine.renameFolder(page, folderId, newName) else page
            }
            applyAutoSort(current.copy(pages = nextPages))
        }
    }

    fun reorderFolderApps(pageId: String, folderId: String, fromIndex: Int, toIndex: Int) {
        stateManager.updatePagesAtomically(targetDisplayPageId = pageId, itemId = folderId) { current, resolvedId ->
            if (resolvedId == "dock") {
                return@updatePagesAtomically current.copy(
                    dockItems = DockEngine.reorderDockFolderApps(current.dockItems, folderId, fromIndex, toIndex)
                )
            }
            val nextPages = current.pages.map { page ->
                if (page.id == resolvedId) FolderEngine.reorderFolderApps(page, folderId, fromIndex, toIndex) else page
            }
            current.copy(pages = nextPages)
        }
    }

    fun addAppToFolder(pageId: String, folderId: String, componentKey: String) {
        val appsByKey = this.appsByKey.value
        stateManager.updatePagesAtomically(targetDisplayPageId = pageId, itemId = folderId) { current, resolvedId ->
            val autoDelete = current.gridConfigFor(activeProfile.value).autoDeleteEmptyFolders
            val lookup: ((String) -> String)? = if (current.sortMode == AppSortMode.MANUAL) {
                null
            } else {
                { key -> appsByKey[key]?.normalizedLabel ?: key }
            }
            if (resolvedId == "dock") {
                val dockWithoutOther = removeAppFromDockPlacements(
                    dockItems = current.dockItems,
                    componentKey = componentKey,
                    autoDeleteEmpty = autoDelete,
                    exceptFolderId = folderId
                )
                val nextDock = DockEngine.addAppToDockFolder(
                    dockItems = dockWithoutOther,
                    folderId = folderId,
                    componentKey = componentKey,
                    labelLookup = lookup
                )
                return@updatePagesAtomically reconcileAndSort(
                    current = current,
                    nextPages = current.pages,
                    nextDock = nextDock,
                    nextHidden = current.hiddenPackages,
                    reconcileBothLayouts = true
                )
            }
            val cleanedDock = removeAppFromDockPlacements(current.dockItems, componentKey, autoDelete)
            val nextPages = FolderEngine.moveAppToFolderAcrossPages(
                pages = current.pages,
                sourcePageId = null,
                sourceAppId = null,
                componentKey = componentKey,
                targetPageId = resolvedId,
                targetFolderId = folderId,
                labelLookup = lookup,
                autoDeleteEmpty = autoDelete
            )
            applyAutoSort(current.copy(pages = nextPages, dockItems = cleanedDock))
        }
    }

    fun extractFolderAppToPage(pageId: String, folderId: String, componentKey: String) {
        val candidateAppId = "app-${UUID.randomUUID().toString().take(8)}"
        val candidatePageId = "page-${UUID.randomUUID().toString().take(8)}"
        val extractedPageIdx = stateManager.mutatePagesAtomically(
            targetDisplayPageId = pageId,
            itemId = folderId
        ) { current, resolvedId ->
            val cfg = current.gridConfigFor(activeProfile.value)
            val autoDelete = cfg.autoDeleteEmptyFolders
            if (resolvedId == "dock") {
                val nextDock = DockEngine.removeAppFromDockFolder(current.dockItems, folderId, componentKey, autoDelete)
                val nextState = reconcileAndSort(
                    current = current,
                    nextPages = current.pages,
                    nextDock = nextDock,
                    nextHidden = current.hiddenPackages,
                    reconcileBothLayouts = true
                )
                return@mutatePagesAtomically StateMutation(nextState, -1)
            }
            var targetIdx = -1
            val directPages = current.pages.mapIndexed { idx, page ->
                if (page.id == resolvedId) {
                    val extracted = FolderEngine.extractAppToPage(
                        page = page,
                        folderId = folderId,
                        componentKey = componentKey,
                        cols = cfg.columns,
                        rows = cfg.rows,
                        autoDeleteEmpty = autoDelete
                    )
                    if (extracted != page) targetIdx = idx
                    extracted
                } else {
                    page
                }
            }
            if (targetIdx >= 0) {
                return@mutatePagesAtomically StateMutation(applyAutoSort(current.copy(pages = directPages)), targetIdx)
            }
            val pkg = componentKey.substringBefore('/')
            val looseApp = GridItem.AppItem(
                id = candidateAppId,
                componentKey = componentKey,
                packageName = pkg,
                col = 0,
                row = 0
            )
            val cleanedPages = current.pages.map { page ->
                if (page.id == resolvedId) FolderEngine.removeAppFromFolder(page, folderId, componentKey, autoDelete)
                else page
            }.toMutableList()
            for (i in cleanedPages.indices) {
                val placed = GridEngine.placeItemOrFindFree(cleanedPages[i], looseApp, cfg.columns, cfg.rows)
                if (placed != null) {
                    cleanedPages[i] = placed
                    targetIdx = i
                    break
                }
            }
            if (targetIdx < 0) {
                cleanedPages.add(HomePageModel(id = candidatePageId, items = listOf(looseApp)))
                targetIdx = cleanedPages.lastIndex
            }
            StateMutation(applyAutoSort(current.copy(pages = cleanedPages)), targetIdx)
        }
        if (extractedPageIdx >= 0) {
            showToastRes(R.string.toast_app_moved_to_page, extractedPageIdx + 1)
        }
    }

    fun extractFolderAppToDock(pageId: String, folderId: String, componentKey: String) {
        val dockFull = stateManager.mutatePagesAtomically(
            targetDisplayPageId = pageId,
            itemId = folderId
        ) { current, resolvedId ->
            val cfg = current.gridConfigFor(activeProfile.value)
            val page = current.pages.firstOrNull { it.id == resolvedId }
                ?: return@mutatePagesAtomically StateMutation(current, false)
            val (updatedPage, updatedDock) = FolderEngine.extractAppToDock(
                page = page,
                folderId = folderId,
                componentKey = componentKey,
                dockItems = current.dockItems,
                maxDockSlots = current.dockConfigFor(activeProfile.value).maxSlots,
                autoDeleteEmpty = cfg.autoDeleteEmptyFolders
            )
            if (updatedDock == current.dockItems) {
                return@mutatePagesAtomically StateMutation(current, true)
            }
            val nextPages = current.pages.map { if (it.id == resolvedId) updatedPage else it }
            StateMutation(applyAutoSort(current.copy(pages = nextPages, dockItems = updatedDock)), false)
        }
        if (dockFull) {
            showToastRes(R.string.toast_dock_full)
        }
    }

    fun addAppToDock(app: InstalledApp, targetIndex: Int? = null) {
        val candidateDockId = "dock-${UUID.randomUUID().toString().take(8)}"
        val added = stateManager.mutateState { current ->
            val dockItem = DockItem.DockApp(
                id = candidateDockId,
                componentKey = app.componentKey,
                packageName = app.packageName
            )
            val appended = DockEngine.addItemToDock(
                current.dockItems,
                dockItem,
                current.dockConfigFor(activeProfile.value).maxSlots
            )
            if (appended == current.dockItems) {
                return@mutateState StateMutation(current, false)
            }
            val nextDock = if (targetIndex != null && targetIndex in 0 until appended.lastIndex) {
                DockEngine.reorderDockItems(appended, appended.lastIndex, targetIndex)
            } else {
                appended
            }
            val nextState = reconcileAndSort(
                current = current,
                nextPages = current.pages,
                nextDock = nextDock,
                nextHidden = current.hiddenPackages,
                reconcileBothLayouts = true
            )
            StateMutation(nextState, true)
        }
        if (added) {
            showToastRes(R.string.toast_app_pinned_dock, app.label)
        } else {
            showToastRes(R.string.toast_dock_full_or_exists)
        }
    }

    fun removeFromDock(dockItemId: String) {
        stateManager.updateState { current ->
            val nextDock = DockEngine.removeItemFromDock(current.dockItems, dockItemId)
            reconcileAndSort(
                current = current,
                nextPages = current.pages,
                nextDock = nextDock,
                nextHidden = current.hiddenPackages,
                reconcileBothLayouts = true
            )
        }
    }

    /**
     * Mueve una app o carpeta de la grilla al dock respetando el límite de lugares configurado.
     */
    fun moveGridItemToDock(pageId: String, itemId: String): Boolean {
        var previousSortMode = AppSortMode.MANUAL
        var movedDockKeys: Set<String> = emptySet()
        val moved = stateManager.mutatePagesAtomically(
            targetDisplayPageId = pageId,
            itemId = itemId
        ) { current, resolvedPageId ->
            previousSortMode = current.sortMode
            val page = current.pages.firstOrNull { it.id == resolvedPageId }
                ?: return@mutatePagesAtomically StateMutation(current, false)
            val sourceItem = page.items.firstOrNull { it.id == itemId }
                ?: return@mutatePagesAtomically StateMutation(current, false)
            val dockCandidate: DockItem = when (sourceItem) {
                is GridItem.AppItem -> DockItem.DockApp(
                    id = "dock-${UUID.randomUUID().toString().take(8)}",
                    componentKey = sourceItem.componentKey,
                    packageName = sourceItem.packageName
                )
                is GridItem.FolderItem -> DockItem.DockFolder(
                    id = "dock-folder-${UUID.randomUUID().toString().take(8)}",
                    name = sourceItem.name,
                    appKeys = sourceItem.appKeys,
                    coverAppKey = sourceItem.coverAppKey
                )
                else -> return@mutatePagesAtomically StateMutation(current, false)
            }
            val maxSlots = current.dockConfigFor(activeProfile.value).maxSlots
            val nextDock = DockEngine.addItemToDock(current.dockItems, dockCandidate, maxSlots)
            if (nextDock == current.dockItems) {
                return@mutatePagesAtomically StateMutation(current, false)
            }
            movedDockKeys = when (dockCandidate) {
                is DockItem.DockApp -> setOf(dockCandidate.componentKey)
                is DockItem.DockFolder -> dockCandidate.appKeys.toSet()
            }
            val nextPages = GridEngine.pruneEmptyPages(
                current.pages.map { p ->
                    if (p.id == resolvedPageId) {
                        p.copy(items = p.items.filterNot { it.id == itemId }.toImmutableList())
                    } else {
                        p
                    }
                }
            )
            StateMutation(
                nextState = current.copy(pages = nextPages, dockItems = nextDock, sortMode = AppSortMode.MANUAL),
                result = true
            )
        }
        if (moved && movedDockKeys.isNotEmpty()) {
            removeKeysFromInactiveLayout(movedDockKeys)
        }
        if (moved) {
            notifyAutoSortDisabledIfNeeded(previousSortMode)
        } else {
            showToastRes(R.string.toast_dock_item_full_or_exists)
        }
        return moved
    }

    private fun removeKeysFromInactiveLayout(componentKeys: Set<String>) {
        if (componentKeys.isEmpty()) return
        val isExpandedActive = activeProfile.value.isExpandedLayout
        stateManager.updateState { current ->
            val targetPages = if (isExpandedActive) current.pages else current.expandedPages ?: return@updateState current
            val cleaned = GridEngine.pruneEmptyPages(
                targetPages.map { p ->
                    val filtered = p.items.mapNotNull { item ->
                        when (item) {
                            is GridItem.AppItem -> item.takeUnless { it.componentKey in componentKeys }
                            is GridItem.FolderItem -> {
                                val nextApps = item.appKeys.filterNot { it in componentKeys }
                                if (nextApps.isEmpty()) null else item.copy(appKeys = nextApps.toImmutableList())
                            }
                            else -> item
                        }
                    }
                    if (filtered.size == p.items.size && filtered == p.items) p
                    else p.copy(items = filtered.toImmutableList())
                }
            )
            if (isExpandedActive) current.copy(pages = cleaned) else current.copy(expandedPages = cleaned)
        }
    }

    fun setFolderCoverApp(pageId: String, folderId: String, coverAppKey: String?) {
        if (pageId == "dock") {
            stateManager.mutateState { current ->
                StateMutation(
                    current.copy(
                        dockItems = current.dockItems.map { item ->
                            if (item is DockItem.DockFolder && item.id == folderId) {
                                item.copy(coverAppKey = coverAppKey?.takeIf { it in item.appKeys })
                            } else {
                                item
                            }
                        }
                    ),
                    Unit
                )
            }
            return
        }
        stateManager.mutatePagesAtomically(targetDisplayPageId = pageId) { current, resolvedPageId ->
            val nextPages = current.pages.map { page ->
                if (page.id != resolvedPageId) page
                else page.copy(
                    items = page.items.map { item ->
                        if (item is GridItem.FolderItem && item.id == folderId) {
                            item.copy(coverAppKey = coverAppKey?.takeIf { it in item.appKeys })
                        } else {
                            item
                        }
                    }.toImmutableList()
                )
            }
            StateMutation(current.copy(pages = nextPages), Unit)
        }
    }

    /**
     * Saca una app o carpeta del dock y la coloca en la grilla de la página indicada.
     */
    fun moveDockItemToPage(
        dockItemId: String,
        pageId: String,
        targetCol: Int,
        targetRow: Int
    ): Boolean {
        var previousSortMode = AppSortMode.MANUAL
        val moved = stateManager.mutatePagesAtomically(
            targetDisplayPageId = pageId
        ) { current, resolvedPageId ->
            previousSortMode = current.sortMode
            val dockItem = current.dockItems.firstOrNull { it.id == dockItemId }
                ?: return@mutatePagesAtomically StateMutation(current, false)
            val cfg = current.gridConfigFor(activeProfile.value)
            val safeCol = targetCol.coerceIn(0, (cfg.columns - 1).coerceAtLeast(0))
            val safeRow = targetRow.coerceIn(0, (cfg.rows - 1).coerceAtLeast(0))
            val gridItem: GridItem = when (dockItem) {
                is DockItem.DockApp -> GridItem.AppItem(
                    id = "app-${UUID.randomUUID().toString().take(8)}",
                    componentKey = dockItem.componentKey,
                    packageName = dockItem.packageName,
                    col = safeCol,
                    row = safeRow
                )
                is DockItem.DockFolder -> GridItem.FolderItem(
                    id = "folder-${UUID.randomUUID().toString().take(8)}",
                    name = dockItem.name,
                    appKeys = dockItem.appKeys,
                    col = safeCol,
                    row = safeRow,
                    coverAppKey = dockItem.coverAppKey
                )
            }
            val targetPage = current.pages.firstOrNull { it.id == resolvedPageId }
                ?: return@mutatePagesAtomically StateMutation(current, false)
            val updatedPage = GridEngine.placeItemOrFindFree(targetPage, gridItem, cfg.columns, cfg.rows)
                ?: return@mutatePagesAtomically StateMutation(current, false)
            val nextPages = current.pages.map { p -> if (p.id == resolvedPageId) updatedPage else p }
            val nextDock = DockEngine.removeItemFromDock(current.dockItems, dockItemId)
            StateMutation(
                nextState = current.copy(pages = nextPages, dockItems = nextDock, sortMode = AppSortMode.MANUAL),
                result = true
            )
        }
        if (moved) notifyAutoSortDisabledIfNeeded(previousSortMode)
        return moved
    }

    private fun notifyAutoSortDisabledIfNeeded(previousMode: AppSortMode) {
        if (previousMode != AppSortMode.MANUAL) {
            showToastRes(R.string.toast_sort_manual)
        }
    }

    private fun removeAppFromDockPlacements(
        dockItems: List<DockItem>,
        componentKey: String,
        autoDeleteEmpty: Boolean,
        exceptFolderId: String? = null
    ): List<DockItem> = dockItems.mapNotNull { item ->
        when (item) {
            is DockItem.DockApp -> if (item.componentKey == componentKey) null else item
            is DockItem.DockFolder -> {
                if (item.id == exceptFolderId) {
                    item
                } else {
                    val next = item.appKeys.filterNot { it == componentKey }
                    if (next.isEmpty() && autoDeleteEmpty) null else item.copy(appKeys = next)
                }
            }
        }
    }

    fun reconcileAndSort(
        current: LauncherPersistedState,
        nextPages: List<HomePageModel>,
        nextDock: List<DockItem>,
        nextHidden: Set<String>,
        reconcileBothLayouts: Boolean = false
    ): LauncherPersistedState {
        val cfg = current.gridConfigFor(activeProfile.value)
        val reconciled = GridEngine.reconcileInstalledApps(
            pages = nextPages,
            dockItems = nextDock,
            installedApps = installedApps.value,
            hiddenPackages = nextHidden,
            cols = cfg.columns,
            rows = cfg.rows,
            autoDeleteEmptyFolders = cfg.autoDeleteEmptyFolders
        )
        val sortedBase = applyAutoSort(
            state = current.copy(
                pages = GridEngine.pruneEmptyPages(reconciled.pages),
                dockItems = reconciled.dockItems,
                hiddenPackages = nextHidden
            )
        )
        return if (reconcileBothLayouts) {
            reconcileExpandedLayoutIfPresent(sortedBase, nextHidden)
        } else {
            sortedBase
        }
    }

    fun applyAutoSort(
        state: LauncherPersistedState,
        sortBothLayouts: Boolean = false
    ): LauncherPersistedState {
        if (state.sortMode == AppSortMode.MANUAL) return state
        val appsByKey = this.appsByKey.value
        val cfg = state.gridConfigFor(activeProfile.value)
        val sortedPages = GridEngine.sortAllPages(
            pages = state.pages,
            appsByKey = appsByKey,
            cols = cfg.columns,
            rows = cfg.rows,
            sortMode = state.sortMode,
            launchCounts = state.appLaunchCounts
        )
        val sortedExpanded = if (sortBothLayouts && state.expandedPages != null) {
            val expProfile = if (activeProfile.value.isExpandedLayout) activeProfile.value else LayoutProfile.EXPANDED_LANDSCAPE
            val expCfg = state.gridConfigFor(expProfile)
            GridEngine.sortAllPages(
                pages = state.expandedPages,
                appsByKey = appsByKey,
                cols = expCfg.columns,
                rows = expCfg.rows,
                sortMode = state.sortMode,
                launchCounts = state.appLaunchCounts
            )
        } else {
            state.expandedPages
        }
        return state.copy(pages = sortedPages, expandedPages = sortedExpanded)
    }

    fun setSortMode(mode: AppSortMode) {
        stateManager.updateState { current ->
            applyAutoSort(current.copy(sortMode = mode), sortBothLayouts = true)
        }
        val msgRes = when (mode) {
            AppSortMode.MANUAL -> R.string.toast_sort_manual
            AppSortMode.ALPHABETICAL_ASC -> R.string.toast_sort_az
            AppSortMode.ALPHABETICAL_DESC -> R.string.toast_sort_za
            AppSortMode.MOST_USED -> R.string.toast_sort_most_used
        }
        showToastRes(msgRes)
    }

    fun toggleSortMode() {
        val currentMode = stateManager.state.value.sortMode
        val nextMode = if (currentMode == AppSortMode.MANUAL) {
            AppSortMode.ALPHABETICAL_ASC
        } else {
            AppSortMode.MANUAL
        }
        setSortMode(nextMode)
    }

    fun updateCyclicPages(enabled: Boolean) {
        stateManager.updateState { current ->
            if (current.cyclicPages == enabled) current else current.copy(cyclicPages = enabled)
        }
    }

    fun reorderDock(fromIndex: Int, toIndex: Int) {
        stateManager.updateState { current ->
            current.copy(dockItems = DockEngine.reorderDockItems(current.dockItems, fromIndex, toIndex))
        }
    }

    fun updateDockConfig(newDockConfig: DockConfig) =
        updateDockConfig(activeProfile.value, newDockConfig)

    fun updateDockConfig(profile: LayoutProfile, newDockConfig: DockConfig) {
        val normalized = newDockConfig.normalized()
        stateManager.updateState { current ->
            val cfg = current.gridConfigFor(activeProfile.value)
            val nextMap = current.dockConfigsByProfile + (profile to normalized)
            if (profile == activeProfile.value) {
                val result = DockEngine.applyDockResizeWithOverflow(
                    pages = current.pagesFor(profile),
                    dockItems = current.dockItems,
                    newMaxSlots = normalized.maxSlots,
                    cols = cfg.columns,
                    rows = cfg.rows
                )
                val updated = current
                    .withPagesFor(profile, result.pages)
                    .copy(
                        dockItems = result.dockItems,
                        dockConfigsByProfile = nextMap
                    )
                if (current.expandedPages != null) {
                    reconcileInactiveLayoutIfPresent(
                        state = updated,
                        hiddenPackages = current.hiddenPackages,
                        inactiveIsExpanded = !profile.isExpandedLayout
                    )
                } else {
                    updated
                }
            } else {
                current.copy(dockConfigsByProfile = nextMap)
            }
        }
    }

    private data class DeletePageOutcome(
        val deletedWidgetIds: List<Int>,
        val rejected: Boolean
    )

    private data class MovePageOutcome(
        val moved: Boolean,
        val finalPageCount: Int
    )
}
