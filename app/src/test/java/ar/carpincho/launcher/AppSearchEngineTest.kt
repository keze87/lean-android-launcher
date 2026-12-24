/**
 * Qué hace: Pruebas TDD para AppSearchEngine (normalización de acentos, ranking, ocultas y recientes).
 * Cómo se usa: Ejecutar con ./gradlew testDebugUnitTest.
 */
package ar.carpincho.launcher

import ar.carpincho.launcher.domain.model.InstalledApp
import ar.carpincho.launcher.domain.search.AppSearchEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class AppSearchEngineTest {

    private fun app(pkg: String, label: String) = InstalledApp(
        componentKey = "$pkg/.Main",
        packageName = pkg,
        className = ".Main",
        label = label,
        normalizedLabel = AppSearchEngine.normalizeText(label)
    )

    private val apps = listOf(
        app("com.musica", "Música"),
        app("com.camara", "Cámara"),
        app("com.mi.calc", "Mi Calculadora"),
        app("com.oculto", "Bóveda Oculta")
    )

    @Test
    fun `busqueda ignora mayusculas acentos y excluye apps ocultas`() {
        val hidden = setOf("com.oculto")

        val musicRes = AppSearchEngine.search("musica", apps, hidden, emptyList())
        assertEquals(listOf("com.musica"), musicRes.map { it.packageName })

        val camRes = AppSearchEngine.search("CAMARA", apps, hidden, emptyList())
        assertEquals(listOf("com.camara"), camRes.map { it.packageName })

        val hiddenRes = AppSearchEngine.search("boveda", apps, hidden, emptyList())
        assertFalse(hiddenRes.any { it.packageName == "com.oculto" })
    }

    @Test
    fun `consulta vacia devuelve recientes excluyendo ocultas`() {
        val hidden = setOf("com.oculto")
        val recents = listOf("com.oculto/.Main", "com.camara/.Main", "com.musica/.Main")

        val res = AppSearchEngine.search("", apps, hidden, recents)
        assertEquals(listOf("com.camara", "com.musica"), res.map { it.packageName })
    }

    @Test
    fun `SearchCatalogKey cambia aunque se intercambie el mismo numero de paquetes ocultos`() {
        val k1 = ar.carpincho.launcher.ui.search.SearchCatalogKey(
            catalogVersion = 42L,
            hiddenPackages = setOf("com.a")
        )
        val k2 = ar.carpincho.launcher.ui.search.SearchCatalogKey(
            catalogVersion = 42L,
            hiddenPackages = setOf("com.b")
        )
        org.junit.Assert.assertNotEquals(k1, k2)
    }
}
