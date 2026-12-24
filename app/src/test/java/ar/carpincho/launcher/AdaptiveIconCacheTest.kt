/**
 * Qué hace: Pruebas TDD para deduplicación in-flight, paralelismo acotado y presupuesto en KB de AdaptiveIconCache (E6).
 * Cómo se usa: Ejecutar con ./gradlew testDebugUnitTest.
 */
package ar.carpincho.launcher

import android.content.ComponentCallbacks2
import android.graphics.Bitmap
import android.graphics.PorterDuff
import android.util.DisplayMetrics
import ar.carpincho.launcher.TrimMemoryDispatcher
import ar.carpincho.launcher.TrimMemoryListener
import ar.carpincho.launcher.data.apps.AdaptiveIconCache
import ar.carpincho.launcher.data.apps.BoundedKeyedTrimCache
import ar.carpincho.launcher.data.apps.IconCacheKey
import ar.carpincho.launcher.data.apps.IconAppearanceProfile
import ar.carpincho.launcher.data.apps.InFlightKeyedLoader
import ar.carpincho.launcher.data.apps.calcCacheBudgetKb
import ar.carpincho.launcher.data.apps.calcIconLoaderParallelism
import ar.carpincho.launcher.data.apps.resolveTrimAction
import ar.carpincho.launcher.data.apps.TrimAction
import ar.carpincho.launcher.domain.model.DockItem
import ar.carpincho.launcher.domain.model.GridItem
import ar.carpincho.launcher.domain.model.HomePageModel
import ar.carpincho.launcher.domain.model.IconShape
import ar.carpincho.launcher.ui.components.resolvePlaceholderFontSizeSp
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
class AdaptiveIconCacheTest {

    @Test
    fun `calcCacheBudgetKb reduce el presupuesto en dispositivos de poca RAM`() {
        val maxMemory = 512L * 1024L * 1024L
        val normal = ar.carpincho.launcher.data.apps.calcCacheBudgetKb(maxMemory, isLowRam = false)
        val low = ar.carpincho.launcher.data.apps.calcCacheBudgetKb(maxMemory, isLowRam = true)

        assertTrue("low=$low debe ser menor que normal=$normal", low < normal)
        assertTrue("El mínimo para que la caché sirva en low-RAM es 4 MB", low >= 4 * 1024)
    }

    @Test
    fun `calcCacheBudgetKbForDevice acota por memoryClass cuando es menor a runtimeMaxMemory`() {
        val constrained = ar.carpincho.launcher.data.apps.calcCacheBudgetKbForDevice(
            memoryClassMb = 64,
            runtimeMaxMemoryBytes = 512L * 1024L * 1024L,
            isLowRam = false
        )
        assertEquals(ar.carpincho.launcher.data.apps.calcCacheBudgetKb(64L * 1024L * 1024L, isLowRam = false), constrained)
    }

    @Test
    fun `InFlightKeyedLoader deduplica pedidos simultaneos de la misma clave`() = runTest {
        val loader = InFlightKeyedLoader<String>(dispatcher = Dispatchers.Default.limitedParallelism(3))
        val gate = CompletableDeferred<Unit>()
        val invocations = AtomicInteger(0)

        val jobs = (1..5).map {
            async {
                loader.getOrLoad("pkg.a/.Main|SQUIRCLE") {
                    invocations.incrementAndGet()
                    gate.await()
                    "bitmap-a"
                }
            }
        }

        // Pequeña espera en hilo real para que las corrutinas lleguen a la barrera
        while (invocations.get() == 0) {
            kotlinx.coroutines.yield()
        }
        gate.complete(Unit)

        val results = jobs.awaitAll()
        assertEquals(List(5) { "bitmap-a" }, results)
        assertEquals(1, invocations.get())
    }

    @Test
    fun `calcCacheBudgetKb acota memoria entre 8MB y 48MB para cachear carpetas completas`() {
        assertEquals(8 * 1024, calcCacheBudgetKb(maxMemoryBytes = 16L * 1024L * 1024L))
        assertEquals(48 * 1024, calcCacheBudgetKb(maxMemoryBytes = 1024L * 1024L * 1024L))
        val mid = calcCacheBudgetKb(maxMemoryBytes = 256L * 1024L * 1024L)
        assertEquals(43690, mid) // 256MB / 6 = 43690 KB (~42.7 MB)
    }

