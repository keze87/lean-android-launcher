/**
 * Qué hace: Pruebas TDD para validar la identidad de marca, paleta Carpincho, ícono adaptativo, capa monocromática y assets legacy.
 * Cómo se usa: Ejecutar con ./gradlew testDebugUnitTest.
 */
package ar.carpincho.launcher

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import ar.carpincho.launcher.ui.components.folderPreviewKeys
import ar.carpincho.launcher.ui.theme.CarpinchoBrandPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.min

class BrandIdentityTest {

    private fun resolveRepoFile(relativePath: String): File {
        val direct = File(relativePath)
        if (direct.exists()) return direct
        val fromAppModule = File("app/$relativePath")
        if (fromAppModule.exists()) return fromAppModule
        val fromParent = File("../$relativePath")
        if (fromParent.exists()) return fromParent
        return direct
    }

    private fun readPngDimensions(file: File): Pair<Int, Int> {
        val bytes = file.readBytes()
        // Firma PNG (8 bytes) + longitud IHDR (4) + tipo "IHDR" (4) + width (4) + height (4)
        assertTrue("${file.path} debe ser un PNG válido", bytes.size >= 24)
        val width = ByteBuffer.wrap(bytes, 16, 4).int
        val height = ByteBuffer.wrap(bytes, 20, 4).int
        return width to height
    }

    private fun contrastRatio(a: Color, b: Color): Float {
        val lumA = a.luminance()
        val lumB = b.luminance()
        val lighter = max(lumA, lumB)
        val darker = min(lumA, lumB)
        return (lighter + 0.05f) / (darker + 0.05f)
    }

    @Test
    fun `nombre visible de la app es Carpincho Launcher y preserva applicationId`() {
        val stringsXml = resolveRepoFile("src/main/res/values/strings.xml").readText(Charsets.UTF_8)
        assertTrue(
            "strings.xml debe definir app_name como Carpincho Launcher",
            stringsXml.contains("name=\"app_name\"") && stringsXml.contains(">Carpincho Launcher</string>")
        )

        val gradle = resolveRepoFile("build.gradle.kts").readText(Charsets.UTF_8)
        assertTrue(
            "applicationId debe mantenerse en ar.carpincho.launcher",
            gradle.contains("applicationId = \"ar.carpincho.launcher\"")
        )

        val manifest = resolveRepoFile("src/main/AndroidManifest.xml").readText(Charsets.UTF_8)
        assertTrue(manifest.contains("android:icon=\"@mipmap/ic_launcher\""))
        assertTrue(manifest.contains("android:roundIcon=\"@mipmap/ic_launcher_round\""))
        assertTrue(manifest.contains("android:label=\"@string/app_name\""))
    }

