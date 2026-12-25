/**
 * Qué hace: Scheduler con prioridad, deduplicación por generación de paquete/tema, métricas y motor de caché para carga de íconos.
 * Cómo se usa: Instanciar IconPipelineEngine desde AdaptiveIconCache y conectar prioridades desde AppIconImage / prewarmIcons.
 */
package ar.carpincho.launcher.data.apps

import ar.carpincho.launcher.domain.model.IconShape
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Prioridad de carga de íconos para que el primer plano nunca quede bloqueado por precalentamiento.
 */
enum class IconLoadPriority {
    VISIBLE_HOME,
    DOCK,
    OPEN_FOLDER,
    FOREGROUND_OVERLAY,
    ADJACENT_PAGE,
    PREWARM
}

/**
 * Perfil visual real descubierto al renderizar un componente para minimizar invalidaciones por tema.
 */
enum class IconAppearanceProfile {
    THEME_INDEPENDENT,
    MONOCHROME_SUPPORTED,
    LEGACY_USES_BG_FALLBACK
}

data class IconMetricsSnapshot(
    val cacheHits: Long,
    val cacheMisses: Long,
    val inFlightDeduplicated: Long,
    val rendersCompleted: Long,
    val rendersFailed: Long,
    val prewarmCompleted: Long,
    val prewarmSkippedBudget: Long,
    val invalidations: Long,
    val totalRenderTimeNs: Long,
    val totalQueueWaitTimeNs: Long
) {
    val hitRatio: Double
        get() {
            val total = cacheHits + cacheMisses
            return if (total <= 0L) 0.0 else cacheHits.toDouble() / total.toDouble()
        }
}

class IconPipelineMetrics {
    val cacheHits = AtomicLong(0L)
    val cacheMisses = AtomicLong(0L)
    val inFlightDeduplicated = AtomicLong(0L)
    val rendersCompleted = AtomicLong(0L)
    val rendersFailed = AtomicLong(0L)
    val prewarmCompleted = AtomicLong(0L)
    val prewarmSkippedBudget = AtomicLong(0L)
    val invalidations = AtomicLong(0L)
    val totalRenderTimeNs = AtomicLong(0L)
    val totalQueueWaitTimeNs = AtomicLong(0L)

    fun snapshot(): IconMetricsSnapshot = IconMetricsSnapshot(
        cacheHits = cacheHits.get(),
        cacheMisses = cacheMisses.get(),
        inFlightDeduplicated = inFlightDeduplicated.get(),
        rendersCompleted = rendersCompleted.get(),
        rendersFailed = rendersFailed.get(),
        prewarmCompleted = prewarmCompleted.get(),
        prewarmSkippedBudget = prewarmSkippedBudget.get(),
        invalidations = invalidations.get(),
        totalRenderTimeNs = totalRenderTimeNs.get(),
        totalQueueWaitTimeNs = totalQueueWaitTimeNs.get()
    )
}

data class IconRevisionsSnapshot(
    val globalRevision: Long = 0L,
    val byPackage: Map<String, Long> = emptyMap()
) {
    fun revisionFor(packageName: String): Long =
        globalRevision + (byPackage[packageName] ?: 0L)
}

/**
 * Rastrea generaciones por paquete y generación global de tema monocromo para aislar invalidaciones.
 */
class PackageGenerationTracker {
    private val nextGen = AtomicLong(1L)
    private val globalGeneration = AtomicLong(0L)
    private val themedGeneration = AtomicLong(0L)
    private val paletteGeneration = AtomicLong(0L)
    private val packageGenerations = ConcurrentHashMap<String, Long>()

    private val revisionLock = Any()
    private val globalRevision = MutableStateFlow(0L)
    private val packageFlows = ConcurrentHashMap<String, MutableStateFlow<Long>>()
    private val observedRevisionFlows = ConcurrentHashMap<String, Flow<Long>>()
    private val _allRevisions = MutableStateFlow(IconRevisionsSnapshot())
    val allRevisions: StateFlow<IconRevisionsSnapshot> = _allRevisions.asStateFlow()

    fun currentGeneration(packageName: String): Long {
        val pkgGen = if (packageName.isNotEmpty()) packageGenerations[packageName] ?: 0L else 0L
        return maxOf(globalGeneration.get(), pkgGen)
    }

    fun currentThemedGeneration(): Long = themedGeneration.get()

    fun invalidateThemed(): Long = themedGeneration.incrementAndGet()

    fun currentPaletteGeneration(): Long = paletteGeneration.get()

    fun invalidatePalette(): Long = paletteGeneration.incrementAndGet()

    fun invalidatePackage(packageName: String): Long {
        if (packageName.isBlank()) return currentGeneration(packageName)
        invalidatePackages(setOf(packageName))
        return currentGeneration(packageName)
    }

    fun invalidatePackages(packageNames: Set<String>) {
        if (packageNames.isEmpty()) return
        val flowsToBump = ArrayList<MutableStateFlow<Long>>(packageNames.size)
        for (pkg in packageNames) {
            if (pkg.isBlank()) continue
            packageGenerations[pkg] = nextGen.getAndIncrement()
            flowsToBump += packageFlows.computeIfAbsent(pkg) { MutableStateFlow(0L) }
        }
        if (flowsToBump.isEmpty()) return
        synchronized(revisionLock) {
            for (flow in flowsToBump) {
                flow.value = flow.value + 1L
            }
            val updatedMap = _allRevisions.value.byPackage.toMutableMap()
            for (pkg in packageNames) {
                if (pkg.isBlank()) continue
                updatedMap[pkg] = (updatedMap[pkg] ?: 0L) + 1L
            }
            _allRevisions.value = _allRevisions.value.copy(byPackage = updatedMap)
        }
    }

