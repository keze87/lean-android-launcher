/**
 * Qué hace: Resuelve los ítems efectivos del dock combinando fijados con sugerencias solo en los huecos libres, sin proyectar ni mutar páginas.
 * Cómo se usa: Llamar rememberDockPresentation(...) desde LauncherRoot pasando un refreshToken que aumenta al volver al home.
 */
package ar.carpincho.launcher.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import ar.carpincho.launcher.domain.model.DockConfig
import ar.carpincho.launcher.domain.model.DockItem
import ar.carpincho.launcher.domain.model.HomePageModel
import ar.carpincho.launcher.domain.model.InstalledApp
import ar.carpincho.launcher.domain.search.AppSuggestionsEngine
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList

@Composable
internal fun rememberDockPresentation(
    displayPages: List<HomePageModel>,
    dockItems: List<DockItem>,
    dockConfig: DockConfig,
    visibleApps: List<InstalledApp>,
    recentAppKeys: List<String>,
    appLaunchCounts: Map<String, Int>,
    refreshToken: Int,
    isLoaded: Boolean
): ImmutableList<DockItem> {
    val latestRecentKeys by rememberUpdatedState(recentAppKeys)
    val latestLaunchCounts by rememberUpdatedState(appLaunchCounts)
    val latestVisibleApps by rememberUpdatedState(visibleApps)
    val latestDockItems by rememberUpdatedState(dockItems)
    val latestDisplayPages by rememberUpdatedState(displayPages)

    val freeSlots = (dockConfig.maxSlots - dockItems.size).coerceAtLeast(0)
    val firstPageKeys = remember(displayPages) {
        AppSuggestionsEngine.firstPageComponentKeys(displayPages)
    }
    val pinnedKeys = remember(dockItems) {
        AppSuggestionsEngine.pinnedDockComponentKeys(dockItems)
    }
    val excludedKeys = remember(pinnedKeys, firstPageKeys) {
        pinnedKeys + firstPageKeys
    }

    var cachedSuggestedKeys by remember { mutableStateOf<List<String>>(emptyList()) }

    // Solo re-calcula sugerencias al volver al home, al cargar por primera vez, al activar la opción o cambiar el cupo libre
    LaunchedEffect(
        refreshToken,
        isLoaded,
        dockConfig.useSuggestedApps,
        dockConfig.maxSlots,
        visibleApps.isNotEmpty()
    ) {
        if (!dockConfig.useSuggestedApps) {
            cachedSuggestedKeys = emptyList()
            return@LaunchedEffect
        }
        if (!isLoaded || latestVisibleApps.isEmpty()) return@LaunchedEffect
        val slotsNow = (dockConfig.maxSlots - latestDockItems.size).coerceAtLeast(0)
        if (slotsNow == 0) {
            cachedSuggestedKeys = emptyList()
            return@LaunchedEffect
        }
        val candidates = AppSuggestionsEngine.resolveDockSuggestions(
            pages = latestDisplayPages,
            dockItems = latestDockItems,
            maxSlots = dockConfig.maxSlots,
            visibleApps = latestVisibleApps,
            recentAppKeys = latestRecentKeys,
            launchCounts = latestLaunchCounts
        )
        cachedSuggestedKeys = AppSuggestionsEngine.preserveSuggestedOrder(
            previousKeys = cachedSuggestedKeys,
            candidates = candidates,
            limit = slotsNow
        ).map { it.componentKey }
    }

    return remember(dockItems, dockConfig.useSuggestedApps, freeSlots, cachedSuggestedKeys, visibleApps, excludedKeys) {
        if (!dockConfig.useSuggestedApps || freeSlots == 0 || cachedSuggestedKeys.isEmpty()) {
            dockItems.toImmutableList()
        } else {
            val appsByKey = visibleApps.associateBy { it.componentKey }
            val suggestedDockItems = cachedSuggestedKeys
                .asSequence()
                .filter { key -> key !in excludedKeys && key in appsByKey }
                .take(freeSlots)
                .mapNotNull { key ->
                    val app = appsByKey[key] ?: return@mapNotNull null
                    DockItem.DockApp(
                        id = AppSuggestionsEngine.suggestedDockItemId(app.componentKey),
                        componentKey = app.componentKey,
                        packageName = app.packageName
                    )
                }
                .toList()
            (dockItems + suggestedDockItems).toImmutableList()
        }
    }
}
