/**
 * Qué hace: Pruebas TDD para WallhavenApi (sin restricción de aspect ratio, resolución mínima flexible y paginación).
 * Cómo se usa: Ejecutar con ./gradlew testDebugUnitTest.
 */
package ar.carpincho.launcher

import ar.carpincho.launcher.data.wallhaven.WallhavenApi
import ar.carpincho.launcher.data.wallhaven.WallhavenCache
import ar.carpincho.launcher.domain.model.VALID_ROTATE_INTERVALS
import ar.carpincho.launcher.domain.model.WallhavenCategory
import ar.carpincho.launcher.domain.model.WallhavenFilter
import ar.carpincho.launcher.domain.model.WallhavenResult
import ar.carpincho.launcher.domain.model.normalizeRotateMinutes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.IOException

class WallhavenApiTest {

    @Test
    fun `url de wallhaven nunca restringe aspect ratio y usa una sola dimension minima para no excluir verticales`() {
        val defaultFilter = WallhavenFilter()
        val defaultUrl = WallhavenApi.buildSearchUrl(defaultFilter)
        assertTrue("El filtro por defecto debe usar atleast=1080x1080", defaultUrl.contains("atleast=1080x1080"))

        val filter = WallhavenFilter(
            query = "carpincho",
            categories = setOf(WallhavenCategory.GENERAL, WallhavenCategory.ANIME),
            sorting = "toplist",
            minDimension = 1080,
            apiKey = "abc",
            page = 2
        )
        val url = WallhavenApi.buildSearchUrl(filter)
        assertFalse("No debe limitar ratios=", url.contains("ratios="))
        assertTrue(url.contains("atleast=1080x1080"))
        assertTrue(url.contains("categories=110"))
        assertTrue(url.contains("page=2"))
        assertTrue(url.contains("q=carpincho"))
        assertFalse("La API key no debe viajar en la URL", url.contains("apikey="))
        assertEquals("abc", WallhavenApi.buildRequestHeaders(filter)["X-API-Key"])
        assertTrue(WallhavenApi.buildRequestHeaders(filter.copy(apiKey = "")).isEmpty())

        val secretFilter = filter.copy(apiKey = "secret-key-123")
        val cacheKey = WallhavenApi.buildCacheQueryKey(secretFilter)
        assertFalse(
            "La queryKey de caché no debe contener la API key en texto plano",
            cacheKey.contains("secret-key-123")
        )
        assertNotEquals(
            "El modo de una sola dimensión debe diferenciar la caché respecto del tamaño anterior",
            WallhavenApi.buildCacheQueryKey(filter.copy(minDimension = 720)),
            cacheKey
        )

        val noMinUrl = WallhavenApi.buildSearchUrl(filter.copy(minDimension = 0, query = ""))
        assertFalse(noMinUrl.contains("atleast="))
        assertFalse(noMinUrl.contains("q="))
    }

    @Test
    fun `A7 buildSearchUrl incluye seed solo cuando sorting es random y page mayor a 1`() {
        val randomPage2 = WallhavenFilter(sorting = "random", page = 2, seed = "YmdCUP")
        val urlPage2 = WallhavenApi.buildSearchUrl(randomPage2)
        assertTrue(urlPage2.contains("sorting=random"))
        assertTrue(urlPage2.contains("page=2"))
        assertTrue(urlPage2.contains("seed=YmdCUP"))

        val randomPage1 = randomPage2.copy(page = 1)
        assertFalse(
            "Página 1 aleatoria no debe fijar seed viejo",
            WallhavenApi.buildSearchUrl(randomPage1).contains("seed=")
        )

        val toplistPage2 = randomPage2.copy(sorting = "toplist")
        assertFalse(
            "Otros ordenamientos no deben enviar seed",
            WallhavenApi.buildSearchUrl(toplistPage2).contains("seed=")
        )
    }