    fun invalidateAll(): Long {
        val gen = nextGen.getAndIncrement()
        globalGeneration.set(gen)
        themedGeneration.incrementAndGet()
        synchronized(revisionLock) {
            val nextGlobal = globalRevision.value + 1L
            globalRevision.value = nextGlobal
            _allRevisions.value = _allRevisions.value.copy(globalRevision = nextGlobal)
        }
        return gen
    }

    fun prunePackages(packageNames: Collection<String>) {
        if (packageNames.isEmpty()) return
        for (pkg in packageNames) {
            if (pkg.isBlank()) continue
            packageGenerations.remove(pkg)
            packageFlows.computeIfPresent(pkg) { _, flow ->
                if (flow.subscriptionCount.value > 0) flow else null
            }
            if (!packageFlows.containsKey(pkg)) {
                observedRevisionFlows.remove(pkg)
            }
        }
    }

    fun clear() {
        packageGenerations.clear()
        val iter = packageFlows.entries.iterator()
        while (iter.hasNext()) {
            val entry = iter.next()
            if (entry.value.subscriptionCount.value == 0) {
                iter.remove()
                observedRevisionFlows.remove(entry.key)
            }
        }
    }

    fun currentRevision(packageName: String): Long {
        val pkgRev = if (packageName.isNotEmpty()) packageFlows[packageName]?.value ?: 0L else 0L
        return globalRevision.value + pkgRev
    }

    fun currentPackagesRevision(packageNames: Collection<String>): Long {
        var sum = globalRevision.value
        for (pkg in packageNames) {
            if (pkg.isNotBlank()) {
                sum += packageFlows[pkg]?.value ?: 0L
            }
        }
        return sum
    }

    fun observeRevision(packageName: String): Flow<Long> {
        if (packageName.isBlank()) return globalRevision
        return observedRevisionFlows.computeIfAbsent(packageName) { pkg ->
            val pkgFlow = packageFlows.computeIfAbsent(pkg) { MutableStateFlow(0L) }
            combine(globalRevision, pkgFlow) { global, pkgRev ->
                global + pkgRev
            }.distinctUntilChanged()
        }
    }

    fun observePackagesRevision(packageNames: Collection<String>): Flow<Long> {
        val distinctPkgs = packageNames.asSequence()
            .filter { it.isNotBlank() }
            .distinct()
            .toList()
        if (distinctPkgs.isEmpty()) return globalRevision
        if (distinctPkgs.size == 1) return observeRevision(distinctPkgs[0])
        val flows = ArrayList<Flow<Long>>(distinctPkgs.size + 1).apply {
            add(globalRevision)
            for (pkg in distinctPkgs) {
                add(packageFlows.computeIfAbsent(pkg) { MutableStateFlow(0L) })
            }
        }
        return combine(flows) { values ->
            var sum = 0L
            for (v in values) sum += v
            sum
        }.distinctUntilChanged()
    }
}

class PrewarmQueueFullException : CancellationException("Cola de precalentamiento saturada")

class IconLoadCooldownException(
    val componentKey: String,
    val remainingMs: Long
) : IllegalStateException("Ícono en enfriamiento temporal tras fallo previo: $componentKey (${remainingMs}ms)")

data class SchedulerDebugSnapshot(
    val activeTotal: Int,
    val activePrewarm: Int,
    val queuedCount: Int,
    val queuedPrewarmCount: Int = 0,
    val inFlightCount: Int
)

private data class InFlightEntryKey(
    val key: String,
    val generation: Long,
    val themedGeneration: Long,
    val paletteGeneration: Long = 0L
)

private class InFlightJob<V>(
    val entryKey: InFlightEntryKey,
    val packageName: String,
    val priority: IconLoadPriority,
    val themedSensitive: Boolean,
    val legacySensitive: Boolean,
    val deferred: Deferred<V>
) {
    val waiters = AtomicInteger(1)
}

/**
 * Deduplica pedidos simultáneos por (clave, generación) en un scope supervisor con dos carriles
 * acotados (primer plano y prewarm) para que el precalentamiento nunca bloquee los íconos visibles.
 */
