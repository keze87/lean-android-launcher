/**
 * Qué hace: Aplicación principal del Carpincho con configuración de Coil (adaptada a low-RAM),
 * registro de crashes locales y despacho de señales onTrimMemory/onLowMemory a listeners registrados.
 * Cómo se usa: Declarada en AndroidManifest.xml (android:name=".CarpinchoApplication").
 */
package ar.carpincho.launcher

import android.app.ActivityManager
import android.app.Application
import android.content.ComponentCallbacks2
import ar.carpincho.launcher.data.DeviceProfile
import ar.carpincho.launcher.data.logging.CrashLogStore
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.request.CachePolicy
import okio.Path.Companion.toOkioPath
import java.io.File
import java.util.concurrent.CopyOnWriteArraySet

fun interface TrimMemoryListener {
    fun onTrimMemory(level: Int)
}

/**
 * Despachador liviano y thread-safe de presión de memoria sin retener ViewModels cerrados.
 */
class TrimMemoryDispatcher {
    private val listeners = CopyOnWriteArraySet<TrimMemoryListener>()

    fun register(listener: TrimMemoryListener) {
        listeners.add(listener)
    }

    fun unregister(listener: TrimMemoryListener) {
        listeners.remove(listener)
    }

    fun dispatchTrimMemory(level: Int) {
        for (listener in listeners) {
            listener.onTrimMemory(level)
        }
    }

    @Suppress("DEPRECATION")
    fun dispatchLowMemory() {
        dispatchTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL)
    }

    fun listenerCount(): Int = listeners.size
}

class CarpinchoApplication : Application(), SingletonImageLoader.Factory {

    private val trimMemoryDispatcher = TrimMemoryDispatcher()

    /**
     * Contenedor único de dependencias compartidas a nivel aplicación entre Activities.
     */
    val appContainer: AppContainer by lazy {
        AppContainer(this, trimMemoryDispatcher)
    }

    companion object {
        const val ONLINE_WALLPAPER_DISK_CACHE_BYTES = 100L * 1024L * 1024L

        fun memoryCachePercentForDevice(isLowRam: Boolean): Double =
            if (isLowRam) 0.09 else 0.18
    }

    override fun onCreate() {
        super.onCreate()
        val crashLog = CrashLogStore(File(filesDir, "logs"))
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            crashLog.record("uncaught:${thread.name}", error)
            previousHandler?.uncaughtException(thread, error)
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        trimMemoryDispatcher.dispatchTrimMemory(level)
    }

    override fun onLowMemory() {
        super.onLowMemory()
        trimMemoryDispatcher.dispatchLowMemory()
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        val isLowRam = DeviceProfile.isLowRamDevice(this)
        val memPercent = memoryCachePercentForDevice(isLowRam)
        return ImageLoader.Builder(context)
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, memPercent)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("coil_cache").toOkioPath())
                    .maxSizeBytes(ONLINE_WALLPAPER_DISK_CACHE_BYTES)
                    .build()
            }
            .networkCachePolicy(CachePolicy.ENABLED)
            .build()
    }
}
