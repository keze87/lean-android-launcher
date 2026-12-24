/**
 * Qué hace: Pruebas TDD para validar la separación de capas de la Fase 3 (pureza de domain/,
 * inversión de dependencias fuera de ui/, baseline-prof.txt actualizado y retorno de Job en flushPendingSaveAsync).
 * Cómo se usa: Ejecutar con ./gradlew testDebugUnitTest --tests "*Phase3ArchitectureTest".
 */
package ar.carpincho.launcher

import android.content.pm.ActivityInfo
import ar.carpincho.launcher.data.persistence.StateStore
import ar.carpincho.launcher.data.wallhaven.WallpaperDecodeSize
import ar.carpincho.launcher.data.wallhaven.wallpaperDecodeSize
import ar.carpincho.launcher.domain.model.LauncherPersistedState
import ar.carpincho.launcher.domain.model.ScreenOrientationMode
import ar.carpincho.launcher.state.LauncherStateManager
import ar.carpincho.launcher.ui.toActivityInfoOrientation
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class Phase3ArchitectureTest {

    private fun resolveProjectFile(relativePath: String): File =
        File(relativePath).takeIf { it.isFile } ?: File("app/$relativePath")

    @Test
    fun `domain ThemeModels no importa ActivityInfo y el mapper vive en ui`() {
        val themeModels = resolveProjectFile("src/main/java/ar/carpincho/launcher/domain/model/ThemeModels.kt")
        assertTrue(themeModels.isFile)
        assertFalse(
            "domain/model/ThemeModels.kt no debe acoplarse a ActivityInfo",
            themeModels.readText().contains("android.content.pm.ActivityInfo")
        )
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, ScreenOrientationMode.SYSTEM.toActivityInfoOrientation())
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT, ScreenOrientationMode.PORTRAIT.toActivityInfoOrientation())
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, ScreenOrientationMode.LANDSCAPE.toActivityInfoOrientation())
    }

    @Test
    fun `AppContainer WallpaperController y WorkspaceMutator no importan estado ni paleta desde ui`() {
        val forbidden = listOf(
            "ar.carpincho.launcher.ui.home.LauncherStateManager",
            "ar.carpincho.launcher.ui.home.StateMutation",
            "ar.carpincho.launcher.ui.home.AddAppOutcome",
            "ar.carpincho.launcher.ui.home.PendingWallpaperSave",
            "ar.carpincho.launcher.ui.home.wallpaperDecodeSize",
            "ar.carpincho.launcher.ui.home.buildWallpaperDecodeRequest",
            "ar.carpincho.launcher.ui.theme.WallpaperPalette"
        )
        val targets = listOf(
            "src/main/java/ar/carpincho/launcher/AppContainer.kt",
            "src/main/java/ar/carpincho/launcher/WallpaperController.kt",
            "src/main/java/ar/carpincho/launcher/WorkspaceMutator.kt"
        )
        for (path in targets) {
            val content = resolveProjectFile(path).readText()
            for (imp in forbidden) {
                assertFalse("$path no debe importar $imp", content.contains(imp))
            }
        }
    }

    @Test
    fun `baseline-prof apunta al nuevo paquete de LauncherStateManager`() {
        val prof = resolveProjectFile("src/main/baseline-prof.txt").readText()
        assertTrue(prof.contains("Lar/carpincho/launcher/state/LauncherStateManager;->markLoaded"))
        assertFalse(prof.contains("Lar/carpincho/launcher/ui/home/LauncherStateManager;"))
    }

    @Test
    fun `wallpaperDecodeSize vive en data wallhaven`() {
        val size: WallpaperDecodeSize = wallpaperDecodeSize(screenW = 1080, screenH = 2400, pageCount = 2, tilt = false)
        assertTrue(size.width >= 1080 && size.height >= 480)
    }

    @Test
    fun `flushPendingSaveAsync devuelve null si no hay cambios y Job si hay cambios pendientes`() = runTest {
        var savedCount = 0
        val fakeStore = object : StateStore {
            override suspend fun load(): LauncherPersistedState = LauncherPersistedState()
            override suspend fun save(state: LauncherPersistedState): Boolean {
                savedCount++
                return true
            }
        }
        val manager = LauncherStateManager(
            store = fakeStore,
            scope = backgroundScope,
            onStartWeatherLoop = {}
        )
        manager.markLoaded(LauncherPersistedState())
        assertNull("Sin cambios pendientes no debe crear job", manager.flushPendingSaveAsync(this))

        manager.updateState { it.copy(cyclicPages = !it.cyclicPages) }
        val flushJob = manager.flushPendingSaveAsync(this)
        assertNotNull("Con cambios pendientes debe devolver el Job de flush", flushJob)
        flushJob!!.join()
        assertEquals(1, savedCount)
    }
}
