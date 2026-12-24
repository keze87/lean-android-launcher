// Qué hace: Pruebas unitarias TDD para NotificationBadgeAggregation y la preferencia showNotificationBadges en AppearanceConfig.
// Cómo se usa: ./gradlew testDebugUnitTest --tests "ar.carpincho.launcher.NotificationBadgesTest".
package ar.carpincho.launcher

import ar.carpincho.launcher.data.persistence.LauncherStateSerializer
import ar.carpincho.launcher.domain.model.AppearanceConfig
import ar.carpincho.launcher.domain.model.LauncherPersistedState
import ar.carpincho.launcher.domain.model.NotificationBadgeHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationBadgesTest {

    @Test
    fun `AppearanceConfig habilita showNotificationBadges por defecto y persiste en JSON`() {
        val defaults = AppearanceConfig()
        assertTrue(defaults.showNotificationBadges)

        val state = LauncherPersistedState(
            appearance = defaults.copy(showNotificationBadges = false)
        )
        val json = LauncherStateSerializer.toJson(state)
        val restored = LauncherStateSerializer.fromJsonOrNull(json)
        requireNotNull(restored)

        assertFalse(restored.appearance.showNotificationBadges)
    }

    @Test
    fun `NotificationBadgeHelper obtiene conteo por componentKey y suma carpetas sin duplicar paquetes`() {
        val counts = mapOf(
            "com.whatsapp" to 3,
            "org.telegram.messenger" to 2,
            "com.empty.app" to 0
        )

        assertEquals(3, NotificationBadgeHelper.countForComponentKey(counts, "com.whatsapp/.Main"))
        assertEquals(0, NotificationBadgeHelper.countForComponentKey(counts, "com.unknown/.Main"))
        assertEquals(
            5,
            NotificationBadgeHelper.countForFolder(
                counts,
                listOf("com.whatsapp/.Main", "com.whatsapp/.Second", "org.telegram.messenger/.Launch", "com.empty.app/.Main")
            )
        )
    }
}
