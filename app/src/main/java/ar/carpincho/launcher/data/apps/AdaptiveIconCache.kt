/**
 * Qué hace: Renderiza y cachea íconos de apps con forma uniforme (AdaptiveIconDrawable, legacy compat, monochrome API 33+ y fallback).
 * Cómo se usa: Llamar a loadIcon(componentKey, shape, themed, ..., priority) desde AppIconTile,
 * invalidar por paquete al actualizar apps y conectar onTrimMemory desde CarpinchoApplication.
 */
package ar.carpincho.launcher.data.apps

import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Process
import android.os.Trace
import android.os.UserManager
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import ar.carpincho.launcher.BuildConfig
import ar.carpincho.launcher.TrimMemoryListener
import ar.carpincho.launcher.domain.model.DockItem
import ar.carpincho.launcher.domain.model.GridItem
import ar.carpincho.launcher.domain.model.HomePageModel
import ar.carpincho.launcher.domain.model.IconShape
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.min

/**
 * Calcula el presupuesto en KB del LruCache a partir de la memoria máxima en bytes.
 */
fun calcCacheBudgetKb(maxMemoryBytes: Long, isLowRam: Boolean = false): Int {
    val maxKb = (maxMemoryBytes / 1024L).coerceAtLeast(1L)
    return if (isLowRam) {
        // En equipos de poca RAM priorizamos no ahogar al sistema: presupuesto más acotado
        (maxKb / 16L).toInt().coerceIn(4 * 1024, 16 * 1024)
    } else {
        // Presupuesto generoso (~16,6% del heap, tope 48 MB) para cachear carpetas enteras sin redibujos
        (maxKb / 6L).toInt().coerceIn(8 * 1024, 48 * 1024)
    }
}

/**
 * Calcula el paralelismo óptimo para decodificar y renderizar íconos según núcleos, memoryClass y modo low-RAM.
 * Evita saturar la CPU en dispositivos de pocos núcleos con demasiados hilos simultáneos.
 */
fun calcIconLoaderParallelism(
    availableProcessors: Int,
    isLowRam: Boolean,
    memoryClassMb: Int? = null
): Int {
    if (isLowRam || (memoryClassMb != null && memoryClassMb <= 128)) {
        return 2
    }
    return ((availableProcessors.coerceAtLeast(2) + 2) / 2).coerceIn(2, 6)
}

/**
 * Construye los pedidos de precalentamiento con los tamaños reales que dibuja la UI
 * en el orden: página actual + dock -> carpeta abierta -> páginas adyacentes.
 */
fun buildPrewarmRequests(
    pages: List<HomePageModel>,
    dockItems: List<DockItem>,
    currentPageIndex: Int,
    isCyclic: Boolean,
    openFolderAppKeys: List<String> = emptyList(),
    gridIconPx: Int,
    dockIconPx: Int,
    folderIconPx: Int,
    allowHighResBucket: Boolean = true,
    maxCount: Int = 96
): List<Pair<String, Int>> {
    if (maxCount <= 0) return emptyList()
    val result = ArrayList<Pair<String, Int>>(maxCount)
    val seen = HashSet<Pair<String, Int>>(maxCount)

    fun quantize(px: Int) = AdaptiveIconCache.quantizeSizePx(px, allowHighResBucket)
    fun addItem(componentKey: String, sizePx: Int): Boolean {
        if (result.size >= maxCount) return false
        val pair = componentKey to quantize(sizePx)
        if (seen.add(pair)) {
            result.add(pair)
        }
        return result.size < maxCount
    }

    fun addPageItems(page: HomePageModel): Boolean {
        for (item in page.items) {
            when (item) {
                is GridItem.AppItem -> if (!addItem(item.componentKey, gridIconPx)) return false
                is GridItem.FolderItem -> {
                    for (key in item.appKeys) {
                        if (!addItem(key, folderIconPx)) return false
                    }
                }
                else -> Unit
            }
        }
        return true
    }

    val pageCount = pages.size
    val safeCurrent = if (pageCount > 0) currentPageIndex.coerceIn(0, pageCount - 1) else -1

    // 1. Página actual + dock
    if (safeCurrent >= 0 && !addPageItems(pages[safeCurrent])) return result
    for (dockItem in dockItems) {
        when (dockItem) {
            is DockItem.DockApp -> if (!addItem(dockItem.componentKey, dockIconPx)) return result
            is DockItem.DockFolder -> {
                for (key in dockItem.appKeys) {
                    if (!addItem(key, folderIconPx)) return result
                }
            }
        }
    }

    // 2. Carpeta abierta
    for (key in openFolderAppKeys) {
        if (!addItem(key, folderIconPx)) return result
    }

    // 3. Páginas adyacentes
    if (pageCount > 1 && safeCurrent >= 0) {
        val prev = if (safeCurrent > 0) safeCurrent - 1 else if (isCyclic) pageCount - 1 else -1
        val next = if (safeCurrent < pageCount - 1) safeCurrent + 1 else if (isCyclic) 0 else -1
        if (prev >= 0 && prev != safeCurrent && !addPageItems(pages[prev])) return result
        if (next >= 0 && next != safeCurrent && next != prev && !addPageItems(pages[next])) return result
    }

    return result
}

/**
 * Calcula el presupuesto efectivo combinando ActivityManager.memoryClass (en MB) y Runtime.maxMemory().
 */
fun calcCacheBudgetKbForDevice(
    memoryClassMb: Int?,
    runtimeMaxMemoryBytes: Long,
    isLowRam: Boolean
): Int {
    val classBytes = memoryClassMb?.takeIf { it > 0 }?.toLong()?.times(1024L * 1024L)
    val effectiveBytes = if (classBytes != null) {
        min(runtimeMaxMemoryBytes, classBytes)
    } else {
        runtimeMaxMemoryBytes
    }
    return calcCacheBudgetKb(maxMemoryBytes = effectiveBytes, isLowRam = isLowRam)
}

enum class TrimAction {
    KEEP,
    TRIM_UI_HIDDEN,
    TRIM_GENTLE,
    EVICT_ALL
}

/**
 * Mapea los niveles de ComponentCallbacks2 de forma explícita porque las constantes no forman
 * una escala lineal única (por ej. UI_HIDDEN=20 es mayor que RUNNING_CRITICAL=15).
 */