    @Test
    fun `claves de cache distinguen sizePx y matchesPackagePrefix invalida paquete exacto`() {
        val k128 = IconCacheKey.create("pkg.a/.Main", IconShape.SQUIRCLE, false, 1, 2, 3, sizePx = 110, appearanceProfile = IconAppearanceProfile.THEME_INDEPENDENT)
        val k256 = IconCacheKey.create("pkg.a/.Main", IconShape.SQUIRCLE, false, 1, 2, 3, sizePx = 250, appearanceProfile = IconAppearanceProfile.THEME_INDEPENDENT)
        assertNotEquals(k128, k256)

        assertTrue(AdaptiveIconCache.matchesPackagePrefix(k128.componentKey, "pkg.a"))
        assertTrue(AdaptiveIconCache.matchesPackagePrefix("pkg.a|SQUIRCLE|false|3|128", "pkg.a"))
        assertFalse(AdaptiveIconCache.matchesPackagePrefix("pkg.a.extra/.Main|SQUIRCLE|false|3|128", "pkg.a"))
    }

    @Suppress("DEPRECATION")
    @Test
    fun `K onTrimMemory distingue todos los niveles de ComponentCallbacks2 sin evictar iconos en UI_HIDDEN`() {
        val cases = listOf(
            0 to TrimAction.KEEP,
            ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE to TrimAction.KEEP,
            ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN to TrimAction.TRIM_UI_HIDDEN,
            ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW to TrimAction.TRIM_GENTLE,
            ComponentCallbacks2.TRIM_MEMORY_BACKGROUND to TrimAction.TRIM_GENTLE,
            ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL to TrimAction.EVICT_ALL,
            ComponentCallbacks2.TRIM_MEMORY_MODERATE to TrimAction.EVICT_ALL,
            ComponentCallbacks2.TRIM_MEMORY_COMPLETE to TrimAction.EVICT_ALL
        )
        for ((level, expected) in cases) {
            assertEquals("Nivel $level", expected, resolveTrimAction(level))
        }

        val cache = BoundedKeyedTrimCache<String, String>(maxSizeKb = 400) { _, _ -> 100 }
        cache.put("k1", "v1")
        cache.put("k2", "v2")
        cache.put("k3", "v3")
        cache.put("k4", "v4")
        assertEquals(400, cache.size())

        // Presión moderada conserva la caché intacta
        cache.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE)
        assertEquals(400, cache.size())

        // UI_HIDDEN conserva los íconos cacheados del home sin cortarlos a la mitad
        cache.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
        assertEquals(400, cache.size())

