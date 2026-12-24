/**
 * Qué hace: Pruebas TDD para descubrimiento/ordenamiento de apps en AppRepository y modelo AppShortcutItem (E2, E11).
 * Cómo se usa: Ejecutar con ./gradlew testDebugUnitTest.
 */
package ar.carpincho.launcher

import ar.carpincho.launcher.data.apps.AppRepository
import ar.carpincho.launcher.data.apps.PackageCallbackEvent
import ar.carpincho.launcher.data.apps.RawActivityEntry
import ar.carpincho.launcher.domain.model.AppShortcutItem
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppRepositoryTest {

    @Test
    fun `buildAppsFromActivities filtra launcher propio deshabilitadas deduplica y ordena es-AR`() {
        val entries = listOf(
            RawActivityEntry("ar.carpincho.launcher", "ar.carpincho.launcher.MainActivity", "Carpincho", enabled = true),
            RawActivityEntry("com.zeta", "com.zeta.Main", "Zeta", enabled = true),
            RawActivityEntry("com.disabled", "com.disabled.Main", "Disabled", enabled = false),
            RawActivityEntry("com.arana", "com.arana.Main", "Árbol", enabled = true),
            RawActivityEntry("com.arana", "com.arana.Main", "Árbol duplicado", enabled = true),
            RawActivityEntry("com.billetera", "com.billetera.Main", "Billetera", enabled = true)
        )

        val apps = AppRepository.buildAppsFromActivities(entries, selfPackage = "ar.carpincho.launcher")

        assertEquals(listOf("Árbol", "Billetera", "Zeta"), apps.map { it.label })
        assertEquals("arbol", apps.first().normalizedLabel)
        assertFalse(apps.any { it.packageName == "ar.carpincho.launcher" })
        assertFalse(apps.any { it.packageName == "com.disabled" })
    }

    @Test
    fun `buildAppsFromActivities respeta el Locale provisto para ordenar`() {
        val entries = listOf(
            RawActivityEntry("com.nube", "com.nube.Main", "Nube", enabled = true),
            RawActivityEntry("com.nandu", "com.nandu.Main", "Ñandú", enabled = true)
        )

        val spanish = AppRepository.buildAppsFromActivities(
            entries = entries,
            selfPackage = "ar.carpincho.launcher",
            locale = java.util.Locale.forLanguageTag("es-AR")
        )
        assertEquals(listOf("Nube", "Ñandú"), spanish.map { it.label })

        val english = AppRepository.buildAppsFromActivities(
            entries = entries,
            selfPackage = "ar.carpincho.launcher",
            locale = java.util.Locale.US
        )
        assertEquals(listOf("Ñandú", "Nube"), english.map { it.label })
    }

    @Test
    fun `AppShortcutItem prioriza shortLabel legible y fallback a id`() {
        val shortcut = AppShortcutItem(
            id = "compose_msg",
            packageName = "com.chat",
            shortLabel = "Nuevo mensaje",
            longLabel = "Escribir un nuevo mensaje"
        )
        assertEquals("Nuevo mensaje", shortcut.displayLabel)

        val blankShort = shortcut.copy(shortLabel = "", longLabel = "Abrir chat")
        assertEquals("Abrir chat", blankShort.displayLabel)

        val bothBlank = shortcut.copy(shortLabel = "", longLabel = "")
        assertEquals("compose_msg", bothBlank.displayLabel)
    }

    @Test
    fun `shortcutsChanged no dispara refresco completo de apps instaladas`() {
        assertFalse(AppRepository.shouldRefreshAppsOnEvent(PackageCallbackEvent.SHORTCUTS_CHANGED))
        org.junit.Assert.assertTrue(AppRepository.shouldRefreshAppsOnEvent(PackageCallbackEvent.PACKAGE_ADDED))
        org.junit.Assert.assertTrue(AppRepository.shouldRefreshAppsOnEvent(PackageCallbackEvent.PACKAGE_REMOVED))
        org.junit.Assert.assertTrue(AppRepository.shouldRefreshAppsOnEvent(PackageCallbackEvent.PACKAGE_CHANGED))
        org.junit.Assert.assertTrue(AppRepository.shouldRefreshAppsOnEvent(PackageCallbackEvent.PACKAGES_SUSPENDED))
    }

    @Test
    fun `getPackageUpdateTimeCached consulta una sola vez por paquete aunque tenga multiples actividades`() {
        val cache = HashMap<String, Long>()
        var calls = 0
        val loader: (String) -> Long = { pkg ->
            calls++
            if (pkg == "com.suite") 1234L else 5678L
        }

        assertEquals(1234L, AppRepository.getCachedUpdateTime("com.suite", cache, loader))
        assertEquals(1234L, AppRepository.getCachedUpdateTime("com.suite", cache, loader))
        assertEquals(1234L, AppRepository.getCachedUpdateTime("com.suite", cache, loader))
        assertEquals(5678L, AppRepository.getCachedUpdateTime("com.other", cache, loader))
        assertEquals(2, calls)
    }

    @Test
    fun `extractAffectedPackages conserva todos los paquetes validos sin duplicados ni blancos`() {
        val extracted = AppRepository.extractAffectedPackages(
            arrayOf("com.alpha", "  com.beta ", "", "com.alpha", "   ", "com.gamma")
        )
        assertEquals(listOf("com.alpha", "com.beta", "com.gamma"), extracted)
        assertEquals(emptyList<String>(), AppRepository.extractAffectedPackages(null))
    }

    @Test
    fun `isCurrentUserCallback ignora callbacks de otros perfiles de usuario`() {
        assertTrue(AppRepository.isCurrentUserCallback(user = null, myUser = "owner"))
        assertTrue(AppRepository.isCurrentUserCallback(user = "owner", myUser = "owner"))
        assertFalse(AppRepository.isCurrentUserCallback(user = "work-profile", myUser = "owner"))
    }

    @Test
    fun `loadAppShortcutsWithCache no cachea lista vacia cuando getShortcuts lanza excepcion`() = runTest {
        AppRepository.invalidateShortcutsCache("com.fail.once")
        var attempts = 0
        val first = AppRepository.loadAppShortcutsWithCache("com.fail.once") {
            attempts++
            throw IllegalStateException("IPC transitorio caído")
        }
        assertEquals(emptyList<AppShortcutItem>(), first)

        val expected = listOf(AppShortcutItem("s1", "com.fail.once", "Abrir", "Abrir chat"))
        val second = AppRepository.loadAppShortcutsWithCache("com.fail.once") {
            attempts++
            expected
        }
        assertEquals(expected, second)
        assertEquals(2, attempts)

        // Si tuvo éxito, la tercera llamada debe salir de caché sin volver a consultar
        val third = AppRepository.loadAppShortcutsWithCache("com.fail.once") {
            attempts++
            emptyList()
        }
        assertEquals(expected, third)
        assertEquals(2, attempts)
        AppRepository.invalidateShortcutsCache("com.fail.once")
    }

    @Test
    fun `resolveComponentParts parsea package y clase validos y rechaza claves incompletas`() {
        val comp = AppRepository.resolveComponentParts("com.example/.MainActivity")
        assertEquals("com.example" to ".MainActivity", comp)

        org.junit.Assert.assertNull(AppRepository.resolveComponentParts("com.example"))
        org.junit.Assert.assertNull(AppRepository.resolveComponentParts("com.example/"))
        org.junit.Assert.assertNull(AppRepository.resolveComponentParts("/.MainActivity"))
    }
}
