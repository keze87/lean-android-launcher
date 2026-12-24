/**
 * Qué hace: Pruebas TDD de regresión para el pipeline de carga de íconos (claves, prioridad, generación por paquete, prewarm y memoria).
 * Cómo se usa: Ejecutar con ./gradlew testDebugUnitTest.
 */
package ar.carpincho.launcher

import android.content.ComponentCallbacks2
import ar.carpincho.launcher.data.apps.AdaptiveIconCache
import ar.carpincho.launcher.data.apps.IconAppearanceProfile
import ar.carpincho.launcher.data.apps.IconLoadPriority
import ar.carpincho.launcher.data.apps.IconPipelineEngine
import ar.carpincho.launcher.data.apps.InFlightKeyedLoader
import ar.carpincho.launcher.data.apps.PackageGenerationTracker
import ar.carpincho.launcher.data.apps.RenderedIcon
import ar.carpincho.launcher.domain.model.DockItem
import ar.carpincho.launcher.domain.model.GridItem
import ar.carpincho.launcher.domain.model.HomePageModel
import ar.carpincho.launcher.domain.model.IconShape
import ar.carpincho.launcher.ui.components.IconSlotSnapshot
import ar.carpincho.launcher.ui.components.IconVisualKey
import ar.carpincho.launcher.ui.components.resolveIconSlotForKeyChange
import ar.carpincho.launcher.ui.components.resolveIconSlotLoaded
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
class IconPipelineTest {

    private fun newEngine(
        cacheSizeKb: Int = 2048,
        isLowRam: Boolean = false,
        maxConcurrency: Int = 4,
        renderFn: suspend (ar.carpincho.launcher.data.apps.IconRenderParams) -> RenderedIcon<String>
    ): IconPipelineEngine<String> = IconPipelineEngine(
        cacheSizeKb = cacheSizeKb,
        isLowRam = isLowRam,
        maxConcurrency = maxConcurrency,
        ioDispatcher = Dispatchers.Default.limitedParallelism(maxConcurrency),
        sizeOfEntryKb = { _, entry -> entry.sizeKb },
        renderFn = renderFn
    )

    @Test
    fun `buckets soportan 384px en equipos normales y se acotan a 256px en low-RAM`() {
        assertEquals(128, AdaptiveIconCache.quantizeSizePx(96, allowHighResBucket = true))
        assertEquals(192, AdaptiveIconCache.quantizeSizePx(160, allowHighResBucket = true))
        assertEquals(256, AdaptiveIconCache.quantizeSizePx(240, allowHighResBucket = true))
        assertEquals(384, AdaptiveIconCache.quantizeSizePx(320, allowHighResBucket = true))
        assertEquals(256, AdaptiveIconCache.quantizeSizePx(320, allowHighResBucket = false))
    }

    @Test
    fun `cambio de paleta del fondo no invalida iconos independientes ni monocromo desactivado`() = runTest {
        val renders = AtomicInteger(0)
        val engine = newEngine { params ->
            renders.incrementAndGet()
            RenderedIcon("bmp-${params.componentKey}-${params.sizePx}", IconAppearanceProfile.THEME_INDEPENDENT, sizeKb = 64)
        }

        val first = engine.loadIcon("pkg.adapt/.Main", IconShape.SQUIRCLE, false, 10, 20, 30, 192)
        // Cambia themedBg, themedFg y legacyBg; sigue siendo THEME_INDEPENDENT -> 100% cache hit
        val second = engine.loadIcon("pkg.adapt/.Main", IconShape.SQUIRCLE, false, 99, 88, 77, 192)
        // Incluso con useThemedIcons = true, si el ícono no tiene monocromo sigue siendo THEME_INDEPENDENT
        val third = engine.loadIcon("pkg.adapt/.Main", IconShape.SQUIRCLE, true, 111, 222, 333, 192)

        assertEquals(first, second)
        assertEquals(first, third)
        assertEquals(1, renders.get())
        engine.close()
    }

    @Test
    fun `icono monocromo invalida solo cuando cambian colores themed y legacy fallback solo con legacyBgColor`() = runTest {
        val monoRenders = AtomicInteger(0)
        val legacyRenders = AtomicInteger(0)
        val engine = newEngine { params ->
            if (params.componentKey.startsWith("pkg.mono")) {
                monoRenders.incrementAndGet()
                RenderedIcon(
                    "mono-${params.useThemedIcons}-${params.themedBgColor}-${params.themedFgColor}",
                    IconAppearanceProfile.MONOCHROME_SUPPORTED,
                    sizeKb = 64
                )
            } else {
                legacyRenders.incrementAndGet()
                RenderedIcon(
                    "legacy-${params.legacyBgColor}",
                    IconAppearanceProfile.LEGACY_USES_BG_FALLBACK,
                    sizeKb = 64
                )
            }
        }

        // Monocromo con useThemedIcons = true depende de themedBg/themedFg, no de legacyBg
        val m1 = engine.loadIcon("pkg.mono/.Main", IconShape.CIRCLE, true, 1, 2, 100, 192)
        val m2 = engine.loadIcon("pkg.mono/.Main", IconShape.CIRCLE, true, 1, 2, 999, 192)
        val m3 = engine.loadIcon("pkg.mono/.Main", IconShape.CIRCLE, true, 3, 4, 999, 192)
        val mOff = engine.loadIcon("pkg.mono/.Main", IconShape.CIRCLE, false, 3, 4, 999, 192)

        assertEquals(m1, m2)
        assertNotEquals(m1, m3)
        assertNotEquals(m3, mOff)
        assertEquals(3, monoRenders.get())

        // Legacy fallback depende solo de legacyBgColor, no de themedBg/themedFg
        val l1 = engine.loadIcon("pkg.legacy/.Main", IconShape.CIRCLE, true, 1, 2, 50, 192)
        val l2 = engine.loadIcon("pkg.legacy/.Main", IconShape.CIRCLE, false, 8, 9, 50, 192)
        val l3 = engine.loadIcon("pkg.legacy/.Main", IconShape.CIRCLE, false, 8, 9, 60, 192)

        assertEquals(l1, l2)
        assertNotEquals(l1, l3)
        assertEquals(2, legacyRenders.get())
        engine.close()
    }

    @Test
    fun `InFlightKeyedLoader respeta maxConcurrency y no deja que prewarm bloquee foreground`() = runTest {
        val loader = InFlightKeyedLoader<String>(
            dispatcher = Dispatchers.Default.limitedParallelism(4),
            maxConcurrency = 4,
            maxPrewarmConcurrency = 2,
            maxPendingPrewarm = 64
        )
        val activeTotal = AtomicInteger(0)
        val maxActiveObserved = AtomicInteger(0)
        val prewarmGate = CompletableDeferred<Unit>()
        val prewarmRunning = AtomicInteger(0)

        val prewarmJobs = (1..12).map { i ->
            async {
                loader.getOrLoad(
                    key = "prewarm.$i",
                    priority = IconLoadPriority.PREWARM
                ) {
                    val cur = activeTotal.incrementAndGet()
                    maxActiveObserved.updateAndGet { prev -> maxOf(prev, cur) }
                    prewarmRunning.incrementAndGet()
                    try {
                        prewarmGate.await()
                        "pre-$i"
                    } finally {
                        activeTotal.decrementAndGet()
                    }
                }
            }
        }

        // Esperamos de forma determinista a que los workers de prewarm ocupen su cupo acotado (2 de 4)
        while (prewarmRunning.get() < 2 || loader.debugSnapshot().queuedCount == 0) {
            runCurrent()
        }
        assertEquals("Prewarm no debe consumir más de maxPrewarmConcurrency", 2, prewarmRunning.get())

        // Un pedido VISIBLE_HOME debe ejecutarse inmediatamente sin esperar a prewarmGate
        val fgResult = loader.getOrLoad(
            key = "fg.visible",
            priority = IconLoadPriority.VISIBLE_HOME
        ) {
            val cur = activeTotal.incrementAndGet()
            maxActiveObserved.updateAndGet { prev -> maxOf(prev, cur) }
            try {
                "fg-ok"
            } finally {
                activeTotal.decrementAndGet()
            }
        }
        assertEquals("fg-ok", fgResult)
        assertTrue("maxConcurrency=4 nunca debe superarse", maxActiveObserved.get() <= 4)

        prewarmGate.complete(Unit)
        prewarmJobs.awaitAll()
        loader.close()
    }

