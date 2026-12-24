/**
 * Qué hace: Pruebas TDD para FolderEngine (crear carpetas, agregar/quitar/reordenar, renombrar, extraer y auto-limpieza).
 * Cómo se usa: Ejecutar con ./gradlew testDebugUnitTest.
 */
package ar.carpincho.launcher

import ar.carpincho.launcher.domain.grid.FolderEngine
import ar.carpincho.launcher.domain.model.DockItem
import ar.carpincho.launcher.domain.model.GridItem
import ar.carpincho.launcher.domain.model.HomePageModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderEngineTest {

    private fun app(id: String, col: Int, row: Int): GridItem.AppItem =
        GridItem.AppItem(id = id, componentKey = "pkg.$id/.Main", packageName = "pkg.$id", col = col, row = row)

    @Test
    fun `createFolderFromApps fusiona dos apps en una carpeta en la celda destino`() {
        val page = HomePageModel("p1", listOf(app("a1", 0, 0), app("a2", 2, 1)))
        val updated = FolderEngine.createFolderFromApps(page, sourceAppId = "a1", targetAppId = "a2", defaultName = "Social")
        assertNotNull(updated)
        assertEquals(1, updated!!.items.size)
        val folder = updated.items.first() as GridItem.FolderItem
        assertEquals(2, folder.col)
        assertEquals(1, folder.row)
        assertEquals("Social", folder.name)
        assertEquals(listOf("pkg.a2/.Main", "pkg.a1/.Main"), folder.appKeys)
    }

    @Test
    fun `agregar quitar reordenar y renombrar dentro de carpeta funciona y respeta autoDeleteEmpty`() {
        val folder = GridItem.FolderItem("f1", "Carpeta", listOf("k1", "k2"), col = 0, row = 0)
        val page = HomePageModel("p1", listOf(folder))

        val added = FolderEngine.addAppToFolder(page, "f1", "k3")
        assertEquals(listOf("k1", "k2", "k3"), (added.items.first() as GridItem.FolderItem).appKeys)

        val reordered = FolderEngine.reorderFolderApps(added, "f1", fromIndex = 2, toIndex = 0)
        assertEquals(listOf("k3", "k1", "k2"), (reordered.items.first() as GridItem.FolderItem).appKeys)

        val renamed = FolderEngine.renameFolder(reordered, "f1", "Juegos")
        assertEquals("Juegos", (renamed.items.first() as GridItem.FolderItem).name)

        // Quitar todas con autoDeleteEmpty = true elimina la carpeta
        val pOne = FolderEngine.removeAppFromFolder(renamed, "f1", "k3", autoDeleteEmpty = true)
        val pTwo = FolderEngine.removeAppFromFolder(pOne, "f1", "k1", autoDeleteEmpty = true)
        val pEmptyDeleted = FolderEngine.removeAppFromFolder(pTwo, "f1", "k2", autoDeleteEmpty = true)
        assertTrue(pEmptyDeleted.items.isEmpty())

        // Quitar todas con autoDeleteEmpty = false conserva la carpeta vacía
        val pEmptyKept = FolderEngine.removeAppFromFolder(pTwo, "f1", "k2", autoDeleteEmpty = false)
        assertEquals(1, pEmptyKept.items.size)
    }

    @Test
    fun `extractAppToPage y extractAppToDock mueven la app fuera de la carpeta`() {
        val folder = GridItem.FolderItem("f1", "Util", listOf("pkg.a/.Main", "pkg.b/.Main"), col = 0, row = 0)
        val page = HomePageModel("p1", listOf(folder))

        val toPage = FolderEngine.extractAppToPage(page, "f1", "pkg.b/.Main", cols = 4, rows = 4, autoDeleteEmpty = true)
        assertEquals(2, toPage.items.size)
        assertTrue(toPage.items.any { it is GridItem.AppItem && it.componentKey == "pkg.b/.Main" })

        val (afterDockPage, newDock) = FolderEngine.extractAppToDock(
            page = toPage,
            folderId = "f1",
            componentKey = "pkg.a/.Main",
            dockItems = emptyList(),
            maxDockSlots = 5,
            autoDeleteEmpty = true
        )
        // La carpeta quedó vacía y se borró automáticamente; queda solo pkg.b en la página
        assertEquals(1, afterDockPage.items.size)
        assertEquals(1, newDock.size)
        assertEquals("pkg.a/.Main", (newDock.first() as DockItem.DockApp).componentKey)
    }

    @Test
    fun `carpetas mantienen sus apps ordenadas alfabeticamente`() {
        val labels = mapOf(
            "pkg.z/.Main" to "zeta",
            "pkg.a/.Main" to "alfa",
            "pkg.m/.Main" to "mate"
        )
        val page = HomePageModel("p1", listOf(app("z", 0, 0), app("a", 1, 0)))
        val created = FolderEngine.createFolderFromApps(
            page = page,
            sourceAppId = "z",
            targetAppId = "a",
            defaultName = "Apps",
            labelLookup = { labels[it] ?: it }
        )!!
        val folder = created.items.first() as GridItem.FolderItem
        assertEquals(listOf("pkg.a/.Main", "pkg.z/.Main"), folder.appKeys)

        val added = FolderEngine.addAppToFolder(
            page = created,
            folderId = folder.id,
            componentKey = "pkg.m/.Main",
            labelLookup = { labels[it] ?: it }
        )
        val updatedFolder = added.items.first() as GridItem.FolderItem
        assertEquals(listOf("pkg.a/.Main", "pkg.m/.Main", "pkg.z/.Main"), updatedFolder.appKeys)
    }

    @Test
    fun `moveAppToFolderAcrossPages mueve una app de cualquier pagina a una carpeta existente`() {
        val folder = GridItem.FolderItem("f1", "Social", listOf("pkg.z/.Main"), col = 0, row = 0)
        val appM = app("m", 1, 0)
        val pages = listOf(
            HomePageModel("p1", listOf(folder)),
            HomePageModel("p2", listOf(appM))
        )
        val updated = FolderEngine.moveAppToFolderAcrossPages(
            pages = pages,
            sourcePageId = "p2",
            sourceAppId = "m",
            componentKey = appM.componentKey,
            targetPageId = "p1",
            targetFolderId = "f1",
            labelLookup = { it }
        )

        val updatedFolder = updated[0].items.first() as GridItem.FolderItem
        assertEquals(listOf("pkg.m/.Main", "pkg.z/.Main"), updatedFolder.appKeys)
        assertTrue("La app origen debe quitarse de p2", updated[1].items.isEmpty())
    }

    @Test
    fun `createFolderFromApps y createFolderFromContext aplican nombre elegido o fallback Carpeta`() {
        val page = HomePageModel("p1", listOf(app("a", 0, 0), app("b", 1, 0)))

        val merged = FolderEngine.createFolderFromApps(page, "a", "b", defaultName = "  Fichines  ")!!
        val mergedFolder = merged.items.first() as GridItem.FolderItem
        assertEquals("Fichines", mergedFolder.name)

        val wrappedBlank = FolderEngine.createFolderFromContext(page, "a", name = "   ")!!
        val wrappedFolder = wrappedBlank.items.filterIsInstance<GridItem.FolderItem>().first()
        assertEquals("Carpeta", wrappedFolder.name)
    }

    @Test
    fun `carpetas normalizan acentos al ordenar apps internas`() {
        val labels = mapOf(
            "pkg.z/.Main" to "Zeta",
            "pkg.a/.Main" to "Árbol",
            "pkg.e/.Main" to "Ética"
        )
        val page = HomePageModel("p1", listOf(app("z", 0, 0), app("a", 1, 0)))
        val created = FolderEngine.createFolderFromApps(
            page = page,
            sourceAppId = "z",
            targetAppId = "a",
            defaultName = "Apps",
            labelLookup = { labels[it] ?: it }
        )!!
        val folder = created.items.first() as GridItem.FolderItem
        val added = FolderEngine.addAppToFolder(
            page = created,
            folderId = folder.id,
            componentKey = "pkg.e/.Main",
            labelLookup = { labels[it] ?: it }
        )
        val updatedFolder = added.items.first() as GridItem.FolderItem
        assertEquals(listOf("pkg.a/.Main", "pkg.e/.Main", "pkg.z/.Main"), updatedFolder.appKeys)
    }
}
