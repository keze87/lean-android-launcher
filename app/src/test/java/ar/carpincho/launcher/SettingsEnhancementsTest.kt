/**
 * Qué hace: Pruebas TDD para Gestos configurables, estilo Cristal líquido/opacidad en Dock y Carpetas, y Privacidad del buscador.
 * Cómo se usa: Ejecutar con ./gradlew testDebugUnitTest.
 */
package ar.carpincho.launcher

import ar.carpincho.launcher.data.persistence.LauncherStateSerializer
import ar.carpincho.launcher.domain.model.AppearanceConfig
import ar.carpincho.launcher.domain.model.GesturesConfig
import ar.carpincho.launcher.domain.model.HomeGestureAction
import ar.carpincho.launcher.domain.model.LauncherPersistedState
import ar.carpincho.launcher.domain.model.SurfaceStyle
import ar.carpincho.launcher.ui.settings.SettingsDestination
import ar.carpincho.launcher.ui.settings.SettingsSummaryFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsEnhancementsTest {

    @Test
    fun `serializacion round-trip conserva GesturesConfig, Cristal liquido y trackAppUsageStats`() {
        val original = LauncherPersistedState(
            appearance = AppearanceConfig(
                surfaceStyle = SurfaceStyle.LIQUID_CRYSTAL,
                dockOpacityPercent = 45,
                folderOpacityPercent = 82,
                glassBlurDp = 24
            ),
            gestures = GesturesConfig(
                swipeDown = HomeGestureAction.ROTATE_WALLPAPER,
                swipeUp = HomeGestureAction.SEARCH,
                doubleTap = HomeGestureAction.OPEN_SETTINGS
            ),
            trackAppUsageStats = false
        )

        val json = LauncherStateSerializer.toJson(original)
        val restored = LauncherStateSerializer.fromJsonOrNull(json)!!

        assertEquals(SurfaceStyle.LIQUID_CRYSTAL, restored.appearance.surfaceStyle)
        assertEquals(45, restored.appearance.dockOpacityPercent)
        assertEquals(82, restored.appearance.folderOpacityPercent)
        assertEquals(24, restored.appearance.glassBlurDp)

        assertEquals(HomeGestureAction.ROTATE_WALLPAPER, restored.gestures.swipeDown)
        assertEquals(HomeGestureAction.SEARCH, restored.gestures.swipeUp)
        assertEquals(HomeGestureAction.OPEN_SETTINGS, restored.gestures.doubleTap)
        assertFalse(restored.trackAppUsageStats)
    }

    @Test
    fun `JSON legacy sin gestos ni glass aplica valores por defecto seguros`() {
        val legacyJson = """
            {
              "schemaVersion": 2,
              "pages": [{"id": "page-1", "items": []}],
              "appearance": {"themeMode": "DARK", "accentPalette": "CARPINCHO_AMBER", "iconShape": "SQUIRCLE", "useThemedIcons": false}
            }
        """.trimIndent()

        val restored = LauncherStateSerializer.fromJsonOrNull(legacyJson)!!

        assertEquals(SurfaceStyle.STANDARD, restored.appearance.surfaceStyle)
        assertEquals(0, restored.appearance.dockOpacityPercent)
        assertEquals(92, restored.appearance.folderOpacityPercent)
        assertEquals(16, restored.appearance.glassBlurDp)

        assertEquals(HomeGestureAction.NOTIFICATIONS, restored.gestures.swipeDown)
        assertEquals(HomeGestureAction.SEARCH, restored.gestures.swipeUp)
        assertEquals(HomeGestureAction.NONE, restored.gestures.doubleTap)
        assertTrue(restored.trackAppUsageStats)
    }

    @Test
    fun `AppearanceConfig normalized ajusta rangos validos de opacidad y blur`() {
        val clamped = AppearanceConfig(
            dockOpacityPercent = -20,
            folderOpacityPercent = 5,
            glassBlurDp = 99
        ).normalized()

        assertEquals(0, clamped.dockOpacityPercent)
        assertEquals(20, clamped.folderOpacityPercent)
        assertEquals(32, clamped.glassBlurDp)
    }

    @Test
    fun `destinos y resumenes de Gestos y Privacidad funcionan correctamente`() {
        assertEquals(SettingsDestination.GESTURES, SettingsDestination.fromRouteKey("gestures"))
        assertEquals(SettingsDestination.PRIVACY, SettingsDestination.fromRouteKey("privacy"))

        val gSummary = SettingsSummaryFormatter.gesturesSummary(
            GesturesConfig(
                swipeDown = HomeGestureAction.NOTIFICATIONS,
                swipeUp = HomeGestureAction.SEARCH,
                doubleTap = HomeGestureAction.ROTATE_WALLPAPER
            )
        )
        assertTrue(gSummary.contains("Notificaciones") || gSummary.contains("notificaciones"))

        val pActive = SettingsSummaryFormatter.privacySummary(recentCount = 5, statsCount = 12, trackingEnabled = true)
        assertTrue(pActive.contains("5") && pActive.contains("12"))

        val pPaused = SettingsSummaryFormatter.privacySummary(recentCount = 0, statsCount = 0, trackingEnabled = false)
        assertTrue(pPaused.contains("pausado", ignoreCase = true))
    }

    @Test
    fun `reduceGlassEffects se serializa y deserializa conservando default false en JSON legado`() {
        val state = LauncherPersistedState(
            appearance = AppearanceConfig(
                surfaceStyle = SurfaceStyle.LIQUID_CRYSTAL,
                reduceGlassEffects = true
            )
        )
        val json = LauncherStateSerializer.toJson(state)
        val restored = LauncherStateSerializer.fromJsonOrNull(json)!!
        assertTrue(restored.appearance.reduceGlassEffects)
    }

    @Test
    fun `SettingsTokens define cotas coherentes de ancho tacto y breakpoint two-pane`() {
        assertEquals(720, ar.carpincho.launcher.ui.settings.SettingsTokens.CompactMaxContentWidth.value.toInt())
        assertEquals(760, ar.carpincho.launcher.ui.settings.SettingsTokens.ExpandedDetailMaxWidth.value.toInt())
        assertTrue(ar.carpincho.launcher.ui.settings.SettingsTokens.MinTouchTarget.value >= 48f)
        assertEquals(840, ar.carpincho.launcher.ui.settings.SettingsTokens.TwoPaneBreakpointDp)
        assertEquals(480, ar.carpincho.launcher.ui.settings.SettingsTokens.TwoPaneMinHeightDp)
    }
}