class InFlightKeyedLoader<V>(
    dispatcher: CoroutineDispatcher,
    maxConcurrency: Int = 6,
    maxPrewarmConcurrency: Int = (maxConcurrency / 2).coerceAtLeast(1),
    private val maxPendingPrewarm: Int = 64
) {
    private val safeMaxConcurrency = maxConcurrency.coerceAtLeast(1)
    private val effectiveMaxPrewarm = if (safeMaxConcurrency > 1) {
        maxPrewarmConcurrency.coerceIn(1, safeMaxConcurrency - 1)
    } else {
        1
    }

    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val totalSemaphore = Semaphore(safeMaxConcurrency)
    private val prewarmSemaphore = Semaphore(effectiveMaxPrewarm)
    private val inFlight = ConcurrentHashMap<InFlightEntryKey, InFlightJob<V>>()
    private val activeTotal = AtomicInteger(0)
    private val activePrewarm = AtomicInteger(0)
    private val queuedPrewarm = AtomicInteger(0)
    @Volatile
    private var closed = false

    fun debugSnapshot(): SchedulerDebugSnapshot {
        val active = activeTotal.get()
        return SchedulerDebugSnapshot(
            activeTotal = active,
            activePrewarm = activePrewarm.get(),
            queuedCount = (inFlight.size - active).coerceAtLeast(0),
            queuedPrewarmCount = (queuedPrewarm.get() - activePrewarm.get()).coerceAtLeast(0),
            inFlightCount = inFlight.size
        )
    }

    suspend fun getOrLoad(key: String, loader: suspend () -> V): V =
        getOrLoad(key = key, loader = loader, priority = IconLoadPriority.VISIBLE_HOME)

    suspend fun getOrLoad(
        key: String,
        generation: Long = 0L,
        themedGeneration: Long = 0L,
        paletteGeneration: Long = 0L,
        packageName: String = "",
        priority: IconLoadPriority = IconLoadPriority.VISIBLE_HOME,
        themedSensitive: Boolean = false,
        legacySensitive: Boolean = false,
        onDeduplicated: () -> Unit = {},
        onQueueWaitNs: (Long) -> Unit = {},
        loader: suspend () -> V
    ): V {
        if (closed) throw CancellationException("IconLoader cerrado")

        val entryKey = InFlightEntryKey(key, generation, themedGeneration, paletteGeneration)
        var joinedExisting = false
        var rejectedPrewarm = false

        val job = inFlight.compute(entryKey) { _, existing ->
            if (existing != null && existing.deferred.isActive) {
                existing.waiters.incrementAndGet()
                joinedExisting = true
                existing
            } else {
                val isPrewarm = priority == IconLoadPriority.PREWARM
                if (isPrewarm && queuedPrewarm.get() >= maxPendingPrewarm) {
                    rejectedPrewarm = true
                    null
                } else {
                    if (isPrewarm) queuedPrewarm.incrementAndGet()
                    val enqueuedNs = System.nanoTime()
                    val deferred: Deferred<V> = scope.async(start = CoroutineStart.LAZY) {
                        try {
                            suspend fun runWithTotalPermit(): V =
                                totalSemaphore.withPermit {
                                    val waitNs = (System.nanoTime() - enqueuedNs).coerceAtLeast(0L)
                                    if (waitNs > 0L) onQueueWaitNs(waitNs)
                                    activeTotal.incrementAndGet()
                                    if (isPrewarm) activePrewarm.incrementAndGet()
                                    try {
                                        loader()
                                    } finally {
                                        activeTotal.decrementAndGet()
                                        if (isPrewarm) activePrewarm.decrementAndGet()
                                    }
                                }
                            if (isPrewarm) {
                                prewarmSemaphore.withPermit { runWithTotalPermit() }
                            } else {
                                runWithTotalPermit()
                            }
                        } finally {
                            if (isPrewarm) queuedPrewarm.decrementAndGet()
                        }
                    }
                    InFlightJob(
                        entryKey = entryKey,
                        packageName = packageName,
                        priority = priority,
                        themedSensitive = themedSensitive,
                        legacySensitive = legacySensitive,
                        deferred = deferred
                    )
                }
            }
        }

        if (!joinedExisting && job != null) {
            job.deferred.invokeOnCompletion {
                inFlight.remove(entryKey, job)
            }
            job.deferred.start()
        }

        if (closed) {
            job?.deferred?.cancel(CancellationException("IconLoader cerrado"))
            throw CancellationException("IconLoader cerrado")
        }
        if (rejectedPrewarm || job == null) throw PrewarmQueueFullException()
        if (joinedExisting) onDeduplicated()

        return try {
            job.deferred.await()
        } catch (e: CancellationException) {
            if (job.waiters.decrementAndGet() <= 0) {
                job.deferred.cancel(e)
                inFlight.remove(entryKey, job)
            }
            throw e
        }
    }

    fun cancelPackage(packageName: String) {
        if (packageName.isBlank()) return
        cancelMatching { it.packageName == packageName }
    }

    fun cancelPrewarm() {
        cancelMatching { it.priority == IconLoadPriority.PREWARM }
    }

    fun cancelAll() {
        cancelMatching { true }
    }

    fun cancelMatching(predicate: (ScheduledTaskMeta) -> Boolean): Set<String> {
        val cancelledPackages = LinkedHashSet<String>()
        val cancelErr = CancellationException("Carga de ícono cancelada por invalidación")
        for ((entryKey, job) in inFlight.entries.toList()) {
            val meta = ScheduledTaskMeta(job.packageName, job.priority, job.themedSensitive, job.legacySensitive)
            if (predicate(meta)) {
                if (inFlight.remove(entryKey, job)) {
                    if (job.packageName.isNotBlank()) cancelledPackages.add(job.packageName)
                    job.deferred.cancel(cancelErr)
                }
            }
        }
        return cancelledPackages
    }

    fun close() {
        closed = true
        val cancelErr = CancellationException("IconLoader cerrado")
        for ((entryKey, job) in inFlight.entries.toList()) {
            inFlight.remove(entryKey, job)
            job.deferred.cancel(cancelErr)
        }
        scope.cancel(cancelErr)
    }
}

