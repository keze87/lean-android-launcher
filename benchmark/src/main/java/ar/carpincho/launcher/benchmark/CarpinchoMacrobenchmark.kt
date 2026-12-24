/**
 * Qué hace: Suite de Macrobenchmark en dispositivo real para arranque (cold/warm), scroll entre páginas y apertura/cierre de overlay buscador.
 * Cómo se usa: Ejecutar con ./gradlew :benchmark:connectedBenchmarkReleaseAndroidTest --offline (o variando modo de cristal en Ajustes: Completo / Reducido / Estándar).
 */
package ar.carpincho.launcher.benchmark

import android.content.ComponentName
import android.content.Intent
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@LargeTest
@RunWith(AndroidJUnit4::class)
class CarpinchoMacrobenchmark {

    @get:Rule
    val benchmarkRule = MacrobenchmarkRule()

    private val targetPackage: String
        get() = InstrumentationRegistry.getArguments()
            .getString("targetPackageName")
            ?.takeIf { it.isNotBlank() }
            ?: DEFAULT_TARGET_PACKAGE

    private val compilationMode: CompilationMode
        get() = when (
            InstrumentationRegistry.getArguments().getString("compilationMode")?.lowercase()
        ) {
            "none" -> CompilationMode.None()
            "full" -> CompilationMode.Full()
            else -> CompilationMode.Partial()
        }

    private fun buildLaunchIntent(): Intent = Intent(Intent.ACTION_MAIN).apply {
        addCategory(Intent.CATEGORY_LAUNCHER)
        component = ComponentName(targetPackage, MAIN_ACTIVITY_CLASS)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    @Test
    fun coldStartup() = benchmarkRule.measureRepeated(
        packageName = targetPackage,
        metrics = listOf(StartupTimingMetric()),
        compilationMode = compilationMode,
        iterations = 3,
        startupMode = StartupMode.COLD
    ) {
        pressHome()
        startActivityAndWait(buildLaunchIntent())
        check(device.wait(Until.hasObject(By.res(TAG_WORKSPACE_READY)), READY_TIMEOUT_MS)) {
            "El escritorio inicial ($TAG_WORKSPACE_READY) no quedó listo dentro del timeout"
        }
    }

    @Test
    fun warmStartup() = benchmarkRule.measureRepeated(
        packageName = targetPackage,
        metrics = listOf(StartupTimingMetric()),
        compilationMode = compilationMode,
        iterations = 3,
        startupMode = StartupMode.WARM
    ) {
        pressHome()
        startActivityAndWait(buildLaunchIntent())
        check(device.wait(Until.hasObject(By.res(TAG_WORKSPACE_READY)), READY_TIMEOUT_MS)) {
            "El escritorio inicial ($TAG_WORKSPACE_READY) no quedó listo dentro del timeout"
        }
    }

    @Test
    fun homePagerScroll() = benchmarkRule.measureRepeated(
        packageName = targetPackage,
        metrics = listOf(FrameTimingMetric()),
        compilationMode = compilationMode,
        iterations = 3,
        startupMode = StartupMode.WARM,
        setupBlock = {
            pressHome()
            startActivityAndWait(buildLaunchIntent())
            check(device.wait(Until.hasObject(By.res(TAG_WORKSPACE_READY)), READY_TIMEOUT_MS)) {
                "El escritorio inicial no quedó listo antes del scroll"
            }
            device.waitForIdle()
        }
    ) {
        val indicator = device.findObject(By.res(TAG_PAGE_INDICATOR))
        val initialDesc = indicator?.contentDescription
        val width = device.displayWidth
        val height = device.displayHeight
        val centerY = height / 2
        val startX = (width * 0.85f).toInt()
        val endX = (width * 0.15f).toInt()

        device.swipe(startX, centerY, endX, centerY, 18)
        device.waitForIdle()
        if (indicator != null && initialDesc != null) {
            val updatedDesc = device.findObject(By.res(TAG_PAGE_INDICATOR))?.contentDescription
            check(updatedDesc != initialDesc) {
                "El indicador de página no cambió tras deslizar ($initialDesc -> $updatedDesc)"
            }
        }
        device.swipe(endX, centerY, startX, centerY, 18)
        device.waitForIdle()
    }

    @Test
    fun homeSearchOverlayOpenAndClose() = benchmarkRule.measureRepeated(
        packageName = targetPackage,
        metrics = listOf(FrameTimingMetric()),
        compilationMode = compilationMode,
        iterations = 3,
        startupMode = StartupMode.WARM,
        setupBlock = {
            pressHome()
            startActivityAndWait(buildLaunchIntent())
            check(device.wait(Until.hasObject(By.res(TAG_WORKSPACE_READY)), READY_TIMEOUT_MS)) {
                "El escritorio inicial no quedó listo antes de abrir el buscador"
            }
            device.waitForIdle()
        }
    ) {
        val width = device.displayWidth
        val height = device.displayHeight
        val centerX = width / 2
        val fromY = (height * 0.72f).toInt()
        val toY = (height * 0.25f).toInt()

        device.swipe(centerX, fromY, centerX, toY, 14)
        check(device.wait(Until.hasObject(By.res(TAG_SEARCH_OVERLAY)), OVERLAY_TIMEOUT_MS)) {
            "No se abrió el overlay del buscador ($TAG_SEARCH_OVERLAY)"
        }
        val scrollable = device.wait(Until.findObject(By.scrollable(true)), 1_500L)
        scrollable?.fling(Direction.DOWN)
        device.waitForIdle()
        device.pressBack()
        check(device.wait(Until.gone(By.res(TAG_SEARCH_OVERLAY)), OVERLAY_TIMEOUT_MS)) {
            "El overlay del buscador no se cerró al presionar atrás"
        }
    }

    companion object {
        private const val DEFAULT_TARGET_PACKAGE = "ar.carpincho.launcher"
        private const val MAIN_ACTIVITY_CLASS = "ar.carpincho.launcher.MainActivity"
        private const val TAG_WORKSPACE_READY = "launcher_workspace_ready"
        private const val TAG_SEARCH_OVERLAY = "launcher_search_overlay"
        private const val TAG_PAGE_INDICATOR = "launcher_page_indicator"
        private const val READY_TIMEOUT_MS = 10_000L
        private const val OVERLAY_TIMEOUT_MS = 3_000L
    }
}
