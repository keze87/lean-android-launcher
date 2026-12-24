/**
 * Qué hace: Dibuja un ícono de app con forma adaptable uniforme (vía AdaptiveIconCache) y etiqueta opcional.
 * Cómo se usa: Usar en HomeGridPage, PersistentDock, FolderOverlay y AppSearchOverlay.
 */
package ar.carpincho.launcher.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ar.carpincho.launcher.data.apps.AdaptiveIconCache
import ar.carpincho.launcher.data.apps.IconLoadPriority
import ar.carpincho.launcher.data.apps.IconLoader
import ar.carpincho.launcher.data.apps.IconResult
import ar.carpincho.launcher.data.apps.IconRevisionsSnapshot
import ar.carpincho.launcher.domain.model.IconShape
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@Immutable
data class IconThemeColors(
    val themedBgColor: Int,
    val themedFgColor: Int,
    val legacyBgColor: Int
)

val LocalIconThemeColors = staticCompositionLocalOf<IconThemeColors?> { null }

val LocalIconRevisions = compositionLocalOf<IconRevisionsSnapshot?> { null }

data class IconVisualKey(
    val componentKey: String,
    val iconShape: IconShape,
    val useThemedIcons: Boolean,
    val themedBgColor: Int,
    val themedFgColor: Int,
    val legacyBgColor: Int = 0,
    val targetPx: Int = 192
)

internal fun buildIconVisualKey(
    componentKey: String,
    iconShape: IconShape,
    useThemedIcons: Boolean,
    themedBgColor: Int,
    themedFgColor: Int,
    legacyBgColor: Int,
    targetPx: Int,
    isThemeIndependent: Boolean
): IconVisualKey = IconVisualKey(
    componentKey = componentKey,
    iconShape = iconShape,
    useThemedIcons = useThemedIcons,
    themedBgColor = if (useThemedIcons) themedBgColor else 0,
    themedFgColor = if (useThemedIcons) themedFgColor else 0,
    legacyBgColor = if (isThemeIndependent) 0 else legacyBgColor,
    targetPx = targetPx
)

data class IconSlotSnapshot<V : Any>(
    val visualKey: IconVisualKey? = null,
    val displayed: V? = null
)

/**
 * Resuelve el estado del slot al cambiar la clave visual o el caché sincrónico:
 * preserva el bitmap si la clave visual no cambió y lo limpia inmediatamente si cambió.
 */
internal fun <V : Any> resolveIconSlotForKeyChange(
    current: IconSlotSnapshot<V>,
    nextKey: IconVisualKey,
    cached: V?
): IconSlotSnapshot<V> = when {
    cached != null -> IconSlotSnapshot(visualKey = nextKey, displayed = cached)
    current.visualKey == nextKey -> current
    current.visualKey?.componentKey == nextKey.componentKey && current.displayed != null ->
        IconSlotSnapshot(visualKey = nextKey, displayed = current.displayed)
    else -> IconSlotSnapshot(visualKey = nextKey, displayed = null)
}

/**
 * Aplica un bitmap cargado asíncronamente solo si la clave visual sigue vigente.
 */
internal fun <V : Any> resolveIconSlotLoaded(
    current: IconSlotSnapshot<V>,
    loadedForKey: IconVisualKey,
    loadedValue: V?
): IconSlotSnapshot<V> {
    if (loadedValue == null) return current
    if (current.visualKey != null && current.visualKey != loadedForKey) return current
    return IconSlotSnapshot(visualKey = loadedForKey, displayed = loadedValue)
}

internal fun resolvePlaceholderFontSizeSp(sizeDp: Float): Float? =
    if (sizeDp < 24f) null else (sizeDp * 0.36f).coerceIn(8f, 28f)