@Suppress("DEPRECATION")
fun resolveTrimAction(level: Int): TrimAction = when (level) {
    ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> TrimAction.TRIM_UI_HIDDEN
    ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW,
    ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> TrimAction.TRIM_GENTLE
    ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL,
    ComponentCallbacks2.TRIM_MEMORY_MODERATE,
    ComponentCallbacks2.TRIM_MEMORY_COMPLETE -> TrimAction.EVICT_ALL
    else -> if (level > ComponentCallbacks2.TRIM_MEMORY_COMPLETE) {
        TrimAction.EVICT_ALL
    } else {
        TrimAction.KEEP
    }
}

/**
 * Clave tipada de caché en memoria para evitar allocaciones y parseo de strings en composición e invalidación.
 */
data class IconCacheKey(
    val componentKey: String,
    val shape: IconShape,
    val appearanceProfile: IconAppearanceProfile,
    val useThemedIcons: Boolean,
    val themedBgColor: Int,
    val themedFgColor: Int,
    val legacyBgColor: Int,
    val sizeBucketPx: Int
) {
    val packageName: String
        get() = componentKey.substringBefore('/')

    companion object {
        fun create(
            componentKey: String,
            shape: IconShape,
            useThemedIcons: Boolean,
            themedBgColor: Int,
            themedFgColor: Int,
            legacyBgColor: Int,
            sizePx: Int,
            appearanceProfile: IconAppearanceProfile,
            allowHighResBucket: Boolean = true
        ): IconCacheKey {
            val bucket = AdaptiveIconCache.quantizeSizePx(sizePx, allowHighResBucket)
            return when (appearanceProfile) {
                IconAppearanceProfile.THEME_INDEPENDENT -> IconCacheKey(
                    componentKey = componentKey,
                    shape = shape,
                    appearanceProfile = appearanceProfile,
                    useThemedIcons = false,
                    themedBgColor = 0,
                    themedFgColor = 0,
                    legacyBgColor = 0,
                    sizeBucketPx = bucket
                )
                IconAppearanceProfile.MONOCHROME_SUPPORTED -> IconCacheKey(
                    componentKey = componentKey,
                    shape = shape,
                    appearanceProfile = appearanceProfile,
                    useThemedIcons = useThemedIcons,
                    themedBgColor = if (useThemedIcons) themedBgColor else 0,
                    themedFgColor = if (useThemedIcons) themedFgColor else 0,
                    legacyBgColor = 0,
                    sizeBucketPx = bucket
                )
                IconAppearanceProfile.LEGACY_USES_BG_FALLBACK -> IconCacheKey(
                    componentKey = componentKey,
                    shape = shape,
                    appearanceProfile = appearanceProfile,
                    useThemedIcons = false,
                    themedBgColor = 0,
                    themedFgColor = 0,
                    legacyBgColor = legacyBgColor,
                    sizeBucketPx = bucket
                )
            }
        }
    }
}

/**
 * Caché LRU en memoria acotada por KB y testeable en JVM sin stubs de android.util.LruCache.
 */
open class BoundedKeyedTrimCache<K : Any, V>(
    private val maxSizeKb: Int,
    private val sizeOfEntry: (K, V) -> Int
) : TrimMemoryListener {
    private val lock = Any()
    private val entries = LinkedHashMap<K, V>(16, 0.75f, true)
    private var currentSizeKb = 0

    fun size(): Int = synchronized(lock) { currentSizeKb }

    fun get(key: K): V? = synchronized(lock) { entries[key] }

    fun put(key: K, value: V): V? {
        val itemSize = sizeOfEntry(key, value).coerceAtLeast(1)
        val previous = synchronized(lock) {
            val prev = entries.put(key, value)
            if (prev != null) {
                currentSizeKb -= sizeOfEntry(key, prev).coerceAtLeast(1)
            }
            currentSizeKb += itemSize
            trimToSizeLocked(maxSizeKb)
            prev
        }
        return previous
    }

    fun remove(key: K): V? = synchronized(lock) {
        val removed = entries.remove(key)
        if (removed != null) {
            currentSizeKb = (currentSizeKb - sizeOfEntry(key, removed).coerceAtLeast(1)).coerceAtLeast(0)
        }
        removed
    }

    fun snapshotKeys(): Set<K> = synchronized(lock) { entries.keys.toSet() }

    fun evictAll() = synchronized(lock) {
        entries.clear()
        currentSizeKb = 0
    }

    fun trimToSize(targetSizeKb: Int) = synchronized(lock) {
        trimToSizeLocked(targetSizeKb.coerceAtLeast(0))
    }

    override fun onTrimMemory(level: Int) {
        when (resolveTrimAction(level)) {
            TrimAction.KEEP,
            TrimAction.TRIM_UI_HIDDEN -> Unit
            TrimAction.TRIM_GENTLE -> trimToSize((maxSizeKb * 3) / 4)
            TrimAction.EVICT_ALL -> evictAll()
        }
    }

    private fun trimToSizeLocked(targetSizeKb: Int) {
        val iter = entries.entries.iterator()
        while (currentSizeKb > targetSizeKb && iter.hasNext()) {
            val oldest = iter.next()
            currentSizeKb = (currentSizeKb - sizeOfEntry(oldest.key, oldest.value).coerceAtLeast(1)).coerceAtLeast(0)
            iter.remove()
        }
    }
}

class BoundedTrimCache<V>(
    maxSizeKb: Int,
    sizeOfEntry: (String, V) -> Int
) : BoundedKeyedTrimCache<String, V>(maxSizeKb, sizeOfEntry)

/**
 * Caché LRU acotada de metadatos de actividades (LauncherActivityInfo) para evitar llamadas Binder repetidas.
 * Nunca guarda Drawable mutables; sólo metadatos por componentKey.
 */
class BoundedActivityInfoCache<V : Any>(
    private val maxEntries: Int = 256
) {
    private val safeMax = maxEntries.coerceAtLeast(1)
    private val lock = Any()
    private val entries = object : LinkedHashMap<String, V>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, V>?): Boolean =
            size > safeMax
    }

    fun size(): Int = synchronized(lock) { entries.size }

    fun get(componentKey: String): V? = synchronized(lock) { entries[componentKey] }

    fun put(componentKey: String, value: V) {
        synchronized(lock) {
            entries[componentKey] = value
        }
    }

    fun invalidatePackage(packageName: String) {
        if (packageName.isBlank()) return
        synchronized(lock) {
            entries.keys.removeIf { key ->
                AdaptiveIconCache.matchesPackagePrefix(key, packageName)
            }
        }
    }

    fun invalidatePackages(packageNames: Collection<String>) {
        if (packageNames.isEmpty()) return
        synchronized(lock) {
            entries.keys.removeIf { key ->
                packageNames.any { pkg -> AdaptiveIconCache.matchesPackagePrefix(key, pkg) }
            }
        }
    }

    fun trimToSize(targetEntries: Int) {
        val target = targetEntries.coerceAtLeast(0)
        synchronized(lock) {
            val iter = entries.entries.iterator()
            while (entries.size > target && iter.hasNext()) {
                iter.next().also { iter.remove() }
            }
        }
    }

    fun clear() = synchronized(lock) { entries.clear() }
}

