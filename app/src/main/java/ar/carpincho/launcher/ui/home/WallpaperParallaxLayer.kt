/**
 * Qué hace: Renderiza el fondo de pantalla (Wallhaven o local) con paneo horizontal en 1 o varias páginas,
 * precarga sin parpadeos, extracción liviana de paleta y parallax por inclinación en capa gráfica.
 * Cómo se usa: Colocar como capa inferior en LauncherRoot pasando pageFractionProvider, enableParallax, allowSinglePage y enableTiltParallax.
 */
package ar.carpincho.launcher.ui.home

import android.app.ActivityManager
import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import ar.carpincho.launcher.domain.grid.GridEngine
import ar.carpincho.launcher.ui.theme.CarpinchoBrandPalette
import ar.carpincho.launcher.ui.components.LocalReducedMotion
import ar.carpincho.launcher.ui.theme.WallpaperColorExtractor
import ar.carpincho.launcher.ui.theme.WallpaperPalette
import coil3.SingletonImageLoader
import coil3.asDrawable
import coil3.compose.AsyncImage
import coil3.memory.MemoryCache
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.request.crossfade
import coil3.size.Precision
import coil3.size.Scale
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

private const val TILT_INPUT_DEADZONE = 0.025f
private const val TILT_SETTLE_DEADZONE = 0.004f
private const val TILT_SMOOTH_ALPHA = 0.16f
private const val TILT_OVERSCAN_SCALE = 1.07f
private const val PALETTE_CACHE_MAX_ENTRIES = 32
private val SYSTEM_WALLPAPER_API_LT27_FALLBACK = WallpaperPalette(
    accentColor = CarpinchoBrandPalette.SoftAmber,
    isLightWallpaper = false
)

data class WallpaperDecodeSize(val width: Int, val height: Int)

/**
 * Calcula el tamaño máximo de decodificación acorde a la pantalla, cantidad de páginas, tilt y modo low-RAM.
 */
fun wallpaperDecodeSize(
    screenW: Int,
    screenH: Int,
    pageCount: Int,
    tilt: Boolean,
    isLowRam: Boolean = false
): WallpaperDecodeSize {
    val safeW = screenW.coerceAtLeast(320)
    val safeH = screenH.coerceAtLeast(480)
    val pageMargin = ((pageCount - 1).coerceAtLeast(0).coerceAtMost(4)) * 0.15f
    val tiltMargin = if (tilt) 0.10f else 0f
    val multiplier = (1f + pageMargin + tiltMargin).coerceIn(1f, 1.8f)
    val lowRamScale = if (isLowRam) 0.75f else 1f
    val maxWidthCap = if (isLowRam) 1440 else 2560
    val maxHeightCap = if (isLowRam) 1920 else 2560
    val targetW = (safeW * multiplier * lowRamScale).roundToInt().coerceIn(320, maxWidthCap)
    val targetH = (safeH * lowRamScale).roundToInt().coerceIn(480, maxHeightCap)
    return WallpaperDecodeSize(width = targetW, height = targetH)
}

data class WallpaperLayerTransform(
    val scaledWidthPx: Float,
    val scaledHeightPx: Float,
    val translationX: Float,
    val translationY: Float,
    val scale: Float
)

/**
 * Calcula la fracción continua de página para el parallax, suavizando saltos en modo cíclico.
 */
fun computePagerPageFraction(
    currentPage: Int,
    currentPageOffsetFraction: Float,
    pageCount: Int,
    isCyclic: Boolean,
    singlePagePan: Float
): Float {
    if (pageCount <= 1) return singlePagePan
    val real = if (isCyclic) GridEngine.cyclicPageIndex(currentPage, pageCount) else currentPage
    return when {
        isCyclic && real == pageCount - 1 && currentPageOffsetFraction > 0f ->
            (pageCount - 1) * (1f - currentPageOffsetFraction)
        isCyclic && real == 0 && currentPageOffsetFraction < 0f ->
            (pageCount - 1) * (-currentPageOffsetFraction)
        else -> (real + currentPageOffsetFraction).coerceIn(0f, (pageCount - 1).coerceAtLeast(0).toFloat())
    }
}

/**
 * Normaliza la fracción de página al rango [0f, 1f] esperado por WallpaperManager.setWallpaperOffsets.
 */
fun computeSystemWallpaperProgress(
    pageFraction: Float,
    pageCount: Int,
    allowSinglePageParallax: Boolean
): Float = when {
    pageCount > 1 -> (pageFraction / (pageCount - 1).coerceAtLeast(1)).coerceIn(0f, 1f)
    allowSinglePageParallax -> pageFraction.coerceIn(0f, 1f)
    else -> 0.5f
}

