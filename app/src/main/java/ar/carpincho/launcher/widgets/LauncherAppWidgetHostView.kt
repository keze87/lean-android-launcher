/**
 * Qué hace: Vista anfitriona de widgets nativos que detecta pulsación prolongada para editar sin bloquear gestos ni clics del widget.
 * Cómo se usa: Instanciada automáticamente por LauncherAppWidgetHost.onCreateView.
 */
package ar.carpincho.launcher.widgets

import android.appwidget.AppWidgetHostView
import android.content.Context
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.AdapterView
import android.widget.RemoteViews
import android.widget.ScrollView
import kotlin.math.abs

/**
 * Exige una pulsación sostenida de al menos 3 segundos (3000–3500 ms) para entrar en edición desde widgets.
 */
internal fun resolveWidgetLongPressTimeoutMs(platformTimeoutMs: Long): Long =
    platformTimeoutMs.coerceIn(3000L, 3500L)

/**
 * Detecta si el dedo superó el umbral permitido en coordenadas locales o globales (ej. swipe del pager).
 */
internal fun isWidgetLongPressMovedBeyondSlop(
    downX: Float,
    downY: Float,
    downRawX: Float,
    downRawY: Float,
    currentX: Float,
    currentY: Float,
    currentRawX: Float,
    currentRawY: Float,
    slopPx: Float
): Boolean =
    abs(currentX - downX) > slopPx ||
        abs(currentY - downY) > slopPx ||
        abs(currentRawX - downRawX) > slopPx ||
        abs(currentRawY - downRawY) > slopPx

internal fun shouldInterceptWidgetTouch(
    hasTriggeredLongPress: Boolean,
    actionMasked: Int
): Boolean = hasTriggeredLongPress &&
    (actionMasked == MotionEvent.ACTION_UP || actionMasked == MotionEvent.ACTION_CANCEL)

internal fun shouldTriggerWidgetLongPress(
    movedBeyondSlop: Boolean,
    isAttachedToWindow: Boolean
): Boolean = !movedBeyondSlop && isAttachedToWindow

class LauncherAppWidgetHostView(context: Context) : AppWidgetHostView(context) {

    init {
        descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
    }

    var onLongPressWidget: (() -> Unit)? = null
    var onScrollableTouchChanged: ((Boolean) -> Unit)? = null

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val strictLongPressSlopPx = minOf(
        touchSlop.toFloat(),
        4f * context.resources.displayMetrics.density
    ).coerceAtLeast(2f)
    private val longPressTimeoutMs = resolveWidgetLongPressTimeoutMs(
        ViewConfiguration.getLongPressTimeout().toLong()
    )

    private var downX = 0f
    private var downY = 0f
    private var downRawX = 0f
    private var downRawY = 0f
    private var movedBeyondSlop = false
    private var hasTriggeredLongPress = false
    private var touchingScrollable = false
    private val longPressRunnable = Runnable {
        if (!shouldTriggerWidgetLongPress(movedBeyondSlop, isAttachedToWindow)) return@Runnable
        hasTriggeredLongPress = true
        parent?.requestDisallowInterceptTouchEvent(true)
        onLongPressWidget?.invoke()
    }

    private fun hasScrollableDescendant(view: View): Boolean {
        if (view.visibility != View.VISIBLE) return false
        if (view is AbsListView || view is ScrollView || view is AdapterView<*>) return true
        if (view.canScrollVertically(1) || view.canScrollVertically(-1)) return true
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                if (hasScrollableDescendant(view.getChildAt(i))) return true
            }
        }
        return false
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                downRawX = ev.rawX
                downRawY = ev.rawY
                movedBeyondSlop = false
                hasTriggeredLongPress = false
                touchingScrollable = hasScrollableDescendant(this)
                if (touchingScrollable) {
                    parent?.requestDisallowInterceptTouchEvent(true)
                    onScrollableTouchChanged?.invoke(true)
                }
                removeCallbacks(longPressRunnable)
                postDelayed(longPressRunnable, longPressTimeoutMs)
            }
            MotionEvent.ACTION_MOVE -> {
                if (!movedBeyondSlop && isWidgetLongPressMovedBeyondSlop(
                        downX = downX,
                        downY = downY,
                        downRawX = downRawX,
                        downRawY = downRawY,
                        currentX = ev.x,
                        currentY = ev.y,
                        currentRawX = ev.rawX,
                        currentRawY = ev.rawY,
                        slopPx = strictLongPressSlopPx
                    )
                ) {
                    movedBeyondSlop = true
                    removeCallbacks(longPressRunnable)
                }
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                removeCallbacks(longPressRunnable)
            }
            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(longPressRunnable)
                if (touchingScrollable) {
                    touchingScrollable = false
                    onScrollableTouchChanged?.invoke(false)
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean =
        shouldInterceptWidgetTouch(hasTriggeredLongPress, ev.actionMasked)

    override fun performClick(): Boolean = super.performClick()

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        post {
            requestLayout()
            invalidate()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        // Si el RemoteViews llegó cuando la vista todavía medía 0x0, forzamos re-layout ni bien toma tamaño real
        if (w > 0 && h > 0 && (oldw == 0 || oldh == 0)) {
            post {
                requestLayout()
                invalidate()
            }
        }
    }

    override fun updateAppWidget(remoteViews: RemoteViews?) {
        super.updateAppWidget(remoteViews)
        // RemoteViews puede llegar asíncronamente cuando AndroidViewHolder ya midió: forzamos re-layout al tamaño real
        post {
            if (isAttachedToWindow && width > 0 && height > 0) {
                measure(
                    MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY)
                )
                layout(left, top, right, bottom)
                invalidate()
                (parent as? View)?.invalidate()
            } else {
                requestLayout()
            }
        }
    }

    override fun cancelLongPress() {
        super.cancelLongPress()
        removeCallbacks(longPressRunnable)
    }
}
