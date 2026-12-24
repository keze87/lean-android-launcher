/**
 * Qué hace: Pruebas TDD para las optimizaciones de rendimiento de la Fase 1 (caché de formas, evicción O(1) en disco,
 * reutilización de OkHttpClient, estadísticas de wallpapers sin doble escaneo y descriptores de baseline-prof.txt).
 * Cómo se usa: Ejecutar con ./gradlew testDebugUnitTest --tests "*Phase1PerformanceTest".
 */
package ar.carpincho.launcher

import ar.carpincho.launcher.data.apps.FileIconDiskCache
import ar.carpincho.launcher.data.apps.ICON_RENDER_PIPELINE_VERSION
import ar.carpincho.launcher.data.apps.IconDiskKey
import ar.carpincho.launcher.data.network.CarpinchoHttpClient
import ar.carpincho.launcher.data.wallhaven.WallpaperStorage
import ar.carpincho.launcher.domain.model.IconShape
import ar.carpincho.launcher.domain.model.SavedWallpaperItem
import ar.carpincho.launcher.ui.components.iconShapeToComposeShape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class Phase1PerformanceTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun diskKey(componentKey: String) = IconDiskKey(
        componentKey = componentKey,
        userSerial = 0L,
        lastUpdateTime = 1000L,
        sizeBucketPx = 192,
        shape = IconShape.SQUIRCLE,
        useThemedIcons = false,
        themedBgColor = 0,
        themedFgColor = 0,
        legacyBgColor = 0,
        densityDpi = 420,
        pipelineVersion = ICON_RENDER_PIPELINE_VERSION
    )

    @Test
    fun `iconShapeToComposeShape reutiliza la misma instancia por cada IconShape`() {
        for (shape in IconShape.entries) {
            val first = iconShapeToComposeShape(shape)
            val second = iconShapeToComposeShape(shape)
            assertSame("La forma $shape debe venir cacheada", first, second)
        }
    }

    @Test
    fun `FileIconDiskCache evita escanear el directorio en puts por debajo del limite`() {
        val dir = tempFolder.newFolder("disk-o1")
        val disk = FileIconDiskCache(cacheDir = dir, maxSizeBytes = 10_000L)

        disk.put(diskKey("com.a/.Main"), ByteArray(100) { 1 })
        disk.put(diskKey("com.b/.Main"), ByteArray(100) { 2 })
        disk.put(diskKey("com.c/.Main"), ByteArray(100) { 3 })

        assertEquals(
            "No debe disparar escaneos de evicción mientras no se supere maxSizeBytes",
            0,
            disk.evictionScanCount
        )
    }

    @Test
    fun `FileIconDiskCache actualiza el tamaño en memoria al reemplazar invalidar y evictar`() {
        val dir = tempFolder.newFolder("disk-replace")
        val disk = FileIconDiskCache(cacheDir = dir, maxSizeBytes = 250L)

        val k1 = diskKey("com.one/.Main")
        val k2 = diskKey("com.two/.Main")
        disk.put(k1, ByteArray(100) { 1 })
        Thread.sleep(15)
        disk.put(k2, ByteArray(100) { 2 })
        assertEquals(0, disk.evictionScanCount)

        // Reemplazamos k1 con 180 bytes -> total pasa a 280 (>250) -> debe disparar evicción y borrar k2
        Thread.sleep(15)
        disk.put(k1, ByteArray(180) { 3 })
        assertEquals(1, disk.evictionScanCount)
        assertNull("k2 debe evictarse cuando el reemplazo supera el límite", disk.get(k2))
        assertNotNull("k1 debe seguir existiendo con el nuevo tamaño", disk.get(k1))

        disk.invalidatePackage("com.one")
        disk.put(k2, ByteArray(100) { 4 })
        assertEquals("Después de invalidar no debe seguir contando el archivo borrado", 1, disk.evictionScanCount)

        disk.clear()
        disk.put(k1, ByteArray(200) { 5 })
        assertEquals("Después de clear no debe disparar evicción innecesaria", 1, disk.evictionScanCount)
    }

    @Test
    fun `CarpinchoHttpClient reutiliza OkHttpClient para timeouts frecuentes`() {
        val defaultApiClient = CarpinchoHttpClient.resolveClientForTimeouts(8_000L, 12_000L)
        val defaultApiClient2 = CarpinchoHttpClient.resolveClientForTimeouts(8_000L, 12_000L)
        assertSame(defaultApiClient, defaultApiClient2)

        val wttrClient = CarpinchoHttpClient.resolveClientForTimeouts(8_000L, 10_000L)
        val wttrClient2 = CarpinchoHttpClient.resolveClientForTimeouts(8_000L, 10_000L)
        assertSame(wttrClient, wttrClient2)

        val baseClient = CarpinchoHttpClient.resolveClientForTimeouts(10_000L, 15_000L)
        assertSame(CarpinchoHttpClient.defaultClient, baseClient)
    }

    @Test
    fun `WallpaperStorage calcula stats desde la lista detallada sin volver a listar wallpapers`() {
        val cacheDir = tempFolder.newFolder("wp-cache")
        val coilDir = File(cacheDir, "coil_cache").apply { mkdirs() }
        File(coilDir, "entry1").writeBytes(ByteArray(320) { 1 })
        File(cacheDir, "wallhaven_cache.json").writeBytes(ByteArray(80) { 2 })

        val saved = listOf(
            SavedWallpaperItem(
                file = File("/nonexistent/a.jpg"),
                uriString = "file:///nonexistent/a.jpg",
                width = 1080,
                height = 2400,
                fileSizeBytes = 1000L,
                lastModifiedMs = 1L
            ),
            SavedWallpaperItem(
                file = File("/nonexistent/b.jpg"),
                uriString = "file:///nonexistent/b.jpg",
                width = 1440,
                height = 3200,
                fileSizeBytes = 2500L,
                lastModifiedMs = 2L
            )
        )

        val stats = WallpaperStorage.storageStatsFromSaved(saved, cacheDir)
        assertEquals(3500L, stats.savedBytes)
        assertEquals(400L, stats.cacheBytes)
        assertEquals(2, stats.savedCount)
    }

    @Test
    fun `baseline-prof contiene las firmas actualizadas de HomeGridPage y PersistentDock`() {
        val profFile = File("src/main/baseline-prof.txt").takeIf { it.isFile }
            ?: File("app/src/main/baseline-prof.txt")
        assertTrue("Debe existir baseline-prof.txt", profFile.isFile)
        val content = profFile.readText()
        assertTrue(
            "HomeGridPage debe incluir el Float de labelFontSp antes de Modifier",
            content.contains("Ljava/lang/String;IFLandroidx/compose/ui/Modifier;Landroidx/compose/runtime/Composer;")
        )
        assertTrue(
            "PersistentDock debe incluir DockPlacement y dockCornerDp",
            content.contains("Lar/carpincho/launcher/domain/model/DockPlacement;I")
        )
    }
}
