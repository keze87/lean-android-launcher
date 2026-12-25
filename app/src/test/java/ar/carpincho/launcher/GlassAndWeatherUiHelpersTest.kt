/**
 * Qué hace: Pruebas TDD para los cálculos ópticos de Cristal Líquido y los helpers de autoguardado/área del clima.
 * Cómo se usa: Ejecutar con ./gradlew testDebugUnitTest.
 */
package ar.carpincho.launcher

import ar.carpincho.launcher.ui.components.Icons
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import ar.carpincho.launcher.domain.model.AppSortMode
import ar.carpincho.launcher.domain.model.AppearanceConfig
import ar.carpincho.launcher.domain.model.HourlyForecast
import ar.carpincho.launcher.domain.model.HourlyTimelineEntry
import ar.carpincho.launcher.domain.model.InstalledApp
import ar.carpincho.launcher.domain.model.SurfaceStyle
import ar.carpincho.launcher.domain.model.WeatherState
import ar.carpincho.launcher.domain.model.WeatherStatus
import ar.carpincho.launcher.domain.model.isNightForHour
import ar.carpincho.launcher.domain.model.isNightNow
import ar.carpincho.launcher.ui.components.FolderAnchorBoundsPx
import ar.carpincho.launcher.ui.components.LIQUID_GLASS_REFRACT_BACKDROP_AGSL
import ar.carpincho.launcher.ui.components.LIQUID_GLASS_SURFACE_AGSL
import ar.carpincho.launcher.ui.components.computeExpandedWeatherInsetStyle
import ar.carpincho.launcher.ui.components.computeFolderOverlayPlacement
import ar.carpincho.launcher.ui.components.computeFolderScrimAlpha
import ar.carpincho.launcher.ui.components.computeFolderTileGlassSpec
import ar.carpincho.launcher.ui.components.computeGlassContrastTintAlpha
import ar.carpincho.launcher.ui.components.computeLiquidCrystalOpticsSpec
import ar.carpincho.launcher.ui.components.formatTwelveHourClockPart
import ar.carpincho.launcher.ui.components.resolveExpandedHourlySlotCount
import ar.carpincho.launcher.ui.components.resolveFolderDisplayKeys
import ar.carpincho.launcher.ui.components.resolveFolderPreviewKeys
import ar.carpincho.launcher.ui.components.resolveHorizontalWeatherSecondaryLines
import ar.carpincho.launcher.ui.components.shouldShowExpandedDailySummary
import ar.carpincho.launcher.ui.components.shouldShowExpandedHourlyStrip
import ar.carpincho.launcher.ui.components.shouldStackCompactWeather
import ar.carpincho.launcher.ui.components.shouldUseExpandedWeatherLayout
import ar.carpincho.launcher.ui.home.shouldRecordSceneBackdrop
import ar.carpincho.launcher.ui.search.computeSearchOverlayGlassOpacity
import ar.carpincho.launcher.ui.weather.weatherIconForCode
import ar.carpincho.launcher.ui.weather.formatHourlyBottomMetricLabel
import ar.carpincho.launcher.ui.weather.formatHourlyChartLabel
import ar.carpincho.launcher.ui.weather.formatShortDayLabel
import ar.carpincho.launcher.ui.weather.resolveActiveDayFromScroll
import ar.carpincho.launcher.ui.home.LauncherDimens
import ar.carpincho.launcher.ui.home.buildSystemWallpaperPalette
import ar.carpincho.launcher.ui.settings.formatDatePatternPreview
import ar.carpincho.launcher.ui.settings.formatWttrAreaFeedback
import ar.carpincho.launcher.ui.settings.resolveCommittedDatePattern
import ar.carpincho.launcher.ui.theme.WallpaperColorExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.Locale

class GlassAndWeatherUiHelpersTest {

    @Test
    fun `cristal liquido mantiene nucleo translucido con brillo especular superior e inferior`() {
        val lightSpec = computeLiquidCrystalOpticsSpec(opacityPercent = 92, isDarkSurface = false)
        val darkSpec = computeLiquidCrystalOpticsSpec(opacityPercent = 38, isDarkSurface = true)

        assertTrue(lightSpec.coreFillAlpha in 0.0f..0.40f)
        assertTrue(darkSpec.coreFillAlpha in 0.0f..0.32f)
        assertTrue(lightSpec.topSpecularAlpha > lightSpec.bottomBounceAlpha)
        assertTrue(lightSpec.rimCornerHighlightAlpha > darkSpec.coreFillAlpha)
        assertTrue(lightSpec.refractionBandFraction in 0.08f..0.32f)
        assertTrue(SurfaceStyle.LIQUID_CRYSTAL.label.contains("Cristal"))

        val transparentSpec = computeLiquidCrystalOpticsSpec(opacityPercent = 0, isDarkSurface = false)
        assertEquals(0f, transparentSpec.opacityFraction, 0.001f)
        assertEquals(0f, transparentSpec.coreFillAlpha, 0.001f)
        assertEquals(0f, transparentSpec.topSpecularAlpha, 0.001f)
        assertEquals(0f, transparentSpec.bottomBounceAlpha, 0.001f)
        assertEquals(0f, transparentSpec.rimCornerHighlightAlpha, 0.001f)
        assertEquals(0f, transparentSpec.rimMinAlpha, 0.001f)
        assertEquals(0f, transparentSpec.innerBevelShadowAlpha, 0.001f)
    }

    @Test
    fun `feedback de wttr muestra area resuelta estado de carga y error con claridad`() {
        val loadingMsg = formatWttrAreaFeedback(WeatherState(status = WeatherStatus.LOADING))
        assertTrue(loadingMsg.contains("wttr.in", ignoreCase = true))

        val readyMsg = formatWttrAreaFeedback(
            WeatherState(
                status = WeatherStatus.READY,
                city = "Metán",
                areaLabel = "Metán, Salta, Argentina",
                temp = "25°C",
                description = "Despejado"
            )
        )
        assertTrue(readyMsg.contains("Metán, Salta, Argentina"))
        assertTrue(readyMsg.contains("25°C"))

        val errorMsg = formatWttrAreaFeedback(
            WeatherState(
                status = WeatherStatus.ERROR,
                errorMessage = "Sin conexión a internet"
            )
        )
        assertTrue(errorMsg.contains("Sin conexión"))
    }

    @Test
    fun `autoguardado de fecha valida patrones y respeta default al quedar vacio`() {
        assertEquals("EEE d MMM", resolveCommittedDatePattern("   "))
        assertEquals("dd/MM/yyyy", resolveCommittedDatePattern("  dd/MM/yyyy "))
        assertTrue(!formatDatePatternPreview("EEE d MMM", 1_700_000_000_000L).isNullOrBlank())
        assertNull(formatDatePatternPreview("EEE [[[ invalido", 1_700_000_000_000L))
    }

