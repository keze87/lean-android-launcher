// Qué hace: Pruebas unitarias TDD para NotificationBadgeAggregation y la preferencia showNotificationBadges en AppearanceConfig.
// Cómo se usa: ./gradlew testDebugUnitTest --tests "ar.carpincho.launcher.NotificationBadgesTest".
package ar.carpincho.launcher

import ar.carpincho.launcher.data.notifications.NotificationBadgeStore
import ar.carpincho.launcher.data.persistence.LauncherStateSerializer
import ar.carpincho.launcher.domain.model.AppearanceConfig
import ar.carpincho.launcher.domain.model.LauncherPersistedState
import ar.carpincho.launcher.domain.model.NotificationBadgeHelper
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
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

    @Test
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun `NotificationBadgeStore emite solo cuando cambia el conteo del paquete o carpeta observada`() = runTest {
        NotificationBadgeStore.clear()
        val appEmissions = mutableListOf<Int>()
        val folderEmissions = mutableListOf<Int>()

        val job1 = launch(UnconfinedTestDispatcher(testScheduler)) {
            NotificationBadgeStore.countFlowForComponentKey("com.whatsapp/.Main")
                .take(3)
                .toList(appEmissions)
        }
        val job2 = launch(UnconfinedTestDispatcher(testScheduler)) {
            NotificationBadgeStore.countFlowForFolder(listOf("com.whatsapp/.Main", "org.telegram.messenger/.Main"))
                .take(3)
                .toList(folderEmissions)
        }

        // Evento de paquete ajeno -> NO debe emitir para WhatsApp ni para la carpeta
        NotificationBadgeStore.update(mapOf("com.other.app" to 4))
        // Evento relevante para WhatsApp
        NotificationBadgeStore.update(mapOf("com.other.app" to 4, "com.whatsapp" to 2))
        // Otro evento ajeno -> NO debe emitir
        NotificationBadgeStore.update(mapOf("com.other.app" to 9, "com.whatsapp" to 2))
        // Evento relevante para Telegram (solo carpeta) + WhatsApp limpia
        NotificationBadgeStore.update(mapOf("org.telegram.messenger" to 1))

        job1.join()
        job2.join()

        assertEquals(listOf(0, 2, 0), appEmissions)
        assertEquals(listOf(0, 2, 1), folderEmissions)
        NotificationBadgeStore.clear()
    }
}
