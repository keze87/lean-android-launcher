/**
 * Qué hace: Pruebas TDD de Fase 2 para contraste en clima/widgets, normalización de Metán y grillas/blur del buscador.
 * Cómo se usa: Ejecutar con ./gradlew testDebugUnitTest --tests "*UiPolishPhase2Test".
 */
package ar.carpincho.launcher

import androidx.compose.ui.graphics.Color
import ar.carpincho.launcher.data.weather.WttrApi
import ar.carpincho.launcher.ui.components.computeWcagContrastRatio
import ar.carpincho.launcher.ui.search.computeSearchOverlayScrimAlpha
import ar.carpincho.launcher.ui.search.resolveAppSearchGridColumns
import ar.carpincho.launcher.ui.search.resolveAppSearchTileIconSizeDp
import ar.carpincho.launcher.ui.weather.resolveWeatherPrecipLabelColor
import ar.carpincho.launcher.ui.weather.resolveWeatherUvLabelColor
import ar.carpincho.launcher.ui.widgets.WIDGET_PICKER_SEARCH_PLACEHOLDER
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UiPolishPhase2Test {

    @Test
    fun `widget picker usa placeholder corto de una linea`() {
        assertEquals("Filtrar widgets...", WIDGET_PICKER_SEARCH_PLACEHOLDER)
    }

    @Test
    fun `porcentaje de lluvia y UV tienen contraste WCAG AA sobre tarjeta clara`() {
        val lightPrecip = resolveWeatherPrecipLabelColor(isDarkSurface = false)
        val lightUv = resolveWeatherUvLabelColor(isDarkSurface = false)
        val darkPrecip = resolveWeatherPrecipLabelColor(isDarkSurface = true)

        val precipRatioOnWhite = computeWcagContrastRatio(lightPrecip, Color.White)
        val uvRatioOnWhite = computeWcagContrastRatio(lightUv, Color.White)
        val precipRatioOnDark = computeWcagContrastRatio(darkPrecip, Color(0xFF201915))

        assertTrue("Azul de lluvia en claro debe tener contraste >= 4.5 (actual=$precipRatioOnWhite)", precipRatioOnWhite >= 4.5f)
        assertTrue("Naranja UV en claro debe tener contraste >= 3.5 (actual=$uvRatioOnWhite)", uvRatioOnWhite >= 3.5f)
        assertTrue("Azul de lluvia en oscuro debe tener contraste >= 4.5 (actual=$precipRatioOnDark)", precipRatioOnDark >= 4.5f)
    }

    @Test
    fun `wttr normaliza Metan con tilde en ciudad y etiqueta de area`() {
        val json = """
            {
              "current_condition": [{"temp_C": "29", "weatherCode": "113"}],
              "nearest_area": [{
                "areaName": [{"value": "Metan"}],
                "region": [{"value": "Salta"}],
                "country": [{"value": "Argentina"}]
              }]
            }
        """.trimIndent()

        val parsed = WttrApi.parseWeatherJson(json, "Metan", useFahrenheit = false)
        assertEquals("Metán", parsed.city)
        assertEquals("Metán, Salta, Argentina", parsed.areaLabel)

        val fallback = WttrApi.parseWeatherJson("""{"current_condition": [{"temp_C": "25"}]}""", "Metan", useFahrenheit = false)
        assertEquals("Metán", fallback.city)
    }

    @Test
    fun `buscador de apps iguala las 4 columnas del home en telefono y refuerza scrim con blur`() {
        val phoneCols = resolveAppSearchGridColumns(
            availableWidthDp = 392f,
            preferredColumns = 4,
            minCellWidthDp = 96
        )
        assertEquals(4, phoneCols)

        val fiveCols = resolveAppSearchGridColumns(
            availableWidthDp = 392f,
            preferredColumns = 5,
            minCellWidthDp = 96
        )
        assertEquals(5, fiveCols)

        val fittedIcon = resolveAppSearchTileIconSizeDp(
            gridWidthDp = 352f,
            columns = 4,
            baseIconSizeDp = 62,
            spacingDp = 8f
        )
        assertTrue("Icono ajustado debe entrar cómodo en 4 columnas ($fittedIcon dp)", fittedIcon in 48..62)

        assertTrue(computeSearchOverlayScrimAlpha(isGlass = true, hasBackdropBlur = true) >= 0.82f)
        assertTrue(computeSearchOverlayScrimAlpha(isGlass = true, hasBackdropBlur = false) >= 0.92f)
        assertTrue(computeSearchOverlayScrimAlpha(isGlass = false, hasBackdropBlur = false) >= 0.94f)
    }
}
