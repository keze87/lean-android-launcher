// Qué hace: Pruebas unitarias TDD para el modo portada de carpetas con app seleccionable.
// Cómo se usa: ./gradlew testDebugUnitTest --tests "ar.carpincho.launcher.FolderCoverModeTest".
package ar.carpincho.launcher

import ar.carpincho.launcher.data.persistence.LauncherStateSerializer
import ar.carpincho.launcher.domain.model.DockItem
import ar.carpincho.launcher.domain.model.GridItem
import ar.carpincho.launcher.domain.model.HomePageModel
import ar.carpincho.launcher.domain.model.LauncherPersistedState
import ar.carpincho.launcher.domain.model.resolveEffectiveCoverAppKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FolderCoverModeTest {

    @Test
    fun `resolveEffectiveCoverAppKey devuelve la app elegida solo si sigue en la carpeta`() {
        val apps = listOf("com.a/.Main", "com.b/.Main", "com.c/.Main")

        assertNull(resolveEffectiveCoverAppKey(apps, null))
        assertEquals("com.b/.Main", resolveEffectiveCoverAppKey(apps, "com.b/.Main"))
        assertNull(resolveEffectiveCoverAppKey(apps, "com.removed/.Main"))
        assertNull(resolveEffectiveCoverAppKey(emptyList(), "com.b/.Main"))
    }

    @Test
    fun `LauncherStateSerializer persiste y restaura coverAppKey en FolderItem y DockFolder`() {
        val folder = GridItem.FolderItem(
            id = "f-1",
            name = "Social",
            appKeys = listOf("com.a/.Main", "com.b/.Main"),
            col = 0,
            row = 0,
            coverAppKey = "com.b/.Main"
        )
        val dockFolder = DockItem.DockFolder(
            id = "df-1",
            name = "Tools",
            appKeys = listOf("com.x/.Main", "com.y/.Main"),
            coverAppKey = "com.y/.Main"
        )
        val state = LauncherPersistedState(
            pages = listOf(HomePageModel(id = "page-1", items = listOf(folder))),
            dockItems = listOf(dockFolder)
        )

        val json = LauncherStateSerializer.toJson(state)
        val restored = LauncherStateSerializer.fromJsonOrNull(json)
        requireNotNull(restored)

        val restoredFolder = restored.pages.first().items.first() as GridItem.FolderItem
        val restoredDockFolder = restored.dockItems.first() as DockItem.DockFolder

        assertEquals("com.b/.Main", restoredFolder.coverAppKey)
        assertEquals("com.y/.Main", restoredDockFolder.coverAppKey)
    }
}