    @Test
    fun `parseSearchJson acepta cualquier relacion de aspecto incluyendo vertical y ultrawide`() {
        val json = """
            {
              "data": [
                {
                  "id": "vert1",
                  "path": "https://w.wallhaven.cc/v.jpg",
                  "dimension_x": 1080,
                  "dimension_y": 2400,
                  "ratio": "0.45",
                  "category": "general",
                  "file_size": 500000,
                  "thumbs": {"large": "https://th.wallhaven.cc/v.jpg"}
                },
                {
                  "id": "ultra1",
                  "path": "https://w.wallhaven.cc/u.png",
                  "dimension_x": 3440,
                  "dimension_y": 1440,
                  "ratio": "2.39",
                  "category": "anime",
                  "file_size": 1200000,
                  "thumbs": {"large": "https://th.wallhaven.cc/u.png"}
                }
              ],
              "meta": {"current_page": 1, "last_page": 5, "total": 120, "seed": "AbC123"}
            }
        """.trimIndent()

        val result = WallhavenApi.parseSearchJson(json)
        assertTrue(result is WallhavenResult.Success)
        val page = (result as WallhavenResult.Success).page
        assertEquals(2, page.items.size)
        assertEquals(1080, page.items[0].width)
        assertEquals(2400, page.items[0].height)
        assertEquals(3440, page.items[1].width)
        assertEquals(5, page.lastPage)
        assertEquals(120, page.total)
        assertEquals("AbC123", page.seed)

        val nullSeedJson = json.replace(""""seed": "AbC123"""", """"seed": null""")
        val nullSeedResult = WallhavenApi.parseSearchJson(nullSeedJson) as WallhavenResult.Success
        assertEquals("", nullSeedResult.page.seed)
    }

    @Test
    fun `parseSearchJson devuelve Empty con lista vacia y Error no reintentable con json roto`() {
        assertEquals(WallhavenResult.Empty, WallhavenApi.parseSearchJson("""{"data": []}"""))
        val bad = WallhavenApi.parseSearchJson("{oops")
        assertTrue(bad is WallhavenResult.Error && !bad.retryable)
    }

    @Test
    fun `WallhavenCache nextRotatingPage rota dentro de lastPage y vuelve a 1`() {
        assertEquals(2, WallhavenCache.nextRotatingPage(currentPage = 1, lastPage = 5))
        assertEquals(1, WallhavenCache.nextRotatingPage(currentPage = 5, lastPage = 5))
        assertEquals(1, WallhavenCache.nextRotatingPage(currentPage = 10, lastPage = 25))
    }

    @Test
    fun `WallhavenFilter describeSummary resume consulta categorias orden resolucion y pureza SFW`() {
        val filter = WallhavenFilter(
            query = "capybara",
            categories = setOf(WallhavenCategory.GENERAL, WallhavenCategory.ANIME),
            sorting = "toplist",
            minDimension = 1080,
            apiKey = "key"
        )
        val summary = filter.describeSummary()
        assertTrue(summary.contains("capybara"))
        assertTrue(summary.contains("General"))
        assertTrue(summary.contains("Anime"))
        assertTrue(summary.contains("Top List"))
        assertTrue(summary.contains("1080×1080"))
        assertTrue(summary.contains("SFW"))

        val openFilter = WallhavenFilter(
            query = "",
            categories = setOf(WallhavenCategory.PEOPLE),
            sorting = "random",
            minDimension = 0
        )
        val openSummary = openFilter.describeSummary()
        assertTrue(openSummary.contains("Personas"))
        assertTrue(openSummary.contains("Aleatorio"))
        assertTrue(openSummary.contains("Sin mínimo"))
        assertTrue(openSummary.contains("SFW"))
    }

    @Test
    fun `B6 intervalo minimo de rotacion automatica es 5 minutos`() {
        val positiveMinutes = VALID_ROTATE_INTERVALS.map { it.first }.filter { it > 0 }
        assertTrue("El mínimo positivo debe ser 5 min", positiveMinutes.minOrNull() == 5)
        assertEquals(5, normalizeRotateMinutes(1))
        assertEquals(5, normalizeRotateMinutes(5))
        assertEquals(0, normalizeRotateMinutes(0))
    }

    @Test
    fun `readStreamBounded acepta hasta 2MB y corta lecturas mayores`() {
        val exactLimit = ByteArray(2 * 1024 * 1024) { 'a'.code.toByte() }
        val ok = WallhavenApi.readStreamBounded(ByteArrayInputStream(exactLimit))
        assertEquals(2 * 1024 * 1024, ok.length)

        val overLimit = ByteArray(2 * 1024 * 1024 + 1) { 'a'.code.toByte() }
        var threw = false
        try {
            WallhavenApi.readStreamBounded(ByteArrayInputStream(overLimit))
        } catch (_: IOException) {
            threw = true
        }
        assertTrue("Debe rechazar respuestas mayores a 2 MB", threw)
    }
}
