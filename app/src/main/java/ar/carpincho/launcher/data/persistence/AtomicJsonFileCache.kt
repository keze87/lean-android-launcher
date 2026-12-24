/**
 * Qué hace: Caché JSON atómica en disco con escritura vía archivo temporal, mutex de IO y limpieza segura de temporales.
 * Cómo se usa: Instanciar con el nombre del archivo final y temporal desde WallhavenCache o WeatherCache.
 */
package ar.carpincho.launcher.data.persistence

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

class AtomicJsonFileCache(
    private val fileName: String,
    private val tempFileName: String
) {
    private val ioMutex = Mutex()

    suspend fun readText(cacheDir: File): String? = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            val file = File(cacheDir, fileName)
            if (!file.isFile) return@withContext null
            runCatching { file.readText(Charsets.UTF_8) }.getOrNull()
        }
    }

    suspend fun writeText(cacheDir: File, payload: String) = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            val tmp = File(cacheDir, tempFileName)
            try {
                if (!cacheDir.isDirectory && !cacheDir.mkdirs()) return@withLock
                tmp.writeText(payload, Charsets.UTF_8)
                val target = File(cacheDir, fileName)
                if (!tmp.renameTo(target)) {
                    if (target.isFile && target.delete() && tmp.renameTo(target)) {
                        return@withLock
                    }
                    if (!target.isDirectory) {
                        tmp.copyTo(target, overwrite = true)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: IOException) {
                // Caché es best-effort; el temporal siempre se limpia en finally
            } finally {
                try {
                    if (tmp.exists()) tmp.delete()
                } catch (_: Throwable) {}
            }
        }
    }
}
