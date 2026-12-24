/**
 * Qué hace: Define los modelos de búsqueda, filtros sin restricción de aspect ratio, caché y guardado de fondos de Wallhaven.
 * Cómo se usa: WallhavenApi y WallhavenBrowserSheet trabajan sobre WallhavenFilter, WallpaperItem y WallpaperConfig.
 */
package ar.carpincho.launcher.domain.model

import androidx.compose.runtime.Immutable
import java.io.File

const val DEFAULT_WALLHAVEN_SORTING = "toplist"
const val DEFAULT_AUTO_ROTATE_MINUTES = 0
const val DEFAULT_MIN_WALLPAPER_DIMENSION = 1080

val VALID_WALLHAVEN_SORTINGS: List<Pair<String, String>> = listOf(
    "toplist" to "Top List",
    "random" to "Aleatorio",
    "views" to "Más vistos",
    "favorites" to "Favoritos",
    "date_added" to "Recientes"
)

val VALID_ROTATE_INTERVALS: List<Pair<Int, String>> = listOf(
    0 to "Desactivada",
    5 to "5 min",
    15 to "15 min",
    30 to "30 min",
    60 to "1 hora",
    180 to "3 horas"
)

val MIN_RESOLUTION_PRESETS: List<Pair<String, Int>> = listOf(
    "Sin mínimo" to 0,
    "HD (≥720 px)" to 720,
    "Full HD (≥1080 px)" to 1080,
    "2K (≥1440 px)" to 1440,
    "4K (≥2160 px)" to 2160
)

enum class WallhavenCategory(val label: String) {
    GENERAL("General"),
    ANIME("Anime"),
    PEOPLE("Personas")
}

enum class WallpaperRotationSource(val label: String) {
    WALLHAVEN("Wallhaven"),
    SAVED("Guardados"),
    FAVORITES("Favoritos")
}

/**
 * Define el modo exclusivo de parallax cuando el efecto está activo: por deslizamiento entre pantallas o por sensor de inclinación.
 */
enum class WallpaperParallaxMode(val label: String) {
    SWIPE("Deslizamiento"),
    TILT("Sensor (inclinación)")
}

@Immutable
data class WallhavenFilter(
    val query: String = "",
    val categories: Set<WallhavenCategory> = setOf(WallhavenCategory.GENERAL, WallhavenCategory.ANIME),
    val sorting: String = DEFAULT_WALLHAVEN_SORTING,
    val minDimension: Int = DEFAULT_MIN_WALLPAPER_DIMENSION,
    val apiKey: String = "",
    val page: Int = 1,
    val seed: String = ""
) {
    fun normalized(): WallhavenFilter {
        val cleanSorting = normalizeWallhavenSorting(sorting)
        return copy(
            query = query.trim(),
            categories = categories.ifEmpty { setOf(WallhavenCategory.GENERAL) },
            sorting = cleanSorting,
            minDimension = minDimension.coerceIn(0, 16384),
            apiKey = apiKey.trim(),
            page = page.coerceAtLeast(1),
            seed = if (cleanSorting == "random") seed.trim() else ""
        )
    }

    fun categoriesBitmask(): String {
        val active = categories.ifEmpty { setOf(WallhavenCategory.GENERAL) }
        val g = if (WallhavenCategory.GENERAL in active) '1' else '0'
        val a = if (WallhavenCategory.ANIME in active) '1' else '0'
        val p = if (WallhavenCategory.PEOPLE in active) '1' else '0'
        return "$g$a$p"
    }

    fun minResolutionParam(): String? =
        if (minDimension > 0) "${minDimension}x${minDimension}" else null

    /**
     * Genera un resumen legible de todos los filtros efectivos aplicados en Wallhaven.
     */
    fun describeSummary(): String {
        val f = normalized()
        val parts = buildList {
            if (f.query.isNotEmpty()) add("Búsqueda: \"${f.query}\"")
            val cats = f.categories.sortedBy { it.ordinal }.joinToString(", ") { it.label }
            add("Categorías: $cats")
            val sortLabel = VALID_WALLHAVEN_SORTINGS.firstOrNull { it.first == f.sorting }?.second ?: f.sorting
            add("Orden: $sortLabel")
            val resLabel = if (f.minDimension > 0) "≥${f.minDimension}×${f.minDimension}" else "Sin mínimo"
            add("Resolución: $resLabel")
            add("Pureza: SFW")
            if (f.apiKey.isNotEmpty()) add("API Key activa")
        }
        return parts.joinToString(" • ")
    }

    override fun toString(): String {
        val maskedKey = if (apiKey.isBlank()) "" else "<redacted>"
        return "WallhavenFilter(query='$query', categories=$categories, sorting='$sorting', " +
            "minDimension=$minDimension, apiKey='$maskedKey', page=$page, seed='$seed')"
    }
}

