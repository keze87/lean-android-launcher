/**
 * Qué hace: Contenedor reutilizable para superficies del launcher (Dock, Carpetas y Widgets) con estilos Estándar,
 * Vidrio esmerilado y Cristal líquido (con refracción AGSL/RenderEffect en Android 12+/13+ y óptica menisco multi-capa).
 * Cómo se usa: Proveer LocalGlassBackdropState y envolver con GlassSurfaceContainer.
 */
package ar.carpincho.launcher.ui.components

import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import androidx.annotation.RequiresApi
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RenderEffect as ComposeRenderEffect
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ar.carpincho.launcher.domain.model.AppearanceConfig
import ar.carpincho.launcher.domain.model.SurfaceStyle
import ar.carpincho.launcher.ui.theme.LocalWallpaperPalette
import ar.carpincho.launcher.state.WallpaperPalette
import kotlin.math.min

/**
 * Estado estable compartido para el backdrop glass, evitando recrear lambdas en CompositionLocal
 * y permitiendo leer cambios de versión solo en fase de dibujo.
 */
@Stable
class GlassBackdropState {
    var layer: GraphicsLayer? by mutableStateOf(null)
    var originInRoot: Offset by mutableStateOf(Offset.Zero)
    var version: Long by mutableLongStateOf(0L)
    var downscaleFactor: Float by mutableFloatStateOf(1f)
    var isPreBlurred: Boolean by mutableStateOf(false)

    private var lastVersionBumpMs: Long = Long.MIN_VALUE

    fun bumpVersion() {
        version++
    }

    /**
     * Incrementa la versión del backdrop solo si ya pasó [minIntervalMs], evitando tormentas de redraw con parallax tilt.
     */
    fun bumpVersionIfDue(nowMs: Long, minIntervalMs: Long = 33L): Boolean {
        if (lastVersionBumpMs != Long.MIN_VALUE && nowMs - lastVersionBumpMs < minIntervalMs) {
            return false
        }
        lastVersionBumpMs = nowMs
        version++
        return true
    }
}

val LocalGlassBackdropState = staticCompositionLocalOf<GlassBackdropState?> { null }

/**
 * Indica si conviene reducir efectos glass (dispositivos low-RAM o ahorro de batería) para sostener 60/120fps.
 */
val LocalReducedGlassEffects = staticCompositionLocalOf { false }

data class BackdropSampleTransform(
    val tx: Float,
    val ty: Float,
    val invScale: Float
)

fun resolveEffectiveBlurPx(
    blurDp: Int,
    density: Float,
    downscaleFactor: Float = 1f
): Float = blurDp.coerceIn(0, 32) * density.coerceAtLeast(1f) * downscaleFactor.coerceIn(0.1f, 1f)

fun computeBackdropSampleTransform(
    surfacePosInRoot: Offset,
    backdropOriginInRoot: Offset,
    downscaleFactor: Float = 1f
): BackdropSampleTransform = BackdropSampleTransform(
    tx = -(surfacePosInRoot.x - backdropOriginInRoot.x),
    ty = -(surfacePosInRoot.y - backdropOriginInRoot.y),
    invScale = 1f / downscaleFactor.coerceIn(0.1f, 1f)
)

fun buildSharedBackdropBlurRenderEffect(
    blurDp: Int,
    density: Float,
    downscaleFactor: Float = 0.25f
): ComposeRenderEffect? {
    val blurPx = resolveEffectiveBlurPx(blurDp, density, downscaleFactor)
    if (blurPx < 0.5f) return null
    return AndroidRenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP).asComposeRenderEffect()
}

/**
 * Calcula la razón de contraste WCAG entre dos colores opacos (1.0..21.0).
 */
fun computeWcagContrastRatio(foreground: Color, background: Color): Float {
    val l1 = foreground.luminance()
    val l2 = background.luminance()
    val lighter = maxOf(l1, l2)
    val darker = minOf(l1, l2)
    return (lighter + 0.05f) / (darker + 0.05f)
}

/**
 * Compone un color con alfa sobre un fondo opaco (porter-duff src-over).
 */
fun compositeOver(foreground: Color, alpha: Float, background: Color): Color {
    val a = alpha.coerceIn(0f, 1f)
    val inv = 1f - a
    return Color(
        red = foreground.red * a + background.red * inv,
        green = foreground.green * a + background.green * inv,
        blue = foreground.blue * a + background.blue * inv,
        alpha = 1f
    )
}

/**
 * Calcula el alfa mínimo del tinte necesario para que [contentColor] sobre [tintColor] compuesto
 * encima de [worstCaseBackdrop] alcance al menos [minContrastRatio] (acotado a [maxAlpha]).
 */
