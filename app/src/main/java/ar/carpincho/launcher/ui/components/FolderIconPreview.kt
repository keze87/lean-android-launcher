/**
 * Qué hace: Renderiza la vista previa de una carpeta mostrando hasta 9 íconos internos dentro de un contenedor adaptable con óptica glass.
 * Cómo se usa: Colocar en HomeGridPage y PersistentDock para GridItem.FolderItem y DockItem.DockFolder.
 */
package ar.carpincho.launcher.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ar.carpincho.launcher.data.apps.AdaptiveIconCache
import ar.carpincho.launcher.data.apps.IconLoadPriority
import ar.carpincho.launcher.data.apps.IconLoader
import ar.carpincho.launcher.domain.model.AppSortMode
import ar.carpincho.launcher.domain.model.AppearanceConfig
import ar.carpincho.launcher.domain.model.IconShape
import ar.carpincho.launcher.domain.model.InstalledApp
import ar.carpincho.launcher.domain.model.SurfaceStyle
import ar.carpincho.launcher.ui.theme.LocalWallpaperPalette
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentMapOf

@Immutable
data class FolderTileGlassSpec(
    val coreAlpha: Float,
    val showGlassRim: Boolean,
    val showDiagonalSpecular: Boolean,
    val rimHighlightAlpha: Float,
    val rimMinAlpha: Float,
    val topMeniscusAlpha: Float
)

@Immutable
data class FolderTileContrastSpec(
    val effectiveCoreAlpha: Float,
    val borderWidthDp: Float,
    val borderColor: Color
)

/**
 * Refuerza opacidad y contorno de carpetas cerradas sobre fondos brillantes (como nieve) para preservar su silueta.
 */
internal fun resolveFolderTileContrastSpec(
    appearance: AppearanceConfig,
    isDarkTheme: Boolean,
    isLightWallpaper: Boolean?,
    baseCoreAlpha: Float
): FolderTileContrastSpec {
    val lightBg = isLightWallpaper == true
    val effectiveAlpha = when {
        appearance.surfaceStyle == SurfaceStyle.STANDARD && lightBg && !isDarkTheme ->
            maxOf(baseCoreAlpha, 0.72f)
        appearance.surfaceStyle == SurfaceStyle.STANDARD ->
            maxOf(baseCoreAlpha, 0.60f)
        lightBg && !isDarkTheme ->
            maxOf(baseCoreAlpha, 0.54f)
        lightBg ->
            maxOf(baseCoreAlpha, 0.58f)
        else -> baseCoreAlpha
    }.coerceIn(0.14f, 0.88f)
    val borderColor = when {
        lightBg && !isDarkTheme -> Color(0xFF1A1E24).copy(alpha = 0.22f)
        lightBg -> Color.Black.copy(alpha = 0.24f)
        !isDarkTheme -> Color.Black.copy(alpha = 0.14f)
        else -> Color.White.copy(alpha = 0.26f)
    }
    return FolderTileContrastSpec(
        effectiveCoreAlpha = effectiveAlpha,
        borderWidthDp = 1.0f,
        borderColor = borderColor
    )
}

/**
 * Calcula los parámetros ópticos livianos de una carpeta cerrada sin usar RenderEffect por celda.
 */
fun computeFolderTileGlassSpec(
    appearance: AppearanceConfig,
    isDark: Boolean,
    reducedGlass: Boolean = false
): FolderTileGlassSpec {
    val opacityFrac = appearance.folderOpacityPercent.coerceIn(20, 100) / 100f
    return when (appearance.surfaceStyle) {
        SurfaceStyle.STANDARD -> FolderTileGlassSpec(
            coreAlpha = 0.44f,
            showGlassRim = false,
            showDiagonalSpecular = false,
            rimHighlightAlpha = 0.22f,
            rimMinAlpha = 0.22f,
            topMeniscusAlpha = 0f
        )

        SurfaceStyle.FROSTED -> {
            val baseAlpha = (0.18f + opacityFrac * 0.34f).coerceIn(0.18f, 0.56f)
            FolderTileGlassSpec(
                coreAlpha = if (reducedGlass) maxOf(baseAlpha, 0.86f) else baseAlpha,
                showGlassRim = !reducedGlass,
                showDiagonalSpecular = false,
                rimHighlightAlpha = if (isDark) 0.38f else 0.52f,
                rimMinAlpha = if (isDark) 0.14f else 0.20f,
                topMeniscusAlpha = if (isDark) 0.14f else 0.22f
            )
        }

        SurfaceStyle.LIQUID_CRYSTAL -> {
            val baseAlpha = (0.14f + opacityFrac * 0.24f).coerceIn(0.14f, 0.42f)
            FolderTileGlassSpec(
                coreAlpha = if (reducedGlass) maxOf(baseAlpha, 0.86f) else baseAlpha,
                showGlassRim = !reducedGlass,
                showDiagonalSpecular = !reducedGlass,
                rimHighlightAlpha = if (isDark) 0.72f else 0.88f,
                rimMinAlpha = if (isDark) 0.12f else 0.20f,
                topMeniscusAlpha = if (isDark) 0.26f else 0.42f
            )
        }
    }
}

