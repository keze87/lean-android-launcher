/**
 * Qué hace: Pruebas TDD para WttrApi (parseo de wttr.in en °C/°F, pronóstico, campos faltantes e íconos).
 * Cómo se usa: Ejecutar con ./gradlew testDebugUnitTest.
 */
package ar.carpincho.launcher

import ar.carpincho.launcher.ui.components.Icons
import ar.carpincho.launcher.data.weather.WttrApi
import ar.carpincho.launcher.domain.model.DayForecast
import ar.carpincho.launcher.domain.model.HourlyForecast
import ar.carpincho.launcher.domain.model.WeatherState
import ar.carpincho.launcher.domain.model.WeatherStatus
import ar.carpincho.launcher.domain.model.buildUpcomingHourlyForecast
import ar.carpincho.launcher.domain.model.buildUpcomingHourlyTimeline
import ar.carpincho.launcher.ui.weather.weatherIconForCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.IOException

class WttrApiTest {

    @Test
    fun `wttr json parsea metrico e imperial y pronostico horario`() {
        val json = """
            {
              "current_condition": [{
                "temp_C": "22", "temp_F": "72",
                "FeelsLikeC": "21", "FeelsLikeF": "70",
                "humidity": "60",
                "weatherCode": "113",
                "windspeedKmph": "15", "windspeedMiles": "9", "winddir16Point": "SE",
                "pressure": "1015",
                "visibility": "10", "visibilityMiles": "6",
                "uvIndex": "5", "cloudcover": "10", "precipMM": "0.0",
                "lang_es": [{"value": "Despejado"}]
              }],
              "nearest_area": [{"areaName": [{"value": "Metán"}]}],
              "weather": [{
                "date": "2026-11-29",
                "maxtempC": "28", "mintempC": "14",
                "maxtempF": "82", "mintempF": "57",
                "astronomy": [{"sunrise": "06:20 AM", "sunset": "07:55 PM", "moon_phase": "Full Moon"}],
                "hourly": [{"time": "600", "tempC": "16", "tempF": "61", "chanceofrain": "5", "weatherCode": "116"}]
              }]
            }
        """.trimIndent()

        val metric = WttrApi.parseWeatherJson(json, "", useFahrenheit = false)
        assertEquals("22°C", metric.temp)
        assertEquals("Metán", metric.city)
        assertEquals("Despejado", metric.description)
        assertEquals("60%", metric.humidity)
        assertEquals("15 km/h SE", metric.wind)
        assertEquals("Luna llena", metric.today?.moonPhase)
        assertEquals("06h", metric.today?.hourly?.firstOrNull()?.hour)
        assertEquals(WeatherStatus.READY, metric.status)
        assertNull(metric.errorMessage)

        val imperial = WttrApi.parseWeatherJson(json, "-25.49,-64.97", useFahrenheit = true)
        assertEquals("72°F", imperial.temp)
        assertEquals("Metán", imperial.city)
        assertEquals("9 mph SE", imperial.wind)
    }

    @Test
    fun `prioriza nearest_area sobre la ciudad o coordenadas guardadas y usa fallback si falta`() {
        val withArea = """
            {
              "current_condition": [{"temp_C": "20"}],
              "nearest_area": [{
                "areaName": [{"value": "San Justo"}],
                "region": [{"value": "Buenos Aires"}],
                "country": [{"value": "Argentina"}]
              }]
            }
        """.trimIndent()
        val parsedWithArea = WttrApi.parseWeatherJson(withArea, "Buenos Aires", useFahrenheit = false)
        assertEquals("San Justo", parsedWithArea.city)
        assertEquals("San Justo, Buenos Aires, Argentina", parsedWithArea.areaLabel)

        val duplicatedArea = """
            {
              "current_condition": [{"temp_C": "20"}],
              "nearest_area": [{
                "areaName": [{"value": "Buenos Aires"}],
                "region": [{"value": "buenos aires"}],
                "country": [{"value": "Argentina"}]
              }]
            }
        """.trimIndent()
        assertEquals(
            "Buenos Aires, Argentina",
            WttrApi.parseWeatherJson(duplicatedArea, "", useFahrenheit = false).areaLabel
        )

        val withoutArea = """{"current_condition": [{"temp_C": "20"}]}"""
        val parsedFallback = WttrApi.parseWeatherJson(withoutArea, "Salta", useFahrenheit = false)
        assertEquals("Salta", parsedFallback.city)
        assertEquals("Salta", parsedFallback.areaLabel)
    }

    @Test
    fun `weatherState expone status explicito LOADING READY y ERROR`() {
        assertEquals(WeatherStatus.LOADING, WeatherState().status)
        val broken = WttrApi.parseWeatherJson("{broken", "Salta", useFahrenheit = false)
        assertEquals(WeatherStatus.ERROR, broken.status)
        assertNotNull(broken.errorMessage)
    }