fun computeRequiredTintAlphaForContrast(
    tintColor: Color,
    contentColor: Color,
    worstCaseBackdrop: Color,
    baseAlpha: Float,
    minContrastRatio: Float = 4.5f,
    maxAlpha: Float = 0.96f
): Float {
    val safeBase = baseAlpha.coerceIn(0.05f, maxAlpha)
    val safeMax = maxAlpha.coerceIn(safeBase, 1f)
    val currentRatio = computeWcagContrastRatio(contentColor, compositeOver(tintColor, safeBase, worstCaseBackdrop))
    if (currentRatio >= minContrastRatio) return safeBase
    val maxRatio = computeWcagContrastRatio(contentColor, compositeOver(tintColor, safeMax, worstCaseBackdrop))
    if (maxRatio < minContrastRatio) return safeMax
    var lo = safeBase
    var hi = safeMax
    repeat(10) {
        val mid = (lo + hi) * 0.5f
        val ratio = computeWcagContrastRatio(contentColor, compositeOver(tintColor, mid, worstCaseBackdrop))
        if (ratio >= minContrastRatio) hi = mid else lo = mid
    }
    return hi
}

/**
 * Heurística de piso de alfa para superficies de vidrio según polaridad del tema y luminancia estimada del fondo.
 * No garantiza por sí sola contraste WCAG sobre píxeles arbitrarios; combinar con [computeRequiredTintAlphaForContrast].
 */
fun computeGlassContrastTintAlpha(
    baseAlpha: Float,
    isDarkSurface: Boolean,
    isLightWallpaper: Boolean?,
    regionalLuminance: Float? = null
): Float {
    val safeBase = baseAlpha.coerceIn(0.05f, 0.95f)
    val unknownFloor = if (isLightWallpaper == null) {
        if (isDarkSurface) 0.42f else 0.50f
    } else 0f
    val opposingFloor = if (isLightWallpaper != null && isDarkSurface == isLightWallpaper) {
        if (isDarkSurface) 0.48f else 0.56f
    } else 0f
    val midToneFloor = if (regionalLuminance != null && regionalLuminance in 0.10f..0.45f) {
        if (isDarkSurface) 0.44f else 0.52f
    } else 0f
    return maxOf(safeBase, unknownFloor, opposingFloor, midToneFloor).coerceIn(0.05f, 0.95f)
}

@Immutable
data class LiquidCrystalOpticsSpec(
    val opacityFraction: Float,
    val coreFillAlpha: Float,
    val topSpecularAlpha: Float,
    val bottomBounceAlpha: Float,
    val rimCornerHighlightAlpha: Float,
    val rimMinAlpha: Float,
    val innerBevelShadowAlpha: Float,
    val refractionBandFraction: Float
)

/**
 * Calcula las intensidades ópticas del estilo Cristal líquido manteniendo transparencia limpia sin empastar el fondo.
 */
fun computeLiquidCrystalOpticsSpec(
    opacityPercent: Int,
    isDarkSurface: Boolean
): LiquidCrystalOpticsSpec {
    val fraction = opacityPercent.coerceIn(0, 100) / 100f
    val coreFillAlpha = if (isDarkSurface) {
        fraction * 0.32f
    } else {
        fraction * 0.40f
    }
    return LiquidCrystalOpticsSpec(
        opacityFraction = fraction,
        coreFillAlpha = coreFillAlpha,
        topSpecularAlpha = (if (isDarkSurface) 0.28f else 0.50f) * fraction,
        bottomBounceAlpha = (if (isDarkSurface) 0.16f else 0.30f) * fraction,
        rimCornerHighlightAlpha = (if (isDarkSurface) 0.78f else 0.92f) * fraction,
        rimMinAlpha = (if (isDarkSurface) 0.08f else 0.14f) * fraction,
        innerBevelShadowAlpha = (if (isDarkSurface) 0.28f else 0.12f) * fraction,
        refractionBandFraction = 0.18f
    )
}

@Immutable
data class CornerRadiiPx(
    val topStart: Float,
    val topEnd: Float,
    val bottomEnd: Float,
    val bottomStart: Float
)

@Immutable
data class GlassMaterial(
    val style: SurfaceStyle,
    val blurDp: Int,
    val useRefraction: Boolean,
    val baseFillAlpha: Float,
    val optics: LiquidCrystalOpticsSpec
)

/**
 * Unifica los tokens ópticos (blur, refracción, tinte base, borde y especular) en una única fuente de verdad.
 */
internal fun resolveGlassMaterial(
    style: SurfaceStyle,
    blurDp: Int,
    opacityPercent: Int,
    isDarkSurface: Boolean,
    reducedGlass: Boolean,
    hasRealBackdrop: Boolean
): GlassMaterial {
    val optics = computeLiquidCrystalOpticsSpec(opacityPercent = opacityPercent, isDarkSurface = isDarkSurface)
    return when (style) {
        SurfaceStyle.STANDARD -> GlassMaterial(
            style = style,
            blurDp = 0,
            useRefraction = false,
            baseFillAlpha = opacityPercent.coerceIn(0, 100) / 100f,
            optics = optics
        )
        SurfaceStyle.FROSTED -> GlassMaterial(
            style = style,
            blurDp = if (reducedGlass) minOf(blurDp, 8) else blurDp.coerceIn(0, 32),
            useRefraction = false,
            // La disponibilidad del backdrop cambia el blur, no la opacidad elegida por el usuario.
            baseFillAlpha = opacityPercent.coerceIn(0, 100) / 100f,
            optics = optics
        )
        SurfaceStyle.LIQUID_CRYSTAL -> GlassMaterial(
            style = style,
            blurDp = if (reducedGlass) minOf(blurDp, 8) else blurDp.coerceIn(0, 32),
            useRefraction = !reducedGlass && hasRealBackdrop,
            // El fallback conserva la transparencia y solo pierde la refracción real.
            baseFillAlpha = optics.coreFillAlpha,
            optics = optics
        )
    }
}

