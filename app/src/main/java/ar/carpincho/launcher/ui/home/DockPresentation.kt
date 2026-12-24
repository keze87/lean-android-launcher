/**
 * Qué hace: Resuelve los ítems efectivos del dock (fijados o sugeridos) y la proyección temporal de páginas sin mutar el estado persistido.
 * Cómo se usa: Llamar rememberDockPresentation(...) desde LauncherRoot.
 */
package ar.carpincho.launcher.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import ar.carpincho.launcher.domain.model.DockConfig
import ar.carpincho.launcher.domain.model.DockItem
import ar.carpincho.launcher.domain.model.HomePageModel
import ar.carpincho.launcher.domain.model.InstalledApp
import ar.carpincho.launcher.domain.search.AppSuggestionsEngine
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList

@Immutable
internal data class DockPresentationState(
    val dockImmutableItems: ImmutableList<DockItem>,
    val projectedDisplayPages: List<HomePageModel>
)

@Composable
internal fun rememberDockPresentation(
    displayPages: List<HomePageModel>,
    dockItems: List<DockItem>,
    dockConfig: DockConfig,
    isEditMode: Boolean,
    visibleApps: List<InstalledApp>,
    recentAppKeys: List<String>,
    appLaunchCounts: Map<String, Int>
): DockPresentationState {
    val suggestedApps = remember(
        dockItems,
        dockConfig.useSuggestedApps,
        dockConfig.maxSlots,
        isEditMode,
        visibleApps,
        recentAppKeys,
        appLaunchCounts
    ) {
        if (dockConfig.useSuggestedApps && !isEditMode) {
            val pinnedDockKeys = AppSuggestionsEngine.pinnedDockComponentKeys(dockItems)
            AppSuggestionsEngine.suggest(
                visibleApps = visibleApps,
                recentAppKeys = recentAppKeys,
                launchCounts = appLaunchCounts,
                excludedComponentKeys = pinnedDockKeys,
                limit = dockConfig.maxSlots
            )
        } else {
            emptyList()
        }
    }
    val suggestedComponentKeys = remember(suggestedApps) {
        suggestedApps.mapTo(mutableSetOf()) { it.componentKey }
    }
    val projectedDisplayPages = remember(displayPages, suggestedComponentKeys, isEditMode) {
        AppSuggestionsEngine.projectPagesForSuggestedDock(
            pages = displayPages,
            suggestedComponentKeys = suggestedComponentKeys,
            isEditMode = isEditMode
        )
    }
    val dockImmutableItems = remember(
        dockItems,
        dockConfig.useSuggestedApps,
        isEditMode,
        suggestedApps
    ) {
        if (dockConfig.useSuggestedApps && !isEditMode) {
            suggestedApps.map { app ->
                DockItem.DockApp(
                    id = AppSuggestionsEngine.suggestedDockItemId(app.componentKey),
                    componentKey = app.componentKey,
                    packageName = app.packageName
                )
            }.toImmutableList()
        } else {
            dockItems.toImmutableList()
        }
    }
    return DockPresentationState(
        dockImmutableItems = dockImmutableItems,
        projectedDisplayPages = projectedDisplayPages
    )
}
