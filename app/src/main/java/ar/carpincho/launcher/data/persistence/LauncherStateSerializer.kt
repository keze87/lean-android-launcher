/**
 * Qué hace: Serializa y deserializa LauncherPersistedState en JSON con soporte de migración desde preferencias v1.
 * Cómo se usa: LauncherStateStore usa toJson/fromJson para persistir atómicamente el estado del launcher.
 */
package ar.carpincho.launcher.data.persistence

import ar.carpincho.launcher.domain.grid.GridEngine
import ar.carpincho.launcher.domain.model.AccentPalette
import ar.carpincho.launcher.domain.model.AppSortMode
import ar.carpincho.launcher.domain.model.AppearanceConfig
import ar.carpincho.launcher.domain.model.CURRENT_SCHEMA_VERSION
import ar.carpincho.launcher.domain.model.DEFAULT_MIN_WALLPAPER_DIMENSION
import ar.carpincho.launcher.domain.model.DockConfig
import ar.carpincho.launcher.domain.model.DockItem
import ar.carpincho.launcher.domain.model.DockPosition
import ar.carpincho.launcher.domain.model.GesturesConfig
import ar.carpincho.launcher.domain.model.GridConfig
import ar.carpincho.launcher.domain.model.GridItem
import ar.carpincho.launcher.domain.model.HomeGestureAction
import ar.carpincho.launcher.domain.model.HomePageModel
import ar.carpincho.launcher.domain.model.IconShape
import ar.carpincho.launcher.domain.model.ItemPlacement
import ar.carpincho.launcher.domain.model.LauncherPersistedState
import ar.carpincho.launcher.domain.model.LayoutProfile
import ar.carpincho.launcher.domain.model.MAX_LAUNCH_COUNT_ENTRIES
import ar.carpincho.launcher.domain.model.MAX_RECENT_APPS
import ar.carpincho.launcher.domain.model.PageIndicatorStyle
import ar.carpincho.launcher.domain.model.ProfilePlacementOverride
import ar.carpincho.launcher.domain.model.ScreenOrientationMode
import ar.carpincho.launcher.domain.model.SurfaceStyle
import ar.carpincho.launcher.domain.model.ThemeMode
import ar.carpincho.launcher.domain.model.WallhavenCategory
import ar.carpincho.launcher.domain.model.WallhavenFilter
import ar.carpincho.launcher.domain.model.WallpaperConfig
import ar.carpincho.launcher.domain.model.WallpaperRotationSource
import ar.carpincho.launcher.domain.model.WeatherWidgetConfig
import ar.carpincho.launcher.domain.model.normalizeHiddenPackages
import ar.carpincho.launcher.domain.model.normalizeRotateMinutes
import ar.carpincho.launcher.domain.model.normalizeWallhavenSorting
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

object LauncherStateSerializer {