/**
 * Extrae los 4 radios de esquina efectivos en píxeles para cualquier Shape (CornerBasedShape o formas genéricas).
 */
internal fun resolveShapeCornerRadiiPx(
    shape: Shape,
    size: Size,
    density: Density
): CornerRadiiPx {
    val minSide = min(size.width, size.height).coerceAtLeast(1f)
    val maxRadius = minSide * 0.5f
    return when (shape) {
        is CornerBasedShape -> CornerRadiiPx(
            topStart = shape.topStart.toPx(size, density).coerceIn(0f, maxRadius),
            topEnd = shape.topEnd.toPx(size, density).coerceIn(0f, maxRadius),
            bottomEnd = shape.bottomEnd.toPx(size, density).coerceIn(0f, maxRadius),
            bottomStart = shape.bottomStart.toPx(size, density).coerceIn(0f, maxRadius)
        )
        else -> {
            val uniform = (minSide * 0.28f).coerceIn(0f, maxRadius)
            CornerRadiiPx(uniform, uniform, uniform, uniform)
        }
    }
}

private class BackdropEffectCache {
    var lastBlurPx: Float = -1f
    var lastUseRefraction: Boolean = false
    var lastWidthPx: Float = -1f
    var lastHeightPx: Float = -1f
    var lastCornerRadii: CornerRadiiPx? = null
    var lastDensity: Float = -1f
    var cachedEffect: ComposeRenderEffect? = null
    var refractShader: Any? = null
}

enum class GlassContentKind {
    TEXT_SURFACE,
    ICON_CHROME
}

enum class GlassBackdropZone {
    TOP,
    CENTER,
    BOTTOM
}

internal fun resolveZoneLuminance(
    palette: WallpaperPalette?,
    zone: GlassBackdropZone
): Float? = when (zone) {
    GlassBackdropZone.TOP -> palette?.topLuminance
    GlassBackdropZone.CENTER -> palette?.centerLuminance
    GlassBackdropZone.BOTTOM -> palette?.bottomLuminance
}

internal fun resolveGlassSurfaceTintAlpha(
    contentKind: GlassContentKind,
    tintColor: Color,
    contentColor: Color,
    worstCaseBackdrop: Color,
    heuristicAlpha: Float,
    highContrastText: Boolean
): Float {
    if (contentKind == GlassContentKind.ICON_CHROME && !highContrastText) {
        return heuristicAlpha.coerceIn(0f, 0.96f)
    }
    return computeRequiredTintAlphaForContrast(
        tintColor = tintColor,
        contentColor = contentColor,
        worstCaseBackdrop = worstCaseBackdrop,
        baseAlpha = heuristicAlpha,
        minContrastRatio = if (highContrastText) 7.0f else 4.5f
    )
}

