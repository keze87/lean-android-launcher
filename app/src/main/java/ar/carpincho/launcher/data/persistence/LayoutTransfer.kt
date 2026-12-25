/**
 * Qué hace: Exporta e importa el layout del home como JSON reutilizando el serializador versionado.
 * Cómo se usa: Llamar a export(state) para obtener el JSON e import(raw, current) para aplicarlo sobre el estado actual.
 */
package ar.carpincho.launcher.data.persistence

import ar.carpincho.launcher.domain.grid.GridEngine
import ar.carpincho.launcher.domain.model.GridItem
import ar.carpincho.launcher.domain.model.LauncherPersistedState
import kotlinx.collections.immutable.toImmutableList
import ar.carpincho.launcher.domain.model.WallpaperConfig
import java.util.Locale

object LayoutTransfer {

    /**
     * Exporta el layout a JSON sanitizando credenciales y rutas locales del dispositivo.
     */
    fun export(state: LauncherPersistedState): String {
        val sanitized = state.copy(
            wallpaperConfig = sanitizeWallpaperConfig(state.wallpaperConfig)
        )
        return LauncherStateSerializer.toJson(sanitized)
    }

    private fun sanitizeWallpaperConfig(config: WallpaperConfig): WallpaperConfig =
        config.copy(
            filter = config.filter.copy(apiKey = "", seed = ""),
            defaultWallpaperUri = "",
            currentWallpaperUrl = config.currentWallpaperUrl.takeIf(::isRemoteHttpsUrl).orEmpty(),
            sourceWallpaperUrl = config.sourceWallpaperUrl.takeIf(::isRemoteHttpsUrl).orEmpty(),
            favoriteWallpaperUris = emptySet()
        )

    private fun isRemoteHttpsUrl(value: String): Boolean =
        value.trim().lowercase(Locale.ROOT).startsWith("https://")

    /**
     * Devuelve el estado actual con el layout importado, o null si el JSON no es válido.
     * Se descartan los widgets nativos (su appWidgetId solo vale en el dispositivo de origen),
     * se fusionan las preferencias portables de fondo y clima, y se preservan credenciales,
     * archivos locales, ciudad y recientes del dispositivo actual.
     */
    fun import(raw: String, current: LauncherPersistedState): LauncherPersistedState? {
        val imported = LauncherStateSerializer.fromJsonOrNull(raw) ?: return null
        val cleanPages = imported.pages.map { page ->
            page.copy(items = page.items.filterNot { it is GridItem.NativeWidgetItem }.toImmutableList())
        }
        val cleanExpandedPages = imported.expandedPages?.map { page ->
            page.copy(items = page.items.filterNot { it is GridItem.NativeWidgetItem }.toImmutableList())
        }
        val mergedWallpaper = imported.wallpaperConfig.copy(
            filter = imported.wallpaperConfig.filter.copy(
                apiKey = current.wallpaperConfig.filter.apiKey,
                seed = current.wallpaperConfig.filter.seed
            ),
            defaultWallpaperUri = current.wallpaperConfig.defaultWallpaperUri,
            favoriteWallpaperUris = current.wallpaperConfig.favoriteWallpaperUris,
            currentWallpaperUrl = imported.wallpaperConfig.currentWallpaperUrl
                .takeIf(::isRemoteHttpsUrl)
                ?: current.wallpaperConfig.currentWallpaperUrl,
            sourceWallpaperUrl = imported.wallpaperConfig.sourceWallpaperUrl
                .takeIf(::isRemoteHttpsUrl)
                ?: current.wallpaperConfig.sourceWallpaperUrl
        )
        val mergedWeather = imported.weatherConfig.copy(
            city = current.weatherConfig.city
        )
        return GridEngine.sanitizeStateInvariants(
            current.copy(
                pages = cleanPages,
                expandedPages = cleanExpandedPages,
                dockItems = imported.dockItems,
                dockConfigsByProfile = imported.dockConfigsByProfile,
                gridConfigsByProfile = imported.gridConfigsByProfile,
                hiddenPackages = imported.hiddenPackages,
                cyclicPages = imported.cyclicPages,
                sortMode = imported.sortMode,
                appLaunchCounts = imported.appLaunchCounts,
                appearance = imported.appearance,
                gestures = imported.gestures,
                trackAppUsageStats = imported.trackAppUsageStats,
                wallpaperConfig = mergedWallpaper,
                weatherConfig = mergedWeather
            )
        )
    }
}
