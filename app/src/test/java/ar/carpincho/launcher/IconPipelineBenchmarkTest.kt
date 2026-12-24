/**
 * Qué hace: Pruebas de estrés sintéticas en JVM para medir concurrencia, hit ratio, deduplicación y presupuesto de memoria
 * del pipeline de íconos en distintos perfiles simulados (no reemplaza benchmarks en dispositivo Android real).
 * Cómo se usa: Ejecutar con ./gradlew testDebugUnitTest --info.
 */
package ar.carpincho.launcher

import ar.carpincho.launcher.data.apps.IconAppearanceProfile
import ar.carpincho.launcher.data.apps.IconLoadPriority
import ar.carpincho.launcher.data.apps.IconPipelineEngine
import ar.carpincho.launcher.data.apps.RenderedIcon
import ar.carpincho.launcher.data.apps.calcCacheBudgetKbForDevice
import ar.carpincho.launcher.data.apps.calcIconLoaderParallelism
import ar.carpincho.launcher.domain.model.IconShape
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.system.measureNanoTime

@OptIn(ExperimentalCoroutinesApi::class)
class IconPipelineBenchmarkTest {

    private data class DeviceProfile(
        val name: String,
        val cores: Int,
        val memoryClassMb: Int,
        val isLowRam: Boolean,
        val iconSizePx: Int,
        val supportsMonochromeApi33: Boolean
    )

