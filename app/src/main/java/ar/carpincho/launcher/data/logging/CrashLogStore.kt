/**
 * Qué hace: Guarda errores no fatales en archivos locales rotados (sin telemetría) para poder pedir logs a quien pruebe.
 * Cómo se usa: Crear con CrashLogStore(File(filesDir, "logs")), llamar a record(tag, error) y leer con readAll().
 */
package ar.carpincho.launcher.data.logging

import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

class CrashLogStore(
    private val dir: File,
    private val maxBytes: Long = DEFAULT_MAX_BYTES,
    private val maxFiles: Int = DEFAULT_MAX_FILES
) {

    private val current: File get() = File(dir, BASE_NAME)

    @Synchronized
    fun record(tag: String, throwable: Throwable, nowMs: Long = System.currentTimeMillis()) {
        try {
            dir.mkdirs()
            rotateIfNeeded()
            val trace = StringWriter().also { throwable.printStackTrace(PrintWriter(it)) }.toString()
            val sanitizedMessage = sanitizeSensitiveText(throwable.message.orEmpty())
            val sanitizedTrace = sanitizeSensitiveText(trace)
            current.appendText("[$nowMs] $tag: $sanitizedMessage\n$sanitizedTrace\n")
        } catch (_: Throwable) {}
    }

    @Synchronized
    fun readAll(): String =
        orderedFiles().filter { it.exists() }.joinToString("") { it.readText() }

    @Synchronized
    fun clear() {
        orderedFiles().forEach { it.delete() }
    }

    // Del más viejo al más nuevo: errors.log.N ... errors.log.1, errors.log
    private fun orderedFiles(): List<File> =
        ((maxFiles - 1) downTo 1).map { File(dir, "$BASE_NAME.$it") } + current

    private fun rotateIfNeeded() {
        if (!current.exists() || current.length() < maxBytes) return
        File(dir, "$BASE_NAME.${maxFiles - 1}").delete()
        for (i in (maxFiles - 2) downTo 1) {
            val from = File(dir, "$BASE_NAME.$i")
            if (from.exists()) from.renameTo(File(dir, "$BASE_NAME.${i + 1}"))
        }
        current.renameTo(File(dir, "$BASE_NAME.1"))
    }

    companion object {
        const val BASE_NAME = "errors.log"
        const val DEFAULT_MAX_BYTES = 64L * 1024L
        const val DEFAULT_MAX_FILES = 3
        private val API_KEY_HEADER_REGEX = Regex("""(?i)(x-api-key\s*[:=]\s*)([^\s,;]+)""")
        private val API_KEY_PARAM_REGEX = Regex("""(?i)(api_?key\s*[=:]\s*)([^&\s,;\)]+)""")

        private fun sanitizeSensitiveText(raw: String): String {
            if (raw.isEmpty()) return raw
            return raw
                .replace(API_KEY_HEADER_REGEX, "$1<redacted>")
                .replace(API_KEY_PARAM_REGEX, "$1<redacted>")
        }
    }
}
