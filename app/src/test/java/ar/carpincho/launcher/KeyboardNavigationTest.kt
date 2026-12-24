/**
 * Qué hace: Pruebas TDD para apertura automática del buscador con teclado físico y navegación por dirección en carpetas.
 * Cómo se usa: Ejecutar con ./gradlew testDebugUnitTest.
 */
package ar.carpincho.launcher

import android.view.KeyEvent
import ar.carpincho.launcher.ui.components.FolderNavDirection
import ar.carpincho.launcher.ui.components.nextFolderGridIndex
import ar.carpincho.launcher.ui.search.computeAppSearchGridColumns
import ar.carpincho.launcher.ui.search.shouldInterceptSearchDirectionKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KeyboardNavigationTest {

    @Test
    fun `extractSearchTriggerChar detecta caracteres imprimibles sin modificadores en ACTION_DOWN`() {
        assertEquals(
            'g',
            extractSearchTriggerChar(
                action = KeyEvent.ACTION_DOWN,
                unicodeChar = 'g'.code,
                isCtrlPressed = false,
                isAltPressed = false,
                isMetaPressed = false,
                isSystem = false
            )
        )
        assertEquals(
            '2',
            extractSearchTriggerChar(
                action = KeyEvent.ACTION_DOWN,
                unicodeChar = '2'.code,
                isCtrlPressed = false,
                isAltPressed = false,
                isMetaPressed = false,
                isSystem = false
            )
        )
        assertNull(
            extractSearchTriggerChar(
                action = KeyEvent.ACTION_UP,
                unicodeChar = 'g'.code,
                isCtrlPressed = false,
                isAltPressed = false,
                isMetaPressed = false,
                isSystem = false
            )
        )
        assertNull(
            extractSearchTriggerChar(
                action = KeyEvent.ACTION_DOWN,
                unicodeChar = 0,
                isCtrlPressed = false,
                isAltPressed = false,
                isMetaPressed = false,
                isSystem = false
            )
        )
        assertNull(
            extractSearchTriggerChar(
                action = KeyEvent.ACTION_DOWN,
                unicodeChar = ' '.code,
                isCtrlPressed = false,
                isAltPressed = false,
                isMetaPressed = false,
                isSystem = false
            )
        )
        assertNull(
            extractSearchTriggerChar(
                action = KeyEvent.ACTION_DOWN,
                unicodeChar = 'f'.code,
                isCtrlPressed = true,
                isAltPressed = false,
                isMetaPressed = false,
                isSystem = false
            )
        )
        assertNull(
            extractSearchTriggerChar(
                action = KeyEvent.ACTION_DOWN,
                unicodeChar = 'f'.code,
                isCtrlPressed = false,
                isAltPressed = false,
                isMetaPressed = false,
                isSystem = true
            )
        )
    }

    @Test
    fun `nextFolderGridIndex navega por filas y columnas dentro de una carpeta`() {
        // Grilla de 3 columnas con 7 elementos (indices 0..6)
        assertEquals(0, nextFolderGridIndex(-1, itemCount = 7, columns = 3, FolderNavDirection.RIGHT))
        assertEquals(0, nextFolderGridIndex(-1, itemCount = 7, columns = 3, FolderNavDirection.DOWN))

        assertEquals(1, nextFolderGridIndex(0, itemCount = 7, columns = 3, FolderNavDirection.RIGHT))
        assertEquals(3, nextFolderGridIndex(0, itemCount = 7, columns = 3, FolderNavDirection.DOWN))
        assertEquals(0, nextFolderGridIndex(0, itemCount = 7, columns = 3, FolderNavDirection.LEFT))
        assertEquals(0, nextFolderGridIndex(0, itemCount = 7, columns = 3, FolderNavDirection.UP))

        assertEquals(5, nextFolderGridIndex(2, itemCount = 7, columns = 3, FolderNavDirection.DOWN))
        assertEquals(2, nextFolderGridIndex(5, itemCount = 7, columns = 3, FolderNavDirection.UP))
        // Desde 5 hacia abajo no existe indice 8 (max 6), se queda en 5
        assertEquals(5, nextFolderGridIndex(5, itemCount = 7, columns = 3, FolderNavDirection.DOWN))
        assertEquals(6, nextFolderGridIndex(5, itemCount = 7, columns = 3, FolderNavDirection.RIGHT))

        // Carpeta vacia
        assertEquals(-1, nextFolderGridIndex(-1, itemCount = 0, columns = 3, FolderNavDirection.DOWN))
    }

    @Test
    fun `shouldInterceptSearchDirectionKey no roba Left ni Right al cursor cuando focusedIndex es -1`() {
        assertEquals(false, shouldInterceptSearchDirectionKey(isHorizontalArrow = true, focusedIndex = -1))
        assertEquals(true, shouldInterceptSearchDirectionKey(isHorizontalArrow = true, focusedIndex = 0))
        assertEquals(true, shouldInterceptSearchDirectionKey(isHorizontalArrow = true, focusedIndex = 3))
        assertEquals(true, shouldInterceptSearchDirectionKey(isHorizontalArrow = false, focusedIndex = -1))
    }

    @Test
    fun `computeAppSearchGridColumns calcula columnas reales considerando espaciado de 12dp`() {
        assertEquals(1, computeAppSearchGridColumns(availableWidthDp = 80f, minCellWidthDp = 116))
        assertEquals(3, computeAppSearchGridColumns(availableWidthDp = 390f, minCellWidthDp = 116))
        assertEquals(6, computeAppSearchGridColumns(availableWidthDp = 860f, minCellWidthDp = 116))
    }

    @Test
    fun `nextSearchGridIndex vuelve a -1 al presionar UP desde la fila 0`() {
        assertEquals(-1, ar.carpincho.launcher.ui.search.nextSearchGridIndex(0, itemCount = 10, columns = 4, FolderNavDirection.UP))
        assertEquals(-1, ar.carpincho.launcher.ui.search.nextSearchGridIndex(3, itemCount = 10, columns = 4, FolderNavDirection.UP))
        assertEquals(1, ar.carpincho.launcher.ui.search.nextSearchGridIndex(5, itemCount = 10, columns = 4, FolderNavDirection.UP))
        assertEquals(0, ar.carpincho.launcher.ui.search.nextSearchGridIndex(-1, itemCount = 10, columns = 4, FolderNavDirection.DOWN))
    }

    @Test
    fun `findNextGridItemIndex navega espacialmente en grillas dispersas`() {
        val items = listOf(
            ar.carpincho.launcher.domain.model.GridItem.AppItem("a", "pkg.a/.Main", "A", col = 0, row = 0),
            ar.carpincho.launcher.domain.model.GridItem.AppItem("b", "pkg.b/.Main", "B", col = 2, row = 0),
            ar.carpincho.launcher.domain.model.GridItem.FolderItem("f", "F", listOf("pkg.c/.Main"), col = 0, row = 2)
        )
        assertEquals(1, ar.carpincho.launcher.ui.home.findNextGridItemIndex(items, "a", ar.carpincho.launcher.ui.home.GridNavDirection.RIGHT))
        assertEquals(2, ar.carpincho.launcher.ui.home.findNextGridItemIndex(items, "a", ar.carpincho.launcher.ui.home.GridNavDirection.DOWN))
        assertEquals(0, ar.carpincho.launcher.ui.home.findNextGridItemIndex(items, "b", ar.carpincho.launcher.ui.home.GridNavDirection.LEFT))
        assertEquals(0, ar.carpincho.launcher.ui.home.findNextGridItemIndex(items, "f", ar.carpincho.launcher.ui.home.GridNavDirection.UP))
    }

    @Test
    fun `findNextGridItemIndex navega incluyendo widgets integrados y nativos`() {
        val items = listOf(
            ar.carpincho.launcher.domain.model.GridItem.WeatherClockWidgetItem("w-weather", col = 0, row = 0, colSpan = 4, rowSpan = 2),
            ar.carpincho.launcher.domain.model.GridItem.AppItem("a1", "pkg.a/.Main", "A", col = 4, row = 0),
            ar.carpincho.launcher.domain.model.GridItem.NativeWidgetItem("w-native", appWidgetId = 10, providerComponent = "pkg.w/.Widget", col = 0, row = 2, colSpan = 2, rowSpan = 1)
        )
        assertEquals(1, ar.carpincho.launcher.ui.home.findNextGridItemIndex(items, "w-weather", ar.carpincho.launcher.ui.home.GridNavDirection.RIGHT))
        assertEquals(2, ar.carpincho.launcher.ui.home.findNextGridItemIndex(items, "w-weather", ar.carpincho.launcher.ui.home.GridNavDirection.DOWN))
        assertEquals(0, ar.carpincho.launcher.ui.home.findNextGridItemIndex(items, "a1", ar.carpincho.launcher.ui.home.GridNavDirection.LEFT))
        assertEquals(0, ar.carpincho.launcher.ui.home.findNextGridItemIndex(items, "w-native", ar.carpincho.launcher.ui.home.GridNavDirection.UP))
    }

    @Test
    fun `findNextGridItemIndex usa centros de bounding box alrededor de widgets multicelda`() {
        // Widget 4x2 en col 0..3, row 0..1 (centro en x=2.0, y=1.0)
        // App a1 en col 2, row 2 (centro x=2.5, y=2.5) y app b1 en col 0, row 2 (centro x=0.5, y=2.5)
        // Desde a1 hacia UP debe elegir el widget (centro x=2.0, y=1.0), no quedar bloqueado
        val items = listOf(
            ar.carpincho.launcher.domain.model.GridItem.WeatherClockWidgetItem("w", col = 0, row = 0, colSpan = 4, rowSpan = 2),
            ar.carpincho.launcher.domain.model.GridItem.AppItem("b1", "pkg.b/.Main", "B", col = 0, row = 2),
            ar.carpincho.launcher.domain.model.GridItem.AppItem("a1", "pkg.a/.Main", "A", col = 2, row = 2)
        )
        assertEquals(0, ar.carpincho.launcher.ui.home.findNextGridItemIndex(items, "a1", ar.carpincho.launcher.ui.home.GridNavDirection.UP))
        // Desde w hacia DOWN con centro x=2.0 debe preferir a1 (centro x=2.5, dist 0.5) sobre b1 (centro x=0.5, dist 1.5)
        assertEquals(2, ar.carpincho.launcher.ui.home.findNextGridItemIndex(items, "w", ar.carpincho.launcher.ui.home.GridNavDirection.DOWN))
    }

    @Test
    fun `resolveMouseWheelPageDelta e isSearchShortcut mapean rueda horizontal y Ctrl+F`() {
        assertEquals(1, ar.carpincho.launcher.ui.home.resolveMouseWheelPageDelta(scrollDeltaX = 1.2f, scrollDeltaY = 0f))
        assertEquals(-1, ar.carpincho.launcher.ui.home.resolveMouseWheelPageDelta(scrollDeltaX = -1.2f, scrollDeltaY = 0f))
        assertEquals(0, ar.carpincho.launcher.ui.home.resolveMouseWheelPageDelta(scrollDeltaX = 0f, scrollDeltaY = 1.0f))

        assertEquals(
            true,
            ar.carpincho.launcher.ui.home.isSearchShortcut(
                key = androidx.compose.ui.input.key.Key.F,
                isCtrlPressed = true
            )
        )
        assertEquals(
            false,
            ar.carpincho.launcher.ui.home.isSearchShortcut(
                key = androidx.compose.ui.input.key.Key.F,
                isCtrlPressed = false
            )
        )
    }
}
