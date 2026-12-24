/**
 * Qué hace: Modificadores de gestos y puntero reutilizables (clic secundario de mouse/stylus y tap/long-press estricto).
 * Cómo se usa: Aplicar Modifier.onSecondaryClick o Modifier.strictTapOrLongPress desde HomeGridPage, Dock o widgets.
 */
package ar.carpincho.launcher.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs

fun Modifier.onSecondaryClick(
    key: Any? = Unit,
    onSecondaryClick: () -> Unit
): Modifier = pointerInput(key) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent()
            if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                event.changes.forEach { it.consume() }
                onSecondaryClick()
            }
        }
    }
}

/**
 * Detecta tap o long press estricto (dedo quieto dentro de 4dp) sin interferir con swipes.
 */
@Composable
internal fun Modifier.strictTapOrLongPress(
    enabled: Boolean,
    longPressTimeoutMs: Long? = null,
    onTap: () -> Unit,
    onLongPress: () -> Unit
): Modifier {
    val currentOnTap by rememberUpdatedState(onTap)
    val currentOnLongPress by rememberUpdatedState(onLongPress)
    return this.pointerInput(enabled, longPressTimeoutMs) {
        if (!enabled) return@pointerInput
        awaitStrictTapOrLongPress(
            longPressTimeoutMsOverride = longPressTimeoutMs,
            onTap = { currentOnTap() },
            onLongPress = { currentOnLongPress() }
        )
    }
}

private suspend fun PointerInputScope.awaitStrictTapOrLongPress(
    longPressTimeoutMsOverride: Long? = null,
    onTap: () -> Unit,
    onLongPress: () -> Unit
) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val downPos = down.position
        val tapSlop = viewConfiguration.touchSlop
        val strictSlop = minOf(tapSlop, 4.dp.toPx())
        val longPressMs = longPressTimeoutMsOverride
            ?: viewConfiguration.longPressTimeoutMillis.coerceIn(650L, 850L)
        val cancelledBeforeLongPress = withTimeoutOrNull(longPressMs) {
            while (true) {
                val event = awaitPointerEvent()
                if (event.changes.size > 1) return@withTimeoutOrNull true
                val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                if (change == null || !change.pressed || change.isConsumed) {
                    if (change != null && !change.pressed && !change.isConsumed) {
                        val delta = change.position - downPos
                        if (abs(delta.x) <= tapSlop && abs(delta.y) <= tapSlop) {
                            change.consume()
                            onTap()
                        }
                    }
                    return@withTimeoutOrNull true
                }
                val delta = change.position - downPos
                if (abs(delta.x) > strictSlop || abs(delta.y) > strictSlop) {
                    return@withTimeoutOrNull true
                }
            }
            @Suppress("UNREACHABLE_CODE")
            false
        }
        if (cancelledBeforeLongPress == null) {
            onLongPress()
            while (true) {
                val event = awaitPointerEvent()
                event.changes.forEach { it.consume() }
                if (event.changes.none { it.pressed }) break
            }
        }
    }
}
