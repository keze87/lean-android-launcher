/**
 * Qué hace: Tests unitarios de normalización, seguridad de URLs y descarga atómica en WallpaperStorage.
 * Cómo se usa: Ejecutar ./gradlew testDebugUnitTest para validar políticas HTTPS y guardado de fondos.
 */
package ar.carpincho.launcher

import ar.carpincho.launcher.data.wallhaven.WallpaperStorage
import ar.carpincho.launcher.data.wallhaven.deterministicWallpaperFilename
import ar.carpincho.launcher.data.wallhaven.extensionFromMimeType
import ar.carpincho.launcher.data.wallhaven.wallpaperFileExtension
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files

class WallpaperStorageTest {
    @Test
    fun `wallpaper extension ignores query and fragment suffix`() {
        assertEquals("jpg", wallpaperFileExtension("https://example.com/wallpaper.jpg?size=large#top"))
    }

    @Test
    fun `wallpaper extension is normalized to lowercase`() {
        assertEquals("png", wallpaperFileExtension("https://example.com/wallpaper.PNG"))
        assertEquals("webp", wallpaperFileExtension("https://example.com/wallpaper.WeBp"))
    }

    @Test
    fun `unknown wallpaper extension defaults to jpg`() {
        assertEquals("jpg", wallpaperFileExtension("https://example.com/wallpaper.gif"))
    }

    @Test
    fun `mime type mapping handles standard image formats`() {
        assertEquals("jpg", extensionFromMimeType("image/jpeg"))
        assertEquals("png", extensionFromMimeType("image/png; charset=utf-8"))
        assertEquals("webp", extensionFromMimeType("image/webp"))
        assertNull(extensionFromMimeType("application/pdf"))
    }

    @Test
    fun `deterministic filename avoids collisions for different urls`() {
        val a = deterministicWallpaperFilename("https://w.wallhaven.cc/full/aa/wallhaven-aa1111.jpg", "jpg")
        val b = deterministicWallpaperFilename("https://w.wallhaven.cc/full/aa/wallhaven-aa2222.jpg", "jpg")
        assertNotEquals(a, b)
        assertEquals(a, deterministicWallpaperFilename("https://w.wallhaven.cc/full/aa/wallhaven-aa1111.jpg", "jpg"))
    }

