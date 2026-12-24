/**
 * Qué hace: Cliente HTTP y parser JSON para Wallhaven sin imponer relación de aspecto fija.
 * Cómo se usa: Llamar a fetchWallhavenRaw y parseSearchJson desde corrutinas en LauncherViewModel o WallhavenBrowserSheet.
 */
package ar.carpincho.launcher.data.wallhaven

import ar.carpincho.launcher.data.network.BoundedStreamReader
import ar.carpincho.launcher.data.network.CarpinchoHttpClient
import ar.carpincho.launcher.domain.model.WallhavenFilter
import ar.carpincho.launcher.domain.model.WallhavenPageResult
import ar.carpincho.launcher.domain.model.WallhavenResult
import ar.carpincho.launcher.domain.model.WallpaperItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.io.InputStream
import java.net.SocketTimeoutException
import java.net.URLEncoder
import java.net.UnknownHostException
import java.security.MessageDigest

object WallhavenApi {

    private const val USER_AGENT = "ElLauncherDelCarpincho/2.0 (Android)"
    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 12_000
    internal const val MAX_RESPONSE_BYTES = BoundedStreamReader.DEFAULT_MAX_RESPONSE_BYTES

    internal fun readStreamBounded(
        input: InputStream,
        maxBytes: Int = MAX_RESPONSE_BYTES,
        checkActive: () -> Unit = {}
    ): String = BoundedStreamReader.readUtf8(input, maxBytes, checkActive)

    sealed interface RawResult {
        data class Ok(val json: String) : RawResult
        data class Error(val message: String, val retryable: Boolean) : RawResult
    }

    /**
     * Arma la URL de búsqueda sin filtrar por `ratios=` y sin exponer la API key en query params.
     */
    fun buildSearchUrl(filter: WallhavenFilter): String {
        val f = filter.normalized()
        val params = buildList {
            if (f.query.isNotEmpty()) add("q=${URLEncoder.encode(f.query, "UTF-8")}")
            add("categories=${f.categoriesBitmask()}")
            add("purity=100")
            add("sorting=${URLEncoder.encode(f.sorting, "UTF-8")}")
            f.minResolutionParam()?.let { res ->
                add("atleast=${URLEncoder.encode(res, "UTF-8")}")
            }
            if (f.page > 1) add("page=${f.page}")
            if (f.sorting == "random" && f.page > 1 && f.seed.isNotBlank()) {
                add("seed=${URLEncoder.encode(f.seed, "UTF-8")}")
            }
        }
        return "https://wallhaven.cc/api/v1/search?${params.joinToString("&")}"
    }

    /**
     * Devuelve headers HTTP para Wallhaven; envía la API key por header `X-API-Key` y no en la URL.
     */
    fun buildRequestHeaders(filter: WallhavenFilter): Map<String, String> {
        val cleanKey = filter.normalized().apiKey
        return if (cleanKey.isNotEmpty()) mapOf("X-API-Key" to cleanKey) else emptyMap()
    }

    /**
     * Clave determinística de caché con hash de la API key para no guardarla en texto plano en cacheDir.
     */
    fun buildCacheQueryKey(filter: WallhavenFilter): String {
        val f = filter.normalized()
        val keyDigest = if (f.apiKey.isEmpty()) {
            ""
        } else {
            MessageDigest.getInstance("SHA-256")
                .digest(f.apiKey.toByteArray(Charsets.UTF_8))
                .take(8)
                .joinToString("") { "%02x".format(it) }
        }
        return listOf(
            f.query.lowercase(),
            f.categoriesBitmask(),
            f.sorting,
            "dim:${f.minDimension}",
            f.page.toString(),
            keyDigest
        ).joinToString("|")
    }

    fun parseSearchJson(jsonText: String): WallhavenResult {
        return try {
            val root = JSONObject(jsonText)
            val data = root.optJSONArray("data")
                ?: return WallhavenResult.Error("Respuesta inesperada de Wallhaven", retryable = false)

            val seenUrls = mutableSetOf<String>()
            val items = buildList {
                for (i in 0 until data.length()) {
                    val item = data.optJSONObject(i) ?: continue
                    val path = item.optString("path", "").trim()
                    if (path.isBlank() || !seenUrls.add(path)) continue

                    val thumbs = item.optJSONObject("thumbs")
                    val thumb = thumbs?.optString("large", "")?.trim()
                        ?.takeIf { it.isNotEmpty() }
                        ?: thumbs?.optString("small", "")?.trim()?.takeIf { it.isNotEmpty() }
                        ?: path

                    val width = item.optInt("dimension_x", 0)
                    val height = item.optInt("dimension_y", 0)
                    val ratio = item.optString("ratio", "").toFloatOrNull()
                        ?: if (width > 0 && height > 0) width.toFloat() / height.toFloat() else 1f

                    add(
                        WallpaperItem(
                            id = item.optString("id", "wh-$i").ifBlank { "wh-$i" },
                            url = path,
                            thumbUrl = thumb,
                            width = width,
                            height = height,
                            ratio = ratio,
                            category = item.optString("category", "general").ifBlank { "general" },
                            fileSizeBytes = item.optLong("file_size", 0L)
                        )
                    )
                }
            }

            if (items.isEmpty()) return WallhavenResult.Empty

            val meta = root.optJSONObject("meta")
            val currentPage = meta?.optInt("current_page", 1)?.coerceAtLeast(1) ?: 1
            val lastPage = meta?.optInt("last_page", currentPage)?.coerceAtLeast(currentPage) ?: currentPage
            val total = meta?.optInt("total", items.size)?.coerceAtLeast(items.size) ?: items.size
            val seed = meta?.takeIf { !it.isNull("seed") }?.optString("seed", "")?.trim().orEmpty()

            WallhavenResult.Success(
                WallhavenPageResult(
                    items = items,
                    currentPage = currentPage,
                    lastPage = lastPage,
                    total = total,
                    seed = seed
                )
            )
        } catch (_: JSONException) {
            WallhavenResult.Error("No se pudo interpretar la respuesta de Wallhaven", retryable = false)
        }
    }

    suspend fun fetchRaw(filter: WallhavenFilter): RawResult = withContext(Dispatchers.IO) {
        val endpoint = buildSearchUrl(filter)
        val headers = buildMap {
            put("User-Agent", USER_AGENT)
            put("Accept", "application/json")
            putAll(buildRequestHeaders(filter))
        }
        try {
            val res = CarpinchoHttpClient.getUtf8Bounded(
                url = endpoint,
                headers = headers,
                maxBytes = MAX_RESPONSE_BYTES,
                connectTimeoutMs = CONNECT_TIMEOUT_MS.toLong(),
                readTimeoutMs = READ_TIMEOUT_MS.toLong()
            )
            if (res.code in 200..299 && res.body != null) {
                RawResult.Ok(res.body)
            } else {
                when (res.code) {
                    401, 403 -> RawResult.Error("API Key de Wallhaven inválida o sin permisos", retryable = false)
                    429 -> RawResult.Error("Wallhaven limitó temporalmente las consultas", retryable = true)
                    in 500..599 -> RawResult.Error("Wallhaven no está disponible en este momento", retryable = true)
                    else -> RawResult.Error("Error al consultar Wallhaven (HTTP ${res.code})", retryable = false)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: UnknownHostException) {
            RawResult.Error("Sin conexión a internet", retryable = true)
        } catch (_: SocketTimeoutException) {
            RawResult.Error("Tiempo de espera agotado", retryable = true)
        } catch (_: IOException) {
            RawResult.Error("Error de red al conectar con Wallhaven", retryable = true)
        }
    }
}
