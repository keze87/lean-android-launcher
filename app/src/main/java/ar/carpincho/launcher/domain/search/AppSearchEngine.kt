/**
 * Qué hace: Motor puro de búsqueda rápida de aplicaciones sin distinción de mayúsculas ni acentos y con exclusión de ocultas.
 * Cómo se usa: Ejecutar AppSearchEngine.search(...) en Dispatchers.Default desde LauncherViewModel.
 */
package ar.carpincho.launcher.domain.search

import ar.carpincho.launcher.domain.model.InstalledApp
import java.text.Normalizer
import java.util.Locale

object AppSearchEngine {

    private val DIACRITICS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")

    fun normalizeText(raw: String): String {
        val decomposed = Normalizer.normalize(raw.trim(), Normalizer.Form.NFD)
        return DIACRITICS_REGEX.replace(decomposed, "").lowercase(Locale.ROOT)
    }

    fun search(
        query: String,
        installedApps: List<InstalledApp>,
        hiddenPackages: Set<String>,
        recentAppKeys: List<String>
    ): List<InstalledApp> {
        val visibleApps = installedApps.filter { it.packageName !in hiddenPackages }
        val normalizedQuery = normalizeText(query)

        if (normalizedQuery.isEmpty()) {
            val appByKey = visibleApps.associateBy { it.componentKey }
            val recents = recentAppKeys.mapNotNull { appByKey[it] }
            if (recents.isNotEmpty()) return recents
            return visibleApps.take(12)
        }

        return visibleApps
            .mapNotNull { app ->
                val score = matchScore(normalizedQuery, app) ?: return@mapNotNull null
                score to app
            }
            .sortedWith(compareBy<Pair<Int, InstalledApp>> { it.first }.thenBy { it.second.normalizedLabel })
            .map { it.second }
    }

    private fun matchScore(query: String, app: InstalledApp): Int? {
        val label = app.normalizedLabel
        if (label.startsWith(query)) return 0
        val words = label.split(' ', '-', '_', '.')
        if (words.any { it.startsWith(query) }) return 1
        if (label.contains(query)) return 2
        if (app.packageName.lowercase(Locale.ROOT).contains(query)) return 3
        return null
    }
}
