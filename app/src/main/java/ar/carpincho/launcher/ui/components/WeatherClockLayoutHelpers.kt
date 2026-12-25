/**
 * Qué hace: Helpers puros de cálculo de layout, densidad de franjas horarias y formato de fecha para el widget de clima/reloj.
 * Cómo se usa: Consumido por BuiltInWeatherClockWidget, WeatherClockParts y tests unitarios.
 */
package ar.carpincho.launcher.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import ar.carpincho.launcher.domain.model.SurfaceStyle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal enum class WeatherDisplayMode {
    INITIAL_LOADING,
    ERROR_NO_CACHE,
    CACHED_ERROR,
    NORMAL
}

internal data class ExpandedWeatherInsetStyle(
    val backgroundAlpha: Float,
    val borderAlpha: Float
)

/**
 * Adapta la transparencia y el borde del bloque interno del widget expandido según el estilo glass y tema claro/oscuro.
 */
internal fun computeExpandedWeatherInsetStyle(
    surfaceStyle: SurfaceStyle,
    isDark: Boolean
): ExpandedWeatherInsetStyle = when (surfaceStyle) {
    SurfaceStyle.STANDARD -> ExpandedWeatherInsetStyle(
        backgroundAlpha = 0.56f,
        borderAlpha = 0.25f
    )
    SurfaceStyle.FROSTED -> ExpandedWeatherInsetStyle(
        backgroundAlpha = if (isDark) 0.14f else 0.34f,
        borderAlpha = if (isDark) 0.24f else 0.44f
    )
    SurfaceStyle.LIQUID_CRYSTAL -> ExpandedWeatherInsetStyle(
        backgroundAlpha = if (isDark) 0.12f else 0.30f,
        borderAlpha = if (isDark) 0.34f else 0.54f
    )
}

internal fun shouldStackCompactWeather(maxHeightDp: Float, fontScale: Float): Boolean =
    maxHeightDp >= 96f && fontScale <= 1.15f

/**
 * Decide si el widget tiene altura suficiente para el diseño expandido en dos bandas sin recortar la temperatura.
 */
internal fun shouldUseExpandedWeatherLayout(
    maxWidthDp: Float,
    maxHeightDp: Float,
    fontScale: Float = 1f
): Boolean {
    val scale = fontScale.coerceAtLeast(1f)
    return if (maxWidthDp < 210f) maxHeightDp >= 156f * scale else maxHeightDp >= 172f * scale
}

/**
 * Decide si el widget tiene altura suficiente para sumar la tira horaria con temperatura y precipitaciones sin recortarse.
 */
internal fun shouldShowExpandedHourlyStrip(
    maxWidthDp: Float,
    maxHeightDp: Float,
    fontScale: Float = 1f
): Boolean {
    val scale = fontScale.coerceAtLeast(1f)
    val minHeight = if (maxWidthDp >= 420f) 172f else 235f
    return maxWidthDp >= 220f && maxHeightDp >= minHeight * scale
}

/**
 * Cantidad de franjas horarias de 3h en el widget expandido (8 franjas = 24 horas en tablets/widgets anchos).
 */
internal fun resolveExpandedHourlySlotCount(maxWidthDp: Float): Int = when {
    maxWidthDp >= 440f -> 8
    maxWidthDp >= 285f -> 5
    else -> 4
}

/**
 * Decide si el widget tiene altura para sumar también la fila de próximos días sin dejar espacio vacío.
 */
internal fun shouldShowExpandedDailySummary(
    maxWidthDp: Float,
    maxHeightDp: Float,
    fontScale: Float = 1f
): Boolean {
    val scale = fontScale.coerceAtLeast(1f)
    return maxWidthDp >= 220f && maxHeightDp >= 295f * scale
}

internal fun resolveHorizontalWeatherSecondaryLines(
    maxHeightDp: Float,
    fontScale: Float,
    hasForecast: Boolean,
    hasCity: Boolean
): Pair<Boolean, Boolean> {
    val largeFont = fontScale > 1.15f
    val showForecast = hasForecast && (!largeFont || maxHeightDp >= 116f)
    val showCity = hasCity && (
        (!largeFont && (maxHeightDp >= 76f || !showForecast)) ||
            (largeFont && maxHeightDp >= 86f && !showForecast)
        )
    return showForecast to showCity
}

internal fun formatTwelveHourClockPart(nowMs: Long, locale: Locale): String =
    SimpleDateFormat("h:mm", locale).format(Date(nowMs))

@OptIn(ExperimentalFoundationApi::class)
internal fun resolveWidgetDatePattern(
    basePattern: String,
    isLargeWidget: Boolean,
    locale: Locale = Locale.forLanguageTag("es-AR")
): String =
    if (isLargeWidget) {
        if (locale.language == "es") "EEEE d 'de' MMMM" else "EEEE, MMMM d"
    } else {
        basePattern.ifBlank { "EEE d MMM" }
    }

internal fun formatWeatherLastUpdatedLabel(lastUpdatedMs: Long, use24HourFormat: Boolean): String? {
    if (lastUpdatedMs <= 0L) return null
    val pattern = if (use24HourFormat) "HH:mm" else "h:mm a"
    val fmt = SimpleDateFormat(pattern, Locale.forLanguageTag("es-AR"))
    return "Actualizado ${fmt.format(Date(lastUpdatedMs))}"
}

internal fun buildClockTickIntentFilterActions(): List<String> = listOf(
    android.content.Intent.ACTION_TIME_TICK,
    android.content.Intent.ACTION_TIME_CHANGED,
    android.content.Intent.ACTION_TIMEZONE_CHANGED,
    android.content.Intent.ACTION_DATE_CHANGED,
    android.content.Intent.ACTION_SCREEN_ON
)

internal fun computeNextMinuteDelayMs(nowMs: Long): Long {
    val mod = ((nowMs % 60_000L) + 60_000L) % 60_000L
    val millisToNextMinute = 60_000L - mod
    return (millisToNextMinute + 50L).coerceAtLeast(250L)
}