    @Test
    fun `campos faltantes en wttr no inventan datos ni rompen unidades`() {
        val json = """{"current_condition": [{"weatherCode": "invalid"}]}"""
        val state = WttrApi.parseWeatherJson(json, "", useFahrenheit = false)
        assertEquals("--°", state.temp)
        assertEquals("--", state.feelsLike)
        assertEquals("--", state.wind)
        assertNull(state.today)
    }

    @Test
    fun `iconos climaticos y url de wttr funcionan`() {
        assertEquals(Icons.Rounded.WbSunny, weatherIconForCode(113))
        assertEquals(Icons.Rounded.Cloud, weatherIconForCode(119))
        assertEquals(Icons.Rounded.Thunderstorm, weatherIconForCode(386))
        assertEquals(Icons.Rounded.WaterDrop, weatherIconForCode(296))
        assertNotNull(WttrApi.buildWeatherUrl("Buenos Aires"))
    }

    @Test
    fun `readStreamBounded limita respuestas de wttr a 2MB`() {
        val overLimit = ByteArray(2 * 1024 * 1024 + 1) { 'b'.code.toByte() }
        var threw = false
        try {
            WttrApi.readStreamBounded(ByteArrayInputStream(overLimit))
        } catch (_: IOException) {
            threw = true
        }
        org.junit.Assert.assertTrue("Debe rechazar respuestas de clima mayores a 2 MB", threw)
    }

    @Test
    fun `parsea feelsLike actual, campos numericos horarios y hasta 3 dias en WeatherState days`() {
        val json = """
            {
              "current_condition": [{
                "temp_C": "22", "temp_F": "72",
                "FeelsLikeC": "21", "FeelsLikeF": "70",
                "humidity": "60",
                "weatherCode": "113",
                "windspeedKmph": "15", "windspeedMiles": "9", "winddir16Point": "SE",
                "lang_es": [{"value": "Despejado"}]
              }],
              "nearest_area": [{"areaName": [{"value": "Metán"}]}],
              "weather": [
                {
                  "date": "2026-12-15",
                  "maxtempC": "24", "mintempC": "17",
                  "maxtempF": "75", "mintempF": "63",
                  "astronomy": [{"sunrise": "06:20 AM", "sunset": "07:55 PM", "moon_phase": "Full Moon"}],
                  "hourly": [{
                    "time": "900",
                    "tempC": "18", "tempF": "64",
                    "FeelsLikeC": "17", "FeelsLikeF": "63",
                    "chanceofrain": "35",
                    "windspeedKmph": "12", "windspeedMiles": "7",
                    "uvIndex": "6",
                    "weatherCode": "116"
                  }]
                },
                { "date": "2026-12-16", "maxtempC": "29", "mintempC": "15", "hourly": [] },
                { "date": "2026-12-17", "maxtempC": "32", "mintempC": "17", "hourly": [] }
              ]
            }
        """.trimIndent()

        val metric = WttrApi.parseWeatherJson(json, "", useFahrenheit = false)
        assertEquals("21°C", metric.feelsLike)
        assertEquals(3, metric.days.size)
        val slot = metric.days.first().hourly.first()
        assertEquals(9, slot.hour24)
        assertEquals(18f, slot.tempValue)
        assertEquals("17°C", slot.feelsLike)
        assertEquals(35, slot.chanceOfRainPercent)
        assertEquals("12 km/h", slot.windSpeed)
        assertEquals(12f, slot.windSpeedValue)
        assertEquals(6, slot.uvIndex)

        val imperial = WttrApi.parseWeatherJson(json, "", useFahrenheit = true)
        assertEquals("70°F", imperial.feelsLike)
        assertEquals("63°F", imperial.days.first().hourly.first().feelsLike)
    }

    @Test
    fun `buildUpcomingHourlyForecast empieza en la hora actual sin pasado y completa con manana`() {
        fun slotsFor(prefix: String) = listOf(0, 3, 6, 9, 12, 15, 18, 21).map { h ->
            HourlyForecast(
                hour = "%02dh".format(h),
                temp = "${prefix}$h°C",
                chanceOfRain = "10%",
                weatherCode = 113,
                hour24 = h,
                tempValue = h.toFloat(),
                chanceOfRainPercent = 10
            )
        }
        val days = listOf(
            DayForecast("Hoy", "2026-12-15", "28°C", "16°C", "06:00 AM", "08:00 PM", "--", slotsFor("d0-")),
            DayForecast("Mañana", "2026-12-16", "30°C", "18°C", "06:00 AM", "08:00 PM", "--", slotsFor("d1-"))
        )

        val fromTen = buildUpcomingHourlyForecast(days, currentHour24 = 10, maxSlots = 8)
        assertEquals(8, fromTen.size)
        assertEquals(
            listOf("d0-12°C", "d0-15°C", "d0-18°C", "d0-21°C", "d1-0°C", "d1-3°C", "d1-6°C", "d1-9°C"),
            fromTen.map { it.temp }
        )

        val fromLateNight = buildUpcomingHourlyForecast(days, currentHour24 = 22, maxSlots = 4)
        assertEquals(listOf("d1-0°C", "d1-3°C", "d1-6°C", "d1-9°C"), fromLateNight.map { it.temp })
    }

