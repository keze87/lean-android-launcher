/**
 * Qué hace: Caché atómico en disco con TTL para el pronóstico de wttr.in, evitando llamadas HTTP repetitivas.
 * Cómo se usa: Leer y escribir desde LauncherViewModel al refrescar el clima.
 */
package ar.carpincho.launcher.data.weather

import android.content.Context
import ar.carpincho.launcher.data.persistence.AtomicJsonFileCache
import org.json.JSONException
import org.json.JSONObject
import java.io.File

data class CachedWeatherEntry(
    val cityKey: String,
    val rawJson: String,
    val fetchedAtMs: Long
)

object WeatherCache {
    const val DEFAULT_TTL_MS = 30 * 60_000L // 30 minutos
    const val MAX_STALE_AGE_MS = 24 * 60 * 60_000L // 24 horas: pasado un día se descarta la info vieja
    const val MANUAL_COOLDOWN_MS = 60_000L  // 1 minuto entre pedidos manuales
    private val fileCache = AtomicJsonFileCache(
        fileName = "wttr_cache.json",
        tempFileName = "wttr_cache.tmp"
    )

    suspend fun read(context: Context): CachedWeatherEntry? =
        readFromDir(context.applicationContext.cacheDir)

    suspend fun readFromDir(cacheDir: File): CachedWeatherEntry? {
        val raw = fileCache.readText(cacheDir) ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            CachedWeatherEntry(
                cityKey = obj.optString("cityKey", ""),
                rawJson = obj.optString("rawJson", ""),
                fetchedAtMs = obj.optLong("fetchedAtMs", 0L)
            ).takeIf { it.rawJson.isNotBlank() && it.fetchedAtMs > 0L }
        }.getOrNull()
    }

    suspend fun write(
        context: Context,
        cityKey: String,
        rawJson: String,
        nowMs: Long = System.currentTimeMillis()
    ) = writeToDir(
        cacheDir = context.applicationContext.cacheDir,
        cityKey = cityKey,
        rawJson = rawJson,
        nowMs = nowMs
    )

    suspend fun writeToDir(
        cacheDir: File,
        cityKey: String,
        rawJson: String,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val payload = try {
            JSONObject().apply {
                put("cityKey", cityKey)
                put("rawJson", rawJson)
                put("fetchedAtMs", nowMs)
            }.toString()
        } catch (_: JSONException) {
            return
        }
        fileCache.writeText(cacheDir, payload)
    }
}