    fun toJson(state: LauncherPersistedState): String {
        val root = JSONObject()
        root.put("schemaVersion", CURRENT_SCHEMA_VERSION)

        root.put("pages", JSONArray().apply {
            state.pages.forEach { page ->
                put(JSONObject().apply {
                    put("id", page.id)
                    put("items", JSONArray().apply {
                        page.items.forEach { item -> put(serializeGridItem(item)) }
                    })
                })
            }
        })

        if (state.placementOverridesByProfile.isNotEmpty()) {
            root.put("placementOverridesByProfile", JSONObject().apply {
                state.placementOverridesByProfile.forEach { (profile, override) ->
                    put(profile.name, JSONObject().apply {
                        put("pageIds", JSONArray(override.pageIds))
                        put("placements", JSONObject().apply {
                            override.placements.forEach { (itemId, placement) ->
                                put(itemId, JSONObject().apply {
                                    put("pageId", placement.pageId)
                                    put("col", placement.col)
                                    put("row", placement.row)
                                    put("colSpan", placement.colSpan)
                                    put("rowSpan", placement.rowSpan)
                                })
                            }
                        })
                    })
                }
            })
        }

        root.put("dockItems", JSONArray().apply {
            state.dockItems.forEach { dockItem -> put(serializeDockItem(dockItem)) }
        })

        root.put("dockConfig", JSONObject().apply {
            val legacyDock = state.dockConfigFor(LayoutProfile.COMPACT_PORTRAIT)
            put("enabled", legacyDock.enabled)
            put("maxSlots", legacyDock.maxSlots)
            put("iconSizeDp", legacyDock.iconSizeDp)
            put("showLabels", legacyDock.showLabels)
            put("paddingTopDp", legacyDock.paddingTopDp)
            put("paddingBottomDp", legacyDock.paddingBottomDp)
            put("position", legacyDock.position.name)
            put("showSearchPill", legacyDock.showSearchPill)
            put("useSuggestedApps", legacyDock.useSuggestedApps)
        })

        root.put("dockConfigs", JSONObject().apply {
            LayoutProfile.entries.forEach { profile ->
                val cfg = state.dockConfigFor(profile)
                put(profile.name, JSONObject().apply {
                    put("enabled", cfg.enabled)
                    put("maxSlots", cfg.maxSlots)
                    put("iconSizeDp", cfg.iconSizeDp)
                    put("showLabels", cfg.showLabels)
                    put("paddingTopDp", cfg.paddingTopDp)
                    put("paddingBottomDp", cfg.paddingBottomDp)
                    put("position", cfg.position.name)
                    put("showSearchPill", cfg.showSearchPill)
                    put("useSuggestedApps", cfg.useSuggestedApps)
                })
            }
        })

        root.put("gridConfigs", JSONObject().apply {
            LayoutProfile.entries.forEach { profile ->
                val cfg = state.gridConfigFor(profile)
                put(profile.name, JSONObject().apply {
                    put("columns", cfg.columns)
                    put("rows", cfg.rows)
                    put("folderColumns", cfg.folderColumns)
                    put("folderRows", cfg.folderRows)
                    put("horizontalSpacingDp", cfg.horizontalSpacingDp)
                    put("verticalSpacingDp", cfg.verticalSpacingDp)
                    put("iconSizeDp", cfg.iconSizeDp)
                    put("iconLabelGapDp", cfg.iconLabelGapDp)
                    put("showLabels", cfg.showLabels)
                    put("marginHorizontalDp", cfg.marginHorizontalDp)
                    put("marginVerticalDp", cfg.marginVerticalDp)
                    put("pageIndicatorStyle", cfg.pageIndicatorStyle.name)
                    put("autoDeleteEmptyFolders", cfg.autoDeleteEmptyFolders)
                })
            }
        })

        root.put("hiddenPackages", JSONArray(state.hiddenPackages.toList()))
        root.put("recentAppKeys", JSONArray(state.recentAppKeys.take(MAX_RECENT_APPS)))
        root.put("cyclicPages", state.cyclicPages)
        root.put("sortMode", state.sortMode.name)
        root.put("trackAppUsageStats", state.trackAppUsageStats)
        root.put("gestures", JSONObject().apply {
            put("swipeDown", state.gestures.swipeDown.name)
            put("swipeUp", state.gestures.swipeUp.name)
            put("doubleTap", state.gestures.doubleTap.name)
        })
        root.put("appLaunchCounts", JSONObject().apply {
            state.appLaunchCounts.entries
                .filter { it.key.isNotBlank() && it.value > 0 }
                .sortedByDescending { it.value }
                .take(MAX_LAUNCH_COUNT_ENTRIES)
                .forEach { (key, count) -> put(key, count) }
        })

        val normAppearance = state.appearance.normalized()
        root.put("appearance", JSONObject().apply {
            put("themeMode", normAppearance.themeMode.name)
            put("accentPalette", normAppearance.accentPalette.name)
            put("iconShape", normAppearance.iconShape.name)
            if (normAppearance.folderIconShape != null) {
                put("folderIconShape", normAppearance.folderIconShape.name)
            }
            put("useThemedIcons", normAppearance.useThemedIcons)
            put("showNotificationBadges", normAppearance.showNotificationBadges)
            put("surfaceStyle", normAppearance.surfaceStyle.name)
            put("dockOpacityPercent", normAppearance.dockOpacityPercent)
            put("folderOpacityPercent", normAppearance.folderOpacityPercent)
            put("widgetOpacityPercent", normAppearance.widgetOpacityPercent)
            put("glassBlurDp", normAppearance.glassBlurDp)
            put("reduceGlassEffects", normAppearance.reduceGlassEffects)
            put("hapticsEnabled", normAppearance.hapticsEnabled)
            put("orientationMode", normAppearance.orientationMode.name)
        })

        root.put("weatherConfig", JSONObject().apply {
            put("city", state.weatherConfig.city)
            put("useDeviceLocation", state.weatherConfig.useDeviceLocation)
            put("useFahrenheit", state.weatherConfig.useFahrenheit)
            put("use24HourFormat", state.weatherConfig.use24HourFormat)
            put("dateFormatPattern", state.weatherConfig.dateFormatPattern)
            put("showForecast", state.weatherConfig.showForecast)
        })

        root.put("wallpaperConfig", JSONObject().apply {
            val f = state.wallpaperConfig.filter.normalized()
            put("filter", JSONObject().apply {
                put("query", f.query)
                put("categories", JSONArray(f.categories.map { it.name }))
                put("sorting", f.sorting)
                put("minDimension", f.minDimension)
                put("apiKey", f.apiKey)
                put("page", f.page)
                put("seed", f.seed)
            })
            put("autoRotateMinutes", state.wallpaperConfig.autoRotateMinutes)
            put("autoRotateUnmeteredOnly", state.wallpaperConfig.autoRotateUnmeteredOnly)
            put("rotationSource", state.wallpaperConfig.rotationSource.name)
            put("defaultWallpaperUri", state.wallpaperConfig.defaultWallpaperUri)
            put("currentWallpaperUrl", state.wallpaperConfig.currentWallpaperUrl)
            put("sourceWallpaperUrl", state.wallpaperConfig.sourceWallpaperUrl)
            put("favoriteWallpaperUris", JSONArray(state.wallpaperConfig.favoriteWallpaperUris.toList()))
            put("enableParallax", state.wallpaperConfig.enableParallax)
            put("enableSinglePageScrollParallax", state.wallpaperConfig.enableSinglePageScrollParallax)
            put("enableTiltParallax", state.wallpaperConfig.enableTiltParallax)
            put("useSystemWallpaper", state.wallpaperConfig.useSystemWallpaper)
        })

        return root.toString()
    }

