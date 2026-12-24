/**
 * Qué hace: Pruebas TDD para WallhavenSyncCoordinator (caché fresco, expirado, error, cancelación y requests solapados) (Ítem C).
 * Cómo se usa: Ejecutar con ./gradlew testDebugUnitTest.
 */
package ar.carpincho.launcher

import ar.carpincho.launcher.data.wallhaven.CachedWallhavenEntry
import ar.carpincho.launcher.data.wallhaven.WallhavenApi
import ar.carpincho.launcher.data.wallhaven.WallhavenCache
import ar.carpincho.launcher.data.wallhaven.WallhavenSyncCoordinator
import ar.carpincho.launcher.domain.model.WallhavenFilter
import ar.carpincho.launcher.domain.model.WallpaperItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WallhavenSyncCoordinatorTest {

    private fun sampleResponseJson(id: String, seed: String = "abc123", page: Int = 1, lastPage: Int = 3): String = """
        {
          "data": [
            {
              "id": "$id",
              "path": "https://w.wallhaven.cc/full/aa/wallhaven-$id.jpg",
              "thumbs": { "large": "https://th.wallhaven.cc/lg/aa/$id.jpg" },
              "dimension_x": 1920,
              "dimension_y": 1080,
              "ratio": "1.78",
              "category": "general",
              "file_size": 102400
            }
          ],
          "meta": {
            "current_page": $page,
            "last_page": $lastPage,
            "total": 10,
            "seed": "$seed"
          }
        }
    """.trimIndent()

    @Test
    fun `cache fresco retorna temprano y limpia estado loading previo sin llamar a la red`() = runTest {
        val filter = WallhavenFilter(query = "nature").normalized()
        val key = WallhavenApi.buildCacheQueryKey(filter)
        val now = 1_000_000L
        var networkCalls = 0
        val networkGate = CompletableDeferred<WallhavenApi.RawResult>()
        val loadedBatches = mutableListOf<List<WallpaperItem>>()

        var currentCache: CachedWallhavenEntry? = null
        val coordinator = WallhavenSyncCoordinator(
            scope = backgroundScope,
            readCache = { currentCache },
            writeCache = { qk, raw, nextPage, seed ->
                currentCache = CachedWallhavenEntry(qk, raw, nextPage, now, seed)
            },
            fetchRaw = {
                networkCalls++
                networkGate.await()
            },
            computeDispatcher = StandardTestDispatcher(testScheduler),
            nowMs = { now },
            onWallpapersLoaded = { items, _, _ -> loadedBatches += items }
        )

        // Arranca un sync forzado que deja loading = true
        coordinator.sync(filter, forceNetwork = true)
        runCurrent()
        assertTrue(coordinator.loading.value)
        assertEquals(1, networkCalls)

        // Ahora tenemos caché fresco y lanzamos sync(forceNetwork = false)
        currentCache = CachedWallhavenEntry(
            queryKey = key,
            rawJson = sampleResponseJson("fresh1"),
            nextPage = 2,
            fetchedAtMs = now - 10_000L,
            seed = ""
        )
        coordinator.sync(filter, forceNetwork = false)
        runCurrent()

        assertFalse("Early return por caché fresco debe limpiar loading", coordinator.loading.value)
        assertEquals(1, networkCalls)
        assertEquals(listOf("fresh1"), loadedBatches.last().map { it.id })
        assertTrue(coordinator.pageMeta.value.fromCache)
    }

    @Test
    fun `cache expirado rota a nextPage preservando seed y actualiza cache`() = runTest {
        val filter = WallhavenFilter(query = "forest", sorting = "random", page = 1).normalized()
        val key = WallhavenApi.buildCacheQueryKey(filter)
        val now = 10_000_000L
        val requestedFilters = mutableListOf<WallhavenFilter>()
        var savedNextPage = 0
        var savedSeed = ""

        val expired = CachedWallhavenEntry(
            queryKey = key,
            rawJson = sampleResponseJson("old1", seed = "seedXYZ", page = 1, lastPage = 5),
            nextPage = 2,
            fetchedAtMs = now - WallhavenCache.DEFAULT_TTL_MS - 5_000L,
            seed = "seedXYZ"
        )

        val coordinator = WallhavenSyncCoordinator(
            scope = backgroundScope,
            readCache = { expired },
            writeCache = { _, _, nextPage, seed ->
                savedNextPage = nextPage
                savedSeed = seed
            },
            fetchRaw = { f ->
                requestedFilters += f
                WallhavenApi.RawResult.Ok(sampleResponseJson("new2", seed = "seedXYZ", page = 2, lastPage = 5))
            },
            computeDispatcher = StandardTestDispatcher(testScheduler),
            nowMs = { now },
            onWallpapersLoaded = { _, _, _ -> }
        )

        coordinator.sync(filter, forceNetwork = false)
        runCurrent()

        assertFalse(coordinator.loading.value)
        assertEquals(1, requestedFilters.size)
        assertEquals(2, requestedFilters.first().page)
        assertEquals("seedXYZ", requestedFilters.first().seed)
        assertEquals(3, savedNextPage)
        assertEquals("seedXYZ", savedSeed)
        assertFalse(coordinator.pageMeta.value.fromCache)
    }

    @Test
    fun `error de red o parseo limpia loading y expone mensaje de estado`() = runTest {
        val filter = WallhavenFilter(query = "mountains").normalized()
        val coordinator = WallhavenSyncCoordinator(
            scope = backgroundScope,
            readCache = { null },
            writeCache = { _, _, _, _ -> },
            fetchRaw = { WallhavenApi.RawResult.Error("Sin conexión", retryable = true) },
            onWallpapersLoaded = { _, _, _ -> }
        )

        coordinator.sync(filter, forceNetwork = true)
        runCurrent()

        assertFalse(coordinator.loading.value)
        assertEquals("Sin conexión", coordinator.status.value)
    }

    @Test
    fun `cancelacion limpia loading y propaga CancellationException`() = runTest {
        val filter = WallhavenFilter(query = "ocean").normalized()
        val gate = CompletableDeferred<WallhavenApi.RawResult>()
        var caughtCancellation = false

        val coordinator = WallhavenSyncCoordinator(
            scope = backgroundScope,
            readCache = { null },
            writeCache = { _, _, _, _ -> },
            fetchRaw = {
                try {
                    gate.await()
                } catch (e: CancellationException) {
                    caughtCancellation = true
                    throw e
                }
            },
            onWallpapersLoaded = { _, _, _ -> }
        )

        val job = coordinator.sync(filter, forceNetwork = true)
        runCurrent()
        assertTrue(coordinator.loading.value)

        job.cancel()
        runCurrent()

        assertTrue("CancellationException debe propagarse, no tragarse", caughtCancellation)
        assertFalse("Cancelación debe limpiar loading", coordinator.loading.value)
        assertNull(coordinator.status.value)
    }

    @Test
    fun `requests solapados no permiten que el request viejo cancelado apague loading del nuevo`() = runTest {
        val filter = WallhavenFilter(query = "sky").normalized()
        val gate1 = CompletableDeferred<WallhavenApi.RawResult>()
        val gate2 = CompletableDeferred<WallhavenApi.RawResult>()
        var callIndex = 0
        val loadedIds = mutableListOf<String>()

        val coordinator = WallhavenSyncCoordinator(
            scope = backgroundScope,
            readCache = { null },
            writeCache = { _, _, _, _ -> },
            fetchRaw = {
                callIndex++
                if (callIndex == 1) gate1.await() else gate2.await()
            },
            computeDispatcher = StandardTestDispatcher(testScheduler),
            onWallpapersLoaded = { items, _, _ -> loadedIds += items.map { it.id } }
        )

        coordinator.sync(filter, forceNetwork = true)
        runCurrent()
        assertTrue(coordinator.loading.value)

        // Segundo request reemplaza al primero
        coordinator.sync(filter.copy(query = "stars"), forceNetwork = true)
        runCurrent()
        assertTrue("El segundo request sigue cargando", coordinator.loading.value)

        // Termina el segundo request
        gate2.complete(WallhavenApi.RawResult.Ok(sampleResponseJson("second")))
        runCurrent()

        assertFalse(coordinator.loading.value)
        assertEquals(listOf("second"), loadedIds)
    }
}
