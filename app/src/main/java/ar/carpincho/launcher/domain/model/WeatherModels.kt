/**
 * Qué hace: Modelos del estado meteorológico de wttr.in y configuración del widget reloj/fecha/clima sin acoplamiento a Compose UI.
 * Cómo se usa: WttrApi produce WeatherState; WeatherWidgetConfig controla formato de hora, fecha, unidad y ciudad.
 */
package ar.carpincho.launcher.domain.model

import androidx.compose.runtime.Immutable
import java.util.Calendar

@Immutable
data class HourlyForecast(
    val hour: String,
    val temp: String,
    val chanceOfRain: String,
    val weatherCode: Int,
    val hour24: Int = 0,
    val tempValue: Float? = null,
    val feelsLike: String = "--",
    val chanceOfRainPercent: Int = 0,
    val windSpeed: String = "--",
    val windSpeedValue: Float? = null,
    val uvIndex: Int? = null
)

@Immutable
data class DayForecast(
    val label: String,
    val date: String,
    val maxTemp: String,
    val minTemp: String,
    val sunrise: String,
    val sunset: String,
    val moonPhase: String,
    val hourly: List<HourlyForecast>
)

enum class WeatherStatus {
    LOADING,
    READY,
    ERROR
}

@Immutable
data class WeatherState(
    val status: WeatherStatus = WeatherStatus.LOADING,
    val temp: String = "--°",
    val city: String = "Cargando...",
    val areaLabel: String = "",
    val description: String = "Consultando clima...",
    val weatherCode: Int = 113,
    val errorMessage: String? = null,
    val feelsLike: String = "--",
    val humidity: String = "--",
    val wind: String = "--",
    val pressure: String = "--",
    val visibility: String = "--",
    val uvIndex: String = "--",
    val cloudCover: String = "--",
    val precipMm: String = "--",
    val lastUpdatedMs: Long = 0L,
    val today: DayForecast? = null,
    val tomorrow: DayForecast? = null,
    val days: List<DayForecast> = emptyList()
) {
    val isLoading: Boolean get() = status == WeatherStatus.LOADING
}

@Immutable
data class HourlyTimelineEntry(
    val slot: HourlyForecast,
    val dayIndex: Int,
    val isDayStart: Boolean,
    val isCurrentPeriod: Boolean = false
)

/**
 * Construye una línea temporal continua de todos los días futuros empezando desde la hora actual (sin mostrar pasado).
 * Si `includeActivePeriod` es true, conserva el período vigente de hoy (p. ej. 21:00 a las 22:03) marcado con `isCurrentPeriod`.
 */
fun buildUpcomingHourlyTimeline(
    days: List<DayForecast>,
    currentHour24: Int,
    includeActivePeriod: Boolean = false
): List<HourlyTimelineEntry> {
    if (days.isEmpty()) return emptyList()
    val safeHour = currentHour24.coerceIn(0, 23)
    return buildList {
        days.forEachIndexed { dayIndex, day ->
            val candidates = if (dayIndex == 0) {
                if (includeActivePeriod) {
                    val activeSlot = day.hourly.lastOrNull { it.hour24 <= safeHour }
                    val futureSlots = day.hourly.filter { it.hour24 > safeHour }
                    if (activeSlot != null) listOf(activeSlot) + futureSlots else day.hourly.filter { it.hour24 >= safeHour }
                } else {
                    day.hourly.filter { it.hour24 >= safeHour }
                }
            } else {
                day.hourly
            }
            candidates.forEachIndexed { idx, slot ->
                add(
                    HourlyTimelineEntry(
                        slot = slot,
                        dayIndex = dayIndex,
                        isDayStart = idx == 0,
                        isCurrentPeriod = includeActivePeriod && dayIndex == 0 && idx == 0
                    )
                )
            }
        }
    }
}

/**
 * Construye una tira continua de pronóstico por horas empezando desde la hora actual (sin mostrar pasado).
 */
fun buildUpcomingHourlyForecast(
    days: List<DayForecast>,
    currentHour24: Int,
    maxSlots: Int = 8
): List<HourlyForecast> {
    if (maxSlots <= 0) return emptyList()
    return buildUpcomingHourlyTimeline(days, currentHour24)
        .take(maxSlots)
        .map { it.slot }
}