    fun fromJson(raw: String): LauncherPersistedState =
        fromJsonOrNull(raw) ?: LauncherPersistedState()

    fun fromJsonOrNull(raw: String): LauncherPersistedState? {
        if (raw.isBlank()) return null
        return runCatching {
            val root = JSONObject(raw)
            if (root.length() == 0) return null
            val schemaVersion = root.optInt("schemaVersion", CURRENT_SCHEMA_VERSION)
            if (schemaVersion !in 1..CURRENT_SCHEMA_VERSION) return null

            val pagesArr = root.optJSONArray("pages")
            val parsedPages = buildList {
                if (pagesArr != null) {
                    for (i in 0 until pagesArr.length()) {
                        val pObj = pagesArr.optJSONObject(i) ?: continue
                        val pageId = pObj.optString("id", "").ifBlank { "page-${i + 1}" }
                        val itemsArr = pObj.optJSONArray("items")
                        val items = buildList {
                            if (itemsArr != null) {
                                for (j in 0 until itemsArr.length()) {
                                    val itemObj = itemsArr.optJSONObject(j) ?: continue
                                    deserializeGridItem(itemObj)?.let { add(it) }
                                }
                            }
                        }
                        add(HomePageModel(id = pageId, items = items))
                    }
                }
            }.ifEmpty { listOf(HomePageModel(id = "page-1")) }

            val dockArr = root.optJSONArray("dockItems")
            val parsedDock = buildList {
                if (dockArr != null) {
                    for (i in 0 until dockArr.length()) {
                        val dObj = dockArr.optJSONObject(i) ?: continue
                        deserializeDockItem(dObj)?.let { add(it) }
                    }
                }
            }

            val dockCfgsObj = root.optJSONObject("dockConfigs")
            val legacyDockObj = root.optJSONObject("dockConfig")
            val dockConfigsByProfile = LayoutProfile.entries.associateWith { profile ->
                val defaults = DockConfig.defaultFor(profile)
                val obj = dockCfgsObj?.optJSONObject(profile.name)
                    ?: if (profile == LayoutProfile.COMPACT_PORTRAIT) legacyDockObj else null
                if (obj == null) {
                    defaults
                } else {
                    DockConfig(
                        enabled = obj.optBoolean("enabled", defaults.enabled),
                        maxSlots = obj.optInt("maxSlots", defaults.maxSlots),
                        iconSizeDp = obj.optInt("iconSizeDp", defaults.iconSizeDp),
                        showLabels = obj.optBoolean("showLabels", defaults.showLabels),
                        paddingTopDp = obj.optInt("paddingTopDp", defaults.paddingTopDp),
                        paddingBottomDp = obj.optInt("paddingBottomDp", defaults.paddingBottomDp),
                        position = enumOrDefault(obj.optString("position", ""), defaults.position),
                        showSearchPill = obj.optBoolean("showSearchPill", defaults.showSearchPill),
                        useSuggestedApps = obj.optBoolean("useSuggestedApps", defaults.useSuggestedApps)
                    ).normalized()
                }
            }

            val gridsObj = root.optJSONObject("gridConfigs")
            val gridMap = LayoutProfile.entries.associateWith { profile ->
                val defaults = GridConfig.defaultFor(profile)
                val obj = gridsObj?.optJSONObject(profile.name)
                if (obj == null) {
                    defaults
                } else {
                    GridConfig(
                        columns = obj.optInt("columns", defaults.columns),
                        rows = obj.optInt("rows", defaults.rows),
                        folderColumns = obj.optInt("folderColumns", defaults.folderColumns),
                        folderRows = obj.optInt("folderRows", defaults.folderRows),
                        horizontalSpacingDp = obj.optInt("horizontalSpacingDp", defaults.horizontalSpacingDp),
                        verticalSpacingDp = obj.optInt("verticalSpacingDp", defaults.verticalSpacingDp),
                        iconSizeDp = obj.optInt("iconSizeDp", defaults.iconSizeDp),
                        iconLabelGapDp = obj.optInt("iconLabelGapDp", defaults.iconLabelGapDp),
                        showLabels = obj.optBoolean("showLabels", defaults.showLabels),
                        marginHorizontalDp = obj.optInt("marginHorizontalDp", defaults.marginHorizontalDp),
                        marginVerticalDp = obj.optInt("marginVerticalDp", defaults.marginVerticalDp),
                        pageIndicatorStyle = enumOrDefault(
                            obj.optString("pageIndicatorStyle", ""),
                            defaults.pageIndicatorStyle
                        ),
                        autoDeleteEmptyFolders = obj.optBoolean(
                            "autoDeleteEmptyFolders",
                            defaults.autoDeleteEmptyFolders
                        )
                    ).normalized()
                }
            }

            val hiddenSet = normalizeHiddenPackages(readStringList(root.optJSONArray("hiddenPackages")).toSet())
            val recents = readStringList(root.optJSONArray("recentAppKeys")).distinct().take(MAX_RECENT_APPS)

            val appObj = root.optJSONObject("appearance")
            val appearance = if (appObj != null) {
                AppearanceConfig(
                    themeMode = enumOrDefault(appObj.optString("themeMode", ""), ThemeMode.SYSTEM),
                    accentPalette = enumOrDefault(appObj.optString("accentPalette", ""), AccentPalette.CARPINCHO_AMBER),
                    iconShape = enumOrDefault(appObj.optString("iconShape", ""), IconShape.SQUIRCLE),
                    folderIconShape = appObj.optString("folderIconShape", "").takeIf { it.isNotBlank() }?.let { raw ->
                        runCatching { enumValueOf<IconShape>(raw) }.getOrNull()
                    },
                    useThemedIcons = appObj.optBoolean("useThemedIcons", false),
                    showNotificationBadges = appObj.optBoolean("showNotificationBadges", true),
                    surfaceStyle = enumOrDefault(appObj.optString("surfaceStyle", ""), SurfaceStyle.STANDARD),
                    dockOpacityPercent = appObj.optInt("dockOpacityPercent", 0),
                    folderOpacityPercent = appObj.optInt("folderOpacityPercent", 92),
                    widgetOpacityPercent = appObj.optInt("widgetOpacityPercent", appObj.optInt("folderOpacityPercent", 82)),
                    glassBlurDp = appObj.optInt("glassBlurDp", 16),
                    reduceGlassEffects = appObj.optBoolean("reduceGlassEffects", false),
                    hapticsEnabled = appObj.optBoolean("hapticsEnabled", true),
                    orientationMode = enumOrDefault(appObj.optString("orientationMode", ""), ScreenOrientationMode.SYSTEM)
                ).normalized()
            } else {
                AppearanceConfig()
            }

            val gesturesObj = root.optJSONObject("gestures")
            val gestures = if (gesturesObj != null) {
                GesturesConfig(
                    swipeDown = enumOrDefault(gesturesObj.optString("swipeDown", ""), HomeGestureAction.NOTIFICATIONS),
                    swipeUp = enumOrDefault(gesturesObj.optString("swipeUp", ""), HomeGestureAction.SEARCH),
                    doubleTap = enumOrDefault(gesturesObj.optString("doubleTap", ""), HomeGestureAction.NONE)
                )
            } else {
                GesturesConfig()
            }
            val trackAppUsageStats = root.optBoolean("trackAppUsageStats", true)

            val weatherObj = root.optJSONObject("weatherConfig")
            val weatherConfig = if (weatherObj != null) {
                WeatherWidgetConfig(
                    city = weatherObj.optString("city", "").trim(),
                    useDeviceLocation = weatherObj.optBoolean("useDeviceLocation", false),
                    useFahrenheit = weatherObj.optBoolean("useFahrenheit", false),
                    use24HourFormat = weatherObj.optBoolean("use24HourFormat", true),
                    dateFormatPattern = weatherObj.optString("dateFormatPattern", "EEE d MMM").ifBlank { "EEE d MMM" },
                    showForecast = weatherObj.optBoolean("showForecast", true)
                )
            } else {
                WeatherWidgetConfig()
            }

            val wallObj = root.optJSONObject("wallpaperConfig")
            val wallpaperConfig = if (wallObj != null) {
                val fObj = wallObj.optJSONObject("filter")
                val filter = if (fObj != null) {
                    val cats = readStringList(fObj.optJSONArray("categories"))
                        .mapNotNull { runCatching { WallhavenCategory.valueOf(it) }.getOrNull() }
                        .toSet()
                    val minDimension = when {
                        fObj.has("minDimension") -> fObj.optInt("minDimension", DEFAULT_MIN_WALLPAPER_DIMENSION)
                        fObj.has("minWidth") || fObj.has("minHeight") -> migrateLegacyMinResolution(
                            fObj.optInt("minWidth", 1280),
                            fObj.optInt("minHeight", 720)
                        )
                        else -> DEFAULT_MIN_WALLPAPER_DIMENSION
                    }
                    WallhavenFilter(
                        query = fObj.optString("query", ""),
                        categories = cats.ifEmpty { setOf(WallhavenCategory.GENERAL, WallhavenCategory.ANIME) },
                        sorting = normalizeWallhavenSorting(fObj.optString("sorting", "")),
                        minDimension = minDimension,
                        apiKey = fObj.optString("apiKey", ""),
                        page = fObj.optInt("page", 1),
                        seed = fObj.optString("seed", "")
                    ).normalized()
                } else {
                    WallhavenFilter()
                }
                WallpaperConfig(
                    filter = filter,
                    autoRotateMinutes = normalizeRotateMinutes(wallObj.optInt("autoRotateMinutes", 0)),
                    autoRotateUnmeteredOnly = when {
                        wallObj.has("autoRotateUnmeteredOnly") -> wallObj.optBoolean("autoRotateUnmeteredOnly", true)
                        wallObj.has("autoRotateWifiOnly") -> wallObj.optBoolean("autoRotateWifiOnly", true)
                        else -> true
                    },
                    rotationSource = enumOrDefault(
                        wallObj.optString("rotationSource", ""),
                        WallpaperRotationSource.WALLHAVEN
                    ),
                    defaultWallpaperUri = wallObj.optString("defaultWallpaperUri", "").trim(),
                    currentWallpaperUrl = wallObj.optString("currentWallpaperUrl", "").trim(),
                    sourceWallpaperUrl = wallObj.optString("sourceWallpaperUrl", "").trim(),
                    favoriteWallpaperUris = readStringList(wallObj.optJSONArray("favoriteWallpaperUris")).toSet(),
                    enableParallax = wallObj.optBoolean("enableParallax", true),
                    enableSinglePageScrollParallax = wallObj.optBoolean("enableSinglePageScrollParallax", true),
                    enableTiltParallax = wallObj.optBoolean("enableTiltParallax", false),
                    useSystemWallpaper = wallObj.optBoolean("useSystemWallpaper", false)
                )
            } else {
                WallpaperConfig()
            }

            val launchCountsObj = root.optJSONObject("appLaunchCounts")
            val parsedLaunchCounts = buildList {
                if (launchCountsObj != null) {
                    val keys = launchCountsObj.keys()
                    while (keys.hasNext()) {
                        val key = keys.next().trim()
                        val count = launchCountsObj.optInt(key, 0)
                        if (key.isNotEmpty() && count > 0) {
                            add(key to count)
                        }
                    }
                }
            }
                .sortedByDescending { it.second }
                .take(MAX_LAUNCH_COUNT_ENTRIES)
                .toMap()

            val parsedOverrides = buildMap {
                val overridesObj = root.optJSONObject("placementOverridesByProfile") ?: return@buildMap
                LayoutProfile.entries.forEach { profile ->
                    val pObj = overridesObj.optJSONObject(profile.name) ?: return@forEach
                    val pageIds = readStringList(pObj.optJSONArray("pageIds"))
                    val placementsObj = pObj.optJSONObject("placements")
                    val placements = buildMap {
                        if (placementsObj != null) {
                            val keys = placementsObj.keys()
                            while (keys.hasNext()) {
                                val itemId = keys.next().trim()
                                val itemPlacementObj = placementsObj.optJSONObject(itemId) ?: continue
                                val pageId = itemPlacementObj.optString("pageId", "").trim()
                                if (itemId.isEmpty() || pageId.isEmpty()) continue
                                put(
                                    itemId,
                                    ItemPlacement(
                                        pageId = pageId,
                                        col = itemPlacementObj.optInt("col", 0).coerceAtLeast(0),
                                        row = itemPlacementObj.optInt("row", 0).coerceAtLeast(0),
                                        colSpan = itemPlacementObj.optInt("colSpan", 1).coerceAtLeast(1),
                                        rowSpan = itemPlacementObj.optInt("rowSpan", 1).coerceAtLeast(1)
                                    )
                                )
                            }
                        }
                    }
                    if (pageIds.isNotEmpty() || placements.isNotEmpty()) {
                        put(profile, ProfilePlacementOverride(pageIds = pageIds, placements = placements))
                    }
                }
            }

            GridEngine.sanitizeStateInvariants(
                LauncherPersistedState(
                    schemaVersion = CURRENT_SCHEMA_VERSION,
                    pages = parsedPages,
                    placementOverridesByProfile = parsedOverrides,
                    dockItems = parsedDock,
                    dockConfigsByProfile = dockConfigsByProfile,
                    gridConfigsByProfile = gridMap,
                    hiddenPackages = hiddenSet,
                    recentAppKeys = recents,
                    appearance = appearance,
                    gestures = gestures,
                    trackAppUsageStats = trackAppUsageStats,
                    cyclicPages = root.optBoolean("cyclicPages", false),
                    sortMode = enumOrDefault(root.optString("sortMode", ""), AppSortMode.ALPHABETICAL_ASC),
                    appLaunchCounts = parsedLaunchCounts,
                    weatherConfig = weatherConfig,
                    wallpaperConfig = wallpaperConfig
                )
            )
        }.getOrNull()
    }