data class ScheduledTaskMeta(
    val packageName: String,
    val priority: IconLoadPriority,
    val themedSensitive: Boolean,
    val legacySensitive: Boolean = false
)

data class IconRenderParams(
    val componentKey: String,
    val shape: IconShape,
    val useThemedIcons: Boolean,
    val themedBgColor: Int,
    val themedFgColor: Int,
    val legacyBgColor: Int,
    val sizePx: Int
)

data class RenderedIcon<V>(
    val value: V,
    val profile: IconAppearanceProfile,
    val sizeKb: Int,
    val isFallback: Boolean = false,
    val diskBytes: ByteArray? = null,
    val encodeForDiskAsync: (() -> ByteArray?)? = null,
    val onDiscardDiskWrite: (() -> Unit)? = null
)

private class PendingDiskWrite(
    val packageName: String,
    val pkgGen: Long,
    val key: IconDiskKey,
    val encode: () -> ByteArray?,
    private val onDiscard: (() -> Unit)?
) {
    private val discarded = AtomicBoolean(false)

    fun discardOnce() {
        if (discarded.compareAndSet(false, true)) {
            onDiscard?.invoke()
        }
    }
}

data class CachedIconEntry<V>(
    val value: V,
    val sizeKb: Int
)

/**
 * Resultado tipado de carga de ícono para evitar usar CancellationException como control de flujo de dominio.
 */
sealed interface IconResult<out V> {
    data class Loaded<V>(val value: V) : IconResult<V>
    data object Stale : IconResult<Nothing>
    data class Fallback<V>(val value: V) : IconResult<V>
    data class Failed(val cause: Throwable? = null, val retryAfterMs: Long? = null) : IconResult<Nothing>
}

/**
 * Motor puro de caché, deduplicación, prioridad, precalentamiento acotado e invalidación por paquete/tema.
 */
