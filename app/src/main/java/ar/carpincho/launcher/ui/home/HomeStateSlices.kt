/**
 * Qué hace: Define slices inmutables y flujos acotados con distinctUntilChanged sobre LauncherPersistedState
 * para que LauncherRoot no se invalide ante cambios de metadatos o campos ajenos a la vista actual.
 * Cómo se usa: Consumido desde LauncherRoot mediante remember(vm) { ... }.collectAsStateWithLifecycle(...).
 */
package ar.carpincho.launcher.ui.home

import androidx.compose.runtime.Immutable
import ar.carpincho.launcher.domain.model.LauncherPersistedState
import ar.carpincho.launcher.domain.model.WallpaperConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

@Immutable
data class HomeWallpaperSlice(
    val currentWallpaperUrl: String,
    val defaultWallpaperUri: String,
    val useSystemWallpaper: Boolean,
    val enableParallax: Boolean,
    val enableSinglePageScrollParallax: Boolean,
    val enableTiltParallax: Boolean
) {
    companion object {
        fun from(config: WallpaperConfig): HomeWallpaperSlice = HomeWallpaperSlice(
            currentWallpaperUrl = config.currentWallpaperUrl,
            defaultWallpaperUri = config.defaultWallpaperUri,
            useSystemWallpaper = config.useSystemWallpaper,
            enableParallax = config.enableParallax,
            enableSinglePageScrollParallax = config.enableSinglePageScrollParallax,
            enableTiltParallax = config.enableTiltParallax
        )
    }
}

fun StateFlow<LauncherPersistedState>.wallpaperSliceFlow(): Flow<HomeWallpaperSlice> =
    map { HomeWallpaperSlice.from(it.wallpaperConfig) }.distinctUntilChanged()