    @Test
    fun `buildUpcomingHourlyTimeline devuelve todos los dias futuros sin pasado e identifica inicio de cada dia`() {
        fun slotsFor(prefix: String) = listOf(0, 6, 12, 18).map { h ->
            HourlyForecast(
                hour = "%02dh".format(h),
                temp = "${prefix}$h°C",
                chanceOfRain = "10%",
                weatherCode = 113,
                hour24 = h,
                tempValue = h.toFloat(),
                chanceOfRainPercent = 10
            )
        }
        val days = listOf(
            DayForecast("Hoy", "2026-12-15", "28°C", "16°C", "06:00 AM", "08:00 PM", "--", slotsFor("d0-")),
            DayForecast("Mañana", "2026-12-16", "30°C", "18°C", "06:00 AM", "08:00 PM", "--", slotsFor("d1-")),
            DayForecast("Día 3", "2026-12-17", "32°C", "20°C", "06:00 AM", "08:00 PM", "--", slotsFor("d2-"))
        )

        val timeline = buildUpcomingHourlyTimeline(days, currentHour24 = 10)
        // Hoy desde 10h -> 12h, 18h (2 slots) + Mañana (4 slots) + Día 3 (4 slots) = 10 slots
        assertEquals(10, timeline.size)
        assertEquals("d0-12°C", timeline.first().slot.temp)
        assertEquals(0, timeline[0].dayIndex)
        assertEquals(1, timeline[2].dayIndex)
        assertEquals(true, timeline[2].isDayStart)
        assertEquals(2, timeline[6].dayIndex)
        assertEquals(true, timeline[6].isDayStart)
    }

    @Test
    fun `buildUpcomingHourlyTimeline con includeActivePeriod conserva el periodo actual de Hoy incluso de noche`() {
        fun slotsFor(prefix: String) = listOf(0, 3, 6, 9, 12, 15, 18, 21).map { h ->
            HourlyForecast(
                hour = "%02dh".format(h),
                temp = "${prefix}$h°C",
                chanceOfRain = "10%",
                weatherCode = 113,
                hour24 = h,
                tempValue = h.toFloat(),
                chanceOfRainPercent = 10
            )
        }
        val days = listOf(
            DayForecast("Hoy", "2026-12-24", "38°C", "23°C", "06:00 AM", "08:00 PM", "--", slotsFor("d0-")),
            DayForecast("Mañana", "2026-12-25", "35°C", "22°C", "06:00 AM", "08:00 PM", "--", slotsFor("d1-"))
        )

        val timeline = buildUpcomingHourlyTimeline(days, currentHour24 = 22, includeActivePeriod = true)
        assertEquals(9, timeline.size)
        assertEquals(0, timeline.first().dayIndex)
        assertEquals(21, timeline.first().slot.hour24)
        assertEquals(true, timeline.first().isCurrentPeriod)
        assertEquals(true, timeline.first().isDayStart)
        assertEquals(false, timeline[1].isCurrentPeriod)
        assertEquals(1, timeline[1].dayIndex)
        assertEquals(true, timeline[1].isDayStart)

        assertEquals(0, ar.carpincho.launcher.ui.weather.resolveTargetScrollSlotForDay(timeline, dayIndex = 0))
        assertEquals(1, ar.carpincho.launcher.ui.weather.resolveTargetScrollSlotForDay(timeline, dayIndex = 1))
    }

    @Test
    fun `isForecastHourNight usa amanecer y atardecer o fallback nocturno`() {
        assertEquals(true, ar.carpincho.launcher.ui.weather.isForecastHourNight(21, "06:00 AM", "08:00 PM"))
        assertEquals(false, ar.carpincho.launcher.ui.weather.isForecastHourNight(12, "06:00 AM", "08:00 PM"))
        assertEquals(true, ar.carpincho.launcher.ui.weather.isForecastHourNight(3, "", ""))
        assertEquals(false, ar.carpincho.launcher.ui.weather.isForecastHourNight(15, "", ""))
    }
}