@Immutable
data class WeatherWidgetConfig(
    val city: String = "",
    val useDeviceLocation: Boolean = false,
    val useFahrenheit: Boolean = false,
    val use24HourFormat: Boolean = true,
    val dateFormatPattern: String = "EEE d MMM",
    val showForecast: Boolean = true
)

private val SUN_TIME_REGEX = Regex("""(\d{1,2}):(\d{2})\s*(AM|PM)?""", RegexOption.IGNORE_CASE)

/**
 * Valida que el patrón de fecha no esté vacío, no use corchetes y tenga todas sus comillas simples o dobles cerradas.
 */
fun isSupportedDateFormatPattern(rawPattern: String): Boolean {
    val clean = rawPattern.trim()
    if (clean.isEmpty() || clean.contains('[') || clean.contains(']')) return false
    var i = 0
    while (i < clean.length) {
        when (val ch = clean[i]) {
            '\'' -> {
                i++
                var closed = false
                while (i < clean.length) {
                    if (clean[i] == '\'') {
                        if (i + 1 < clean.length && clean[i + 1] == '\'') {
                            i += 2
                        } else {
                            closed = true
                            i++
                            break
                        }
                    } else {
                        i++
                    }
                }
                if (!closed) return false
            }
            '"' -> {
                i++
                var closed = false
                while (i < clean.length) {
                    if (clean[i] == '"') {
                        closed = true
                        i++
                        break
                    }
                    i++
                }
                if (!closed) return false
            }
            else -> i++
        }
    }
    return true
}

/**
 * Convierte literales entre comillas dobles (`"de"`) a comillas simples (`'de'`) para SimpleDateFormat,
 * preservando las comillas simples existentes sin adivinar tokens ni substrings sin comillas.
 */
fun normalizeDateFormatPattern(rawPattern: String): String {
    val clean = rawPattern.trim()
    if (clean.isEmpty()) return clean
    val out = StringBuilder(clean.length + 4)
    var i = 0
    while (i < clean.length) {
        val ch = clean[i]
        when (ch) {
            '\'' -> {
                out.append(ch)
                i++
                while (i < clean.length) {
                    val inner = clean[i]
                    out.append(inner)
                    i++
                    if (inner == '\'') {
                        if (i < clean.length && clean[i] == '\'') {
                            out.append('\'')
                            i++
                        } else {
                            break
                        }
                    }
                }
            }
            '"' -> {
                out.append('\'')
                i++
                while (i < clean.length) {
                    val inner = clean[i]
                    i++
                    if (inner == '"') break
                    if (inner == '\'') {
                        out.append("''")
                    } else {
                        out.append(inner)
                    }
                }
                out.append('\'')
            }
            else -> {
                out.append(ch)
                i++
            }
        }
    }
    return out.toString()
}

internal fun parseSunTimeMinutes(raw: String): Int? {
    val m = SUN_TIME_REGEX.find(raw.trim()) ?: return null
    var h = m.groupValues[1].toIntOrNull() ?: return null
    val min = m.groupValues[2].toIntOrNull() ?: return null
    val amPm = m.groupValues[3].uppercase()
    if (amPm == "PM" && h < 12) h += 12
    if (amPm == "AM" && h == 12) h = 0
    return h * 60 + min
}

fun isNightNow(
    sunrise: String,
    sunset: String,
    nowMs: Long = System.currentTimeMillis()
): Boolean {
    val sr = parseSunTimeMinutes(sunrise) ?: return false
    val ss = parseSunTimeMinutes(sunset) ?: return false
    val cal = Calendar.getInstance().apply { timeInMillis = nowMs }
    val nowMin = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
    return nowMin < sr || nowMin >= ss
}

/**
 * Determina si una franja horaria corresponde a la noche usando amanecer/atardecer o un rango nocturno por defecto.
 */
fun isNightForHour(
    hour24: Int,
    sunrise: String,
    sunset: String
): Boolean {
    val safeHour = hour24.coerceIn(0, 23)
    val sr = parseSunTimeMinutes(sunrise)
    val ss = parseSunTimeMinutes(sunset)
    if (sr == null || ss == null) {
        return safeHour < 6 || safeHour >= 20
    }
    val slotMin = safeHour * 60
    return slotMin < sr || slotMin >= ss
}