@Composable
fun GlassSurfaceContainer(
    appearance: AppearanceConfig,
    opacityPercent: Int,
    shape: Shape,
    modifier: Modifier = Modifier,
    tonalElevation: Dp = 0.dp,
    shadowElevation: Dp = 0.dp,
    contentKind: GlassContentKind = GlassContentKind.TEXT_SURFACE,
    backdropZone: GlassBackdropZone = GlassBackdropZone.CENTER,
    content: @Composable BoxScope.() -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val isDark = scheme.surface.luminance() < 0.5f

    // Opacidad cero significa superficie invisible en todos los estilos, sin bordes ni sombras residuales.
    if (opacityPercent <= 0) {
        Box(modifier = modifier, content = content)
        return
    }

    when (appearance.surfaceStyle) {
        SurfaceStyle.STANDARD -> Surface(
            shape = shape,
            color = scheme.surface.copy(alpha = opacityPercent.coerceIn(0, 100) / 100f),
            tonalElevation = tonalElevation,
            shadowElevation = shadowElevation,
            modifier = modifier
        ) {
            Box(content = content)
        }

        SurfaceStyle.FROSTED -> {
            val backdropState = LocalGlassBackdropState.current
            val backdropLayer = backdropState?.layer
            val reducedGlass = LocalReducedGlassEffects.current
            val highContrastText = LocalHighContrastText.current
            val palette = LocalWallpaperPalette.current
            val zoneLuminance = resolveZoneLuminance(palette, backdropZone)
            val isLightWall = zoneLuminance?.let { it > 0.32f } ?: palette?.isLightWallpaper
            val material = resolveGlassMaterial(
                style = SurfaceStyle.FROSTED,
                blurDp = appearance.glassBlurDp,
                opacityPercent = opacityPercent,
                isDarkSurface = isDark,
                reducedGlass = reducedGlass,
                hasRealBackdrop = backdropLayer != null
            )
            val requestedFillAlpha = material.baseFillAlpha
            val worstCaseBackdrop = when {
                isLightWall == false -> Color.Black
                zoneLuminance != null && zoneLuminance in 0.10f..0.45f -> Color(0xFF888888)
                else -> Color.White
            }
            val finalAlpha = resolveGlassSurfaceTintAlpha(
                contentKind = contentKind,
                tintColor = scheme.surface,
                contentColor = scheme.onSurface,
                worstCaseBackdrop = worstCaseBackdrop,
                heuristicAlpha = requestedFillAlpha,
                highContrastText = highContrastText
            )
            val frostedFill = scheme.surface.copy(alpha = finalAlpha)
            val glassStrength = opacityPercent.coerceIn(0, 100) / 100f
            val borderMod = Modifier.border(
                1.dp,
                scheme.outlineVariant.copy(alpha = 0.42f * glassStrength),
                shape
            )
            if (backdropLayer != null) {
                BackdropAwareGlassBox(
                    backdropLayer = backdropLayer,
                    blurDp = material.blurDp,
                    useLiquidRefraction = material.useRefraction,
                    shape = shape,
                    tintColor = frostedFill,
                    modifier = modifier
                        .shadow(elevation = shadowElevation, shape = shape)
                        .clip(shape),
                    borderModifier = borderMod,
                    overlayModifier = Modifier,
                    content = content
                )
            } else {
                val meniscusHighlight = Color.White.copy(
                    alpha = (if (isDark) 0.14f else 0.32f) * glassStrength
                )
                val fallbackGradient = Brush.verticalGradient(
                    0.0f to lerp(frostedFill, meniscusHighlight, 0.35f),
                    0.25f to frostedFill,
                    1.0f to frostedFill.copy(alpha = (frostedFill.alpha * 0.92f).coerceIn(0f, 0.96f))
                )
                Box(
                    modifier = modifier
                        .shadow(elevation = shadowElevation, shape = shape)
                        .clip(shape)
                        .background(fallbackGradient, shape)
                        .then(borderMod),
                    content = content
                )
            }
        }

        SurfaceStyle.LIQUID_CRYSTAL -> {
            val wallpaperPalette = LocalWallpaperPalette.current
            val wallpaperAccent = wallpaperPalette?.accentColor ?: scheme.primary
            val reducedGlass = LocalReducedGlassEffects.current
            val highContrastText = LocalHighContrastText.current
            val backdropState = LocalGlassBackdropState.current
            val backdropLayer = backdropState?.layer
            val zoneLuminance = resolveZoneLuminance(wallpaperPalette, backdropZone)
            val isLightWall = zoneLuminance?.let { it > 0.32f } ?: wallpaperPalette?.isLightWallpaper
            val material = resolveGlassMaterial(
                style = SurfaceStyle.LIQUID_CRYSTAL,
                blurDp = appearance.glassBlurDp,
                opacityPercent = opacityPercent,
                isDarkSurface = isDark,
                reducedGlass = reducedGlass,
                hasRealBackdrop = backdropLayer != null
            )
            val optics = material.optics
            val ambientShadow = if (shadowElevation > 0.dp) shadowElevation else 10.dp
            val glassStrength = opacityPercent.coerceIn(0, 100) / 100f

            val baseTintColor = lerp(
                start = if (isDark) scheme.surfaceContainerHigh else Color.White,
                stop = wallpaperAccent,
                fraction = if (isDark) 0.10f else 0.08f
            )
            val requestedFillAlpha = material.baseFillAlpha
            val worstCaseBackdrop = when {
                isLightWall == false -> Color.Black
                zoneLuminance != null && zoneLuminance in 0.10f..0.45f -> Color(0xFF888888)
                else -> Color.White
            }
            val adaptiveAlpha = resolveGlassSurfaceTintAlpha(
                contentKind = contentKind,
                tintColor = baseTintColor,
                contentColor = scheme.onSurface,
                worstCaseBackdrop = worstCaseBackdrop,
                heuristicAlpha = requestedFillAlpha,
                highContrastText = highContrastText
            )
            val tintedGlassBase = baseTintColor.copy(alpha = adaptiveAlpha)

            val surfaceOpticsModifier = if (!reducedGlass) {
                val surfaceShader = remember { RuntimeShader(LIQUID_GLASS_SURFACE_AGSL) }
                val surfaceBrush = remember(surfaceShader) { ShaderBrush(surfaceShader) }
                Modifier.liquidGlassShaderOverlay(
                    shader = surfaceShader,
                    brush = surfaceBrush,
                    optics = optics,
                    accentTint = wallpaperAccent,
                    isDark = isDark,
                    shape = shape
                )
            } else {
                Modifier.liquidGlassFallbackOverlay(
                    optics = optics,
                    accentTint = wallpaperAccent,
                    isDark = isDark,
                    shape = shape
                )
            }

            if (backdropLayer != null) {
                BackdropAwareGlassBox(
                    backdropLayer = backdropLayer,
                    blurDp = material.blurDp,
                    useLiquidRefraction = material.useRefraction,
                    shape = shape,
                    tintColor = tintedGlassBase,
                    modifier = modifier
                        .shadow(
                            elevation = ambientShadow,
                            shape = shape,
                            ambientColor = Color.Black.copy(alpha = 0.34f * glassStrength),
                            spotColor = Color.Black.copy(alpha = 0.42f * glassStrength)
                        )
                        .clip(shape),
                    borderModifier = Modifier,
                    overlayModifier = surfaceOpticsModifier,
                    content = content
                )
            } else {
                Box(
                    modifier = modifier
                        .shadow(
                            elevation = ambientShadow,
                            shape = shape,
                            ambientColor = Color.Black.copy(alpha = 0.30f * glassStrength),
                            spotColor = Color.Black.copy(alpha = 0.38f * glassStrength)
                        )
                        .clip(shape)
                ) {
                    // Capa de fondo dedicada para que el brillo especular quede detrás del contenido
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(tintedGlassBase)
                            .then(surfaceOpticsModifier)
                    )
                    Box(content = content)
                }
            }
        }
    }
}