interface IconLoader {
    fun getCached(
        componentKey: String,
        shape: IconShape,
        useThemedIcons: Boolean,
        themedBgColor: Int,
        themedFgColor: Int,
        legacyBgColor: Int,
        sizePx: Int = 192
    ): ImageBitmap?

    suspend fun loadIcon(
        componentKey: String,
        shape: IconShape,
        useThemedIcons: Boolean,
        themedBgColor: Int,
        themedFgColor: Int,
        legacyBgColor: Int,
        sizePx: Int = 192,
        priority: IconLoadPriority = IconLoadPriority.VISIBLE_HOME
    ): ImageBitmap

    suspend fun loadIconResult(
        componentKey: String,
        shape: IconShape,
        useThemedIcons: Boolean,
        themedBgColor: Int,
        themedFgColor: Int,
        legacyBgColor: Int,
        sizePx: Int = 192,
        priority: IconLoadPriority = IconLoadPriority.VISIBLE_HOME
    ): IconResult<ImageBitmap> = try {
        IconResult.Loaded(
            loadIcon(
                componentKey = componentKey,
                shape = shape,
                useThemedIcons = useThemedIcons,
                themedBgColor = themedBgColor,
                themedFgColor = themedFgColor,
                legacyBgColor = legacyBgColor,
                sizePx = sizePx,
                priority = priority
            )
        )
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: IconLoadCooldownException) {
        IconResult.Failed(cause = e, retryAfterMs = e.remainingMs)
    } catch (e: Exception) {
        IconResult.Failed(cause = e)
    }

    fun observeAllRevisions(): StateFlow<IconRevisionsSnapshot> = EMPTY_REVISIONS_FLOW

    fun currentRevision(packageName: String): Long = 0L

    companion object {
        private val EMPTY_REVISIONS_FLOW = MutableStateFlow(IconRevisionsSnapshot()).asStateFlow()
    }

    fun observeRevision(packageName: String): Flow<Long> = emptyFlow()

    fun currentPackagesRevision(packageNames: Collection<String>): Long = 0L

    fun observePackagesRevision(packageNames: Collection<String>): Flow<Long> = emptyFlow()

    fun isThemeIndependent(componentKey: String): Boolean = false

    fun quantizeSizePx(sizePx: Int): Int = AdaptiveIconCache.quantizeSizePx(sizePx)
}

@OptIn(ExperimentalCoroutinesApi::class)
class AdaptiveIconCache(context: Context) : TrimMemoryListener, IconLoader {

    private val appContext = context.applicationContext
    private val activityManager = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    private val isLowRam = activityManager?.isLowRamDevice == true
    private val memoryClassMb = activityManager?.memoryClass

    private val cacheSizeKb = calcCacheBudgetKbForDevice(
        memoryClassMb = memoryClassMb,
        runtimeMaxMemoryBytes = Runtime.getRuntime().maxMemory(),
        isLowRam = isLowRam
    )

    private val loaderParallelism = calcIconLoaderParallelism(
        availableProcessors = Runtime.getRuntime().availableProcessors(),
        isLowRam = isLowRam,
        memoryClassMb = memoryClassMb
    )

