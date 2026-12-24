/**
 * Qué hace: Encapsula la grabación reducida y desenfocada de capas GraphicsLayer para el cristal líquido del home.
 * Cómo se usa: Llamar Modifier.recordBackdropLayer(...) desde LauncherRoot sin mezclar lógica de carpetas ni estadísticas.
 */
package ar.carpincho.launcher.ui.home

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.IntSize
import ar.carpincho.launcher.ui.components.GlassBackdropState

/**
 * Graba el contenido en sourceLayer, genera su copia reducida en blurredLayer y notifica al GlassBackdropState.
 */
internal fun Modifier.recordBackdropLayer(
    enabled: Boolean,
    backdropState: GlassBackdropState,
    sourceLayer: GraphicsLayer,
    blurredLayer: GraphicsLayer,
    downscaleFactor: Float,
    postTick: () -> Unit,
    shouldRecordFrame: () -> Boolean = { true },
    onFrameRecorded: () -> Unit = {}
): Modifier {
    if (!enabled) return this
    return this
        .onGloballyPositioned { coords ->
            val next = coords.positionInRoot()
            if (backdropState.originInRoot != next) {
                backdropState.originInRoot = next
            }
        }
        .drawWithContent {
            if (shouldRecordFrame()) {
                sourceLayer.record {
                    this@drawWithContent.drawContent()
                }
                val scaledSize = IntSize(
                    width = (size.width * downscaleFactor).toInt().coerceAtLeast(1),
                    height = (size.height * downscaleFactor).toInt().coerceAtLeast(1)
                )
                blurredLayer.record(size = scaledSize) {
                    scale(scale = downscaleFactor, pivot = Offset.Zero) {
                        drawLayer(sourceLayer)
                    }
                }
                onFrameRecorded()
                postTick()
                drawLayer(sourceLayer)
            } else {
                drawContent()
            }
        }
}
