/**
 * Qué hace: Motor único de gestos del launcher (tap, long press, swipe-up de portada y drag & drop en la
 * misma corrutina) más el clic secundario de mouse/stylus. La lógica vive en GestureStateMachine.kt.
 * Cómo se usa: Modifier.launcherItemGestures(itemKey = id, ...) desde Home, Dock, Carpetas y Widgets,
 * con Modifier.launcherItemSemantics(...) para TalkBack y Modifier.onSecondaryClick(...) para el mouse.
 */
package ar.carpincho.launcher.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable
fun Modifier.onSecondaryClick(
    key: Any? = Unit,
    onSecondaryClick: () -> Unit
): Modifier {
    // El pointerInput vive más que una composición: sin esto quedaría con el modo edición viejo
    val currentOnSecondaryClick by rememberUpdatedState(onSecondaryClick)
    return pointerInput(key) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent()
                if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                    event.changes.forEach { it.consume() }
                    currentOnSecondaryClick()
                }
            }
        }
    }
}

/**
 * Contrato único de gestos:
 * - Tap corto → [onTap].
 * - Deslizar antes del timeout → sin long press; el gesto queda para el pager (o [onSwipeUp]).
 * - Sostener quieto → háptico + levantamiento. Soltar → [onLongPressMenu]; mover → drag, sin cortar la corrutina.
 * - En modo edición con [dragEnabled], mover arrastra directo.
 *
 * El pointerInput solo se reinicia si cambia [itemKey]; todo lo demás se lee en vivo. Las posiciones que
 * reciben los callbacks son locales al nodo, así que no hay que aplicar graphicsLayer por fuera de este modifier.
 * [enabled], [isEditMode] y [onSwipeUp] se evalúan en el DOWN.
 */
@Composable
internal fun Modifier.launcherItemGestures(
    itemKey: Any?,
    enabled: Boolean = true,
    isEditMode: Boolean = false,
    dragEnabled: Boolean = false,
    onTap: () -> Unit,
    onLongPressMenu: () -> Unit,
    onSwipeUp: (() -> Unit)? = null,
    onHoldChanged: ((Boolean) -> Unit)? = null,
    onDragStart: ((pointer: Offset, totalDelta: Offset) -> Unit)? = null,
    onDrag: ((pointer: Offset, dragAmount: Offset) -> Unit)? = null,
    onDragEnd: (() -> Unit)? = null,
    onDragCancel: (() -> Unit)? = null
): Modifier {
    val currentEnabled by rememberUpdatedState(enabled)
    val currentIsEditMode by rememberUpdatedState(isEditMode)
    val currentDragEnabled by rememberUpdatedState(dragEnabled)
    val currentOnTap by rememberUpdatedState(onTap)
    val currentOnLongPressMenu by rememberUpdatedState(onLongPressMenu)
    val currentOnSwipeUp by rememberUpdatedState(onSwipeUp)
    val currentOnHoldChanged by rememberUpdatedState(onHoldChanged)
    val currentOnDragStart by rememberUpdatedState(onDragStart)
    val currentOnDrag by rememberUpdatedState(onDrag)
    val currentOnDragEnd by rememberUpdatedState(onDragEnd)
    val currentOnDragCancel by rememberUpdatedState(onDragCancel)
    val haptics by rememberUpdatedState(LocalHapticFeedback.current)
    var lifted by remember { mutableStateOf(false) }
    val liftScale = animateFloatAsState(
        targetValue = if (lifted) 1.06f else 1f,
        animationSpec = tween(durationMillis = 100),
        label = "longPressLift"
    )

    return this
        .pointerInput(itemKey) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                // El clic derecho lo maneja onSecondaryClick
                if (!currentEnabled || currentEvent.buttons.isSecondaryPressed) return@awaitEachGesture

                val directDrag = currentIsEditMode && currentDragEnabled
                val machine = UnifiedGestureStateMachine(
                    holdSlopPx = resolveHoldSlopPx(viewConfiguration.touchSlop, density),
                    touchSlopPx = viewConfiguration.touchSlop,
                    directDrag = directDrag,
                    dragEnabled = { currentDragEnabled },
                    swipeUpThresholdPx = if (currentOnSwipeUp != null) 24.dp.toPx() else null
                )

                fun setHeld(held: Boolean) {
                    if (lifted == held) return
                    lifted = held
                    currentOnHoldChanged?.invoke(held)
                }

                fun run(action: GestureAction, pointer: Offset, total: Offset, amount: Offset) {
                    when (action) {
                        GestureAction.NONE -> Unit
                        GestureAction.TAP -> currentOnTap()
                        GestureAction.SWIPE_UP -> currentOnSwipeUp?.invoke()
                        GestureAction.LONG_PRESS_ACTIVATED -> {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            setHeld(true)
                        }
                        GestureAction.LONG_PRESS_MENU -> currentOnLongPressMenu()
                        GestureAction.DRAG_START -> {
                            if (directDrag) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            // Desde acá la escala la maneja el dueño del arrastre
                            currentOnDragStart?.invoke(pointer, total)
                            setHeld(false)
                        }
                        GestureAction.DRAG -> currentOnDrag?.invoke(pointer, amount)
                        GestureAction.DRAG_END -> currentOnDragEnd?.invoke()
                        GestureAction.DRAG_CANCEL -> currentOnDragCancel?.invoke()
                    }
                }

                fun handle(event: PointerEvent) {
                    val change = event.changes.firstOrNull { it.id == down.id }
                    if (change == null) {
                        run(machine.cancel().action, Offset.Zero, Offset.Zero, Offset.Zero)
                        return
                    }
                    val total = change.position - down.position
                    val amount = change.positionChange()
                    val step = if (change.pressed) {
                        machine.move(total.x, total.y, event.changes.count { it.pressed }, change.isConsumed)
                    } else {
                        machine.up(total.x, total.y, change.isConsumed)
                    }
                    if (step.consume) change.consume()
                    run(step.action, change.position, total, amount)
                }

                machine.down()
                try {
                    val finished = withTimeoutOrNull(resolveUnifiedLongPressMs(viewConfiguration.longPressTimeoutMillis)) {
                        while (machine.phase != PointerGesturePhase.IDLE) handle(awaitPointerEvent())
                        true
                    }
                    if (finished == null) {
                        run(machine.timeout().action, down.position, Offset.Zero, Offset.Zero)
                        while (machine.phase != PointerGesturePhase.IDLE) handle(awaitPointerEvent())
                    }
                } finally {
                    // Si el nodo se descarta a mitad del arrastre, avisamos para limpiar el estado
                    run(machine.cancel().action, Offset.Zero, Offset.Zero, Offset.Zero)
                    setHeld(false)
                }
            }
        }
        // La escala va por dentro del pointerInput para no distorsionar las coordenadas del gesto
        .graphicsLayer {
            scaleX = liftScale.value
            scaleY = liftScale.value
        }
}

/** Acciones de clic y long press para TalkBack y Switch Access (el pointerInput propio no las publica). */
internal fun Modifier.launcherItemSemantics(
    clickLabel: String,
    click: () -> Unit,
    longClickLabel: String? = null,
    longClick: (() -> Unit)? = null
): Modifier = semantics(mergeDescendants = true) {
    role = Role.Button
    onClick(label = clickLabel) {
        click()
        true
    }
    if (longClick != null) {
        onLongClick(label = longClickLabel) {
            longClick()
            true
        }
    }
}