    // Máscaras pre-renderizadas acotadas por (forma, tamaño) para evitar recrear Path/Paint en cada ícono
    private val maxMaskCacheEntries = if (isLowRam) 2 else 4
    private val maskCacheLock = Any()
    private val maskCache = object : LinkedHashMap<String, Bitmap>(maxMaskCacheEntries, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?): Boolean =
            size > maxMaskCacheEntries
    }

    private val ioDispatcher = Dispatchers.IO.limitedParallelism(loaderParallelism)
    private val renderDispatcher = Dispatchers.Default.limitedParallelism(loaderParallelism)
    private val launcherApps = appContext.getSystemService(LauncherApps::class.java)
    private val userSerial: Long = runCatching {
        val um = appContext.getSystemService(UserManager::class.java)
        um?.getSerialNumberForUser(Process.myUserHandle()) ?: 0L
    }.getOrDefault(0L)
    private val packageUpdateTimeCache = ConcurrentHashMap<String, Long>()
    private val diskStore = FileIconDiskCache(
        cacheDir = appContext.cacheDir,
        maxSizeBytes = if (isLowRam) 16L * 1024L * 1024L else FileIconDiskCache.DEFAULT_MAX_SIZE_BYTES
    )
    private val activityInfoCache = BoundedActivityInfoCache<LauncherActivityInfo>(
        maxEntries = if (isLowRam) 128 else 256
    )

    private val engine = IconPipelineEngine<ImageBitmap>(
        cacheSizeKb = cacheSizeKb,
        isLowRam = isLowRam,
        maxConcurrency = loaderParallelism,
        ioDispatcher = ioDispatcher,
        onEvictAuxiliaryCaches = ::clearMaskCache,
        diskStore = diskStore,
        encodeForDisk = ::encodeBitmapToWebp,
        decodeFromDisk = ::decodeBitmapFromWebp,
        diskKeyProvider = { params, profile -> buildDiskKey(params, profile) },
        renderFn = { params -> renderIconEntry(params) }
    )

    private fun resolvePackageLastUpdateTime(pkg: String): Long {
        if (pkg.isBlank()) return 0L
        return packageUpdateTimeCache.getOrPut(pkg) {
            runCatching { appContext.packageManager.getPackageInfo(pkg, 0).lastUpdateTime }.getOrDefault(0L)
        }
    }

    private fun buildDiskKey(params: IconRenderParams, profile: IconAppearanceProfile?): IconDiskKey {
        val pkg = params.componentKey.substringBefore('/')
        val effectiveThemed = when (profile) {
            IconAppearanceProfile.THEME_INDEPENDENT,
            IconAppearanceProfile.LEGACY_USES_BG_FALLBACK -> false
            else -> params.useThemedIcons
        }
        val effectiveLegacyBg = when (profile) {
            IconAppearanceProfile.THEME_INDEPENDENT,
            IconAppearanceProfile.MONOCHROME_SUPPORTED -> 0
            else -> params.legacyBgColor
        }
        return IconDiskKey(
            componentKey = params.componentKey,
            userSerial = userSerial,
            lastUpdateTime = resolvePackageLastUpdateTime(pkg),
            sizeBucketPx = quantizeSizePx(params.sizePx, !isLowRam),
            shape = params.shape,
            useThemedIcons = effectiveThemed,
            themedBgColor = if (effectiveThemed) params.themedBgColor else 0,
            themedFgColor = if (effectiveThemed) params.themedFgColor else 0,
            legacyBgColor = effectiveLegacyBg,
            densityDpi = appContext.resources.displayMetrics.densityDpi
        )
    }

    private fun encodeBitmapToWebp(image: ImageBitmap): ByteArray? {
        val androidBmp = runCatching { image.asAndroidBitmap() }.getOrNull() ?: return null
        if (androidBmp.config == Bitmap.Config.HARDWARE) return null
        val out = ByteArrayOutputStream(8192)
        return if (androidBmp.compress(Bitmap.CompressFormat.WEBP_LOSSLESS, 100, out)) {
            out.toByteArray()
        } else {
            null
        }
    }

    private fun decodeBitmapFromWebp(bytes: ByteArray): ImageBitmap? {
        val opts = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.HARDWARE
        }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null
        decoded.prepareToDraw()
        return decoded.asImageBitmap()
    }

    private fun toHardwareImmutableOrSelf(softwareBitmap: Bitmap): Bitmap {
        val hw = runCatching { softwareBitmap.copy(Bitmap.Config.HARDWARE, false) }.getOrNull()
        if (hw != null) {
            hw.prepareToDraw()
            softwareBitmap.recycle()
            return hw
        }
        softwareBitmap.prepareToDraw()
        return softwareBitmap
    }

    fun metricsSnapshot(): IconMetricsSnapshot = engine.metricsSnapshot()

    companion object {
        private val SIZE_BUCKETS = intArrayOf(128, 192, 256, 384)
        internal const val SQUIRCLE_CONTROL_FACTOR = 0.08f
        internal val MASK_BITMAP_CONFIG = Bitmap.Config.ARGB_8888

        fun resolveFallbackInitial(label: String?, componentKey: String): String {
            val fromLabel = label?.trim()?.firstOrNull()
            if (fromLabel != null) return fromLabel.uppercase()
            val fromPkg = componentKey.substringBefore('/').substringAfterLast('.').firstOrNull()
            return fromPkg?.uppercase() ?: "?"
        }
        internal val MASK_XFER_MODE = PorterDuff.Mode.DST_IN
        internal val MONOCHROME_TINT_MODE = PorterDuff.Mode.SRC_IN
        private val MASK_XFER_MODE_INSTANCE = PorterDuffXfermode(MASK_XFER_MODE)
        private val DST_OVER_XFER_MODE_INSTANCE = PorterDuffXfermode(PorterDuff.Mode.DST_OVER)

        fun targetDensityForSizePx(sizePx: Int): Int = when {
            sizePx >= 256 -> android.util.DisplayMetrics.DENSITY_XXXHIGH
            sizePx >= 192 -> android.util.DisplayMetrics.DENSITY_XXHIGH
            else -> android.util.DisplayMetrics.DENSITY_XHIGH
        }

        internal fun sampleEdgeColorOrNull(samples: IntArray): Int? {
            if (samples.isEmpty()) return null
            var rSum = 0L
            var gSum = 0L
            var bSum = 0L
            for (px in samples) {
                val a = (px ushr 24) and 0xFF
                if (a <= 200) return null
                rSum += (px ushr 16) and 0xFF
                gSum += (px ushr 8) and 0xFF
                bSum += px and 0xFF
            }
            val meanR = (rSum / samples.size).toInt()
            val meanG = (gSum / samples.size).toInt()
            val meanB = (bSum / samples.size).toInt()
            for (px in samples) {
                val dr = kotlin.math.abs(((px ushr 16) and 0xFF) - meanR)
                val dg = kotlin.math.abs(((px ushr 8) and 0xFF) - meanG)
                val db = kotlin.math.abs((px and 0xFF) - meanB)
                if (dr > 48 || dg > 48 || db > 48) {
                    return null
                }
            }
            return (0xFF shl 24) or (meanR shl 16) or (meanG shl 8) or meanB
        }

        fun resolveSampledEdgeColorOrFallback(samples: IntArray, fallbackColor: Int): Int =
            sampleEdgeColorOrNull(samples) ?: fallbackColor

        fun quantizeSizePx(sizePx: Int, allowHighResBucket: Boolean = true): Int = when {
            sizePx <= 128 -> 128
            sizePx <= 192 -> 192
            sizePx <= 256 -> 256
            else -> if (allowHighResBucket) 384 else 256
        }

        fun buildCacheKey(
            componentKey: String,
            shape: IconShape,
            useThemedIcons: Boolean,
            themedBgColor: Int,
            themedFgColor: Int,
            legacyBgColor: Int,
            sizePx: Int = 192,
            appearanceProfile: IconAppearanceProfile = IconAppearanceProfile.THEME_INDEPENDENT,
            allowHighResBucket: Boolean = true
        ): String = buildString {
            val bucket = quantizeSizePx(sizePx, allowHighResBucket)
            append(componentKey)
            append('|').append(shape.name)
            when (appearanceProfile) {
                IconAppearanceProfile.MONOCHROME_SUPPORTED -> {
                    if (useThemedIcons) {
                        append("|themed|").append(themedBgColor).append('|').append(themedFgColor)
                    } else {
                        // Diferenciamos monocromo desactivado de THEME_INDEPENDENT para evitar colisión si luego se activa el tema
                        append("|unthemed")
                    }
                }
                IconAppearanceProfile.LEGACY_USES_BG_FALLBACK -> {
                    append("|legacy|").append(legacyBgColor)
                }
                IconAppearanceProfile.THEME_INDEPENDENT -> Unit
            }
            append('|').append(bucket)
        }

        /**
         * Busca en el bucket exacto y, si no existe, reutiliza un bucket más grande ya cacheado
         * considerando únicamente las dimensiones visuales relevantes para el perfil del ícono.
         */
        fun <V : Any> lookupWithLargerBucketFallback(
            cache: BoundedKeyedTrimCache<IconCacheKey, V>,
            componentKey: String,
            shape: IconShape,
            useThemedIcons: Boolean,
            themedBgColor: Int,
            themedFgColor: Int,
            legacyBgColor: Int,
            sizePx: Int = 192,
            appearanceProfile: IconAppearanceProfile? = null,
            allowHighResBucket: Boolean = true
        ): V? {
            val targetBucket = quantizeSizePx(sizePx, allowHighResBucket)
            val candidateProfiles = if (appearanceProfile != null) {
                listOf(appearanceProfile)
            } else {
                buildList {
                    add(IconAppearanceProfile.THEME_INDEPENDENT)
                    if (!useThemedIcons || themedBgColor != 0 || themedFgColor != 0) {
                        add(IconAppearanceProfile.MONOCHROME_SUPPORTED)
                    }
                    if (legacyBgColor != 0) {
                        add(IconAppearanceProfile.LEGACY_USES_BG_FALLBACK)
                    }
                }
            }

            for (bucket in SIZE_BUCKETS) {
                if (!allowHighResBucket && bucket > 256) continue
                if (bucket >= targetBucket) {
                    for (profile in candidateProfiles) {
                        val key = IconCacheKey.create(
                            componentKey = componentKey,
                            shape = shape,
                            useThemedIcons = useThemedIcons,
                            themedBgColor = themedBgColor,
                            themedFgColor = themedFgColor,
                            legacyBgColor = legacyBgColor,
                            sizePx = bucket,
                            appearanceProfile = profile,
                            allowHighResBucket = allowHighResBucket
                        )
                        cache.get(key)?.let { return it }
                    }
                }
            }
            return null
        }

        fun <V : Any> lookupWithLargerBucketFallback(
            cache: BoundedTrimCache<V>,
            componentKey: String,
            shape: IconShape,
            useThemedIcons: Boolean,
            themedBgColor: Int,
            themedFgColor: Int,
            legacyBgColor: Int,
            sizePx: Int = 192,
            appearanceProfile: IconAppearanceProfile? = null,
            allowHighResBucket: Boolean = true
        ): V? {
            val targetBucket = quantizeSizePx(sizePx, allowHighResBucket)
            val candidateProfiles = if (appearanceProfile != null) {
                listOf(appearanceProfile)
            } else {
                buildList {
                    add(IconAppearanceProfile.THEME_INDEPENDENT)
                    if (!useThemedIcons || themedBgColor != 0 || themedFgColor != 0) {
                        add(IconAppearanceProfile.MONOCHROME_SUPPORTED)
                    }
                    if (legacyBgColor != 0) {
                        add(IconAppearanceProfile.LEGACY_USES_BG_FALLBACK)
                    }
                }
            }

            for (bucket in SIZE_BUCKETS) {
                if (!allowHighResBucket && bucket > 256) continue
                if (bucket >= targetBucket) {
                    for (profile in candidateProfiles) {
                        val key = buildCacheKey(
                            componentKey = componentKey,
                            shape = shape,
                            useThemedIcons = useThemedIcons,
                            themedBgColor = themedBgColor,
                            themedFgColor = themedFgColor,
                            legacyBgColor = legacyBgColor,
                            sizePx = bucket,
                            appearanceProfile = profile,
                            allowHighResBucket = allowHighResBucket
                        )
                        cache.get(key)?.let { return it }
                    }
                }
            }
            return null
        }

        fun matchesPackagePrefix(cacheKey: String, packageName: String): Boolean =
            packageName.isNotEmpty() &&
                (cacheKey.startsWith("$packageName/") || cacheKey.startsWith("$packageName|"))
    }

    override fun onTrimMemory(level: Int) {
        when (resolveTrimAction(level)) {
            TrimAction.KEEP -> Unit
            TrimAction.TRIM_UI_HIDDEN -> trimMaskCacheToOne()
            TrimAction.TRIM_GENTLE -> {
                trimMaskCacheToOne()
                activityInfoCache.trimToSize(if (isLowRam) 64 else 128)
            }
            TrimAction.EVICT_ALL -> activityInfoCache.clear()
        }
        engine.onTrimMemory(level)
    }

    fun invalidatePackage(packageName: String) {
        packageUpdateTimeCache.remove(packageName)
        activityInfoCache.invalidatePackage(packageName)
        engine.invalidatePackage(packageName)
    }

    fun invalidatePackages(packageNames: Collection<String>) {
        for (pkg in packageNames) {
            packageUpdateTimeCache.remove(pkg)
        }
        activityInfoCache.invalidatePackages(packageNames)
        engine.invalidatePackages(packageNames)
    }

    fun invalidateThemedIcons() {
        engine.invalidateThemedIcons()
    }

    fun invalidateThemeAndLegacyIcons() {
        engine.invalidateThemeAndLegacyIcons()
    }

    fun clear() {
        activityInfoCache.clear()
        engine.clear()
    }

    fun close() {
        activityInfoCache.clear()
        engine.close()
    }

    override fun quantizeSizePx(sizePx: Int): Int =
        AdaptiveIconCache.quantizeSizePx(sizePx, allowHighResBucket = !isLowRam)

    override fun observeAllRevisions(): StateFlow<IconRevisionsSnapshot> = engine.observeAllRevisions()

    override fun currentRevision(packageName: String): Long = engine.currentRevision(packageName)

    override fun observeRevision(packageName: String): Flow<Long> = engine.observeRevision(packageName)

    override fun currentPackagesRevision(packageNames: Collection<String>): Long =
        engine.currentPackagesRevision(packageNames)

    override fun observePackagesRevision(packageNames: Collection<String>): Flow<Long> =
        engine.observePackagesRevision(packageNames)

    override fun isThemeIndependent(componentKey: String): Boolean =
        engine.isThemeIndependent(componentKey)

    fun prunePackages(packageNames: Collection<String>) {
        activityInfoCache.invalidatePackages(packageNames)
        engine.prunePackages(packageNames)
    }

    override fun getCached(
        componentKey: String,
        shape: IconShape,
        useThemedIcons: Boolean,
        themedBgColor: Int,
        themedFgColor: Int,
        legacyBgColor: Int,
        sizePx: Int
    ): ImageBitmap? = engine.getCached(
        componentKey = componentKey,
        shape = shape,
        useThemedIcons = useThemedIcons,
        themedBgColor = themedBgColor,
        themedFgColor = themedFgColor,
        legacyBgColor = legacyBgColor,
        sizePx = sizePx
    )

    override suspend fun loadIcon(
        componentKey: String,
        shape: IconShape,
        useThemedIcons: Boolean,
        themedBgColor: Int,
        themedFgColor: Int,
        legacyBgColor: Int,
        sizePx: Int,
        priority: IconLoadPriority
    ): ImageBitmap = engine.loadIcon(
        componentKey = componentKey,
        shape = shape,
        useThemedIcons = useThemedIcons,
        themedBgColor = themedBgColor,
        themedFgColor = themedFgColor,
        legacyBgColor = legacyBgColor,
        sizePx = sizePx,
        priority = priority
    )

    override suspend fun loadIconResult(
        componentKey: String,
        shape: IconShape,
        useThemedIcons: Boolean,
        themedBgColor: Int,
        themedFgColor: Int,
        legacyBgColor: Int,
        sizePx: Int,
        priority: IconLoadPriority
    ): IconResult<ImageBitmap> = engine.loadIconResult(
        componentKey = componentKey,
        shape = shape,
        useThemedIcons = useThemedIcons,
        themedBgColor = themedBgColor,
        themedFgColor = themedFgColor,
        legacyBgColor = legacyBgColor,
        sizePx = sizePx,
        priority = priority
    )

    fun prewarmIcons(
        scope: CoroutineScope,
        componentKeys: List<String>,
        shape: IconShape,
        useThemedIcons: Boolean,
        themedBgColor: Int,
        themedFgColor: Int,
        legacyBgColor: Int,
        sizePx: Int
    ): Job = engine.prewarmIcons(
        scope = scope,
        componentKeys = componentKeys,
        shape = shape,
        useThemedIcons = useThemedIcons,
        themedBgColor = themedBgColor,
        themedFgColor = themedFgColor,
        legacyBgColor = legacyBgColor,
        sizePx = sizePx
    )

    fun prewarmIconsWithSizes(
        scope: CoroutineScope,
        items: List<Pair<String, Int>>,
        shape: IconShape,
        useThemedIcons: Boolean,
        themedBgColor: Int,
        themedFgColor: Int,
        legacyBgColor: Int
    ): Job = engine.prewarmIconsWithSizes(
        scope = scope,
        items = items,
        shape = shape,
        useThemedIcons = useThemedIcons,
        themedBgColor = themedBgColor,
        themedFgColor = themedFgColor,
        legacyBgColor = legacyBgColor
    )

    private suspend fun renderIconEntry(params: IconRenderParams): RenderedIcon<ImageBitmap> {
        // InFlightKeyedLoader ya ejecuta en ioDispatcher: resolvemos el Drawable acá y saltamos una sola vez a renderDispatcher
        val drawable = traceDebug("IconResolve") {
            resolveDrawable(params.componentKey, params.sizePx)
        }
        return withContext(renderDispatcher) {
            traceDebug("IconRender") {
                val renderedResult = renderIconBitmap(
                    drawable = drawable,
                    componentKey = params.componentKey,
                    shape = params.shape,
                    useThemedIcons = params.useThemedIcons,
                    themedBgColor = params.themedBgColor,
                    themedFgColor = params.themedFgColor,
                    legacyBgColor = params.legacyBgColor,
                    sizePx = params.sizePx
                )
                val sizeKb = (renderedResult.bitmap.allocationByteCount / 1024).coerceAtLeast(1)
                val diskBytes = if (!renderedResult.isFallback) {
                    val out = ByteArrayOutputStream(8192)
                    if (renderedResult.bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSLESS, 100, out)) {
                        out.toByteArray()
                    } else {
                        null
                    }
                } else {
                    null
                }
                val finalBitmap = toHardwareImmutableOrSelf(renderedResult.bitmap)
                RenderedIcon(
                    value = finalBitmap.asImageBitmap(),
                    profile = renderedResult.profile,
                    sizeKb = sizeKb,
                    isFallback = renderedResult.isFallback,
                    diskBytes = diskBytes
                )
            }
        }
    }

    private data class RenderedBitmapResult(
        val bitmap: Bitmap,
        val profile: IconAppearanceProfile,
        val isFallback: Boolean
    )

    private fun renderIconBitmap(
        drawable: Drawable?,
        componentKey: String,
        shape: IconShape,
        useThemedIcons: Boolean,
        themedBgColor: Int,
        themedFgColor: Int,
        legacyBgColor: Int,
        sizePx: Int
    ): RenderedBitmapResult {
        // Renderizamos sobre un único bitmap ARGB_8888 y aplicamos la máscara en el mismo buffer (DST_IN)
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        var isFallback = false
        var hardwareCopy: Bitmap? = null

        val profile = try {
            val renderDrawable: Drawable? = if (drawable is BitmapDrawable && drawable.bitmap?.config == Bitmap.Config.HARDWARE) {
                hardwareCopy = drawable.bitmap?.copy(Bitmap.Config.ARGB_8888, false)
                hardwareCopy?.let { BitmapDrawable(appContext.resources, it) } ?: drawable
            } else {
                drawable
            }

            when {
                renderDrawable == null -> {
                    isFallback = true
                    drawFallbackGlyph(canvas, componentKey, legacyBgColor, sizePx)
                    IconAppearanceProfile.LEGACY_USES_BG_FALLBACK
                }

                renderDrawable is AdaptiveIconDrawable -> {
                    renderAdaptiveDrawable(
                        canvas = canvas,
                        drawable = renderDrawable,
                        useThemedIcons = useThemedIcons,
                        themedBgColor = themedBgColor,
                        themedFgColor = themedFgColor,
                        sizePx = sizePx
                    )
                }

                else -> {
                    renderLegacyDrawable(
                        bitmap = bitmap,
                        canvas = canvas,
                        drawable = renderDrawable,
                        legacyBgColor = legacyBgColor,
                        sizePx = sizePx
                    )
                }
            }
        } catch (_: Exception) {
            isFallback = true
            canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
            drawFallbackGlyph(canvas, componentKey, legacyBgColor, sizePx)
            IconAppearanceProfile.LEGACY_USES_BG_FALLBACK
        } finally {
            hardwareCopy?.recycle()
        }

        val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            xfermode = MASK_XFER_MODE_INSTANCE
        }
        canvas.drawBitmap(getOrCreateMaskBitmap(shape, sizePx), 0f, 0f, maskPaint)
        return RenderedBitmapResult(bitmap = bitmap, profile = profile, isFallback = isFallback)
    }

    private fun resolveDrawable(componentKey: String, targetSizePx: Int): Drawable? {
        val pkg = componentKey.substringBefore('/')
        val cls = componentKey.substringAfter('/', "")
        if (pkg.isBlank()) return null

        val densityDpi = maxOf(
            appContext.resources.displayMetrics.densityDpi,
            targetDensityForSizePx(targetSizePx)
        )
        if (launcherApps != null && cls.isNotBlank()) {
            val userHandle = Process.myUserHandle()
            val cachedInfo = activityInfoCache.get(componentKey)
            val activityInfo = cachedInfo ?: run {
                val component = ComponentName(pkg, cls)
                val direct = try {
                    val intent = Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_LAUNCHER)
                        .setComponent(component)
                    launcherApps.resolveActivity(intent, userHandle)
                } catch (_: Exception) {
                    null
                }
                val resolved = direct ?: try {
                    // Fallback si el componente no responde al intent LAUNCHER estándar
                    launcherApps.getActivityList(pkg, userHandle)
                        .firstOrNull { it.componentName.className == cls }
                } catch (_: Exception) {
                    null
                }
                if (resolved != null) {
                    activityInfoCache.put(componentKey, resolved)
                }
                resolved
            }
            if (activityInfo != null) {
                try {
                    return activityInfo.getBadgedIcon(densityDpi)
                } catch (_: Exception) {
                    // Si la metadata cacheada quedó obsoleta, invalidamos esta entrada y seguimos con fallback
                    activityInfoCache.invalidatePackage(pkg)
                }
            }
        }

        val pm = appContext.packageManager
        if (cls.isNotBlank()) {
            try {
                return pm.getActivityIcon(ComponentName(pkg, cls))
            } catch (_: Exception) {
                // Fallback a ícono de aplicación
            }
        }
        return try {
            pm.getApplicationIcon(pkg)
        } catch (_: Exception) {
            null
        }
    }

    private fun renderAdaptiveDrawable(
        canvas: Canvas,
        drawable: AdaptiveIconDrawable,
        useThemedIcons: Boolean,
        themedBgColor: Int,
        themedFgColor: Int,
        sizePx: Int
    ): IconAppearanceProfile {
        val hasMonochrome = drawable.monochrome != null
        if (useThemedIcons) {
            val mono = drawable.monochrome
            if (mono != null) {
                canvas.drawColor(themedBgColor)
                val inset = (sizePx * 0.25f).toInt()
                val copy = mono.constantState?.newDrawable()?.mutate() ?: mono.mutate()
                copy.colorFilter = PorterDuffColorFilter(themedFgColor, MONOCHROME_TINT_MODE)
                copy.setBounds(-inset, -inset, sizePx + inset, sizePx + inset)
                copy.draw(canvas)
                return IconAppearanceProfile.MONOCHROME_SUPPORTED
            }
        }

        // En AdaptiveIconDrawable estándar, las capas se extienden 25% por fuera del viewport de 72dp (total 108dp)
        val inset = (sizePx * 0.25f).toInt()
        val boundsLeft = -inset
        val boundsTop = -inset
        val boundsRight = sizePx + inset
        val boundsBottom = sizePx + inset

        val bg = drawable.background?.constantState?.newDrawable()?.mutate() ?: drawable.background?.mutate()
        if (bg != null) {
            bg.setBounds(boundsLeft, boundsTop, boundsRight, boundsBottom)
            bg.draw(canvas)
        } else {
            canvas.drawColor(Color.WHITE)
        }

        val fg = drawable.foreground?.constantState?.newDrawable()?.mutate() ?: drawable.foreground?.mutate()
        if (fg != null) {
            fg.setBounds(boundsLeft, boundsTop, boundsRight, boundsBottom)
            fg.draw(canvas)
        }

        return if (hasMonochrome) {
            IconAppearanceProfile.MONOCHROME_SUPPORTED
        } else {
            IconAppearanceProfile.THEME_INDEPENDENT
        }
    }

    private fun renderLegacyDrawable(
        bitmap: Bitmap,
        canvas: Canvas,
        drawable: Drawable,
        legacyBgColor: Int,
        sizePx: Int
    ): IconAppearanceProfile {
        val copy = drawable.constantState?.newDrawable()?.mutate() ?: drawable.mutate()
        val padding = (sizePx * 0.08f).toInt()
        val w = copy.intrinsicWidth
        val h = copy.intrinsicHeight
        val targetSize = sizePx - padding * 2
        if (w > 0 && h > 0 && w != h) {
            val scale = min(targetSize.toFloat() / w, targetSize.toFloat() / h)
            val drawW = (w * scale).toInt()
            val drawH = (h * scale).toInt()
            val left = (sizePx - drawW) / 2
            val top = (sizePx - drawH) / 2
            copy.setBounds(left, top, left + drawW, top + drawH)
        } else {
            copy.setBounds(padding, padding, sizePx - padding, sizePx - padding)
        }
        copy.draw(canvas)

        // Muestreamos los bordes del ícono para pintar el fondo detrás sin alocar un segundo bitmap
        val edgeColor = sampleEdgeColor(bitmap, sizePx, padding)
        val bgPaint = Paint().apply {
            xfermode = DST_OVER_XFER_MODE_INSTANCE
            color = edgeColor ?: legacyBgColor
        }
        canvas.drawRect(0f, 0f, sizePx.toFloat(), sizePx.toFloat(), bgPaint)

        return if (edgeColor != null) {
            IconAppearanceProfile.THEME_INDEPENDENT
        } else {
            IconAppearanceProfile.LEGACY_USES_BG_FALLBACK
        }
    }

    private fun sampleEdgeColor(bmp: Bitmap, sizePx: Int, padding: Int): Int? {
        val inset = (padding + (sizePx * 0.04f).toInt()).coerceIn(0, sizePx / 4)
        val maxIdx = (sizePx - 1 - inset).coerceAtLeast(0)
        val mid = sizePx / 2
        val xs = intArrayOf(inset, maxIdx, inset, maxIdx, mid, mid, inset, maxIdx)
        val ys = intArrayOf(inset, inset, maxIdx, maxIdx, inset, maxIdx, mid, mid)
        val samples = IntArray(xs.size) { i -> bmp.getPixel(xs[i], ys[i]) }
        return sampleEdgeColorOrNull(samples)
    }

    private fun drawFallbackGlyph(canvas: Canvas, componentKey: String, bgColor: Int, sizePx: Int) {
        ColorDrawable(bgColor).apply {
            setBounds(0, 0, sizePx, sizePx)
            draw(canvas)
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
            textSize = sizePx * 0.42f
        }
        val cachedLabel = activityInfoCache.get(componentKey)?.label?.toString()
            ?: runCatching {
                val pkg = componentKey.substringBefore('/')
                val pm = appContext.packageManager
                pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
            }.getOrNull()
        val initial = resolveFallbackInitial(cachedLabel, componentKey)
        val y = sizePx / 2f - (paint.descent() + paint.ascent()) / 2f
        canvas.drawText(initial, sizePx / 2f, y, paint)
    }

    private fun getOrCreateMaskBitmap(shape: IconShape, sizePx: Int): Bitmap {
        val maskKey = "${shape.name}|$sizePx"
        synchronized(maskCacheLock) {
            maskCache[maskKey]?.let { return it }
        }
        val mask = Bitmap.createBitmap(sizePx, sizePx, MASK_BITMAP_CONFIG)
        val canvas = Canvas(mask)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
        canvas.drawPath(buildMaskPath(shape, sizePx.toFloat()), paint)
        synchronized(maskCacheLock) {
            maskCache.putIfAbsent(maskKey, mask)?.let { existing ->
                // Otra corrutina creó la misma máscara en paralelo; devolvemos la existente
                mask.recycle()
                return existing
            }
        }
        return mask
    }

    private fun trimMaskCacheToOne() {
        synchronized(maskCacheLock) {
            val iter = maskCache.entries.iterator()
            while (maskCache.size > 1 && iter.hasNext()) {
                iter.next().also { iter.remove() }
            }
        }
    }

    private fun clearMaskCache() {
        // Soltamos referencias sin recycle() manual para no romper renders concurrentes en curso
        synchronized(maskCacheLock) {
            maskCache.clear()
        }
    }

    private fun buildMaskPath(shape: IconShape, size: Float): Path {
        val path = Path()
        val rect = RectF(0f, 0f, size, size)
        when (shape) {
            IconShape.CIRCLE -> {
                path.addOval(rect, Path.Direction.CW)
            }

            IconShape.ROUNDED_SQUARE -> {
                val r = size * 0.24f
                path.addRoundRect(rect, r, r, Path.Direction.CW)
            }

            IconShape.SQUIRCLE -> {
                val half = size / 2f
                val ctrl = size * SQUIRCLE_CONTROL_FACTOR
                path.moveTo(half, 0f)
                path.cubicTo(size - ctrl, 0f, size, ctrl, size, half)
                path.cubicTo(size, size - ctrl, size - ctrl, size, half, size)
                path.cubicTo(ctrl, size, 0f, size - ctrl, 0f, half)
                path.cubicTo(0f, ctrl, ctrl, 0f, half, 0f)
                path.close()
            }

            IconShape.TEARDROP -> {
                val r = size * 0.48f
                val small = size * 0.14f
                val radii = floatArrayOf(r, r, r, r, small, small, r, r)
                path.addRoundRect(rect, radii, Path.Direction.CW)
            }

            IconShape.HEXAGON -> {
                val half = size / 2f
                val radius = half * 0.96f
                for (i in 0 until 6) {
                    val angle = Math.toRadians((60.0 * i) - 30.0)
                    val x = half + (radius * kotlin.math.cos(angle)).toFloat()
                    val y = half + (radius * kotlin.math.sin(angle)).toFloat()
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
            }

            IconShape.PILL -> {
                val r = size * 0.36f
                path.addRoundRect(rect, r, r, Path.Direction.CW)
            }

            IconShape.COOKIE -> {
                val half = size / 2f
                val base = half * 0.88f
                val amp = half * 0.08f
                val steps = 64
                for (i in 0 until steps) {
                    val theta = (2.0 * Math.PI * i) / steps
                    val radius = base + amp * kotlin.math.cos(8.0 * theta).toFloat()
                    val x = half + radius * kotlin.math.cos(theta).toFloat()
                    val y = half + radius * kotlin.math.sin(theta).toFloat()
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
            }

            IconShape.DIAMOND -> {
                val half = size / 2f
                val inset = size * 0.04f
                path.moveTo(half, inset)
                path.lineTo(size - inset, half)
                path.lineTo(half, size - inset)
                path.lineTo(inset, half)
                path.close()
            }

            IconShape.PENTAGON -> {
                val half = size / 2f
                val radius = half * 0.96f
                for (i in 0 until 5) {
                    val angle = Math.toRadians((72.0 * i) - 90.0)
                    val x = half + (radius * kotlin.math.cos(angle)).toFloat()
                    val y = half + (radius * kotlin.math.sin(angle)).toFloat()
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
            }

            IconShape.OCTAGON -> {
                val half = size / 2f
                val radius = half * 0.96f
                for (i in 0 until 8) {
                    val angle = Math.toRadians((45.0 * i) - 22.5)
                    val x = half + (radius * kotlin.math.cos(angle)).toFloat()
                    val y = half + (radius * kotlin.math.sin(angle)).toFloat()
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
            }

            IconShape.HEART -> {
                path.moveTo(size * 0.50f, size * 0.90f)
                path.cubicTo(size * 0.14f, size * 0.66f, size * 0.04f, size * 0.42f, size * 0.12f, size * 0.24f)
                path.cubicTo(size * 0.20f, size * 0.08f, size * 0.40f, size * 0.08f, size * 0.50f, size * 0.26f)
                path.cubicTo(size * 0.60f, size * 0.08f, size * 0.80f, size * 0.08f, size * 0.88f, size * 0.24f)
                path.cubicTo(size * 0.96f, size * 0.42f, size * 0.86f, size * 0.66f, size * 0.50f, size * 0.90f)
                path.close()
            }

            IconShape.CLOVER -> {
                val half = size / 2f
                val base = half * 0.78f
                val amp = half * 0.18f
                val steps = 64
                for (i in 0 until steps) {
                    val theta = (2.0 * Math.PI * i) / steps
                    val radius = base + amp * kotlin.math.cos(4.0 * theta).toFloat()
                    val x = half + radius * kotlin.math.cos(theta).toFloat()
                    val y = half + radius * kotlin.math.sin(theta).toFloat()
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
            }

            IconShape.ARCH -> {
                val topR = size * 0.50f
                val botR = size * 0.14f
                val radii = floatArrayOf(topR, topR, topR, topR, botR, botR, botR, botR)
                path.addRoundRect(rect, radii, Path.Direction.CW)
            }
        }
        return path
    }

    private inline fun <T> traceDebug(sectionName: String, block: () -> T): T {
        if (BuildConfig.DEBUG) {
            Trace.beginSection(sectionName)
            return try {
                block()
            } finally {
                Trace.endSection()
            }
        }
        return block()
    }
}
