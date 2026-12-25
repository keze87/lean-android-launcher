/**
 * Qué hace: Observa FoldingFeature con androidx.window, construye el WindowSpec unificado por Activity
 * y calcula áreas seguras para evitar ubicar controles sobre una bisagra separadora.
 * Cómo se usa: Llamar rememberWindowSpec(widthDp, heightDp) en LauncherRoot/SettingsActivity y proveer LocalWindowSpec.
 */
package ar.carpincho.launcher.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.Display
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import ar.carpincho.launcher.domain.model.FoldBoundsPx
import ar.carpincho.launcher.domain.model.FoldInfo
import ar.carpincho.launcher.domain.model.FoldOrientation
import ar.carpincho.launcher.domain.model.WindowSpec
import kotlinx.coroutines.flow.map

val LocalWindowSpec = compositionLocalOf<WindowSpec?> { null }

/**
 * Construye un WindowSpec reactivo a tamaño, densidad, pantalla externa y bisagra separadora de la Activity actual.
 */
@Composable
fun rememberWindowSpec(widthDp: Int, heightDp: Int): WindowSpec {
    val density = LocalDensity.current.density
    val configuration = LocalConfiguration.current
    val view = LocalView.current
    val isExternalDisplay = remember(view, configuration, widthDp, heightDp) {
        runCatching {
            val display = view.display
            display != null && display.displayId != Display.DEFAULT_DISPLAY
        }.getOrDefault(false)
    }
    val fold = rememberSeparatingFoldInfo()
    return remember(widthDp, heightDp, density, isExternalDisplay, fold) {
        WindowSpec.resolve(
            widthDp = widthDp,
            heightDp = heightDp,
            density = density,
            isExternalDisplay = isExternalDisplay,
            fold = fold
        )
    }
}

data class SettingsTwoPaneMetrics(
    val sidebarWidthDp: Int,
    val hingeGapDp: Int
)

data class SafeOverlayHorizontalBounds(
    val startPaddingDp: Float,
    val endPaddingDp: Float,
    val maxWidthDp: Float
)

/**
 * Restringe un diálogo/overlay flotante al panel donde está el anchor (o el derecho por defecto)
 * cuando hay una bisagra vertical separadora, evitando que el panel quede partido al medio.
 */
fun resolveSafeOverlayBounds(
    viewportWidthDp: Float,
    fold: FoldInfo?,
    density: Float,
    anchorCenterXDp: Float? = null
): SafeOverlayHorizontalBounds {
    val safeViewport = viewportWidthDp.coerceAtLeast(0f)
    if (fold == null || fold.orientation != FoldOrientation.VERTICAL || density <= 0f) {
        return SafeOverlayHorizontalBounds(
            startPaddingDp = 0f,
            endPaddingDp = 0f,
            maxWidthDp = safeViewport
        )
    }
    val foldLeftDp = (fold.boundsPx.left / density).coerceIn(0f, safeViewport)
    val foldRightDp = (fold.boundsPx.right / density).coerceIn(foldLeftDp, safeViewport)
    val foldCenterDp = (foldLeftDp + foldRightDp) * 0.5f
    val useLeftPane = anchorCenterXDp != null && anchorCenterXDp < foldCenterDp
    return if (useLeftPane) {
        SafeOverlayHorizontalBounds(
            startPaddingDp = 0f,
            endPaddingDp = (safeViewport - foldLeftDp).coerceAtLeast(0f),
            maxWidthDp = foldLeftDp
        )
    } else {
        SafeOverlayHorizontalBounds(
            startPaddingDp = foldRightDp,
            endPaddingDp = 0f,
            maxWidthDp = (safeViewport - foldRightDp).coerceAtLeast(0f)
        )
    }
}

/**
 * Convierte un FoldingFeature en FoldInfo únicamente cuando la bisagra separa físicamente el espacio o está entreabierta.
 */
fun mapSeparatingFold(
    isVertical: Boolean,
    isSeparating: Boolean,
    isHalfOpened: Boolean,
    left: Int,
    top: Int,
    right: Int,
    bottom: Int
): FoldInfo? {
    if (!isSeparating && !isHalfOpened) return null
    return FoldInfo(
        orientation = if (isVertical) FoldOrientation.VERTICAL else FoldOrientation.HORIZONTAL,
        isSeparating = true,
        boundsPx = FoldBoundsPx(left = left, top = top, right = right, bottom = bottom)
    )
}

/**
 * Alinea el sidebar y el espacio entre paneles en Ajustes para respetar una bisagra vertical (postura libro).
 */
fun resolveSettingsPaneLayout(
    windowWidthDp: Int,
    fold: FoldInfo?,
    density: Float,
    defaultSidebarDp: Int = 320,
    minSidebarDp: Int = 280,
    minDetailDp: Int = 360
): SettingsTwoPaneMetrics {
    if (fold == null || fold.orientation != FoldOrientation.VERTICAL || density <= 0f) {
        return SettingsTwoPaneMetrics(sidebarWidthDp = defaultSidebarDp, hingeGapDp = 0)
    }
    val foldLeftDp = (fold.boundsPx.left / density).toInt()
    val foldWidthDp = ((fold.boundsPx.right - fold.boundsPx.left).coerceAtLeast(0) / density).toInt()
    val maxSidebar = (windowWidthDp - foldWidthDp - minDetailDp).coerceAtLeast(minSidebarDp)
    val safeSidebar = foldLeftDp.coerceIn(minSidebarDp, maxSidebar)
    return SettingsTwoPaneMetrics(
        sidebarWidthDp = safeSidebar,
        hingeGapDp = foldWidthDp
    )
}

/**
 * Devuelve (inicioDp, altoDp) de una bisagra horizontal separadora (postura tabletop), o null en cualquier otro caso.
 */
fun resolveHorizontalFoldSplitDp(
    fold: FoldInfo?,
    density: Float
): Pair<Int, Int>? {
    if (fold == null || fold.orientation != FoldOrientation.HORIZONTAL || density <= 0f) return null
    val topDp = (fold.boundsPx.top / density).toInt()
    val heightDp = ((fold.boundsPx.bottom - fold.boundsPx.top).coerceAtLeast(0) / density).toInt()
    return topDp to heightDp
}

/**
 * Observa la bisagra separadora activa de la Activity actual mediante WindowInfoTracker.
 */
@Composable
fun rememberSeparatingFoldInfo(): FoldInfo? {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() } ?: return null
    val tracker = remember(activity) { WindowInfoTracker.getOrCreate(activity) }
    val foldFlow = remember(tracker, activity) {
        tracker.windowLayoutInfo(activity).map { layoutInfo ->
            layoutInfo.displayFeatures
                .filterIsInstance<FoldingFeature>()
                .firstNotNullOfOrNull { feature ->
                    mapSeparatingFold(
                        isVertical = feature.orientation == FoldingFeature.Orientation.VERTICAL,
                        isSeparating = feature.isSeparating,
                        isHalfOpened = feature.state == FoldingFeature.State.HALF_OPENED,
                        left = feature.bounds.left,
                        top = feature.bounds.top,
                        right = feature.bounds.right,
                        bottom = feature.bounds.bottom
                    )
                }
        }
    }
    val fold by foldFlow.collectAsStateWithLifecycle(initialValue = null)
    return fold
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
