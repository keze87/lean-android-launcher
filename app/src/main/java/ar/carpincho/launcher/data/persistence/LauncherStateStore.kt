/**
 * Qué hace: Persiste y recupera LauncherPersistedState de forma atómica en disco (filesDir) con respaldo .bak,
 * migración v1 y espejo rápido de useSystemWallpaper para el frame 0.
 * Cómo se usa: Instanciar en LauncherViewModel y llamar load()/save() desde corrutinas de IO.
 */
package ar.carpincho.launcher.data.persistence

import android.content.Context
import ar.carpincho.launcher.domain.model.DEFAULT_AUTO_ROTATE_MINUTES
import ar.carpincho.launcher.domain.model.DEFAULT_WALLHAVEN_SORTING
import ar.carpincho.launcher.domain.model.GridConfig
import ar.carpincho.launcher.domain.model.GridItem
import ar.carpincho.launcher.domain.model.HomePageModel
import ar.carpincho.launcher.domain.model.LauncherPersistedState
import ar.carpincho.launcher.domain.model.LayoutProfile
import ar.carpincho.launcher.domain.model.defaultWeatherClockSpanFor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

interface StateStore {
    suspend fun load(): LauncherPersistedState
    suspend fun save(state: LauncherPersistedState): Boolean
}

/**
 * Espejo liviano en SharedPreferences para que MainActivity configure la ventana en el frame 0
 * antes de que termine la carga asíncrona del JSON completo.
 */
object SystemWallpaperBootMirror {
    private const val BOOT_PREFS_NAME = "launcher_boot_prefs"
    private const val KEY_USE_SYSTEM_WALLPAPER = "use_system_wallpaper"
    const val DEFAULT_USE_SYSTEM_WALLPAPER = false

    fun read(context: Context, defaultValue: Boolean = DEFAULT_USE_SYSTEM_WALLPAPER): Boolean = runCatching {
        context.applicationContext
            .getSharedPreferences(BOOT_PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_USE_SYSTEM_WALLPAPER, defaultValue)
    }.getOrDefault(defaultValue)

    fun write(context: Context, useSystemWallpaper: Boolean) {
        try {
            context.applicationContext
                .getSharedPreferences(BOOT_PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_USE_SYSTEM_WALLPAPER, useSystemWallpaper)
                .apply()
        } catch (_: Throwable) {}
    }

    fun resolveEffectiveUseSystemWallpaper(
        isLoaded: Boolean,
        persistedValue: Boolean,
        bootMirrorValue: Boolean
    ): Boolean = if (isLoaded) persistedValue else bootMirrorValue

    fun shouldApplyLoadedWallpaperState(isLoaded: Boolean): Boolean = isLoaded
}

