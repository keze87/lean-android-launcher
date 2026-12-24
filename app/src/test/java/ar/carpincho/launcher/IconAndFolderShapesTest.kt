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
    fun `IconShape incluye formas curadas HEXAGON, PILL y COOKIE`() {
        val names = IconShape.entries.map { it.name }.toSet()
        assertTrue(
            names.containsAll(
                listOf(
                    "CIRCLE", "SQUIRCLE", "ROUNDED_SQUARE", "TEARDROP",
                    "HEXAGON", "PILL", "COOKIE",
                    "DIAMOND", "PENTAGON", "OCTAGON", "HEART", "CLOVER", "ARCH"
                )
            )
        )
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
