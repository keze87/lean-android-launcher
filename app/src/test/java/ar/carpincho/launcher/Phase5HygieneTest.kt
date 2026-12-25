/**
 * Qué hace: Pruebas TDD de higiene de la Fase 5 (conversión compartida DockFolder -> GridItem.FolderItem
 * conservando coverAppKey para que click y teclado se comporten igual).
 * Cómo se usa: ./gradlew testDebugUnitTest --tests "ar.carpincho.launcher.Phase5HygieneTest".
 */
package ar.carpincho.launcher

import ar.carpincho.launcher.domain.model.DockItem
import ar.carpincho.launcher.domain.model.toFolderItem
import org.junit.Assert.assertEquals
import org.junit.Test

class Phase5HygieneTest {

    @Test
    fun `DockFolder toFolderItem conserva id, nombre, appKeys y coverAppKey`() {
        val dockFolder = DockItem.DockFolder(
            id = "df-1",
            name = "Laburo",
            appKeys = listOf("pkg.a/.A", "pkg.b/.B"),
            coverAppKey = "pkg.b/.B"
        )
        val item = dockFolder.toFolderItem()
        assertEquals("df-1", item.id)
        assertEquals("Laburo", item.name)
        assertEquals(listOf("pkg.a/.A", "pkg.b/.B"), item.appKeys)
        assertEquals(0, item.col)
        assertEquals(0, item.row)
        assertEquals("pkg.b/.B", item.coverAppKey)
    }
}
