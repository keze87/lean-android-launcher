/**
 * Qué hace: Pruebas TDD para GridEngine (navegación cíclica, colisiones, páginas, redimensionamiento de widgets, reflow y reconciliación).
 * Cómo se usa: Ejecutar con ./gradlew testDebugUnitTest.
 */
package ar.carpincho.launcher

import ar.carpincho.launcher.domain.grid.GridEngine
import ar.carpincho.launcher.domain.model.AppSortMode
import ar.carpincho.launcher.domain.model.CellBounds
import ar.carpincho.launcher.domain.model.DockItem
import ar.carpincho.launcher.domain.model.GridItem
import ar.carpincho.launcher.domain.model.HomePageModel
import ar.carpincho.launcher.domain.model.InstalledApp
import ar.carpincho.launcher.domain.model.PageDeletionPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GridEngineTest {

    private fun app(id: String, col: Int, row: Int, pkg: String = "pkg.$id"): GridItem.AppItem =
        GridItem.AppItem(id = id, componentKey = "$pkg/.Main", packageName = pkg, col = col, row = row)

    private fun widget(
        id: String,
        col: Int,
        row: Int,
        colSpan: Int = 2,
        rowSpan: Int = 2,
        minCol: Int = 1,
        minRow: Int = 1,
        maxCol: Int = 4,
        maxRow: Int = 4
    ): GridItem.NativeWidgetItem = GridItem.NativeWidgetItem(
        id = id,
        appWidgetId = id.hashCode(),
        providerComponent = "pkg/$id",
        col = col,
        row = row,
        colSpan = colSpan,
        rowSpan = rowSpan,
        minColSpan = minCol,
        minRowSpan = minRow,
        maxColSpan = maxCol,
        maxRowSpan = maxRow
    )

    @Test
    fun `navegacion ciclica envuelve indices positivos y negativos sin saltos`() {
        assertEquals(0, GridEngine.cyclicPageIndex(0, 3))
        assertEquals(2, GridEngine.cyclicPageIndex(-1, 3))
        assertEquals(0, GridEngine.cyclicPageIndex(3, 3))
        assertEquals(1, GridEngine.cyclicPageIndex(4, 3))
        assertEquals(0, GridEngine.cyclicPageIndex(5, 1))
    }

    @Test
    fun `isWithinBounds y hasCollision validan limites y superposiciones`() {
        val existing = listOf(widget("w1", col = 1, row = 1, colSpan = 2, rowSpan = 2))
        assertTrue(GridEngine.isWithinBounds(CellBounds(1, 1, 2, 2), cols = 4, rows = 5))
        assertFalse(GridEngine.isWithinBounds(CellBounds(3, 1, 2, 2), cols = 4, rows = 5))
        assertFalse(GridEngine.isWithinBounds(CellBounds(-1, 0, 1, 1), cols = 4, rows = 5))

        assertTrue(GridEngine.hasCollision(CellBounds(2, 2, 1, 1), existing))
        assertFalse(GridEngine.hasCollision(CellBounds(0, 0, 1, 1), existing))
        assertFalse(GridEngine.hasCollision(CellBounds(1, 1, 2, 2), existing, ignoreId = "w1"))
    }

    @Test
    fun `placeItem coloca en primera celda libre y rechaza si no hay espacio`() {
        val page = HomePageModel(
            id = "p1",
            items = listOf(app("a1", 0, 0), app("a2", 1, 0))
        )
        val free = GridEngine.findFirstFreeCell(page, cols = 2, rows = 2, colSpan = 1, rowSpan = 1)
        assertEquals(CellBounds(0, 1, 1, 1), free)

        val placed = GridEngine.placeItem(page, app("a3", 0, 1), cols = 2, rows = 2)
        assertNotNull(placed)
        assertEquals(3, placed!!.items.size)

        // Intentar colocar un widget 2x1 cuando solo quedan (0,1) y (1,1) funciona con placeItemOrFindFree
        val widgetPlaced = GridEngine.placeItemOrFindFree(page, widget("w1", 0, 0, colSpan = 2, rowSpan = 1), cols = 2, rows = 2)
        assertNotNull(widgetPlaced)

        // Intentar colocar un widget 2x2 cuando hay apps en fila 0 falla
        val rejected = GridEngine.placeItemOrFindFree(page, widget("w2", 0, 0, colSpan = 2, rowSpan = 2), cols = 2, rows = 2)
        assertNull(rejected)
    }

    @Test
    fun `moveItem mueve entre paginas e intercambia apps 1x1 cuando hay colision`() {
        val p1 = HomePageModel("p1", listOf(app("a1", 0, 0), app("a2", 1, 0)))
        val p2 = HomePageModel("p2", listOf(app("b1", 0, 0)))

        // Swap dentro de la misma página
        val swapped = GridEngine.moveItem(listOf(p1, p2), "p1", "a1", "p1", targetCol = 1, targetRow = 0, cols = 4, rows = 5)
        assertNotNull(swapped)
        val p1Items = swapped!![0].items.associateBy { it.id }
        assertEquals(1 to 0, p1Items["a1"]!!.col to p1Items["a1"]!!.row)
        assertEquals(0 to 0, p1Items["a2"]!!.col to p1Items["a2"]!!.row)

        // Mover de p1 a p2 en celda libre (2, 2)
        val movedCross = GridEngine.moveItem(listOf(p1, p2), "p1", "a1", "p2", targetCol = 2, targetRow = 2, cols = 4, rows = 5)
        assertNotNull(movedCross)
        assertEquals(1, movedCross!![0].items.size)
        assertEquals(2, movedCross[1].items.size)
        val movedItem = movedCross[1].items.first { it.id == "a1" }
        assertEquals(2, movedItem.col)
        assertEquals(2, movedItem.row)
    }

    @Test
    fun `resizeWidget respeta limites min y max y reubica apps desplazadas si hay espacio`() {
        val page = HomePageModel(
            id = "p1",
            items = listOf(
                widget("w1", col = 0, row = 0, colSpan = 2, rowSpan = 1, minCol = 2, minRow = 1, maxCol = 4, maxRow = 2),
                app("a1", col = 2, row = 0)
            )
        )

        // Rechaza tamaño menor al mínimo del proveedor
        val tooSmall = GridEngine.resizeWidget(page, "w1", CellBounds(0, 0, 1, 1), cols = 4, rows = 4)
        assertNull(tooSmall)

        // Expande a 3x2: desplaza a1 hacia otra celda libre
        val resized = GridEngine.resizeWidget(page, "w1", CellBounds(0, 0, 3, 2), cols = 4, rows = 4)
        assertNotNull(resized)
        val w = resized!!.items.first { it.id == "w1" } as GridItem.NativeWidgetItem
        val a = resized.items.first { it.id == "a1" }
        assertEquals(3, w.colSpan)
        assertEquals(2, w.rowSpan)
        assertFalse(w.bounds.intersects(a.bounds))
    }

    @Test
    fun `reflowPagesForGridChange recalcula posiciones sin perder elementos al achicar grilla`() {
        val p1 = HomePageModel(
            id = "p1",
            items = listOf(
                app("a1", 3, 4),
                app("a2", 2, 4),
                widget("w1", col = 0, row = 0, colSpan = 4, rowSpan = 2, minCol = 1, minRow = 1)
            )
        )
        val reflowed = GridEngine.reflowPagesForGridChange(listOf(p1), newCols = 3, newRows = 3)
        val allIds = reflowed.flatMap { it.items }.map { it.id }.toSet()
        assertEquals(setOf("a1", "a2", "w1"), allIds)
        for (page in reflowed) {
            for (item in page.items) {
                assertTrue(GridEngine.isWithinBounds(item.bounds, cols = 3, rows = 3))
                assertFalse(GridEngine.hasCollision(item.bounds, page.items, ignoreId = item.id))
            }
        }
    }

    @Test
    fun `deletePage reubica elementos segun politica y conserva al menos una pagina`() {
        val p1 = HomePageModel("p1", listOf(app("a1", 0, 0)))
        val p2 = HomePageModel("p2", listOf(app("a2", 0, 0), app("a3", 1, 0)))

        val afterDelete = GridEngine.deletePage(listOf(p1, p2), "p2", PageDeletionPolicy.MOVE_TO_ADJACENT, cols = 4, rows = 5)
        assertEquals(1, afterDelete.size)
        assertEquals(setOf("a1", "a2", "a3"), afterDelete[0].items.map { it.id }.toSet())

        // No borra la última página
        val cannotDeleteLast = GridEngine.deletePage(listOf(p1), "p1", PageDeletionPolicy.DELETE_ITEMS, cols = 4, rows = 5)
        assertEquals(1, cannotDeleteLast.size)
    }

    @Test
    fun `reconcileInstalledApps agrega apps nuevas y elimina desinstaladas sin tocar el resto`() {
        val p1 = HomePageModel(
            id = "p1",
            items = listOf(
                app("i1", 0, 0, pkg = "com.keep"),
                app("i2", 1, 0, pkg = "com.removed")
            )
        )
        val dock = listOf(
            DockItem.DockApp("d1", "com.dock/.Main", "com.dock"),
            DockItem.DockApp("d2", "com.removed/.Main", "com.removed")
        )
        val installed = listOf(
            InstalledApp("com.keep/.Main", "com.keep", ".Main", "Keep", "keep"),
            InstalledApp("com.dock/.Main", "com.dock", ".Main", "Dock", "dock"),
            InstalledApp("com.new/.Main", "com.new", ".Main", "New App", "new app"),
            InstalledApp("com.hidden/.Main", "com.hidden", ".Main", "Hidden", "hidden")
        )

        val result = GridEngine.reconcileInstalledApps(
            pages = listOf(p1),
            dockItems = dock,
            installedApps = installed,
            hiddenPackages = setOf("com.hidden"),
            cols = 4,
            rows = 5
        )

        assertEquals(1, result.dockItems.size)
        assertEquals("com.dock", (result.dockItems[0] as DockItem.DockApp).packageName)

        val pagePkgs = result.pages.flatMap { it.items }.filterIsInstance<GridItem.AppItem>().map { it.packageName }.toSet()
        assertTrue("com.keep" in pagePkgs)
        assertTrue("com.new" in pagePkgs)
        assertFalse("com.removed" in pagePkgs)
        assertFalse("com.hidden" in pagePkgs)
        assertFalse("com.dock no debe duplicarse en paginas", "com.dock" in pagePkgs)
    }

    @Test
    fun `reconcileInstalledApps elimina de paginas cualquier app que este en el dock`() {
        val p1 = HomePageModel(
            id = "p1",
            items = listOf(app("i1", 0, 0, pkg = "com.dock"), app("i2", 1, 0, pkg = "com.keep"))
        )
        val dock = listOf(DockItem.DockApp("d1", "com.dock/.Main", "com.dock"))
        val installed = listOf(
            InstalledApp("com.dock/.Main", "com.dock", ".Main", "Dock", "dock"),
            InstalledApp("com.keep/.Main", "com.keep", ".Main", "Keep", "keep")
        )

        val result = GridEngine.reconcileInstalledApps(
            pages = listOf(p1),
            dockItems = dock,
            installedApps = installed,
            hiddenPackages = emptySet(),
            cols = 4,
            rows = 5
        )
        val pagePkgs = result.pages.flatMap { it.items }.filterIsInstance<GridItem.AppItem>().map { it.packageName }
        assertEquals(listOf("com.keep"), pagePkgs)
    }

    @Test
    fun `sortPageItems ordena apps alfabeticamente respetando widgets`() {
        val p1 = HomePageModel(
            id = "p1",
            items = listOf(
                widget("w1", col = 0, row = 0, colSpan = 2, rowSpan = 1),
                app("z", col = 2, row = 0, pkg = "com.z"),
                app("a", col = 0, row = 1, pkg = "com.a"),
                app("m", col = 1, row = 1, pkg = "com.m")
            )
        )
        val appsByKey = mapOf(
            "com.z/.Main" to InstalledApp("com.z/.Main", "com.z", ".Main", "Zeta", "zeta"),
            "com.a/.Main" to InstalledApp("com.a/.Main", "com.a", ".Main", "Alfa", "alfa"),
            "com.m/.Main" to InstalledApp("com.m/.Main", "com.m", ".Main", "Mate", "mate")
        )

        val sorted = GridEngine.sortPageItems(p1, appsByKey, cols = 4, rows = 4, descending = false)
        val widgetAfter = sorted.items.first { it.id == "w1" }
        assertEquals(0, widgetAfter.col)
        assertEquals(0, widgetAfter.row)

        val sortedApps = sorted.items.filterIsInstance<GridItem.AppItem>()
            .sortedWith(compareBy<GridItem.AppItem> { it.row }.thenBy { it.col })
        assertEquals(listOf("a", "m", "z"), sortedApps.map { it.id })
        // Alfa y Mate ocupan (2,0) y (3,0), Zeta ocupa (0,1)
        assertEquals(2 to 0, sortedApps[0].col to sortedApps[0].row)
        assertEquals(3 to 0, sortedApps[1].col to sortedApps[1].row)
        assertEquals(0 to 1, sortedApps[2].col to sortedApps[2].row)
    }

    @Test
    fun `sortAllPages compacta iconos entre paginas sin dejar huecos vacios`() {
        val p1 = HomePageModel(
            id = "p1",
            items = listOf(app("z", col = 3, row = 3, pkg = "com.z"))
        )
        val p2 = HomePageModel(
            id = "p2",
            items = listOf(app("a", col = 0, row = 0, pkg = "com.a"), app("b", col = 2, row = 1, pkg = "com.b"))
        )
        val appsByKey = mapOf(
            "com.z/.Main" to InstalledApp("com.z/.Main", "com.z", ".Main", "Zeta", "zeta"),
            "com.a/.Main" to InstalledApp("com.a/.Main", "com.a", ".Main", "Alfa", "alfa"),
            "com.b/.Main" to InstalledApp("com.b/.Main", "com.b", ".Main", "Beta", "beta")
        )

        val compacted = GridEngine.sortAllPages(listOf(p1, p2), appsByKey, cols = 4, rows = 4, descending = false)
        // Todas las apps caben en la primera página sin huecos; la página 2 vacía se elimina
        assertEquals(1, compacted.size)
        val sortedApps = compacted[0].items.filterIsInstance<GridItem.AppItem>()
            .sortedWith(compareBy<GridItem.AppItem> { it.row }.thenBy { it.col })
        assertEquals(listOf("a", "b", "z"), sortedApps.map { it.id })
        assertEquals(0 to 0, sortedApps[0].col to sortedApps[0].row)
        assertEquals(1 to 0, sortedApps[1].col to sortedApps[1].row)
        assertEquals(2 to 0, sortedApps[2].col to sortedApps[2].row)
    }

    @Test
    fun `moveItemToPageWithCascade mueve a pagina llena desplazando el ultimo item en cascada`() {
        // Página 1 llena (2x1), Página 2 llena (2x1), Página 3 tiene a "target"
        val p1 = HomePageModel("p1", listOf(app("a1", 0, 0), app("a2", 1, 0)))
        val p2 = HomePageModel("p2", listOf(app("b1", 0, 0), app("b2", 1, 0)))
        val p3 = HomePageModel("p3", listOf(app("target", 0, 0)))

        val moved = GridEngine.moveItemToPageWithCascade(
            pages = listOf(p1, p2, p3),
            fromPageId = "p3",
            itemId = "target",
            targetPageIndex = 0,
            cols = 2,
            rows = 1
        )

        assertTrue(moved[0].items.any { it.id == "target" })
        // a2 fue desplazado a p2, b2 fue desplazado a p3 sin perder ningún ítem
        val allIds = moved.flatMap { it.items }.map { it.id }.toSet()
        assertEquals(setOf("a1", "a2", "b1", "b2", "target"), allIds)
    }

    @Test
    fun `reconcileInstalledApps no borra el dock ni las paginas si installedApps viene vacio`() {
        val p1 = HomePageModel("p1", listOf(app("a1", 0, 0, pkg = "com.a")))
        val dock = listOf(DockItem.DockApp("d1", "com.dock/.Main", "com.dock"))

        val result = GridEngine.reconcileInstalledApps(
            pages = listOf(p1),
            dockItems = dock,
            installedApps = emptyList(),
            hiddenPackages = emptySet(),
            cols = 4,
            rows = 5
        )
        assertEquals(1, result.dockItems.size)
        assertEquals(1, result.pages[0].items.size)
    }

    @Test
    fun `adaptPagesForProfile no destruye el layout original tras portrait a landscape y vuelta a portrait`() {
        val original = listOf(
            HomePageModel(
                id = "p1",
                items = listOf(
                    widget("w1", col = 0, row = 0, colSpan = 4, rowSpan = 1, minCol = 1, minRow = 1, maxCol = 6),
                    app("a1", col = 0, row = 3),
                    app("a2", col = 3, row = 4)
                )
            )
        )

        // Al girar a landscape (6x3), las apps de fila 3 y 4 se reubican temporalmente en pantalla
        val landscapeView = GridEngine.adaptPagesForGrid(original, cols = 6, rows = 3)
        assertTrue(landscapeView.flatMap { it.items }.all { GridEngine.isWithinBounds(it.bounds, 6, 3) })

        // Al volver a portrait (4x5), el layout original guardado sigue intacto sin pérdida ni encogimiento
        val backToPortrait = GridEngine.adaptPagesForGrid(original, cols = 4, rows = 5)
        assertEquals(original, backToPortrait)
    }

    @Test
    fun `moveItemToPageWithCascade no deja widget multicelda fuera de grilla ni superpuesto`() {
        val fullPageItems = (0 until 16).map { idx ->
            app("app-$idx", col = idx % 4, row = idx / 4)
        }
        val widgetItem = widget("widget-wide", col = 0, row = 0, colSpan = 4, rowSpan = 1)
        val pages = listOf(
            HomePageModel(id = "page-1", items = fullPageItems),
            HomePageModel(id = "page-2", items = listOf(widgetItem))
        )

        val result = GridEngine.moveItemToPageWithCascade(
            pages = pages,
            fromPageId = "page-2",
            itemId = "widget-wide",
            targetPageIndex = 0,
            cols = 4,
            rows = 4
        )

        // Ningún ítem debe desbordar la grilla ni colisionar con otro en la misma página
        result.forEach { page ->
            page.items.forEachIndexed { i, item ->
                assertTrue(
                    "Ítem ${item.id} fuera de límites en ${page.id}: col=${item.col}, colSpan=${item.colSpan}",
                    GridEngine.isWithinBounds(item.bounds, cols = 4, rows = 4)
                )
                page.items.drop(i + 1).forEach { other ->
                    assertFalse(
                        "Colisión entre ${item.id} y ${other.id} en ${page.id}",
                        item.bounds.intersects(other.bounds)
                    )
                }
            }
        }

        // Todos los 17 ítems (16 apps + 1 widget) deben seguir presentes
        assertEquals(17, result.sumOf { it.items.size })
    }

    @Test
    fun `recenterCyclicPage conserva la pagina real al cambiar cantidad de paginas`() {
        val centeredPage1 = GridEngine.recenterCyclicPage(targetReal = 1, pageCount = 3)
        assertEquals(1, GridEngine.cyclicPageIndex(centeredPage1, 3))

        // Al pasar de 3 a 4 páginas, el índice recentrado sigue apuntando a la página 1 real
        val afterAdd = GridEngine.recenterCyclicPage(targetReal = 1, pageCount = 4)
        assertEquals(1, GridEngine.cyclicPageIndex(afterAdd, 4))
    }

    @Test
    fun `reconcileInstalledApps preserva otras actividades del mismo paquete y respeta autoDeleteEmptyFolders`() {
        val suiteNotes = InstalledApp("com.suite/.Notes", "com.suite", ".Notes", "Notas", "notas")
        val suiteCal = InstalledApp("com.suite/.Cal", "com.suite", ".Cal", "Calendario", "calendario")
        val legacyApp = InstalledApp("com.legacy/.Main", "com.legacy", ".Main", "Legacy", "legacy")

        val dock = listOf(DockItem.DockApp("d1", suiteNotes.componentKey, suiteNotes.packageName))
        val emptyFolder = GridItem.FolderItem("f-empty", "Vacía", emptyList(), col = 0, row = 0)
        val legacyItem = GridItem.AppItem("a-leg", "com.legacy", "com.legacy", col = 1, row = 0)
        val pages = listOf(HomePageModel("p1", listOf(emptyFolder, legacyItem)))

        val res = GridEngine.reconcileInstalledApps(
            pages = pages,
            dockItems = dock,
            installedApps = listOf(suiteNotes, suiteCal, legacyApp),
            hiddenPackages = emptySet(),
            cols = 4,
            rows = 4,
            autoDeleteEmptyFolders = false
        )

        val p1 = res.pages.first()
        assertTrue("Carpeta vacía debe conservarse con autoDeleteEmptyFolders=false", p1.items.any { it.id == "f-empty" })
        assertTrue(
            "La segunda actividad com.suite/.Cal debe conservarse en grilla aunque .Notes esté en dock",
            p1.items.any { it is GridItem.AppItem && it.componentKey == "com.suite/.Cal" }
        )
        assertFalse(
            "La primera actividad en dock no debe duplicarse en grilla",
            p1.items.any { it is GridItem.AppItem && it.componentKey == "com.suite/.Notes" }
        )
        assertTrue(
            "Clave legacy sin barra debe migrar a componentKey completo",
            p1.items.any { it is GridItem.AppItem && it.componentKey == "com.legacy/.Main" }
        )
    }

    @Test
    fun `reflowPagesForGridChange conserva invariante minSpan menor o igual a maxSpan`() {
        val bigWidget = widget("w1", col = 0, row = 0, colSpan = 4, rowSpan = 3, minCol = 4, minRow = 3, maxCol = 6, maxRow = 5)
        val reflowed = GridEngine.reflowPagesForGridChange(
            pages = listOf(HomePageModel("p1", listOf(bigWidget))),
            newCols = 3,
            newRows = 2
        )
        val w = reflowed.first().items.first() as GridItem.NativeWidgetItem
        assertTrue(w.colSpan in 1..3)
        assertTrue(w.rowSpan in 1..2)
        assertTrue("minColSpan debe quedar <= maxColSpan", w.minColSpan <= w.maxColSpan)
        assertTrue("minRowSpan debe quedar <= maxRowSpan", w.minRowSpan <= w.maxRowSpan)
    }

    @Test
    fun `sortAllPages con MOST_USED ordena por usos descendente y desempata alfabeticamente`() {
        val apps = listOf(
            InstalledApp("a.app/.Main", "a.app", ".Main", "Alfa", "alfa"),
            InstalledApp("b.app/.Main", "b.app", ".Main", "Beta", "beta"),
            InstalledApp("c.app/.Main", "c.app", ".Main", "Gamma", "gamma"),
            InstalledApp("d.app/.Main", "d.app", ".Main", "Delta", "delta")
        )
        val appsByKey = apps.associateBy { it.componentKey }
        val page = HomePageModel(
            id = "p1",
            items = listOf(
                GridItem.AppItem("1", "a.app/.Main", "a.app", col = 0, row = 0),
                GridItem.AppItem("2", "b.app/.Main", "b.app", col = 1, row = 0),
                GridItem.AppItem("3", "c.app/.Main", "c.app", col = 2, row = 0),
                GridItem.AppItem("4", "d.app/.Main", "d.app", col = 3, row = 0)
            )
        )

        val sorted = GridEngine.sortAllPages(
            pages = listOf(page),
            appsByKey = appsByKey,
            cols = 4,
            rows = 4,
            sortMode = AppSortMode.MOST_USED,
            launchCounts = mapOf(
                "c.app/.Main" to 12,
                "b.app/.Main" to 3,
                "a.app/.Main" to 3
            )
        )

        val keys = sorted.first().items
            .sortedWith(compareBy({ it.row }, { it.col }))
            .filterIsInstance<GridItem.AppItem>()
            .map { it.componentKey }
        assertEquals(listOf("c.app/.Main", "a.app/.Main", "b.app/.Main", "d.app/.Main"), keys)
    }

    @Test
    fun `sortAllPages con MANUAL conserva el orden y las celdas originales`() {
        val appsByKey = mapOf(
            "z.app/.Main" to InstalledApp("z.app/.Main", "z.app", ".Main", "Zeta", "zeta"),
            "a.app/.Main" to InstalledApp("a.app/.Main", "a.app", ".Main", "Alfa", "alfa")
        )
        val page = HomePageModel(
            id = "p1",
            items = listOf(
                GridItem.AppItem("1", "z.app/.Main", "z.app", col = 2, row = 1),
                GridItem.AppItem("2", "a.app/.Main", "a.app", col = 0, row = 3)
            )
        )

        val result = GridEngine.sortAllPages(
            pages = listOf(page),
            appsByKey = appsByKey,
            cols = 4,
            rows = 5,
            sortMode = AppSortMode.MANUAL
        )

        assertEquals(listOf(page), result)
    }

    @Test
    fun `isCellEmpty detecta celdas ocupadas por apps o widgets multicelda`() {
        val page = HomePageModel(
            id = "p1",
            items = listOf(
                widget("w1", col = 0, row = 0, colSpan = 2, rowSpan = 2),
                app("a1", col = 3, row = 1)
            )
        )

        assertFalse(GridEngine.isCellEmpty(page, col = 1, row = 1))
        assertFalse(GridEngine.isCellEmpty(page, col = 3, row = 1))
        assertTrue(GridEngine.isCellEmpty(page, col = 2, row = 0))
        assertTrue(GridEngine.isCellEmpty(page, col = 0, row = 2))
    }

    @Test
    fun `resolveRealPageAfterCountChange conserva pagina al agregar y cae a la anterior al borrar ultima`() {
        // Agregar página (3 -> 4) estando en página 1: sigue en 1
        assertEquals(1, GridEngine.resolveRealPageAfterCountChange(prevReal = 1, newPageCount = 4))
        // Borrar página actual siendo la última (estaba en 2 de 3, ahora quedan 2): cae a 1
        assertEquals(1, GridEngine.resolveRealPageAfterCountChange(prevReal = 2, newPageCount = 2))
        // Borrar una página anterior o siguiente estando en 0: sigue en 0
        assertEquals(0, GridEngine.resolveRealPageAfterCountChange(prevReal = 0, newPageCount = 2))
        // Caso límite: newPageCount <= 0 devuelve 0
        assertEquals(0, GridEngine.resolveRealPageAfterCountChange(prevReal = 2, newPageCount = 0))

        // Pasar de no cíclico (real=2) a cíclico (4 páginas) y volver a no cíclico
        val cyclicTarget = GridEngine.recenterCyclicPage(
            GridEngine.resolveRealPageAfterCountChange(2, 4),
            4
        )
        assertEquals(2, GridEngine.cyclicPageIndex(cyclicTarget, 4))
        assertEquals(2, GridEngine.resolveRealPageAfterCountChange(GridEngine.cyclicPageIndex(cyclicTarget, 4), 4))
    }

    @Test
    fun `adaptPagesForGrid genera IDs deterministicos en llamadas repetidas`() {
        val items = (0 until 12).map { idx -> app("a$idx", col = idx % 4, row = idx / 4) }
        val pages = listOf(HomePageModel(id = "page-1", items = items))

        val first = GridEngine.adaptPagesForGrid(pages, cols = 3, rows = 3)
        val second = GridEngine.adaptPagesForGrid(pages, cols = 3, rows = 3)

        assertEquals(2, first.size)
        assertEquals(first.map { it.id }, second.map { it.id })
        assertTrue(first[1].id.startsWith("page-1#extra"))
    }

    @Test
    fun `B collectPlacedComponentKeys e isAppPlaced cubren paginas carpetas de pagina dock y carpetas del dock`() {
        val pages = listOf(
            HomePageModel(
                id = "p1",
                items = listOf(
                    app("loose", 0, 0, pkg = "com.loose"),
                    GridItem.FolderItem(
                        id = "f1",
                        name = "Juegos",
                        appKeys = listOf("com.inpagefolder/.Main"),
                        col = 1,
                        row = 0
                    )
                )
            )
        )
        val dock = listOf(
            DockItem.DockApp("d1", "com.dockapp/.Main", "com.dockapp"),
            DockItem.DockFolder("df1", "Chat", listOf("com.indockfolder/.Main"))
        )

        val placed = GridEngine.collectPlacedComponentKeys(pages, dock)
        assertEquals(
            setOf(
                "com.loose/.Main",
                "com.inpagefolder/.Main",
                "com.dockapp/.Main",
                "com.indockfolder/.Main"
            ),
            placed
        )
        assertTrue(GridEngine.isAppPlaced(pages, dock, "com.loose/.Main"))
        assertTrue(GridEngine.isAppPlaced(pages, dock, "com.inpagefolder/.Main"))
        assertTrue(GridEngine.isAppPlaced(pages, dock, "com.dockapp/.Main"))
        assertTrue(GridEngine.isAppPlaced(pages, dock, "com.indockfolder/.Main"))
        assertFalse(GridEngine.isAppPlaced(pages, dock, "com.available/.Main"))

        val visible = listOf(
            InstalledApp("com.loose/.Main", "com.loose", ".Main", "Loose", "loose"),
            InstalledApp("com.inpagefolder/.Main", "com.inpagefolder", ".Main", "PageFolder", "pagefolder"),
            InstalledApp("com.dockapp/.Main", "com.dockapp", ".Main", "DockApp", "dockapp"),
            InstalledApp("com.indockfolder/.Main", "com.indockfolder", ".Main", "DockFolder", "dockfolder"),
            InstalledApp("com.available/.Main", "com.available", ".Main", "Available", "available")
        )
        val addable = GridEngine.filterAddableApps(visible, pages, dock)
        assertEquals(listOf("com.available/.Main"), addable.map { it.componentKey })
    }

    @Test
    fun `sortAllPages normaliza nombres de carpetas con acentos en espanol`() {
        val page = HomePageModel(
            id = "p1",
            items = listOf(
                GridItem.FolderItem("f-z", "Zeta", listOf("com.z/.Main"), col = 0, row = 0),
                GridItem.FolderItem("f-a", "Árbol", listOf("com.a/.Main"), col = 1, row = 0),
                GridItem.FolderItem("f-e", "Ética", listOf("com.e/.Main"), col = 2, row = 0)
            )
        )

        val sorted = GridEngine.sortAllPages(
            pages = listOf(page),
            appsByKey = emptyMap(),
            cols = 4,
            rows = 4,
            sortMode = AppSortMode.ALPHABETICAL_ASC
        )

        val orderedIds = sorted.first().items
            .sortedWith(compareBy({ it.row }, { it.col }))
            .map { it.id }
        assertEquals(listOf("f-a", "f-e", "f-z"), orderedIds)
    }

    @Test
    fun `moveItemToPageWithCascade ignora targetPageIndex negativo sin crear pagina nueva`() {
        val p1 = HomePageModel("p1", listOf(app("a1", 0, 0)))
        val pages = listOf(p1)

        val result = GridEngine.moveItemToPageWithCascade(
            pages = pages,
            fromPageId = "p1",
            itemId = "a1",
            targetPageIndex = -1,
            cols = 4,
            rows = 5
        )
        assertEquals(pages, result)
    }

    @Test
    fun `shouldHostNativeWidgetsOnVirtualPage evita duplicar widgets nativos con 2 paginas ciclicas`() {
        assertTrue(
            GridEngine.shouldHostNativeWidgetsOnVirtualPage(
                virtualIdx = 500,
                currentVirtualPage = 500,
                currentPageOffsetFraction = 0f,
                pageCount = 2,
                isCyclic = true
            )
        )
        // En 501 (página real 1), 500 y 502 mapean ambos a página real 0: solo uno debe montar el widget nativo
        val hostLeftAtRest = GridEngine.shouldHostNativeWidgetsOnVirtualPage(500, 501, 0f, 2, true)
        val hostRightAtRest = GridEngine.shouldHostNativeWidgetsOnVirtualPage(502, 501, 0f, 2, true)
        assertTrue(hostLeftAtRest != hostRightAtRest)

        // Al deslizar hacia la izquierda (< 0f) prepara 500; hacia la derecha (> 0f) prepara 502
        assertTrue(GridEngine.shouldHostNativeWidgetsOnVirtualPage(500, 501, -0.2f, 2, true))
        assertFalse(GridEngine.shouldHostNativeWidgetsOnVirtualPage(502, 501, -0.2f, 2, true))
        assertFalse(GridEngine.shouldHostNativeWidgetsOnVirtualPage(500, 501, 0.2f, 2, true))
        assertTrue(GridEngine.shouldHostNativeWidgetsOnVirtualPage(502, 501, 0.2f, 2, true))

        // Con 3+ páginas o sin modo cíclico nunca hay colisión
        assertTrue(GridEngine.shouldHostNativeWidgetsOnVirtualPage(500, 501, 0.2f, 3, true))
        assertTrue(GridEngine.shouldHostNativeWidgetsOnVirtualPage(0, 1, 0f, 2, false))
    }

    @Test
    fun `resolvePageIndexAfterResize mantiene la pagina del item ancla al rotar o redimensionar`() {
        val newPages = listOf(
            HomePageModel(id = "p1", items = listOf(GridItem.AppItem("a1", "c1/.M", "c1", 0, 0))),
            HomePageModel(id = "p1#extra1", items = listOf(GridItem.AppItem("a2", "c2/.M", "c2", 0, 0))),
            HomePageModel(id = "p2", items = listOf(GridItem.AppItem("a3", "c3/.M", "c3", 0, 0)))
        )

        // Si el ítem ancla "a2" pasó a "p1#extra1" (índice 1), debe seguir al ítem
        assertEquals(
            1,
            GridEngine.resolvePageIndexAfterResize(
                anchorItemId = "a2",
                previousPageId = "p1",
                previousPageIndex = 0,
                newPages = newPages
            )
        )
        // Si no hay ítem ancla pero existe previousPageId ("p2"), va a "p2" (índice 2)
        assertEquals(
            2,
            GridEngine.resolvePageIndexAfterResize(
                anchorItemId = null,
                previousPageId = "p2",
                previousPageIndex = 1,
                newPages = newPages
            )
        )
        // Si tampoco existe previousPageId, hace clamp de previousPageIndex
        assertEquals(
            2,
            GridEngine.resolvePageIndexAfterResize(
                anchorItemId = "missing",
                previousPageId = "deleted",
                previousPageIndex = 5,
                newPages = newPages
            )
        )
    }
}
