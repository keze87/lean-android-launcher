/**
 * Qué hace: Cliente HTTP y parser JSON para el servicio meteorológico wttr.in (?format=j1&lang=es).
 * Cómo se usa: Llamar a fetchWeatherRaw y parseWeatherJson desde LauncherViewModel; nunca desde el hilo principal.
 */
package ar.carpincho.launcher.data.weather

import ar.carpincho.launcher.data.network.BoundedStreamReader
import ar.carpincho.launcher.data.network.CarpinchoHttpClient
import ar.carpincho.launcher.domain.model.DayForecast
import ar.carpincho.launcher.domain.model.HourlyForecast
import ar.carpincho.launcher.domain.model.WeatherState
import ar.carpincho.launcher.domain.model.WeatherStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.io.InputStream
import java.net.SocketTimeoutException
import java.net.URLEncoder
import java.net.UnknownHostException

object WttrApi {

    private const val USER_AGENT = "ElLauncherDelCarpincho/2.0 (Android)"
    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 10_000

    internal fun readStreamBounded(
        input: InputStream,
        maxBytes: Int = BoundedStreamReader.DEFAULT_MAX_RESPONSE_BYTES,
        checkActive: () -> Unit = {}
    ): String = BoundedStreamReader.readUtf8(input, maxBytes, checkActive)

    sealed interface RawResult {
        data class Ok(val json: String) : RawResult
        data class Error(val message: String) : RawResult
    }

    data class WeatherErrorMessages(
        val http: (Int) -> String,
        val noInternet: String,
        val timeout: String,
        val network: String
    ) {
        companion object {
            val DEFAULT = WeatherErrorMessages(
                http = { code -> "Weather service unavailable (HTTP $code)" },
                noInternet = "No internet connection",
                timeout = "Request timed out",
                network = "Network connection error"
            )
        }
    }

    fun buildWeatherUrl(city: String): String {
        val cleanCity = city.trim()
        val encodedPath = if (cleanCity.isEmpty()) {
            ""
        } else {
            URLEncoder.encode(cleanCity, "UTF-8").replace("+", "%20")
        }
        return "https://wttr.in/$encodedPath?format=j1&lang=es"
    }

    private val PLACE_ACCENT_NORMALIZATIONS = mapOf(
        "metan" to "Metán",
        "san jose de metan" to "San José de Metán",
        "metan viejo" to "Metán Viejo",
        "cordoba" to "Córdoba",
        "tucuman" to "Tucumán",
        "san miguel de tucuman" to "San Miguel de Tucumán",
        "neuquen" to "Neuquén",
        "parana" to "Paraná",
        "rio gallegos" to "Río Gallegos",
        "rio cuarto" to "Río Cuarto",
        "bahia blanca" to "Bahía Blanca",
        "mar del plata" to "Mar del Plata"
    )

    internal fun normalizePlaceName(raw: String): String {
        val clean = raw.trim()
        if (clean.isEmpty()) return clean
        return PLACE_ACCENT_NORMALIZATIONS[clean.lowercase()] ?: clean
    }

    private fun translateMoonPhase(raw: String): String = when (raw) {
        "New Moon" -> "Luna nueva"
        "Waxing Crescent" -> "Luna creciente"
        "First Quarter" -> "Cuarto creciente"
        "Waxing Gibbous" -> "Gibosa creciente"
        "Full Moon" -> "Luna llena"
        "Waning Gibbous" -> "Gibosa menguante"
        "Last Quarter" -> "Cuarto menguante"
        "Waning Crescent" -> "Luna menguante"
        "" -> "--"
        else -> raw
    }