    @Test
    fun `pruneOldWallpapersInDir poda por bytes conservando protegidos importados y resolviendo empates`() {
        val dir = Files.createTempDirectory("carpincho-prune-test").toFile()
        try {
            // 4 archivos de 100 bytes cada uno (400 bytes total), tope 250 bytes -> debe borrar los no protegidos más viejos
            val protectedOld = File(dir, "wh-protected.jpg").apply {
                writeBytes(ByteArray(100) { 1 })
                setLastModified(1_000L)
            }
            val tieA = File(dir, "wh-a.jpg").apply {
                writeBytes(ByteArray(100) { 2 })
                setLastModified(2_000L)
            }
            val tieB = File(dir, "wh-b.jpg").apply {
                writeBytes(ByteArray(100) { 3 })
                setLastModified(2_000L)
            }
            val importedOld = File(dir, "import-userphoto.jpg").apply {
                writeBytes(ByteArray(100) { 4 })
                setLastModified(500L)
            }
            val recent = File(dir, "wh-recent.jpg").apply {
                writeBytes(ByteArray(100) { 5 })
                setLastModified(5_000L)
            }

            // Total = 500 bytes, tope = 300 bytes -> necesita liberar >= 200 bytes (2 archivos)
            // Orden de borrado esperado: tieA (2000ms, "wh-a") y tieB (2000ms, "wh-b"), conservando protectedOld, importedOld y recent
            val deleted = WallpaperStorage.pruneOldWallpapersInDir(
                directory = dir,
                keepFilenames = setOf("wh-protected.jpg"),
                maxBytes = 300L
            )

            assertEquals(2, deleted)
            assertTrue("El fondo protegido no debe borrarse", protectedOld.exists())
            assertTrue("Las imágenes importadas por el usuario no deben podarse automáticamente", importedOld.exists())
            assertFalse("En empate de timestamp se poda primero determinísticamente (wh-a)", tieA.exists())
            assertFalse("Se poda wh-b para bajar del tope de bytes", tieB.exists())
            assertTrue("El más reciente se conserva", recent.exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `isAllowedWallpaperUrl solo permite https hacia hosts oficiales de wallhaven`() {
        assertTrue(WallpaperStorage.isAllowedWallpaperUrl("https://w.wallhaven.cc/full/aa/wallhaven-aa1111.jpg"))
        assertTrue(WallpaperStorage.isAllowedWallpaperUrl("https://th.wallhaven.cc/lg/aa/aa1111.jpg"))
        assertTrue(WallpaperStorage.isAllowedWallpaperUrl("https://wallhaven.cc/w/aa1111"))

        assertFalse("Debe rechazar HTTP plano", WallpaperStorage.isAllowedWallpaperUrl("http://w.wallhaven.cc/full/aa/a.jpg"))
        assertFalse("Debe rechazar hosts externos", WallpaperStorage.isAllowedWallpaperUrl("https://evil.example.com/a.jpg"))
        assertFalse("Debe rechazar suplantación de subdominio", WallpaperStorage.isAllowedWallpaperUrl("https://w.wallhaven.cc.evil.com/a.jpg"))
        assertFalse("Debe rechazar credenciales embebidas", WallpaperStorage.isAllowedWallpaperUrl("https://user@w.wallhaven.cc/a.jpg"))
    }

    @Test
    fun `listSavedInDir ordena del mas reciente al mas viejo y descarta archivos invalidos`() {
        val dir = Files.createTempDirectory("carpincho-gallery-list-test").toFile()
        try {
            val oldImg = File(dir, "old.jpg").apply {
                writeBytes(byteArrayOf(1, 2, 3))
                setLastModified(1_000L)
            }
            val newImg = File(dir, "new.png").apply {
                writeBytes(byteArrayOf(4, 5, 6))
                setLastModified(5_000L)
            }
            File(dir, "empty.jpg").writeBytes(byteArrayOf())
            File(dir, "notes.txt").writeText("no soy imagen")

            val listed = WallpaperStorage.listSavedInDir(dir)
            assertEquals(listOf(newImg.name, oldImg.name), listed.map { it.name })
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `deleteInDir borra archivo valido y rechaza archivos fuera del directorio`() {
        val dir = Files.createTempDirectory("carpincho-gallery-del-test").toFile()
        val outsideDir = Files.createTempDirectory("carpincho-gallery-outside-test").toFile()
        try {
            val target = File(dir, "wall.webp").apply { writeBytes(byteArrayOf(1, 2, 3)) }
            val outside = File(outsideDir, "secret.webp").apply { writeBytes(byteArrayOf(9, 9)) }

            assertFalse(WallpaperStorage.deleteInDir(dir, outside))
            assertTrue(outside.exists())

            assertTrue(WallpaperStorage.deleteInDir(dir, target))
            assertFalse(target.exists())
        } finally {
            dir.deleteRecursively()
            outsideDir.deleteRecursively()
        }
    }

    @Test
    fun `cache de fondos online es de 100 MB y umbral de aviso se alinea con tope de 500 MB`() {
        assertEquals(100L * 1024L * 1024L, CarpinchoApplication.ONLINE_WALLPAPER_DISK_CACHE_BYTES)
        assertEquals(500L * 1024L * 1024L, WallpaperStorage.DEFAULT_MAX_SAVED_WALLPAPERS_BYTES)
        assertFalse(WallpaperStorage.shouldWarnBeforeSavingMoreWallpapers(0L))
        assertFalse(WallpaperStorage.shouldWarnBeforeSavingMoreWallpapers(499L * 1024L * 1024L))
        assertTrue(WallpaperStorage.shouldWarnBeforeSavingMoreWallpapers(500L * 1024L * 1024L))
        assertTrue(WallpaperStorage.shouldWarnBeforeSavingMoreWallpapers(700L * 1024L * 1024L))
    }

    @Test
    fun `A4 cleanupOrphanTempFilesInDir borra tmp mayores a 1 hora y conserva recientes e imagenes`() {
        val dir = Files.createTempDirectory("carpincho-tmp-cleanup").toFile()
        try {
            val now = 10_000_000L
            val oldTmp = File(dir, "wallpaper-111.tmp").apply {
                writeBytes(byteArrayOf(1, 2, 3))
                setLastModified(now - 61L * 60_000L)
            }
            val freshTmp = File(dir, "wallpaper-222.tmp").apply {
                writeBytes(byteArrayOf(4, 5, 6))
                setLastModified(now - 10L * 60_000L)
            }
            val savedImg = File(dir, "wh-keep.jpg").apply {
                writeBytes(byteArrayOf(7, 8, 9))
                setLastModified(now - 120L * 60_000L)
            }

            val deleted = WallpaperStorage.cleanupOrphanTempFilesInDir(dir, nowMs = now)

            assertEquals(1, deleted)
            assertFalse("El .tmp huérfano viejo debe eliminarse", oldTmp.exists())
            assertTrue("El .tmp reciente en progreso debe conservarse", freshTmp.exists())
            assertTrue("Las imágenes guardadas nunca deben borrarse", savedImg.exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `A5 importar el mismo stream dos veces no duplica archivo devuelve alreadyExisted y actualiza lastModified`() {
        val dir = Files.createTempDirectory("carpincho-import-dedup").toFile()
        try {
            val payload = byteArrayOf(10, 20, 30, 40, 50)
            var clock = 1_000L
            val first = WallpaperStorage.importFromStreamInDir(
                directory = dir,
                extension = "png",
                input = ByteArrayInputStream(payload),
                nowMs = { clock },
                imageValidator = { true }
            )
            assertTrue(first is ar.carpincho.launcher.domain.model.WallpaperSaveResult.Success)
            val firstSuccess = first as ar.carpincho.launcher.domain.model.WallpaperSaveResult.Success
            assertFalse(firstSuccess.alreadyExisted)
            assertTrue(firstSuccess.file.name.startsWith("import-"))
            assertTrue(firstSuccess.file.name.endsWith(".png"))
            assertEquals(1_000L, firstSuccess.file.lastModified())

            clock = 9_000L
            val second = WallpaperStorage.importFromStreamInDir(
                directory = dir,
                extension = "png",
                input = ByteArrayInputStream(payload),
                nowMs = { clock },
                imageValidator = { true }
            )
            assertTrue(second is ar.carpincho.launcher.domain.model.WallpaperSaveResult.Success)
            val secondSuccess = second as ar.carpincho.launcher.domain.model.WallpaperSaveResult.Success
            assertTrue("Debe detectar que ya existía por hash de contenido", secondSuccess.alreadyExisted)
            assertEquals(firstSuccess.file.name, secondSuccess.file.name)
            assertEquals(9_000L, secondSuccess.file.lastModified())
            assertEquals(1, WallpaperStorage.listSavedInDir(dir).size)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `C2 followAllowedRedirects valida cada salto antes de conectar y corta en maximo 3 saltos`() {
        val visited = mutableListOf<String>()
        val blocked = WallpaperStorage.followAllowedRedirects(
            startUrl = "https://w.wallhaven.cc/full/aa/wallhaven-aa1111.jpg",
            maxRedirects = 3,
            step = { current ->
                visited += current
                WallpaperStorage.RedirectStep.Redirect("https://evil.example.com/payload.jpg")
            }
        )
        assertTrue("Debe rechazar host externo sin conectarse a él", blocked is WallpaperStorage.RedirectResolution.Blocked)
        assertEquals(listOf("https://w.wallhaven.cc/full/aa/wallhaven-aa1111.jpg"), visited)

        val tooManyHops = WallpaperStorage.followAllowedRedirects(
            startUrl = "https://wallhaven.cc/w/aa1111",
            maxRedirects = 3,
            step = {
                WallpaperStorage.RedirectStep.Redirect("https://w.wallhaven.cc/full/aa/wallhaven-aa1111.jpg")
            }
        )
        assertTrue("Debe cortar al superar 3 redirecciones", tooManyHops is WallpaperStorage.RedirectResolution.TooManyRedirects)
    }

    @Test
    fun `C3 findSavedByStemInDir reutiliza archivo existente aunque difiera la extension`() {
        val dir = Files.createTempDirectory("carpincho-stem-test").toFile()
        try {
            val url = "https://w.wallhaven.cc/full/aa/wallhaven-aa1111.jpg"
            val stem = deterministicWallpaperFilename(url, "jpg").substringBeforeLast('.')
            val actualPng = File(dir, "$stem.png").apply {
                writeBytes(byteArrayOf(1, 2, 3, 4))
            }

            val found = WallpaperStorage.findSavedByStemInDir(dir, stem, validator = { it.length() > 0L })
            assertEquals(actualPng.name, found?.name)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `D8 cacheBytesIn suma archivos de coil_cache y wallhaven_cache json`() {
        val cacheRoot = Files.createTempDirectory("carpincho-cache-stats").toFile()
        try {
            val coilDir = File(cacheRoot, "coil_cache").apply { mkdirs() }
            File(coilDir, "a.0").writeBytes(ByteArray(1_200))
            File(coilDir, "b.0").writeBytes(ByteArray(800))
            File(cacheRoot, "wallhaven_cache.json").writeBytes(ByteArray(500))
            File(cacheRoot, "wttr_cache.json").writeBytes(ByteArray(9_999))

            assertEquals(2_500L, WallpaperStorage.cacheBytesIn(cacheRoot))
        } finally {
            cacheRoot.deleteRecursively()
        }
    }

    @Test
    fun `resolveImageDimensionsCached reutiliza dimensiones cacheadas cuando no cambia tamano ni fecha`() {
        val dir = Files.createTempDirectory("carpincho-dim-cache").toFile()
        try {
            val file = File(dir, "wall.jpg").apply {
                writeBytes(byteArrayOf(1, 2, 3, 4))
                setLastModified(10_000L)
            }
            var decodeCalls = 0
            val first = WallpaperStorage.resolveImageDimensionsCached(file) {
                decodeCalls++
                1920 to 1080
            }
            val second = WallpaperStorage.resolveImageDimensionsCached(file) {
                decodeCalls++
                1920 to 1080
            }
            assertEquals(1920 to 1080, first)
            assertEquals(1920 to 1080, second)
            assertEquals(1, decodeCalls)

            // Si cambia el contenido o lastModified debe decodificar de nuevo
            file.writeBytes(byteArrayOf(1, 2, 3, 4, 5, 6))
            file.setLastModified(20_000L)
            val third = WallpaperStorage.resolveImageDimensionsCached(file) {
                decodeCalls++
                2560 to 1440
            }
            assertEquals(2560 to 1440, third)
            assertEquals(2, decodeCalls)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `CarpinchoHttpClient valida hosts permitidos en redirecciones HTTPS`() {
        val allowed = setOf("wallhaven.cc", "w.wallhaven.cc", "th.wallhaven.cc")
        val ok = ar.carpincho.launcher.data.network.CarpinchoHttpClient.resolveAllowedRedirect(
            baseUrl = "https://w.wallhaven.cc/full/123.jpg",
            locationHeader = "https://th.wallhaven.cc/small/123.jpg",
            allowedHosts = allowed
        )
        assertEquals("https://th.wallhaven.cc/small/123.jpg", ok)

        var rejectedHttp = false
        try {
            ar.carpincho.launcher.data.network.CarpinchoHttpClient.resolveAllowedRedirect(
                baseUrl = "https://w.wallhaven.cc/full/123.jpg",
                locationHeader = "http://w.wallhaven.cc/full/123.jpg",
                allowedHosts = allowed
            )
        } catch (_: IOException) {
            rejectedHttp = true
        }
        assertTrue(rejectedHttp)

        var rejectedHost = false
        try {
            ar.carpincho.launcher.data.network.CarpinchoHttpClient.resolveAllowedRedirect(
                baseUrl = "https://w.wallhaven.cc/full/123.jpg",
                locationHeader = "https://evil.example.com/123.jpg",
                allowedHosts = allowed
            )
        } catch (_: IOException) {
            rejectedHost = true
        }
        assertTrue(rejectedHost)
    }
}
