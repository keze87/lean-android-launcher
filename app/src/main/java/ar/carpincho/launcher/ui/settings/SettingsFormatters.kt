/**
 * Qué hace: Helpers puros de formateo y vista previa para campos de Ajustes (patrón de fecha y respuesta de wttr.in).
 * Cómo se usa: Invocado desde SettingsSections y tests unitarios de UI.
 */
package ar.carpincho.launcher.ui.settings

import ar.carpincho.launcher.domain.model.WeatherState
import ar.carpincho.launcher.domain.model.WeatherStatus
import ar.carpincho.launcher.domain.model.isSupportedDateFormatPattern
import ar.carpincho.launcher.domain.model.normalizeDateFormatPattern
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Formatea una vista previa de ejemplo para el patrón SimpleDateFormat o null si es inválido.
 */
fun formatDatePatternPreview(
    pattern: String,
    nowMs: Long = System.currentTimeMillis()
): String? {
    if (!isSupportedDateFormatPattern(pattern)) return null
    val normalized = normalizeDateFormatPattern(pattern)
    if (normalized.isEmpty()) return null
    return runCatching {
        SimpleDateFormat(normalized, Locale.forLanguageTag("es-AR")).format(Date(nowMs))
    }.getOrNull()
}

/**
 * Resume el área resuelta por wttr.in o el estado de consulta para mostrarlo en vivo en Ajustes.
 */
fun formatWttrAreaFeedback(weather: WeatherState): String = when (weather.status) {
    WeatherStatus.LOADING -> "Consultando ubicación en wttr.in..."
    WeatherStatus.ERROR -> weather.errorMessage?.takeIf { it.isNotBlank() }
        ?: "No se pudo consultar wttr.in"
    WeatherStatus.READY -> {
        val location = weather.areaLabel.ifBlank { weather.city }.trim().ifBlank { "Ubicación actual" }
        val summary = listOfNotNull(
            weather.temp.takeIf { it.isNotBlank() && it != "--°" },
            weather.description.takeIf { it.isNotBlank() }
        ).joinToString(", ")
        if (summary.isNotEmpty()) "$location · $summary" else location
    }
}
