/**
 * Qué hace: Lector acotado de InputStream a UTF-8 para evitar respuestas HTTP desbordadas en memoria.
 * Cómo se usa: Llamar BoundedStreamReader.readUtf8(input, maxBytes, checkActive) desde clientes HTTP como WallhavenApi o WttrApi.
 */
package ar.carpincho.launcher.data.network

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

object BoundedStreamReader {
    const val DEFAULT_MAX_RESPONSE_BYTES = 2 * 1024 * 1024

    fun readUtf8(
        input: InputStream,
        maxBytes: Int = DEFAULT_MAX_RESPONSE_BYTES,
        checkActive: () -> Unit = {}
    ): String {
        val buffer = ByteArray(8192)
        val out = ByteArrayOutputStream()
        var total = 0
        while (true) {
            checkActive()
            val read = input.read(buffer)
            if (read <= 0) break
            total += read
            if (total > maxBytes) {
                throw IOException("Respuesta excede el límite de $maxBytes bytes")
            }
            out.write(buffer, 0, read)
        }
        return out.toString(Charsets.UTF_8.name())
    }
}