/**
 * Calcula dimensiones cropped y traslación en capa gráfica para recorrer todo el fondo
 * (tanto por scroll entre páginas/1-página como por inclinación) sin relayout ni bordes vacíos.
 */
fun computeWallpaperLayerTransform(
    imageWidth: Int,
    imageHeight: Int,
    viewportWidthPx: Float,
    viewportHeightPx: Float,
    pageFraction: Float,
    pageCount: Int,
    enableParallax: Boolean,
    allowSinglePage: Boolean,
    tiltActive: Boolean,
    tiltX: Float,
    tiltY: Float
): WallpaperLayerTransform {
    if (viewportWidthPx <= 0f || viewportHeightPx <= 0f) {
        return WallpaperLayerTransform(0f, 0f, 0f, 0f, 1f)
    }
    val safeImgW = if (imageWidth > 0) imageWidth.toFloat() else viewportWidthPx
    val safeImgH = if (imageHeight > 0) imageHeight.toFloat() else viewportHeightPx
    val cropScale = maxOf(viewportWidthPx / safeImgW, viewportHeightPx / safeImgH)
    val scaledW = safeImgW * cropScale
    val scaledH = safeImgH * cropScale

    val layerScale = if (tiltActive) TILT_OVERSCAN_SCALE else 1f
    val effectiveW = scaledW * layerScale
    val effectiveH = scaledH * layerScale
    val minTx = (viewportWidthPx - effectiveW).coerceAtMost(0f)
    val minTy = (viewportHeightPx - effectiveH).coerceAtMost(0f)

    val baseX = when {
        !enableParallax || tiltActive || effectiveW <= viewportWidthPx -> minTx / 2f
        pageCount > 1 -> {
            val progress = (pageFraction / (pageCount - 1).coerceAtLeast(1)).coerceIn(0f, 1f)
            minTx * progress
        }
        allowSinglePage -> {
            val progress = pageFraction.coerceIn(0f, 1f)
            minTx * progress
        }
        else -> minTx / 2f
    }
    val baseY = minTy / 2f

    val tx: Float
    val ty: Float
    if (tiltActive) {
        val halfSlackX = (-minTx) / 2f
        val halfSlackY = (-minTy) / 2f
        tx = (baseX + tiltX.coerceIn(-1f, 1f) * halfSlackX).coerceIn(minTx, 0f)
        ty = (baseY + tiltY.coerceIn(-1f, 1f) * halfSlackY).coerceIn(minTy, 0f)
    } else {
        tx = baseX.coerceIn(minTx, 0f)
        ty = baseY.coerceIn(minTy, 0f)
    }
    return WallpaperLayerTransform(
        scaledWidthPx = scaledW,
        scaledHeightPx = scaledH,
        translationX = tx,
        translationY = ty,
        scale = layerScale
    )
}

private data class DisplayedWallpaperState(
    val url: String? = null,
    val imageWidth: Int = 0,
    val imageHeight: Int = 0,
    val previousKey: MemoryCache.Key? = null,
    val currentKey: MemoryCache.Key? = null
)

internal fun buildWallpaperDecodeRequest(
    context: Context,
    url: String,
    decodeSize: WallpaperDecodeSize,
    placeholderKey: MemoryCache.Key? = null
): ImageRequest = ImageRequest.Builder(context)
    .data(url)
    .size(decodeSize.width, decodeSize.height)
    .scale(Scale.FILL)
    .precision(Precision.INEXACT)
    .allowHardware(true)
    .apply { if (placeholderKey != null) placeholderMemoryCacheKey(placeholderKey) }
    .crossfade(false)
    .build()

/**
 * Filtra micro-oscilaciones del sensor dentro del deadzone y suaviza el desplazamiento real hacia el objetivo.
 */
fun smoothTiltWithDeadzone(
    current: Offset,
    target: Offset,
    deadzone: Float = TILT_SETTLE_DEADZONE,
    alpha: Float = TILT_SMOOTH_ALPHA
): Offset {
    val clampedX = target.x.coerceIn(-1f, 1f)
    val clampedY = target.y.coerceIn(-1f, 1f)
    val dx = clampedX - current.x
    val dy = clampedY - current.y
    if (hypot(dx, dy) < deadzone) return current
    val safeAlpha = alpha.coerceIn(0.01f, 1f)
    return Offset(
        x = (current.x + dx * safeAlpha).coerceIn(-1f, 1f),
        y = (current.y + dy * safeAlpha).coerceIn(-1f, 1f)
    )
}

