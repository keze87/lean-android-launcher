// Qué hace: Motor puro en Kotlin de sugerencias locales de apps usando recientes y frecuencia de apertura (sin ML ni permisos extra).
// Cómo se usa: Consumido por el buscador y, de forma opt-in, por el dock cuando DockConfig.useSuggestedApps está activo.
package ar.carpincho.launcher.domain.search

import ar.carpincho.launcher.domain.model.InstalledApp

object AppSuggestionsEngine {

    private const val MAX_RECENCY_RANK = 8
    private const val RECENCY_WEIGHT = 2
    private const val LAUNCH_COUNT_WEIGHT = 3

    fun suggest(
        visibleApps: List<InstalledApp>,
        recentAppKeys: List<String>,
        launchCounts: Map<String, Int>,
        hiddenPackages: Set<String>,
        limit: Int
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
            .filter { it.packageName !in hiddenPackages }
            .sortedWith(
                compareByDescending<InstalledApp> { app ->
                    val countScore = (launchCounts[app.componentKey] ?: 0).coerceAtLeast(0) * LAUNCH_COUNT_WEIGHT
                    countScore + (recencyBonus[app.componentKey] ?: 0)
                }.thenBy { it.normalizedLabel }
            )
            .take(limit)
            .toList()
    }
}
