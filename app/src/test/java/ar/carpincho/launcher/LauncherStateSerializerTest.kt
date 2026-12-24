/**
 * Qué hace: Pruebas TDD para LauncherStateSerializer (round-trip completo, tolerancia a JSON parcial y migración legacy v1).
 * Cómo se usa: Ejecutar con ./gradlew testDebugUnitTest.
 */
package ar.carpincho.launcher

import ar.carpincho.launcher.data.persistence.LauncherStateSerializer
import ar.carpincho.launcher.domain.model.AccentPalette
import ar.carpincho.launcher.domain.model.AppSortMode
import ar.carpincho.launcher.domain.model.AppearanceConfig
import ar.carpincho.launcher.domain.model.DockConfig
import ar.carpincho.launcher.domain.model.DockItem
import ar.carpincho.launcher.domain.model.GridConfig
import ar.carpincho.launcher.domain.model.GridItem
import ar.carpincho.launcher.domain.model.HomePageModel
import ar.carpincho.launcher.domain.model.IconShape
import ar.carpincho.launcher.domain.model.LauncherPersistedState
import ar.carpincho.launcher.domain.model.LayoutProfile
import ar.carpincho.launcher.domain.model.MAX_LAUNCH_COUNT_ENTRIES
import ar.carpincho.launcher.domain.model.PageIndicatorStyle
import ar.carpincho.launcher.domain.model.ThemeMode
import ar.carpincho.launcher.domain.model.WallhavenCategory
import ar.carpincho.launcher.domain.model.WallhavenFilter
import ar.carpincho.launcher.domain.model.WallpaperConfig
import ar.carpincho.launcher.domain.model.WallpaperRotationSource
import ar.carpincho.launcher.domain.model.WeatherWidgetConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LauncherStateSerializerTest {

    @Test
    fun `roundTrip preserva paginas carpetas widgets dock perfiles clima y wallhaven`() {
        val original = LauncherPersistedState(
            pages = listOf(
                HomePageModel(
                    id = "page-1",
                    items = listOf(
                        GridItem.WeatherClockWidgetItem("wc-1", col = 0, row = 0, colSpan = 4, rowSpan = 1),
                        GridItem.AppItem("a1", "com.a/.Main", "com.a", col = 0, row = 1),
                        GridItem.FolderItem("f1", "Juegos", listOf("com.g1/.Main", "com.g2/.Main"), col = 1, row = 1),
                        GridItem.NativeWidgetItem(
                            id = "nw-1",
                            appWidgetId = 42,
                            providerComponent = "com.cal/.Widget",
                            col = 0,
                            row = 2,
                            colSpan = 2,
                            rowSpan = 2,
                            minColSpan = 2,
                            minRowSpan = 1,
                            maxColSpan = 4,
                            maxRowSpan = 3
                        )
                    )
                )
            ),
            dockItems = listOf(
                DockItem.DockApp("d1", "com.tel/.Dial", "com.tel"),
                DockItem.DockFolder("df1", "Chat", listOf("com.wa/.Main"))
            ),
            dockConfigsByProfile = DockConfig.defaultMap() + (
                LayoutProfile.COMPACT_PORTRAIT to DockConfig(maxSlots = 6, iconSizeDp = 64, showLabels = true)
                ),
            gridConfigsByProfile = GridConfig.defaultMap() + (
                LayoutProfile.COMPACT_PORTRAIT to GridConfig(
                    columns = 5,
                    rows = 6,
                    iconSizeDp = 52,
                    showLabels = false,
                    pageIndicatorStyle = PageIndicatorStyle.PILL
                )
                ),
            hiddenPackages = setOf("com.bloat"),
            recentAppKeys = listOf("com.a/.Main"),
            appearance = AppearanceConfig(
                themeMode = ThemeMode.DARK,
                accentPalette = AccentPalette.FOREST,
                iconShape = IconShape.CIRCLE,
                useThemedIcons = true
            ),
            cyclicPages = true,
            weatherConfig = WeatherWidgetConfig(
                city = "Córdoba",
                useFahrenheit = false,
                use24HourFormat = false,
                dateFormatPattern = "dd/MM/yyyy",
                showForecast = false
            ),
            wallpaperConfig = WallpaperConfig(
                filter = WallhavenFilter(
                    query = "capybara",
                    categories = setOf(WallhavenCategory.GENERAL, WallhavenCategory.PEOPLE),
                    sorting = "random",
                    minDimension = 1440,
                    apiKey = "secret",
                    page = 3
                ),
                autoRotateMinutes = 60,
                defaultWallpaperUri = "file:///walls/capy.jpg",
                currentWallpaperUrl = "https://w.wallhaven.cc/1.jpg",
                enableParallax = false,
                enableSinglePageScrollParallax = false,
                enableTiltParallax = true,
                useSystemWallpaper = true
            )
        )

        val json = LauncherStateSerializer.toJson(original)
        val restored = LauncherStateSerializer.fromJson(json)

        assertEquals(original, restored)
        assertTrue(restored.wallpaperConfig.enableTiltParallax)
        org.junit.Assert.assertFalse(restored.wallpaperConfig.enableSinglePageScrollParallax)
    }

    @Test
    fun `json corrupto o vacio vuelve a estado por defecto seguro sin crashear`() {
        val fallback = LauncherStateSerializer.fromJson("{broken json")
        assertTrue(fallback.pages.isNotEmpty())
        assertEquals(4, fallback.gridConfigFor(LayoutProfile.COMPACT_PORTRAIT).columns)
    }

    @Test
    fun `fromJsonOrNull devuelve null para json corrupto o vacio`() {
        org.junit.Assert.assertNull(LauncherStateSerializer.fromJsonOrNull("{broken json"))
        org.junit.Assert.assertNull(LauncherStateSerializer.fromJsonOrNull(""))
        org.junit.Assert.assertNull(LauncherStateSerializer.fromJsonOrNull("   "))
    }

    @Test
    fun `migracion desde preferencias legacy v1 conserva favoritos ocultas clima y wallhaven`() {
        val migrated = LauncherStateSerializer.migrateFromLegacyV1(
            favoritePackages = listOf("com.yt", "com.nf", "", "com.sp"),
            wallhavenQuery = "forest",
            wallhavenSorting = "views",
            wallhavenMinResolution = "2560x1440",
            wallhavenApiKey = "k123",
            autoRotateMinutes = 30,
            weatherCity = "Mendoza",
            useFahrenheit = true,
            defaultWallpaperUri = "file:///old.jpg",
            hiddenPackages = setOf("com.hidden")
        )

        assertEquals(3, migrated.dockItems.size)
        assertEquals(setOf("com.hidden"), migrated.hiddenPackages)
        assertEquals("Mendoza", migrated.weatherConfig.city)
        assertTrue(migrated.weatherConfig.useFahrenheit)
        assertEquals(1440, migrated.wallpaperConfig.filter.minDimension)
        assertEquals("forest", migrated.wallpaperConfig.filter.query)
    }

    @Test
    fun `deserializacion migra estados viejos con minWidth y minHeight al nuevo minDimension`() {
        val oldDefaultJson = """
            {
              "schemaVersion": 2,
              "pages": [{"id": "p1", "items": []}],
              "wallpaperConfig": {
                "filter": {
                  "query": "nature",
                  "minWidth": 1280,
                  "minHeight": 720
                }
              }
            }
        """.trimIndent()
        val migratedDefault = LauncherStateSerializer.fromJsonOrNull(oldDefaultJson)!!
        assertEquals(1080, migratedDefault.wallpaperConfig.filter.minDimension)

        val oldCustomJson = """
            {
              "schemaVersion": 2,
              "pages": [{"id": "p1", "items": []}],
              "wallpaperConfig": {
                "filter": {
                  "query": "nature",
                  "minWidth": 2560,
                  "minHeight": 1440
                }
              }
            }
        """.trimIndent()
        val migratedCustom = LauncherStateSerializer.fromJsonOrNull(oldCustomJson)!!
        assertEquals(1440, migratedCustom.wallpaperConfig.filter.minDimension)
    }

    @Test
    fun `deserializacion normaliza rangos invalidos de widgets nativos`() {
        val raw = """
            {
              "schemaVersion": 2,
              "pages": [{
                "id": "p1",
                "items": [{
                  "id": "w1",
                  "type": "native_widget",
                  "appWidgetId": 42,
                  "providerComponent": "pkg/.W",
                  "col": 0, "row": 0,
                  "colSpan": 1, "rowSpan": 1,
                  "minColSpan": 4, "minRowSpan": 3,
                  "maxColSpan": 2, "maxRowSpan": 2
                }]
              }]
            }
        """.trimIndent()
        val restored = LauncherStateSerializer.fromJsonOrNull(raw)
        org.junit.Assert.assertNotNull(restored)
        val w = restored!!.pages.first().items.first() as GridItem.NativeWidgetItem
        assertTrue("minColSpan debe ser <= maxColSpan", w.minColSpan <= w.maxColSpan)
        assertTrue("minRowSpan debe ser <= maxRowSpan", w.minRowSpan <= w.maxRowSpan)
        assertTrue("colSpan debe quedar dentro de min..max", w.colSpan in w.minColSpan..w.maxColSpan)
        assertTrue("rowSpan debe quedar dentro de min..max", w.rowSpan in w.minRowSpan..w.maxRowSpan)
    }

    @Test
    fun `fromJsonOrNull rechaza objeto vacio y schemaVersion no soportada`() {
        org.junit.Assert.assertNull(LauncherStateSerializer.fromJsonOrNull("{}"))
        org.junit.Assert.assertNull(
            LauncherStateSerializer.fromJsonOrNull("""{"schemaVersion": 999, "pages": [{"id": "p1", "items": []}]}""")
        )
    }

    @Test
    fun `serializa y deserializa sortMode y appLaunchCounts con fallback seguro`() {
        val original = LauncherPersistedState(
            sortMode = AppSortMode.MOST_USED,
            appLaunchCounts = mapOf("a.app/.Main" to 7, "b.app/.Main" to 2)
        )
        val json = LauncherStateSerializer.toJson(original)
        val restored = LauncherStateSerializer.fromJsonOrNull(json)
        assertEquals(AppSortMode.MOST_USED, restored?.sortMode)
        assertEquals(mapOf("a.app/.Main" to 7, "b.app/.Main" to 2), restored?.appLaunchCounts)

        val invalidModeJson = """{"schemaVersion": 2, "pages": [{"id": "p1", "items": []}], "sortMode": "INEXISTENTE"}"""
        val fallback = LauncherStateSerializer.fromJsonOrNull(invalidModeJson)
        assertEquals(AppSortMode.ALPHABETICAL_ASC, fallback?.sortMode)
        assertEquals(AppSortMode.ALPHABETICAL_ASC, LauncherPersistedState().sortMode)
    }

    @Test
    fun `serializa y normaliza folderColumns y folderRows en GridConfig`() {
        val customGrid = GridConfig(
            columns = 4,
            rows = 5,
            folderColumns = 5,
            folderRows = 4
        )
        val original = LauncherPersistedState(
            gridConfigsByProfile = LayoutProfile.entries.associateWith {
                if (it == LayoutProfile.COMPACT_PORTRAIT) customGrid else GridConfig.defaultFor(it)
            }
        )
        val restored = LauncherStateSerializer.fromJsonOrNull(LauncherStateSerializer.toJson(original))
        val portrait = restored?.gridConfigFor(LayoutProfile.COMPACT_PORTRAIT)
        assertEquals(5, portrait?.folderColumns)
        assertEquals(4, portrait?.folderRows)

        val clamped = GridConfig(folderColumns = 99, folderRows = 0).normalized()
        assertEquals(6, clamped.folderColumns)
        assertEquals(2, clamped.folderRows)
    }

    @Test
    fun `defaults de grilla y dock mantienen proporciones estilo One UI`() {
        val portrait = GridConfig.defaultFor(LayoutProfile.COMPACT_PORTRAIT)
        assertEquals(4, portrait.columns)
        assertEquals(5, portrait.rows)
        assertEquals(62, portrait.iconSizeDp)
        assertEquals(4, portrait.folderColumns)
        assertEquals(4, portrait.folderRows)

        val dock = DockConfig()
        assertEquals(60, dock.iconSizeDp)
        assertEquals(false, dock.showLabels)
    }

    @Test
    fun `serializa y deserializa paleta negra OBSIDIAN`() {
        val state = LauncherPersistedState(
            appearance = AppearanceConfig(
                accentPalette = AccentPalette.OBSIDIAN,
                useThemedIcons = true
            )
        )
        val restored = LauncherStateSerializer.fromJsonOrNull(LauncherStateSerializer.toJson(state))
        assertEquals(AccentPalette.OBSIDIAN, restored?.appearance?.accentPalette)
    }

    @Test
    fun `serializa y normaliza paddingTopDp y paddingBottomDp en DockConfig`() {
        val state = LauncherPersistedState(
            dockConfigsByProfile = mapOf(
                LayoutProfile.COMPACT_PORTRAIT to DockConfig(maxSlots = 5, iconSizeDp = 60, paddingTopDp = 14, paddingBottomDp = 24),
                LayoutProfile.EXPANDED_LANDSCAPE to DockConfig(maxSlots = 9, iconSizeDp = 72, paddingTopDp = 8, paddingBottomDp = 12)
            )
        )
        val restored = LauncherStateSerializer.fromJsonOrNull(LauncherStateSerializer.toJson(state))
        assertEquals(14, restored?.dockConfig?.paddingTopDp)
        assertEquals(24, restored?.dockConfig?.paddingBottomDp)
        assertEquals(9, restored?.dockConfigFor(LayoutProfile.EXPANDED_LANDSCAPE)?.maxSlots)
        assertEquals(72, restored?.dockConfigFor(LayoutProfile.EXPANDED_LANDSCAPE)?.iconSizeDp)

        val legacyJson = """{"schemaVersion":2,"dockConfig":{"maxSlots":4,"iconSizeDp":56,"showLabels":true,"paddingTopDp":10,"paddingBottomDp":12}}"""
        val migrated = LauncherStateSerializer.fromJsonOrNull(legacyJson)
        assertEquals(4, migrated?.dockConfigFor(LayoutProfile.COMPACT_PORTRAIT)?.maxSlots)
        assertEquals(5, migrated?.dockConfigFor(LayoutProfile.COMPACT_LANDSCAPE)?.maxSlots)
        assertEquals(6, migrated?.gridConfigFor(LayoutProfile.COMPACT_LANDSCAPE)?.columns)
        assertEquals(3, migrated?.gridConfigFor(LayoutProfile.COMPACT_LANDSCAPE)?.rows)
        assertEquals(7, migrated?.dockConfigFor(LayoutProfile.EXPANDED_PORTRAIT)?.maxSlots)
        assertEquals(6, migrated?.gridConfigFor(LayoutProfile.EXPANDED_PORTRAIT)?.columns)
        assertEquals(8, migrated?.dockConfigFor(LayoutProfile.EXPANDED_LANDSCAPE)?.maxSlots)

        val clamped = DockConfig(paddingTopDp = -5, paddingBottomDp = 99).normalized()
        assertEquals(0, clamped.paddingTopDp)
        assertEquals(48, clamped.paddingBottomDp)
    }

    @Test
    fun `D1 serializa y deserializa favoriteWallpaperUris`() {
        val state = LauncherPersistedState(
            wallpaperConfig = WallpaperConfig(
                favoriteWallpaperUris = setOf("file:///walls/fav1.jpg", "file:///walls/fav2.png")
            )
        )
        val restored = LauncherStateSerializer.fromJsonOrNull(LauncherStateSerializer.toJson(state))
        assertEquals(
            setOf("file:///walls/fav1.jpg", "file:///walls/fav2.png"),
            restored?.wallpaperConfig?.favoriteWallpaperUris
        )
    }

    @Test
    fun `D2 serializa y deserializa rotationSource con fallback seguro`() {
        val state = LauncherPersistedState(
            wallpaperConfig = WallpaperConfig(rotationSource = WallpaperRotationSource.FAVORITES)
        )
        val restored = LauncherStateSerializer.fromJsonOrNull(LauncherStateSerializer.toJson(state))
        assertEquals(WallpaperRotationSource.FAVORITES, restored?.wallpaperConfig?.rotationSource)
    }

    @Test
    fun `migra fixture schemaVersion 2 sin placementOverridesByProfile y preserva overrides v3`() {
        val v2Fixture = """
            {
              "schemaVersion": 2,
              "pages": [
                {
                  "id": "page-1",
                  "items": [
                    {"type": "app", "id": "a1", "componentKey": "com.a/.Main", "packageName": "com.a", "col": 7, "row": 3}
                  ]
                }
              ],
              "dockItems": []
            }
        """.trimIndent()
        val migrated = LauncherStateSerializer.fromJsonOrNull(v2Fixture)
        assertEquals(0, migrated?.placementOverridesByProfile?.size)
        assertEquals(7, migrated?.pages?.firstOrNull()?.items?.firstOrNull()?.col)

        val withOverride = migrated!!.copy(
            placementOverridesByProfile = mapOf(
                LayoutProfile.COMPACT_PORTRAIT to ar.carpincho.launcher.domain.model.ProfilePlacementOverride(
                    pageIds = listOf("page-1"),
                    placements = mapOf(
                        "a1" to ar.carpincho.launcher.domain.model.ItemPlacement("page-1", col = 2, row = 4)
                    )
                )
            )
        )
        val roundTrip = LauncherStateSerializer.fromJsonOrNull(LauncherStateSerializer.toJson(withOverride))
        assertEquals(
            2,
            roundTrip?.placementOverridesByProfile?.get(LayoutProfile.COMPACT_PORTRAIT)?.placements?.get("a1")?.col
        )
        assertEquals(
            4,
            roundTrip?.placementOverridesByProfile?.get(LayoutProfile.COMPACT_PORTRAIT)?.placements?.get("a1")?.row
        )
    }

    @Test
    fun `importar layout con pages vacio garantiza al menos una pagina`() {
        val emptyPagesJson = """{"schemaVersion":3,"pages":[],"dockItems":[]}"""
        val restored = LauncherStateSerializer.fromJson(emptyPagesJson)
        assertTrue(restored.pages.isNotEmpty())
        assertEquals("page-1", restored.pages.first().id)
    }

    @Test
    fun `DockConfig serializa position con default BOTTOM en fixtures previos`() {
        val state = LauncherPersistedState(
            dockConfigsByProfile = mapOf(
                LayoutProfile.EXPANDED_LANDSCAPE to DockConfig(
                    maxSlots = 8,
                    iconSizeDp = 68,
                    position = ar.carpincho.launcher.domain.model.DockPosition.START
                )
            )
        )
        val roundTrip = LauncherStateSerializer.fromJson(LauncherStateSerializer.toJson(state))
        assertEquals(
            ar.carpincho.launcher.domain.model.DockPosition.START,
            roundTrip.dockConfigFor(LayoutProfile.EXPANDED_LANDSCAPE).position
        )
        assertEquals(
            ar.carpincho.launcher.domain.model.DockPosition.BOTTOM,
            roundTrip.dockConfigFor(LayoutProfile.COMPACT_PORTRAIT).position
        )
    }

    @Test
    fun `F migra autoRotateWifiOnly legacy a autoRotateUnmeteredOnly y serializa el nuevo nombre`() {
        val legacyJson = """
            {
              "schemaVersion": 2,
              "pages": [{"id": "p1", "items": []}],
              "wallpaperConfig": {
                "autoRotateWifiOnly": false
              }
            }
        """.trimIndent()
        val migrated = LauncherStateSerializer.fromJsonOrNull(legacyJson)!!
        assertEquals(false, migrated.wallpaperConfig.autoRotateUnmeteredOnly)

        val reserialized = LauncherStateSerializer.toJson(migrated)
        assertTrue(reserialized.contains("\"autoRotateUnmeteredOnly\":false"))
        assertEquals(false, LauncherStateSerializer.fromJsonOrNull(reserialized)?.wallpaperConfig?.autoRotateUnmeteredOnly)
    }

    @Test
    fun `appLaunchCounts ordena descendente antes de truncar y persiste WallhavenFilter seed`() {
        val counts = linkedMapOf<String, Int>()
        for (i in 1..MAX_LAUNCH_COUNT_ENTRIES) {
            counts["low.$i/.Main"] = 1
        }
        counts["top.one/.Main"] = 999
        counts["top.two/.Main"] = 500

        val state = LauncherPersistedState(
            appLaunchCounts = counts,
            wallpaperConfig = WallpaperConfig(
                filter = WallhavenFilter(
                    sorting = "random",
                    page = 2,
                    seed = "Xyz789"
                )
            )
        )

        val restored = LauncherStateSerializer.fromJsonOrNull(LauncherStateSerializer.toJson(state))!!
        assertEquals(MAX_LAUNCH_COUNT_ENTRIES, restored.appLaunchCounts.size)
        assertEquals(999, restored.appLaunchCounts["top.one/.Main"])
        assertEquals(500, restored.appLaunchCounts["top.two/.Main"])
        assertEquals("Xyz789", restored.wallpaperConfig.filter.seed)
    }

    @Test
    fun `widgetOpacityPercent se normaliza hace roundTrip y mantiene compatibilidad con JSON previo`() {
        val clampedLow = AppearanceConfig(widgetOpacityPercent = 5).normalized()
        val clampedHigh = AppearanceConfig(widgetOpacityPercent = 140).normalized()
        assertEquals(20, clampedLow.widgetOpacityPercent)
        assertEquals(100, clampedHigh.widgetOpacityPercent)
        assertEquals(82, AppearanceConfig().widgetOpacityPercent)

        val state = LauncherPersistedState(
            appearance = AppearanceConfig(widgetOpacityPercent = 64)
        )
        val json = LauncherStateSerializer.toJson(state)
        val restored = LauncherStateSerializer.fromJsonOrNull(json)!!
        assertEquals(64, restored.appearance.widgetOpacityPercent)

        val legacyJsonWithoutWidgetOpacity = """
            {
              "schemaVersion": 2,
              "pages": [{"id": "p1", "items": []}],
              "appearance": {
                "surfaceStyle": "LIQUID_CRYSTAL",
                "folderOpacityPercent": 75
              }
            }
        """.trimIndent()
        val migrated = LauncherStateSerializer.fromJsonOrNull(legacyJsonWithoutWidgetOpacity)!!
        assertEquals(75, migrated.appearance.widgetOpacityPercent)
    }
}