/**
 * Remapea los ejes X/Y del acelerómetro/gravedad según la rotación real de la pantalla
 * para que tablets y teléfonos apaisados respondan en la dirección correcta.
 */
internal fun remapTilt(values: FloatArray, displayRotation: Int): Offset {
    val x = values.getOrNull(0) ?: 0f
    val y = values.getOrNull(1) ?: 0f
    return when (displayRotation) {
        android.view.Surface.ROTATION_90 -> Offset(-y, x)
        android.view.Surface.ROTATION_180 -> Offset(-x, -y)
        android.view.Surface.ROTATION_270 -> Offset(y, -x)
        else -> Offset(x, y)
    }
}

/**
 * Calibra el punto neutro a partir de las primeras muestras estables para no asumir
 * una inclinación fija de teléfono vertical.
 */
internal class TiltNeutralCalibrator(
    private val requiredSamples: Int = 5,
    private val rangeScale: Float = 4.5f
) {
    private var sampleCount = 0
    private var sumX = 0f
    private var sumY = 0f
    private var neutral: Offset? = null

    fun feed(remapped: Offset): Offset {
        val calibrated = neutral
        if (calibrated == null) {
            sumX += remapped.x
            sumY += remapped.y
            sampleCount++
            if (sampleCount >= requiredSamples) {
                neutral = Offset(sumX / sampleCount, sumY / sampleCount)
            }
            return Offset.Zero
        }
        val normX = ((remapped.x - calibrated.x) / rangeScale).coerceIn(-1f, 1f)
        val normY = ((remapped.y - calibrated.y) / rangeScale).coerceIn(-1f, 1f)
        return Offset(normX, normY)
    }
}

@Composable
private fun rememberTiltOffsetState(
    context: Context,
    lifecycleOwner: androidx.lifecycle.LifecycleOwner,
    tiltEnabled: Boolean,
    tiltActive: Boolean,
    externalTiltState: MutableState<Offset>? = null
): State<Offset> {
    val internalTiltState = remember { mutableStateOf(Offset.Zero) }
    val tiltState = externalTiltState ?: internalTiltState

    DisposableEffect(lifecycleOwner, tiltEnabled, tiltActive) {
        if (!tiltEnabled) {
            tiltState.value = Offset.Zero
            return@DisposableEffect onDispose { }
        }
        if (!tiltActive) {
            // Congelamos el último offset cuando se abre una carpeta/overlay para evitar saltos visuales
            return@DisposableEffect onDispose { }
        }
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = sensorManager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (sensorManager == null || sensor == null) {
            tiltState.value = Offset.Zero
            return@DisposableEffect onDispose { }
        }

        val calibrator = TiltNeutralCalibrator()
        var lastAcceptedRaw = tiltState.value
        val displayManager = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        fun readDisplayRotation(): Int =
            runCatching { context.display.rotation }.getOrNull() ?: android.view.Surface.ROTATION_0
        val cachedRotation = java.util.concurrent.atomic.AtomicInteger(readDisplayRotation())
        val displayListener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) = Unit
            override fun onDisplayRemoved(displayId: Int) = Unit
            override fun onDisplayChanged(displayId: Int) {
                cachedRotation.set(readDisplayRotation())
            }
        }
        val mainHandler = Handler(Looper.getMainLooper())
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val remapped = remapTilt(event.values, cachedRotation.get())
                val target = calibrator.feed(remapped)
                if (hypot(target.x - lastAcceptedRaw.x, target.y - lastAcceptedRaw.y) >= TILT_INPUT_DEADZONE) {
                    lastAcceptedRaw = target
                }
                val current = tiltState.value
                val dist = hypot(lastAcceptedRaw.x - current.x, lastAcceptedRaw.y - current.y)
                if (dist == 0f) return
                val next = if (dist < TILT_SETTLE_DEADZONE) {
                    lastAcceptedRaw
                } else {
                    smoothTiltWithDeadzone(
                        current = current,
                        target = lastAcceptedRaw,
                        deadzone = TILT_SETTLE_DEADZONE,
                        alpha = TILT_SMOOTH_ALPHA
                    )
                }
                if (next != current) {
                    tiltState.value = next
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        fun register() {
            cachedRotation.set(readDisplayRotation())
            displayManager?.registerDisplayListener(displayListener, mainHandler)
            sensorManager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
        }
        fun unregister() {
            displayManager?.unregisterDisplayListener(displayListener)
            sensorManager.unregisterListener(listener)
        }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> register()
                Lifecycle.Event.ON_PAUSE -> unregister()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) register()

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            unregister()
        }
    }
    return tiltState
}