class LauncherStateStore(
    private val filesDir: File,
    private val legacyLoader: () -> LauncherPersistedState?,
    private val onUseSystemWallpaperSynced: (Boolean) -> Unit = {},
    private val onSaveError: (Throwable) -> Unit = {},
    private val initialProfileProvider: () -> LayoutProfile = { LayoutProfile.COMPACT_PORTRAIT }
) : StateStore {

    constructor(context: Context) : this(
        filesDir = context.applicationContext.filesDir,
        legacyLoader = { loadLegacySharedPrefs(context.applicationContext) },
        onUseSystemWallpaperSynced = { useSystemWallpaper ->
            SystemWallpaperBootMirror.write(context.applicationContext, useSystemWallpaper)
        },
        initialProfileProvider = {
            context.applicationContext.resources.configuration.let { cfg ->
                LayoutProfile.resolve(cfg.screenWidthDp, cfg.screenHeightDp)
            }
        }
    )

    private val stateFile = File(filesDir, "launcher_state.json")
    private val backupFile = File(filesDir, "launcher_state.json.bak")
    private val tmpFile = File(filesDir, "launcher_state.json.tmp")
    private val backupTmpFile = File(filesDir, "launcher_state.json.bak.tmp")
    private val ioMutex = Mutex()
    private var lastKnownValidJson: String? = null
    private var hasCheckedPrimaryOnDisk = false

    override suspend fun load(): LauncherPersistedState = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            // Probamos primario -> backup -> migración legacy -> default seguro
            val primaryRaw = readFileSafe(stateFile)
            val primaryParsed = primaryRaw?.let { LauncherStateSerializer.fromJsonOrNull(it) }
            hasCheckedPrimaryOnDisk = true
            val resolved = if (primaryParsed != null) {
                lastKnownValidJson = primaryRaw
                primaryParsed
            } else {
                lastKnownValidJson = null
                readFileSafe(backupFile)
                    ?.let { LauncherStateSerializer.fromJsonOrNull(it) }
                    ?: (legacyLoader() ?: defaultInitialState()).also { initial ->
                        writeInternal(LauncherStateSerializer.toJson(initial))
                    }
            }
            onUseSystemWallpaperSynced(resolved.wallpaperConfig.useSystemWallpaper)
            resolved
        }
    }

    override suspend fun save(state: LauncherPersistedState): Boolean = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            val ok = writeInternal(LauncherStateSerializer.toJson(state))
            if (ok) {
                onUseSystemWallpaperSynced(state.wallpaperConfig.useSystemWallpaper)
            }
            ok
        }
    }

    private fun defaultInitialState(): LauncherPersistedState {
        val initialColumns = GridConfig.defaultFor(initialProfileProvider()).columns
        val (colSpan, rowSpan) = defaultWeatherClockSpanFor(initialColumns)
        return LauncherPersistedState(
            pages = listOf(
                HomePageModel(
                    id = "page-1",
                    items = listOf(
                        GridItem.WeatherClockWidgetItem(
                            id = "weather-clock-main",
                            col = 0,
                            row = 0,
                            colSpan = colSpan,
                            rowSpan = rowSpan
                        )
                    )
                )
            )
        )
    }

    private fun readFileSafe(file: File): String? {
        if (!file.isFile || file.length() == 0L) return null
        return runCatching { file.readText(Charsets.UTF_8) }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
    }

    private fun writeFileSynced(target: File, content: String) {
        target.outputStream().use { fos ->
            fos.write(content.toByteArray(Charsets.UTF_8))
            fos.flush()
            try {
                fos.fd.sync()
            } catch (_: Throwable) {}
        }
    }

    private fun writeInternal(json: String): Boolean {
        return try {
            if (!filesDir.isDirectory && !filesDir.mkdirs()) {
                throw IOException("No se pudo crear el directorio de persistencia: ${filesDir.absolutePath}")
            }

            // 1. Escribimos y sincronizamos el nuevo estado en un temporal antes de tocar primario o backup
            writeFileSynced(tmpFile, json)

            // 2. Solo rotamos el último primario válido a .bak usando caché en memoria (sin re-leer ni re-parsear en cada save)
            val previousValidPrimary = if (!stateFile.isFile || stateFile.length() == 0L) {
                null
            } else {
                lastKnownValidJson ?: if (!hasCheckedPrimaryOnDisk) {
                    hasCheckedPrimaryOnDisk = true
                    readFileSafe(stateFile)?.takeIf { LauncherStateSerializer.fromJsonOrNull(it) != null }
                } else {
                    null
                }
            }
            if (previousValidPrimary != null) {
                writeFileSynced(backupTmpFile, previousValidPrimary)
                if (!backupTmpFile.renameTo(backupFile)) {
                    throw IOException("No se pudo rotar el respaldo atómicamente: ${backupFile.absolutePath}")
                }
            }

            // 3. Reemplazo atómico obligatorio del primario (sin fallback no-atómico)
            if (!tmpFile.renameTo(stateFile)) {
                throw IOException("No se pudo reemplazar el estado primario de forma atómica: ${stateFile.absolutePath}")
            }
            lastKnownValidJson = json
            hasCheckedPrimaryOnDisk = true
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onSaveError(e)
            false
        } finally {
            try {
                if (tmpFile.exists()) tmpFile.delete()
            } catch (_: Throwable) {}
            try {
                if (backupTmpFile.exists()) backupTmpFile.delete()
            } catch (_: Throwable) {}
        }
    }

    companion object {
        private const val LEGACY_PREFS_NAME = "gtv_apple_launcher_prefs"

        private fun loadLegacySharedPrefs(appContext: Context): LauncherPersistedState? {
            val legacyPrefs = appContext.getSharedPreferences(LEGACY_PREFS_NAME, Context.MODE_PRIVATE)
            if (legacyPrefs.all.isEmpty()) return null
            val favs = (0 until 4).map { idx ->
                runCatching { legacyPrefs.getString("fav_slot_$idx", "") ?: "" }.getOrDefault("")
            }
            return LauncherStateSerializer.migrateFromLegacyV1(
                favoritePackages = favs,
                wallhavenQuery = runCatching { legacyPrefs.getString("wh_query", "") ?: "" }.getOrDefault(""),
                wallhavenSorting = runCatching {
                    legacyPrefs.getString("wh_sorting", DEFAULT_WALLHAVEN_SORTING) ?: DEFAULT_WALLHAVEN_SORTING
                }.getOrDefault(DEFAULT_WALLHAVEN_SORTING),
                wallhavenMinResolution = runCatching {
                    legacyPrefs.getString("wh_min_res", "1920x1080") ?: "1920x1080"
                }.getOrDefault("1920x1080"),
                wallhavenApiKey = runCatching { legacyPrefs.getString("wh_apikey", "") ?: "" }.getOrDefault(""),
                autoRotateMinutes = runCatching {
                    legacyPrefs.getInt("wh_rotate_min", DEFAULT_AUTO_ROTATE_MINUTES)
                }.getOrDefault(DEFAULT_AUTO_ROTATE_MINUTES),
                weatherCity = runCatching { legacyPrefs.getString("weather_city", "") ?: "" }.getOrDefault(""),
                useFahrenheit = runCatching { legacyPrefs.getBoolean("weather_f", false) }.getOrDefault(false),
                defaultWallpaperUri = runCatching {
                    legacyPrefs.getString("default_wallpaper_uri", "") ?: ""
                }.getOrDefault(""),
                hiddenPackages = runCatching {
                    legacyPrefs.getStringSet("hidden_packages", emptySet())?.toSet().orEmpty()
                }.getOrDefault(emptySet())
            )
        }
    }
}
