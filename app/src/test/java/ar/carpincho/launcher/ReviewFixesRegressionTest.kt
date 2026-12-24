/**
 * Qué hace: Tests de regresión TDD para los hallazgos de revisión previos al push (código muerto en HomeGridPage,
 * bumpVersion diferido en SettingsSections, caché de formateador 12h, reutilización de helpers y limpieza de imports).
 * Cómo se usa: Ejecutar con ./gradlew testDebugUnitTest --tests "*ReviewFixesRegressionTest".
 */
package ar.carpincho.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ReviewFixesRegressionTest {

    private fun resolveProjectFile(relativePath: String): File =
        File(relativePath).takeIf { it.isFile } ?: File("app/$relativePath")

    @Test
    fun `HomeGridPage declara executeGridDrop una sola vez y usa dragState reset`() {
        val src = resolveProjectFile("src/main/java/ar/carpincho/launcher/ui/home/HomeGridPage.kt").readText()
        val declCount = Regex("""val\s+executeGridDrop\s*:\s*\(\)\s*->\s*Unit""").findAll(src).count()
        assertEquals("Solo debe haber una declaración de executeGridDrop", 1, declCount)
        assertTrue("HomeGridPage debe usar dragState.begin(...)", src.contains("dragState.begin("))
        assertTrue("HomeGridPage debe usar dragState.reset()", src.contains("dragState.reset()"))
        assertFalse("No debe quedar reseteo manual repetido de draggingItemId", src.contains("dragState.draggingItemId = null"))
    }

    @Test
    fun `GlassSurfacePreviewCard no llama bumpVersion sincronico en drawWithContent`() {
        val src = resolveProjectFile("src/main/java/ar/carpincho/launcher/ui/settings/SettingsSections.kt").readText()
        assertFalse("No debe mutar snapshot state con bumpVersion() directo en drawWithContent", src.contains("previewBackdropState.bumpVersion()"))
        assertTrue("Debe diferir con bumpVersionIfDue", src.contains("previewBackdropState.bumpVersionIfDue("))
    }

    @Test
    fun `rememberFormattedTime cachea el formateador 12h sin recrear SimpleDateFormat cada minuto`() {
        val src = resolveProjectFile("src/main/java/ar/carpincho/launcher/ui/components/BuiltInWeatherClockWidget.kt").readText()
        val fnStart = src.indexOf("private fun rememberFormattedTime(")
        assertTrue(fnStart >= 0)
        val fnBody = src.substring(fnStart, src.indexOf("fun formatTemperatureDisplay("))
        assertFalse(
            "rememberFormattedTime no debe llamar formatTwelveHourClockPart en cada minuto",
            fnBody.contains("formatTwelveHourClockPart(")
        )
        assertTrue("Debe cachear patrón h:mm", fnBody.contains("\"h:mm\""))
    }

    @Test
    fun `LauncherRoot reutiliza Runnable, usa dismissAllOverlays y acota statePages y recentAppKeys`() {
        val src = resolveProjectFile("src/main/java/ar/carpincho/launcher/ui/home/LauncherRoot.kt").readText()
        assertTrue("Debe recordar Runnable para homeBackdropState", src.contains("remember(hostView, homeBackdropState)"))
        assertTrue("Debe recordar Runnable para sceneBackdropState", src.contains("remember(hostView, sceneBackdropState)"))
        assertTrue("homeIntentTrigger debe llamar overlayState.dismissAllOverlays()", src.contains("overlayState.dismissAllOverlays()"))

        val rootHeader = src.substringBefore("val visibleApps =")
        assertFalse("statePages no debe recolectarse en la raíz de LauncherRoot", rootHeader.contains("val statePages by"))
        assertFalse("recentAppKeys no debe recolectarse en la raíz de LauncherRoot", rootHeader.contains("val recentAppKeys by"))
    }

    @Test
    fun `no quedan imports huerfanos de ActivityManager ni java net URL`() {
        val activityManagerFiles = listOf(
            "src/main/java/ar/carpincho/launcher/CarpinchoApplication.kt",
            "src/main/java/ar/carpincho/launcher/WallpaperController.kt",
            "src/main/java/ar/carpincho/launcher/ui/components/GlassEffectsState.kt",
            "src/main/java/ar/carpincho/launcher/ui/home/WallpaperParallaxLayer.kt"
        )
        for (path in activityManagerFiles) {
            assertFalse(
                "$path no debe importar ActivityManager sin uso",
                resolveProjectFile(path).readText().contains("import android.app.ActivityManager")
            )
        }
        assertFalse(
            "WallpaperStorage.kt no debe importar java.net.URL sin uso",
            resolveProjectFile("src/main/java/ar/carpincho/launcher/data/wallhaven/WallpaperStorage.kt")
                .readText()
                .contains("import java.net.URL")
        )
    }
}
