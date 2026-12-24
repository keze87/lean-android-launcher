// Qué hace: Motor puro en Kotlin de sugerencias locales para completar únicamente huecos libres del dock sin proyectar páginas.
// Cómo se usa: Consumido por DockPresentation, LauncherRoot y PersistentDock cuando DockConfig.useSuggestedApps está activo.
package ar.carpincho.launcher.domain.search

import ar.carpincho.launcher.domain.model.DockItem
import ar.carpincho.launcher.domain.model.GridItem
import ar.carpincho.launcher.domain.model.HomePageModel
import ar.carpincho.launcher.domain.model.InstalledApp
import kotlin.math.ln

object AppSuggestionsEngine {

    private const val MAX_RECENCY_RANK = 8
    private const val RECENCY_WEIGHT = 6.0
    private const val LAUNCH_COUNT_WEIGHT = 8.0
    const val SUGGESTED_ID_PREFIX = "suggested-"

    fun suggestedDockItemId(componentKey: String): String = "$SUGGESTED_ID_PREFIX$componentKey"

    fun isSuggestedDockItemId(id: String?): Boolean =
        id != null && id.startsWith(SUGGESTED_ID_PREFIX)

    /**
     * Devuelve el ID removible solo si corresponde a un elemento persistido del dock (nunca a una sugerencia sintética).
     */
    fun removableDockItemId(dockItemId: String?): String? =
        dockItemId?.takeUnless(::isSuggestedDockItemId)

    /**
     * Obtiene todas las componentKeys fijadas en el dock (apps directas y apps dentro de carpetas del dock).
     */
    fun pinnedDockComponentKeys(dockItems: List<DockItem>): Set<String> = buildSet {
        dockItems.forEach { item ->
            when (item) {
                is DockItem.DockApp -> add(item.componentKey)
                is DockItem.DockFolder -> addAll(item.appKeys)
            }
        }
    }

    /**
     * Obtiene las componentKeys de las apps sueltas visibles en la primera página para no duplicarlas en el dock.
     */
    fun firstPageComponentKeys(pages: List<HomePageModel>): Set<String> {
        val firstPage = pages.firstOrNull() ?: return emptySet()
        return buildSet {
            firstPage.items.forEach { item ->
                if (item is GridItem.AppItem) add(item.componentKey)
            }
        }
    }

    /**
     * Sugiere apps con historial real ordenadas por recencia y frecuencia amortiguada (evita que conteos viejos queden pegados).
     * Sin historial devuelve lista vacía para dejar el hueco libre en el dock.
     */
    fun suggest(
        visibleApps: List<InstalledApp>,
        recentAppKeys: List<String>,
        launchCounts: Map<String, Int>,
        hiddenPackages: Set<String> = emptySet(),
        limit: Int,
        excludedComponentKeys: Set<String> = emptySet()
    ): List<InstalledApp> {
        if (limit <= 0 || visibleApps.isEmpty()) return emptyList()
        val recencyBonus = buildMap<String, Double> {
            recentAppKeys
                .asSequence()
                .distinct()
                .take(MAX_RECENCY_RANK)
                .forEachIndexed { idx, key ->
                    put(key, (MAX_RECENCY_RANK - idx) * RECENCY_WEIGHT)
                }
        }
        return visibleApps
            .asSequence()
            .filter { app ->
                val count = (launchCounts[app.componentKey] ?: 0).coerceAtLeast(0)
                val hasHistory = count > 0 || app.componentKey in recencyBonus
                hasHistory &&
                    (hiddenPackages.isEmpty() || app.packageName !in hiddenPackages) &&
                    app.componentKey !in excludedComponentKeys
            }
            .sortedWith(
                compareByDescending<InstalledApp> { app ->
                    val count = (launchCounts[app.componentKey] ?: 0).coerceAtLeast(0)
                    val countScore = ln(1.0 + count) * LAUNCH_COUNT_WEIGHT
                    countScore + (recencyBonus[app.componentKey] ?: 0.0)
                }.thenBy { it.normalizedLabel }
            )
            .take(limit)
            .toList()
    }

    /**
     * Resuelve las sugerencias solo para los huecos libres del dock, excluyendo lo fijado y la primera página.
     */
    fun resolveDockSuggestions(
        pages: List<HomePageModel>,
        dockItems: List<DockItem>,
        maxSlots: Int,
        visibleApps: List<InstalledApp>,
        recentAppKeys: List<String>,
        launchCounts: Map<String, Int>,
        hiddenPackages: Set<String> = emptySet()
    ): List<InstalledApp> {
        val freeSlots = (maxSlots - dockItems.size).coerceAtLeast(0)
        if (freeSlots == 0) return emptyList()
        val excluded = pinnedDockComponentKeys(dockItems) + firstPageComponentKeys(pages)
        return suggest(
            visibleApps = visibleApps,
            recentAppKeys = recentAppKeys,
            launchCounts = launchCounts,
            hiddenPackages = hiddenPackages,
            limit = freeSlots,
            excludedComponentKeys = excluded
        )
    }

    /**
     * Conserva la posición de las sugeridas que siguen vigentes y rellena los huecos restantes con las nuevas.
     */
    fun preserveSuggestedOrder(
        previousKeys: List<String>,
        candidates: List<InstalledApp>,
        limit: Int
    ): List<InstalledApp> {
        if (limit <= 0 || candidates.isEmpty()) return emptyList()
        val byKey = candidates.associateBy { it.componentKey }
        val result = ArrayList<InstalledApp>(limit.coerceAtMost(candidates.size))
        val seen = HashSet<String>(limit)
        for (key in previousKeys) {
            if (result.size >= limit) break
            val app = byKey[key] ?: continue
            if (seen.add(key)) {
                result.add(app)
            }
        }
        for (app in candidates) {
            if (result.size >= limit) break
            if (seen.add(app.componentKey)) {
                result.add(app)
            }
        }
        return result
    }
}
