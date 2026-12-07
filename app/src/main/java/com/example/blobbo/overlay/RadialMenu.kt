package com.example.blobbo.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Point
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** Double-tap menu: round buttons pop out of Blobbo. Any tap outside a button closes it. */
class RadialMenu(
    context: Context,
    private val wm: WindowManager,
    private val onPick: (String) -> Unit
) {
    class Item(val id: String, val icon: String, val label: String, val enabled: Boolean = true)

    private val view = MenuView(context)
    private val handler = Handler(Looper.getMainLooper())
    private val autoHide = Runnable { hide() }
    private var attached = false

    fun show(cx: Float, cy: Float, screen: Point, items: List<Item>) {
        view.setup(cx, cy, screen, items)
        if (attached) {
            view.invalidate()
        } else {
            val lp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            )
            try {
                wm.addView(view, lp)
                attached = true
            } catch (e: Exception) {
                return
            }
        }
        view.onPick = { id -> hide(); onPick(id) }
        view.onClose = { hide() }
        handler.removeCallbacks(autoHide)
        handler.postDelayed(autoHide, 7000)
    }

    fun hide() {
        handler.removeCallbacks(autoHide)
        if (!attached) return
        attached = false
        try { wm.removeView(view) } catch (e: Exception) { }
    }

    private class MenuView(context: Context) : View(context) {
        private val d = context.resources.displayMetrics.density
        private val ring = 86f * d
        private val rad = 27f * d
        private val scrim = Paint().apply { color = Color.argb(60, 0, 0, 0) }
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1E1E1E"); style = Paint.Style.STROKE; strokeWidth = 2.4f * d
        }
        private val icon = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 25f * d; textAlign = Paint.Align.CENTER }
        private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; textSize = 11f * d; textAlign = Paint.Align.CENTER
            setShadowLayer(3f * d, 0f, 0f, Color.BLACK)
        }

        private var cx = 0f
        private var cy = 0f
        private var items = emptyList<Item>()
        private var xs = FloatArray(0)
        private var ys = FloatArray(0)
        private var start = 0L
        var onPick: ((String) -> Unit)? = null
        var onClose: (() -> Unit)? = null

        fun setup(x: Float, y: Float, screen: Point, list: List<Item>) {
            cx = x; cy = y; items = list
            xs = FloatArray(list.size); ys = FloatArray(list.size)
            // Fan out toward the middle of the screen so nothing goes off the edge.
            val base = atan2(screen.y / 2f - y, screen.x / 2f - x)
            val span = Math.toRadians(if (list.size > 1) 200.0 else 0.0).toFloat()
            val m = rad + 10f * d
            for (i in list.indices) {
                val a = if (list.size > 1) base - span / 2f + span * i / (list.size - 1) else base
                xs[i] = (x + cos(a) * ring).coerceIn(m, screen.x - m)
                ys[i] = (y + sin(a) * ring).coerceIn(m, screen.y - m)
            }
            start = SystemClock.elapsedRealtime()
            invalidate()
        }

        private fun ease(t: Float): Float {
            val c = 1.70158f
            val u = t - 1f
            return 1f + (c + 1f) * u * u * u + c * u * u
        }

        override fun onDraw(c: Canvas) {
            c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), scrim)
            val t = ((SystemClock.elapsedRealtime() - start) / 260f).coerceIn(0f, 1f)
            val k = ease(t)
            for (i in items.indices) {
                val it = items[i]
                val x = cx + (xs[i] - cx) * k
                val y = cy + (ys[i] - cy) * k
                val alpha = if (it.enabled) 255 else 120
                fill.color = Color.parseColor("#D9FFF0")
                fill.alpha = alpha; line.alpha = alpha; icon.alpha = alpha
                val r = rad * k.coerceAtLeast(0.01f)
                c.drawCircle(x, y, r, fill)
                c.drawCircle(x, y, r, line)
                val fm = icon.fontMetrics
                c.drawText(it.icon, x, y - (fm.ascent + fm.descent) / 2f, icon)
                if (t > 0.6f) c.drawText(it.label, x, y + rad + 14f * d, label)
            }
            if (t < 1f) postInvalidateOnAnimation()
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (e.actionMasked != MotionEvent.ACTION_UP) return true
            for (i in items.indices) {
                if (hypot(e.x - xs[i], e.y - ys[i]) <= rad * 1.2f) {
                    onPick?.invoke(items[i].id)
                    return true
                }
            }
            onClose?.invoke()
            return true
        }
    }
}