@Composable
fun AppIconImage(
    componentKey: String,
    label: String,
    iconCache: IconLoader,
    iconShape: IconShape,
    useThemedIcons: Boolean,
    size: Dp,
    modifier: Modifier = Modifier,
    showContentDescription: Boolean = true,
    priority: IconLoadPriority = IconLoadPriority.VISIBLE_HOME,
    revisionOverride: Long? = null,
    decodeSizeDp: Dp = size
) {
    val providedThemeColors = LocalIconThemeColors.current
    val effectiveThemedBg: Int
    val effectiveThemedFg: Int
    val legacyBg: Int
    if (providedThemeColors != null) {
        effectiveThemedBg = if (useThemedIcons) providedThemeColors.themedBgColor else 0
        effectiveThemedFg = if (useThemedIcons) providedThemeColors.themedFgColor else 0
        legacyBg = providedThemeColors.legacyBgColor
    } else {
        val colorScheme = MaterialTheme.colorScheme
        effectiveThemedBg = if (useThemedIcons) colorScheme.primaryContainer.toArgb() else 0
        effectiveThemedFg = if (useThemedIcons) colorScheme.onPrimaryContainer.toArgb() else 0
        legacyBg = colorScheme.surfaceVariant.toArgb()
    }
    val rawTargetPx = with(LocalDensity.current) { decodeSizeDp.roundToPx() }
    val targetPx = iconCache.quantizeSizePx(rawTargetPx)

    val hoistedRevisions = LocalIconRevisions.current
    val packageRevision: Long = if (revisionOverride != null) {
        revisionOverride
    } else if (hoistedRevisions != null) {
        val packageName = remember(componentKey) { componentKey.substringBefore('/') }
        hoistedRevisions.revisionFor(packageName)
    } else {
        val packageName = remember(componentKey) { componentKey.substringBefore('/') }
        val revisionFlow = remember(iconCache, packageName) { iconCache.observeRevision(packageName) }
        val initialRevision = remember(iconCache, packageName) { iconCache.currentRevision(packageName) }
        val collected by revisionFlow.collectAsStateWithLifecycle(initialValue = initialRevision)
        collected
    }

    val isThemeIndependent = iconCache.isThemeIndependent(componentKey)
    val effectiveLegacyBg = if (isThemeIndependent) 0 else legacyBg
    val visualKey = remember(
        componentKey,
        iconShape,
        useThemedIcons,
        effectiveThemedBg,
        effectiveThemedFg,
        effectiveLegacyBg,
        targetPx,
        isThemeIndependent
    ) {
        buildIconVisualKey(
            componentKey = componentKey,
            iconShape = iconShape,
            useThemedIcons = useThemedIcons,
            themedBgColor = effectiveThemedBg,
            themedFgColor = effectiveThemedFg,
            legacyBgColor = effectiveLegacyBg,
            targetPx = targetPx,
            isThemeIndependent = isThemeIndependent
        )
    }

    val cachedSync = remember(visualKey, packageRevision) {
        iconCache.getCached(
            componentKey = componentKey,
            shape = iconShape,
            useThemedIcons = useThemedIcons,
            themedBgColor = effectiveThemedBg,
            themedFgColor = effectiveThemedFg,
            legacyBgColor = effectiveLegacyBg,
            sizePx = targetPx
        )
    }

    var asyncSlot by remember { mutableStateOf(IconSlotSnapshot<ImageBitmap>()) }
    var needsRetryOnStart by remember(visualKey) { mutableStateOf(false) }
    var resumeRetryTick by remember(visualKey) { mutableIntStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, needsRetryOnStart) {
        if (!needsRetryOnStart) return@DisposableEffect onDispose {}
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) {
                resumeRetryTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val loadedFromCache = cachedSync != null
    val reducedMotion = LocalReducedMotion.current
    val iconAlpha = remember(visualKey) { Animatable(if (loadedFromCache || reducedMotion) 1f else 0f) }

    // Composición 100% pura: conservamos el bitmap previo del mismo componentKey mientras carga la nueva variante
    val loaded = cachedSync ?: asyncSlot.takeIf {
        it.visualKey == visualKey || it.visualKey?.componentKey == componentKey
    }?.displayed

    LaunchedEffect(visualKey, packageRevision, resumeRetryTick) {
        asyncSlot = resolveIconSlotForKeyChange(asyncSlot, visualKey, cachedSync)
        if (cachedSync != null) {
            needsRetryOnStart = false
            iconAlpha.snapTo(1f)
            return@LaunchedEffect
        }
        var loadedIcon: ImageBitmap? = null
        var retryAttempt = 0
        var staleAttempt = 0
        while (isActive && loadedIcon == null && retryAttempt <= 2) {
            val result = iconCache.loadIconResult(
                componentKey = componentKey,
                shape = iconShape,
                useThemedIcons = useThemedIcons,
                themedBgColor = effectiveThemedBg,
                themedFgColor = effectiveThemedFg,
                legacyBgColor = effectiveLegacyBg,
                sizePx = targetPx,
                priority = priority
            )
            when (result) {
                is IconResult.Loaded -> {
                    needsRetryOnStart = false
                    loadedIcon = result.value
                }
                is IconResult.Stale -> {
                    if (staleAttempt < 4) {
                        staleAttempt++
                        continue
                    }
                    needsRetryOnStart = true
                    break
                }
                is IconResult.Fallback -> {
                    // Mostramos el glifo temporal, pero marcamos reintento para recuperar el ícono real
                    needsRetryOnStart = true
                    asyncSlot = resolveIconSlotLoaded(asyncSlot, visualKey, result.value)
                    iconAlpha.snapTo(1f)
                    if (retryAttempt < 2 && isActive) {
                        val backoffMs = if (retryAttempt == 0) 1_500L else 5_000L
                        retryAttempt++
                        delay(backoffMs)
                    } else {
                        break
                    }
                }
                is IconResult.Failed -> {
                    needsRetryOnStart = true
                    val backoffMs = result.retryAfterMs?.coerceIn(250L, 5_000L)
                        ?: if (retryAttempt == 0) 1_500L else 5_000L
                    if (retryAttempt < 2 && isActive) {
                        retryAttempt++
                        delay(backoffMs)
                    } else {
                        break
                    }
                }
            }
        }
        if (isActive && loadedIcon != null) {
            asyncSlot = resolveIconSlotLoaded(asyncSlot, visualKey, loadedIcon)
            if (reducedMotion) {
                iconAlpha.snapTo(1f)
            } else {
                iconAlpha.animateTo(1f, animationSpec = tween(durationMillis = 120))
            }
        }
    }

    if (loaded != null) {
        Image(
            bitmap = loaded,
            contentDescription = if (showContentDescription) label else null,
            filterQuality = FilterQuality.Medium,
            modifier = modifier
                .size(size)
                .graphicsLayer { alpha = if (loadedFromCache) 1f else iconAlpha.value }
        )
    } else {
        val placeholderShape = iconShapeToComposeShape(iconShape)
        val placeholderFontSp = resolvePlaceholderFontSizeSp(size.value)
        Box(
            modifier = modifier
                .size(size)
                .clip(placeholderShape)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f), placeholderShape),
            contentAlignment = Alignment.Center
        ) {
            if (placeholderFontSp != null) {
                Text(
                    text = label.firstOrNull()?.uppercase() ?: "",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = placeholderFontSp.sp
                )
            }
        }
    }
}