    @Test
    fun `normalizeDateFormatPattern y vista previa soportan substrings literales solo con comillas simples o dobles`() {
        val sampleDate = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 22, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        assertEquals(
            "EEE, d 'DE' MMM",
            ar.carpincho.launcher.domain.model.normalizeDateFormatPattern("""EEE, d "DE" MMM""")
        )
        assertEquals(
            "dd 'de' MMM",
            ar.carpincho.launcher.domain.model.normalizeDateFormatPattern("""dd "de" MMM""")
        )
        assertEquals(
            "EEE, d 'DE' MMM",
            ar.carpincho.launcher.domain.model.normalizeDateFormatPattern("EEE, d 'DE' MMM")
        )
        assertEquals(
            "'Hoy': EEE d 'de' MMM",
            ar.carpincho.launcher.domain.model.normalizeDateFormatPattern(""""Hoy": EEE d 'de' MMM""")
        )
        assertEquals(
            "dd/MM/yyyy",
            ar.carpincho.launcher.domain.model.normalizeDateFormatPattern("dd/MM/yyyy")
        )
        // Sin comillas no se adivina: pasa directo a SimpleDateFormat
        assertEquals(
            "EEE, d de MMM",
            ar.carpincho.launcher.domain.model.normalizeDateFormatPattern("EEE, d de MMM")
        )
        assertNull(formatDatePatternPreview("EEE, d de MMM", sampleDate))

        val previewDouble = formatDatePatternPreview("""EEE, d "DE" MMM""", sampleDate)
        assertTrue("Esperado '22 DE' en '$previewDouble'", previewDouble?.contains("22 DE") == true)
        val previewSingle = formatDatePatternPreview("EEE, d 'DE' MMM", sampleDate)
        assertEquals(previewSingle, previewDouble)
    }