    /**
     * Migra los datos de la versión anterior (gtv_apple_launcher_prefs) sin perder favoritos, ocultas, clima ni Wallhaven.
     */
    fun migrateFromLegacyV1(
        favoritePackages: List<String>,
        wallhavenQuery: String,
        wallhavenSorting: String,
        wallhavenMinResolution: String,
        wallhavenApiKey: String,
        autoRotateMinutes: Int,
        weatherCity: String,
        useFahrenheit: Boolean,
        defaultWallpaperUri: String,
        hiddenPackages: Set<String>
    ): LauncherPersistedState {
        val dock = favoritePackages
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .map { pkg ->
                DockItem.DockApp(
                    id = "dock-${UUID.randomUUID().toString().take(8)}",
                    componentKey = pkg,
                    packageName = pkg
                )
            }

        val resParts = wallhavenMinResolution.lowercase().split("x")
        val minW = resParts.getOrNull(0)?.toIntOrNull()
        val minH = resParts.getOrNull(1)?.toIntOrNull()
        val minDim = if (minW != null && minH != null) {
            migrateLegacyMinResolution(minW, minH)
        } else {
            DEFAULT_MIN_WALLPAPER_DIMENSION
        }

        val initialPage = HomePageModel(
            id = "page-1",
            items = listOf(
                GridItem.WeatherClockWidgetItem(
                    id = "weather-clock-main",
                    col = 0,
                    row = 0,
                    colSpan = 4,
                    rowSpan = 1
                )
            )
        )

        return LauncherPersistedState(
            schemaVersion = CURRENT_SCHEMA_VERSION,
            pages = listOf(initialPage),
            dockItems = dock,
            hiddenPackages = normalizeHiddenPackages(hiddenPackages),
            weatherConfig = WeatherWidgetConfig(
                city = weatherCity.trim(),
                useFahrenheit = useFahrenheit
            ),
            wallpaperConfig = WallpaperConfig(
                filter = WallhavenFilter(
                    query = wallhavenQuery.trim(),
                    sorting = normalizeWallhavenSorting(wallhavenSorting),
                    minDimension = minDim,
                    apiKey = wallhavenApiKey.trim()
                ).normalized(),
                autoRotateMinutes = normalizeRotateMinutes(autoRotateMinutes),
                defaultWallpaperUri = defaultWallpaperUri.trim()
            )
        )
    }