    fun parseWeatherJson(
        jsonText: String,
        requestedCity: String,
        useFahrenheit: Boolean,
        updatedAtMs: Long = System.currentTimeMillis()
    ): WeatherState {
        return try {
            val root = JSONObject(jsonText)
            val current = root.optJSONArray("current_condition")?.optJSONObject(0)
                ?: return errorState(requestedCity, "Datos climáticos incompletos")
            val area = root.optJSONArray("nearest_area")?.optJSONObject(0)

            val tempUnit = if (useFahrenheit) "°F" else "°C"
            val speedUnit = if (useFahrenheit) "mph" else "km/h"
            val distanceUnit = if (useFahrenheit) "mi" else "km"

            val rawTemp = if (useFahrenheit) current.optString("temp_F", "") else current.optString("temp_C", "")
            val rawFeels = if (useFahrenheit) current.optString("FeelsLikeF", "") else current.optString("FeelsLikeC", "")
            val rawHumidity = current.optString("humidity", "").trim()
            val rawWindSpeed = if (useFahrenheit) current.optString("windspeedMiles", "") else current.optString("windspeedKmph", "")
            val windDir = current.optString("winddir16Point", "").trim()
            val rawPressure = current.optString("pressure", "").trim()
            val rawVisibility = if (useFahrenheit) current.optString("visibilityMiles", "") else current.optString("visibility", "")
            val rawUv = current.optString("uvIndex", "").trim()
            val rawCloud = current.optString("cloudcover", "").trim()
            val rawPrecip = current.optString("precipMM", "").trim()

            val weatherCode = current.optString("weatherCode", "").trim().toIntOrNull() ?: 113

            val descEs = current.optJSONArray("lang_es")?.optJSONObject(0)?.optString("value", "")?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: current.optJSONArray("weatherDesc")?.optJSONObject(0)?.optString("value", "")?.trim()
                    ?.takeIf { it.isNotEmpty() }
                ?: "Sin descripción"

            val areaName = area?.optJSONArray("areaName")?.optJSONObject(0)?.optString("value", "")?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?.let(::normalizePlaceName)
            val regionName = area?.optJSONArray("region")?.optJSONObject(0)?.optString("value", "")?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?.let(::normalizePlaceName)
            val countryName = area?.optJSONArray("country")?.optJSONObject(0)?.optString("value", "")?.trim()
                ?.takeIf { it.isNotEmpty() }
            val resolvedCity = areaName ?: requestedCity.trim().takeIf { it.isNotEmpty() }?.let(::normalizePlaceName) ?: "Ubicación actual"
            val resolvedAreaLabel = buildAreaLabel(areaName, regionName, countryName, fallback = resolvedCity)

            val windFormatted = formatNumberMetric(rawWindSpeed, " $speedUnit").let { base ->
                if (base != "--" && windDir.isNotEmpty()) "$base $windDir" else base
            }

            val weatherArr = root.optJSONArray("weather")
            fun parseDay(idx: Int, label: String): DayForecast? {
                val dayObj = weatherArr?.optJSONObject(idx) ?: return null
                val astro = dayObj.optJSONArray("astronomy")?.optJSONObject(0)
                val hourlyArr = dayObj.optJSONArray("hourly")
                val hourlyList = buildList {
                    if (hourlyArr != null) {
                        for (h in 0 until hourlyArr.length()) {
                            val hObj = hourlyArr.optJSONObject(h) ?: continue
                            val rawTime = hObj.optString("time", "").trim()
                            val hourInt = rawTime.toIntOrNull() ?: continue
                            val hour24 = (hourInt / 100).coerceIn(0, 23)
                            val hourLabel = "%02dh".format(hour24)
                            val hRawTemp = (if (useFahrenheit) hObj.optString("tempF", "") else hObj.optString("tempC", "")).trim()
                            val hRawFeels = (if (useFahrenheit) hObj.optString("FeelsLikeF", "") else hObj.optString("FeelsLikeC", "")).trim()
                            val hRain = hObj.optString("chanceofrain", "").trim()
                            val hRawWind = (if (useFahrenheit) hObj.optString("windspeedMiles", "") else hObj.optString("windspeedKmph", "")).trim()
                            val hUv = hObj.optString("uvIndex", "").trim().toIntOrNull()
                            add(
                                HourlyForecast(
                                    hour = hourLabel,
                                    temp = formatNumberMetric(hRawTemp, tempUnit),
                                    chanceOfRain = formatNumberMetric(hRain, "%"),
                                    weatherCode = hObj.optString("weatherCode", "").trim().toIntOrNull() ?: 113,
                                    hour24 = hour24,
                                    tempValue = hRawTemp.toFloatOrNull(),
                                    feelsLike = formatNumberMetric(hRawFeels, tempUnit),
                                    chanceOfRainPercent = hRain.toIntOrNull()?.coerceIn(0, 100) ?: 0,
                                    windSpeed = formatNumberMetric(hRawWind, " $speedUnit"),
                                    windSpeedValue = hRawWind.toFloatOrNull(),
                                    uvIndex = hUv
                                )
                            )
                        }
                    }
                }
                val rawMax = if (useFahrenheit) dayObj.optString("maxtempF", "") else dayObj.optString("maxtempC", "")
                val rawMin = if (useFahrenheit) dayObj.optString("mintempF", "") else dayObj.optString("mintempC", "")
                return DayForecast(
                    label = label,
                    date = dayObj.optString("date", "").trim().ifEmpty { "--" },
                    maxTemp = formatNumberMetric(rawMax, tempUnit),
                    minTemp = formatNumberMetric(rawMin, tempUnit),
                    sunrise = astro?.optString("sunrise", "")?.trim()?.ifEmpty { "--" } ?: "--",
                    sunset = astro?.optString("sunset", "")?.trim()?.ifEmpty { "--" } ?: "--",
                    moonPhase = translateMoonPhase(astro?.optString("moon_phase", "")?.trim().orEmpty()),
                    hourly = hourlyList
                )
            }

            val dayCount = (weatherArr?.length() ?: 0).coerceAtMost(3)
            val parsedDays = (0 until dayCount).mapNotNull { idx ->
                val defaultLabel = when (idx) {
                    0 -> "Hoy"
                    1 -> "Mañana"
                    else -> "Día ${idx + 1}"
                }
                parseDay(idx, defaultLabel)
            }

            WeatherState(
                status = WeatherStatus.READY,
                temp = formatNumberMetric(rawTemp, tempUnit, fallback = "--°"),
                city = resolvedCity,
                areaLabel = resolvedAreaLabel,
                description = descEs,
                weatherCode = weatherCode,
                errorMessage = null,
                feelsLike = formatNumberMetric(rawFeels, tempUnit),
                humidity = formatNumberMetric(rawHumidity, "%"),
                wind = windFormatted,
                pressure = formatNumberMetric(rawPressure, " hPa"),
                visibility = formatNumberMetric(rawVisibility, " $distanceUnit"),
                uvIndex = rawUv.ifEmpty { "--" },
                cloudCover = formatNumberMetric(rawCloud, "%"),
                precipMm = formatNumberMetric(rawPrecip, " mm"),
                lastUpdatedMs = updatedAtMs,
                today = parsedDays.getOrNull(0),
                tomorrow = parsedDays.getOrNull(1),
                days = parsedDays
            )
        } catch (_: JSONException) {
            errorState(requestedCity, "No se pudo interpretar el pronóstico")
        }
    }