    @Test
    fun `pedido foreground comparte un solo render con pedido prewarm en vuelo`() = runTest {
        val loader = InFlightKeyedLoader<String>(
            dispatcher = Dispatchers.Default.limitedParallelism(2),
            maxConcurrency = 2,
            maxPrewarmConcurrency = 1,
            maxPendingPrewarm = 32
        )
        val blockerGate = CompletableDeferred<Unit>()
        val blockerStarted = CompletableDeferred<Unit>()

        val blockerJob = async {
            loader.getOrLoad("blocker", priority = IconLoadPriority.PREWARM) {
                blockerStarted.complete(Unit)
                blockerGate.await()
                "blocker"
            }
        }
        blockerStarted.await()

        val renders = AtomicInteger(0)
        val prewarmQueued = async {
            loader.getOrLoad("target.app", priority = IconLoadPriority.PREWARM) {
                renders.incrementAndGet()
                "target-bmp"
            }
        }
        runCurrent()
        assertEquals(1, loader.debugSnapshot().queuedCount)

        // Llega un pedido VISIBLE_HOME para la misma clave mientras está en vuelo
        val fgDeferred = async {
            loader.getOrLoad("target.app", priority = IconLoadPriority.VISIBLE_HOME) {
                renders.incrementAndGet()
                "target-bmp"
            }
        }
        runCurrent()

        blockerGate.complete(Unit)
        assertEquals("target-bmp", fgDeferred.await())
        assertEquals("target-bmp", prewarmQueued.await())
        assertEquals(1, renders.get())

        blockerJob.await()
        loader.close()
    }

    @Test
    fun `cancelacion con conteo de referencias solo cancela si no quedan consumidores y permite reintento tras fallo`() = runTest {
        val loader = InFlightKeyedLoader<String>(
            dispatcher = Dispatchers.Default.limitedParallelism(2),
            maxConcurrency = 2
        )

        // 1) Dos consumidores: cancelar el primero no cancela el trabajo del segundo
        val gate = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        val c1 = launch {
            loader.getOrLoad("shared.key") {
                started.complete(Unit)
                gate.await()
                "shared-ok"
            }
        }
        val c2 = async {
            loader.getOrLoad("shared.key") { "should-not-run" }
        }
        started.await()
        c1.cancel()
        c1.join()
        gate.complete(Unit)
        assertEquals("shared-ok", c2.await())

        // 2) Único consumidor que cancela: debe cancelar el job subyacente
        val singleCancelled = CompletableDeferred<Unit>()
        val singleStarted = CompletableDeferred<Unit>()
        val single = launch {
            loader.getOrLoad("single.key") {
                singleStarted.complete(Unit)
                try {
                    CompletableDeferred<Unit>().await()
                } catch (e: CancellationException) {
                    singleCancelled.complete(Unit)
                    throw e
                }
                "never"
            }
        }
        singleStarted.await()
        single.cancel()
        single.join()
        singleCancelled.await()

        // 3) Fallo limpia inFlight y permite reintentar
        val attempts = AtomicInteger(0)
        val failed = runCatching {
            loader.getOrLoad("retry.key") {
                if (attempts.incrementAndGet() == 1) throw IllegalStateException("boom")
                "recovered"
            }
        }
        assertTrue(failed.isFailure)
        val retried = loader.getOrLoad("retry.key") {
            attempts.incrementAndGet()
            "recovered"
        }
        assertEquals("recovered", retried)
        assertEquals(2, attempts.get())
        loader.close()
    }

    @Test
    fun `invalidacion por paquete aisla generaciones viejas sin bloquear paquetes no relacionados`() = runTest {
        val pkgAGen1Started = CompletableDeferred<Unit>()
        val pkgAGen1Release = CompletableDeferred<Unit>()
        val pkgBStarted = CompletableDeferred<Unit>()
        val pkgBRelease = CompletableDeferred<Unit>()
        val pkgACalls = AtomicInteger(0)

        val engine = newEngine { params ->
            when (params.componentKey) {
                "pkg.a/.Main" -> {
                    val call = pkgACalls.incrementAndGet()
                    if (call == 1) {
                        pkgAGen1Started.complete(Unit)
                        pkgAGen1Release.await()
                        RenderedIcon("stale-a", IconAppearanceProfile.THEME_INDEPENDENT, sizeKb = 64)
                    } else {
                        RenderedIcon("fresh-a", IconAppearanceProfile.THEME_INDEPENDENT, sizeKb = 64)
                    }
                }
                else -> {
                    pkgBStarted.complete(Unit)
                    pkgBRelease.await()
                    RenderedIcon("bmp-b", IconAppearanceProfile.THEME_INDEPENDENT, sizeKb = 64)
                }
            }
        }

        // Arranca carga de pkg.a (gen 0) y pkg.b en paralelo
        val jobA1 = async { engine.loadIcon("pkg.a/.Main", IconShape.SQUIRCLE, false, 0, 0, 0, 192) }
        val jobB = async { engine.loadIcon("pkg.b/.Main", IconShape.SQUIRCLE, false, 0, 0, 0, 192) }

        pkgAGen1Started.await()
        pkgBStarted.await()

        // Invalidamos SOLO pkg.a mientras ambos están en vuelo
        engine.invalidatePackage("pkg.a")

        // pkg.b debe poder terminar y quedar cacheado normalmente (sin ser afectado por epoch global)
        pkgBRelease.complete(Unit)
        assertEquals("bmp-b", jobB.await())
        assertEquals("bmp-b", engine.getCached("pkg.b/.Main", IconShape.SQUIRCLE, false, 0, 0, 0, 192))

        // Nuevo pedido de pkg.a después de invalidar no debe reutilizar el resultado viejo
        val jobA2 = async { engine.loadIcon("pkg.a/.Main", IconShape.SQUIRCLE, false, 0, 0, 0, 192) }
        val freshResult = jobA2.await()
        assertEquals("fresh-a", freshResult)

        // Incluso si la tarea vieja terminara tarde, no puede pisar la caché nueva de pkg.a
        pkgAGen1Release.complete(Unit)
        try {
            jobA1.await()
        } catch (_: Throwable) {}
        assertEquals("fresh-a", engine.getCached("pkg.a/.Main", IconShape.SQUIRCLE, false, 0, 0, 0, 192))
        engine.close()
    }

    @Test
    fun `PackageGenerationTracker notifica revisiones solo al paquete invalidado`() = runTest {
        val tracker = PackageGenerationTracker()
        val revA = mutableListOf<Long>()
        val revB = mutableListOf<Long>()

        val jobA = launch { tracker.observeRevision("pkg.a").take(2).toList(revA) }
        val jobB = launch { tracker.observeRevision("pkg.b").take(2).toList(revB) }
        runCurrent()

        tracker.invalidatePackage("pkg.a")
        runCurrent()
        jobA.join()
        assertEquals(2, revA.size)
        assertTrue(revA[1] > revA[0])
        assertEquals("pkg.b no debe recibir invalidez ajena", 1, revB.size)

        tracker.invalidateAll()
        jobB.join()
        assertEquals(2, revB.size)
    }

