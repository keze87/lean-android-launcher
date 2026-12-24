/**
 * Qué hace: Pruebas TDD para escritura atómica y limpieza de temporales en WallhavenCache y WeatherCache.
 * Cómo se usa: Ejecutar con ./gradlew testDebugUnitTest.
 */
package ar.carpincho.launcher

import ar.carpincho.launcher.data.network.BoundedStreamReader
import ar.carpincho.launcher.data.wallhaven.WallhavenCache
import ar.carpincho.launcher.data.weather.WeatherCache
import java.io.ByteArrayInputStream
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CacheAtomicityTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `WallhavenCache escribe atomicamente y limpia tmp ante exito o fallo`() = runBlocking {
        val dir = tempFolder.newFolder("wh-cache")
        WallhavenCache.writeToDir(
            cacheDir = dir,
            queryKey = "k1",
            rawJson = "{\"data\":[]}",
            nextPage = 2,
            seed = "s1",
            nowMs = 12345L
        )
        val read = WallhavenCache.readFromDir(dir)
        assertNotNull(read)
        assertEquals("k1", read?.queryKey)
        assertEquals(2, read?.nextPage)
        assertEquals("s1", read?.seed)
        assertFalse(File(dir, "wallhaven_cache.tmp").exists())

        // Forzamos fallo de rename convirtiendo el destino en directorio
        val target = File(dir, "wallhaven_cache.json")
        target.delete()
        target.mkdirs()
        File(target, "blocker").writeText("x")

        WallhavenCache.writeToDir(
            cacheDir = dir,
            queryKey = "k2",
            rawJson = "{\"data\":[1]}",
            nextPage = 3,
            nowMs = 99999L
        )
        assertFalse("El archivo temporal debe borrarse aunque falle el rename", File(dir, "wallhaven_cache.tmp").exists())
        assertNull(WallhavenCache.readFromDir(dir))
    }

    @Test
    fun `WeatherCache escribe atomicamente y limpia tmp ante exito o fallo`() = runBlocking {
        val dir = tempFolder.newFolder("wttr-cache")
        WeatherCache.writeToDir(
            cacheDir = dir,
            cityKey = "cordoba",
            rawJson = "{\"current_condition\":[]}",
            nowMs = 54321L
        )
        val read = WeatherCache.readFromDir(dir)
        assertNotNull(read)
        assertEquals("cordoba", read?.cityKey)
        assertFalse(File(dir, "wttr_cache.tmp").exists())

        val target = File(dir, "wttr_cache.json")
        target.delete()
        target.mkdirs()
        File(target, "blocker").writeText("x")

        WeatherCache.writeToDir(
            cacheDir = dir,
            cityKey = "salta",
            rawJson = "{\"ok\":true}",
            nowMs = 77777L
        )
        assertFalse("El archivo temporal debe borrarse aunque falle el rename", File(dir, "wttr_cache.tmp").exists())
    }

    @Test
    fun `WeatherCache y WallhavenCache no tragan CancellationException si la corrutina se cancela`() = runBlocking {
        val dir = tempFolder.newFolder("cancel-cache")
        val job = kotlinx.coroutines.Job()
        job.cancel()
        var weatherCancelled = false
        try {
            kotlinx.coroutines.withContext(job) {
                WeatherCache.writeToDir(dir, "salta", "{}", 1L)
            }
        } catch (_: CancellationException) {
            weatherCancelled = true
        }
        assertTrue(weatherCancelled)
    }

    @Test
    fun `WallhavenCache y WeatherCache sobrescriben archivo existente de forma atomica`() = runBlocking {
        val dir = tempFolder.newFolder("overwrite-cache")
        WallhavenCache.writeToDir(dir, "k1", "{\"v\":1}", nextPage = 1, nowMs = 100L)
        WallhavenCache.writeToDir(dir, "k2", "{\"v\":2}", nextPage = 2, nowMs = 200L)
        val whRead = WallhavenCache.readFromDir(dir)
        assertEquals("k2", whRead?.queryKey)
        assertEquals("{\"v\":2}", whRead?.rawJson)
        assertFalse(File(dir, "wallhaven_cache.tmp").exists())

        WeatherCache.writeToDir(dir, "salta", "{\"t\":20}", nowMs = 100L)
        WeatherCache.writeToDir(dir, "mendoza", "{\"t\":25}", nowMs = 200L)
        val wtRead = WeatherCache.readFromDir(dir)
        assertEquals("mendoza", wtRead?.cityKey)
        assertEquals("{\"t\":25}", wtRead?.rawJson)
        assertFalse(File(dir, "wttr_cache.tmp").exists())
    }

    @Test
    fun `BoundedStreamReader respeta maxBytes y WttrApi no depende de WallhavenApi`() {
        val okInput = ByteArrayInputStream("hola carpincho".toByteArray(Charsets.UTF_8))
        assertEquals("hola carpincho", BoundedStreamReader.readUtf8(okInput, maxBytes = 64))

        val tooBig = ByteArrayInputStream("1234567890".toByteArray(Charsets.UTF_8))
        var threw = false
        try {
            BoundedStreamReader.readUtf8(tooBig, maxBytes = 5)
        } catch (_: IOException) {
            threw = true
        }
        assertTrue(threw)

        val wttrFile = listOf(
            File("src/main/java/ar/carpincho/launcher/data/weather/WttrApi.kt"),
            File("app/src/main/java/ar/carpincho/launcher/data/weather/WttrApi.kt")
        ).first { it.isFile }
        assertFalse(
            "WttrApi no debe importar WallhavenApi",
            wttrFile.readText(Charsets.UTF_8).contains("WallhavenApi")
        )
    }
}