@Composable
fun AppIconTile(
    componentKey: String,
    label: String,
    iconCache: IconLoader,
    iconShape: IconShape,
    useThemedIcons: Boolean,
    iconSize: Dp,
    labelGap: Dp,
    showLabel: Boolean,
    modifier: Modifier = Modifier,
    labelColor: Color = Color.White,
    shadowAlpha: Float = 0.75f,
    labelMaxLines: Int = 1,
    labelFontSp: Float = 12f,
    priority: IconLoadPriority = IconLoadPriority.VISIBLE_HOME
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        AppIconImage(
            componentKey = componentKey,
            label = label,
            iconCache = iconCache,
            iconShape = iconShape,
            useThemedIcons = useThemedIcons,
            size = iconSize,
            showContentDescription = !showLabel,
            priority = priority
        )
        if (showLabel) {
            Spacer(modifier = Modifier.height(labelGap))
            OutlinedIconLabel(
                text = label,
                textColor = labelColor,
                shadowAlpha = shadowAlpha,
                maxLines = labelMaxLines,
                fontSizeSp = labelFontSp
            )
        }
    }
}

/**
 * Calcula la opacidad del halo oscuro alrededor de etiquetas claras para sostener legibilidad sobre fondos brillantes como nieve.
 */
internal fun resolveLabelHaloAlpha(
    textColor: Color,
    shadowAlpha: Float
): Float {
    if (textColor.luminance() <= 0.5f) return 0f
    val clampedShadow = shadowAlpha.coerceIn(0f, 1f)
    return when {
        clampedShadow >= 0.85f -> 0.52f
        clampedShadow >= 0.72f -> 0.34f
        else -> 0.18f
    }
}

@Composable
fun OutlinedIconLabel(
    text: String,
    textColor: Color = Color.White,
    modifier: Modifier = Modifier,
    shadowAlpha: Float = 0.75f,
    maxLines: Int = 1,
    fontSizeSp: Float = 12f
) {
    val haloAlpha = resolveLabelHaloAlpha(textColor = textColor, shadowAlpha = shadowAlpha)
    val strokeWidthPx = with(LocalDensity.current) { 2.2.dp.toPx() }
    val safeMaxLines = maxLines.coerceAtLeast(1)
    val baseStyle = TextStyle(
        color = textColor,
        fontSize = fontSizeSp.sp,
        lineHeight = (fontSizeSp + 2f).sp,
        fontWeight = FontWeight.Normal,
        shadow = androidx.compose.ui.graphics.Shadow(
            color = Color.Black.copy(alpha = shadowAlpha.coerceIn(0f, 1f)),
            offset = Offset(0f, 1.5f),
            blurRadius = if (shadowAlpha >= 0.85f) 6f else 3f
        )
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 3.dp, vertical = 1.dp),
        contentAlignment = Alignment.Center
    ) {
        if (haloAlpha > 0f) {
            Text(
                text = text,
                maxLines = safeMaxLines,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                style = baseStyle.copy(
                    color = Color.Black.copy(alpha = haloAlpha),
                    shadow = null,
                    drawStyle = Stroke(width = strokeWidthPx, join = StrokeJoin.Round)
                ),
                modifier = Modifier.padding(horizontal = 2.dp)
            )
        }
        Text(
            text = text,
            maxLines = safeMaxLines,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            style = baseStyle,
            modifier = Modifier.padding(horizontal = 2.dp)
        )
    }
}