class IconPipelineEngine<V : Any>(
    private val cacheSizeKb: Int,
    private val isLowRam: Boolean,
    maxConcurrency: Int,
    private val ioDispatcher: CoroutineDispatcher,
    private val sizeOfEntryKb: (IconCacheKey, CachedIconEntry<V>) -> Int = { _, entry -> entry.sizeKb },
    private val onEvictAuxiliaryCaches: () -> Unit = {},
    private val nowMs: () -> Long = { System.currentTimeMillis() },
    private val failureCooldownMs: Long = 5_000L,
    private val diskStore: IconDiskStore? = null,
    private val encodeForDisk: ((V) -> ByteArray?)? = null,
    private val decodeFromDisk: ((ByteArray) -> V?)? = null,
    private val diskKeyProvider: ((IconRenderParams, IconAppearanceProfile?) -> IconDiskKey?)? = null,
    diskWriteDispatcher: CoroutineDispatcher? = null,
    private val renderFn: suspend (IconRenderParams) -> RenderedIcon<V>
) {
    private val allowHighResBucket = !isLowRam
    private val cache = BoundedKeyedTrimCache<IconCacheKey, CachedIconEntry<V>>(
        maxSizeKb = cacheSizeKb,
        sizeOfEntry = sizeOfEntryKb
    )
    private val generations = PackageGenerationTracker()
    private val appearanceProfiles = ConcurrentHashMap<String, IconAppearanceProfile>()
    private val failedCooldownUntilMs = ConcurrentHashMap<String, Long>()
    private val metrics = IconPipelineMetrics()
    private val loader = InFlightKeyedLoader<IconResult<V>>(
        dispatcher = ioDispatcher,
        maxConcurrency = maxConcurrency,
        maxPrewarmConcurrency = if (isLowRam) 1 else (maxConcurrency / 2).coerceAtLeast(1),
        maxPendingPrewarm = if (isLowRam) 24 else 64
    )

    private val prewarmLock = Any()
    private var prewarmJob: Job? = null
    @Volatile
    private var isClosed: Boolean = false

    private val diskWriteScope: CoroutineScope? = if (diskWriteDispatcher != null && diskStore != null) {
        CoroutineScope(SupervisorJob() + diskWriteDispatcher)
    } else {
        null
    }
    private val diskWriteChannel: Channel<PendingDiskWrite>? = if (diskWriteScope != null) {
        Channel(
            capacity = if (isLowRam) 24 else 64,
            onUndeliveredElement = { it.discardOnce() }
        )
    } else {
        null
    }

    init {
        val scope = diskWriteScope
        val channel = diskWriteChannel
        if (scope != null && channel != null && diskStore != null) {
            scope.launch {
                for (task in channel) {
                    try {
                        if (!isClosed && generations.currentGeneration(task.packageName) == task.pkgGen) {
                            val bytes = runCatching { task.encode() }.getOrNull()
                            if (bytes != null && !isClosed && generations.currentGeneration(task.packageName) == task.pkgGen) {
                                diskStore.put(task.key, bytes)
                            }
                        }
                    } finally {
                        task.discardOnce()
                    }
                }
            }
        }
    }

    private val prewarmCeilingKb: Int =
        if (isLowRam) (cacheSizeKb * 60) / 100 else (cacheSizeKb * 75) / 100

    fun cacheSizeKb(): Int = cache.size()

    fun isThemeIndependent(componentKey: String): Boolean =
        appearanceProfiles[componentKey] == IconAppearanceProfile.THEME_INDEPENDENT

    fun metricsSnapshot(): IconMetricsSnapshot = metrics.snapshot()

    fun observeAllRevisions(): StateFlow<IconRevisionsSnapshot> = generations.allRevisions

    fun currentRevision(packageName: String): Long = generations.currentRevision(packageName)

    fun observeRevision(packageName: String): Flow<Long> = generations.observeRevision(packageName)

    fun currentPackagesRevision(packageNames: Collection<String>): Long =
        generations.currentPackagesRevision(packageNames)

    fun observePackagesRevision(packageNames: Collection<String>): Flow<Long> =
        generations.observePackagesRevision(packageNames)

    private fun buildCooldownKey(params: IconRenderParams): String =
        "${params.componentKey}|${params.shape.name}|${params.useThemedIcons}|${params.sizePx}"

    private fun recordFailureCooldown(cooldownKey: String) {
        if (failureCooldownMs <= 0L) return
        if (failedCooldownUntilMs.size >= 256) {
            val currentMs = nowMs()
            failedCooldownUntilMs.entries.removeIf { it.value <= currentMs }
            if (failedCooldownUntilMs.size >= 256) {
                failedCooldownUntilMs.clear()
            }
        }
        failedCooldownUntilMs[cooldownKey] = nowMs() + failureCooldownMs
    }

    private fun buildCacheKey(params: IconRenderParams, profile: IconAppearanceProfile): IconCacheKey =
        IconCacheKey.create(
            componentKey = params.componentKey,
            shape = params.shape,
            useThemedIcons = params.useThemedIcons,
            themedBgColor = params.themedBgColor,
            themedFgColor = params.themedFgColor,
            legacyBgColor = params.legacyBgColor,
            sizePx = params.sizePx,
            appearanceProfile = profile,
            allowHighResBucket = allowHighResBucket
        )

    private fun buildInFlightKey(params: IconRenderParams, knownProfile: IconAppearanceProfile?): String {
        if (knownProfile != null) {
            return buildCacheKey(params, knownProfile).toString()
        }
        // Mientras no conocemos el perfil visual del componente, distinguimos todos los parámetros visuales
        val tBg = if (params.useThemedIcons) params.themedBgColor else 0
        val tFg = if (params.useThemedIcons) params.themedFgColor else 0
        return "${params.componentKey}|${params.shape.name}|unknown|${params.useThemedIcons}|$tBg|$tFg|${params.legacyBgColor}|${params.sizePx}"
    }

    private fun lookupCached(params: IconRenderParams, profile: IconAppearanceProfile?): CachedIconEntry<V>? =
        AdaptiveIconCache.lookupWithLargerBucketFallback(
            cache = cache,
            componentKey = params.componentKey,
            shape = params.shape,
            useThemedIcons = params.useThemedIcons,
            themedBgColor = params.themedBgColor,
            themedFgColor = params.themedFgColor,
            legacyBgColor = params.legacyBgColor,
            sizePx = params.sizePx,
            appearanceProfile = profile,
            allowHighResBucket = allowHighResBucket
        )

    fun getCached(
        componentKey: String,
        shape: IconShape,
        useThemedIcons: Boolean,
        themedBgColor: Int,
        themedFgColor: Int,
        legacyBgColor: Int,
        sizePx: Int = 192
    ): V? {
        if (isClosed) return null
        val params = IconRenderParams(componentKey, shape, useThemedIcons, themedBgColor, themedFgColor, legacyBgColor, sizePx)
        val hit = lookupCached(params, appearanceProfiles[componentKey])
        if (hit != null) {
            metrics.cacheHits.incrementAndGet()
            return hit.value
        }
        return null
    }

    suspend fun loadIconResult(
        componentKey: String,
        shape: IconShape,
        useThemedIcons: Boolean,
        themedBgColor: Int,
        themedFgColor: Int,
        legacyBgColor: Int,
        sizePx: Int = 192,
        priority: IconLoadPriority = IconLoadPriority.VISIBLE_HOME
    ): IconResult<V> {
        val bucketPx = AdaptiveIconCache.quantizeSizePx(sizePx, allowHighResBucket)
        val params = IconRenderParams(componentKey, shape, useThemedIcons, themedBgColor, themedFgColor, legacyBgColor, bucketPx)
        getCached(componentKey, shape, useThemedIcons, themedBgColor, themedFgColor, legacyBgColor, bucketPx)?.let {
            return IconResult.Loaded(it)
        }

        if (isClosed) return IconResult.Failed(CancellationException("AdaptiveIconCache cerrado"))
        val cooldownKey = buildCooldownKey(params)
        val cooldownUntil = failedCooldownUntilMs[cooldownKey]
        if (cooldownUntil != null) {
            val remaining = cooldownUntil - nowMs()
            if (remaining > 0L) {
                return IconResult.Failed(
                    cause = IconLoadCooldownException(componentKey, remaining),
                    retryAfterMs = remaining
                )
            } else {
                failedCooldownUntilMs.remove(cooldownKey, cooldownUntil)
            }
        }
        if (priority != IconLoadPriority.PREWARM) {
            metrics.cacheMisses.incrementAndGet()
        }

        val pkg = componentKey.substringBefore('/')
        var attempt = 0
        while (attempt < MAX_STALE_RETRIES) {
            currentCoroutineContext().ensureActive()
            val pkgGen = generations.currentGeneration(pkg)
            val knownProfile = appearanceProfiles[componentKey]
            val themedSensitive = useThemedIcons && knownProfile != IconAppearanceProfile.THEME_INDEPENDENT
            val legacySensitive = knownProfile == null || knownProfile == IconAppearanceProfile.LEGACY_USES_BG_FALLBACK
            val capturedThemedGen = if (themedSensitive) generations.currentThemedGeneration() else 0L
            val capturedPaletteGen = if (legacySensitive) generations.currentPaletteGeneration() else 0L
            val requestKey = buildInFlightKey(params, knownProfile)

            val result = try {
                loader.getOrLoad(
                    key = requestKey,
                    generation = pkgGen,
                    themedGeneration = capturedThemedGen,
                    paletteGeneration = capturedPaletteGen,
                    packageName = pkg,
                    priority = priority,
                    themedSensitive = themedSensitive,
                    legacySensitive = legacySensitive,
                    onDeduplicated = { metrics.inFlightDeduplicated.incrementAndGet() },
                    onQueueWaitNs = { waitNs -> metrics.totalQueueWaitTimeNs.addAndGet(waitNs) }
                ) {
                    lookupCached(params, appearanceProfiles[componentKey])?.let {
                        return@getOrLoad IconResult.Loaded(it.value)
                    }

                    val decoder = decodeFromDisk
                    val diskKeyForRead = diskKeyProvider?.invoke(params, appearanceProfiles[componentKey])
                    if (diskStore != null && decoder != null && diskKeyForRead != null) {
                        val diskBytes = diskStore.get(diskKeyForRead)
                        if (diskBytes != null) {
                            val decoded = runCatching { decoder.invoke(diskBytes) }.getOrNull()
                            if (decoded != null) {
                                val resolvedProfile = appearanceProfiles[componentKey]
                                    ?: IconAppearanceProfile.THEME_INDEPENDENT
                                val estSizeKb = ((params.sizePx * params.sizePx * 4) / 1024).coerceAtLeast(1)
                                cache.put(
                                    buildCacheKey(params, resolvedProfile),
                                    CachedIconEntry(decoded, estSizeKb)
                                )
                                return@getOrLoad IconResult.Loaded(decoded)
                            }
                        }
                    }

                    val startNs = System.nanoTime()
                    val rendered = try {
                        renderFn(params)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        metrics.rendersFailed.incrementAndGet()
                        recordFailureCooldown(cooldownKey)
                        return@getOrLoad IconResult.Failed(cause = e, retryAfterMs = failureCooldownMs)
                    } finally {
                        metrics.totalRenderTimeNs.addAndGet((System.nanoTime() - startNs).coerceAtLeast(0L))
                    }
                    metrics.rendersCompleted.incrementAndGet()

                    val pkgValid = !isClosed && generations.currentGeneration(pkg) == pkgGen
                    val themeValid = rendered.profile != IconAppearanceProfile.MONOCHROME_SUPPORTED ||
                        !useThemedIcons ||
                        generations.currentThemedGeneration() == capturedThemedGen
                    val paletteValid = rendered.profile != IconAppearanceProfile.LEGACY_USES_BG_FALLBACK ||
                        generations.currentPaletteGeneration() == capturedPaletteGen

                    if (!pkgValid) {
                        rendered.onDiscardDiskWrite?.invoke()
                        return@getOrLoad IconResult.Stale
                    }
                    if (rendered.isFallback) {
                        // Ojo al piojo: si falló el drawable y dibujamos glifo fallback, no envenenamos el caché ni el perfil
                        rendered.onDiscardDiskWrite?.invoke()
                        recordFailureCooldown(cooldownKey)
                        return@getOrLoad IconResult.Fallback(rendered.value)
                    }
                    appearanceProfiles[componentKey] = rendered.profile
                    if (themeValid && paletteValid) {
                        cache.put(buildCacheKey(params, rendered.profile), CachedIconEntry(rendered.value, rendered.sizeKb))
                        val encoder = encodeForDisk
                        val diskKeyForWrite = diskKeyProvider?.invoke(params, rendered.profile)
                        if (diskStore != null && diskKeyForWrite != null) {
                            val asyncChannel = diskWriteChannel
                            val pendingEncode: (() -> ByteArray?)? = rendered.encodeForDiskAsync
                                ?: rendered.diskBytes?.let { cached -> { cached } }
                                ?: encoder?.let { enc -> { enc.invoke(rendered.value) } }
                            if (pendingEncode != null) {
                                if (asyncChannel != null) {
                                    val task = PendingDiskWrite(
                                        packageName = pkg,
                                        pkgGen = pkgGen,
                                        key = diskKeyForWrite,
                                        encode = pendingEncode,
                                        onDiscard = rendered.onDiscardDiskWrite
                                    )
                                    val sent = asyncChannel.trySend(task).isSuccess
                                    if (!sent) {
                                        task.discardOnce()
                                    }
                                } else {
                                    try {
                                        val bytes = runCatching { pendingEncode() }.getOrNull()
                                        if (bytes != null) {
                                            diskStore.put(diskKeyForWrite, bytes)
                                        }
                                    } finally {
                                        rendered.onDiscardDiskWrite?.invoke()
                                    }
                                }
                            } else {
                                rendered.onDiscardDiskWrite?.invoke()
                            }
                        } else {
                            rendered.onDiscardDiskWrite?.invoke()
                        }
                        IconResult.Loaded(rendered.value)
                    } else {
                        rendered.onDiscardDiskWrite?.invoke()
                        IconResult.Stale
                    }
                }
            } catch (e: CancellationException) {
                currentCoroutineContext().ensureActive()
                if (!isClosed && e !is PrewarmQueueFullException) {
                    IconResult.Stale
                } else {
                    throw e
                }
            }

            if (result !is IconResult.Stale) {
                return result
            }
            attempt++
        }
        return IconResult.Stale
    }

    suspend fun loadIcon(
        componentKey: String,
        shape: IconShape,
        useThemedIcons: Boolean,
        themedBgColor: Int,
        themedFgColor: Int,
        legacyBgColor: Int,
        sizePx: Int = 192,
        priority: IconLoadPriority = IconLoadPriority.VISIBLE_HOME
    ): V {
        return when (val result = loadIconResult(
            componentKey = componentKey,
            shape = shape,
            useThemedIcons = useThemedIcons,
            themedBgColor = themedBgColor,
            themedFgColor = themedFgColor,
            legacyBgColor = legacyBgColor,
            sizePx = sizePx,
            priority = priority
        )) {
            is IconResult.Loaded -> result.value
            is IconResult.Fallback -> result.value
            is IconResult.Failed -> throw (result.cause ?: IconLoadCooldownException(componentKey, result.retryAfterMs ?: failureCooldownMs))
            is IconResult.Stale -> throw CancellationException("Ícono obsoleto durante el render")
        }
    }

    private companion object {
        const val MAX_STALE_RETRIES = 5
    }

    fun prewarmIcons(
        scope: CoroutineScope,
        componentKeys: List<String>,
        shape: IconShape,
        useThemedIcons: Boolean,
        themedBgColor: Int,
        themedFgColor: Int,
        legacyBgColor: Int,
        sizePx: Int
    ): Job = prewarmIconsWithSizes(
        scope = scope,
        items = componentKeys.map { it to sizePx },
        shape = shape,
        useThemedIcons = useThemedIcons,
        themedBgColor = themedBgColor,
        themedFgColor = themedFgColor,
        legacyBgColor = legacyBgColor
    )

    fun prewarmIconsWithSizes(
        scope: CoroutineScope,
        items: List<Pair<String, Int>>,
        shape: IconShape,
        useThemedIcons: Boolean,
        themedBgColor: Int,
        themedFgColor: Int,
        legacyBgColor: Int
    ): Job {
        synchronized(prewarmLock) {
            prewarmJob?.cancel()
            if (isClosed || items.isEmpty()) {
                val empty = Job().apply { complete() }
                prewarmJob = empty
                return empty
            }
            val workerCount = if (isLowRam) 1 else 2
            val cursor = AtomicInteger(0)
            // Acotamos la reserva de presupuesto a esta corrida para que cancelaciones previas no generen falsos rechazos
            val runBudgetLock = Any()
            var runReservedKb = 0

            val job = scope.launch(Dispatchers.Default) {
                val workers = (0 until workerCount).map {
                    launch {
                        while (isActive && !isClosed) {
                            val idx = cursor.getAndIncrement()
                            if (idx >= items.size) break
                            val (key, rawSizePx) = items[idx]
                            val bucketPx = AdaptiveIconCache.quantizeSizePx(rawSizePx, allowHighResBucket)
                            val estimatedEntryKb = ((bucketPx * bucketPx * 4) / 1024).coerceAtLeast(1)
                            val itemParams = IconRenderParams(
                                key, shape, useThemedIcons, themedBgColor, themedFgColor, legacyBgColor, bucketPx
                            )
                            if (lookupCached(itemParams, appearanceProfiles[key]) != null) continue

                            val reserved = synchronized(runBudgetLock) {
                                if (cache.size() + runReservedKb + estimatedEntryKb > prewarmCeilingKb) {
                                    false
                                } else {
                                    runReservedKb += estimatedEntryKb
                                    true
                                }
                            }
                            if (!reserved) {
                                metrics.prewarmSkippedBudget.incrementAndGet()
                                break
                            }

                            try {
                                loadIcon(
                                    componentKey = key,
                                    shape = shape,
                                    useThemedIcons = useThemedIcons,
                                    themedBgColor = themedBgColor,
                                    themedFgColor = themedFgColor,
                                    legacyBgColor = legacyBgColor,
                                    sizePx = bucketPx,
                                    priority = IconLoadPriority.PREWARM
                                )
                                metrics.prewarmCompleted.incrementAndGet()
                            } catch (_: PrewarmQueueFullException) {
                                // Cola llena: cedemos sin abortar el resto
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                // Ignorar íconos huérfanos o errores aislados
                            } finally {
                                synchronized(runBudgetLock) {
                                    runReservedKb = (runReservedKb - estimatedEntryKb).coerceAtLeast(0)
                                }
                            }
                        }
                    }
                }
                workers.forEach { it.join() }
            }
            prewarmJob = job
            return job
        }
    }

    fun invalidatePackage(packageName: String) {
        if (packageName.isBlank()) return
        invalidatePackages(setOf(packageName))
    }

    fun prunePackages(packageNames: Collection<String>) {
        val pkgSet = packageNames.asSequence()
            .filter { it.isNotBlank() }
            .toCollection(LinkedHashSet())
        if (pkgSet.isEmpty()) return
        generations.prunePackages(pkgSet)
        appearanceProfiles.keys.removeIf { key ->
            pkgSet.any { pkg -> AdaptiveIconCache.matchesPackagePrefix(key, pkg) }
        }
        failedCooldownUntilMs.keys.removeIf { key ->
            pkgSet.any { pkg -> AdaptiveIconCache.matchesPackagePrefix(key, pkg) }
        }
        for (key in cache.snapshotKeys()) {
            if (key.packageName in pkgSet) {
                cache.remove(key)
            }
        }
    }

    fun invalidatePackages(packageNames: Collection<String>) {
        val pkgSet = packageNames.asSequence()
            .filter { it.isNotBlank() }
            .toCollection(LinkedHashSet())
        if (pkgSet.isEmpty()) return
        generations.invalidatePackages(pkgSet)
        appearanceProfiles.keys.removeIf { key ->
            pkgSet.any { pkg -> AdaptiveIconCache.matchesPackagePrefix(key, pkg) }
        }
        failedCooldownUntilMs.keys.removeIf { key ->
            pkgSet.any { pkg -> AdaptiveIconCache.matchesPackagePrefix(key, pkg) }
        }
        for (key in cache.snapshotKeys()) {
            if (key.packageName in pkgSet) {
                cache.remove(key)
            }
        }
        loader.cancelMatching { it.packageName in pkgSet }
        diskStore?.invalidatePackages(pkgSet)
        metrics.invalidations.addAndGet(pkgSet.size.toLong())
    }

    /**
     * Invalida íconos monocromáticos cacheados y tareas en vuelo sensibles al tema (incluyendo íconos aún desconocidos).
     * No toca packageGenerations para no invalidar actividades hermanas del mismo APK.
     */
    fun invalidateThemedIcons() {
        generations.invalidateThemed()
        var affectedCount = 0L
        for (profile in appearanceProfiles.values) {
            if (profile == IconAppearanceProfile.MONOCHROME_SUPPORTED) {
                affectedCount++
            }
        }
        for (key in cache.snapshotKeys()) {
            if (key.appearanceProfile == IconAppearanceProfile.MONOCHROME_SUPPORTED && key.useThemedIcons) {
                cache.remove(key)
            }
        }
        val cancelled = loader.cancelMatching { it.themedSensitive }
        val total = maxOf(affectedCount, cancelled.size.toLong())
        if (total > 0L) {
            metrics.invalidations.addAndGet(total)
        }
    }

    fun invalidateThemeAndLegacyIcons() {
        generations.invalidateThemed()
        generations.invalidatePalette()
        var affectedCount = 0L
        for (profile in appearanceProfiles.values) {
            if (profile == IconAppearanceProfile.MONOCHROME_SUPPORTED ||
                profile == IconAppearanceProfile.LEGACY_USES_BG_FALLBACK
            ) {
                affectedCount++
            }
        }
        for (key in cache.snapshotKeys()) {
            if ((key.appearanceProfile == IconAppearanceProfile.MONOCHROME_SUPPORTED && key.useThemedIcons) ||
                key.appearanceProfile == IconAppearanceProfile.LEGACY_USES_BG_FALLBACK
            ) {
                cache.remove(key)
            }
        }
        val cancelled = loader.cancelMatching { it.themedSensitive || it.legacySensitive }
        val total = maxOf(affectedCount, cancelled.size.toLong())
        if (total > 0L) {
            metrics.invalidations.addAndGet(total)
        }
    }

    fun clear() {
        synchronized(prewarmLock) {
            prewarmJob?.cancel()
            prewarmJob = null
        }
        generations.invalidateAll()
        generations.clear()
        appearanceProfiles.clear()
        failedCooldownUntilMs.clear()
        cache.evictAll()
        diskStore?.clear()
        loader.cancelAll()
        onEvictAuxiliaryCaches()
        metrics.invalidations.incrementAndGet()
    }

    fun onTrimMemory(level: Int) {
        val action = resolveTrimAction(level)
        if (action == TrimAction.TRIM_GENTLE || action == TrimAction.EVICT_ALL) {
            synchronized(prewarmLock) {
                prewarmJob?.cancel()
                prewarmJob = null
            }
            loader.cancelPrewarm()
        }
        cache.onTrimMemory(level)
        if (action == TrimAction.EVICT_ALL) {
            onEvictAuxiliaryCaches()
        }
    }

    fun close() {
        isClosed = true
        diskWriteChannel?.close()
        diskWriteScope?.cancel()
        synchronized(prewarmLock) {
            prewarmJob?.cancel()
            prewarmJob = null
        }
        generations.invalidateAll()
        generations.clear()
        loader.close()
        appearanceProfiles.clear()
        failedCooldownUntilMs.clear()
        cache.evictAll()
        onEvictAuxiliaryCaches()
    }
}