/**
 * Diálogo flotante dentro de la misma ventana para heredar el backdrop glass real (vidrio/cristal) sin conflicto de swipe.
 */
@Composable
fun LauncherGlassDialogOverlay(
    appearance: AppearanceConfig,
    onDismiss: () -> Unit,
    maxWidthDp: Dp,
    maxHeightDp: Dp,
    modifier: Modifier = Modifier,
    contentAlignment: Alignment = Alignment.Center,
    anchorCenterXDp: Float? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val scrimInteraction = remember { MutableInteractionSource() }
    val panelInteraction = remember { MutableInteractionSource() }
    val isGlass = appearance.surfaceStyle != SurfaceStyle.STANDARD
    val dialogShape = remember { RoundedCornerShape(28.dp) }
    val windowSpec = LocalWindowSpec.current
    val safeBounds = if (windowSpec?.hasVerticalFold == true) {
        resolveSafeOverlayBounds(
            viewportWidthDp = windowSpec.widthDp.toFloat(),
            fold = windowSpec.fold,
            density = windowSpec.density,
            anchorCenterXDp = anchorCenterXDp
        )
    } else {
        null
    }
    val effectiveMaxWidth = if (safeBounds != null) {
        minOf(maxWidthDp, (safeBounds.maxWidthDp - 32f).coerceAtLeast(180f).dp)
    } else {
        maxWidthDp
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .clickable(
                interactionSource = scrimInteraction,
                indication = null,
                onClick = onDismiss
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .then(
                if (safeBounds != null) {
                    Modifier.padding(
                        start = safeBounds.startPaddingDp.dp,
                        end = safeBounds.endPaddingDp.dp
                    )
                } else {
                    Modifier
                }
            )
            .padding(horizontal = 16.dp, vertical = 16.dp),
        contentAlignment = contentAlignment
    ) {
        val panelModifier = Modifier
            .widthIn(max = effectiveMaxWidth)
            .fillMaxWidth()
            .heightIn(max = maxHeightDp)
            .semantics { isTraversalGroup = true }
            .clickable(
                interactionSource = panelInteraction,
                indication = null,
                onClick = {}
            )
        if (isGlass) {
            GlassSurfaceContainer(
                appearance = appearance,
                opacityPercent = appearance.folderOpacityPercent.coerceIn(78, 96),
                shape = dialogShape,
                tonalElevation = 8.dp,
                shadowElevation = 18.dp,
                modifier = panelModifier
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    content = content
                )
            }
        } else {
            Surface(
                shape = dialogShape,
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp,
                shadowElevation = 18.dp,
                modifier = panelModifier
            ) {
                Box(modifier = Modifier.fillMaxWidth(), content = content)
            }
        }
    }
}