    private fun serializeGridItem(item: GridItem): JSONObject = JSONObject().apply {
        put("id", item.id)
        put("col", item.col)
        put("row", item.row)
        when (item) {
            is GridItem.AppItem -> {
                put("type", "app")
                put("componentKey", item.componentKey)
                put("packageName", item.packageName)
            }
            is GridItem.FolderItem -> {
                put("type", "folder")
                put("name", item.name)
                put("appKeys", JSONArray(item.appKeys))
                if (item.coverAppKey != null) put("coverAppKey", item.coverAppKey)
            }
            is GridItem.NativeWidgetItem -> {
                put("type", "native_widget")
                put("appWidgetId", item.appWidgetId)
                put("providerComponent", item.providerComponent)
                put("colSpan", item.colSpan)
                put("rowSpan", item.rowSpan)
                put("minColSpan", item.minColSpan)
                put("minRowSpan", item.minRowSpan)
                put("maxColSpan", item.maxColSpan)
                put("maxRowSpan", item.maxRowSpan)
            }
            is GridItem.WeatherClockWidgetItem -> {
                put("type", "weather_clock")
                put("colSpan", item.colSpan)
                put("rowSpan", item.rowSpan)
            }
        }
    }

    private fun deserializeGridItem(obj: JSONObject): GridItem? {
        val id = obj.optString("id", "").ifBlank { return null }
        val col = obj.optInt("col", 0).coerceAtLeast(0)
        val row = obj.optInt("row", 0).coerceAtLeast(0)
        return when (obj.optString("type", "")) {
            "app" -> {
                val key = obj.optString("componentKey", "").ifBlank { return null }
                val pkg = obj.optString("packageName", "").ifBlank { key.substringBefore('/') }
                GridItem.AppItem(id, key, pkg, col, row)
            }
            "folder" -> {
                val name = obj.optString("name", "Carpeta").ifBlank { "Carpeta" }
                val keys = readStringList(obj.optJSONArray("appKeys"))
                val coverKey = obj.optString("coverAppKey", "").trim().ifEmpty { null }
                GridItem.FolderItem(id, name, keys, col, row, coverAppKey = coverKey)
            }
            "native_widget" -> {
                val widgetId = obj.optInt("appWidgetId", -1)
                if (widgetId < 0) return null
                val rawMinCol = obj.optInt("minColSpan", 1).coerceAtLeast(1)
                val rawMinRow = obj.optInt("minRowSpan", 1).coerceAtLeast(1)
                val safeMaxCol = maxOf(obj.optInt("maxColSpan", 6).coerceAtLeast(1), rawMinCol)
                val safeMaxRow = maxOf(obj.optInt("maxRowSpan", 6).coerceAtLeast(1), rawMinRow)
                GridItem.NativeWidgetItem(
                    id = id,
                    appWidgetId = widgetId,
                    providerComponent = obj.optString("providerComponent", ""),
                    col = col,
                    row = row,
                    colSpan = obj.optInt("colSpan", 2).coerceIn(rawMinCol, safeMaxCol),
                    rowSpan = obj.optInt("rowSpan", 1).coerceIn(rawMinRow, safeMaxRow),
                    minColSpan = rawMinCol,
                    minRowSpan = rawMinRow,
                    maxColSpan = safeMaxCol,
                    maxRowSpan = safeMaxRow
                )
            }
            "weather_clock" -> GridItem.WeatherClockWidgetItem(
                id = id,
                col = col,
                row = row,
                colSpan = obj.optInt("colSpan", 4).coerceAtLeast(1),
                rowSpan = obj.optInt("rowSpan", 1).coerceAtLeast(1)
            )
            else -> null
        }
    }

