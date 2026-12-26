/**
 * Qué hace: Tests JVM del contrato único de gestos (slop, timeout, tap, long press, drag y swipe-up).
 * Cómo se usa: ./gradlew testDebugUnitTest --tests "ar.carpincho.launcher.UnifiedGestureStateMachineTest"
 */
package ar.carpincho.launcher

import ar.carpincho.launcher.ui.components.GestureAction
import ar.carpincho.launcher.ui.components.PointerGesturePhase
import ar.carpincho.launcher.ui.components.PressMoveOutcome
import ar.carpincho.launcher.ui.components.UnifiedGestureStateMachine
import ar.carpincho.launcher.ui.components.evaluatePressMovement
import ar.carpincho.launcher.ui.components.resolveHoldSlopPx
import ar.carpincho.launcher.ui.components.resolveUnifiedLongPressMs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UnifiedGestureStateMachineTest {

    private fun machine(
        directDrag: Boolean = false,
        dragEnabled: Boolean = true,
        swipeUpThresholdPx: Float? = null
    ) = UnifiedGestureStateMachine(
        holdSlopPx = 12f,
        touchSlopPx = 18f,
        directDrag = directDrag,
        dragEnabled = { dragEnabled },
        swipeUpThresholdPx = swipeUpThresholdPx
    ).also { it.down() }

    @Test
    fun `resolveHoldSlopPx queda entre 6dp y 12dp en cualquier densidad`() {
        assertEquals(6f, resolveHoldSlopPx(touchSlopPx = 2f, density = 1f), 0.001f)
        assertEquals(12f, resolveHoldSlopPx(touchSlopPx = 100f, density = 1f), 0.001f)
        assertEquals(36f, resolveHoldSlopPx(touchSlopPx = 200f, density = 3f), 0.001f)
        assertEquals(23.4f, resolveHoldSlopPx(touchSlopPx = 36f, density = 3f), 0.001f)
    }

    @Test
    fun `resolveUnifiedLongPressMs respeta el timeout de Android con piso de 300ms`() {
        assertEquals(400L, resolveUnifiedLongPressMs(400L))
        assertEquals(1500L, resolveUnifiedLongPressMs(1500L))
        assertEquals(300L, resolveUnifiedLongPressMs(100L))
    }

    @Test
    fun `evaluatePressMovement cancela apenas se pasa del holdSlop`() {
        assertEquals(PressMoveOutcome.HOLD, evaluatePressMovement(0f, 12f, 12f))
        assertEquals(PressMoveOutcome.CANCEL_TO_SWIPE, evaluatePressMovement(9f, 9f, 12f))
    }

    @Test
    fun `toque corto es TAP y consume el UP`() {
        val m = machine()
        val step = m.up(2f, 2f, consumed = false)
        assertEquals(GestureAction.TAP, step.action)
        assertTrue(step.consume)
        assertEquals(PointerGesturePhase.IDLE, m.phase)
    }

    @Test
    fun `un temblor entre holdSlop y touchSlop sigue siendo TAP`() {
        val m = machine()
        m.move(0f, 15f, pointers = 1, consumed = false)
        assertEquals(PointerGesturePhase.SWIPE_CANCELLED, m.phase)
        assertEquals(GestureAction.TAP, m.up(0f, 15f, consumed = false).action)
    }

    @Test
    fun `deslizamiento lento nunca llega a LONG_PRESSED ni hace TAP`() {
        val m = machine()
        for (y in 1..40) {
            val step = m.move(0f, y.toFloat(), pointers = 1, consumed = false)
            assertFalse("el pager tiene que poder llevarse el gesto", step.consume)
        }
        assertEquals(GestureAction.NONE, m.timeout().action)
        assertEquals(PointerGesturePhase.SWIPE_CANCELLED, m.phase)
        assertEquals(GestureAction.NONE, m.up(0f, 40f, consumed = false).action)
    }

    @Test
    fun `dos dedos cancelan sin tap ni long press`() {
        val m = machine()
        m.move(0f, 0f, pointers = 2, consumed = false)
        assertEquals(PointerGesturePhase.SWIPE_CANCELLED, m.phase)
        assertEquals(GestureAction.NONE, m.timeout().action)
        assertEquals(GestureAction.NONE, m.up(0f, 0f, consumed = false).action)
    }

    @Test
    fun `si otro consume el gesto antes del long press se cancela`() {
        val m = machine()
        m.move(1f, 1f, pointers = 1, consumed = true)
        assertEquals(GestureAction.NONE, m.timeout().action)
        assertEquals(GestureAction.NONE, m.up(1f, 1f, consumed = false).action)
    }

    @Test
    fun `sostener quieto y soltar abre el menu`() {
        val m = machine()
        assertEquals(GestureAction.LONG_PRESS_ACTIVATED, m.timeout().action)
        assertEquals(PointerGesturePhase.LONG_PRESSED, m.phase)
        assertEquals(GestureAction.NONE, m.move(3f, 3f, pointers = 1, consumed = false).action)
        assertEquals(GestureAction.LONG_PRESS_MENU, m.up(3f, 3f, consumed = false).action)
    }

    @Test
    fun `sostener y mover arranca el drag y lo continua`() {
        val m = machine()
        m.timeout()
        assertEquals(GestureAction.DRAG_START, m.move(30f, 0f, pointers = 1, consumed = false).action)
        assertEquals(PointerGesturePhase.DRAGGING, m.phase)
        val next = m.move(40f, 0f, pointers = 1, consumed = false)
        assertEquals(GestureAction.DRAG, next.action)
        assertTrue(next.consume)
        assertEquals(GestureAction.DRAG_END, m.up(40f, 0f, consumed = false).action)
    }

    @Test
    fun `sin drag habilitado mover despues del long press igual abre el menu`() {
        val m = machine(dragEnabled = false)
        m.timeout()
        assertEquals(GestureAction.NONE, m.move(50f, 0f, pointers = 1, consumed = false).action)
        assertEquals(GestureAction.LONG_PRESS_MENU, m.up(50f, 0f, consumed = false).action)
    }

    @Test
    fun `un cancel del sistema despues del long press no abre el menu`() {
        val m = machine()
        m.timeout()
        assertEquals(GestureAction.NONE, m.up(0f, 0f, consumed = true).action)
    }

    @Test
    fun `cancel o segundo dedo durante el drag avisan DRAG_CANCEL una sola vez`() {
        val bySecondFinger = machine().apply { timeout(); move(30f, 0f, 1, false) }
        assertEquals(GestureAction.DRAG_CANCEL, bySecondFinger.move(30f, 0f, pointers = 2, consumed = false).action)
        assertEquals(GestureAction.NONE, bySecondFinger.cancel().action)

        val bySystem = machine().apply { timeout(); move(30f, 0f, 1, false) }
        assertEquals(GestureAction.DRAG_CANCEL, bySystem.up(30f, 0f, consumed = true).action)

        val byRestart = machine().apply { timeout(); move(30f, 0f, 1, false) }
        assertEquals(GestureAction.DRAG_CANCEL, byRestart.cancel().action)
    }

    @Test
    fun `en modo edicion se arrastra directo al pasar touchSlop sin esperar`() {
        val m = machine(directDrag = true)
        assertEquals(GestureAction.NONE, m.move(0f, 15f, pointers = 1, consumed = false).action)
        assertEquals(GestureAction.DRAG_START, m.move(0f, 19f, pointers = 1, consumed = false).action)
    }

    @Test
    fun `en modo edicion sostener y soltar quieto es TAP`() {
        val m = machine(directDrag = true)
        assertEquals(GestureAction.NONE, m.timeout().action)
        assertEquals(GestureAction.TAP, m.up(0f, 0f, consumed = false).action)
    }

    @Test
    fun `swipe up de portada dispara una sola vez antes del long press`() {
        val m = machine(swipeUpThresholdPx = 48f)
        m.move(0f, -20f, pointers = 1, consumed = false)
        val fired = m.move(2f, -60f, pointers = 1, consumed = false)
        assertEquals(GestureAction.SWIPE_UP, fired.action)
        assertTrue(fired.consume)
        assertEquals(GestureAction.NONE, m.move(2f, -90f, pointers = 1, consumed = false).action)
        assertEquals(GestureAction.NONE, m.up(2f, -90f, consumed = false).action)
    }

    @Test
    fun `swipe horizontal no dispara la portada ni consume`() {
        val m = machine(swipeUpThresholdPx = 48f)
        val step = m.move(90f, -50f, pointers = 1, consumed = false)
        assertEquals(GestureAction.NONE, step.action)
        assertFalse(step.consume)
    }

    @Test
    fun `sostenido quieto no puede convertirse en swipe up`() {
        val m = machine(swipeUpThresholdPx = 48f, dragEnabled = false)
        m.timeout()
        assertEquals(GestureAction.NONE, m.move(0f, -90f, pointers = 1, consumed = false).action)
    }
}