internal fun buildSystemWallpaperPalette(accentArgb: Int, isLightWallpaper: Boolean): WallpaperPalette {
    val zoneLuminance = if (isLightWallpaper) 0.58f else 0.06f
    return WallpaperPalette(
        accentColor = Color(accentArgb),
        isLightWallpaper = isLightWallpaper,
        topLuminance = zoneLuminance,
        centerLuminance = zoneLuminance,
        bottomLuminance = zoneLuminance
    )
}

@Composable
private fun SystemWallpaperPaletteEffect(
    context: Context,
    lifecycleOwner: androidx.lifecycle.LifecycleOwner,
    useSystemWallpaper: Boolean,
    onPaletteExtracted: ((WallpaperPalette) -> Unit)?
) {
    val currentOnPaletteExtracted by rememberUpdatedState(onPaletteExtracted)
    val hasPaletteCallback = onPaletteExtracted != null

    DisposableEffect(lifecycleOwner, useSystemWallpaper, hasPaletteCallback) {
        if (!useSystemWallpaper || !hasPaletteCallback) {
            return@DisposableEffect onDispose { }
        }

        val mgr = WallpaperManager.getInstance(context)
        val mainHandler = Handler(Looper.getMainLooper())

        fun emitSystemColors(colors: WallpaperColors?) {
            if (colors == null) return
            val accentArgb = colors.primaryColor.toArgb()
            val isLight = (colors.colorHints and WallpaperColors.HINT_SUPPORTS_DARK_TEXT) != 0
            currentOnPaletteExtracted?.invoke(buildSystemWallpaperPalette(accentArgb, isLight))
        }

        val listener = WallpaperManager.OnColorsChangedListener { colors, which ->
            if ((which and WallpaperManager.FLAG_SYSTEM) != 0) emitSystemColors(colors)
        }

        var listenerRegistered = false
        fun registerColorsListener() {
            try {
                emitSystemColors(mgr.getWallpaperColors(WallpaperManager.FLAG_SYSTEM))
                if (!listenerRegistered) {
                    mgr.addOnColorsChangedListener(listener, mainHandler)
                    listenerRegistered = true
                }
            } catch (_: Throwable) {}
        }

        fun unregisterColorsListener() {
            if (listenerRegistered) {
                try {
                    mgr.removeOnColorsChangedListener(listener)
                } catch (_: Throwable) {}
                listenerRegistered = false
            }
        }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> registerColorsListener()
                Lifecycle.Event.ON_PAUSE -> unregisterColorsListener()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) registerColorsListener()

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            unregisterColorsListener()
        }
    }
}