    @Test
    fun `prewarming respeta presupuesto sin expulsar foreground y close impide escrituras`() = runTest {
        val engine = newEngine(cacheSizeKb = 400, isLowRam = false, maxConcurrency = 4) { params ->
            RenderedIcon("bmp-${params.componentKey}", IconAppearanceProfile.THEME_INDEPENDENT, sizeKb = 50)
        }

        // Cacheamos 2 íconos foreground (100 KB)
        assertEquals("bmp-fg.1/.Main", engine.loadIcon("fg.1/.Main", IconShape.SQUIRCLE, false, 0, 0, 0, 192))
        assertEquals("bmp-fg.2/.Main", engine.loadIcon("fg.2/.Main", IconShape.SQUIRCLE, false, 0, 0, 0, 192))

        // Precalentamos 20 apps (cada una de 50 KB -> 1000 KB > 300 KB techo del 75%)
        val prewarmScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val keys = (1..20).map { "bg.$it/.Main" }
        engine.prewarmIcons(
            scope = prewarmScope,
            componentKeys = keys,
            shape = IconShape.SQUIRCLE,
            useThemedIcons = false,
            themedBgColor = 0,
            themedFgColor = 0,
            legacyBgColor = 0,
            sizePx = 192
        ).join()

        assertTrue("Cache size=${engine.cacheSizeKb()} debe respetar presupuesto de 400KB", engine.cacheSizeKb() <= 400)
        assertNotNull("fg.1 debe seguir en caché", engine.getCached("fg.1/.Main", IconShape.SQUIRCLE, false, 0, 0, 0, 192))
        assertNotNull("fg.2 debe seguir en caché", engine.getCached("fg.2/.Main", IconShape.SQUIRCLE, false, 0, 0, 0, 192))
        assertTrue("Debe registrar saltos por presupuesto", engine.metricsSnapshot().prewarmSkippedBudget > 0)

        // onTrimMemory(UI_HIDDEN) conserva los íconos cacheados sin reducir a la mitad
        engine.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
        assertTrue(engine.cacheSizeKb() <= 400)
        assertNotNull("fg.1 debe sobrevivir a UI_HIDDEN", engine.getCached("fg.1/.Main", IconShape.SQUIRCLE, false, 0, 0, 0, 192))

        // onTrimMemory(BACKGROUND) recorta suavemente sin vaciar todo
        engine.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)
        assertTrue(engine.cacheSizeKb() <= 300)

