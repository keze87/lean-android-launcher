/**
 * Qué hace: Pruebas TDD de helpers puros para Galería de fondos y Ajustes de fondos (One UI 9.5).
 * Cómo se usa: ./gradlew testDebugUnitTest --tests "ar.carpincho.launcher.WallpaperSettingsUiHelpersTest".
 */
package ar.carpincho.launcher

import ar.carpincho.launcher.domain.model.WallhavenCategory
import ar.carpincho.launcher.domain.model.WallhavenFilter
import ar.carpincho.launcher.domain.model.WallpaperConfig
import ar.carpincho.launcher.ui.settings.WallpaperHeroBadge
import ar.carpincho.launcher.ui.settings.countActiveWallpaperFilters
import ar.carpincho.launcher.ui.settings.resolveDebouncedApiKeyUpdate
import ar.carpincho.launcher.ui.settings.resolveWallpaperHeroBadge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WallpaperSettingsUiHelpersTest {

    @Test
    fun `countActiveWallpaperFilters cuenta solo los filtros distintos al default`() {
        val defaults = WallhavenFilter()
        assertEquals(0, countActiveWallpaperFilters(defaults, defaults))

        val customized = defaults.copy(
            query = "carpincho",
            categories = setOf(WallhavenCategory.GENERAL),
            sorting = "favorites",
            minDimension = 1440
        )
        assertEquals(4, countActiveWallpaperFilters(customized, defaults))
    }

    @Test
    fun `resolveWallpaperHeroBadge refleja sistema, local, online o degradado`() {
        assertEquals(
            WallpaperHeroBadge.SYSTEM,
            resolveWallpaperHeroBadge(WallpaperConfig(useSystemWallpaper = true))
        )
        assertEquals(
            WallpaperHeroBadge.LOCAL,
            resolveWallpaperHeroBadge(WallpaperConfig(currentWallpaperUrl = "file:///data/wall.jpg"))
        )
        assertEquals(
            WallpaperHeroBadge.ONLINE,
            resolveWallpaperHeroBadge(WallpaperConfig(currentWallpaperUrl = "https://w.wallhaven.cc/full/ab.jpg"))
        )
        assertEquals(
            WallpaperHeroBadge.LOCAL,
            resolveWallpaperHeroBadge(WallpaperConfig(defaultWallpaperUri = "file:///data/default.jpg"))
        )
        assertEquals(
            WallpaperHeroBadge.DEFAULT,
            resolveWallpaperHeroBadge(WallpaperConfig())
        )
    }

    @Test
    fun `resolveDebouncedApiKeyUpdate trimea y devuelve null cuando no hay cambios reales`() {
        assertNull(resolveDebouncedApiKeyUpdate(draftKey = "  abc123  ", persistedKey = "abc123"))
        assertEquals("xyz789", resolveDebouncedApiKeyUpdate(draftKey = "  xyz789 ", persistedKey = "abc123"))
        assertEquals("", resolveDebouncedApiKeyUpdate(draftKey = "   ", persistedKey = "abc123"))
    }
}
