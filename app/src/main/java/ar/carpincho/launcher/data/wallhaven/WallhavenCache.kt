/**
 * Qué hace: Caché liviano y atómico en disco con TTL para la lista de fondos de Wallhaven.
 * Cómo se usa: WallhavenCache.read/write desde WallhavenSyncCoordinator.
 */
package ar.carpincho.launcher.data.wallhaven

import android.content.Context
import ar.carpincho.launcher.data.persistence.AtomicJsonFileCache
import org.json.JSONException
import org.json.JSONObject
import java.io.File

data class CachedWallhavenEntry(
    val queryKey: String,
    val rawJson: String,
    val nextPage: Int,
    val fetchedAtMs: Long,
    val seed: String = ""
)

object WallhavenCache {
    const val DEFAULT_TTL_MS = 4 * 60 * 60_000L
    private const val MAX_ROTATING_PAGES = 10
    private val fileCache = AtomicJsonFileCache(
        fileName = "wallhaven_cache.json",
        tempFileName = "wallhaven_cache.tmp"
    )

    fun nextRotatingPage(currentPage: Int, lastPage: Int = MAX_ROTATING_PAGES): Int {
        val cap = lastPage.coerceIn(1, MAX_ROTATING_PAGES)
        return if (currentPage >= cap) 1 else currentPage + 1
    }

    suspend fun read(context: Context): CachedWallhavenEntry? =
        readFromDir(context.applicationContext.cacheDir)

    suspend fun readFromDir(cacheDir: File): CachedWallhavenEntry? {
        val raw = fileCache.readText(cacheDir) ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            val seed = obj.takeIf { !it.isNull("seed") }?.optString("seed", "")?.trim().orEmpty()
            CachedWallhavenEntry(
                queryKey = obj.optString("queryKey", ""),
                rawJson = obj.optString("rawJson", ""),
                nextPage = obj.optInt("nextPage", 1).coerceIn(1, MAX_ROTATING_PAGES),
                fetchedAtMs = obj.optLong("fetchedAtMs", 0L),
                seed = seed
            ).takeIf { it.rawJson.isNotBlank() && it.fetchedAtMs > 0L }
        }.getOrNull()
    }

    suspend fun write(
        context: Context,
        queryKey: String,
        rawJson: String,
        nextPage: Int,
        seed: String = "",
        nowMs: Long = System.currentTimeMillis()
    ) = writeToDir(
        cacheDir = context.applicationContext.cacheDir,
        queryKey = queryKey,
        rawJson = rawJson,
        nextPage = nextPage,
        seed = seed,
        nowMs = nowMs
    )

    suspend fun writeToDir(
        cacheDir: File,
        queryKey: String,
        rawJson: String,
        nextPage: Int,
        seed: String = "",
        nowMs: Long = System.currentTimeMillis()
    ) {
        val payload = try {
            JSONObject().apply {
                put("queryKey", queryKey)
                put("rawJson", rawJson)
                put("nextPage", nextPage.coerceIn(1, MAX_ROTATING_PAGES))
                put("seed", seed.trim())
                put("fetchedAtMs", nowMs)
            }.toString()
        } catch (_: JSONException) {
            return
        }
        fileCache.writeText(cacheDir, payload)
    }
}
