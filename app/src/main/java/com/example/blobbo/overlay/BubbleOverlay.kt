package com.example.blobbo.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.RectF
import android.os.SystemClock
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.view.Gravity
import android.view.View
import android.view.WindowManager

/** Click-through window that shows a thought bubble above (or below) Blobbo. */
class BubbleOverlay(private val context: Context, private val wm: WindowManager) {

    private val d = context.resources.displayMetrics.density
    private val view = BubbleView(context)
    private val lp = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT
    ).apply { gravity = Gravity.TOP or Gravity.START }
    private var attached = false
    private var until = 0L
    private var start = 0L

    val showing: Boolean get() = attached

    fun show(text: String, seconds: Float) {
        view.setText(text)
        start = SystemClock.elapsedRealtime()
        until = start + (seconds * 1000).toLong()
        if (!attached) {
            try {
                wm.addView(view, lp)
                attached = true
            } catch (e: Exception) {
                return
            }
        }
    }

    /** Call every frame with the body centre in screen px. Removes itself when the time is up. */
    fun update(bodyX: Float, bodyY: Float, bodyR: Float, screen: Point) {
        if (!attached) return
        val now = SystemClock.elapsedRealtime()
        if (now >= until) { hide(); return }
        val fadeIn = ((now - start) / 250f).coerceIn(0f, 1f)
        val fadeOut = ((until - now) / 400f).coerceIn(0f, 1f)
        view.alpha = minOf(fadeIn, fadeOut)
        val w = view.measuredWidth
        val h = view.measuredHeight
        val above = bodyY - bodyR - h - 6 * d > 0
        val x = (bodyX - w / 2f).coerceIn(4 * d, screen.x - w - 4 * d)
        val y = if (above) bodyY - bodyR - h else bodyY + bodyR
        val nx = x.toInt()
        val ny = y.toInt()
        view.tailUp = !above
        if (nx != lp.x || ny != lp.y) {
            lp.x = nx; lp.y = ny
            try { wm.updateViewLayout(view, lp) } catch (e: Exception) { }
        }
        view.tailX = (bodyX - nx).coerceIn(14 * d, w - 14 * d)
        view.invalidate()
    }

    fun hide() {
        if (!attached) return
        attached = false
        try { wm.removeView(view) } catch (e: Exception) { }
    }

    private class BubbleView(context: Context) : View(context) {
        private val d = context.resources.displayMetrics.density
        private val text = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1E1E1E"); textSize = 14f * d
        }
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1E1E1E"); style = Paint.Style.STROKE; strokeWidth = 2f * d
        }
        private var sl: StaticLayout? = null
        private val pad = 10f * d
        private val tail = 12f * d
        var tailX = 0f
        var tailUp = false
        private val box = RectF()

        fun setText(t: String) {
            sl = StaticLayout.Builder.obtain(t, 0, t.length, text, (170 * d).toInt())
                .setAlignment(Layout.Alignment.ALIGN_CENTER).build()
            val l = sl!!
            measure(
                MeasureSpec.makeMeasureSpec((l.width + pad * 2).toInt(), MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec((l.height + pad * 2 + tail).toInt(), MeasureSpec.EXACTLY)
            )
            layout(0, 0, measuredWidth, measuredHeight)
        }

        override fun onMeasure(w: Int, h: Int) {
            val l = sl
            setMeasuredDimension(
                if (l == null) 0 else (l.width + pad * 2).toInt(),
                if (l == null) 0 else (l.height + pad * 2 + tail).toInt()
            )
        }

        override fun onDraw(c: Canvas) {
            val l = sl ?: return
            val top = if (tailUp) tail else 0f
            box.set(line.strokeWidth, top + line.strokeWidth, width - line.strokeWidth, top + l.height + pad * 2 - line.strokeWidth)
            c.drawRoundRect(box, 14 * d, 14 * d, fill)
            c.drawRoundRect(box, 14 * d, 14 * d, line)
            // Trailing circles point to him.
            val dir = if (tailUp) -1f else 1f
            val baseY = if (tailUp) box.top else box.bottom
            c.drawCircle(tailX, baseY + dir * 5 * d, 4 * d, fill); c.drawCircle(tailX, baseY + dir * 5 * d, 4 * d, line)
            c.drawCircle(tailX, baseY + dir * 10 * d, 2.2f * d, fill); c.drawCircle(tailX, baseY + dir * 10 * d, 2.2f * d, line)
            c.save()
            c.translate(pad, top + pad)
            l.draw(c)
            c.restore()
        }
    }
}
