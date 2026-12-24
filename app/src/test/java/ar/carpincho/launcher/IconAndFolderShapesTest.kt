// Qué hace: Pruebas unitarias TDD para nuevas formas de ícono (HEXAGON, PILL, COOKIE) y folderIconShape separado.
// Cómo se usa: ./gradlew testDebugUnitTest --tests "ar.carpincho.launcher.IconAndFolderShapesTest".
package ar.carpincho.launcher

import ar.carpincho.launcher.data.persistence.LauncherStateSerializer
import ar.carpincho.launcher.domain.model.AppearanceConfig
import ar.carpincho.launcher.domain.model.IconShape
import ar.carpincho.launcher.domain.model.LauncherPersistedState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IconAndFolderShapesTest {

    @Test
    fun `IconShape incluye formas curadas y paths SVG no vacios`() {
        val entries = IconShape.entries
        assertTrue(entries.size >= 24)
        entries.forEach { shape ->
            val svg = ar.carpincho.launcher.domain.model.IconShapePaths.svgPathFor(shape)
            assertTrue("Path vacío para $shape", svg.isNotBlank())
        }
    }

    @Test
    fun `AppearanceConfig hereda iconShape cuando folderIconShape es null y persiste valor distinto`() {
        val inherited = AppearanceConfig(iconShape = IconShape.CIRCLE)
        assertNull(inherited.folderIconShape)
        assertEquals(IconShape.CIRCLE, inherited.effectiveFolderIconShape())

        val custom = AppearanceConfig(iconShape = IconShape.CIRCLE, folderIconShape = IconShape.HEXAGON)
        assertEquals(IconShape.HEXAGON, custom.effectiveFolderIconShape())

        val json = LauncherStateSerializer.toJson(LauncherPersistedState(appearance = custom))
        val restored = LauncherStateSerializer.fromJsonOrNull(json)
        requireNotNull(restored)

        assertEquals(IconShape.CIRCLE, restored.appearance.iconShape)
        assertEquals(IconShape.HEXAGON, restored.appearance.folderIconShape)
    }
}
