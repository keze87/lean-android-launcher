/**
 * Qué hace: Pruebas TDD de exportar/importar layout (C11) y de migración de esquema con fixtures viejos (C12).
 * Cómo se usa: Ejecutar con ./gradlew testDebugUnitTest.
 */
package ar.carpincho.launcher

import ar.carpincho.launcher.data.persistence.LauncherStateSerializer
import ar.carpincho.launcher.data.persistence.LayoutTransfer
import ar.carpincho.launcher.domain.model.AppSortMode
import ar.carpincho.launcher.domain.model.DockConfig
import ar.carpincho.launcher.domain.model.GridItem
import ar.carpincho.launcher.domain.model.HomePageModel
import ar.carpincho.launcher.domain.model.LauncherPersistedState
import ar.carpincho.launcher.domain.model.LayoutProfile
import ar.carpincho.launcher.domain.model.WallhavenFilter
import ar.carpincho.launcher.domain.model.WallpaperConfig
import ar.carpincho.launcher.domain.model.WeatherWidgetConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutTransferTest {

    private val widget = GridItem.NativeWidgetItem(
        id = "w1",
        appWidgetId = 42,
        providerComponent = "pkg/.Widget",
        col = 0,
        row = 0,
        colSpan = 2,
        rowSpan = 1
    )
    private val app = GridItem.AppItem("a1", "com.a/.Main", "com.a", col = 2, row = 0)

    @Test
    fun `importar descarta widgets nativos porque sus appWidgetId no existen en otro dispositivo`() {
        val exported = LayoutTransfer.export(
            LauncherPersistedState(
                pages = listOf(HomePageModel("p1", listOf(widget, app))),
                sortMode = AppSortMode.MOST_USED,
                dockConfigsByProfile = mapOf(LayoutProfile.COMPACT_PORTRAIT to DockConfig(maxSlots = 6))
            )
        )

        val result = LayoutTransfer.import(exported, LauncherPersistedState())!!

        val items = result.pages.flatMap { it.items }
        assertTrue("Los widgets nativos no se pueden restaurar", items.none { it is GridItem.NativeWidgetItem })
        assertEquals(listOf("a1"), items.map { it.id })
        assertEquals(AppSortMode.MOST_USED, result.sortMode)
        assertEquals(6, result.dockConfig.maxSlots)
    }

    @Test
    fun `importar conserva clima y ajustes propios del dispositivo actual`() {
        val current = LauncherPersistedState(
            weatherConfig = WeatherWidgetConfig(city = "Salta"),
            recentAppKeys = listOf("com.recent/.Main")
        )
        val exported = LayoutTransfer.export(
            LauncherPersistedState(weatherConfig = WeatherWidgetConfig(city = "Córdoba"))
        )

        val result = LayoutTransfer.import(exported, current)!!

        assertEquals("Salta", result.weatherConfig.city)
        assertEquals(listOf("com.recent/.Main"), result.recentAppKeys)
    }

    @Test
    fun `importar devuelve null con json corrupto o version futura`() {
        assertNull(LayoutTransfer.import("{broken", LauncherPersistedState()))
        assertNull(
            LayoutTransfer.import(
                """{"schemaVersion": 999, "pages": [{"id": "p1", "items": []}]}""",
                LauncherPersistedState()
            )
        )
    }

    @Test
    fun `fixture de esquema v1 sin campos nuevos carga con defaults seguros`() {
        val v1Fixture = """
            {
              "schemaVersion": 1,
              "pages": [{"id": "p1", "items": [
                {"id": "a1", "type": "app", "componentKey": "com.a/.Main", "packageName": "com.a", "col": 1, "row": 2}
              ]}],
              "hiddenPackages": ["com.hidden"]
            }
        """.trimIndent()

        val restored = LauncherStateSerializer.fromJsonOrNull(v1Fixture)

        assertNotNull(restored)
        assertEquals(AppSortMode.ALPHABETICAL_ASC, restored!!.sortMode)
        assertTrue(restored.appLaunchCounts.isEmpty())
        assertEquals(60, restored.dockConfig.iconSizeDp)
        assertEquals(setOf("com.hidden"), restored.hiddenPackages)
        assertEquals(1, restored.pages.single().items.size)
    }

    @Test
    fun `exportar sanitiza apiKey de wallhaven y rutas file locales`() {
        val state = LauncherPersistedState(
            wallpaperConfig = WallpaperConfig(
                filter = WallhavenFilter(
                    query = "carpincho",
                    apiKey = "super-secret-api-key-123"
                ),
                defaultWallpaperUri = "file:///data/user/0/ar.carpincho.launcher/files/wallpapers/wh-abc.jpg",
                currentWallpaperUrl = "file:///data/user/0/ar.carpincho.launcher/files/wallpapers/wh-def.jpg",
                favoriteWallpaperUris = setOf("file:///data/user/0/ar.carpincho.launcher/files/wallpapers/fav.jpg")
            )
        )

        val exported = LayoutTransfer.export(state)

        assertFalse("El JSON exportado no debe filtrar la API key", exported.contains("super-secret-api-key-123"))
        assertFalse("El JSON exportado no debe incluir rutas file:// locales", exported.contains("file://"))
        assertFalse("WallhavenFilter.toString tampoco debe exponer la API key", state.wallpaperConfig.filter.toString().contains("super-secret-api-key-123"))
    }
}
