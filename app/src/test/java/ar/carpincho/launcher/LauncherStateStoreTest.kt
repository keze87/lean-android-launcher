/**
 * Qué hace: Pruebas TDD para LauncherStateStore (recuperación de backup ante primario corrupto, ambos corruptos y archivo vacío).
 * Cómo se usa: Ejecutar con ./gradlew testDebugUnitTest.
 */
package ar.carpincho.launcher

import ar.carpincho.launcher.data.persistence.LauncherStateSerializer
import ar.carpincho.launcher.data.persistence.LauncherStateStore
import ar.carpincho.launcher.domain.model.DockItem
import ar.carpincho.launcher.domain.model.GridItem
import ar.carpincho.launcher.domain.model.HomePageModel
import ar.carpincho.launcher.domain.model.LauncherPersistedState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LauncherStateStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun sampleState(dockPkg: String): LauncherPersistedState = LauncherPersistedState(
        pages = listOf(
            HomePageModel(
                id = "page-custom",
                items = listOf(GridItem.AppItem("a1", "$dockPkg.page/.Main", "$dockPkg.page", 0, 0))
            )
        ),
        dockItems = listOf(DockItem.DockApp("d1", "$dockPkg/.Main", dockPkg))
    )

    @Test
    fun `primario corrupto con backup valido recupera el backup y no lo pisa al guardar`() = runBlocking {
        val dir = tempFolder.newFolder("store1")
        val primary = File(dir, "launcher_state.json")
        val backup = File(dir, "launcher_state.json.bak")
        val good = sampleState("com.good.app")

        primary.writeText("{corrupt json!!!", Charsets.UTF_8)
        backup.writeText(LauncherStateSerializer.toJson(good), Charsets.UTF_8)

        val store = LauncherStateStore(filesDir = dir, legacyLoader = { null })
        val loaded = store.load()
        assertEquals(good, loaded)

        // Al volver a guardar no debe haber copiado el primario corrupto al .bak
        store.save(loaded)
        val backupAfter = LauncherStateSerializer.fromJsonOrNull(backup.readText(Charsets.UTF_8))
        assertEquals(good, backupAfter)
    }

    @Test
    fun `primario y backup corruptos devuelven default seguro`() = runBlocking {
        val dir = tempFolder.newFolder("store2")
        File(dir, "launcher_state.json").writeText("{bad", Charsets.UTF_8)
        File(dir, "launcher_state.json.bak").writeText("{also bad", Charsets.UTF_8)

        val store = LauncherStateStore(filesDir = dir, legacyLoader = { null })
        val loaded = store.load()
        assertTrue(loaded.pages.isNotEmpty())
        assertTrue(loaded.pages.first().items.any { it is GridItem.WeatherClockWidgetItem })
    }

    @Test
    fun `primario vacio recupera backup valido`() = runBlocking {
        val dir = tempFolder.newFolder("store3")
        val good = sampleState("com.backup.app")
        File(dir, "launcher_state.json").writeText("", Charsets.UTF_8)
        File(dir, "launcher_state.json.bak").writeText(LauncherStateSerializer.toJson(good), Charsets.UTF_8)

        val store = LauncherStateStore(filesDir = dir, legacyLoader = { null })
        val loaded = store.load()
        assertEquals(good, loaded)
    }

    @Test
    fun `load y save sincronizan flag rapido de useSystemWallpaper para el primer frame`() = runBlocking {
        val dir = tempFolder.newFolder("store4")
        val synced = mutableListOf<Boolean>()
        val store = LauncherStateStore(
            filesDir = dir,
            legacyLoader = { null },
            onUseSystemWallpaperSynced = { synced += it }
        )
        store.load()
        val savedOk = store.save(
            sampleState("com.a").copy(
                wallpaperConfig = ar.carpincho.launcher.domain.model.WallpaperConfig(useSystemWallpaper = true)
            )
        )
        assertTrue(savedOk)
        assertEquals(listOf(false, true), synced)
    }

    @Test
    fun `G rotacion de backup guarda el estado previo en bak y limpia archivos temporales`() = runBlocking {
        val dir = tempFolder.newFolder("store5")
        val store = LauncherStateStore(filesDir = dir, legacyLoader = { null })
        val first = sampleState("com.first")
        val second = sampleState("com.second")

        assertTrue(store.save(first))
        assertTrue(store.save(second))

        val loadedPrimary = store.load()
        assertEquals(second, loadedPrimary)

        val backup = File(dir, "launcher_state.json.bak")
        val loadedBackup = LauncherStateSerializer.fromJsonOrNull(backup.readText(Charsets.UTF_8))
        assertEquals(first, loadedBackup)
        org.junit.Assert.assertFalse(File(dir, "launcher_state.json.tmp").exists())
        org.junit.Assert.assertFalse(File(dir, "launcher_state.json.bak.tmp").exists())
    }

    @Test
    fun `G falla al guardar reporta false sin destruir primario ni backup validos ni disparar sync`() = runBlocking {
        val dir = tempFolder.newFolder("store6")
        val errors = mutableListOf<Throwable>()
        val synced = mutableListOf<Boolean>()
        val store = LauncherStateStore(
            filesDir = dir,
            legacyLoader = { null },
            onUseSystemWallpaperSynced = { synced += it },
            onSaveError = { errors += it }
        )

        val first = sampleState("com.first")
        val second = sampleState("com.second")
        assertTrue(store.save(first))
        assertTrue(store.save(second))
        val syncedCountBeforeFail = synced.size

        // Provocamos fallo de reemplazo atómico convirtiendo launcher_state.json en un directorio no vacío
        val primary = File(dir, "launcher_state.json")
        val primaryBackupCopy = primary.readText(Charsets.UTF_8)
        primary.delete()
        primary.mkdirs()
        File(primary, "blocker").writeText("keep", Charsets.UTF_8)

        val third = sampleState("com.third").copy(
            wallpaperConfig = ar.carpincho.launcher.domain.model.WallpaperConfig(useSystemWallpaper = true)
        )
        val ok = store.save(third)
        org.junit.Assert.assertFalse("Un fallo en disco debe reportar false", ok)
        assertTrue("Debe registrar el error de escritura", errors.isNotEmpty())
        assertEquals("No debe sincronizar boot mirror si falló el guardado", syncedCountBeforeFail, synced.size)

        // El backup válido (first) debe permanecer intacto y los temporales deben haberse limpiado
        val backupAfter = LauncherStateSerializer.fromJsonOrNull(File(dir, "launcher_state.json.bak").readText(Charsets.UTF_8))
        assertEquals(first, backupAfter)
        org.junit.Assert.assertFalse(File(dir, "launcher_state.json.tmp").exists())
        org.junit.Assert.assertFalse(File(dir, "launcher_state.json.bak.tmp").exists())
        assertTrue(primaryBackupCopy.isNotEmpty())
    }

    @Test
    fun `G migracion desde legacy loader persiste en disco al cargar cuando no hay primario ni backup`() = runBlocking {
        val dir = tempFolder.newFolder("store7")
        val legacy = sampleState("com.legacy.v1")
        val store = LauncherStateStore(filesDir = dir, legacyLoader = { legacy })

        val loaded = store.load()
        assertEquals(legacy, loaded)
        assertTrue(File(dir, "launcher_state.json").isFile)
    }

    @Test
    fun `save usa el ultimo JSON valido cacheado en memoria sin re-leer ni re-parsear el archivo en disco`() = runBlocking {
        val dir = tempFolder.newFolder("store8")
        val store = LauncherStateStore(filesDir = dir, legacyLoader = { null })
        val first = sampleState("com.cached.first")
        val second = sampleState("com.cached.second")

        assertTrue(store.save(first))
        // Re-instanciamos y cargamos para poblar la caché en memoria del último JSON válido
        val reloadedStore = LauncherStateStore(filesDir = dir, legacyLoader = { null })
        assertEquals(first, reloadedStore.load())

        // Corrompemos el primario externamente después de load(); save() debe rotar el JSON cacheado válido sin re-leer disco
        File(dir, "launcher_state.json").writeText("{corrupt external tamper", Charsets.UTF_8)
        assertTrue(reloadedStore.save(second))

        val backupState = LauncherStateSerializer.fromJsonOrNull(
            File(dir, "launcher_state.json.bak").readText(Charsets.UTF_8)
        )
        assertEquals(first, backupState)
    }
}
