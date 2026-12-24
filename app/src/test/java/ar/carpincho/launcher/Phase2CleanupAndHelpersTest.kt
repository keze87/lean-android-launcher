/**
 * Qué hace: Pruebas TDD para los helpers compartidos extraídos en la Fase 2 (navegación direccional por teclado
 * y resolución unificada de drag-and-drop en HomeGridPage).
 * Cómo se usa: Ejecutar con ./gradlew testDebugUnitTest --tests "*Phase2CleanupAndHelpersTest".
 */
package ar.carpincho.launcher

import androidx.compose.ui.input.key.Key
import ar.carpincho.launcher.domain.model.GridItem
import ar.carpincho.launcher.ui.home.GridDropOutcome
import ar.carpincho.launcher.ui.home.GridNavDirection
import ar.carpincho.launcher.ui.home.resolveGridDirectionKey
import ar.carpincho.launcher.ui.home.resolveGridDropOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class Phase2CleanupAndHelpersTest {

    private fun appItem(id: String, col: Int, row: Int) = GridItem.AppItem(
        id = id,
        componentKey = "com.$id/.Main",
        packageName = "com.$id",
        col = col,
        row = row
    )

    private fun folderItem(id: String, col: Int, row: Int) = GridItem.FolderItem(
        id = id,
        name = "Folder $id",
        appKeys = listOf("com.x/.Main"),
        col = col,
        row = row
    )

    @Test
    fun `resolveGridDirectionKey mapea las cuatro flechas y devuelve null para otras teclas`() {
        assertEquals(GridNavDirection.UP, resolveGridDirectionKey(Key.DirectionUp))
        assertEquals(GridNavDirection.DOWN, resolveGridDirectionKey(Key.DirectionDown))
        assertEquals(GridNavDirection.LEFT, resolveGridDirectionKey(Key.DirectionLeft))
        assertEquals(GridNavDirection.RIGHT, resolveGridDirectionKey(Key.DirectionRight))
        assertNull(resolveGridDirectionKey(Key.Enter))
        assertNull(resolveGridDirectionKey(Key.Spacebar))
    }

    @Test
    fun `resolveGridDropOutcome devuelve None si destino es nulo o coincide con el origen`() {
        val a = appItem("a", 0, 0)
        assertEquals(GridDropOutcome.None, resolveGridDropOutcome(a, null, listOf(a)))
        assertEquals(GridDropOutcome.None, resolveGridDropOutcome(a, 0 to 0, listOf(a)))
    }

    @Test
    fun `resolveGridDropOutcome mete app en carpeta cuando suelta sobre FolderItem`() {
        val a = appItem("a", 0, 0)
        val folder = folderItem("f1", 1, 0)
        assertEquals(
            GridDropOutcome.DropIntoFolder("a", "f1"),
            resolveGridDropOutcome(a, 1 to 0, listOf(a, folder))
        )
    }

    @Test
    fun `resolveGridDropOutcome fusiona dos apps en carpeta`() {
        val a = appItem("a", 0, 0)
        val b = appItem("b", 1, 0)
        assertEquals(
            GridDropOutcome.MergeIntoFolder("a", "b"),
            resolveGridDropOutcome(a, 1 to 0, listOf(a, b))
        )
    }

    @Test
    fun `resolveGridDropOutcome mueve a celda libre o cuando el origen no es app`() {
        val a = appItem("a", 0, 0)
        val b = appItem("b", 1, 0)
        val folder = folderItem("f1", 0, 1)

        assertEquals(
            GridDropOutcome.MoveItem("a", 2, 3),
            resolveGridDropOutcome(a, 2 to 3, listOf(a, b))
        )
        assertEquals(
            GridDropOutcome.MoveItem("f1", 1, 0),
            resolveGridDropOutcome(folder, 1 to 0, listOf(folder, b))
        )
    }
}