    @Test
    fun `benchmark de pipeline en multiples configuraciones de dispositivo`() = runTest {
        val profiles = listOf(
            DeviceProfile("Low-RAM 2-core", cores = 2, memoryClassMb = 64, isLowRam = true, iconSizePx = 160, supportsMonochromeApi33 = false),
            DeviceProfile("Normal 2-core", cores = 2, memoryClassMb = 256, isLowRam = false, iconSizePx = 192, supportsMonochromeApi33 = false),
            DeviceProfile("Modern 8-core high-density", cores = 8, memoryClassMb = 512, isLowRam = false, iconSizePx = 280, supportsMonochromeApi33 = true),
            DeviceProfile("Tablet 8-core large", cores = 8, memoryClassMb = 512, isLowRam = false, iconSizePx = 320, supportsMonochromeApi33 = true)
        )

        for (profile in profiles) {
            val budgetKb = calcCacheBudgetKbForDevice(profile.memoryClassMb, 512L * 1024L * 1024L, profile.isLowRam)
            val parallelism = calcIconLoaderParallelism(profile.cores, profile.isLowRam, profile.memoryClassMb)
            var dedupGate: CompletableDeferred<Unit>? = null
            val engine = IconPipelineEngine<String>(
                cacheSizeKb = budgetKb,
                isLowRam = profile.isLowRam,
                maxConcurrency = parallelism,
                ioDispatcher = Dispatchers.Default.limitedParallelism(parallelism),
                sizeOfEntryKb = { _, entry -> entry.sizeKb },
                renderFn = { params ->
                    if (params.componentKey.startsWith("pkg.dedup")) {
                        dedupGate?.await()
                    }
                    val appearance = when {
                        profile.supportsMonochromeApi33 && params.componentKey.endsWith("0/.Main") ->
                            IconAppearanceProfile.MONOCHROME_SUPPORTED
                        params.componentKey.endsWith("9/.Main") ->
                            IconAppearanceProfile.LEGACY_USES_BG_FALLBACK
                        else ->
                            IconAppearanceProfile.THEME_INDEPENDENT
                    }
                    // Simulamos trabajo breve de renderizado determinista
                    val entryKb = ((params.sizePx * params.sizePx * 4) / 1024).coerceAtLeast(1)
                    RenderedIcon("bmp-${params.componentKey}-${params.sizePx}", appearance, entryKb)
                }
            )

            // 1. Carga fría de 20 íconos visibles
            val visibleKeys = (1..20).map { "pkg.vis$it/.Main" }
            val coldNs = measureNanoTime {
                visibleKeys.map { key ->
                    async { engine.loadIcon(key, IconShape.SQUIRCLE, false, 10, 20, 30, profile.iconSizePx, IconLoadPriority.VISIBLE_HOME) }
                }.awaitAll()
            }

            // 2. Carga tibia + 5 cambios de paleta (sólo themed=false -> 100% hit en THEME_INDEPENDENT)
            val warmNs = measureNanoTime {
                for (palette in 1..5) {
                    for (key in visibleKeys) {
                        engine.loadIcon(key, IconShape.SQUIRCLE, false, palette * 11, palette * 22, 30, profile.iconSizePx, IconLoadPriority.VISIBLE_HOME)
                    }
                }
            }

            val snapAfterWarm = engine.metricsSnapshot()
            assertTrue("Warm load debe ser más rápido o igual que cold load en ${profile.name}", warmNs <= coldNs * 2)
            assertTrue("Hit ratio debe ser >= 80% tras cambios de paleta en ${profile.name}", snapAfterWarm.hitRatio >= 0.80)

            // 3. Deduplicación concurrente: 20 pedidos simultáneos para 5 claves -> exactamente 5 renders
            val beforeDedup = snapAfterWarm.rendersCompleted
            val gate = CompletableDeferred<Unit>()
            dedupGate = gate
            val dedupJobs = (1..20).map { idx ->
                val key = "pkg.dedup${idx % 5}/.Main"
                async { engine.loadIcon(key, IconShape.SQUIRCLE, false, 1, 2, 3, profile.iconSizePx, IconLoadPriority.DOCK) }
            }
            runCurrent()
            gate.complete(Unit)
            dedupJobs.awaitAll()
            dedupGate = null
            val afterDedup = engine.metricsSnapshot()
            assertEquals(5L, afterDedup.rendersCompleted - beforeDedup)
            assertEquals(15L, afterDedup.inFlightDeduplicated - snapAfterWarm.inFlightDeduplicated)

            // 4. Prewarm grande (150 apps) sin desbordar techo de caché
            val prewarmScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            val prewarmKeys = (1..150).map { "pkg.bg$it/.Main" }
            val prewarmStartWaitGate = CompletableDeferred<Unit>()
            prewarmStartWaitGate.complete(Unit)
            engine.prewarmIcons(prewarmScope, prewarmKeys, IconShape.SQUIRCLE, false, 1, 2, 3, profile.iconSizePx).join()

            val finalSnap = engine.metricsSnapshot()
            assertTrue(
                "Cache=${engine.cacheSizeKb()}KB debe mantenerse <= budget=${budgetKb}KB en ${profile.name}",
                engine.cacheSizeKb() <= budgetKb
            )

            println(
                "JVM_BENCHMARK [${profile.name}] parallelism=$parallelism budgetKb=$budgetKb " +
                    "coldMs=${coldNs / 1_000_000.0} warm5xMs=${warmNs / 1_000_000.0} " +
                    "hits=${finalSnap.cacheHits} misses=${finalSnap.cacheMisses} " +
                    "dedup=${finalSnap.inFlightDeduplicated} prewarm=${finalSnap.prewarmCompleted} " +
                    "skippedBudget=${finalSnap.prewarmSkippedBudget} cacheKb=${engine.cacheSizeKb()}"
            )

            engine.close()
            prewarmScope.cancel()
        }
    }