@Composable
fun WallpaperParallaxLayer(
    wallpaperUrl: String?,
    fallbackUrl: String?,
    pageFractionProvider: () -> Float,
    pageCount: Int,
    enableParallax: Boolean,
    allowSinglePageParallax: Boolean = true,
    enableTiltParallax: Boolean = false,
    useSystemWallpaper: Boolean = false,
    onPaletteExtracted: ((WallpaperPalette) -> Unit)? = null,
    onWallpaperLoadFailed: ((String) -> Unit)? = null,
    onBackdropTransformTick: (() -> Unit)? = null,
    externalTiltState: MutableState<Offset>? = null,
    pauseTilt: Boolean = false,
    isPowerSaveMode: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val currentPageFractionProvider by rememberUpdatedState(pageFractionProvider)
    val currentOnPaletteExtracted by rememberUpdatedState(onPaletteExtracted)
    val currentOnWallpaperLoadFailed by rememberUpdatedState(onWallpaperLoadFailed)
    val reducedMotion = LocalReducedMotion.current

    val tiltEnabled = enableParallax && enableTiltParallax && !useSystemWallpaper && !isPowerSaveMode && !reducedMotion
    val tiltActive = tiltEnabled && !pauseTilt
    val tiltOffsetState = rememberTiltOffsetState(context, lifecycleOwner, tiltEnabled, tiltActive, externalTiltState)
    val currentOnBackdropTick by rememberUpdatedState(onBackdropTransformTick)

    // Propagamos el progreso horizontal al wallpaper del sistema usando siempre el provider más reciente
    LaunchedEffect(useSystemWallpaper, enableParallax, enableTiltParallax, pageCount, allowSinglePageParallax) {
        if (!useSystemWallpaper || !enableParallax || enableTiltParallax) return@LaunchedEffect
        val mgr = WallpaperManager.getInstance(context)
        snapshotFlow {
            computeSystemWallpaperProgress(
                pageFraction = currentPageFractionProvider(),
                pageCount = pageCount,
                allowSinglePageParallax = allowSinglePageParallax
            )
        }.collect { progress ->
            val token = view.windowToken
            if (token != null) {
                try {
                    val steps = if (pageCount > 1) 1f / (pageCount - 1) else 0.01f
                    mgr.setWallpaperOffsetSteps(steps, 1f)
                    mgr.setWallpaperOffsets(token, progress, 0.5f)
                } catch (_: Throwable) {}
            }
        }
    }

    SystemWallpaperPaletteEffect(
        context = context,
        lifecycleOwner = lifecycleOwner,
        useSystemWallpaper = useSystemWallpaper,
        onPaletteExtracted = { palette -> currentOnPaletteExtracted?.invoke(palette) }
    )

    if (useSystemWallpaper) {
        // Ventana transparente para mostrar el wallpaper vivo/estático del sistema sin permisos extra
        Box(modifier = modifier.fillMaxSize())
        return
    }

    val isLowRam = remember(context) {
        (context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.isLowRamDevice == true
    }
    val containerSize = LocalWindowInfo.current.containerSize
    val decodeSize = remember(context, containerSize, pageCount, enableTiltParallax, isLowRam) {
        val dm = context.resources.displayMetrics
        val targetW = if (containerSize.width > 0) containerSize.width else dm.widthPixels
        val targetH = if (containerSize.height > 0) containerSize.height else dm.heightPixels
        wallpaperDecodeSize(
            screenW = targetW,
            screenH = targetH,
            pageCount = pageCount,
            tilt = enableTiltParallax,
            isLowRam = isLowRam
        )
    }

    val desiredUrl = wallpaperUrl?.takeIf { it.isNotBlank() }
        ?: fallbackUrl?.takeIf { it.isNotBlank() }

    var displayedState by remember { mutableStateOf(DisplayedWallpaperState()) }
    val paletteCache = remember {
        object : LinkedHashMap<String, WallpaperPalette>(PALETTE_CACHE_MAX_ENTRIES, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, WallpaperPalette>?): Boolean =
                size > PALETTE_CACHE_MAX_ENTRIES
        }
    }

    var paletteJob by remember { mutableStateOf<Job?>(null) }
    val currentDesiredUrl by rememberUpdatedState(desiredUrl)

    fun requestTinyPalette(url: String) {
        if (currentOnPaletteExtracted == null) return
        paletteCache[url]?.let { cached ->
            paletteJob?.cancel()
            currentOnPaletteExtracted?.invoke(cached)
            return
        }
        paletteJob?.cancel()
        paletteJob = scope.launch {
            val tinyRequest = ImageRequest.Builder(context)
                .data(url)
                .size(48, 48)
                .allowHardware(false)
                .build()
            val result = SingletonImageLoader.get(context).execute(tinyRequest)
            if (result is SuccessResult) {
                runCatching { WallpaperColorExtractor.extractFromDrawable(result.image.asDrawable(context.resources)) }
                    .onSuccess { palette ->
                        paletteCache[url] = palette
                        // Evita pisar el tema si el usuario ya cambió a otro fondo mientras decodificaba
                        if (currentDesiredUrl == url || currentDesiredUrl == null) {
                            currentOnPaletteExtracted?.invoke(palette)
                        }
                    }
            }
        }
    }

    // Precargamos la imagen nueva antes de cambiar Crossfade para evitar parpadeo oscuro entre rotaciones
    LaunchedEffect(desiredUrl, fallbackUrl, decodeSize) {
        if (desiredUrl == null) {
            displayedState = DisplayedWallpaperState()
            return@LaunchedEffect
        }
        if (desiredUrl == displayedState.url && displayedState.currentKey != null) {
            requestTinyPalette(desiredUrl)
            return@LaunchedEffect
        }

        val preloadRequest = buildWallpaperDecodeRequest(context, desiredUrl, decodeSize)

        when (val result = SingletonImageLoader.get(context).execute(preloadRequest)) {
            is SuccessResult -> {
                displayedState = DisplayedWallpaperState(
                    url = desiredUrl,
                    imageWidth = result.image.width.coerceAtLeast(0),
                    imageHeight = result.image.height.coerceAtLeast(0),
                    previousKey = displayedState.currentKey,
                    currentKey = result.memoryCacheKey
                )
                currentOnBackdropTick?.invoke()
                requestTinyPalette(desiredUrl)
            }
            else -> {
                currentOnWallpaperLoadFailed?.invoke(desiredUrl)
                // Si todavía no había imagen visible, intentamos el fallback local
                val cleanFallback = fallbackUrl?.takeIf { it.isNotBlank() && it != desiredUrl }
                if (displayedState.url == null && cleanFallback != null) {
                    val fbRes = SingletonImageLoader.get(context).execute(
                        buildWallpaperDecodeRequest(context, cleanFallback, decodeSize)
                    )
                    if (fbRes is SuccessResult) {
                        displayedState = DisplayedWallpaperState(
                            url = cleanFallback,
                            imageWidth = fbRes.image.width.coerceAtLeast(0),
                            imageHeight = fbRes.image.height.coerceAtLeast(0),
                            previousKey = displayedState.currentKey,
                            currentKey = fbRes.memoryCacheKey
                        )
                        currentOnBackdropTick?.invoke()
                        requestTinyPalette(cleanFallback)
                    }
                }
            }
        }
    }

    val crossfadeTick = remember { Animatable(0f) }
    LaunchedEffect(displayedState.url) {
        if (displayedState.url != null) {
            crossfadeTick.snapTo(0f)
            crossfadeTick.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 460, easing = LinearEasing)
            ) {
                // Avisamos desde la corrutina por frame (nunca dentro de graphicsLayer/draw) para evitar loops de Snapshot
                currentOnBackdropTick?.invoke()
            }
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
    ) {
        val viewportWidthPx = constraints.maxWidth.toFloat()
        val viewportHeightPx = constraints.maxHeight.toFloat()

        Crossfade(
            targetState = displayedState,
            animationSpec = tween(durationMillis = 450),
            label = "wallpaperCrossfade",
            modifier = Modifier.fillMaxSize()
        ) { state ->
            val url = state.url
            if (url != null) {
                val request = remember(url, decodeSize, state.previousKey) {
                    buildWallpaperDecodeRequest(context, url, decodeSize, state.previousKey)
                }

                Layout(
                    modifier = Modifier
                        .fillMaxSize()
                        .clipToBounds(),
                    content = {
                        AsyncImage(
                            model = request,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.graphicsLayer {
                                transformOrigin = TransformOrigin(0f, 0f)
                                val transform = computeWallpaperLayerTransform(
                                    imageWidth = state.imageWidth,
                                    imageHeight = state.imageHeight,
                                    viewportWidthPx = viewportWidthPx,
                                    viewportHeightPx = viewportHeightPx,
                                    pageFraction = currentPageFractionProvider(),
                                    pageCount = pageCount,
                                    enableParallax = enableParallax && (!enableTiltParallax || tiltActive),
                                    allowSinglePage = allowSinglePageParallax,
                                    tiltActive = tiltActive,
                                    tiltX = if (tiltActive) tiltOffsetState.value.x else 0f,
                                    tiltY = if (tiltActive) tiltOffsetState.value.y else 0f
                                )
                                scaleX = transform.scale
                                scaleY = transform.scale
                                translationX = transform.translationX
                                translationY = transform.translationY
                            }
                        )
                    }
                ) { measurables, boxConstraints ->
                    val vw = boxConstraints.maxWidth
                    val vh = boxConstraints.maxHeight
                    val base = computeWallpaperLayerTransform(
                        imageWidth = state.imageWidth,
                        imageHeight = state.imageHeight,
                        viewportWidthPx = vw.toFloat(),
                        viewportHeightPx = vh.toFloat(),
                        pageFraction = 0f,
                        pageCount = pageCount,
                        enableParallax = enableParallax && (!enableTiltParallax || tiltActive),
                        allowSinglePage = allowSinglePageParallax,
                        tiltActive = false,
                        tiltX = 0f,
                        tiltY = 0f
                    )
                    val childW = base.scaledWidthPx.roundToInt().coerceAtLeast(vw)
                    val childH = base.scaledHeightPx.roundToInt().coerceAtLeast(vh)
                    val placeable = measurables.first().measure(Constraints.fixed(childW, childH))
                    layout(vw, vh) {
                        placeable.place(0, 0)
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    MaterialTheme.colorScheme.surface,
                                    CarpinchoBrandPalette.DarkCanvas
                                )
                            )
                        )
                )
            }
        }
    }
}
