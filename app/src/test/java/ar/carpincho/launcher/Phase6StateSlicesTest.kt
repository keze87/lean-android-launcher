/**
 * Qué hace: Pruebas TDD de la Fase 6 para HomeWallpaperSlice y los flujos acotados con distinctUntilChanged de LauncherRoot.
 * Cómo se usa: Ejecutar con ./gradlew testDebugUnitTest --tests "*Phase6StateSlicesTest".
 */
package ar.carpincho.launcher

import ar.carpincho.launcher.domain.model.LauncherPersistedState
import ar.carpincho.launcher.domain.model.WallpaperConfig
import ar.carpincho.launcher.domain.model.WallpaperRotationSource
import ar.carpincho.launcher.ui.home.HomeWallpaperSlice
import ar.carpincho.launcher.ui.home.wallpaperSliceFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class Phase6StateSlicesTest {

    @Test
    fun `HomeWallpaperSlice ignora cambios en favoritos rotacion y metadatos`() {
        val base = WallpaperConfig(
            currentWallpaperUrl = "https://w.wallhaven.cc/full/aa/a.jpg",
            defaultWallpaperUri = "file:///a.jpg",
            useSystemWallpaper = false,
            enableParallax = true,
            enableSinglePageScrollParallax = true,
            enableTiltParallax = false,
            autoRotateMinutes = 30,
            rotationSource = WallpaperRotationSource.WALLHAVEN,
            favoriteWallpaperUris = emptySet()
        )
        val unrelatedChange = base.copy(
            autoRotateMinutes = 120,
            rotationSource = WallpaperRotationSource.FAVORITES,
            favoriteWallpaperUris = setOf("file:///b.jpg")
        )
        val visualChange = base.copy(enableTiltParallax = true)

        assertEquals(HomeWallpaperSlice.from(base), HomeWallpaperSlice.from(unrelatedChange))
        assertNotEquals(HomeWallpaperSlice.from(base), HomeWallpaperSlice.from(visualChange))
    }

    @Test
    fun `wallpaperSliceFlow emite solo cuando cambia un campo visual del fondo`() = runTest {
        val source = MutableStateFlow(
            LauncherPersistedState(
                wallpaperConfig = WallpaperConfig(
                    currentWallpaperUrl = "https://w.wallhaven.cc/full/aa/a.jpg",
                    favoriteWallpaperUris = emptySet()
                )
            )
        )
        val emissions = mutableListOf<HomeWallpaperSlice>()
        val job = launch {
            source.wallpaperSliceFlow().take(2).toList(emissions)
        }
        testScheduler.runCurrent()

        // Cambio irrelevante para LauncherRoot -> no debe emitir
        source.value = source.value.copy(
            wallpaperConfig = source.value.wallpaperConfig.copy(
                favoriteWallpaperUris = setOf("file:///fav.jpg"),
                autoRotateMinutes = 60
            )
        )
        testScheduler.runCurrent()
        assertEquals(1, emissions.size)

        // Cambio visual real -> debe emitir
        source.value = source.value.copy(
            wallpaperConfig = source.value.wallpaperConfig.copy(useSystemWallpaper = true)
        )
        testScheduler.runCurrent()
        job.join()

        assertEquals(2, emissions.size)
        assertEquals(true, emissions[1].useSystemWallpaper)
    }
}
