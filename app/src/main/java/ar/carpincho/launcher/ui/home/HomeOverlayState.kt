/**
 * Qué hace: Estado observable estable de overlays, menús contextuales y flujos modales del escritorio principal.
 * Cómo se usa: Recordar con remember { HomeOverlayState() } en LauncherRoot para aislar recomposiciones de overlays.
 */
package ar.carpincho.launcher.ui.home

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import ar.carpincho.launcher.domain.model.GridItem
import ar.carpincho.launcher.domain.model.InstalledApp
import ar.carpincho.launcher.ui.components.FolderAnchorBoundsPx

sealed interface PendingFolderCreation {
    data class Merge(val pageId: String, val sourceId: String, val targetId: String) : PendingFolderCreation
    data class Wrap(val pageId: String, val appId: String) : PendingFolderCreation
}

data class PendingNewPageMove(
    val pageId: String,
    val itemId: String
)

data class AppMenuRequest(
    val app: InstalledApp,
    val gridItem: GridItem.AppItem?,
    val pageId: String?,
    val quickMode: Boolean,
    val anchorBounds: FolderAnchorBoundsPx? = null,
    val dockItemId: String? = null
)

data class FolderMenuRequest(
    val folder: GridItem.FolderItem,
    val pageId: String,
    val pageIndex: Int,
    val anchorBounds: FolderAnchorBoundsPx? = null
)

data class PendingFolderRename(
    val pageId: String,
    val folderId: String,
    val currentName: String
)

@Stable
class HomeOverlayState {
    var isEditMode by mutableStateOf(false)
    var selectedWidgetId by mutableStateOf<String?>(null)
    var showSearch by mutableStateOf(false)
    var searchInitialQuery by mutableStateOf("")
    var showWidgetPicker by mutableStateOf(false)
    var showAddAppDialog by mutableStateOf(false)
    var showWeatherDetail by mutableStateOf(false)
    var openFolderTarget by mutableStateOf<Pair<String, String>?>(null)
    var openFolderAnchor by mutableStateOf<FolderAnchorBoundsPx?>(null)
    var contextMenuTarget by mutableStateOf<AppMenuRequest?>(null)
    var folderMenuTarget by mutableStateOf<FolderMenuRequest?>(null)
    var pendingFolderRename by mutableStateOf<PendingFolderRename?>(null)
    var pendingAppMenuAnchor by mutableStateOf<FolderAnchorBoundsPx?>(null)
    var pendingFolderCreation by mutableStateOf<PendingFolderCreation?>(null)
    var pendingNewPageMove by mutableStateOf<PendingNewPageMove?>(null)

    val hasAnyOverlayOpen: Boolean
        get() = isEditMode ||
            selectedWidgetId != null ||
            showSearch ||
            showWidgetPicker ||
            showAddAppDialog ||
            showWeatherDetail ||
            openFolderTarget != null ||
            contextMenuTarget != null ||
            folderMenuTarget != null ||
            pendingFolderRename != null ||
            pendingFolderCreation != null ||
            pendingNewPageMove != null

    fun dismissAllOverlays() {
        showSearch = false
        showWidgetPicker = false
        showAddAppDialog = false
        showWeatherDetail = false
        openFolderTarget = null
        openFolderAnchor = null
        contextMenuTarget = null
        folderMenuTarget = null
        pendingFolderRename = null
        pendingAppMenuAnchor = null
        pendingFolderCreation = null
        pendingNewPageMove = null
    }
}
