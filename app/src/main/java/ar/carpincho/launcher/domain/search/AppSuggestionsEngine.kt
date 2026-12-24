// Qué hace: Motor puro en Kotlin de sugerencias locales para el dock, exclusión de apps fijadas y proyección temporal sin mutar páginas.
// Cómo se usa: Consumido por LauncherRoot y PersistentDock cuando DockConfig.useSuggestedApps está activo.
package ar.carpincho.launcher.domain.search

import ar.carpincho.launcher.domain.model.DockItem
import ar.carpincho.launcher.domain.model.GridItem
import ar.carpincho.launcher.domain.model.HomePageModel
import ar.carpincho.launcher.domain.model.InstalledApp
import kotlinx.collections.immutable.toImmutableList

object AppSuggestionsEngine {

    private const val MAX_RECENCY_RANK = 8
    private const val RECENCY_WEIGHT = 2
    private const val LAUNCH_COUNT_WEIGHT = 3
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
     * Sugiere apps ordenadas por frecuencia y recencia, con fallback alfabético cuando no hay historial.
     * Excluye paquetes ocultos (si el llamador los provee) y apps ya fijadas en el dock.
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
        val recencyBonus = buildMap<String, Int> {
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
                (hiddenPackages.isEmpty() || app.packageName !in hiddenPackages) &&
                    app.componentKey !in excludedComponentKeys
            }
            .sortedWith(
                compareByDescending<InstalledApp> { app ->
                    val countScore = (launchCounts[app.componentKey] ?: 0).coerceAtLeast(0) * LAUNCH_COUNT_WEIGHT
                    countScore + (recencyBonus[app.componentKey] ?: 0)
                }.thenBy { it.normalizedLabel }
            )
            .take(limit)
            .toList()
    }

    /**
     * Oculta visualmente de las páginas solo las apps sueltas actualmente sugeridas en el dock,
     * sin mutar el estado persistido ni tocar carpetas. Si una página queda vacía por completo y
     * todavía existe otra con contenido, la omite en la proyección temporal. Se desactiva en modo edición.
     */
    fun projectPagesForSuggestedDock(
        pages: List<HomePageModel>,
        suggestedComponentKeys: Set<String>,
        isEditMode: Boolean
    ): List<HomePageModel> {
        if (isEditMode || suggestedComponentKeys.isEmpty() || pages.isEmpty()) return pages
        val projected = pages.map { page ->
            val projectedItems = page.items.filterNot { item ->
                item is GridItem.AppItem && item.componentKey in suggestedComponentKeys
            }
            if (projectedItems.size == page.items.size) {
                page
            } else {
                page.copy(items = projectedItems.toImmutableList())
            }
        }
        val nonEmpty = projected.filter { it.items.isNotEmpty() }
        return when {
            nonEmpty.isEmpty() -> listOf(projected.first())
            nonEmpty.size == projected.size -> projected
            else -> nonEmpty
        }
    }
}