    @Test
    fun `adaptive icon y capa monocromatica cumplen estructura y contraste de marca`() {
        val adaptiveXml = resolveRepoFile("src/main/res/mipmap-anydpi-v26/ic_launcher.xml").readText(Charsets.UTF_8)
        val adaptiveRoundXml = resolveRepoFile("src/main/res/mipmap-anydpi-v26/ic_launcher_round.xml").readText(Charsets.UTF_8)
        listOf(adaptiveXml, adaptiveRoundXml).forEach { xml ->
            assertTrue(xml.contains("@drawable/ic_launcher_background"))
            assertTrue(xml.contains("@drawable/ic_launcher_foreground"))
            assertTrue(xml.contains("@drawable/ic_launcher_monochrome"))
        }

        val bgXml = resolveRepoFile("src/main/res/drawable/ic_launcher_background.xml").readText(Charsets.UTF_8)
        assertTrue("Background debe usar Deep Espresso #30251F", bgXml.contains("#30251F"))

        val fgXml = resolveRepoFile("src/main/res/drawable/ic_launcher_foreground.xml").readText(Charsets.UTF_8)
        assertTrue("Foreground debe usar Caramel #C48B54", fgXml.contains("#C48B54"))
        assertTrue("Foreground debe usar Soft Amber #E6B66D", fgXml.contains("#E6B66D"))
        assertTrue("Foreground debe usar recortes evenOdd para preservar silueta limpia", fgXml.contains("android:fillType=\"evenOdd\""))

        val monoXml = resolveRepoFile("src/main/res/drawable/ic_launcher_monochrome.xml").readText(Charsets.UTF_8)
        assertTrue("Monochrome debe usar fillColor #000000", monoXml.contains("#000000"))
        assertTrue("Monochrome debe preservar rasgos mediante fillType evenOdd", monoXml.contains("android:fillType=\"evenOdd\""))
        // Verifica que contenga los sub-trazos de ojo, oreja, hocico y barra/horizonte (al menos 5 sub-paths M)
        val pathData = Regex("""android:pathData="([^"]+)"""").find(monoXml)?.groupValues?.get(1).orEmpty()
        val moveCommands = Regex("""M\s*-?\d""").findAll(pathData).count()
        assertTrue("Monochrome debe incluir silueta, ojo, oreja, hocico y barra horizonte", moveCommands >= 5)
    }

    @Test
    fun `existen assets legacy ic_launcher y ic_launcher_round en todas las densidades`() {
        val densities = mapOf(
            "mipmap-mdpi" to 48,
            "mipmap-hdpi" to 72,
            "mipmap-xhdpi" to 96,
            "mipmap-xxhdpi" to 144,
            "mipmap-xxxhdpi" to 192
        )
        densities.forEach { (dir, expectedPx) ->
            val square = resolveRepoFile("src/main/res/$dir/ic_launcher.png")
            val round = resolveRepoFile("src/main/res/$dir/ic_launcher_round.png")
            assertTrue("Debe existir ${square.path}", square.isFile)
            assertTrue("Debe existir ${round.path}", round.isFile)
            assertEquals(expectedPx to expectedPx, readPngDimensions(square))
            assertEquals(expectedPx to expectedPx, readPngDimensions(round))
        }
    }

    @Test
    fun `existen simbolos vectoriales de marca y fuentes SVG en el repositorio`() {
        val symbol = resolveRepoFile("src/main/res/drawable/ic_brand_capybara_symbol.xml")
        val compact = resolveRepoFile("src/main/res/drawable/ic_brand_capybara_compact.xml")
        assertTrue("Debe existir ic_brand_capybara_symbol.xml", symbol.isFile)
        assertTrue("Debe existir ic_brand_capybara_compact.xml", compact.isFile)

        val svgColor = resolveRepoFile("docs/brand/carpincho-symbol.svg")
        val svgMono = resolveRepoFile("docs/brand/carpincho-monochrome.svg")
        assertTrue("Debe conservarse el SVG maestro a color", svgColor.isFile)
        assertTrue("Debe conservarse el SVG maestro monocromático", svgMono.isFile)
    }

    @Test
    fun `paleta de marca mantiene contraste WCAG AA en tema claro y oscuro`() {
        val dark = CarpinchoBrandPalette.darkColorScheme()
        val light = CarpinchoBrandPalette.lightColorScheme()

        assertTrue(contrastRatio(dark.primary, dark.onPrimary) >= 4.5f)
        assertTrue(contrastRatio(dark.surface, dark.onSurface) >= 7.0f)
        assertTrue(contrastRatio(dark.primaryContainer, dark.onPrimaryContainer) >= 4.5f)

        assertTrue(contrastRatio(light.primary, light.onPrimary) >= 4.5f)
        assertTrue(contrastRatio(light.surface, light.onSurface) >= 7.0f)
        assertTrue(contrastRatio(light.primaryContainer, light.onPrimaryContainer) >= 4.5f)
    }

    @Test
    fun `folderPreviewKeys conserva el orden manual del usuario sin reordenar alfabeticamente`() {
        val ordered = listOf("com.zeta/.Main", "com.alfa/.Main", "com.medio/.Main")
        assertEquals(ordered, folderPreviewKeys(ordered))
    }

    @Test
    fun `archivos modificados respetan convencion sin referencias a marcas externas ni mutaciones en remember`() {
        val forbidden = Regex("""\b(One\s*UI|Samsung|iOS|Material\s*UI)\b""", RegexOption.IGNORE_CASE)
        val files = listOf(
            "src/main/java/ar/carpincho/launcher/ui/components/BuiltInWeatherClockWidget.kt",
            "src/main/java/ar/carpincho/launcher/ui/components/FolderOverlay.kt",
            "src/main/java/ar/carpincho/launcher/ui/components/FolderIconPreview.kt"
        )
        files.forEach { rel ->
            val content = resolveRepoFile(rel).readText(Charsets.UTF_8)
            assertFalse("No debe mencionar marcas externas en $rel", forbidden.containsMatchIn(content))
        }

        val appIconTile = resolveRepoFile("src/main/java/ar/carpincho/launcher/ui/components/AppIconTile.kt").readText(Charsets.UTF_8)
        assertFalse("AppIconTile no debe mutar controller.syncFor dentro de remember", appIconTile.contains("controller.syncFor("))
    }

    @Test
    fun `AppIconTile recorta placeholder sin doble clip en Image y AdaptiveIconCache prioriza LauncherApps`() {
        val appIconTile = resolveRepoFile("src/main/java/ar/carpincho/launcher/ui/components/AppIconTile.kt").readText(Charsets.UTF_8)
        assertTrue(
            "AppIconTile debe recortar el placeholder con placeholderShape",
            appIconTile.contains(".clip(placeholderShape)")
        )
        assertFalse(
            "AppIconTile no debe aplicar .clip(iconShapeToComposeShape(iconShape)) sobre Image ya enmascarada",
            appIconTile.contains(".clip(iconShapeToComposeShape(iconShape))")
        )

        val iconCache = resolveRepoFile("src/main/java/ar/carpincho/launcher/data/apps/AdaptiveIconCache.kt").readText(Charsets.UTF_8)
        val launcherAppsIdx = iconCache.indexOf("launcherApps.getActivityList")
        val pmFallbackIdx = iconCache.indexOf("pm.getActivityIcon")
        assertTrue(
            "AdaptiveIconCache.resolveDrawable debe priorizar launcherApps.getActivityList antes de pm.getActivityIcon",
            launcherAppsIdx in 0 until pmFallbackIdx
        )
    }

    @Test
    fun `WallpaperParallaxLayer no recompone en cada tick de tilt y WeatherWidget usa RECEIVER_NOT_EXPORTED`() {
        val parallax = resolveRepoFile("src/main/java/ar/carpincho/launcher/ui/home/WallpaperParallaxLayer.kt").readText(Charsets.UTF_8)
        assertFalse(
            "WallpaperParallaxLayer no debe observar tiltOffsetState.value en LaunchedEffect",
            parallax.contains("LaunchedEffect(tiltOffsetState.value")
        )

        val weatherWidget = resolveRepoFile("src/main/java/ar/carpincho/launcher/ui/components/BuiltInWeatherClockWidget.kt").readText(Charsets.UTF_8)
        assertTrue(
            "BuiltInWeatherClockWidget debe registrar su BroadcastReceiver con RECEIVER_NOT_EXPORTED",
            weatherWidget.contains("RECEIVER_NOT_EXPORTED")
        )
        assertFalse(
            "BuiltInWeatherClockWidget no debe usar RECEIVER_EXPORTED",
            weatherWidget.contains("RECEIVER_EXPORTED")
        )
    }

    @Test
    fun `LauncherRoot anima el scrim de carpeta solo con fade sin scaleIn ni scaleOut sobre el fondo`() {
        val launcherRoot = resolveRepoFile("src/main/java/ar/carpincho/launcher/ui/home/LauncherRoot.kt").readText(Charsets.UTF_8)
        val folderBlockStart = launcherRoot.indexOf("val isFolderOpen")
        assertTrue("Debe existir bloque isFolderOpen en LauncherRoot.kt", folderBlockStart >= 0)
        val folderBlock = launcherRoot.substring(folderBlockStart, (folderBlockStart + 600).coerceAtMost(launcherRoot.length))
        assertFalse(
            "El AnimatedVisibility externo de carpeta no debe usar scaleIn sobre el scrim",
            folderBlock.contains("scaleIn(")
        )
        assertFalse(
            "El AnimatedVisibility externo de carpeta no debe usar scaleOut sobre el scrim",
            folderBlock.contains("scaleOut(")
        )
    }

    @Test
    fun `WallpaperParallaxLayer no dispara onBackdropTick dentro de graphicsLayer`() {
        val parallax = resolveRepoFile("src/main/java/ar/carpincho/launcher/ui/home/WallpaperParallaxLayer.kt").readText(Charsets.UTF_8)
        assertFalse(
            "WallpaperParallaxLayer no debe consultar crossfadeTick.isRunning dentro de graphicsLayer",
            parallax.contains("crossfadeTick.isRunning")
        )
        val graphicsLayerTick = Regex("""\.graphicsLayer\s*\{[^}]*currentOnBackdropTick""", setOf(RegexOption.DOT_MATCHES_ALL))
        assertFalse(
            "WallpaperParallaxLayer no debe mutar backdropTick dentro de graphicsLayer (evita loop de Snapshot/ANR)",
            graphicsLayerTick.containsMatchIn(parallax)
        )
        val animateToTick = Regex("""crossfadeTick\.animateTo\([^)]*\)[^\{]*\{[^}]*currentOnBackdropTick""", setOf(RegexOption.DOT_MATCHES_ALL))
        assertTrue(
            "WallpaperParallaxLayer debe notificar currentOnBackdropTick desde la corrutina de crossfadeTick.animateTo",
            animateToTick.containsMatchIn(parallax)
        )
    }

    @Test
    fun `Settings mantiene barra de navegacion opaca sin doble inset y LauncherRoot respeta insets`() {
        val settingsComponents = resolveRepoFile("src/main/java/ar/carpincho/launcher/ui/settings/SettingsComponents.kt").readText(Charsets.UTF_8)
        assertFalse(
            "SettingsComponents no debe excluir el inset inferior en Scaffold para no dejar la barra transparente",
            settingsComponents.contains("ScaffoldDefaults.contentWindowInsets.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)")
        )
        assertFalse(
            "SettingsComponents no debe duplicar .navigationBarsPadding() dentro de Scaffold",
            settingsComponents.contains(".navigationBarsPadding()")
        )
        assertTrue(
            "SettingsComponents debe consumir innerPadding del Scaffold",
            settingsComponents.contains(".consumeWindowInsets(innerPadding)")
        )

        val settingsActivity = resolveRepoFile("src/main/java/ar/carpincho/launcher/ui/settings/SettingsActivity.kt").readText(Charsets.UTF_8)
        assertFalse(
            "SettingsActivity no debe excluir el inset inferior en Scaffold dos paneles",
            settingsActivity.contains("ScaffoldDefaults.contentWindowInsets.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)")
        )
        assertFalse(
            "SettingsActivity no debe duplicar .navigationBarsPadding() dentro de Scaffold",
            settingsActivity.contains(".navigationBarsPadding()")
        )
        assertTrue(
            "SettingsActivity debe consumir innerPadding del Scaffold",
            settingsActivity.contains(".consumeWindowInsets(innerPadding)")
        )

        val launcherRoot = resolveRepoFile("src/main/java/ar/carpincho/launcher/ui/home/LauncherRoot.kt").readText(Charsets.UTF_8)
        assertTrue(
            "LauncherRoot debe respetar WindowInsets.navigationBars horizontal en el contenedor principal",
            launcherRoot.contains("WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal)")
        )
        val snackbarIdx = launcherRoot.indexOf("SnackbarHost(")
        assertTrue("Debe existir SnackbarHost en LauncherRoot.kt", snackbarIdx >= 0)
        val snackbarBlock = launcherRoot.substring(snackbarIdx, (snackbarIdx + 320).coerceAtMost(launcherRoot.length))
        assertTrue(
            "SnackbarHost debe aplicar .navigationBarsPadding() para no tapar el dock",
            snackbarBlock.contains(".navigationBarsPadding()")
        )
    }

    @Test
    fun `NativeWidgetContainer no achica opciones en modo edicion y LauncherAppWidgetHostView re-mide al cambiar tamano`() {
        val nativeWidget = resolveRepoFile("src/main/java/ar/carpincho/launcher/ui/components/NativeWidgetContainer.kt").readText(Charsets.UTF_8)
        assertTrue(
            "NativeWidgetContainer debe recibir isEditMode para no enviar tamaño temporal encogido al editar",
            nativeWidget.contains("isEditMode: Boolean")
        )
        assertTrue(
            "NativeWidgetContainer debe omitir updateWidgetSizeOptions mientras isEditMode sea true",
            nativeWidget.contains("!providerMissing && !isEditMode")
        )

        val homeGrid = resolveRepoFile("src/main/java/ar/carpincho/launcher/ui/home/HomeGridPage.kt").readText(Charsets.UTF_8)
        assertTrue(
            "HomeGridPage debe pasar isEditMode a NativeWidgetContainer",
            homeGrid.contains("isEditMode = isEditMode")
        )

        val hostView = resolveRepoFile("src/main/java/ar/carpincho/launcher/widgets/LauncherAppWidgetHostView.kt").readText(Charsets.UTF_8)
        assertTrue(
            "LauncherAppWidgetHostView debe sobrescribir onSizeChanged para re-layout cuando sale de 0x0",
            hostView.contains("override fun onSizeChanged(")
        )

        val launcherRoot = resolveRepoFile("src/main/java/ar/carpincho/launcher/ui/home/LauncherRoot.kt").readText(Charsets.UTF_8)
        assertTrue(
            "LauncherRoot debe evitar montar widgets nativos duplicados en páginas cíclicas de 2 páginas",
            launcherRoot.contains("GridEngine.shouldHostNativeWidgetsOnVirtualPage(")
        )
    }

    @Test
    fun `NativeWidgetContainer no envuelve el AppWidgetHostView en un borde o marco glass falso`() {
        val nativeWidget = resolveRepoFile("src/main/java/ar/carpincho/launcher/ui/components/NativeWidgetContainer.kt").readText(Charsets.UTF_8)
        val afterHostBox = nativeWidget.substringAfter("val hostViewBox:")
        assertTrue(
            "NativeWidgetContainer no debe envolver hostViewBox en GlassSurfaceContainer",
            !afterHostBox.contains("GlassSurfaceContainer(")
        )
    }

    @Test
    fun `WidgetPickerSheet y WeatherDetailSheet usan dialogo glass fijo con boton cerrar`() {
        val picker = resolveRepoFile("src/main/java/ar/carpincho/launcher/ui/widgets/WidgetPickerSheet.kt").readText(Charsets.UTF_8)
        assertTrue(
            "WidgetPickerSheet no debe usar ModalBottomSheet para no robar el scroll",
            !picker.contains("ModalBottomSheet(")
        )
        assertTrue(
            "WidgetPickerSheet debe usar LauncherGlassDialogOverlay para respetar vidrio/cristal",
            picker.contains("LauncherGlassDialogOverlay(")
        )
        assertTrue(
            "WidgetPickerSheet debe incluir botón explícito de cierre",
            picker.contains("R.string.widget_picker_close_desc")
        )

        val weather = resolveRepoFile("src/main/java/ar/carpincho/launcher/ui/weather/WeatherDetailSheet.kt").readText(Charsets.UTF_8)
        assertTrue(
            "WeatherDetailSheet no debe usar ModalBottomSheet",
            !weather.contains("ModalBottomSheet(")
        )
        assertTrue(
            "WeatherDetailSheet debe usar LauncherGlassDialogOverlay para respetar vidrio/cristal",
            weather.contains("LauncherGlassDialogOverlay(")
        )
        assertTrue(
            "WeatherDetailSheet debe incluir botón explícito de cierre",
            weather.contains("R.string.weather_close_desc")
        )
        assertTrue(
            "WeatherDetailSheet debe incluir botón para abrir ajustes del clima",
            weather.contains("R.string.weather_settings_desc")
        )
        assertTrue(
            "WeatherDetailSheet no debe mostrar fecha y hora redundantes en el encabezado",
            !weather.contains("formatHeaderDayTime(")
        )
        val launcherRoot = resolveRepoFile("src/main/java/ar/carpincho/launcher/ui/home/LauncherRoot.kt").readText(Charsets.UTF_8)
        assertTrue(
            "LauncherRoot debe conectar onOpenSettings de WeatherDetailSheet a SettingsDestination.WEATHER",
            launcherRoot.contains("onOpenSettings = {") && launcherRoot.contains("SettingsDestination.WEATHER")
        )
    }

    @Test
    fun `todas las paletas estaticas cumplen contraste WCAG AA en primary y AAA en surface sin gris Material por defecto`() {
        val materialDefaultDarkBg = androidx.compose.ui.graphics.Color(0xFF141218)
        for (palette in ar.carpincho.launcher.domain.model.AccentPalette.entries) {
            if (palette == ar.carpincho.launcher.domain.model.AccentPalette.WALLPAPER) continue
            for (dark in listOf(true, false)) {
                val scheme = ar.carpincho.launcher.ui.theme.resolveStaticColorScheme(palette, darkTheme = dark)
                val primaryRatio = ar.carpincho.launcher.ui.components.computeWcagContrastRatio(
                    scheme.onPrimary,
                    scheme.primary
                )
                val surfaceRatio = ar.carpincho.launcher.ui.components.computeWcagContrastRatio(
                    scheme.onSurface,
                    scheme.surface
                )
                assertTrue(
                    "Paleta ${palette.name} (dark=$dark) primary/onPrimary=$primaryRatio < 4.5",
                    primaryRatio >= 4.5f
                )
                assertTrue(
                    "Paleta ${palette.name} (dark=$dark) surface/onSurface=$surfaceRatio < 7.0",
                    surfaceRatio >= 7.0f
                )
                if (dark) {
                    assertFalse(
                        "Paleta ${palette.name} no debe filtrar el fondo violeta Material #141218",
                        scheme.background == materialDefaultDarkBg
                    )
                }
            }
        }
    }
}