@Composable
private fun BackdropAwareGlassBox(
    backdropLayer: GraphicsLayer,
    blurDp: Int,
    useLiquidRefraction: Boolean,
    shape: Shape,
    tintColor: Color,
    modifier: Modifier,
    borderModifier: Modifier,
    overlayModifier: Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val density = LocalDensity.current
    val backdropState = LocalGlassBackdropState.current
    val posInRootState = remember { mutableStateOf(Offset.Zero) }
    val effectCache = remember { BackdropEffectCache() }
    val isPreBlurred = backdropState?.isPreBlurred == true
    val blurPx = if (isPreBlurred) {
        0f
    } else {
        resolveEffectiveBlurPx(blurDp, density.density, downscaleFactor = 1f)
    }

    Box(
        modifier = modifier.onGloballyPositioned { coords ->
            val next = coords.positionInRoot()
            if (posInRootState.value != next) {
                posInRootState.value = next
            }
        }
    ) {
        // Capa 1 (trasera): muestrea el wallpaper en las coordenadas exactas y aplica blur + refracción
        Box(
            modifier = Modifier
                .matchParentSize()
                .clip(shape)
                .graphicsLayer {
                    clip = true
                    val w = size.width
                    val h = size.height
                    val radii = resolveShapeCornerRadiiPx(shape, size, density)
                    val densityVal = density.density
                    if (effectCache.lastBlurPx != blurPx ||
                        effectCache.lastUseRefraction != useLiquidRefraction ||
                        effectCache.lastWidthPx != w ||
                        effectCache.lastHeightPx != h ||
                        effectCache.lastCornerRadii != radii ||
                        effectCache.lastDensity != densityVal
                    ) {
                        effectCache.lastBlurPx = blurPx
                        effectCache.lastUseRefraction = useLiquidRefraction
                        effectCache.lastWidthPx = w
                        effectCache.lastHeightPx = h
                        effectCache.lastCornerRadii = radii
                        effectCache.lastDensity = densityVal
                        effectCache.cachedEffect = buildBackdropRenderEffect(
                            blurPx = blurPx,
                            useLiquidRefraction = useLiquidRefraction,
                            widthPx = w,
                            heightPx = h,
                            cornerRadii = radii,
                            density = densityVal,
                            cache = effectCache
                        )?.asComposeRenderEffect()
                    }
                    renderEffect = effectCache.cachedEffect
                }
                .drawBehind {
                    // Leemos posInRootState y la versión del backdrop solo en fase de dibujo: cero recomposiciones
                    backdropState?.version
                    val origin = backdropState?.originInRoot ?: Offset.Zero
                    val downscale = backdropState?.downscaleFactor ?: 1f
                    val transform = computeBackdropSampleTransform(
                        surfacePosInRoot = posInRootState.value,
                        backdropOriginInRoot = origin,
                        downscaleFactor = downscale
                    )
                    translate(left = transform.tx, top = transform.ty) {
                        if (transform.invScale != 1f) {
                            scale(scale = transform.invScale, pivot = Offset.Zero) {
                                drawLayer(backdropLayer)
                            }
                        } else {
                            drawLayer(backdropLayer)
                        }
                    }
                }
        )
        // Capa 2 (intermedia): tinte translúcido encima del backdrop ya desenfocado + brillo especular + borde
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(tintColor, shape)
                .then(overlayModifier)
                .then(borderModifier)
        )
        // Capa 3 (frontal): contenido nítido sin desenfoque
        Box(content = content)
    }
}

private fun buildBackdropRenderEffect(
    blurPx: Float,
    useLiquidRefraction: Boolean,
    widthPx: Float,
    heightPx: Float,
    cornerRadii: CornerRadiiPx,
    density: Float,
    cache: BackdropEffectCache
): AndroidRenderEffect? {
    val blurEffect = if (blurPx >= 0.5f) {
        AndroidRenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP)
    } else {
        null
    }

    if (!useLiquidRefraction ||
        widthPx < 4f ||
        heightPx < 4f
    ) {
        return blurEffect
    }

    val shader = (cache.refractShader as? RuntimeShader)
        ?: RuntimeShader(LIQUID_GLASS_REFRACT_BACKDROP_AGSL).also { cache.refractShader = it }

    shader.apply {
        val maxR = min(widthPx, heightPx) * 0.5f
        setFloatUniform("resolution", widthPx, heightPx)
        setFloatUniform(
            "cornerRadii",
            min(cornerRadii.topEnd, maxR),
            min(cornerRadii.bottomEnd, maxR),
            min(cornerRadii.topStart, maxR),
            min(cornerRadii.bottomStart, maxR)
        )
        setFloatUniform("density", density.coerceAtLeast(1f))
    }
    val refractEffect = AndroidRenderEffect.createRuntimeShaderEffect(shader, "backdrop")
    return if (blurEffect != null) {
        AndroidRenderEffect.createChainEffect(refractEffect, blurEffect)
    } else {
        refractEffect
    }
}

private fun Modifier.liquidGlassShaderOverlay(
    shader: RuntimeShader,
    brush: ShaderBrush,
    optics: LiquidCrystalOpticsSpec,
    accentTint: Color,
    isDark: Boolean,
    shape: Shape
): Modifier = drawWithCache {
    val w = size.width.coerceAtLeast(1f)
    val h = size.height.coerceAtLeast(1f)
    val radii = resolveShapeCornerRadiiPx(shape, size, this)
    val outline = shape.createOutline(size, layoutDirection, this)
    shader.apply {
        setFloatUniform("resolution", w, h)
        setFloatUniform("cornerRadii", radii.topEnd, radii.bottomEnd, radii.topStart, radii.bottomStart)
        setFloatUniform("density", density.coerceAtLeast(1f))
        setFloatUniform("topSpecular", optics.topSpecularAlpha)
        setFloatUniform("bottomBounce", optics.bottomBounceAlpha)
        setFloatUniform("rimHighlight", optics.rimCornerHighlightAlpha)
        setFloatUniform("rimMin", optics.rimMinAlpha)
        setFloatUniform("innerShadow", optics.innerBevelShadowAlpha)
        setFloatUniform("accentColor", accentTint.red, accentTint.green, accentTint.blue)
        setFloatUniform("isDark", if (isDark) 1f else 0f)
    }
    onDrawWithContent {
        drawContent()
        drawOutline(outline = outline, brush = brush)
    }
}

