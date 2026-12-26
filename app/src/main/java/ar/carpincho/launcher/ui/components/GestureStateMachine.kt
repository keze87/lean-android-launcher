/**
 * Qué hace: Lógica pura (sin Compose) del contrato único de gestos del launcher: tolerancias, timeout
 * y máquina de estados tap / long press / swipe / drag.
 * Cómo se usa: Modifier.launcherItemGestures le pasa cada evento; se testea en JVM sin emulador.
 */
package ar.carpincho.launcher.ui.components

import kotlin.math.abs
import kotlin.math.hypot

enum class PointerGesturePhase { IDLE, PRESSING, SWIPE_CANCELLED, LONG_PRESSED, DRAGGING }

enum class PressMoveOutcome { HOLD, CANCEL_TO_SWIPE }

enum class GestureAction {
    NONE, TAP, SWIPE_UP, LONG_PRESS_ACTIVATED, LONG_PRESS_MENU, DRAG_START, DRAG, DRAG_END, DRAG_CANCEL
}

/** Qué hacer con un evento; [consume] evita que el pager o los gestos padre lo tomen. */
data class GestureStep(val action: GestureAction = GestureAction.NONE, val consume: Boolean = false)

/**
 * Tolerancia de dedo quieto durante la espera del long press:
 * no dispara al deslizar lento y aguanta el temblor normal del pulgar.
 */
fun resolveHoldSlopPx(touchSlopPx: Float, density: Float): Float {
    val safeDensity = density.coerceAtLeast(0.5f)
    return (touchSlopPx * 0.65f).coerceIn(6f * safeDensity, 12f * safeDensity)
}

/** Respeta el timeout nativo de Android (y la preferencia de accesibilidad), con piso de 300ms. */
fun resolveUnifiedLongPressMs(systemTimeoutMs: Long): Long = systemTimeoutMs.coerceAtLeast(300L)

/** Evalúa si el desplazamiento desde el DOWN mantiene la pulsación o la cede a un swipe/scroll. */
fun evaluatePressMovement(dx: Float, dy: Float, holdSlopPx: Float): PressMoveOutcome =
    if (hypot(dx, dy) > holdSlopPx) PressMoveOutcome.CANCEL_TO_SWIPE else PressMoveOutcome.HOLD

/**
 * Estado de un único gesto. Los dx/dy son siempre el desplazamiento total desde el DOWN.
 *
 * @param directDrag modo edición: se arrastra apenas se supera touchSlop, sin long press.
 * @param swipeUpThresholdPx si no es null, habilita el swipe-up (portada de carpeta).
 */
class UnifiedGestureStateMachine(
    private val holdSlopPx: Float,
    private val touchSlopPx: Float,
    private val directDrag: Boolean,
    private val dragEnabled: () -> Boolean,
    private val swipeUpThresholdPx: Float? = null
) {
    var phase = PointerGesturePhase.IDLE
        private set

    // Un temblor entre holdSlop y touchSlop anula el long press, pero el toque sigue valiendo
    private var tapAllowed = false
    private var swipeUpAllowed = false

    fun down() {
        phase = PointerGesturePhase.PRESSING
        tapAllowed = true
        swipeUpAllowed = swipeUpThresholdPx != null && !directDrag
    }

    /** Venció el timeout de long press. */
    fun timeout(): GestureStep {
        if (directDrag) return GestureStep()
        return when (phase) {
            PointerGesturePhase.PRESSING -> {
                phase = PointerGesturePhase.LONG_PRESSED
                GestureStep(GestureAction.LONG_PRESS_ACTIVATED)
            }
            PointerGesturePhase.SWIPE_CANCELLED -> {
                tapAllowed = false
                GestureStep()
            }
            else -> GestureStep()
        }
    }

    fun move(dx: Float, dy: Float, pointers: Int, consumed: Boolean): GestureStep {
        if (pointers > 1) return abort()
        return when (phase) {
            PointerGesturePhase.PRESSING -> when {
                consumed -> abort()
                directDrag -> {
                    if (hypot(dx, dy) <= touchSlopPx) {
                        GestureStep()
                    } else if (dragEnabled()) {
                        phase = PointerGesturePhase.DRAGGING
                        GestureStep(GestureAction.DRAG_START, consume = true)
                    } else {
                        abort()
                    }
                }
                evaluatePressMovement(dx, dy, holdSlopPx) == PressMoveOutcome.CANCEL_TO_SWIPE -> {
                    phase = PointerGesturePhase.SWIPE_CANCELLED
                    trackSwipe(dx, dy)
                }
                else -> GestureStep()
            }
            PointerGesturePhase.SWIPE_CANCELLED -> if (consumed) abort() else trackSwipe(dx, dy)
            PointerGesturePhase.LONG_PRESSED -> {
                if (dragEnabled() && hypot(dx, dy) > touchSlopPx) {
                    phase = PointerGesturePhase.DRAGGING
                    GestureStep(GestureAction.DRAG_START, consume = true)
                } else {
                    GestureStep(consume = true)
                }
            }
            PointerGesturePhase.DRAGGING -> GestureStep(GestureAction.DRAG, consume = true)
            PointerGesturePhase.IDLE -> GestureStep()
        }
    }

    /** UP del dedo. Un cancel del sistema llega como UP ya consumido. */
    fun up(dx: Float, dy: Float, consumed: Boolean): GestureStep {
        if (consumed) return cancel()
        val previous = phase
        phase = PointerGesturePhase.IDLE
        return when (previous) {
            PointerGesturePhase.PRESSING, PointerGesturePhase.SWIPE_CANCELLED ->
                if (tapAllowed && hypot(dx, dy) <= touchSlopPx) {
                    GestureStep(GestureAction.TAP, consume = true)
                } else {
                    GestureStep()
                }
            PointerGesturePhase.LONG_PRESSED -> GestureStep(GestureAction.LONG_PRESS_MENU, consume = true)
            PointerGesturePhase.DRAGGING -> GestureStep(GestureAction.DRAG_END, consume = true)
            PointerGesturePhase.IDLE -> GestureStep()
        }
    }

    /** Se perdió el puntero o se reinició el pointerInput. */
    fun cancel(): GestureStep {
        val wasDragging = phase == PointerGesturePhase.DRAGGING
        phase = PointerGesturePhase.IDLE
        return GestureStep(if (wasDragging) GestureAction.DRAG_CANCEL else GestureAction.NONE)
    }

    private fun abort(): GestureStep {
        if (phase == PointerGesturePhase.DRAGGING || phase == PointerGesturePhase.IDLE) return cancel()
        phase = PointerGesturePhase.SWIPE_CANCELLED
        tapAllowed = false
        swipeUpAllowed = false
        return GestureStep()
    }

    private fun trackSwipe(dx: Float, dy: Float): GestureStep {
        if (hypot(dx, dy) > touchSlopPx) tapAllowed = false
        val threshold = swipeUpThresholdPx ?: return GestureStep()
        // Solo el movimiento claramente hacia arriba se le saca a los padres
        val upward = -dy > touchSlopPx && -dy > abs(dx)
        if (!upward) return GestureStep()
        if (swipeUpAllowed && -dy > threshold) {
            swipeUpAllowed = false
            return GestureStep(GestureAction.SWIPE_UP, consume = true)
        }
        return GestureStep(consume = true)
    }
}
