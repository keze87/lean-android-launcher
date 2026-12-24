/**
 * Qué hace: Pruebas TDD para DockEngine (agregar, quitar, reordenar y redimensionar slots sin perder apps).
 * Cómo se usa: Ejecutar con ./gradlew testDebugUnitTest.
 */
package ar.carpincho.launcher

import ar.carpincho.launcher.domain.grid.DockEngine
import ar.carpincho.launcher.domain.model.DockConfig
import ar.carpincho.launcher.domain.model.DockItem
import ar.carpincho.launcher.ui.home.computeDockMetrics
import ar.carpincho.launcher.ui.home.computeEffectiveDockAvailableWidthDp
import ar.carpincho.launcher.ui.home.computeMaxDockWidthDp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DockEngineTest {

    private fun dockApp(n: Int) = DockItem.DockApp("d$n", "pkg.$n/.Main", "pkg.$n")

    @Test
    fun `dock agrega sin duplicar reordena y devuelve excedentes al achicar maxSlots`() {
        var dock: List<DockItem> = emptyList()
        dock = DockEngine.addItemToDock(dock, dockApp(1), maxSlots = 4)
        dock = DockEngine.addItemToDock(dock, dockApp(2), maxSlots = 4)
        dock = DockEngine.addItemToDock(dock, dockApp(3), maxSlots = 4)
        // Duplicado no se agrega dos veces
        dock = DockEngine.addItemToDock(dock, dockApp(2), maxSlots = 4)
        assertEquals(3, dock.size)

        dock = DockEngine.reorderDockItems(dock, fromIndex = 0, toIndex = 2)
        assertEquals(listOf("d2", "d3", "d1"), dock.map { it.id })

        val (resized, overflow) = DockEngine.resizeDock(dock, newMaxSlots = 2)
        assertEquals(listOf("d2", "d3"), resized.map { it.id })
        assertEquals(listOf("d1"), overflow.map { it.id })

        val removed = DockEngine.removeItemFromDock(resized, "d2")
        assertEquals(listOf("d3"), removed.map { it.id })
    }

    @Test
    fun `carpetas en el dock soportan renombrar agregar quitar y autolimpieza`() {
        val initial = listOf<DockItem>(
            DockItem.DockFolder("df1", "Chat", listOf("pkg.z/.Main", "pkg.a/.Main"))
        )
        val renamed = DockEngine.renameDockFolder(initial, "df1", "Mensajes")
        assertEquals("Mensajes", (renamed.first() as DockItem.DockFolder).name)

        val added = DockEngine.addAppToDockFolder(renamed, "df1", "pkg.m/.Main") { it }
        assertEquals(
            listOf("pkg.a/.Main", "pkg.m/.Main", "pkg.z/.Main"),
            (added.first() as DockItem.DockFolder).appKeys
        )

        val oneRemoved = DockEngine.removeAppFromDockFolder(added, "df1", "pkg.m/.Main", autoDeleteEmpty = true)
        assertEquals(2, (oneRemoved.first() as DockItem.DockFolder).appKeys.size)

        val p2 = DockEngine.removeAppFromDockFolder(oneRemoved, "df1", "pkg.a/.Main", autoDeleteEmpty = true)
        val emptyDeleted = DockEngine.removeAppFromDockFolder(p2, "df1", "pkg.z/.Main", autoDeleteEmpty = true)
        assertEquals(0, emptyDeleted.size)
    }

    @Test
    fun `dock responsivo entra en ancho de telefono incluso con 8 slots`() {
        val metrics5 = computeDockMetrics(itemCount = 5, availableWidthDp = 336f)
        assertEquals(50f, metrics5.iconSizeDp, 0.1f)
        assertTrue(5 * metrics5.iconSizeDp + 4 * metrics5.spacingDp <= 336f)

        val metrics8 = computeDockMetrics(itemCount = 8, availableWidthDp = 336f)
        assertTrue(metrics8.slotWidthDp >= 48f)
        assertTrue(metrics8.iconSizeDp >= 40f)
        assertTrue(metrics8.isScrollable)
        assertTrue(metrics8.spacingDp >= 4f)
    }

    @Test
    fun `DockConfig permite configurar tamano de iconos hasta 120dp y maxSlots hasta 12 para tablets`() {
        assertEquals(120, DockConfig(iconSizeDp = 120).normalized().iconSizeDp)
        assertEquals(120, DockConfig(iconSizeDp = 180).normalized().iconSizeDp)
        assertEquals(32, DockConfig(iconSizeDp = 10).normalized().iconSizeDp)
        assertEquals(12, DockConfig(maxSlots = 12).normalized().maxSlots)
        assertEquals(12, DockConfig(maxSlots = 20).normalized().maxSlots)

        val tabletMetrics = computeDockMetrics(itemCount = 5, availableWidthDp = 720f, desiredIconDp = 68f)
        assertEquals(68f, tabletMetrics.iconSizeDp, 0.1f)

        val wideTabletMetrics = computeDockMetrics(itemCount = 10, availableWidthDp = 1200f, desiredIconDp = 96f)
        assertEquals(96f, wideTabletMetrics.iconSizeDp, 0.1f)
        assertTrue(10 * wideTabletMetrics.slotWidthDp + 9 * wideTabletMetrics.spacingDp <= 1200.5f)

        val crampedPhone = computeDockMetrics(itemCount = 8, availableWidthDp = 336f, desiredIconDp = 68f)
        assertTrue(crampedPhone.slotWidthDp >= 48f)
        assertTrue(crampedPhone.iconSizeDp >= 40f)
        assertTrue(crampedPhone.isScrollable)
        assertTrue(crampedPhone.slotWidthDp >= crampedPhone.iconSizeDp)

        val cramped12Phone = computeDockMetrics(itemCount = 12, availableWidthDp = 336f, desiredIconDp = 96f)
        assertTrue(cramped12Phone.slotWidthDp >= 48f)
        assertTrue(cramped12Phone.iconSizeDp >= 40f)
        assertTrue(cramped12Phone.isScrollable)
    }

    @Test
    fun `computeMaxDockWidthDp aprovecha el ancho de tablet sin recortar en 760dp`() {
        assertEquals(360f, computeMaxDockWidthDp(360f), 0.1f)
        assertEquals(580f, computeMaxDockWidthDp(590f), 0.1f)
        assertEquals(760f, computeMaxDockWidthDp(780f), 0.1f)
        assertEquals(1120f, computeMaxDockWidthDp(1200f), 0.1f)
        assertEquals(1120f, computeMaxDockWidthDp(1400f), 0.1f)
    }

    @Test
    fun `DockEngine resizeDock conserva hasta 12 slots antes de desbordar`() {
        val twelve = (1..12).map { dockApp(it) }
        val (kept, overflow) = DockEngine.resizeDock(twelve, newMaxSlots = 12)
        assertEquals(12, kept.size)
        assertTrue(overflow.isEmpty())
    }

    @Test
    fun `applyDockResizeWithOverflow convierte apps y carpetas desbordadas y crea pagina si estan llenas`() {
        val fullItems = (0 until 16).map { idx ->
            ar.carpincho.launcher.domain.model.GridItem.AppItem(
                id = "app-$idx",
                componentKey = "pkg.$idx/.Main",
                packageName = "pkg.$idx",
                col = idx % 4,
                row = idx / 4
            )
        }
        val pages = listOf(ar.carpincho.launcher.domain.model.HomePageModel("page-1", fullItems))
        val dock = listOf(
            dockApp(1),
            DockItem.DockFolder("df1", "Social", listOf("pkg.s1/.Main", "pkg.s2/.Main")),
            dockApp(2)
        )

        val result = DockEngine.applyDockResizeWithOverflow(
            pages = pages,
            dockItems = dock,
            newMaxSlots = 1,
            cols = 4,
            rows = 4
        )

        assertEquals(1, result.dockItems.size)
        assertEquals(2, result.pages.size)
        val overflowItems = result.pages[1].items
        assertTrue(overflowItems.any { it is ar.carpincho.launcher.domain.model.GridItem.FolderItem && it.name == "Social" })
        assertTrue(overflowItems.any { it is ar.carpincho.launcher.domain.model.GridItem.AppItem && it.componentKey == "pkg.2/.Main" })
    }

    @Test
    fun `B addItemToDock rechaza app si ya esta dentro de una carpeta del dock`() {
        val initial = listOf<DockItem>(
            DockItem.DockFolder("df1", "Chat", listOf("pkg.1/.Main"))
        )
        val result = DockEngine.addItemToDock(initial, dockApp(1), maxSlots = 5)
        assertEquals(initial, result)
    }

    @Test
    fun `carpetas del dock normalizan acentos al ordenar apps internas`() {
        val labels = mapOf(
            "pkg.z/.Main" to "Zeta",
            "pkg.a/.Main" to "Árbol"
        )
        val initial = listOf<DockItem>(
            DockItem.DockFolder("df1", "Chat", listOf("pkg.z/.Main"))
        )
        val added = DockEngine.addAppToDockFolder(initial, "df1", "pkg.a/.Main") { labels[it] ?: it }
        assertEquals(
            listOf("pkg.a/.Main", "pkg.z/.Main"),
            (added.first() as DockItem.DockFolder).appKeys
        )
    }

    @Test
    fun `computeEffectiveDockAvailableWidthDp resta padding de capsula para evitar overflow en 360dp`() {
        val withSurface = computeEffectiveDockAvailableWidthDp(containerWidthDp = 336f, hasDockSurface = true)
        val withoutSurface = computeEffectiveDockAvailableWidthDp(containerWidthDp = 336f, hasDockSurface = false)
        assertEquals(312f, withSurface, 0.1f)
        assertEquals(336f, withoutSurface, 0.1f)

        val metrics = computeDockMetrics(itemCount = 12, availableWidthDp = withSurface, desiredIconDp = 60f)
        assertTrue(metrics.slotWidthDp >= 48f)
        assertTrue(metrics.iconSizeDp >= 40f)
        assertTrue(metrics.isScrollable)
    }

    @Test
    fun `reorderDockFolderApps reordena apps manualmente dentro de carpeta del dock`() {
        val initial = listOf<DockItem>(
            DockItem.DockFolder("df1", "Social", listOf("a/.Main", "b/.Main", "c/.Main"))
        )
        val reordered = DockEngine.reorderDockFolderApps(initial, "df1", fromIndex = 0, toIndex = 2)
        assertEquals(
            listOf("b/.Main", "c/.Main", "a/.Main"),
            (reordered.first() as DockItem.DockFolder).appKeys
        )
    }

    @Test
    fun `computeDockMetrics amplia espaciado en pantallas anchas de tablet`() {
        val wide = computeDockMetrics(itemCount = 6, availableWidthDp = 900f, desiredIconDp = 68f)
        assertTrue("En tablet ancha el espaciado (${wide.spacingDp}dp) debe superar 16dp", wide.spacingDp >= 16f)
    }
}