    private fun serializeDockItem(item: DockItem): JSONObject = JSONObject().apply {
        put("id", item.id)
        when (item) {
            is DockItem.DockApp -> {
                put("type", "app")
                put("componentKey", item.componentKey)
                put("packageName", item.packageName)
            }
            is DockItem.DockFolder -> {
                put("type", "folder")
                put("name", item.name)
                put("appKeys", JSONArray(item.appKeys))
                if (item.coverAppKey != null) put("coverAppKey", item.coverAppKey)
            }
        }
    }

    private fun deserializeDockItem(obj: JSONObject): DockItem? {
        val id = obj.optString("id", "").ifBlank { return null }
        return when (obj.optString("type", "")) {
            "app" -> {
                val key = obj.optString("componentKey", "").ifBlank { return null }
                val pkg = obj.optString("packageName", "").ifBlank { key.substringBefore('/') }
                DockItem.DockApp(id, key, pkg)
            }
            "folder" -> DockItem.DockFolder(
                id = id,
                name = obj.optString("name", "Carpeta").ifBlank { "Carpeta" },
                appKeys = readStringList(obj.optJSONArray("appKeys")),
                coverAppKey = obj.optString("coverAppKey", "").trim().ifEmpty { null }
            )
            else -> null
        }
    }

    private fun readStringList(arr: JSONArray?): List<String> = buildList {
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val value = arr.optString(i, "").trim()
                if (value.isNotEmpty()) add(value)
            }
        }
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(raw: String, fallback: T): T =
        runCatching { enumValueOf<T>(raw) }.getOrDefault(fallback)

    private fun migrateLegacyMinResolution(width: Int, height: Int): Int = when {
        width <= 0 || height <= 0 -> 0
        width == 1280 && height == 720 -> DEFAULT_MIN_WALLPAPER_DIMENSION
        else -> minOf(width, height)
    }
}