private fun Modifier.liquidGlassFallbackOverlay(
    optics: LiquidCrystalOpticsSpec,
    accentTint: Color,
    isDark: Boolean,
    shape: Shape
): Modifier = drawWithCache {
    val w = size.width.coerceAtLeast(1f)
    val h = size.height.coerceAtLeast(1f)
    val outline = shape.createOutline(size, layoutDirection, this)
    val domeBrush = Brush.radialGradient(
        colors = listOf(
            Color.White.copy(alpha = optics.topSpecularAlpha * 0.72f),
            accentTint.copy(alpha = (if (isDark) 0.06f else 0.08f) * optics.opacityFraction),
            Color.White.copy(alpha = optics.bottomBounceAlpha * 0.45f)
        ),
        center = Offset(w * 0.24f, -h * 0.15f),
        radius = maxOf(w, h) * 0.92f
    )
    val meniscusBrush = Brush.verticalGradient(
        0.0f to Color.White.copy(alpha = optics.topSpecularAlpha * 0.60f),
        0.26f to Color.Transparent,
        0.78f to Color.Transparent,
        1.0f to Color.White.copy(alpha = optics.bottomBounceAlpha * 0.65f)
    )
    // Borde especular en diagonal 45°: brillo intenso arriba-izquierda y rebote abajo-derecha
    val rimBrush = Brush.linearGradient(
        colors = listOf(
            Color.White.copy(alpha = optics.rimCornerHighlightAlpha),
            Color(0xFFD6F2FF).copy(alpha = optics.rimMinAlpha + 0.12f * optics.opacityFraction),
            Color.White.copy(alpha = optics.rimMinAlpha),
            lerp(Color.White, accentTint, 0.22f).copy(alpha = optics.rimCornerHighlightAlpha * 0.76f)
        ),
        start = Offset.Zero,
        end = Offset(w, h)
    )
    val innerBevelColor = Color.Black.copy(alpha = optics.innerBevelShadowAlpha * 0.55f)
    val rimStroke = Stroke(width = 1.35.dp.toPx())
    val innerStroke = Stroke(width = 2.0.dp.toPx())

    onDrawWithContent {
        drawOutline(outline = outline, brush = domeBrush)
        drawOutline(outline = outline, brush = meniscusBrush)
        drawContent()
        drawOutline(outline = outline, color = innerBevelColor, style = innerStroke)
        drawOutline(outline = outline, brush = rimBrush, style = rimStroke)
    }
}.clip(shape)

/**
 * Shader AGSL que refracta los bordes del fondo detras de la capsula y realza la saturacion optica.
 */
internal const val LIQUID_GLASS_REFRACT_BACKDROP_AGSL = """
uniform shader backdrop;
uniform float2 resolution;
uniform float4 cornerRadii;
uniform float density;

float sdRoundedBox(float2 p, float2 b, float4 r) {
    float2 rr = (p.x > 0.0) ? r.xy : r.zw;
    float cornerR = (p.y > 0.0) ? rr.y : rr.x;
    float2 q = abs(p) - b + float2(cornerR);
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - cornerR;
}

float2 sdGradient(float2 p, float2 b, float4 r, float eps) {
    float dx = sdRoundedBox(p + float2(eps, 0.0), b, r) - sdRoundedBox(p - float2(eps, 0.0), b, r);
    float dy = sdRoundedBox(p + float2(0.0, eps), b, r) - sdRoundedBox(p - float2(0.0, eps), b, r);
    float2 g = float2(dx, dy);
    float len = max(length(g), 0.0001);
    return g / len;
}

half4 main(float2 fragCoord) {
    float safeDensity = max(density, 1.0);
    float2 halfSize = resolution * 0.5;
    float2 p = fragCoord - halfSize;
    float maxR = min(halfSize.x, halfSize.y);
    float4 r = min(cornerRadii, float4(maxR));
    float d = sdRoundedBox(p, halfSize, r);

    // Banda optica curva escalada por densidad donde la lente desvia la luz
    float minBand = 5.5 * safeDensity;
    float maxBand = 15.0 * safeDensity;
    float band = clamp(min(halfSize.x, halfSize.y) * 0.34, minBand, maxBand);
    float edgeT = clamp(1.0 - clamp(-d, 0.0, band) / max(band, 0.001), 0.0, 1.0);
    float lensCurve = edgeT * edgeT * (3.0 - 2.0 * edgeT);

    float2 normal = sdGradient(p, halfSize, r, 0.75 * safeDensity);
    float disp = lensCurve * (5.2 * safeDensity);
    float chroma = lensCurve * (0.85 * safeDensity);

    float2 uvBase = clamp(fragCoord - normal * disp, float2(0.0), resolution - float2(1.0));
    float2 uvR = clamp(uvBase - normal * chroma, float2(0.0), resolution - float2(1.0));
    float2 uvB = clamp(uvBase + normal * chroma, float2(0.0), resolution - float2(1.0));

    half rCh = backdrop.eval(uvR).r;
    half4 baseSample = backdrop.eval(uvBase);
    half bCh = backdrop.eval(uvB).b;

    half3 rgb = half3(rCh, baseSample.g, bCh);
    // Vibrancy optica sutil para evitar ruido visual detras del texto
    half luma = dot(rgb, half3(0.299, 0.587, 0.114));
    rgb = clamp(mix(half3(luma), rgb, 1.08), 0.0, 1.0);
    return half4(rgb, baseSample.a);
}
"""