    suspend fun fetchRaw(
        city: String,
        errorMessages: WeatherErrorMessages = WeatherErrorMessages.DEFAULT
    ): RawResult = withContext(Dispatchers.IO) {
        val endpoint = buildWeatherUrl(city)
        try {
            val res = CarpinchoHttpClient.getUtf8Bounded(
                url = endpoint,
                headers = mapOf(
                    "User-Agent" to USER_AGENT,
                    "Accept" to "application/json"
                ),
                connectTimeoutMs = CONNECT_TIMEOUT_MS.toLong(),
                readTimeoutMs = READ_TIMEOUT_MS.toLong()
            )
            if (res.code in 200..299 && res.body != null) {
                RawResult.Ok(res.body)
            } else {
                RawResult.Error(errorMessages.http(res.code))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: UnknownHostException) {
            RawResult.Error(errorMessages.noInternet)
        } catch (_: SocketTimeoutException) {
            RawResult.Error(errorMessages.timeout)
        } catch (_: IOException) {
            RawResult.Error(errorMessages.network)
        }
    }

    fun errorState(city: String, reason: String): WeatherState = WeatherState(
        status = WeatherStatus.ERROR,
        temp = "--°",
        city = city.trim().ifBlank { "Clima" },
        description = reason,
        errorMessage = reason
    )

    private fun buildAreaLabel(
        areaName: String?,
        regionName: String?,
        countryName: String?,
        fallback: String
    ): String {
        val parts = listOfNotNull(areaName, regionName, countryName)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
        return if (parts.isNotEmpty()) parts.joinToString(", ") else fallback
    }

    private fun formatNumberMetric(raw: String, suffix: String, fallback: String = "--"): String {
        val clean = raw.trim()
        return if (clean.isNotEmpty() && clean.toDoubleOrNull() != null) "$clean$suffix" else fallback
    }
}