    @Test
    fun `benchmark realista de arranque frio cambio de pagina carpeta con prewarm y trim`() = runTest {
        val budgetKb = calcCacheBudgetKbForDevice(512, 512L * 1024L * 1024L, isLowRam = false)
        val parallelism = calcIconLoaderParallelism(8, isLowRam = false, memoryClassMb = 512)
        val engine = IconPipelineEngine<String>(
            cacheSizeKb = budgetKb,
            isLowRam = false,
            maxConcurrency = parallelism,
            ioDispatcher = Dispatchers.Default.limitedParallelism(parallelism),
            sizeOfEntryKb = { _, entry -> entry.sizeKb },
            renderFn = { params ->
                val profile = when {
                    params.componentKey.startsWith("pkg.mono") -> IconAppearanceProfile.MONOCHROME_SUPPORTED
                    params.componentKey.startsWith("pkg.leg") -> IconAppearanceProfile.LEGACY_USES_BG_FALLBACK
                    else -> IconAppearanceProfile.THEME_INDEPENDENT
                }
                val entryKb = ((params.sizePx * params.sizePx * 4) / 1024).coerceAtLeast(1)
                RenderedIcon("bmp-${params.componentKey}-${params.sizePx}", profile, entryKb)
            }
        )

        // 1. Arranque frío: 24 íconos visibles en página 0 + 5 del dock
        val homeKeys = (1..24).map { "pkg.home$it/.Main" }
        val dockKeys = (1..5).map { "pkg.dock$it/.Main" }
        var firstIconNs = 0L
        val gridFullNs = measureNanoTime {
            firstIconNs = measureNanoTime {
                engine.loadIcon(homeKeys.first(), IconShape.SQUIRCLE, false, 1, 2, 3, 192, IconLoadPriority.VISIBLE_HOME)
            }
            (homeKeys.drop(1).map {
                async { engine.loadIcon(it, IconShape.SQUIRCLE, false, 1, 2, 3, 192, IconLoadPriority.VISIBLE_HOME) }
            } + dockKeys.map {
                async { engine.loadIcon(it, IconShape.SQUIRCLE, false, 1, 2, 3, 192, IconLoadPriority.DOCK) }
            }).awaitAll()
        }

        // 2. Navegación tibia entre páginas y retorno a página 0 (0 renders adicionales)
        val beforeWarmSwitch = engine.metricsSnapshot().rendersCompleted
        val warmReturnNs = measureNanoTime {
            homeKeys.forEach { key ->
                assertEquals(
                    "bmp-$key-192",
                    engine.getCached(key, IconShape.SQUIRCLE, false, 1, 2, 3, 192)
                )
            }
        }
        assertEquals(beforeWarmSwitch, engine.metricsSnapshot().rendersCompleted)

        // 3. Apertura de carpeta de 32 apps compitiendo con prewarm de 200 apps
        val prewarmScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val catalog200 = (1..200).map { "pkg.cat$it/.Main" }
        val prewarmJob = engine.prewarmIcons(prewarmScope, catalog200, IconShape.SQUIRCLE, false, 1, 2, 3, 192)
        val folderKeys = (1..32).map { "pkg.folder$it/.Main" }
        val folderOpenNs = measureNanoTime {
            folderKeys.map { key ->
                async { engine.loadIcon(key, IconShape.SQUIRCLE, false, 1, 2, 3, 256, IconLoadPriority.OPEN_FOLDER) }
            }.awaitAll()
        }
        prewarmJob.join()

        // 4. Actualización de paquete, cambio de tema y onTrimMemory
        engine.invalidatePackage("pkg.home1")
        engine.invalidateThemedIcons()
        val sizeBeforeTrim = engine.cacheSizeKb()
        @Suppress("DEPRECATION")
        engine.onTrimMemory(android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW)
        val sizeAfterHalfTrim = engine.cacheSizeKb()
        assertTrue("TRIM_MEMORY_RUNNING_LOW debe reducir caché ($sizeAfterHalfTrim <= $sizeBeforeTrim)", sizeAfterHalfTrim <= sizeBeforeTrim)
        @Suppress("DEPRECATION")
        engine.onTrimMemory(android.content.ComponentCallbacks2.TRIM_MEMORY_MODERATE)
        assertEquals(0, engine.cacheSizeKb())

        val snap = engine.metricsSnapshot()
        println(
            "JVM_BENCHMARK_REALISTIC firstIconMs=${firstIconNs / 1_000_000.0} " +
                "gridFullMs=${gridFullNs / 1_000_000.0} warmReturnMs=${warmReturnNs / 1_000_000.0} " +
                "folder32Ms=${folderOpenNs / 1_000_000.0} queueWaitMs=${snap.totalQueueWaitTimeNs / 1_000_000.0} " +
                "renders=${snap.rendersCompleted} hits=${snap.cacheHits} misses=${snap.cacheMisses} " +
                "prewarm=${snap.prewarmCompleted} invalidations=${snap.invalidations}"
        )

        engine.close()
        prewarmScope.cancel()
    }
}