/**
 * Shader AGSL para la superficie del Cristal liquido: menisco curvo, bisel interno,
 * destellos especulares en esquinas opuestas (~315° y ~135°) y dispersion prismatica en el filo.
 */
internal const val LIQUID_GLASS_SURFACE_AGSL = """
uniform float2 resolution;
uniform float4 cornerRadii;
uniform float density;
uniform float topSpecular;
uniform float bottomBounce;
uniform float rimHighlight;
uniform float rimMin;
uniform float innerShadow;
uniform float3 accentColor;
uniform float isDark;

float sdRoundedBox(float2 p, float2 b, float4 r) {
    float2 rr = (p.x > 0.0) ? r.xy : r.zw;
    float cornerR = (p.y > 0.0) ? rr.y : rr.x;
    float2 q = abs(p) - b + float2(cornerR);
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - cornerR;
}

float2 sdGradient(float2 p, float2 b, float4 r, float eps) {
    float dx = sdRoundedBox(p + float2(eps, 0.0), b, r) - sdRoundedBox(p - float2(eps, 0.0), b, r);
    float dy = sdRoundedBox(p + float2(0.0, eps), b, r) - sdRoundedBox(p - float2(0.0, eps), b, r);
    float2 g = float2(dx, dy);
    return g / max(length(g), 0.0001);
}

half4 main(float2 fragCoord) {
    float safeDensity = max(density, 1.0);
    float2 halfSize = resolution * 0.5;
    float2 p = fragCoord - halfSize;
    float maxR = min(halfSize.x, halfSize.y);
    float4 r = min(cornerRadii, float4(maxR));
    float d = sdRoundedBox(p, halfSize, r);
    if (d > 0.5) {
        return half4(0.0);
    }

    float inward = max(-d, 0.0);
    float2 normal = sdGradient(p, halfSize, r, 0.6 * safeDensity);
    float2 uv = fragCoord / resolution;

    // 1. Brillo curvo de domo (parte superior + caustica suave en el borde inferior)
    float domeTop = (1.0 - smoothstep(0.0, 0.45, uv.y)) * (1.0 - smoothstep(0.15, 0.95, abs(uv.x - 0.38))) * (topSpecular * 0.55);
    float causticBand = 10.0 * safeDensity;
    float causticMask = (1.0 - smoothstep(0.0, causticBand, inward)) * smoothstep(0.62, 1.0, uv.y) * (bottomBounce * 0.75);

    // 2. Bisel hundido interno apenas adentro del borde para dar espesor 3D de vidrio
    float grooveCenter = 1.6 * safeDensity;
    float grooveWidth = 0.85 * safeDensity;
    float groove = exp(-pow((inward - grooveCenter) / max(grooveWidth, 0.5), 2.0)) * innerShadow * 0.45;

    // 3. Luz especular direccional en el filo exterior (picos en arriba-izq y abajo-der)
    float2 lightDir = normalize(float2(-0.72, -0.69));
    float primaryDot = max(dot(normal, lightDir), 0.0);
    float secondaryDot = max(dot(normal, -lightDir), 0.0);
    float directionalFactor = clamp(pow(primaryDot, 2.2) + 0.62 * pow(secondaryDot, 2.6), 0.0, 1.0);
    float rimMask = 1.0 - smoothstep(0.35 * safeDensity, 1.35 * safeDensity, inward);
    float rimIntensity = mix(rimMin, rimHighlight, directionalFactor) * rimMask;

    // Dispersion prismatica muy sutil en el borde curvo (celeste frio vs blanco calido)
    float3 coolRim = float3(0.76, 0.93, 1.0);
    float3 warmRim = mix(float3(1.0, 0.95, 0.98), accentColor, 0.25);
    float3 rimColor = mix(warmRim, coolRim, clamp(primaryDot, 0.0, 1.0));

    float3 specularColor = float3(1.0) * (domeTop + causticMask) + rimColor * rimIntensity;
    float alpha = clamp(domeTop + causticMask + rimIntensity + groove * 0.5, 0.0, 0.95);

    // Restamos levemente luz en el surco interno y garantizamos alpha premultiplicado valido (rgb <= alpha)
    float3 finalRgb = specularColor - float3(groove * (isDark > 0.5 ? 0.85 : 0.45));
    finalRgb = clamp(finalRgb, float3(0.0), float3(alpha));
    return half4(finalRgb, alpha);
}
"""
