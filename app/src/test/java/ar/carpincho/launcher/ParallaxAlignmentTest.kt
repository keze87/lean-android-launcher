/**
 * Qué hace: Pruebas TDD para computeWallpaperLayerTransform verificando paneo e inclinación sin bordes vacíos dentro del viewport.
 * Cómo se usa: Ejecutar con ./gradlew testDebugUnitTest.
 */
package ar.carpincho.launcher

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import ar.carpincho.launcher.domain.model.WallpaperConfig
import ar.carpincho.launcher.domain.model.WallpaperParallaxMode
import ar.carpincho.launcher.ui.home.computePagerPageFraction
import ar.carpincho.launcher.ui.home.computeSystemWallpaperProgress
import ar.carpincho.launcher.ui.home.computeWallpaperLayerTransform
import ar.carpincho.launcher.ui.home.smoothTiltWithDeadzone
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ParallaxAlignmentTest {

    @Test
    fun `parallax panea dentro de los limites de la imagen sin dejar bordes vacios`() {
        val left = computeWallpaperLayerTransform(
            imageWidth = 1920,
            imageHeight = 1080,
            viewportWidthPx = 1080f,
            viewportHeightPx = 2400f,
            pageFraction = 0f,
            pageCount = 3,
            enableParallax = true,
            allowSinglePage = false,
            tiltActive = false,
            tiltX = 0f,
            tiltY = 0f
        )
        assertEquals(0f, left.translationX, 0.5f)

        val mid = computeWallpaperLayerTransform(
            imageWidth = 1920,
            imageHeight = 1080,
            viewportWidthPx = 1080f,
            viewportHeightPx = 2400f,
            pageFraction = 1f,
            pageCount = 3,
            enableParallax = true,
            allowSinglePage = false,
            tiltActive = false,
            tiltX = 0f,
            tiltY = 0f
        )
        assertEquals((1080f - mid.scaledWidthPx) / 2f, mid.translationX, 0.5f)

        val right = computeWallpaperLayerTransform(
            imageWidth = 1920,
            imageHeight = 1080,
            viewportWidthPx = 1080f,
            viewportHeightPx = 2400f,
            pageFraction = 2f,
            pageCount = 3,
            enableParallax = true,
            allowSinglePage = false,
            tiltActive = false,
            tiltX = 0f,
            tiltY = 0f
        )
        assertEquals(1080f - right.scaledWidthPx, right.translationX, 0.5f)
        assertTrue(right.translationX + right.scaledWidthPx >= 1080f - 0.5f)
    }

    @Test
    fun `imagen que no supera el ancho del viewport queda centrada sin bordes`() {
        val pos = computeWallpaperLayerTransform(
            imageWidth = 1080,
            imageHeight = 2400,
            viewportWidthPx = 1080f,
            viewportHeightPx = 2400f,
            pageFraction = 1.5f,
            pageCount = 3,
            enableParallax = true,
            allowSinglePage = false,
            tiltActive = false,
            tiltX = 0f,
            tiltY = 0f
        )
        assertEquals(0f, pos.translationX, 0.01f)
        assertEquals(0f, pos.translationY, 0.01f)
    }

    @Test
    fun `parallax en una sola pagina panea cuando allowSinglePage esta activo`() {
        val left = computeWallpaperLayerTransform(1920, 1080, 1080f, 2400f, 0f, 1, true, true, false, 0f, 0f)
        assertEquals(0f, left.translationX, 0.5f)

        val mid = computeWallpaperLayerTransform(1920, 1080, 1080f, 2400f, 0.5f, 1, true, true, false, 0f, 0f)
        assertEquals((1080f - mid.scaledWidthPx) / 2f, mid.translationX, 0.5f)

        val right = computeWallpaperLayerTransform(1920, 1080, 1080f, 2400f, 1f, 1, true, true, false, 0f, 0f)
        assertEquals(1080f - right.scaledWidthPx, right.translationX, 0.5f)
    }

    @Test
    fun `parallax en una sola pagina queda centrado cuando allowSinglePage es false`() {
        val pos = computeWallpaperLayerTransform(1920, 1080, 1080f, 2400f, 0f, 1, true, false, false, 0f, 0f)
        assertEquals((1080f - pos.scaledWidthPx) / 2f, pos.translationX, 0.5f)
    }

    @Test
    fun `B4 parallax por inclinacion se aplica solo en dibujo sin relayout y dentro del overscan`() {
        val tilted = computeWallpaperLayerTransform(
            imageWidth = 1300,
            imageHeight = 2600,
            viewportWidthPx = 1080f,
            viewportHeightPx = 2400f,
            pageFraction = 0.5f,
            pageCount = 1,
            enableParallax = true,
            allowSinglePage = true,
            tiltActive = true,
            tiltX = 1f,
            tiltY = -1f
        )
        assertTrue(tilted.scale > 1f)
        assertTrue(tilted.translationX <= 0f)
        assertTrue(tilted.translationY <= 0f)
    }

    @Test
    fun `tilt y scroll recorren todo el ancho del fondo panoramico sin dejar bordes vacios`() {
        // Fondo 16:9 (1920x1080) en viewport 1080x2400 -> scaled = 4266.67 x 2400
        val left = computeWallpaperLayerTransform(
            imageWidth = 1920,
            imageHeight = 1080,
            viewportWidthPx = 1080f,
            viewportHeightPx = 2400f,
            pageFraction = 0f,
            pageCount = 3,
            enableParallax = true,
            allowSinglePage = true,
            tiltActive = false,
            tiltX = 0f,
            tiltY = 0f
        )
        val right = computeWallpaperLayerTransform(
            imageWidth = 1920,
            imageHeight = 1080,
            viewportWidthPx = 1080f,
            viewportHeightPx = 2400f,
            pageFraction = 2f,
            pageCount = 3,
            enableParallax = true,
            allowSinglePage = true,
            tiltActive = false,
            tiltX = 0f,
            tiltY = 0f
        )
        assertEquals(0f, left.translationX, 0.5f)
        assertEquals(1080f - right.scaledWidthPx, right.translationX, 0.5f)
        assertTrue("Debe recorrer todo el excedente (~3186px)", right.translationX < -3000f)

        // Con tilt activo en el centro de 1 página, inclinar a izquierda/derecha recorre todo el fondo
        val tiltMaxLeft = computeWallpaperLayerTransform(
            imageWidth = 1920,
            imageHeight = 1080,
            viewportWidthPx = 1080f,
            viewportHeightPx = 2400f,
            pageFraction = 0.5f,
            pageCount = 1,
            enableParallax = true,
            allowSinglePage = true,
            tiltActive = true,
            tiltX = 1f,
            tiltY = 0f
        )
        val tiltMaxRight = computeWallpaperLayerTransform(
            imageWidth = 1920,
            imageHeight = 1080,
            viewportWidthPx = 1080f,
            viewportHeightPx = 2400f,
            pageFraction = 0.5f,
            pageCount = 1,
            enableParallax = true,
            allowSinglePage = true,
            tiltActive = true,
            tiltX = -1f,
            tiltY = 0f
        )
        assertEquals(0f, tiltMaxLeft.translationX, 0.5f)
        assertEquals(1080f - tiltMaxRight.scaledWidthPx * tiltMaxRight.scale, tiltMaxRight.translationX, 0.5f)
        assertTrue("Con tilt debe recorrer prácticamente todo el fondo", tiltMaxLeft.translationX - tiltMaxRight.translationX > 3000f)
    }

    @Test
    fun `respuesta de posicion es uniforme en todo el rango y el spring de movimiento es no-oscilatorio`() {
        val atZero = computeWallpaperLayerTransform(
            imageWidth = 1920,
            imageHeight = 1080,
            viewportWidthPx = 1080f,
            viewportHeightPx = 2400f,
            pageFraction = 0.5f,
            pageCount = 1,
            enableParallax = true,
            allowSinglePage = true,
            tiltActive = true,
            tiltX = 0f,
            tiltY = 0f
        )
        val atPointTwo = computeWallpaperLayerTransform(
            imageWidth = 1920,
            imageHeight = 1080,
            viewportWidthPx = 1080f,
            viewportHeightPx = 2400f,
            pageFraction = 0.5f,
            pageCount = 1,
            enableParallax = true,
            allowSinglePage = true,
            tiltActive = true,
            tiltX = 0.2f,
            tiltY = 0f
        )
        val atPointFour = computeWallpaperLayerTransform(
            imageWidth = 1920,
            imageHeight = 1080,
            viewportWidthPx = 1080f,
            viewportHeightPx = 2400f,
            pageFraction = 0.5f,
            pageCount = 1,
            enableParallax = true,
            allowSinglePage = true,
            tiltActive = true,
            tiltX = 0.4f,
            tiltY = 0f
        )
        val step1 = atPointTwo.translationX - atZero.translationX
        val step2 = atPointFour.translationX - atPointTwo.translationX
        assertEquals("El mapeo espacial debe ser uniforme en cualquier zona", step1, step2, 1f)
    }

    @Test
    fun `smoothTiltWithDeadzone ignora micro-oscilaciones dentro del deadzone y suaviza movimientos reales`() {
        val current = androidx.compose.ui.geometry.Offset(0.30f, -0.20f)
        // Micro-variación menor al deadzone -> no debe moverse
        val ignored = smoothTiltWithDeadzone(
            current = current,
            target = androidx.compose.ui.geometry.Offset(0.305f, -0.197f),
            deadzone = 0.015f,
            alpha = 0.16f
        )
        assertEquals(current, ignored)

        // Movimiento real mayor al deadzone -> avanza suavemente hacia el objetivo sin pasarse
        val moved = smoothTiltWithDeadzone(
            current = current,
            target = androidx.compose.ui.geometry.Offset(0.60f, -0.20f),
            deadzone = 0.015f,
            alpha = 0.16f
        )
        assertTrue(moved.x > current.x && moved.x < 0.60f)
        assertEquals(-0.20f, moved.y, 0.0001f)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `L snapshotFlow con provider actualizado refleja toggle de cyclicPages sin cambiar pageCount`() = runTest {
        val pageCount = 3
        val virtualPage = mutableIntStateOf(50_000) // índice cíclico equivalente a página real 2 si floorMod(50_000, 3) == 2
        val isCyclic = mutableStateOf(false)

        fun buildProvider(cyclic: Boolean): () -> Float = {
            computePagerPageFraction(
                currentPage = virtualPage.intValue,
                currentPageOffsetFraction = 0f,
                pageCount = pageCount,
                isCyclic = cyclic,
                singlePagePan = 0.5f
            )
        }

        // Simula rememberUpdatedState(pageFractionProvider) observado por snapshotFlow sin reiniciar efecto
        val updatedProvider = mutableStateOf(buildProvider(isCyclic.value))
        val emitted = mutableListOf<Float>()
        val job = launch {
            snapshotFlow {
                computeSystemWallpaperProgress(
                    pageFraction = updatedProvider.value.invoke(),
                    pageCount = pageCount,
                    allowSinglePageParallax = true
                )
            }.take(3).toList(emitted)
        }

        // 1. Con cyclic=false y currentPage=1 -> progress = 0.5
        Snapshot.withMutableSnapshot {
            virtualPage.intValue = 1
        }
        runCurrent()

        // 2. Usuario activa cyclicPages=true manteniendo pageCount=3 -> pager salta a virtual 49_998 (= real 0)
        // Si el efecto hubiese capturado el lambda viejo (cyclic=false), devolvería clamp(49_998, 0..2) = 2 -> progress 1.0,
        // pero con el provider actualizado da 0.0!
        Snapshot.withMutableSnapshot {
            isCyclic.value = true
            updatedProvider.value = buildProvider(true)
            virtualPage.intValue = 49_998 // 49998 % 3 == 0 -> página real 0 -> progress 0.0!
        }
        runCurrent()

        // 3. Avanza a página real 1 en modo cíclico (49_999 % 3 == 1 -> progress 0.5)
        Snapshot.withMutableSnapshot {
            virtualPage.intValue = 49_999
        }
        runCurrent()
        job.join()

        assertEquals(listOf(0.5f, 0.0f, 0.5f), emitted)
    }

    @Test
    fun `tiltActive con multiples paginas ignora pageFraction y centra el recorrido del sensor`() {
        val pageZeroNeutral = computeWallpaperLayerTransform(
            imageWidth = 1920,
            imageHeight = 1080,
            viewportWidthPx = 1080f,
            viewportHeightPx = 2400f,
            pageFraction = 0f,
            pageCount = 3,
            enableParallax = true,
            allowSinglePage = true,
            tiltActive = true,
            tiltX = 0f,
            tiltY = 0f
        )
        val pageTwoNeutral = computeWallpaperLayerTransform(
            imageWidth = 1920,
            imageHeight = 1080,
            viewportWidthPx = 1080f,
            viewportHeightPx = 2400f,
            pageFraction = 2f,
            pageCount = 3,
            enableParallax = true,
            allowSinglePage = true,
            tiltActive = true,
            tiltX = 0f,
            tiltY = 0f
        )
        val minTx = 1080f - pageZeroNeutral.scaledWidthPx * pageZeroNeutral.scale
        assertEquals(minTx / 2f, pageZeroNeutral.translationX, 0.5f)
        assertEquals(pageZeroNeutral.translationX, pageTwoNeutral.translationX, 0.01f)

        val tiltLeft = computeWallpaperLayerTransform(
            imageWidth = 1920,
            imageHeight = 1080,
            viewportWidthPx = 1080f,
            viewportHeightPx = 2400f,
            pageFraction = 2f,
            pageCount = 3,
            enableParallax = true,
            allowSinglePage = true,
            tiltActive = true,
            tiltX = 1f,
            tiltY = 0f
        )
        val tiltRight = computeWallpaperLayerTransform(
            imageWidth = 1920,
            imageHeight = 1080,
            viewportWidthPx = 1080f,
            viewportHeightPx = 2400f,
            pageFraction = 0f,
            pageCount = 3,
            enableParallax = true,
            allowSinglePage = true,
            tiltActive = true,
            tiltX = -1f,
            tiltY = 0f
        )
        assertEquals(0f, tiltLeft.translationX, 0.5f)
        assertEquals(minTx, tiltRight.translationX, 0.5f)
    }

    @Test
    fun `WallpaperConfig expone modo exclusivo de parallax entre deslizamiento y sensor`() {
        val swipeDefault = WallpaperConfig()
        assertEquals(WallpaperParallaxMode.SWIPE, swipeDefault.parallaxMode)

        val sensorMode = swipeDefault.withParallaxMode(WallpaperParallaxMode.TILT)
        assertTrue(sensorMode.enableTiltParallax)
        assertEquals(WallpaperParallaxMode.TILT, sensorMode.parallaxMode)

        val backToSwipe = sensorMode.withParallaxMode(WallpaperParallaxMode.SWIPE)
        assertEquals(false, backToSwipe.enableTiltParallax)
        assertEquals(WallpaperParallaxMode.SWIPE, backToSwipe.parallaxMode)
    }

    @Test
    fun `remapTilt remapea ejes del sensor para las 4 rotaciones de pantalla`() {
        val raw = floatArrayOf(1.5f, 3.0f, 9.0f)
        val r0 = ar.carpincho.launcher.ui.home.remapTilt(raw, android.view.Surface.ROTATION_0)
        assertEquals(1.5f, r0.x, 0.001f)
        assertEquals(3.0f, r0.y, 0.001f)

        val r90 = ar.carpincho.launcher.ui.home.remapTilt(raw, android.view.Surface.ROTATION_90)
        assertEquals(-3.0f, r90.x, 0.001f)
        assertEquals(1.5f, r90.y, 0.001f)

        val r180 = ar.carpincho.launcher.ui.home.remapTilt(raw, android.view.Surface.ROTATION_180)
        assertEquals(-1.5f, r180.x, 0.001f)
        assertEquals(-3.0f, r180.y, 0.001f)

        val r270 = ar.carpincho.launcher.ui.home.remapTilt(raw, android.view.Surface.ROTATION_270)
        assertEquals(3.0f, r270.x, 0.001f)
        assertEquals(-1.5f, r270.y, 0.001f)
    }

    @Test
    fun `TiltNeutralCalibrator calibra el cero segun las primeras muestras estables`() {
        val calibrator = ar.carpincho.launcher.ui.home.TiltNeutralCalibrator(requiredSamples = 3)
        // Tablet apoyada plana o inclinada en paisaje: primeras 3 muestras en (2.0, 1.0)
        assertEquals(
            androidx.compose.ui.geometry.Offset.Zero,
            calibrator.feed(androidx.compose.ui.geometry.Offset(2.0f, 1.0f))
        )
        assertEquals(
            androidx.compose.ui.geometry.Offset.Zero,
            calibrator.feed(androidx.compose.ui.geometry.Offset(2.0f, 1.0f))
        )
        val atCalibration = calibrator.feed(androidx.compose.ui.geometry.Offset(2.0f, 1.0f))
        assertEquals(0f, atCalibration.x, 0.001f)
        assertEquals(0f, atCalibration.y, 0.001f)

        // Al inclinar +4.5 desde la posición calibrada, devuelve +1.0
        val tilted = calibrator.feed(androidx.compose.ui.geometry.Offset(6.5f, 1.0f))
        assertEquals(1.0f, tilted.x, 0.001f)
        assertEquals(0f, tilted.y, 0.001f)
    }
}
