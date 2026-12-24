/**
 * Qué hace: Pruebas TDD para invariantes estructurales de dominio, sanitización al deserializar/importar y limpieza de capas.
 * Cómo se usa: Ejecutar con ./gradlew testDebugUnitTest.
 */
package ar.carpincho.launcher

import ar.carpincho.launcher.data.persistence.LauncherStateSerializer
import ar.carpincho.launcher.domain.grid.GridEngine
import ar.carpincho.launcher.domain.model.DockConfig
import ar.carpincho.launcher.domain.model.DockItem
import ar.carpincho.launcher.domain.model.GridConfig
import ar.carpincho.launcher.domain.model.GridItem
import ar.carpincho.launcher.domain.model.HomePageModel
import ar.carpincho.launcher.domain.model.InstalledApp
import ar.carpincho.launcher.domain.model.LauncherPersistedState
import ar.carpincho.launcher.domain.model.LayoutProfile
import ar.carpincho.launcher.domain.model.PageDeletionPolicy
import ar.carpincho.launcher.domain.model.WeatherState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DomainInvariantsTest {

    @Test
    fun `sanitizeStateInvariants elimina duplicados de ids apps widgets y superposiciones conservando layout valido`() {
        val dupApp1 = GridItem.AppItem("dup-id", "com.a/.Main", "com.a", col = 0, row = 0)
        val dupApp2 = GridItem.AppItem("dup-id", "com.a/.Main", "com.a", col = 0, row = 0) // mismo id, misma app y colisión
        val overlapApp = GridItem.AppItem("app-b", "com.b/.Main", "com.b", col = 0, row = 0) // colisiona en (0,0)
        val validFolder = GridItem.FolderItem(
            id = "folder-1",
            name = "Juegos",
            appKeys = listOf("com.a/.Main", "com.g1/.Main", "com.g1/.Main"), // com.a ya está suelta, com.g1 duplicada
            col = 1,
            row = 0
        )
        val dupWidget1 = GridItem.NativeWidgetItem(
            id = "w1",
            appWidgetId = 77,
            providerComponent = "com.w/.Provider",
            col = 0,
            row = 1,
            colSpan = 2,
            rowSpan = 2,
            minColSpan = 1,
            minRowSpan = 1,
            maxColSpan = 4,
            maxRowSpan = 4
        )
        val dupWidget2 = GridItem.NativeWidgetItem(
            id = "w2",
            appWidgetId = 77, // appWidgetId duplicado
            providerComponent = "com.w/.Provider",
            col = 2,
            row = 1,
            colSpan = 2,
            rowSpan = 1
        )
        val brokenWidget = GridItem.NativeWidgetItem(
            id = "w-broken",
            appWidgetId = 88,
            providerComponent = "", // provider inválido vacío
            col = 0,
            row = 3,
            colSpan = 2,
            rowSpan = 1
        )

        val raw = LauncherPersistedState(
            pages = listOf(
                HomePageModel("p1", listOf(dupApp1, dupApp2, overlapApp, validFolder, dupWidget1, dupWidget2, brokenWidget)),
                HomePageModel("p1", emptyList()) // pageId duplicado
            ),
            dockItems = listOf(
                DockItem.DockApp("d1", "com.dock/.Main", "com.dock"),
                DockItem.DockApp("d1", "com.dock2/.Main", "com.dock2"), // dockId duplicado
                DockItem.DockFolder("df1", "Chat", listOf("com.dock/.Main", "com.g1/.Main", "com.chat/.Main"))
            ),
            dockConfigsByProfile = mapOf(LayoutProfile.COMPACT_PORTRAIT to DockConfig(maxSlots = 5))
        )

        val clean = GridEngine.sanitizeStateInvariants(raw)

        // IDs de páginas únicos
        assertEquals(clean.pages.map { it.id }.distinct().size, clean.pages.size)

        // IDs de ítems únicos en todas las páginas
        val allPageItems = clean.pages.flatMap { it.items }
        assertEquals(allPageItems.map { it.id }.distinct().size, allPageItems.size)

        // IDs del dock únicos
        assertEquals(clean.dockItems.map { it.id }.distinct().size, clean.dockItems.size)

        // Widget roto y widget con appWidgetId duplicado eliminados
        val widgets = allPageItems.filterIsInstance<GridItem.NativeWidgetItem>()
        assertEquals(listOf(77), widgets.map { it.appWidgetId })

        // Ninguna app duplicada entre páginas, carpetas y dock
        val allPlacedApps = buildList {
            allPageItems.forEach { item ->
                when (item) {
                    is GridItem.AppItem -> add(item.componentKey)
                    is GridItem.FolderItem -> addAll(item.appKeys)
                    else -> Unit
                }
            }
            clean.dockItems.forEach { dock ->
                when (dock) {
                    is DockItem.DockApp -> add(dock.componentKey)
                    is DockItem.DockFolder -> addAll(dock.appKeys)
                }
            }
        }
        assertEquals(allPlacedApps.distinct().size, allPlacedApps.size)
        assertTrue("com.b/.Main desplazado sin perderse", "com.b/.Main" in allPlacedApps)

        // Sin superposiciones dentro de ninguna página
        clean.pages.forEach { page ->
            page.items.forEachIndexed { i, item ->
                page.items.drop(i + 1).forEach { other ->
                    assertFalse(
                        "Colisión entre ${item.id} y ${other.id} en ${page.id}",
                        item.bounds.intersects(other.bounds)
                    )
                }
            }
        }
    }

    @Test
    fun `sanitizeStateInvariants preserva ubicaciones fuera de grilla chica para reflow no destructivo A3`() {
        val portraitBottom = GridItem.AppItem("a-bot", "com.bot/.Main", "com.bot", col = 3, row = 4)
        val raw = LauncherPersistedState(pages = listOf(HomePageModel("p1", listOf(portraitBottom))))

        val clean = GridEngine.sanitizeStateInvariants(raw)
        val restored = clean.pages.first().items.first() as GridItem.AppItem
        assertEquals(3, restored.col)
        assertEquals(4, restored.row)
    }

    @Test
    fun `reconcileInstalledApps deduplica apps preexistentes repetidas en paginas y carpetas`() {
        val pages = listOf(
            HomePageModel(
                id = "p1",
                items = listOf(
                    GridItem.AppItem("a1", "com.dup/.Main", "com.dup", col = 0, row = 0),
                    GridItem.FolderItem("f1", "Carpeta", listOf("com.dup/.Main", "com.other/.Main"), col = 1, row = 0)
                )
            )
        )
        val installed = listOf(
            InstalledApp("com.dup/.Main", "com.dup", ".Main", "Dup", "dup"),
            InstalledApp("com.other/.Main", "com.other", ".Main", "Other", "other")
        )
        val res = GridEngine.reconcileInstalledApps(
            pages = pages,
            dockItems = emptyList(),
            installedApps = installed,
            hiddenPackages = emptySet(),
            cols = 4,
            rows = 5
        )
        val countDup = res.pages.flatMap { it.items }.sumOf { item ->
            when (item) {
                is GridItem.AppItem -> if (item.componentKey == "com.dup/.Main") 1 else 0
                is GridItem.FolderItem -> item.appKeys.count { it == "com.dup/.Main" }
                else -> 0
            }
        }
        assertEquals(1, countDup)
    }

    @Test
    fun `deletePage recorta spans de widgets sobredimensionados si crea pagina nueva`() {
        val oversized = GridItem.NativeWidgetItem(
            id = "w1",
            appWidgetId = 5,
            providerComponent = "com.w/.Big",
            col = 2,
            row = 2,
            colSpan = 6,
            rowSpan = 5,
            minColSpan = 1,
            minRowSpan = 1,
            maxColSpan = 6,
            maxRowSpan = 5
        )
        val fullPage = HomePageModel("p1", listOf(GridItem.AppItem("a1", "com.a/.Main", "com.a", 0, 0)))
        val toDelete = HomePageModel("p2", listOf(oversized))

        val res = GridEngine.deletePage(listOf(fullPage, toDelete), "p2", PageDeletionPolicy.MOVE_TO_ADJACENT, cols = 4, rows = 4)
        val movedWidget = res.flatMap { it.items }.filterIsInstance<GridItem.NativeWidgetItem>().single()
        assertTrue(GridEngine.isWithinBounds(movedWidget.bounds, cols = 4, rows = 4))
    }

    @Test
    fun `WeatherModels no acopla tipos Compose de Material Icons`() {
        val weatherFields = WeatherState::class.java.declaredFields.map { it.type.name }
        assertFalse(weatherFields.any { it.contains("ImageVector") || it.startsWith("androidx.compose.material") })
        val weatherPkgClasses = listOf(WeatherState::class.java)
        assertTrue(weatherPkgClasses.all { it.packageName == "ar.carpincho.launcher.domain.model" })
        // El serializador sigue aplicando invariantes al cargar JSON corrupto con duplicados
        val dirtyJson = """
            {
              "schemaVersion": 2,
              "pages": [{
                "id": "p1",
                "items": [
                  {"id": "dup", "type": "app", "componentKey": "com.a/.Main", "packageName": "com.a", "col": 0, "row": 0},
                  {"id": "dup", "type": "app", "componentKey": "com.a/.Main", "packageName": "com.a", "col": 0, "row": 0}
                ]
              }]
            }
        """.trimIndent()
        val parsed = LauncherStateSerializer.fromJsonOrNull(dirtyJson)!!
        assertEquals(1, parsed.pages.first().items.size)
    }

    @Test
    fun `sanitizeStateInvariants no hardcodea COMPACT_PORTRAIT para autoDeleteEmptyFolders`() {
        val dupLoose = GridItem.AppItem("a1", "com.dup/.Main", "com.dup", col = 0, row = 0)
        // La carpeta solo contenía com.dup/.Main que se elimina por duplicado -> queda vacía
        val folderBecomesEmpty = GridItem.FolderItem("f1", "Vacia", listOf("com.dup/.Main"), col = 1, row = 0)

        val tabletProfileConfig = GridConfig.defaultFor(LayoutProfile.EXPANDED_LANDSCAPE)
            .copy(autoDeleteEmptyFolders = false)
        val raw = LauncherPersistedState(
            pages = listOf(HomePageModel("p1", listOf(dupLoose, folderBecomesEmpty))),
            gridConfigsByProfile = GridConfig.defaultMap() + (LayoutProfile.EXPANDED_LANDSCAPE to tabletProfileConfig)
        )

        val clean = GridEngine.sanitizeStateInvariants(raw)
        assertTrue(
            "No debe borrar carpetas vacías si un perfil configuró autoDeleteEmptyFolders = false",
            clean.pages.first().items.any { it is GridItem.FolderItem && it.id == "f1" }
        )
    }
}