        // close() limpia y rechaza cargas nuevas
        engine.close()
        assertEquals(0, engine.cacheSizeKb())
        assertNull(engine.getCached("fg.1/.Main", IconShape.SQUIRCLE, false, 0, 0, 0, 192))
        prewarmScope.cancel()
    }

    @Test
    fun `paletas distintas simultaneas sobre icono desconocido no comparten resultado equivocado`() = runTest {
        val gateA = CompletableDeferred<Unit>()
        val gateB = CompletableDeferred<Unit>()
        val startedA = CompletableDeferred<Unit>()
        val startedB = CompletableDeferred<Unit>()

        val engine = newEngine(maxConcurrency = 4) { params ->
            when (params.componentKey) {
                "pkg.mono/.Main" -> {
                    if (params.themedBgColor == 100) {
                        startedA.complete(Unit)
                        gateA.await()
                        RenderedIcon("mono-A", IconAppearanceProfile.MONOCHROME_SUPPORTED, sizeKb = 64)
                    } else {
                        startedB.complete(Unit)
                        gateB.await()
                        RenderedIcon("mono-B", IconAppearanceProfile.MONOCHROME_SUPPORTED, sizeKb = 64)
                    }
                }
                "pkg.legacy/.Main" -> {
                    if (params.legacyBgColor == 10) {
                        gateA.await()
                        RenderedIcon("legacy-10", IconAppearanceProfile.LEGACY_USES_BG_FALLBACK, sizeKb = 64)
                    } else {
                        gateB.await()
                        RenderedIcon("legacy-20", IconAppearanceProfile.LEGACY_USES_BG_FALLBACK, sizeKb = 64)
                    }
                }
                else -> {
                    RenderedIcon("adapt-shared", IconAppearanceProfile.THEME_INDEPENDENT, sizeKb = 64)
                }
            }
        }

        val reqA = async { engine.loadIcon("pkg.mono/.Main", IconShape.SQUIRCLE, true, 100, 101, 0, 192) }
        val reqB = async { engine.loadIcon("pkg.mono/.Main", IconShape.SQUIRCLE, true, 200, 201, 0, 192) }
        startedA.await()
        startedB.await()
        gateA.complete(Unit)
        gateB.complete(Unit)

        assertEquals("mono-A", reqA.await())
        assertEquals("mono-B", reqB.await())

        // Legacy fallback desconocido con distintos legacyBgColor tampoco debe mezclarse
        val legA = async { engine.loadIcon("pkg.legacy/.Main", IconShape.SQUIRCLE, false, 0, 0, 10, 192) }
        val legB = async { engine.loadIcon("pkg.legacy/.Main", IconShape.SQUIRCLE, false, 0, 0, 20, 192) }
        assertEquals("legacy-10", legA.await())
        assertEquals("legacy-20", legB.await())

        // Una vez descubierto THEME_INDEPENDENT, cambios de paleta reutilizan la misma caché sin re-renderizar
        assertEquals("adapt-shared", engine.loadIcon("pkg.adapt/.Main", IconShape.SQUIRCLE, true, 1, 2, 3, 192))
        assertEquals("adapt-shared", engine.loadIcon("pkg.adapt/.Main", IconShape.SQUIRCLE, true, 9, 8, 7, 192))
        assertEquals(5L, engine.metricsSnapshot().rendersCompleted)
        engine.close()
    }

    @Test
    fun `invalidacion de tema durante primer render cancela monocromo desconocido sin tocar independientes`() = runTest {
        val monoStarted = CompletableDeferred<Unit>()
        val monoRelease = CompletableDeferred<Unit>()
        val adaptStarted = CompletableDeferred<Unit>()
        val adaptRelease = CompletableDeferred<Unit>()
        val monoCalls = AtomicInteger(0)

        val adaptCalls = AtomicInteger(0)

        val engine = newEngine(maxConcurrency = 4) { params ->
            when (params.componentKey) {
                "pkg.mono/.Main" -> {
                    if (monoCalls.incrementAndGet() == 1) {
                        monoStarted.complete(Unit)
                        monoRelease.await()
                        RenderedIcon("stale-mono", IconAppearanceProfile.MONOCHROME_SUPPORTED, sizeKb = 64)
                    } else {
                        RenderedIcon("fresh-mono", IconAppearanceProfile.MONOCHROME_SUPPORTED, sizeKb = 64)
                    }
                }
                else -> {
                    if (adaptCalls.incrementAndGet() == 1) {
                        RenderedIcon("adapt-ok", IconAppearanceProfile.THEME_INDEPENDENT, sizeKb = 64)
                    } else {
                        adaptStarted.complete(Unit)
                        adaptRelease.await()
                        RenderedIcon("adapt-256", IconAppearanceProfile.THEME_INDEPENDENT, sizeKb = 64)
                    }
                }
            }
        }

        // Descubrimos pkg.adapt como THEME_INDEPENDENT primero y luego lanzamos otro tamaño en vuelo
        assertEquals("adapt-ok", engine.loadIcon("pkg.adapt/.Main", IconShape.SQUIRCLE, false, 0, 0, 0, 192))
        val monoRevBefore = engine.currentRevision("pkg.mono")
        val revAdapt = mutableListOf<Long>()
        val obsAdapt = launch { engine.observeRevision("pkg.adapt").take(1).toList(revAdapt) }
        runCurrent()

        val monoReq = async { engine.loadIcon("pkg.mono/.Main", IconShape.SQUIRCLE, true, 10, 11, 0, 192) }
        val adaptReq = async { engine.loadIcon("pkg.adapt/.Main", IconShape.SQUIRCLE, true, 10, 11, 0, 256) }
        monoStarted.await()
        adaptStarted.await()

        engine.invalidateThemedIcons()
        runCurrent()

        // El pedido con paleta vieja se reintenta limpiamente y pkg.adapt sigue sin ser invalidado
        adaptRelease.complete(Unit)
        assertEquals("fresh-mono", monoReq.await())
        assertEquals("adapt-256", adaptReq.await())
        obsAdapt.join()
        assertEquals(monoRevBefore, engine.currentRevision("pkg.mono"))
        assertEquals(1, revAdapt.size)

        // Si el render viejo terminara tarde, no puede pisar la caché
        monoRelease.complete(Unit)
        assertEquals("fresh-mono", engine.getCached("pkg.mono/.Main", IconShape.SQUIRCLE, true, 10, 11, 0, 192))
        assertEquals("adapt-256", engine.getCached("pkg.adapt/.Main", IconShape.SQUIRCLE, true, 99, 99, 0, 256))
        engine.close()
    }

    @Test
    fun `cancelaciones repetidas mantienen exacto el conteo de workers activos`() = runTest {
        val loader = InFlightKeyedLoader<String>(
            dispatcher = Dispatchers.Default.limitedParallelism(3),
            maxConcurrency = 3,
            maxPrewarmConcurrency = 1
        )

        repeat(20) { iter ->
            val gate = CompletableDeferred<Unit>()
            val started = CompletableDeferred<Unit>()
            val c1 = launch {
                loader.getOrLoad("iter.$iter.shared", packageName = "pkg.$iter") {
                    started.complete(Unit)
                    gate.await()
                    "ok"
                }
            }
            val c2 = async {
                loader.getOrLoad("iter.$iter.shared", packageName = "pkg.$iter") { "ok" }
            }
            val queued = launch {
                loader.getOrLoad("iter.$iter.queued", packageName = "pkg.$iter", priority = IconLoadPriority.PREWARM) {
                    "queued"
                }
            }
            started.await()
            c1.cancel()
            queued.cancel()
            if (iter % 2 == 0) {
                loader.cancelPackage("pkg.$iter")
                try {
                    c2.await()
                } catch (_: Throwable) {}
            } else {
                gate.complete(Unit)
                assertEquals("ok", c2.await())
            }
            c1.join()
            queued.join()
        }

        val snap = loader.debugSnapshot()
        assertEquals(0, snap.activeTotal)
        assertEquals(0, snap.activePrewarm)
        assertEquals(0, snap.queuedCount)
        assertEquals(0, snap.inFlightCount)
        loader.close()
    }

    @Test
    fun `resolveIconSlot conserva bitmap para mismo componentKey y limpia solo al cambiar de app`() {
        val keyCircle = IconVisualKey("pkg.a/.Main", IconShape.CIRCLE, false, 0, 0)
        val keySquircle = IconVisualKey("pkg.a/.Main", IconShape.SQUIRCLE, false, 0, 0)
        val keyThemedA = IconVisualKey("pkg.a/.Main", IconShape.SQUIRCLE, true, 10, 11)
        val keyOtherApp = IconVisualKey("pkg.b/.Main", IconShape.SQUIRCLE, true, 10, 11)

        val initial = IconSlotSnapshot<String>()
        val afterFirstLoad = resolveIconSlotLoaded(initial, keyCircle, "bmp-circle")
        assertEquals(keyCircle, afterFirstLoad.visualKey)
        assertEquals("bmp-circle", afterFirstLoad.displayed)

        // Misma clave visual (ej. revisión de paquete) preserva el bitmap previo mientras recarga
        val sameKeyRefresh = resolveIconSlotForKeyChange(afterFirstLoad, keyCircle, cached = null)
        assertEquals("bmp-circle", sameKeyRefresh.displayed)

        // Cambio de forma o tema en el mismo componentKey conserva el bitmap viejo hasta que llegue el nuevo
        val shapeChanged = resolveIconSlotForKeyChange(sameKeyRefresh, keySquircle, cached = null)
        assertEquals(keySquircle, shapeChanged.visualKey)
        assertEquals("bmp-circle", shapeChanged.displayed)

        // Cambio de componentKey sí limpia inmediatamente el bitmap previo
        val appChanged = resolveIconSlotForKeyChange(shapeChanged, keyOtherApp, cached = null)
        assertEquals(keyOtherApp, appChanged.visualKey)
        assertNull(appChanged.displayed)

        // Respuesta tardía de una clave anterior no pisa el slot actual
        val withCacheHit = resolveIconSlotForKeyChange(shapeChanged, keyThemedA, cached = "bmp-themed")
        assertEquals("bmp-themed", withCacheHit.displayed)
    }

    @Test
    fun `buildPrewarmRequests respeta orden pagina actual y dock luego carpeta abierta luego adyacentes y tamanos reales`() {
        val pages = listOf(
            HomePageModel(
                id = "p0",
                items = listOf(
                    GridItem.AppItem("a0", "p0.loose/.Main", "p0.loose", 0, 0),
                    GridItem.FolderItem("f0", "F0", listOf("p0.f1/.Main"), 1, 0)
                )
            ),
            HomePageModel(
                id = "p1",
                items = listOf(
                    GridItem.AppItem("a1", "p1.loose/.Main", "p1.loose", 0, 0)
                )
            )
        )
        val dock = listOf(
            DockItem.DockApp("d1", "dock.app/.Main", "dock.app"),
            DockItem.DockFolder("df1", "DockF", listOf("dock.f1/.Main"))
        )
        val openFolderKeys = listOf("open.f1/.Main", "open.f2/.Main")

        // Phone (COMPACT_PORTRAIT)
        val phoneReqs = ar.carpincho.launcher.data.apps.buildPrewarmRequests(
            pages = pages,
            dockItems = dock,
            currentPageIndex = 0,
            isCyclic = false,
            openFolderAppKeys = openFolderKeys,
            gridIconPx = 150,
            dockIconPx = 140,
            folderIconPx = 130
        )
        assertEquals(
            listOf(
                "p0.loose/.Main" to 192,
                "p0.f1/.Main" to 192,
                "dock.app/.Main" to 192,
                "dock.f1/.Main" to 192,
                "open.f1/.Main" to 192,
                "open.f2/.Main" to 192,
                "p1.loose/.Main" to 192
            ),
            phoneReqs
        )

        // Tablet (EXPANDED_LANDSCAPE): íconos más grandes -> bucket 256 / 384
        val tabletReqs = ar.carpincho.launcher.data.apps.buildPrewarmRequests(
            pages = pages,
            dockItems = dock,
            currentPageIndex = 0,
            isCyclic = false,
            openFolderAppKeys = openFolderKeys,
            gridIconPx = 280,
            dockIconPx = 200,
            folderIconPx = 240
        )
        assertEquals(
            listOf(
                "p0.loose/.Main" to 384,
                "p0.f1/.Main" to 256,
                "dock.app/.Main" to 256,
                "dock.f1/.Main" to 256,
                "open.f1/.Main" to 256,
                "open.f2/.Main" to 256,
                "p1.loose/.Main" to 384
            ),
            tabletReqs
        )
    }

    @Test
    fun `PackageGenerationTracker observeAllRevisions emite snapshot unico para todos los paquetes`() = runTest {
        val tracker = PackageGenerationTracker()
        val initial = tracker.allRevisions.value
        assertEquals(0L, initial.revisionFor("pkg.a"))

        tracker.invalidatePackage("pkg.a")
        val afterPkg = tracker.allRevisions.value
        assertEquals(1L, afterPkg.revisionFor("pkg.a"))
        assertEquals(0L, afterPkg.revisionFor("pkg.b"))

        tracker.invalidateAll()
        val afterAll = tracker.allRevisions.value
        assertTrue(afterAll.revisionFor("pkg.a") > afterPkg.revisionFor("pkg.a"))
        assertTrue(afterAll.revisionFor("pkg.b") > 0L)
    }

    @Test
    fun `IconVisualKey distingue targetPx y legacyBgColor para disparar recargas al cambiar tamano o tema`() {
        val base = IconVisualKey("pkg.a/.Main", IconShape.SQUIRCLE, false, 0, 0, legacyBgColor = 10, targetPx = 128)
        val diffPx = IconVisualKey("pkg.a/.Main", IconShape.SQUIRCLE, false, 0, 0, legacyBgColor = 10, targetPx = 192)
        val diffLegacy = IconVisualKey("pkg.a/.Main", IconShape.SQUIRCLE, false, 0, 0, legacyBgColor = 20, targetPx = 128)

        assertNotEquals(base, diffPx)
        assertNotEquals(base, diffLegacy)
    }

    @Test
    fun `PackageGenerationTracker invalidatePackages en lote no despierta paquetes no afectados`() = runTest {
        val tracker = PackageGenerationTracker()
        val revA = mutableListOf<Long>()
        val revB = mutableListOf<Long>()
        val revC = mutableListOf<Long>()

        val jobA = launch { tracker.observeRevision("pkg.a").take(2).toList(revA) }
        val jobB = launch { tracker.observeRevision("pkg.b").take(2).toList(revB) }
        val jobC = launch { tracker.observeRevision("pkg.c").take(1).toList(revC) }
        runCurrent()

        tracker.invalidatePackages(setOf("pkg.a", "pkg.b"))
        runCurrent()
        jobA.join()
        jobB.join()
        jobC.join()

        assertEquals(2, revA.size)
        assertEquals(2, revB.size)
        assertEquals(1, revC.size)
    }

    @Test
    fun `loadIcon reintenta cuando el paquete se invalida durante el render y no devuelve icono obsoleto`() = runTest {
        val calls = AtomicInteger(0)
        lateinit var engine: IconPipelineEngine<String>
        engine = newEngine { _ ->
            val attempt = calls.incrementAndGet()
            if (attempt == 1) {
                // Simula invalidación del paquete justo antes de terminar el render sin cancelar externamente
                engine.invalidatePackage("pkg.stale")
                RenderedIcon("stale-bmp", IconAppearanceProfile.THEME_INDEPENDENT, sizeKb = 64)
            } else {
                RenderedIcon("fresh-bmp", IconAppearanceProfile.THEME_INDEPENDENT, sizeKb = 64)
            }
        }

        val result = engine.loadIcon("pkg.stale/.Main", IconShape.SQUIRCLE, false, 0, 0, 0, 192)
        assertEquals("fresh-bmp", result)
        assertEquals(2, calls.get())
        assertEquals("fresh-bmp", engine.getCached("pkg.stale/.Main", IconShape.SQUIRCLE, false, 0, 0, 0, 192))
        engine.close()
    }

    @Test
    fun `prewarmIcons cancelado no deja presupuesto reservado fantasma para la corrida siguiente`() = runTest {
        val firstRunStarted = CompletableDeferred<Unit>()
        val firstRunGate = CompletableDeferred<Unit>()
        val calls = AtomicInteger(0)
        // Techo de prewarm: 75% de 200 KB = 150 KB. Cada entrada 192px reserva ~144 KB (solo entra 1 a la vez).
        val engine = newEngine(cacheSizeKb = 200, isLowRam = false, maxConcurrency = 2) { params ->
            val n = calls.incrementAndGet()
            if (n == 1) {
                firstRunStarted.complete(Unit)
                firstRunGate.await()
            }
            RenderedIcon("bmp-${params.componentKey}", IconAppearanceProfile.THEME_INDEPENDENT, sizeKb = 32)
        }

        val prewarmScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val job1 = engine.prewarmIcons(
            scope = prewarmScope,
            componentKeys = listOf("pkg.one/.Main"),
            shape = IconShape.SQUIRCLE,
            useThemedIcons = false,
            themedBgColor = 0,
            themedFgColor = 0,
            legacyBgColor = 0,
            sizePx = 192
        )
        firstRunStarted.await()

        // Lanzamos segunda corrida antes de que termine la primera; cancela job1 sin heredar reserva
        val job2 = engine.prewarmIcons(
            scope = prewarmScope,
            componentKeys = listOf("pkg.two/.Main"),
            shape = IconShape.SQUIRCLE,
            useThemedIcons = false,
            themedBgColor = 0,
            themedFgColor = 0,
            legacyBgColor = 0,
            sizePx = 192
        )
        job1.join()
        firstRunGate.complete(Unit)
        job2.join()

        assertEquals(0L, engine.metricsSnapshot().prewarmSkippedBudget)
        assertEquals("bmp-pkg.two/.Main", engine.getCached("pkg.two/.Main", IconShape.SQUIRCLE, false, 0, 0, 0, 192))
        engine.close()
        prewarmScope.cancel()
    }

    @Test
    fun `PackageGenerationTracker observePackagesRevision emite por lote y clear limpia mapas`() = runTest {
        val tracker = PackageGenerationTracker()
        val emissions = mutableListOf<Long>()
        val job = launch {
            tracker.observePackagesRevision(listOf("pkg.a", "pkg.b")).take(2).toList(emissions)
        }
        runCurrent()
        tracker.invalidatePackage("pkg.b")
        runCurrent()
        job.join()

        assertEquals(2, emissions.size)
        assertTrue(emissions[1] > emissions[0])

        tracker.prunePackages(setOf("pkg.a"))
        tracker.clear()
        assertEquals(0L, tracker.currentPackagesRevision(listOf("pkg.a", "pkg.b")))
    }

    @Test
    fun `invalidateThemeAndLegacyIcons evicta entradas themed y legacy preservando independientes`() = runTest {
        val engine = newEngine { params ->
            val profile = when (params.componentKey) {
                "pkg.mono/.Main" -> IconAppearanceProfile.MONOCHROME_SUPPORTED
                "pkg.legacy/.Main" -> IconAppearanceProfile.LEGACY_USES_BG_FALLBACK
                else -> IconAppearanceProfile.THEME_INDEPENDENT
            }
            RenderedIcon("bmp-${params.componentKey}", profile, sizeKb = 32)
        }

        engine.loadIcon("pkg.mono/.Main", IconShape.SQUIRCLE, true, 1, 2, 3, 192)
        engine.loadIcon("pkg.legacy/.Main", IconShape.SQUIRCLE, false, 0, 0, 3, 192)
        engine.loadIcon("pkg.ind/.Main", IconShape.SQUIRCLE, false, 0, 0, 3, 192)

        engine.invalidateThemeAndLegacyIcons()

        assertNull(engine.getCached("pkg.mono/.Main", IconShape.SQUIRCLE, true, 1, 2, 3, 192))
        assertNull(engine.getCached("pkg.legacy/.Main", IconShape.SQUIRCLE, false, 0, 0, 3, 192))
        assertEquals("bmp-pkg.ind/.Main", engine.getCached("pkg.ind/.Main", IconShape.SQUIRCLE, false, 0, 0, 3, 192))
        engine.close()
    }

    @Test
    fun `PackageGenerationTracker conserva suscriptores activos tras clear y mantiene generacion monotona`() = runTest {
        val tracker = PackageGenerationTracker()
        val revisions = mutableListOf<Long>()
        val job = launch {
            tracker.observeRevision("pkg.a").take(2).toList(revisions)
        }
        runCurrent()

        val genBefore = tracker.currentGeneration("pkg.a")
        val genAfterPkg = tracker.invalidatePackage("pkg.a")
        assertTrue(genAfterPkg > genBefore)

        val genAfterAll = tracker.invalidateAll()
        tracker.clear()
        val genAfterClear = tracker.currentGeneration("pkg.a")
        assertTrue(
            "Tras invalidateAll() y clear(), la generación no puede retroceder ($genAfterClear vs $genAfterAll)",
            genAfterClear >= genAfterAll
        )

        tracker.invalidatePackage("pkg.a")
        runCurrent()
        job.join()

        assertEquals(2, revisions.size)
        assertTrue(revisions[1] > revisions[0])
    }

    @Test
    fun `invalidateThemeAndLegacyIcons descarta tareas legacy en vuelo aun con useThemedIcons false`() = runTest {
        val started = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        var renderCount = 0
        val engine = newEngine(maxConcurrency = 2) {
            renderCount++
            if (renderCount == 1) {
                started.complete(Unit)
                gate.await()
                RenderedIcon("stale-legacy", IconAppearanceProfile.LEGACY_USES_BG_FALLBACK, sizeKb = 32)
            } else {
                RenderedIcon("fresh-legacy", IconAppearanceProfile.LEGACY_USES_BG_FALLBACK, sizeKb = 32)
            }
        }

        val inFlight = async {
            engine.loadIcon("pkg.leg/.Main", IconShape.SQUIRCLE, false, 0, 0, 10, 192)
        }
        started.await()

        engine.invalidateThemeAndLegacyIcons()
        gate.complete(Unit)

        val resolved = inFlight.await()
        assertEquals("La tarea legacy obsoleta debe descartarse y reintentar con resultado fresco", "fresh-legacy", resolved)
        assertEquals(2, renderCount)
        engine.close()
    }

    @Test
    fun `PREWARM cache miss no contamina metrics cacheMisses ni hitRatio de primer plano`() = runTest {
        val engine = newEngine { params ->
            RenderedIcon("bmp-${params.componentKey}", IconAppearanceProfile.THEME_INDEPENDENT, sizeKb = 32)
        }

        engine.loadIcon("pkg.pre/.Main", IconShape.SQUIRCLE, false, 0, 0, 0, 192, priority = IconLoadPriority.PREWARM)
        val afterPrewarm = engine.metricsSnapshot()
        assertEquals(0L, afterPrewarm.cacheMisses)

        // Segundo acceso en primer plano acierta en caché
        engine.loadIcon("pkg.pre/.Main", IconShape.SQUIRCLE, false, 0, 0, 0, 192, priority = IconLoadPriority.VISIBLE_HOME)
        val afterHit = engine.metricsSnapshot()
        assertEquals(1L, afterHit.cacheHits)
        assertEquals(0L, afterHit.cacheMisses)
        assertEquals(1.0, afterHit.hitRatio, 0.001)
        engine.close()
    }

    @Test
    fun `invalidateThemedIcons y invalidateThemeAndLegacyIcons no mutan packageGenerations ni revisiones de paquetes`() = runTest {
        val engine = newEngine { params ->
            val profile = when (params.componentKey) {
                "pkg.mono/.Main" -> IconAppearanceProfile.MONOCHROME_SUPPORTED
                "pkg.legacy/.Main" -> IconAppearanceProfile.LEGACY_USES_BG_FALLBACK
                else -> IconAppearanceProfile.THEME_INDEPENDENT
            }
            RenderedIcon("bmp-${params.componentKey}", profile, sizeKb = 32)
        }

        engine.loadIcon("pkg.mono/.Main", IconShape.SQUIRCLE, true, 1, 2, 3, 192)
        engine.loadIcon("pkg.mono/.Secondary", IconShape.SQUIRCLE, true, 1, 2, 3, 192)
        engine.loadIcon("pkg.legacy/.Main", IconShape.SQUIRCLE, false, 0, 0, 3, 192)

        val monoRevBefore = engine.currentRevision("pkg.mono")
        val legacyRevBefore = engine.currentRevision("pkg.legacy")

        engine.invalidateThemedIcons()
        assertEquals(monoRevBefore, engine.currentRevision("pkg.mono"))
        assertNull(engine.getCached("pkg.mono/.Main", IconShape.SQUIRCLE, true, 1, 2, 3, 192))
        assertEquals(
            "Actividad hermana THEME_INDEPENDENT del mismo paquete debe seguir cacheada",
            "bmp-pkg.mono/.Secondary",
            engine.getCached("pkg.mono/.Secondary", IconShape.SQUIRCLE, true, 1, 2, 3, 192)
        )

        engine.loadIcon("pkg.mono/.Main", IconShape.SQUIRCLE, true, 1, 2, 3, 192)
        engine.invalidateThemeAndLegacyIcons()
        assertEquals(monoRevBefore, engine.currentRevision("pkg.mono"))
        assertEquals(legacyRevBefore, engine.currentRevision("pkg.legacy"))
        assertNull(engine.getCached("pkg.mono/.Main", IconShape.SQUIRCLE, true, 1, 2, 3, 192))
        assertNull(engine.getCached("pkg.legacy/.Main", IconShape.SQUIRCLE, false, 0, 0, 3, 192))
        assertEquals(
            "bmp-pkg.mono/.Secondary",
            engine.getCached("pkg.mono/.Secondary", IconShape.SQUIRCLE, true, 1, 2, 3, 192)
        )
        engine.close()
    }

    @Test
    fun `PackageGenerationTracker reutiliza el mismo Flow de observeRevision para el mismo paquete`() {
        val tracker = PackageGenerationTracker()
        val flow1 = tracker.observeRevision("pkg.shared")
        val flow2 = tracker.observeRevision("pkg.shared")
        assertTrue("observeRevision debe cachear el Flow por paquete", flow1 === flow2)
    }

    @Test
    fun `PackageGenerationTracker observePackagesRevision no emite al invalidar paquete ajeno`() = runTest {
        val tracker = PackageGenerationTracker()
        val emissions = mutableListOf<Long>()
        val job = launch {
            tracker.observePackagesRevision(listOf("pkg.a", "pkg.b")).take(2).toList(emissions)
        }
        runCurrent()

        tracker.invalidatePackage("pkg.unrelated")
        runCurrent()
        assertEquals(listOf(0L), emissions)

        tracker.invalidatePackage("pkg.b")
        runCurrent()
        job.join()
        assertEquals(2, emissions.size)
        assertTrue(emissions[1] > emissions[0])
    }

    @Test
    fun `fallo en render activa cooldown temporal y evita bucle infinito de reintentos hasta vencer o invalidar`() = runTest {
        var nowMs = 1_000L
        val attempts = AtomicInteger(0)
        val engine = IconPipelineEngine<String>(
            cacheSizeKb = 2048,
            isLowRam = false,
            maxConcurrency = 2,
            ioDispatcher = Dispatchers.Default.limitedParallelism(2),
            sizeOfEntryKb = { _, entry -> entry.sizeKb },
            nowMs = { nowMs },
            failureCooldownMs = 5_000L,
            renderFn = { params ->
                if (attempts.incrementAndGet() == 1) {
                    throw IllegalStateException("Fallo transitorio de Binder")
                }
                RenderedIcon("bmp-${params.componentKey}", IconAppearanceProfile.THEME_INDEPENDENT, sizeKb = 32)
            }
        )

        // Primer intento falla y activa cooldown
        val firstErr = runCatching {
            engine.loadIcon("pkg.fail/.Main", IconShape.SQUIRCLE, false, 0, 0, 0, 192)
        }.exceptionOrNull()
        assertNotNull(firstErr)
        assertEquals(1, attempts.get())

        // Segundo intento inmediato dentro del cooldown NO debe re-invocar renderFn
        val secondErr = runCatching {
            engine.loadIcon("pkg.fail/.Main", IconShape.SQUIRCLE, false, 0, 0, 0, 192)
        }.exceptionOrNull()
        assertNotNull(secondErr)
        assertEquals(1, attempts.get())

        // Al invalidar el paquete, se limpia el cooldown y reintenta con éxito
        engine.invalidatePackage("pkg.fail")
        val recovered = engine.loadIcon("pkg.fail/.Main", IconShape.SQUIRCLE, false, 0, 0, 0, 192)
        assertEquals("bmp-pkg.fail/.Main", recovered)
        assertEquals(2, attempts.get())

        engine.close()
    }

    @Test
    fun `cooldown de fallo se aísla por variante visual y se recupera al expirar TTL sin bloquear cancelaciones`() = runTest {
        var nowMs = 10_000L
        val attempts = AtomicInteger(0)
        val engine = IconPipelineEngine<String>(
            cacheSizeKb = 2048,
            isLowRam = false,
            maxConcurrency = 2,
            ioDispatcher = Dispatchers.Default.limitedParallelism(2),
            sizeOfEntryKb = { _, entry -> entry.sizeKb },
            nowMs = { nowMs },
            failureCooldownMs = 4_000L,
            renderFn = { params ->
                val count = attempts.incrementAndGet()
                if (params.sizePx == 192 && !params.useThemedIcons && count == 1) {
                    throw IllegalStateException("Fallo transitorio 192px")
                }
                RenderedIcon("bmp-${params.componentKey}-${params.sizePx}-${params.useThemedIcons}", IconAppearanceProfile.MONOCHROME_SUPPORTED, sizeKb = 32)
            }
        )

        // 1. Falla en 192px unthemed -> lanza y entra en cooldown
        val err = runCatching {
            engine.loadIcon("pkg.var/.Main", IconShape.SQUIRCLE, false, 0, 0, 0, 192)
        }.exceptionOrNull()
        assertTrue(err is IllegalStateException)

        // 2. Reintento inmediato en 192px unthemed -> lanza IconLoadCooldownException con remainingMs > 0
        val cooldownErr = runCatching {
            engine.loadIcon("pkg.var/.Main", IconShape.SQUIRCLE, false, 0, 0, 0, 192)
        }.exceptionOrNull()
        assertTrue(cooldownErr is ar.carpincho.launcher.data.apps.IconLoadCooldownException)
        assertTrue((cooldownErr as ar.carpincho.launcher.data.apps.IconLoadCooldownException).remainingMs in 1L..4_000L)
        assertEquals(1, attempts.get())

        // 3. Otra variante (256px o themed=true) NO queda bloqueada por el cooldown de 192px unthemed
        val larger = engine.loadIcon("pkg.var/.Main", IconShape.SQUIRCLE, false, 0, 0, 0, 256)
        assertEquals("bmp-pkg.var/.Main-256-false", larger)
        val themed = engine.loadIcon("pkg.var/.Main", IconShape.SQUIRCLE, true, 1, 2, 3, 192)
        assertEquals("bmp-pkg.var/.Main-192-true", themed)

        // 4. Al expirar el cooldown (nowMs += 4_000L), 192px unthemed puede recuperarse
        nowMs += 4_001L
        val recoveredAfterTtl = engine.loadIcon("pkg.var/.Main", IconShape.SQUIRCLE, false, 0, 0, 0, 192)
        assertEquals("bmp-pkg.var/.Main-256-false", recoveredAfterTtl)
        engine.close()
    }

    @Test
    fun `cancelacion durante carga no registra cooldown de fallo`() = runTest {
        val started = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        val attempts = AtomicInteger(0)
        val engine = newEngine { params ->
            if (attempts.incrementAndGet() == 1) {
                started.complete(Unit)
                gate.await()
            }
            RenderedIcon("bmp-${params.componentKey}", IconAppearanceProfile.THEME_INDEPENDENT, sizeKb = 32)
        }

        val job = launch {
            engine.loadIcon("pkg.cancel/.Main", IconShape.SQUIRCLE, false, 0, 0, 0, 192)
        }
        started.await()
        job.cancel()
        job.join()

        // Debe cargar inmediatamente sin cooldown
        val ok = engine.loadIcon("pkg.cancel/.Main", IconShape.SQUIRCLE, false, 0, 0, 0, 192)
        assertEquals("bmp-pkg.cancel/.Main", ok)
        assertEquals(2, attempts.get())
        engine.close()
    }

    @Test
    fun `fallback rendered icon no se cachea ni pisa el perfil y respeta cooldown con recuperacion`() = runTest {
        var nowMs = 5_000L
        val attempts = AtomicInteger(0)
        val engine = IconPipelineEngine<String>(
            cacheSizeKb = 2048,
            isLowRam = false,
            maxConcurrency = 2,
            ioDispatcher = Dispatchers.Default.limitedParallelism(2),
            sizeOfEntryKb = { _, entry -> entry.sizeKb },
            nowMs = { nowMs },
            failureCooldownMs = 4_000L,
            renderFn = { params ->
                if (attempts.incrementAndGet() == 1) {
                    RenderedIcon("fallback-${params.componentKey}", IconAppearanceProfile.LEGACY_USES_BG_FALLBACK, sizeKb = 16, isFallback = true)
                } else {
                    RenderedIcon("real-${params.componentKey}", IconAppearanceProfile.THEME_INDEPENDENT, sizeKb = 32, isFallback = false)
                }
            }
        )

        val first = engine.loadIcon("pkg.fb/.Main", IconShape.SQUIRCLE, false, 0, 0, 0, 192)
        assertEquals("fallback-pkg.fb/.Main", first)
        assertNull(engine.getCached("pkg.fb/.Main", IconShape.SQUIRCLE, false, 0, 0, 0, 192))
        assertFalse(engine.isThemeIndependent("pkg.fb/.Main"))

        // Reintento inmediato dentro del cooldown -> IconLoadCooldownException sin re-renderizar
        val cooldownErr = runCatching {
            engine.loadIcon("pkg.fb/.Main", IconShape.SQUIRCLE, false, 0, 0, 0, 192)
        }.exceptionOrNull()
        assertTrue(cooldownErr is ar.carpincho.launcher.data.apps.IconLoadCooldownException)
        assertEquals(1, attempts.get())

        // Al expirar el cooldown, se recupera y cachea el icono real
        nowMs += 4_001L
        val recovered = engine.loadIcon("pkg.fb/.Main", IconShape.SQUIRCLE, false, 0, 0, 0, 192)
        assertEquals("real-pkg.fb/.Main", recovered)
        assertEquals("real-pkg.fb/.Main", engine.getCached("pkg.fb/.Main", IconShape.SQUIRCLE, false, 0, 0, 0, 192))
        assertTrue(engine.isThemeIndependent("pkg.fb/.Main"))
        engine.close()
    }

    @Test
    fun `buildIconVisualKey omite legacyBgColor cuando el icono es THEME_INDEPENDENT`() {
        val k1 = ar.carpincho.launcher.ui.components.buildIconVisualKey(
            componentKey = "pkg.adaptive/.Main",
            iconShape = IconShape.SQUIRCLE,
            useThemedIcons = false,
            themedBgColor = 0x111111,
            themedFgColor = 0x222222,
            legacyBgColor = 0x333333,
            targetPx = 192,
            isThemeIndependent = true
        )
        val k2 = ar.carpincho.launcher.ui.components.buildIconVisualKey(
            componentKey = "pkg.adaptive/.Main",
            iconShape = IconShape.SQUIRCLE,
            useThemedIcons = false,
            themedBgColor = 0x444444,
            themedFgColor = 0x555555,
            legacyBgColor = 0x666666,
            targetPx = 192,
            isThemeIndependent = true
        )
        assertEquals(k1, k2)
        assertEquals(0, k1.legacyBgColor)
    }

    @Test
    fun `onTrimMemory UI_HIDDEN no cancela un prewarm activo`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        val engine = newEngine { params ->
            started.complete(Unit)
            gate.await()
            RenderedIcon("bmp-${params.componentKey}", IconAppearanceProfile.THEME_INDEPENDENT, sizeKb = 50)
        }
        val prewarmScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val job = engine.prewarmIcons(
            scope = prewarmScope,
            componentKeys = listOf("pkg.prewarm/.Main"),
            shape = IconShape.SQUIRCLE,
            useThemedIcons = false,
            themedBgColor = 0,
            themedFgColor = 0,
            legacyBgColor = 0,
            sizePx = 192
        )

        started.await()
        engine.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
        assertTrue("El prewarm activo no debe cancelarse con UI_HIDDEN", job.isActive)

        gate.complete(Unit)
        job.join()
        assertFalse("El prewarm debe completar normalmente", job.isCancelled)
        assertNotNull(engine.getCached("pkg.prewarm/.Main", IconShape.SQUIRCLE, false, 0, 0, 0, 192))
        engine.close()
        prewarmScope.cancel()
    }

    @Test
    fun `loadIconResult sobrevive a doble invalidacion durante el render y retorna Loaded`() = runTest {
        val attempt = AtomicInteger(0)
        lateinit var engine: IconPipelineEngine<String>
        engine = newEngine { params ->
            val currentAttempt = attempt.incrementAndGet()
            if (currentAttempt <= 2) {
                engine.invalidatePackage("pkg.twice")
            }
            RenderedIcon("bmp-$currentAttempt-${params.componentKey}", IconAppearanceProfile.THEME_INDEPENDENT, sizeKb = 32)
        }

        val result = engine.loadIconResult("pkg.twice/.Main", IconShape.SQUIRCLE, false, 0, 0, 0, 192)
        assertTrue(result is ar.carpincho.launcher.data.apps.IconResult.Loaded)
        assertEquals("bmp-3-pkg.twice/.Main", (result as ar.carpincho.launcher.data.apps.IconResult.Loaded).value)
        assertEquals(3, attempt.get())
        engine.close()
    }

    @Test
    fun `dos waiters activos sobre tarea compartida cancelada reintentan y obtienen Loaded`() = runTest {
        val attempt = AtomicInteger(0)
        val firstStarted = CompletableDeferred<Unit>()
        val allowFirstFinish = CompletableDeferred<Unit>()
        lateinit var engine: IconPipelineEngine<String>
        engine = newEngine { _ ->
            val n = attempt.incrementAndGet()
            if (n == 1) {
                firstStarted.complete(Unit)
                allowFirstFinish.await()
            }
            RenderedIcon("ok-$n", IconAppearanceProfile.THEME_INDEPENDENT, sizeKb = 32)
        }

        val w1 = async { engine.loadIconResult("pkg.shared/.Main", IconShape.SQUIRCLE, false, 0, 0, 0, 192) }
        val w2 = async { engine.loadIconResult("pkg.shared/.Main", IconShape.SQUIRCLE, false, 0, 0, 0, 192) }

        firstStarted.await()
        engine.invalidatePackage("pkg.shared")
        allowFirstFinish.complete(Unit)

        val r1 = w1.await()
        val r2 = w2.await()
        assertTrue(r1 is ar.carpincho.launcher.data.apps.IconResult.Loaded)
        assertTrue(r2 is ar.carpincho.launcher.data.apps.IconResult.Loaded)
        engine.close()
    }

    @Test
    fun `loadIconResult devuelve Failed y Fallback en errores y recupera Loaded al reintentar`() = runTest {
        var nowMs = 1_000L
        val attempt = AtomicInteger(0)
        val engine = IconPipelineEngine<String>(
            cacheSizeKb = 1024,
            isLowRam = false,
            maxConcurrency = 2,
            ioDispatcher = Dispatchers.Default.limitedParallelism(2),
            sizeOfEntryKb = { _, entry -> entry.sizeKb },
            nowMs = { nowMs },
            failureCooldownMs = 1_000L,
            renderFn = { _ ->
                when (attempt.incrementAndGet()) {
                    1 -> error("boom-1")
                    2 -> RenderedIcon("fb", IconAppearanceProfile.LEGACY_USES_BG_FALLBACK, sizeKb = 16, isFallback = true)
                    else -> RenderedIcon("real", IconAppearanceProfile.THEME_INDEPENDENT, sizeKb = 32, isFallback = false)
                }
            }
        )

        val r1 = engine.loadIconResult("pkg.retry/.Main", IconShape.SQUIRCLE, false, 0, 0, 0, 192)
        assertTrue(r1 is ar.carpincho.launcher.data.apps.IconResult.Failed)

        nowMs += 1_100L
        val r2 = engine.loadIconResult("pkg.retry/.Main", IconShape.SQUIRCLE, false, 0, 0, 0, 192)
        assertTrue(r2 is ar.carpincho.launcher.data.apps.IconResult.Fallback)
        assertEquals("fb", (r2 as ar.carpincho.launcher.data.apps.IconResult.Fallback).value)

        nowMs += 1_100L
        val r3 = engine.loadIconResult("pkg.retry/.Main", IconShape.SQUIRCLE, false, 0, 0, 0, 192)
        assertTrue(r3 is ar.carpincho.launcher.data.apps.IconResult.Loaded)
        assertEquals("real", (r3 as ar.carpincho.launcher.data.apps.IconResult.Loaded).value)
        engine.close()
    }

    @Test
    fun `IconCacheKey normaliza campos irrelevantes y evita colision entre variante themed y unthemed`() {
        val ind1 = ar.carpincho.launcher.data.apps.IconCacheKey.create(
            componentKey = "pkg.a/.Main",
            shape = IconShape.SQUIRCLE,
            useThemedIcons = true,
            themedBgColor = 0x111111,
            themedFgColor = 0x222222,
            legacyBgColor = 0x333333,
            sizePx = 192,
            appearanceProfile = IconAppearanceProfile.THEME_INDEPENDENT
        )
        val ind2 = ar.carpincho.launcher.data.apps.IconCacheKey.create(
            componentKey = "pkg.a/.Main",
            shape = IconShape.SQUIRCLE,
            useThemedIcons = false,
            themedBgColor = 0x444444,
            themedFgColor = 0x555555,
            legacyBgColor = 0x666666,
            sizePx = 192,
            appearanceProfile = IconAppearanceProfile.THEME_INDEPENDENT
        )
        assertEquals(ind1, ind2)

        val monoThemed = ar.carpincho.launcher.data.apps.IconCacheKey.create(
            componentKey = "pkg.mono/.Main",
            shape = IconShape.CIRCLE,
            useThemedIcons = true,
            themedBgColor = 0x111111,
            themedFgColor = 0x222222,
            legacyBgColor = 0,
            sizePx = 256,
            appearanceProfile = IconAppearanceProfile.MONOCHROME_SUPPORTED
        )
        val monoUnthemed = ar.carpincho.launcher.data.apps.IconCacheKey.create(
            componentKey = "pkg.mono/.Main",
            shape = IconShape.CIRCLE,
            useThemedIcons = false,
            themedBgColor = 0x111111,
            themedFgColor = 0x222222,
            legacyBgColor = 0,
            sizePx = 256,
            appearanceProfile = IconAppearanceProfile.MONOCHROME_SUPPORTED
        )
        assertNotEquals(monoThemed, monoUnthemed)

        val cache = ar.carpincho.launcher.data.apps.BoundedKeyedTrimCache<ar.carpincho.launcher.data.apps.IconCacheKey, String>(1024) { _, _ -> 64 }
        cache.put(monoUnthemed, "unthemed-256")
        val wrongHit = AdaptiveIconCache.lookupWithLargerBucketFallback(
            cache = cache,
            componentKey = "pkg.mono/.Main",
            shape = IconShape.CIRCLE,
            useThemedIcons = true,
            themedBgColor = 0x111111,
            themedFgColor = 0x222222,
            legacyBgColor = 0,
            sizePx = 128,
            appearanceProfile = IconAppearanceProfile.MONOCHROME_SUPPORTED
        )
        assertNull(wrongHit)
    }
}
