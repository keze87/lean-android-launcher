/**
 * Qué hace: Cliente HTTP liviano compartido sobre OkHttp con cancelación cooperativa de corrutinas,
 * lectura acotada y validación estricta de redirecciones HTTPS.
 * Cómo se usa: Llamar CarpinchoHttpClient.getUtf8Bounded(...) o executeWithAllowedRedirects(...) desde APIs y storage.
 */
package ar.carpincho.launcher.data.network

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

object CarpinchoHttpClient {

    data class TextResponse(
        val code: Int,
        val body: String?
    )

    val defaultClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10_000L, TimeUnit.MILLISECONDS)
            .readTimeout(15_000L, TimeUnit.MILLISECONDS)
            .build()
    }

    val noRedirectClient: OkHttpClient by lazy {
        defaultClient.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(15_000L, TimeUnit.MILLISECONDS)
            .readTimeout(30_000L, TimeUnit.MILLISECONDS)
            .build()
    }

    suspend fun Call.awaitResponse(): Response = suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                if (cont.isActive) {
                    cont.resume(response)
                } else {
                    response.close()
                }
            }
        })
    }

    fun resolveAllowedRedirect(
        baseUrl: String,
        locationHeader: String,
        allowedHosts: Set<String>
    ): String {
        val rawLocation = locationHeader.trim()
        if (rawLocation.isEmpty()) throw IOException("Redirección vacía")
        val resolved = runCatching {
            URI(baseUrl).resolve(rawLocation).toString()
        }.getOrElse {
            throw IOException("URL de redirección inválida")
        }
        val uri = runCatching { URI(resolved) }.getOrNull()
            ?: throw IOException("URL de redirección inválida")
        val scheme = uri.scheme?.lowercase()
        val host = uri.host?.lowercase()
        if (scheme != "https" || host == null || host !in allowedHosts) {
            throw IOException("Redirección bloqueada fuera de hosts permitidos")
        }
        return resolved
    }

    private val clientsByTimeout = ConcurrentHashMap<Pair<Long, Long>, OkHttpClient>()

    fun resolveClientForTimeouts(connectTimeoutMs: Long, readTimeoutMs: Long): OkHttpClient {
        if (connectTimeoutMs == 10_000L && readTimeoutMs == 15_000L) return defaultClient
        return clientsByTimeout.getOrPut(connectTimeoutMs to readTimeoutMs) {
            defaultClient.newBuilder()
                .connectTimeout(connectTimeoutMs, TimeUnit.MILLISECONDS)
                .readTimeout(readTimeoutMs, TimeUnit.MILLISECONDS)
                .build()
        }
    }

    suspend fun getUtf8Bounded(
        url: String,
        headers: Map<String, String> = emptyMap(),
        maxBytes: Int = BoundedStreamReader.DEFAULT_MAX_RESPONSE_BYTES,
        connectTimeoutMs: Long = 8_000L,
        readTimeoutMs: Long = 12_000L
    ): TextResponse {
        val client = resolveClientForTimeouts(connectTimeoutMs, readTimeoutMs)
        val request = Request.Builder()
            .url(url)
            .apply {
                headers.forEach { (k, v) -> header(k, v) }
            }
            .get()
            .build()
        client.newCall(request).awaitResponse().use { response ->
            val code = response.code
            val body = if (code in 200..299) {
                response.body?.byteStream()?.use { stream ->
                    BoundedStreamReader.readUtf8(stream, maxBytes = maxBytes)
                }
            } else {
                null
            }
            return TextResponse(code = code, body = body)
        }
    }
}
