/**
 * Qué hace: Define el estado persistible completo del launcher con versionado de esquema para migraciones.
 * Cómo se usa: LauncherStateStore y LauncherStateSerializer leen/escriben LauncherPersistedState.
 */
package ar.carpincho.launcher.domain.model

import androidx.compose.runtime.Immutable

const val CURRENT_SCHEMA_VERSION = 3
const val MAX_HIDDEN_PACKAGES = 512
const val MAX_RECENT_APPS = 24
const val MAX_LAUNCH_COUNT_ENTRIES = 500

@Immutable
enum class AppSortMode(val label: String) {
    MANUAL("Manual"),
    ALPHABETICAL_ASC("A-Z"),
    ALPHABETICAL_DESC("Z-A"),
    MOST_USED("Más usadas")
}

@Immutable
enum class HomeGestureAction(val label: String) {
    NONE("Desactivado"),
    NOTIFICATIONS("Panel de notificaciones"),
    SEARCH("Buscar apps"),
    ROTATE_WALLPAPER("Rotar fondo"),
    OPEN_SETTINGS("Abrir Ajustes"),
    OPEN_WALLPAPERS("Abrir Fondos"),
    QUICK_SETTINGS("Ajustes rápidos"),
    TOGGLE_DOCK("Mostrar/ocultar dock")
}

@Immutable
data class GesturesConfig(
    val swipeDown: HomeGestureAction = HomeGestureAction.NOTIFICATIONS,
    val swipeUp: HomeGestureAction = HomeGestureAction.SEARCH,
    val doubleTap: HomeGestureAction = HomeGestureAction.NONE
)

@Immutable
data class LauncherPersistedState(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val pages: List<HomePageModel> = listOf(HomePageModel(id = "page-1")),
    val expandedPages: List<HomePageModel>? = null,
    val dockItems: List<DockItem> = emptyList(),
    val dockConfigsByProfile: Map<LayoutProfile, DockConfig> = DockConfig.defaultMap(),
    val gridConfigsByProfile: Map<LayoutProfile, GridConfig> = GridConfig.defaultMap(),
    val hiddenPackages: Set<String> = emptySet(),
    val recentAppKeys: List<String> = emptyList(),
    val appearance: AppearanceConfig = AppearanceConfig(),
    val gestures: GesturesConfig = GesturesConfig(),
    val trackAppUsageStats: Boolean = true,
    val cyclicPages: Boolean = false,
    val sortMode: AppSortMode = AppSortMode.ALPHABETICAL_ASC,
    val appLaunchCounts: Map<String, Int> = emptyMap(),
    val weatherConfig: WeatherWidgetConfig = WeatherWidgetConfig(),
    val wallpaperConfig: WallpaperConfig = WallpaperConfig()
) {
    val dockConfig: DockConfig
        get() = dockConfigFor(LayoutProfile.COMPACT_PORTRAIT)

    fun pagesFor(profile: LayoutProfile): List<HomePageModel> =
        if (profile.isExpandedLayout) expandedPages ?: pages else pages

    fun withPagesFor(profile: LayoutProfile, nextPages: List<HomePageModel>): LauncherPersistedState =
        if (profile.isExpandedLayout) copy(expandedPages = nextPages) else copy(pages = nextPages)

    fun dockConfigFor(profile: LayoutProfile): DockConfig =
        (dockConfigsByProfile[profile] ?: DockConfig.defaultFor(profile)).normalized()

    fun withDockConfig(profile: LayoutProfile, config: DockConfig): LauncherPersistedState =
        copy(dockConfigsByProfile = dockConfigsByProfile + (profile to config.normalized()))

    fun gridConfigFor(profile: LayoutProfile): GridConfig =
        (gridConfigsByProfile[profile] ?: GridConfig.defaultFor(profile)).normalized()
}

fun normalizeHiddenPackages(raw: Set<String>?): Set<String> =
    raw.orEmpty()
        .asSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .take(MAX_HIDDEN_PACKAGES)
        .toSet()