    @Test
    fun `isNightNow es puro con nowMs inyectado`() {
        val midday = Calendar.getInstance().apply {
            set(2026, Calendar.JUNE, 15, 13, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val lateNight = Calendar.getInstance().apply {
            set(2026, Calendar.JUNE, 15, 22, 15, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val earlyMorning = Calendar.getInstance().apply {
            set(2026, Calendar.JUNE, 15, 4, 45, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        assertFalse(isNightNow("07:30 AM", "06:15 PM", nowMs = midday))
        assertTrue(isNightNow("07:30 AM", "06:15 PM", nowMs = lateNight))
        assertTrue(isNightNow("07:30 AM", "06:15 PM", nowMs = earlyMorning))
    }

    @Test
    fun `reloj 12h usa h_mm sin cero inicial y bloquea apilamiento si fontScale supera 1_15`() {
        val threeOhFivePm = Calendar.getInstance().apply {
            set(2026, Calendar.JUNE, 15, 15, 5, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        assertEquals("3:05", formatTwelveHourClockPart(threeOhFivePm, Locale.forLanguageTag("es-AR")))

        assertTrue(shouldStackCompactWeather(maxHeightDp = 110f, fontScale = 1.0f))
        assertFalse(shouldStackCompactWeather(maxHeightDp = 110f, fontScale = 1.2f))

        val (showForecastNormal, showCityNormal) = resolveHorizontalWeatherSecondaryLines(
            maxHeightDp = 96f,
            fontScale = 1.0f,
            hasForecast = true,
            hasCity = true
        )
        assertTrue(showForecastNormal && showCityNormal)

        val (showForecastLargeFont, showCityLargeFont) = resolveHorizontalWeatherSecondaryLines(
            maxHeightDp = 96f,
            fontScale = 1.25f,
            hasForecast = true,
            hasCity = true
        )
        assertFalse("Con fontScale > 1.15 en 1 fila no debe apilar pronóstico extra", showForecastLargeFont)
        assertTrue(showCityLargeFont)
    }

    @Test
    fun `reloj del widget escucha ACTION_TIME_TICK y ACTION_SCREEN_ON y calcula el delay exacto al proximo minuto`() {
        val actions = ar.carpincho.launcher.ui.components.buildClockTickIntentFilterActions()
        assertTrue(actions.contains(android.content.Intent.ACTION_TIME_TICK))
        assertTrue(actions.contains(android.content.Intent.ACTION_SCREEN_ON))
        assertTrue(actions.contains(android.content.Intent.ACTION_TIME_CHANGED))
        assertTrue(actions.contains(android.content.Intent.ACTION_TIMEZONE_CHANGED))
        assertTrue(actions.contains(android.content.Intent.ACTION_DATE_CHANGED))

        assertEquals(60_050L, ar.carpincho.launcher.ui.components.computeNextMinuteDelayMs(120_000L))
        assertEquals(15_050L, ar.carpincho.launcher.ui.components.computeNextMinuteDelayMs(165_000L))
        assertEquals(250L, ar.carpincho.launcher.ui.components.computeNextMinuteDelayMs(179_990L))
    }

    @Test
    fun `shaders AGSL escalan con density y garantizan alpha premultiplicado`() {
        assertTrue(LIQUID_GLASS_REFRACT_BACKDROP_AGSL.contains("uniform float density;"))
        assertTrue(LIQUID_GLASS_SURFACE_AGSL.contains("uniform float density;"))
        assertTrue(
            "LIQUID_GLASS_SURFACE_AGSL debe clampear RGB a [0, alpha] para alpha premultiplicado",
            LIQUID_GLASS_SURFACE_AGSL.contains("clamp(finalRgb, float3(0.0), float3(alpha))")
        )
    }

    @Test
    fun `computeFolderTileGlassSpec adapta optica para Standard Frosted y Liquid Crystal`() {
        val standard = computeFolderTileGlassSpec(
            appearance = AppearanceConfig(surfaceStyle = SurfaceStyle.STANDARD, folderOpacityPercent = 80),
            isDark = true
        )
        assertFalse(standard.showGlassRim)

        val frosted = computeFolderTileGlassSpec(
            appearance = AppearanceConfig(surfaceStyle = SurfaceStyle.FROSTED, folderOpacityPercent = 80),
            isDark = true
        )
        assertTrue(frosted.showGlassRim)
        assertTrue(frosted.coreAlpha in 0.14f..0.60f)

        val liquid = computeFolderTileGlassSpec(
            appearance = AppearanceConfig(surfaceStyle = SurfaceStyle.LIQUID_CRYSTAL, folderOpacityPercent = 80),
            isDark = false
        )
        assertTrue(liquid.showGlassRim)
        assertTrue(liquid.showDiagonalSpecular)
        assertTrue(liquid.rimHighlightAlpha > frosted.rimHighlightAlpha)
    }

    @Test
    fun `LauncherDimens define WIDGET_CORNER_RADIUS_DP igual a 24`() {
        assertEquals(24, LauncherDimens.WIDGET_CORNER_RADIUS_DP)
    }

    @Test
    fun `resolveFolderDisplayKeys respeta orden manual y soporta modos de ordenamiento`() {
        val keys = listOf("pkg.z/.Main", "pkg.a/.Main", "pkg.m/.Main")
        val apps = mapOf(
            "pkg.z/.Main" to InstalledApp("pkg.z/.Main", "pkg.z", ".Main", "Zeta", "zeta"),
            "pkg.a/.Main" to InstalledApp("pkg.a/.Main", "pkg.a", ".Main", "Alfa", "alfa"),
            "pkg.m/.Main" to InstalledApp("pkg.m/.Main", "pkg.m", ".Main", "Medio", "medio")
        )
        assertEquals(
            keys,
            resolveFolderDisplayKeys(keys, apps, AppSortMode.MANUAL, emptyMap())
        )
        assertEquals(
            listOf("pkg.a/.Main", "pkg.m/.Main", "pkg.z/.Main"),
            resolveFolderDisplayKeys(keys, apps, AppSortMode.ALPHABETICAL_ASC, emptyMap())
        )
        assertEquals(
            listOf("pkg.z/.Main", "pkg.m/.Main", "pkg.a/.Main"),
            resolveFolderDisplayKeys(keys, apps, AppSortMode.ALPHABETICAL_DESC, emptyMap())
        )
        assertEquals(
            listOf("pkg.m/.Main", "pkg.a/.Main", "pkg.z/.Main"),
            resolveFolderDisplayKeys(
                keys,
                apps,
                AppSortMode.MOST_USED,
                mapOf("pkg.m/.Main" to 10, "pkg.a/.Main" to 4)
            )
        )
    }

    @Test
    fun `computeExpandedWeatherInsetStyle adapta tinte y borde en tema claro y oscuro`() {
        val darkFrosted = computeExpandedWeatherInsetStyle(SurfaceStyle.FROSTED, isDark = true)
        val lightFrosted = computeExpandedWeatherInsetStyle(SurfaceStyle.FROSTED, isDark = false)
        assertTrue(darkFrosted.backgroundAlpha < lightFrosted.backgroundAlpha)
        assertTrue(darkFrosted.borderAlpha < lightFrosted.borderAlpha)

        val darkLiquid = computeExpandedWeatherInsetStyle(SurfaceStyle.LIQUID_CRYSTAL, isDark = true)
        val lightLiquid = computeExpandedWeatherInsetStyle(SurfaceStyle.LIQUID_CRYSTAL, isDark = false)
        assertTrue(darkLiquid.backgroundAlpha < lightLiquid.backgroundAlpha)
        assertTrue(darkLiquid.borderAlpha < lightLiquid.borderAlpha)
    }

    @Test
    fun `resolveFolderPreviewKeys sincroniza la vista previa 3x3 con sortMode`() {
        val keys = (1..10).map { "pkg.$it/.Main" }
        val apps = keys.associateWith { key ->
            val num = key.removePrefix("pkg.").removeSuffix("/.Main").toInt()
            val label = "App %02d".format(11 - num)
            InstalledApp(key, "pkg.$num", ".Main", label, label.lowercase())
        }
        val manual = resolveFolderPreviewKeys(keys, apps, AppSortMode.MANUAL, emptyMap())
        assertEquals(9, manual.size)
        assertEquals("pkg.1/.Main", manual.first())

        val alphaAsc = resolveFolderPreviewKeys(keys, apps, AppSortMode.ALPHABETICAL_ASC, emptyMap())
        assertEquals(9, alphaAsc.size)
        assertEquals("pkg.10/.Main", alphaAsc.first())
    }

    @Test
    fun `shouldUseExpandedWeatherLayout evita aplastar el widget en 142dp de alto y respeta fontScale`() {
        assertFalse(shouldUseExpandedWeatherLayout(maxWidthDp = 360f, maxHeightDp = 142f, fontScale = 1f))
        assertTrue(shouldUseExpandedWeatherLayout(maxWidthDp = 360f, maxHeightDp = 185f, fontScale = 1f))
        assertFalse(shouldUseExpandedWeatherLayout(maxWidthDp = 360f, maxHeightDp = 185f, fontScale = 1.3f))
    }

    @Test
    fun `computeFolderOverlayPlacement ancla debajo del icono cuando entra y respeta bordes`() {
        // Icono arriba centrado en pantalla grande (1200x2000)
        val topCenter = computeFolderOverlayPlacement(
            anchorBounds = FolderAnchorBoundsPx(left = 500f, top = 200f, right = 680f, bottom = 380f),
            cardWidthPx = 800f,
            estimatedCardHeightPx = 500f,
            viewportWidthPx = 1200f,
            viewportHeightPx = 2000f,
            topInsetPx = 80f,
            bottomInsetPx = 80f,
            horizontalOuterPaddingPx = 48f,
            verticalOuterPaddingPx = 28f,
            anchorGapPx = 16f
        )
        assertTrue(topCenter.anchorBelowIcon)
        assertEquals(396, topCenter.offsetYPx)
        // centerX = 590, cardWidth/2 = 400 -> 190
        assertEquals(190, topCenter.offsetXPx)

        // Icono pegado al borde izquierdo -> clampea al margen izquierdo (48)
        val nearLeft = computeFolderOverlayPlacement(
            anchorBounds = FolderAnchorBoundsPx(left = 40f, top = 200f, right = 180f, bottom = 380f),
            cardWidthPx = 800f,
            estimatedCardHeightPx = 500f,
            viewportWidthPx = 1200f,
            viewportHeightPx = 2000f,
            topInsetPx = 80f,
            bottomInsetPx = 80f,
            horizontalOuterPaddingPx = 48f,
            verticalOuterPaddingPx = 28f,
            anchorGapPx = 16f
        )
        assertTrue(nearLeft.anchorBelowIcon)
        assertEquals(48, nearLeft.offsetXPx)

        // Icono pegado al borde derecho -> clampea al margen derecho (1200 - 48 - 800 = 352)
        val nearRight = computeFolderOverlayPlacement(
            anchorBounds = FolderAnchorBoundsPx(left = 1000f, top = 200f, right = 1140f, bottom = 380f),
            cardWidthPx = 800f,
            estimatedCardHeightPx = 500f,
            viewportWidthPx = 1200f,
            viewportHeightPx = 2000f,
            topInsetPx = 80f,
            bottomInsetPx = 80f,
            horizontalOuterPaddingPx = 48f,
            verticalOuterPaddingPx = 28f,
            anchorGapPx = 16f
        )
        assertTrue(nearRight.anchorBelowIcon)
        assertEquals(352, nearRight.offsetXPx)
    }

    @Test
    fun `computeFolderOverlayPlacement cae al fondo cuando no entra debajo o no hay ancla`() {
        // Carpeta en zona media con tarjeta alta (1200px) en 2000px: no entra ni abajo ni arriba -> cae al fondo
        val bottomFolder = computeFolderOverlayPlacement(
            anchorBounds = FolderAnchorBoundsPx(left = 400f, top = 900f, right = 560f, bottom = 1070f),
            cardWidthPx = 800f,
            estimatedCardHeightPx = 1200f,
            viewportWidthPx = 1200f,
            viewportHeightPx = 2000f,
            topInsetPx = 80f,
            bottomInsetPx = 80f,
            horizontalOuterPaddingPx = 48f,
            verticalOuterPaddingPx = 28f,
            anchorGapPx = 16f
        )
        assertFalse(bottomFolder.anchorBelowIcon)

        val noAnchor = computeFolderOverlayPlacement(
            anchorBounds = null,
            cardWidthPx = 800f,
            estimatedCardHeightPx = 500f,
            viewportWidthPx = 1200f,
            viewportHeightPx = 2000f,
            topInsetPx = 80f,
            bottomInsetPx = 80f,
            horizontalOuterPaddingPx = 48f,
            verticalOuterPaddingPx = 28f,
            anchorGapPx = 16f
        )
        assertFalse(noAnchor.anchorBelowIcon)
    }

    @Test
    fun `computeAnchoredPopoverOffset acota popover dentro del viewport en tablets`() {
        assertFalse(ar.carpincho.launcher.ui.components.shouldUseAnchoredContextMenu(400f))
        assertTrue(ar.carpincho.launcher.ui.components.shouldUseAnchoredContextMenu(600f))
        assertTrue(ar.carpincho.launcher.ui.components.shouldUseAnchoredContextMenu(1280f))

        // Ícono en esquina inferior derecha: el popover no debe salirse de la pantalla
        val offset = ar.carpincho.launcher.ui.components.computeAnchoredPopoverOffset(
            anchorBounds = FolderAnchorBoundsPx(
                left = 1150f,
                top = 720f,
                right = 1240f,
                bottom = 810f
            ),
            popoverWidthPx = 360f,
            popoverHeightPx = 300f,
            viewportWidthPx = 1280f,
            viewportHeightPx = 800f,
            marginPx = 16f
        )
        assertTrue("offsetX=${offset.x} debe quedar dentro del ancho", offset.x >= 16 && offset.x + 360 <= 1280 - 16)
        assertTrue("offsetY=${offset.y} debe quedar dentro del alto", offset.y >= 16 && offset.y + 300 <= 800 - 16)
    }

    @Test
    fun `shaders AGSL no tienen smoothstep con edge0 mayor o igual a edge1`() {
        val regex = Regex("""smoothstep\(\s*(-?\d+(?:\.\d+)?)\s*,\s*(-?\d+(?:\.\d+)?)\s*,""")
        listOf(
            "LIQUID_GLASS_SURFACE_AGSL" to LIQUID_GLASS_SURFACE_AGSL,
            "LIQUID_GLASS_REFRACT_BACKDROP_AGSL" to LIQUID_GLASS_REFRACT_BACKDROP_AGSL
        ).forEach { (name, shader) ->
            regex.findAll(shader).forEach { match ->
                val edge0 = match.groupValues[1].toFloat()
                val edge1 = match.groupValues[2].toFloat()
                assertTrue(
                    "$name contiene smoothstep invertido: ${match.value}",
                    edge0 < edge1
                )
            }
        }
    }

    @Test
    fun `computeGlassContrastTintAlpha refuerza contraste cuando tema y wallpaper chocan`() {
        val darkOnDark = computeGlassContrastTintAlpha(baseAlpha = 0.20f, isDarkSurface = true, isLightWallpaper = false)
        val darkOnLight = computeGlassContrastTintAlpha(baseAlpha = 0.20f, isDarkSurface = true, isLightWallpaper = true)
        assertTrue(darkOnLight > darkOnDark)

        val lightOnLight = computeGlassContrastTintAlpha(baseAlpha = 0.20f, isDarkSurface = false, isLightWallpaper = true)
        val lightOnDark = computeGlassContrastTintAlpha(baseAlpha = 0.20f, isDarkSurface = false, isLightWallpaper = false)
        assertTrue(lightOnDark > lightOnLight)
    }

    @Test
    fun `computeFolderScrimAlpha oscurece mas sobre fondos claros para mantener contraste`() {
        assertEquals(0.48f, computeFolderScrimAlpha(isLightWallpaper = true), 0.001f)
        assertEquals(0.36f, computeFolderScrimAlpha(isLightWallpaper = false), 0.001f)
    }

    @Test
    fun `computeFolderOverlayPlacement cae al fondo sobre el icono cuando no entra debajo`() {
        // Carpeta cerca de abajo (1550..1720 en 2000px alto): no entra abajo -> NO abre arriba, cae al fondo
        val dockOrBottomRow = computeFolderOverlayPlacement(
            anchorBounds = FolderAnchorBoundsPx(left = 400f, top = 1550f, right = 560f, bottom = 1720f),
            cardWidthPx = 800f,
            estimatedCardHeightPx = 500f,
            viewportWidthPx = 1200f,
            viewportHeightPx = 2000f,
            topInsetPx = 80f,
            bottomInsetPx = 80f,
            horizontalOuterPaddingPx = 48f,
            verticalOuterPaddingPx = 28f,
            anchorGapPx = 16f
        )
        assertFalse("No debe abrirse arriba del ícono cuando no entra debajo; debe caer al fondo sobre el ícono", dockOrBottomRow.anchorBelowIcon)
        assertEquals(0, dockOrBottomRow.offsetXPx)
        assertEquals(0, dockOrBottomRow.offsetYPx)

        // Tarjeta gigante (1800px) que no entra abajo -> fallback al fondo
        val hugeFolder = computeFolderOverlayPlacement(
            anchorBounds = FolderAnchorBoundsPx(left = 400f, top = 900f, right = 560f, bottom = 1060f),
            cardWidthPx = 800f,
            estimatedCardHeightPx = 1800f,
            viewportWidthPx = 1200f,
            viewportHeightPx = 2000f,
            topInsetPx = 80f,
            bottomInsetPx = 80f,
            horizontalOuterPaddingPx = 48f,
            verticalOuterPaddingPx = 28f,
            anchorGapPx = 16f
        )
        assertFalse(hugeFolder.anchorBelowIcon)
    }

    @Test
    fun `computeFolderOverlayPlacement mantiene anclaje vertical ajustado al abrir teclado sin saltar al fondo`() {
        val noIme = computeFolderOverlayPlacement(
            anchorBounds = FolderAnchorBoundsPx(left = 500f, top = 200f, right = 680f, bottom = 380f),
            cardWidthPx = 800f,
            estimatedCardHeightPx = 600f,
            viewportWidthPx = 1200f,
            viewportHeightPx = 1600f,
            topInsetPx = 80f,
            bottomInsetPx = 80f,
            horizontalOuterPaddingPx = 48f,
            verticalOuterPaddingPx = 28f,
            anchorGapPx = 16f,
            imeBottomInsetPx = 0f
        )
        assertTrue(noIme.anchorBelowIcon)
        assertEquals(396, noIme.offsetYPx)

        val withIme = computeFolderOverlayPlacement(
            anchorBounds = FolderAnchorBoundsPx(left = 500f, top = 200f, right = 680f, bottom = 380f),
            cardWidthPx = 800f,
            estimatedCardHeightPx = 600f,
            viewportWidthPx = 1200f,
            viewportHeightPx = 1600f,
            topInsetPx = 80f,
            bottomInsetPx = 80f,
            horizontalOuterPaddingPx = 48f,
            verticalOuterPaddingPx = 28f,
            anchorGapPx = 16f,
            imeBottomInsetPx = 700f
        )
        assertTrue(withIme.anchorBelowIcon)
        assertEquals(noIme.offsetXPx, withIme.offsetXPx)
        assertTrue("Con IME abierto debe subir el offsetYPx (${withIme.offsetYPx}) para no quedar tapado", withIme.offsetYPx < noIme.offsetYPx)
        assertTrue(withIme.offsetYPx + 600 <= 1600 - 700 - 28 + 1)
    }

    @Test
    fun `buildSystemWallpaperPalette propaga luminancia por zona acorde a isLightWallpaper`() {
        val light = buildSystemWallpaperPalette(accentArgb = 0xFFE6B66D.toInt(), isLightWallpaper = true)
        assertTrue(light.topLuminance >= 0.34f)
        assertTrue(light.centerLuminance >= 0.34f)
        assertTrue(light.bottomLuminance >= 0.34f)
        assertEquals(0.92f, WallpaperColorExtractor.adaptiveTextShadowAlpha(light.bottomLuminance), 0.001f)

        val dark = buildSystemWallpaperPalette(accentArgb = 0xFF30251F.toInt(), isLightWallpaper = false)
        assertTrue(dark.topLuminance < 0.10f)
        assertTrue(dark.centerLuminance < 0.10f)
        assertTrue(dark.bottomLuminance < 0.10f)
        assertEquals(0.58f, WallpaperColorExtractor.adaptiveTextShadowAlpha(dark.bottomLuminance), 0.001f)
    }

    @Test
    fun `shouldShowExpandedHourlyStrip habilita tira 24h en tablet 4x2 y widgets altos respetando fontScale`() {
        assertFalse(shouldShowExpandedHourlyStrip(maxWidthDp = 360f, maxHeightDp = 185f, fontScale = 1f))
        assertTrue(shouldShowExpandedHourlyStrip(maxWidthDp = 520f, maxHeightDp = 175f, fontScale = 1f))
        assertTrue(shouldShowExpandedHourlyStrip(maxWidthDp = 520f, maxHeightDp = 210f, fontScale = 1f))
        assertTrue(shouldShowExpandedHourlyStrip(maxWidthDp = 360f, maxHeightDp = 245f, fontScale = 1f))
        assertFalse(shouldShowExpandedHourlyStrip(maxWidthDp = 200f, maxHeightDp = 260f, fontScale = 1f))
        assertFalse(shouldShowExpandedHourlyStrip(maxWidthDp = 360f, maxHeightDp = 250f, fontScale = 1.3f))

        assertEquals(8, resolveExpandedHourlySlotCount(maxWidthDp = 520f))
        assertEquals(5, resolveExpandedHourlySlotCount(maxWidthDp = 320f))
        assertEquals(4, resolveExpandedHourlySlotCount(maxWidthDp = 240f))

        assertEquals("10%", formatHourlyBottomMetricLabel(isTempRain = true, chanceOfRainPercent = 10, uvIndex = 8))
        assertEquals("8", formatHourlyBottomMetricLabel(isTempRain = false, chanceOfRainPercent = 10, uvIndex = 8))
        assertEquals("--", formatHourlyBottomMetricLabel(isTempRain = false, chanceOfRainPercent = 10, uvIndex = null))

        assertFalse(shouldShowExpandedDailySummary(maxWidthDp = 360f, maxHeightDp = 250f, fontScale = 1f))
        assertTrue(shouldShowExpandedDailySummary(maxWidthDp = 360f, maxHeightDp = 310f, fontScale = 1f))
    }

    @Test
    fun `formatHourlyChartLabel formatea en 12h y 24h sin pasado y formatShortDayLabel abrevia fechas`() {
        assertEquals("14h", formatHourlyChartLabel(hour24 = 14, use24HourFormat = true))
        assertEquals("00h", formatHourlyChartLabel(hour24 = 0, use24HourFormat = true))
        assertEquals("2 p.m.", formatHourlyChartLabel(hour24 = 14, use24HourFormat = false))
        assertEquals("12 a.m.", formatHourlyChartLabel(hour24 = 0, use24HourFormat = false))
        assertEquals("12 p.m.", formatHourlyChartLabel(hour24 = 12, use24HourFormat = false))
        assertEquals("11 a.m.", formatHourlyChartLabel(hour24 = 11, use24HourFormat = false))

        assertEquals("Hoy", formatShortDayLabel("Hoy", "2026-12-15", isFirst = true))
        assertEquals("Mié", formatShortDayLabel("Mañana", "2026-12-16", isFirst = false))
    }

    @Test
    fun `resolveActiveDayFromScroll selecciona el ultimo dia cuando el scroll llega al tope derecho`() {
        val timeline = (0 until 20).map { idx ->
            val dayIdx = when {
                idx < 4 -> 0
                idx < 12 -> 1
                else -> 2
            }
            HourlyTimelineEntry(
                slot = HourlyForecast("12h", "25°C", "10%", 113, hour24 = 12),
                dayIndex = dayIdx,
                isDayStart = idx == 0 || idx == 4 || idx == 12
            )
        }
        // En tablet (640px ancho visible, 20*56 = 1120px total -> maxScroll = 480px),
        // el borde izquierdo en 480px cae en idx=8 (día 1 = mié), pero al llegar al tope debe seleccionar día 2 (jue).
        assertEquals(
            2,
            resolveActiveDayFromScroll(
                scrollValuePx = 480,
                maxScrollValuePx = 480,
                viewportWidthPx = 640f,
                slotWidthPx = 56f,
                timeline = timeline,
                fallbackDayIndex = 0
            )
        )
        assertEquals(
            0,
            resolveActiveDayFromScroll(
                scrollValuePx = 0,
                maxScrollValuePx = 480,
                viewportWidthPx = 640f,
                slotWidthPx = 56f,
                timeline = timeline,
                fallbackDayIndex = 2
            )
        )
    }

    @Test
    fun `isNightForHour usa luna en horas nocturnas y sol de dia`() {
        assertFalse(isNightForHour(hour24 = 12, sunrise = "06:30 AM", sunset = "08:00 PM"))
        assertFalse(isNightForHour(hour24 = 18, sunrise = "06:30 AM", sunset = "08:00 PM"))
        assertTrue(isNightForHour(hour24 = 21, sunrise = "06:30 AM", sunset = "08:00 PM"))
        assertTrue(isNightForHour(hour24 = 0, sunrise = "06:30 AM", sunset = "08:00 PM"))
        assertTrue(isNightForHour(hour24 = 3, sunrise = "06:30 AM", sunset = "08:00 PM"))

        // Sin sunrise/sunset cargados, usa franja nocturna razonable (20h..05h)
        assertTrue(isNightForHour(hour24 = 21, sunrise = "", sunset = ""))
        assertTrue(isNightForHour(hour24 = 3, sunrise = "", sunset = ""))
        assertFalse(isNightForHour(hour24 = 15, sunrise = "", sunset = ""))

        assertEquals(
            Icons.Rounded.NightsStay,
            weatherIconForCode(113, isNight = isNightForHour(21, "06:30 AM", "08:00 PM"))
        )
        assertEquals(
            Icons.Rounded.WbSunny,
            weatherIconForCode(113, isNight = isNightForHour(15, "06:30 AM", "08:00 PM"))
        )
    }

    @Test
    fun `shouldRecordSceneBackdrop solo activa captura de escena cuando hay glass y un overlay sobre la grilla`() {
        assertFalse(shouldRecordSceneBackdrop(needsGlassBackdrop = false, isFolderOpen = true, isSearchOpen = false))
        assertFalse(shouldRecordSceneBackdrop(needsGlassBackdrop = true, isFolderOpen = false, isSearchOpen = false))
        assertTrue(shouldRecordSceneBackdrop(needsGlassBackdrop = true, isFolderOpen = true, isSearchOpen = false))
        assertTrue(shouldRecordSceneBackdrop(needsGlassBackdrop = true, isFolderOpen = false, isSearchOpen = true))
        assertTrue(
            shouldRecordSceneBackdrop(
                needsGlassBackdrop = true,
                isFolderOpen = false,
                isSearchOpen = false,
                isWeatherOpen = true
            )
        )
        assertTrue(
            shouldRecordSceneBackdrop(
                needsGlassBackdrop = true,
                isFolderOpen = false,
                isSearchOpen = false,
                isWidgetPickerOpen = true
            )
        )
    }

    @Test
    fun `computeSearchOverlayGlassOpacity garantiza piso legible sobre fondos claros`() {
        assertEquals(78, computeSearchOverlayGlassOpacity(40))
        assertEquals(82, computeSearchOverlayGlassOpacity(82))
        assertEquals(96, computeSearchOverlayGlassOpacity(100))
    }

    @Test
    fun `resolveReducedGlassEffects combina preferencia del usuario lowRam ahorro de bateria texto alto contraste y contraste del sistema`() {
        assertFalse(ar.carpincho.launcher.ui.components.resolveReducedGlassEffects(false, false, false, false, 0f))
        assertTrue(ar.carpincho.launcher.ui.components.resolveReducedGlassEffects(true, false, false, false, 0f))
        assertTrue(ar.carpincho.launcher.ui.components.resolveReducedGlassEffects(false, true, false, false, 0f))
        assertTrue(ar.carpincho.launcher.ui.components.resolveReducedGlassEffects(false, false, true, false, 0f))
        assertTrue(ar.carpincho.launcher.ui.components.resolveReducedGlassEffects(false, false, false, true, 0f))
        assertTrue(ar.carpincho.launcher.ui.components.resolveReducedGlassEffects(false, false, false, false, 0.5f))
        assertFalse(ar.carpincho.launcher.ui.components.resolveReducedGlassEffects(false, false, false, false, 0.25f))

        val state = ar.carpincho.launcher.ui.components.SystemEffectsState(
            isLowRam = false,
            isPowerSaveMode = false,
            animatorDurationScale = 1.0f,
            systemColorContrast = 0.0f,
            isHighContrastTextEnabled = true
        )
        assertTrue(state.reducedGlass(false))
        assertFalse(state.reducedMotion)
    }

    @Test
    fun `resolveReducedMotion respeta escala de animacion cero y ahorro de bateria`() {
        assertFalse(ar.carpincho.launcher.ui.components.resolveReducedMotion(1.0f, false))
        assertTrue(ar.carpincho.launcher.ui.components.resolveReducedMotion(0.0f, false))
        assertTrue(ar.carpincho.launcher.ui.components.resolveReducedMotion(1.0f, true))
    }

    @Test
    fun `computeGlassContrastTintAlpha refuerza contraste en polaridad opuesta fondo desconocido y tonos medios`() {
        // Polaridad opuesta: dark surface on light wallpaper -> >= 0.48f
        assertTrue(computeGlassContrastTintAlpha(0.18f, isDarkSurface = true, isLightWallpaper = true) >= 0.48f)
        // Light surface on dark wallpaper -> >= 0.56f
        assertTrue(computeGlassContrastTintAlpha(0.18f, isDarkSurface = false, isLightWallpaper = false) >= 0.56f)
        // Fondo desconocido (null) también recibe piso legible
        assertTrue(computeGlassContrastTintAlpha(0.18f, isDarkSurface = true, isLightWallpaper = null) >= 0.42f)
        assertTrue(computeGlassContrastTintAlpha(0.18f, isDarkSurface = false, isLightWallpaper = null) >= 0.50f)
        // Luminancia regional media en dominio lineal (0.22f) también refuerza contraste
        assertTrue(
            computeGlassContrastTintAlpha(
                0.18f,
                isDarkSurface = true,
                isLightWallpaper = false,
                regionalLuminance = 0.22f
            ) >= 0.44f
        )
    }

    @Test
    fun `computeRequiredTintAlphaForContrast calcula alfa compuesto para cumplir ratio WCAG sobre peor caso`() {
        val blackOnWhite = ar.carpincho.launcher.ui.components.computeWcagContrastRatio(Color.Black, Color.White)
        assertEquals(21f, blackOnWhite, 0.2f)

        val darkSurface = Color(0xFF141210)
        val lightText = Color(0xFFEDE8E1)
        val requiredAlpha = ar.carpincho.launcher.ui.components.computeRequiredTintAlphaForContrast(
            tintColor = darkSurface,
            contentColor = lightText,
            worstCaseBackdrop = Color.White,
            baseAlpha = 0.24f,
            minContrastRatio = 4.5f
        )
        val composited = ar.carpincho.launcher.ui.components.compositeOver(darkSurface, requiredAlpha, Color.White)
        val ratio = ar.carpincho.launcher.ui.components.computeWcagContrastRatio(lightText, composited)
        assertTrue("Ratio compuesto $ratio debe ser >= 4.5 (alpha=$requiredAlpha)", ratio >= 4.5f)
    }

    @Test
    fun `WallpaperColorExtractor usa luminancia relativa sRGB WCAG`() {
        // Gris medio sRGB (128,128,128) tiene luminancia lineal WCAG ~0.2158 (no ~0.502)
        val gray = (0xFF shl 24) or (128 shl 16) or (128 shl 8) or 128
        val pixels = IntArray(16) { gray }
        val palette = ar.carpincho.launcher.ui.theme.WallpaperColorExtractor.extractFromPixels(pixels, 4, 4, stride = 1)
        assertTrue("Luminancia WCAG de gris 128 debe ser < 0.25 (actual=${palette.centerLuminance})", palette.centerLuminance < 0.25f)
        assertFalse(palette.isLightWallpaper)
    }

    @Test
    fun `WallpaperColorExtractor clasifica grises representativos y fondos calidos frios y saturados con umbrales lineales`() {
        fun solidPalette(r: Int, g: Int, b: Int): ar.carpincho.launcher.state.WallpaperPalette {
            val argb = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            return ar.carpincho.launcher.ui.theme.WallpaperColorExtractor.extractFromPixels(IntArray(16) { argb }, 4, 4, stride = 1)
        }

        // Grises representativos en dominio sRGB linealizado (umbral 0.30f ~ RGB 149)
        assertFalse("RGB 128 (L~0.216) es oscuro", solidPalette(128, 128, 128).isLightWallpaper)
        assertFalse("RGB 143 (L~0.275) es oscuro", solidPalette(143, 143, 143).isLightWallpaper)
        assertTrue("RGB 180 (L~0.456) es claro", solidPalette(180, 180, 180).isLightWallpaper)
        assertTrue("RGB 200 (L~0.578) es claro", solidPalette(200, 200, 200).isLightWallpaper)

        // Cálido claro (ámbar brillante), frío medio-oscuro, saturado naranja, oscuro y claro
        assertTrue(solidPalette(235, 196, 130).isLightWallpaper)
        assertFalse(solidPalette(42, 88, 124).isLightWallpaper)
        assertFalse(solidPalette(255, 85, 0).isLightWallpaper)
        assertFalse(solidPalette(24, 20, 18).isLightWallpaper)
        assertTrue(solidPalette(242, 236, 228).isLightWallpaper)

        // Transiciones de sombra adaptativa en dominio lineal (0.10f y 0.34f)
        assertEquals(0.58f, ar.carpincho.launcher.ui.theme.WallpaperColorExtractor.adaptiveTextShadowAlpha(0.05f), 0.001f)
        assertEquals(0.78f, ar.carpincho.launcher.ui.theme.WallpaperColorExtractor.adaptiveTextShadowAlpha(0.21f), 0.001f)
        assertEquals(0.92f, ar.carpincho.launcher.ui.theme.WallpaperColorExtractor.adaptiveTextShadowAlpha(0.45f), 0.001f)
    }

    @Test
    fun `formatWeatherDataAge formatea antiguedad de los datos del clima en espanol argentino`() {
        val now = 1_700_000_000_000L
        assertEquals("Sin datos recientes", ar.carpincho.launcher.ui.weather.formatWeatherDataAge(0L, now))
        assertEquals("Actualizado hace instantes", ar.carpincho.launcher.ui.weather.formatWeatherDataAge(now - 20_000L, now))
        assertEquals("Actualizado hace 15 min", ar.carpincho.launcher.ui.weather.formatWeatherDataAge(now - 15 * 60_000L, now))
        assertEquals("Actualizado hace 3 h", ar.carpincho.launcher.ui.weather.formatWeatherDataAge(now - 3 * 3_600_000L, now))
        assertEquals("Actualizado hace 2 d", ar.carpincho.launcher.ui.weather.formatWeatherDataAge(now - 2 * 86_400_000L, now))
    }

    @Test
    fun `resolveGlassSurfaceTintAlpha diferencia TEXT_SURFACE vs ICON_CHROME y highContrastText`() {
        val darkSurface = Color(0xFF141210)
        val lightText = Color(0xFFEDE8E1)
        val textAlpha = ar.carpincho.launcher.ui.components.resolveGlassSurfaceTintAlpha(
            contentKind = ar.carpincho.launcher.ui.components.GlassContentKind.TEXT_SURFACE,
            tintColor = darkSurface,
            contentColor = lightText,
            worstCaseBackdrop = Color.White,
            heuristicAlpha = 0.24f,
            highContrastText = false
        )
        val iconChromeAlpha = ar.carpincho.launcher.ui.components.resolveGlassSurfaceTintAlpha(
            contentKind = ar.carpincho.launcher.ui.components.GlassContentKind.ICON_CHROME,
            tintColor = darkSurface,
            contentColor = lightText,
            worstCaseBackdrop = Color.White,
            heuristicAlpha = 0.24f,
            highContrastText = false
        )
        val transparentIconChromeAlpha = ar.carpincho.launcher.ui.components.resolveGlassSurfaceTintAlpha(
            contentKind = ar.carpincho.launcher.ui.components.GlassContentKind.ICON_CHROME,
            tintColor = darkSurface,
            contentColor = lightText,
            worstCaseBackdrop = Color.White,
            heuristicAlpha = 0f,
            highContrastText = false
        )
        val iconChromeHighContrast = ar.carpincho.launcher.ui.components.resolveGlassSurfaceTintAlpha(
            contentKind = ar.carpincho.launcher.ui.components.GlassContentKind.ICON_CHROME,
            tintColor = darkSurface,
            contentColor = lightText,
            worstCaseBackdrop = Color.White,
            heuristicAlpha = 0.24f,
            highContrastText = true
        )

        assertTrue("TEXT_SURFACE debe subir el alfa para contraste >= 4.5:1", textAlpha > 0.45f)
        assertEquals("ICON_CHROME sin highContrast respeta heuristicAlpha", 0.24f, iconChromeAlpha, 0.001f)
        assertEquals("ICON_CHROME debe permitir transparencia real", 0f, transparentIconChromeAlpha, 0.001f)
        assertTrue("ICON_CHROME con highContrast exige 7.0:1", iconChromeHighContrast >= textAlpha)
    }

    @Test
    fun `computeFolderTileGlassSpec con reducedGlass desactiva specular y sube opacidad base`() {
        val normal = ar.carpincho.launcher.ui.components.computeFolderTileGlassSpec(
            appearance = AppearanceConfig(surfaceStyle = SurfaceStyle.LIQUID_CRYSTAL, folderOpacityPercent = 40),
            isDark = true,
            reducedGlass = false
        )
        val reduced = ar.carpincho.launcher.ui.components.computeFolderTileGlassSpec(
            appearance = AppearanceConfig(surfaceStyle = SurfaceStyle.LIQUID_CRYSTAL, folderOpacityPercent = 40),
            isDark = true,
            reducedGlass = true
        )
        assertTrue(normal.showDiagonalSpecular)
        assertFalse(reduced.showDiagonalSpecular)
        assertFalse(reduced.showGlassRim)
        assertTrue(reduced.coreAlpha > normal.coreAlpha)
    }

    @Test
    fun `shouldRecordSceneBackdrop incluye menu contextual y dialogo de agregar app`() {
        assertTrue(
            ar.carpincho.launcher.ui.home.shouldRecordSceneBackdrop(
                needsGlassBackdrop = true,
                isFolderOpen = false,
                isSearchOpen = false,
                isWeatherOpen = false,
                isWidgetPickerOpen = false,
                isContextMenuOpen = true,
                isAddAppOpen = false
            )
        )
        assertTrue(
            ar.carpincho.launcher.ui.home.shouldRecordSceneBackdrop(
                needsGlassBackdrop = true,
                isFolderOpen = false,
                isSearchOpen = false,
                isWeatherOpen = false,
                isWidgetPickerOpen = false,
                isContextMenuOpen = false,
                isAddAppOpen = true
            )
        )
    }

    @Test
    fun `GlassBackdropState incrementa version monotonamente y mantiene identidad estable`() {
        val state = ar.carpincho.launcher.ui.components.GlassBackdropState()
        assertEquals(0L, state.version)
        assertEquals(Offset.Zero, state.originInRoot)
        assertEquals(1f, state.downscaleFactor, 0.001f)
        assertFalse(state.isPreBlurred)

        state.bumpVersion()
        state.bumpVersion()
        assertEquals(2L, state.version)
    }

    @Test
    fun `resolveEffectiveBlurPx escala con densidad y downscaleFactor sin tope fijo de 72px`() {
        val mdpi = ar.carpincho.launcher.ui.components.resolveEffectiveBlurPx(
            blurDp = 24,
            density = 1f,
            downscaleFactor = 1f
        )
        val xxxhdpi = ar.carpincho.launcher.ui.components.resolveEffectiveBlurPx(
            blurDp = 24,
            density = 4f,
            downscaleFactor = 1f
        )
        assertEquals(24f, mdpi, 0.01f)
        assertEquals(96f, xxxhdpi, 0.01f)

        val downscaled = ar.carpincho.launcher.ui.components.resolveEffectiveBlurPx(
            blurDp = 24,
            density = 4f,
            downscaleFactor = 0.25f
        )
        assertEquals(24f, downscaled, 0.01f)
    }

    @Test
    fun `computeBackdropSampleTransform escala y traslada segun downscaleFactor`() {
        val (tx, ty, invScale) = ar.carpincho.launcher.ui.components.computeBackdropSampleTransform(
            surfacePosInRoot = Offset(100f, 200f),
            backdropOriginInRoot = Offset(20f, 40f),
            downscaleFactor = 0.25f
        )
        assertEquals(-80f, tx, 0.01f)
        assertEquals(-160f, ty, 0.01f)
        assertEquals(4f, invScale, 0.01f)
    }

    @Test
    fun `resolveShapeCornerRadiiPx devuelve los 4 radios para formas asimetricas y shaders usan cornerRadii`() {
        val density = Density(density = 2f, fontScale = 1f)
        val size = Size(200f, 120f)
        val asymmetric = RoundedCornerShape(
            topStart = 12.dp,
            topEnd = 24.dp,
            bottomEnd = 8.dp,
            bottomStart = 4.dp
        )
        val radii = ar.carpincho.launcher.ui.components.resolveShapeCornerRadiiPx(asymmetric, size, density)
        assertEquals(24f, radii.topStart, 0.01f)
        assertEquals(48f, radii.topEnd, 0.01f)
        assertEquals(16f, radii.bottomEnd, 0.01f)
        assertEquals(8f, radii.bottomStart, 0.01f)

        assertTrue(LIQUID_GLASS_REFRACT_BACKDROP_AGSL.contains("uniform float4 cornerRadii;"))
        assertTrue(LIQUID_GLASS_SURFACE_AGSL.contains("uniform float4 cornerRadii;"))
    }

    @Test
    fun `resolveGlassMaterial unifica tokens de blur refraccion tinte borde y especular`() {
        val liquidLight = ar.carpincho.launcher.ui.components.resolveGlassMaterial(
            style = SurfaceStyle.LIQUID_CRYSTAL,
            blurDp = 16,
            opacityPercent = 82,
            isDarkSurface = false,
            reducedGlass = false,
            hasRealBackdrop = true
        )
        assertTrue(liquidLight.useRefraction)
        assertEquals(16, liquidLight.blurDp)
        assertTrue(liquidLight.optics.topSpecularAlpha > 0f)
        assertTrue(liquidLight.optics.rimCornerHighlightAlpha > 0.5f)

        val liquidReduced = ar.carpincho.launcher.ui.components.resolveGlassMaterial(
            style = SurfaceStyle.LIQUID_CRYSTAL,
            blurDp = 16,
            opacityPercent = 82,
            isDarkSurface = true,
            reducedGlass = true,
            hasRealBackdrop = true
        )
        assertFalse(liquidReduced.useRefraction)
        assertTrue(liquidReduced.blurDp <= 8)

        val standard = ar.carpincho.launcher.ui.components.resolveGlassMaterial(
            style = SurfaceStyle.STANDARD,
            blurDp = 16,
            opacityPercent = 82,
            isDarkSurface = false,
            reducedGlass = false,
            hasRealBackdrop = false
        )
        assertFalse(standard.useRefraction)
        assertEquals(0, standard.blurDp)
    }

    @Test
    fun `GlassBackdropZone selecciona luminancia por zona y el fallback conserva la opacidad solicitada`() {
        val palette = ar.carpincho.launcher.state.WallpaperPalette(
            accentColor = Color(0xFF8899AA),
            isLightWallpaper = false,
            topLuminance = 0.05f,
            centerLuminance = 0.25f,
            bottomLuminance = 0.85f
        )
        assertEquals(
            0.05f,
            ar.carpincho.launcher.ui.components.resolveZoneLuminance(
                palette,
                ar.carpincho.launcher.ui.components.GlassBackdropZone.TOP
            )!!,
            0.001f
        )
        assertEquals(
            0.25f,
            ar.carpincho.launcher.ui.components.resolveZoneLuminance(
                palette,
                ar.carpincho.launcher.ui.components.GlassBackdropZone.CENTER
            )!!,
            0.001f
        )
        assertEquals(
            0.85f,
            ar.carpincho.launcher.ui.components.resolveZoneLuminance(
                palette,
                ar.carpincho.launcher.ui.components.GlassBackdropZone.BOTTOM
            )!!,
            0.001f
        )

        val liveLiquid = ar.carpincho.launcher.ui.components.resolveGlassMaterial(
            style = SurfaceStyle.LIQUID_CRYSTAL,
            blurDp = 16,
            opacityPercent = 40,
            isDarkSurface = true,
            reducedGlass = false,
            hasRealBackdrop = true
        )
        val systemFallback = ar.carpincho.launcher.ui.components.resolveGlassMaterial(
            style = SurfaceStyle.LIQUID_CRYSTAL,
            blurDp = 16,
            opacityPercent = 40,
            isDarkSurface = true,
            reducedGlass = false,
            hasRealBackdrop = false
        )
        assertEquals(liveLiquid.baseFillAlpha, systemFallback.baseFillAlpha, 0.001f)
        assertFalse(systemFallback.useRefraction)

        val frostedLive = ar.carpincho.launcher.ui.components.resolveGlassMaterial(
            style = SurfaceStyle.FROSTED,
            blurDp = 16,
            opacityPercent = 38,
            isDarkSurface = true,
            reducedGlass = false,
            hasRealBackdrop = true
        )
        val frostedFallback = ar.carpincho.launcher.ui.components.resolveGlassMaterial(
            style = SurfaceStyle.FROSTED,
            blurDp = 16,
            opacityPercent = 38,
            isDarkSurface = true,
            reducedGlass = true,
            hasRealBackdrop = false
        )
        assertEquals(0.38f, frostedLive.baseFillAlpha, 0.001f)
        assertEquals(frostedLive.baseFillAlpha, frostedFallback.baseFillAlpha, 0.001f)
    }
}