        // BACKGROUND hace un recorte suave (25%)
        cache.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)
        assertEquals(300, cache.size())

        // Presión crítica libera toda la caché
        cache.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL)
        assertEquals(0, cache.size())
    }

    @Suppress("DEPRECATION")
    @Test
    fun `K TrimMemoryDispatcher reenvia onTrimMemory y onLowMemory y permite desregistrar sin retener`() {
        val dispatcher = TrimMemoryDispatcher()
        val received = mutableListOf<Int>()
        val listener = TrimMemoryListener { level -> received += level }

        dispatcher.register(listener)
        dispatcher.dispatchTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
        dispatcher.dispatchLowMemory()
        assertEquals(
            listOf(
                ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN,
                ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL
            ),
            received
        )

        dispatcher.unregister(listener)
        dispatcher.dispatchTrimMemory(ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
        assertEquals(2, received.size)
        assertEquals(0, dispatcher.listenerCount())
    }

    @Test
    fun `bucket lookup reutiliza icono mas grande ya cacheado para previews chicas sin duplicar bitmaps`() {
        val cache = BoundedKeyedTrimCache<IconCacheKey, String>(maxSizeKb = 1024) { _, _ -> 144 }
        val key192 = IconCacheKey.create("pkg.a/.Main", IconShape.SQUIRCLE, false, 1, 2, 3, sizePx = 192, appearanceProfile = IconAppearanceProfile.THEME_INDEPENDENT)
        cache.put(key192, "bmp-192")

        val reused = AdaptiveIconCache.lookupWithLargerBucketFallback(
            cache = cache,
            componentKey = "pkg.a/.Main",
            shape = IconShape.SQUIRCLE,
            useThemedIcons = false,
            themedBgColor = 1,
            themedFgColor = 2,
            legacyBgColor = 3,
            sizePx = 42 // quantize -> 128
        )
        assertEquals("bmp-192", reused)
    }

    @Test
    fun `calcIconLoaderParallelism escala segun nucleos y acota a 2 en low-RAM o poca memoria`() {
        val normal8Cores = calcIconLoaderParallelism(availableProcessors = 8, isLowRam = false)
        assertTrue("normal8Cores=$normal8Cores debe estar entre 4 y 6", normal8Cores in 4..6)

        val normal4Cores = calcIconLoaderParallelism(availableProcessors = 4, isLowRam = false)
        assertEquals(3, normal4Cores)

        val normal2Cores = calcIconLoaderParallelism(availableProcessors = 2, isLowRam = false)
        assertEquals(2, normal2Cores)

        val lowRam = calcIconLoaderParallelism(availableProcessors = 8, isLowRam = true)
        assertEquals(2, lowRam)

        val lowMemoryClass = calcIconLoaderParallelism(availableProcessors = 8, isLowRam = false, memoryClassMb = 128)
        assertEquals(2, lowMemoryClass)
    }

    @Test
    fun `InFlightKeyedLoader carga multiples claves distintas en paralelo simultaneamente`() = runTest {
        val loader = InFlightKeyedLoader<String>(dispatcher = Dispatchers.IO.limitedParallelism(6))
        val started = AtomicInteger(0)
        val allStarted = CompletableDeferred<Unit>()

        val jobs = (1..6).map { idx ->
            async {
                loader.getOrLoad("pkg.$idx/.Main|SQUIRCLE") {
                    if (started.incrementAndGet() == 6) {
                        allStarted.complete(Unit)
                    }
                    allStarted.await()
                    "bmp-$idx"
                }
            }
        }

        val results = jobs.awaitAll()
        assertEquals(6, started.get())
        assertEquals((1..6).map { "bmp-$it" }, results)
    }

    @Test
    fun `MONOCHROME_SUPPORTED sin tema no colisiona con THEME_INDEPENDENT ni se devuelve con useThemedIcons activo`() {
        val cache = BoundedKeyedTrimCache<IconCacheKey, String>(maxSizeKb = 1024) { _, _ -> 64 }
        val unthemedMonoKey = IconCacheKey.create(
            componentKey = "pkg.mono/.Main",
            shape = IconShape.SQUIRCLE,
            useThemedIcons = false,
            themedBgColor = 0,
            themedFgColor = 0,
            legacyBgColor = 0,
            sizePx = 192,
            appearanceProfile = IconAppearanceProfile.MONOCHROME_SUPPORTED
        )
        val independentThemedKey = IconCacheKey.create(
            componentKey = "pkg.mono/.Main",
            shape = IconShape.SQUIRCLE,
            useThemedIcons = true,
            themedBgColor = 100,
            themedFgColor = 200,
            legacyBgColor = 0,
            sizePx = 192,
            appearanceProfile = IconAppearanceProfile.THEME_INDEPENDENT
        )

        assertNotEquals(unthemedMonoKey, independentThemedKey)
        cache.put(unthemedMonoKey, "bmp-unthemed-mono")

        // Con perfil desconocido y useThemedIcons = true no debe devolver el ícono sin tema
        val wrongHit = AdaptiveIconCache.lookupWithLargerBucketFallback(
            cache = cache,
            componentKey = "pkg.mono/.Main",
            shape = IconShape.SQUIRCLE,
            useThemedIcons = true,
            themedBgColor = 100,
            themedFgColor = 200,
            legacyBgColor = 0,
            sizePx = 192,
            appearanceProfile = null
        )
        org.junit.Assert.assertNull(wrongHit)

        // Con perfil desconocido y useThemedIcons = false sí debe reutilizar el ícono sin tema
        val validHit = AdaptiveIconCache.lookupWithLargerBucketFallback(
            cache = cache,
            componentKey = "pkg.mono/.Main",
            shape = IconShape.SQUIRCLE,
            useThemedIcons = false,
            themedBgColor = 0,
            themedFgColor = 0,
            legacyBgColor = 0,
            sizePx = 192,
            appearanceProfile = null
        )
        assertEquals("bmp-unthemed-mono", validHit)
    }

    @Test
    fun `mascara usa ARGB_8888 para recorte confiable con DST_IN y monocromo usa SRC_IN`() {
        assertEquals(Bitmap.Config.ARGB_8888, AdaptiveIconCache.MASK_BITMAP_CONFIG)
        assertEquals(PorterDuff.Mode.DST_IN, AdaptiveIconCache.MASK_XFER_MODE)
        assertEquals(PorterDuff.Mode.SRC_IN, AdaptiveIconCache.MONOCHROME_TINT_MODE)
    }

    @Test
    fun `resolveFallbackInitial usa la inicial del label de la app y cae al paquete solo si falta`() {
        assertEquals("W", AdaptiveIconCache.resolveFallbackInitial("WhatsApp", "com.whatsapp/.Main"))
        assertEquals("C", AdaptiveIconCache.resolveFallbackInitial("  camara", "org.lineageos.snap/.Camera"))
        assertEquals("S", AdaptiveIconCache.resolveFallbackInitial("", "org.lineageos.snap/.Camera"))
        assertEquals("S", AdaptiveIconCache.resolveFallbackInitial(null, "org.lineageos.snap/.Camera"))
    }

    @Test
    fun `targetDensityForSizePx solicita XXHIGH y XXXHIGH para iconos grandes de tablet`() {
        assertEquals(DisplayMetrics.DENSITY_XHIGH, AdaptiveIconCache.targetDensityForSizePx(128))
        assertEquals(DisplayMetrics.DENSITY_XXHIGH, AdaptiveIconCache.targetDensityForSizePx(192))
        assertEquals(DisplayMetrics.DENSITY_XXXHIGH, AdaptiveIconCache.targetDensityForSizePx(256))
    }

    @Test
    fun `resolveSampledEdgeColorOrFallback cae a legacyBgColor ante esquinas transparentes o varianza alta`() {
        val fallback = 0xFF223344.toInt()
        val mostlyTransparent = intArrayOf(0x00000000, 0x00000000, 0xFF112233.toInt(), 0x00000000)
        assertEquals(fallback, AdaptiveIconCache.resolveSampledEdgeColorOrFallback(mostlyTransparent, fallback))

        val noisy = intArrayOf(
            0xFFFF0000.toInt(), 0xFF00FF00.toInt(), 0xFF0000FF.toInt(), 0xFFFFFF00.toInt(),
            0xFFFF00FF.toInt(), 0xFF00FFFF.toInt(), 0xFFFFFFFF.toInt(), 0xFF000000.toInt()
        )
        assertEquals(fallback, AdaptiveIconCache.resolveSampledEdgeColorOrFallback(noisy, fallback))

        val uniform = IntArray(8) { 0xFF336699.toInt() }
        assertEquals(0xFF336699.toInt(), AdaptiveIconCache.resolveSampledEdgeColorOrFallback(uniform, fallback))
    }

    @Test
    fun `sampleEdgeColorOrNull rechaza iconos legacy con esquinas transparentes y acepta full-bleed opaco`() {
        val fallback = 0xFF223344.toInt()
        // 4 esquinas transparentes + 4 centros de borde opacos (ej. ícono circular/redondeado) -> no es full-bleed
        val roundedWithTransparentCorners = intArrayOf(
            0x00000000, 0x00000000, 0x00000000, 0x00000000,
            0xFF336699.toInt(), 0xFF336699.toInt(), 0xFF336699.toInt(), 0xFF336699.toInt()
        )
        assertEquals(
            fallback,
            AdaptiveIconCache.resolveSampledEdgeColorOrFallback(roundedWithTransparentCorners, fallback)
        )

        val fullBleedOpaque = IntArray(8) { 0xFF336699.toInt() }
        assertEquals(
            0xFF336699.toInt(),
            AdaptiveIconCache.resolveSampledEdgeColorOrFallback(fullBleedOpaque, fallback)
        )
    }

    @Test
    fun `lookupWithLargerBucketFallback con perfil desconocido prioriza THEME_INDEPENDENT y evita legacy cuando legacyBgColor es 0`() {
        val cache = BoundedKeyedTrimCache<IconCacheKey, String>(maxSizeKb = 1024) { _, _ -> 64 }
        val legacyZeroKey = IconCacheKey.create(
            componentKey = "pkg.x/.Main",
            shape = IconShape.SQUIRCLE,
            useThemedIcons = false,
            themedBgColor = 0,
            themedFgColor = 0,
            legacyBgColor = 0,
            sizePx = 192,
            appearanceProfile = IconAppearanceProfile.LEGACY_USES_BG_FALLBACK
        )
        cache.put(legacyZeroKey, "bmp-legacy-0")

        // Con legacyBgColor = 0 y perfil desconocido no debe hacer fallback a LEGACY_USES_BG_FALLBACK
        val skippedLegacy = AdaptiveIconCache.lookupWithLargerBucketFallback(
            cache = cache,
            componentKey = "pkg.x/.Main",
            shape = IconShape.SQUIRCLE,
            useThemedIcons = false,
            themedBgColor = 0,
            themedFgColor = 0,
            legacyBgColor = 0,
            sizePx = 192,
            appearanceProfile = null
        )
        org.junit.Assert.assertNull(skippedLegacy)

        val independentKey = IconCacheKey.create(
            componentKey = "pkg.x/.Main",
            shape = IconShape.SQUIRCLE,
            useThemedIcons = false,
            themedBgColor = 0,
            themedFgColor = 0,
            legacyBgColor = 0,
            sizePx = 192,
            appearanceProfile = IconAppearanceProfile.THEME_INDEPENDENT
        )
        cache.put(independentKey, "bmp-independent")
        val hit = AdaptiveIconCache.lookupWithLargerBucketFallback(
            cache = cache,
            componentKey = "pkg.x/.Main",
            shape = IconShape.SQUIRCLE,
            useThemedIcons = false,
            themedBgColor = 0,
            themedFgColor = 0,
            legacyBgColor = 0,
            sizePx = 192,
            appearanceProfile = null
        )
        assertEquals("bmp-independent", hit)
    }

    @Test
    fun `resolvePlaceholderFontSizeSp escala proporcionalmente y omite texto debajo de 24dp`() {
        org.junit.Assert.assertNull(resolvePlaceholderFontSizeSp(16f))
        val medium = resolvePlaceholderFontSizeSp(48f)
        assertNotEquals(null, medium)
        assertEquals(17.28f, medium!!, 0.05f)
        assertEquals(28f, resolvePlaceholderFontSizeSp(96f)!!, 0.05f)
    }

    @Test
    fun `BoundedActivityInfoCache acota entradas LRU e invalida por paquete exacto`() {
        val cache = ar.carpincho.launcher.data.apps.BoundedActivityInfoCache<String>(maxEntries = 3)
        cache.put("pkg.a/.One", "info-a1")
        cache.put("pkg.a/.Two", "info-a2")
        cache.put("pkg.b/.One", "info-b1")
        // Accedemos pkg.a/.One para mantenerlo reciente
        assertEquals("info-a1", cache.get("pkg.a/.One"))
        // Al agregar pkg.c/.One debe evictar pkg.a/.Two (LRU)
        cache.put("pkg.c/.One", "info-c1")
        assertEquals(null, cache.get("pkg.a/.Two"))
        assertEquals("info-a1", cache.get("pkg.a/.One"))

        // Invalidar pkg.a no debe tocar pkg.b ni pkg.c
        cache.invalidatePackage("pkg.a")
        assertEquals(null, cache.get("pkg.a/.One"))
        assertEquals("info-b1", cache.get("pkg.b/.One"))
        assertEquals("info-c1", cache.get("pkg.c/.One"))

        // Trim a 1 entrada conserva solo el más reciente
        cache.trimToSize(1)
        assertEquals(1, cache.size())
    }
}
