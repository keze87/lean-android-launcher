/**
 * Qué hace: Pruebas TDD para la caché persistente en disco de íconos renderizados y su integración con IconPipelineEngine.
 * Cómo se usa: Ejecutar con ./gradlew testDebugUnitTest --tests "*IconDiskCacheTest".
 */
package ar.carpincho.launcher

import ar.carpincho.launcher.data.apps.FileIconDiskCache
import ar.carpincho.launcher.data.apps.ICON_RENDER_PIPELINE_VERSION
import ar.carpincho.launcher.data.apps.IconAppearanceProfile
import ar.carpincho.launcher.data.apps.IconDiskKey
import ar.carpincho.launcher.data.apps.IconPipelineEngine
import ar.carpincho.launcher.data.apps.IconResult
import ar.carpincho.launcher.data.apps.RenderedIcon
import ar.carpincho.launcher.domain.model.IconShape
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

class IconDiskCacheTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun key(
        componentKey: String = "com.a/.Main",
        lastUpdateTime: Long = 1000L,
        pipelineVersion: Int = ICON_RENDER_PIPELINE_VERSION,
        sizeBucketPx: Int = 192
    ) = IconDiskKey(
        componentKey = componentKey,
        userSerial = 0L,
        lastUpdateTime = lastUpdateTime,
        sizeBucketPx = sizeBucketPx,
        shape = IconShape.SQUIRCLE,
        useThemedIcons = false,
        themedBgColor = 0,
        themedFgColor = 0,
        legacyBgColor = 0,
        densityDpi = 420,
        pipelineVersion = pipelineVersion
    )

    @Test
    fun `escritura atomica y lectura sin dejar archivos temporales`() {
        val dir = tempFolder.newFolder("cache")
        val disk = FileIconDiskCache(cacheDir = dir, maxSizeBytes = 1024L * 1024L)
        val payload = byteArrayOf(1, 2, 3, 4, 5)
        val k = key()

        disk.put(k, payload)
        assertArrayEquals(payload, disk.get(k))

        val iconsDir = File(dir, "icons")
        val files = iconsDir.listFiles()?.toList().orEmpty()
        assertEquals(1, files.size)
        assertTrue(files.none { it.name.endsWith(".tmp") })
    }

    @Test
    fun `cambio de lastUpdateTime o pipelineVersion invalida la entrada en disco`() {
        val dir = tempFolder.newFolder("cache-ver")
        val disk = FileIconDiskCache(cacheDir = dir, maxSizeBytes = 1024L * 1024L)
        val payload = byteArrayOf(9, 8, 7)

        disk.put(key(lastUpdateTime = 100L, pipelineVersion = ICON_RENDER_PIPELINE_VERSION), payload)
        assertNull(disk.get(key(lastUpdateTime = 200L, pipelineVersion = ICON_RENDER_PIPELINE_VERSION)))
        assertNull(disk.get(key(lastUpdateTime = 100L, pipelineVersion = ICON_RENDER_PIPELINE_VERSION + 1)))
    }

    @Test
    fun `invalidatePackage borra solo los archivos del paquete indicado`() {
        val dir = tempFolder.newFolder("cache-pkg")
        val disk = FileIconDiskCache(cacheDir = dir, maxSizeBytes = 1024L * 1024L)
        val kA = key(componentKey = "com.alpha/.Main")
        val kB = key(componentKey = "com.beta/.Main")

        disk.put(kA, byteArrayOf(1, 2))
        disk.put(kB, byteArrayOf(3, 4))

        disk.invalidatePackage("com.alpha")
        assertNull(disk.get(kA))
        assertNotNull(disk.get(kB))
    }

    @Test
    fun `eviccion LRU respeta el limite maximo en bytes`() {
        val dir = tempFolder.newFolder("cache-lru")
        val disk = FileIconDiskCache(cacheDir = dir, maxSizeBytes = 250L)
        val k1 = key(componentKey = "com.one/.Main")
        val k2 = key(componentKey = "com.two/.Main")
        val k3 = key(componentKey = "com.three/.Main")

        disk.put(k1, ByteArray(100) { 1 })
        Thread.sleep(15)
        disk.put(k2, ByteArray(100) { 2 })
        Thread.sleep(15)
        // Tocamos k1 para que k2 sea el menos reciente
        assertNotNull(disk.get(k1))
        Thread.sleep(15)
        disk.put(k3, ByteArray(100) { 3 })

        assertNull("k2 debería evictarse por LRU", disk.get(k2))
        assertNotNull("k1 debería sobrevivir por acceso reciente", disk.get(k1))
        assertNotNull("k3 recién escrito debe existir", disk.get(k3))
    }

    @Test
    fun `IconPipelineEngine consulta memoria luego disco y recien despues renderiza`() = runTest {
        val dir = tempFolder.newFolder("cache-engine")
        val disk = FileIconDiskCache(cacheDir = dir, maxSizeBytes = 1024L * 1024L)
        val renders = AtomicInteger(0)

        fun buildEngine() = IconPipelineEngine<String>(
            cacheSizeKb = 1024,
            isLowRam = false,
            maxConcurrency = 2,
            ioDispatcher = Dispatchers.Default.limitedParallelism(2),
            diskStore = disk,
            encodeForDisk = { it.toByteArray(Charsets.UTF_8) },
            decodeFromDisk = { it.toString(Charsets.UTF_8) },
            diskKeyProvider = { params, _ ->
                key(componentKey = params.componentKey, sizeBucketPx = params.sizePx)
            },
            renderFn = { params ->
                renders.incrementAndGet()
                RenderedIcon("bmp-${params.componentKey}", IconAppearanceProfile.THEME_INDEPENDENT, sizeKb = 16)
            }
        )

        val engine1 = buildEngine()
        val r1 = engine1.loadIconResult("com.warm/.Main", IconShape.SQUIRCLE, false, 0, 0, 0, 192)
        assertTrue(r1 is IconResult.Loaded)
        assertEquals(1, renders.get())
        engine1.close()

        // Nuevo proceso / motor con memoria fría pero disco caliente -> 0 renders
        val engine2 = buildEngine()
        val r2 = engine2.loadIconResult("com.warm/.Main", IconShape.SQUIRCLE, false, 0, 0, 0, 192)
        assertTrue(r2 is IconResult.Loaded)
        assertEquals("bmp-com.warm/.Main", (r2 as IconResult.Loaded).value)
        assertEquals(1, renders.get())
        // Promovido a memoria
        assertNotNull(engine2.getCached("com.warm/.Main", IconShape.SQUIRCLE, false, 0, 0, 0, 192))
        engine2.close()
    }

    @Test
    fun `escritura en disco asincrona no bloquea loadIconResult y limpia recursos en fallback`() = runBlocking {
        val dir = tempFolder.newFolder("cache-async-disk")
        val disk = FileIconDiskCache(cacheDir = dir, maxSizeBytes = 1024L * 1024L)
        val writeGate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val writeFinished = kotlinx.coroutines.CompletableDeferred<Unit>()
        val discarded = AtomicInteger(0)
        val encoded = AtomicInteger(0)

        val engine = IconPipelineEngine<String>(
            cacheSizeKb = 1024,
            isLowRam = false,
            maxConcurrency = 2,
            ioDispatcher = Dispatchers.Default.limitedParallelism(2),
            diskWriteDispatcher = kotlinx.coroutines.Dispatchers.IO.limitedParallelism(1),
            diskStore = disk,
            encodeForDisk = null,
            decodeFromDisk = { it.toString(Charsets.UTF_8) },
            diskKeyProvider = { params, _ ->
                key(componentKey = params.componentKey, sizeBucketPx = params.sizePx)
            },
            renderFn = { params ->
                if (params.componentKey.startsWith("com.fallback/")) {
                    RenderedIcon(
                        value = "fallback",
                        profile = IconAppearanceProfile.LEGACY_USES_BG_FALLBACK,
                        sizeKb = 16,
                        isFallback = true,
                        encodeForDiskAsync = {
                            encoded.incrementAndGet()
                            "fallback".toByteArray(Charsets.UTF_8)
                        },
                        onDiscardDiskWrite = { discarded.incrementAndGet() }
                    )
                } else {
                    RenderedIcon(
                        value = "bmp-${params.componentKey}",
                        profile = IconAppearanceProfile.THEME_INDEPENDENT,
                        sizeKb = 16,
                        encodeForDiskAsync = {
                            kotlinx.coroutines.runBlocking { writeGate.await() }
                            encoded.incrementAndGet()
                            val bytes = "bmp-${params.componentKey}".toByteArray(Charsets.UTF_8)
                            writeFinished.complete(Unit)
                            bytes
                        },
                        onDiscardDiskWrite = { discarded.incrementAndGet() }
                    )
                }
            }
        )

        // loadIconResult debe devolver Loaded ANTES de que writeGate se libere
        val loaded = engine.loadIconResult("com.async/.Main", IconShape.SQUIRCLE, false, 0, 0, 0, 192)
        assertTrue(loaded is IconResult.Loaded)
        assertFalse(writeFinished.isCompleted)
        assertEquals(0, discarded.get())

        // Un fallback descarta inmediatamente el write pendiente sin codificar
        val fb = engine.loadIconResult("com.fallback/.Main", IconShape.SQUIRCLE, false, 0, 0, 0, 192)
        assertTrue(fb is IconResult.Fallback)
        assertEquals(1, discarded.get())
        assertEquals(0, encoded.get())

        // Liberamos el gate y esperamos a que termine la escritura en background
        writeGate.complete(Unit)
        kotlinx.coroutines.withTimeout(3_000L) { writeFinished.await() }
        // Pequeño respiro para que diskStore.put() y onDiscardDiskWrite() cierren el finally
        kotlinx.coroutines.withTimeout(3_000L) {
            while (disk.get(key("com.async/.Main", sizeBucketPx = 192)) == null || discarded.get() < 2) {
                kotlinx.coroutines.delay(10L)
            }
        }
        assertEquals(1, encoded.get())
        assertEquals(2, discarded.get())
        engine.close()
    }
}