private val CarpinchoSquircleShape: Shape = GenericShape { size, _ ->
    val w = size.width
    val h = size.height
    val halfW = w / 2f
    val halfH = h / 2f
    val ctrlX = w * AdaptiveIconCache.SQUIRCLE_CONTROL_FACTOR
    val ctrlY = h * AdaptiveIconCache.SQUIRCLE_CONTROL_FACTOR
    moveTo(halfW, 0f)
    cubicTo(w - ctrlX, 0f, w, ctrlY, w, halfH)
    cubicTo(w, h - ctrlY, w - ctrlX, h, halfW, h)
    cubicTo(ctrlX, h, 0f, h - ctrlY, 0f, halfH)
    cubicTo(0f, ctrlY, ctrlX, 0f, halfW, 0f)
    close()
}

fun iconShapeToComposeShape(iconShape: IconShape): Shape = when (iconShape) {
    IconShape.CIRCLE -> CircleShape
    IconShape.SQUIRCLE -> CarpinchoSquircleShape
    IconShape.ROUNDED_SQUARE -> RoundedCornerShape(percent = 24)
    IconShape.TEARDROP -> RoundedCornerShape(
        topStartPercent = 48,
        topEndPercent = 48,
        bottomEndPercent = 14,
        bottomStartPercent = 48
    )
    IconShape.HEXAGON -> GenericShape { size, _ ->
        val halfW = size.width / 2f
        val halfH = size.height / 2f
        val rx = halfW * 0.96f
        val ry = halfH * 0.96f
        for (i in 0 until 6) {
            val angle = Math.toRadians((60.0 * i) - 30.0)
            val x = halfW + (rx * kotlin.math.cos(angle)).toFloat()
            val y = halfH + (ry * kotlin.math.sin(angle)).toFloat()
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }
    IconShape.PILL -> RoundedCornerShape(percent = 36)
    IconShape.COOKIE -> GenericShape { size, _ ->
        val halfW = size.width / 2f
        val halfH = size.height / 2f
        val baseX = halfW * 0.88f
        val baseY = halfH * 0.88f
        val amp = 0.08f
        val steps = 64
        for (i in 0 until steps) {
            val theta = (2.0 * Math.PI * i) / steps
            val wave = kotlin.math.cos(8.0 * theta).toFloat()
            val x = halfW + (baseX + halfW * amp * wave) * kotlin.math.cos(theta).toFloat()
            val y = halfH + (baseY + halfH * amp * wave) * kotlin.math.sin(theta).toFloat()
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }
    IconShape.DIAMOND -> GenericShape { size, _ ->
        val halfW = size.width / 2f
        val halfH = size.height / 2f
        val insetX = size.width * 0.04f
        val insetY = size.height * 0.04f
        moveTo(halfW, insetY)
        lineTo(size.width - insetX, halfH)
        lineTo(halfW, size.height - insetY)
        lineTo(insetX, halfH)
        close()
    }
    IconShape.PENTAGON -> GenericShape { size, _ ->
        val halfW = size.width / 2f
        val halfH = size.height / 2f
        val rx = halfW * 0.96f
        val ry = halfH * 0.96f
        for (i in 0 until 5) {
            val angle = Math.toRadians((72.0 * i) - 90.0)
            val x = halfW + (rx * kotlin.math.cos(angle)).toFloat()
            val y = halfH + (ry * kotlin.math.sin(angle)).toFloat()
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }
    IconShape.OCTAGON -> GenericShape { size, _ ->
        val halfW = size.width / 2f
        val halfH = size.height / 2f
        val rx = halfW * 0.96f
        val ry = halfH * 0.96f
        for (i in 0 until 8) {
            val angle = Math.toRadians((45.0 * i) - 22.5)
            val x = halfW + (rx * kotlin.math.cos(angle)).toFloat()
            val y = halfH + (ry * kotlin.math.sin(angle)).toFloat()
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }
    IconShape.HEART -> GenericShape { size, _ ->
        val w = size.width
        val h = size.height
        moveTo(w * 0.50f, h * 0.90f)
        cubicTo(w * 0.14f, h * 0.66f, w * 0.04f, h * 0.42f, w * 0.12f, h * 0.24f)
        cubicTo(w * 0.20f, h * 0.08f, w * 0.40f, h * 0.08f, w * 0.50f, h * 0.26f)
        cubicTo(w * 0.60f, h * 0.08f, w * 0.80f, h * 0.08f, w * 0.88f, h * 0.24f)
        cubicTo(w * 0.96f, h * 0.42f, w * 0.86f, h * 0.66f, w * 0.50f, h * 0.90f)
        close()
    }
    IconShape.CLOVER -> GenericShape { size, _ ->
        val halfW = size.width / 2f
        val halfH = size.height / 2f
        val baseX = halfW * 0.78f
        val baseY = halfH * 0.78f
        val amp = 0.18f
        val steps = 64
        for (i in 0 until steps) {
            val theta = (2.0 * Math.PI * i) / steps
            val wave = kotlin.math.cos(4.0 * theta).toFloat()
            val x = halfW + (baseX + halfW * amp * wave) * kotlin.math.cos(theta).toFloat()
            val y = halfH + (baseY + halfH * amp * wave) * kotlin.math.sin(theta).toFloat()
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }
    IconShape.ARCH -> RoundedCornerShape(
        topStartPercent = 50,
        topEndPercent = 50,
        bottomEndPercent = 14,
        bottomStartPercent = 14
    )
}

internal fun folderPreviewKeys(appKeys: List<String>): List<String> = appKeys.take(9)

/**
 * Sincroniza la vista previa 3×3 de la carpeta cerrada con el modo de ordenamiento activo.
 */
internal fun resolveFolderPreviewKeys(
    appKeys: List<String>,
    appsByKey: Map<String, InstalledApp>,
    sortMode: AppSortMode,
    launchCounts: Map<String, Int>
): List<String> = folderPreviewKeys(
    resolveFolderDisplayKeys(
        appKeys = appKeys,
        appsByKey = appsByKey,
        sortMode = sortMode,
        launchCounts = launchCounts
    )
)

@Composable
fun FolderIconTile(
    name: String,
    appKeys: List<String>,
    appsByKey: ImmutableMap<String, InstalledApp>,
    iconCache: IconLoader,
    iconShape: IconShape,
    useThemedIcons: Boolean,
    iconSize: Dp,
    labelGap: Dp,
    showLabel: Boolean,
    modifier: Modifier = Modifier,
    appearance: AppearanceConfig = AppearanceConfig(),
    sortMode: AppSortMode = AppSortMode.MANUAL,
    appLaunchCounts: ImmutableMap<String, Int> = persistentMapOf(),
    shadowAlpha: Float = 0.75f,
    priority: IconLoadPriority = IconLoadPriority.VISIBLE_HOME,
    coverAppKey: String? = null
) {
    val containerShape = iconShapeToComposeShape(appearance.effectiveFolderIconShape())
    val effectiveCoverKey = remember(appKeys, coverAppKey, appsByKey) {
        ar.carpincho.launcher.domain.model.resolveEffectiveCoverAppKey(appKeys, coverAppKey)
            ?.takeIf { it in appsByKey }
    }
    val previewKeys = remember(appKeys, appsByKey, sortMode, appLaunchCounts) {
        resolveFolderPreviewKeys(appKeys, appsByKey, sortMode, appLaunchCounts)
    }
    val previewPackages = remember(previewKeys) {
        previewKeys.map { it.substringBefore('/') }.distinct()
    }
    val combinedRevisionFlow = remember(iconCache, previewPackages) {
        iconCache.observePackagesRevision(previewPackages)
    }
    val initialCombinedRevision = remember(iconCache, previewPackages) {
        iconCache.currentPackagesRevision(previewPackages)
    }
    val combinedRevision by combinedRevisionFlow.collectAsStateWithLifecycle(initialValue = initialCombinedRevision)
    val reducedGlass = LocalReducedGlassEffects.current
    val innerPadding = 6.dp
    val gridGap = 2.5.dp
    val miniSize = ((iconSize - innerPadding * 2 - gridGap * 2) / 3f).coerceAtLeast(10.dp)
    val decodeSizeDp = if (reducedGlass) miniSize else iconSize
    val scheme = MaterialTheme.colorScheme
    val isDark = scheme.surface.luminance() < 0.5f
    val wallpaperPalette = LocalWallpaperPalette.current
    val wallpaperAccent = wallpaperPalette?.accentColor ?: scheme.primary
    val glassSpec = remember(appearance.surfaceStyle, appearance.folderOpacityPercent, isDark, reducedGlass) {
        computeFolderTileGlassSpec(appearance, isDark, reducedGlass)
    }
    val heuristicAlpha = if (appearance.surfaceStyle == SurfaceStyle.STANDARD) {
        glassSpec.coreAlpha
    } else {
        computeGlassContrastTintAlpha(
            baseAlpha = glassSpec.coreAlpha,
            isDarkSurface = isDark,
            isLightWallpaper = wallpaperPalette?.isLightWallpaper,
            regionalLuminance = wallpaperPalette?.centerLuminance
        )
    }
    val contrastSpec = remember(
        appearance.surfaceStyle,
        isDark,
        wallpaperPalette?.isLightWallpaper,
        heuristicAlpha
    ) {
        resolveFolderTileContrastSpec(
            appearance = appearance,
            isDarkTheme = isDark,
            isLightWallpaper = wallpaperPalette?.isLightWallpaper,
            baseCoreAlpha = heuristicAlpha
        )
    }

    val coreColor = if (appearance.surfaceStyle == SurfaceStyle.STANDARD) {
        scheme.surfaceContainerHigh.copy(alpha = contrastSpec.effectiveCoreAlpha)
    } else {
        val baseTint = if (isDark) scheme.surfaceContainerHigh else Color.White
        lerp(
            start = baseTint,
            stop = wallpaperAccent,
            fraction = if (appearance.surfaceStyle == SurfaceStyle.LIQUID_CRYSTAL) 0.14f else 0.08f
        ).copy(alpha = contrastSpec.effectiveCoreAlpha)
    }

    val lightWallpaperOutline = !isDark && wallpaperPalette?.isLightWallpaper == true
    val containerDecorationModifier = if (!glassSpec.showGlassRim) {
        Modifier
            .background(coreColor)
            .border(
                width = contrastSpec.borderWidthDp.dp,
                color = contrastSpec.borderColor,
                shape = containerShape
            )
    } else {
        Modifier
            .background(coreColor)
            .drawWithCache {
                val w = size.width.coerceAtLeast(1f)
                val h = size.height.coerceAtLeast(1f)
                val outline = containerShape.createOutline(size, layoutDirection, this)
                val meniscusBrush = Brush.verticalGradient(
                    0.0f to Color.White.copy(alpha = glassSpec.topMeniscusAlpha),
                    0.38f to Color.Transparent,
                    0.82f to Color.Transparent,
                    1.0f to Color.White.copy(alpha = glassSpec.topMeniscusAlpha * 0.45f)
                )
                val rimBrush = if (lightWallpaperOutline) {
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.72f),
                            contrastSpec.borderColor
                        )
                    )
                } else if (glassSpec.showDiagonalSpecular) {
                    Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = glassSpec.rimHighlightAlpha),
                            Color(0xFFD6F2FF).copy(alpha = glassSpec.rimMinAlpha + 0.10f),
                            Color.White.copy(alpha = glassSpec.rimMinAlpha),
                            lerp(Color.White, wallpaperAccent, 0.24f).copy(alpha = glassSpec.rimHighlightAlpha * 0.75f)
                        ),
                        start = Offset.Zero,
                        end = Offset(w, h)
                    )
                } else {
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = glassSpec.rimHighlightAlpha),
                            Color.White.copy(alpha = glassSpec.rimMinAlpha)
                        )
                    )
                }
                val rimStroke = Stroke(width = if (glassSpec.showDiagonalSpecular) 1.15.dp.toPx() else 0.95.dp.toPx())
                onDrawWithContent {
                    drawOutline(outline = outline, brush = meniscusBrush)
                    drawContent()
                    drawOutline(outline = outline, brush = rimBrush, style = rimStroke)
                }
            }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        if (effectiveCoverKey != null) {
            AppIconImage(
                componentKey = effectiveCoverKey,
                label = appsByKey[effectiveCoverKey]?.label ?: name,
                iconCache = iconCache,
                iconShape = iconShape,
                useThemedIcons = useThemedIcons,
                size = iconSize,
                showContentDescription = false,
                priority = priority
            )
        } else {
        Box(
            modifier = Modifier
                .size(iconSize)
                .clip(containerShape)
                .then(containerDecorationModifier)
                .padding(innerPadding),
            contentAlignment = Alignment.Center
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(gridGap)) {
                for (rowIdx in 0..2) {
                    Row(horizontalArrangement = Arrangement.spacedBy(gridGap)) {
                        for (colIdx in 0..2) {
                            val key = previewKeys.getOrNull(rowIdx * 3 + colIdx)
                            if (key != null) {
                                key(key) {
                                    AppIconImage(
                                        componentKey = key,
                                        label = appsByKey[key]?.label ?: "",
                                        iconCache = iconCache,
                                        iconShape = iconShape,
                                        useThemedIcons = useThemedIcons,
                                        size = miniSize,
                                        showContentDescription = false,
                                        priority = priority,
                                        revisionOverride = combinedRevision,
                                        decodeSizeDp = decodeSizeDp
                                    )
                                }
                            } else {
                                Spacer(modifier = Modifier.size(miniSize))
                            }
                        }
                    }
                }
            }
        }
        }

        if (showLabel) {
            Spacer(modifier = Modifier.height(labelGap))
            OutlinedIconLabel(text = name, textColor = Color.White, shadowAlpha = shadowAlpha)
        }
    }
}