@Immutable
data class SavedWallpaperItem(
    val file: File,
    val uriString: String,
    val width: Int,
    val height: Int,
    val fileSizeBytes: Long,
    val lastModifiedMs: Long
) {
    val resolutionLabel: String
        get() = if (width > 0 && height > 0) "${width}×${height}" else "Imagen local"
}

@Immutable
data class WallhavenPageMeta(
    val currentPage: Int = 1,
    val lastPage: Int = 1,
    val total: Int = 0,
    val fromCache: Boolean = false,
    val seed: String = ""
)

@Immutable
data class WallpaperItem(
    val id: String,
    val url: String,
    val thumbUrl: String,
    val width: Int,
    val height: Int,
    val ratio: Float,
    val category: String,
    val fileSizeBytes: Long
) {
    val resolutionLabel: String
        get() = if (width > 0 && height > 0) "${width}×${height}" else "Resolución desconocida"
}

@Immutable
data class WallhavenPageResult(
    val items: List<WallpaperItem>,
    val currentPage: Int,
    val lastPage: Int,
    val total: Int,
    val seed: String = ""
)

sealed interface WallhavenResult {
    data class Success(val page: WallhavenPageResult) : WallhavenResult
    data object Empty : WallhavenResult
    data class Error(val message: String, val retryable: Boolean) : WallhavenResult
}

sealed interface WallpaperSaveResult {
    data class Success(val file: File, val alreadyExisted: Boolean = false) : WallpaperSaveResult
    data class Error(val message: String) : WallpaperSaveResult
}

@Immutable
data class WallpaperConfig(
    val filter: WallhavenFilter = WallhavenFilter(),
    val autoRotateMinutes: Int = DEFAULT_AUTO_ROTATE_MINUTES,
    val autoRotateUnmeteredOnly: Boolean = true,
    val rotationSource: WallpaperRotationSource = WallpaperRotationSource.WALLHAVEN,
    val defaultWallpaperUri: String = "",
    val currentWallpaperUrl: String = "",
    val sourceWallpaperUrl: String = "",
    val favoriteWallpaperUris: Set<String> = emptySet(),
    val enableParallax: Boolean = true,
    val enableSinglePageScrollParallax: Boolean = true,
    val enableTiltParallax: Boolean = false,
    val useSystemWallpaper: Boolean = false
) {
    val parallaxMode: WallpaperParallaxMode
        get() = if (enableTiltParallax) WallpaperParallaxMode.TILT else WallpaperParallaxMode.SWIPE

    fun withParallaxMode(mode: WallpaperParallaxMode): WallpaperConfig =
        copy(enableTiltParallax = mode == WallpaperParallaxMode.TILT)
}

fun normalizeWallhavenSorting(raw: String?): String {
    val clean = raw?.trim().orEmpty()
    return if (VALID_WALLHAVEN_SORTINGS.any { it.first == clean }) clean else DEFAULT_WALLHAVEN_SORTING
}

fun normalizeRotateMinutes(raw: Int): Int = when {
    raw < 0 -> DEFAULT_AUTO_ROTATE_MINUTES
    raw == 0 -> 0
    else -> raw.coerceIn(5, 1440)
}
