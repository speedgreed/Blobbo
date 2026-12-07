package com.example.blobbo.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Point
import android.view.Gravity
import android.view.GestureDetector
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import android.graphics.LinearGradient
import android.graphics.Shader
import com.example.blobbo.ui.XpTheme
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * A small floating app window: draggable title bar, corner resize, edge snapping, maximize (double-tap
 * the title bar), minimize to a bubble and close. Subclasses only provide the content.
 */
abstract class UtilityWindow(
    protected val context: Context,
    private val wm: WindowManager,
    private val screen: () -> Point,
    private val id: String,
    private val title: String,
    private val icon: String,
    private val onShown: () -> Unit,
    private val onClosed: (UtilityWindow) -> Unit
) {
    protected abstract fun createContent(): View
    protected open fun onBack(): Boolean = false
    protected open fun onPaused() {}
    protected open fun onResumed() {}
    protected open fun onDestroyContent() {}
    protected open val startWidthDp = 320f
    protected open val startHeightDp = 440f
    /** False when the content paints its own background (e.g. a see-through sketch canvas). */
    protected open val paintFace = true

    protected fun toast(msg: String) = Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()

    /** The window only becomes focusable after a touch, so the keyboard needs a short delay. */
    protected fun showKeyboard(v: View) {
        v.postDelayed({ imm.showSoftInput(v, InputMethodManager.SHOW_IMPLICIT) }, 180)
    }

    protected fun hideKeyboard(v: View) {
        imm.hideSoftInputFromWindow(v.windowToken, 0)
    }

    private val d = context.resources.displayMetrics.density
    protected fun dp(v: Float) = (v * d).toInt()
    private val imm = context.getSystemService(InputMethodManager::class.java)
    private val slop = ViewConfiguration.get(context).scaledTouchSlop

    private val lp = WindowManager.LayoutParams(
        0, 0,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
        PixelFormat.TRANSLUCENT
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN
    }

    private lateinit var root: Root
    private var bubble: BubbleView? = null
    private var bubbleLp: WindowManager.LayoutParams? = null
    private var attached = false
    private var minimized = false
    private var maximized = false
    private val saved = IntArray(4)
    private val minW = dp(230f)
    private val minH = dp(260f)
    private val TITLE_H = dp(34f)

    // ---- lifecycle ----

    fun show() {
        val s = screen()
        root = Root()
        val content = createContent()
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = XpTheme.windowFrame(context)
            clipToOutline = true
            outlineProvider = ViewOutlineProvider.BACKGROUND
        }
        panel.addView(titleBar(), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, TITLE_H))
        if (paintFace) content.setBackgroundColor(XpTheme.face)
        panel.addView(content, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply {
            setMargins(dp(3f), 0, dp(3f), dp(3f))
        })
        root.addView(panel, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        // Edges and corners: drag any of them to resize.
        val edge = dp(14f)
        val big = dp(36f)
        root.addView(handle(-1, 0), FrameLayout.LayoutParams(edge, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.START)
            .apply { topMargin = TITLE_H; bottomMargin = big })
        root.addView(handle(1, 0), FrameLayout.LayoutParams(edge, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END)
            .apply { topMargin = TITLE_H; bottomMargin = big })
        root.addView(handle(0, 1), FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, edge, Gravity.BOTTOM)
            .apply { marginStart = big; marginEnd = big })
        root.addView(handle(-1, 1), FrameLayout.LayoutParams(big, big, Gravity.BOTTOM or Gravity.START))
        root.addView(handle(1, 1, grip = true), FrameLayout.LayoutParams(big, big, Gravity.BOTTOM or Gravity.END))
        root.addView(handle(-1, -1), FrameLayout.LayoutParams(dp(12f), dp(12f), Gravity.TOP or Gravity.START))
        root.addView(handle(1, -1), FrameLayout.LayoutParams(dp(12f), dp(12f), Gravity.TOP or Gravity.END))

        lp.width = min(dp(startWidthDp), s.x - dp(24f))
        lp.height = min(dp(startHeightDp), (s.y * 0.7f).toInt())
        lp.x = (s.x - lp.width) / 2
        lp.y = max(topInset(), (s.y - lp.height) / 3)
        loadRect()
        try {
            wm.addView(root, lp)
            attached = true
        } catch (e: Exception) {
            close()
            return
        }
        onShown()
    }

    /** Brings it to the front, or back from the bubble. */
    fun bringUp() {
        if (minimized) { restore(); return }
        if (!attached) return
        try { wm.removeViewImmediate(root); wm.addView(root, lp) } catch (e: Exception) { }
        onShown()
    }

    fun close() {
        saveRect()
        if (attached) try { wm.removeView(root) } catch (e: Exception) { }
        attached = false
        bubble?.let { try { wm.removeView(it) } catch (e: Exception) { } }
        bubble = null
        onDestroyContent()
        onClosed(this)
    }

    private fun minimize() {
        if (minimized || !attached) return
        windowFocusable(false)
        onPaused()
        try { wm.removeView(root) } catch (e: Exception) { }
        attached = false
        minimized = true
        val s = screen()
        val size = dp(54f)
        val bl = WindowManager.LayoutParams(
            size, size, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (lp.x + lp.width - size).coerceIn(0, s.x - size)
            y = lp.y.coerceIn(topInset(), s.y - size)
        }
        val b = BubbleView(bl)
        try {
            wm.addView(b, bl)
            bubble = b
            bubbleLp = bl
            onShown()
        } catch (e: Exception) {
            minimized = false
            try { wm.addView(root, lp); attached = true } catch (e2: Exception) { }
        }
    }

    private fun restore() {
        bubble?.let { try { wm.removeView(it) } catch (e: Exception) { } }
        bubble = null
        minimized = false
        clamp()
        try {
            wm.addView(root, lp)
            attached = true
            onResumed()
            onShown()
        } catch (e: Exception) {
            close()
        }
    }

    // ---- geometry ----

    private fun topInset(): Int {
        val id = context.resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) context.resources.getDimensionPixelSize(id) else dp(24f)
    }

    private fun bottomInset(): Int {
        val id = context.resources.getIdentifier("navigation_bar_height", "dimen", "android")
        return if (id > 0) context.resources.getDimensionPixelSize(id) else 0
    }

    private fun update() {
        if (!attached) return
        try { wm.updateViewLayout(root, lp) } catch (e: Exception) { }
    }

    private fun clamp() {
        val s = screen()
        lp.width = lp.width.coerceIn(minW, s.x)
        lp.height = lp.height.coerceIn(minH, s.y - topInset())
        lp.x = lp.x.coerceIn(0, s.x - lp.width)
        lp.y = lp.y.coerceIn(topInset(), s.y - lp.height)
    }

    private fun snap() {
        val s = screen()
        val t = dp(20f)
        if (lp.x < t) lp.x = 0
        if (s.x - (lp.x + lp.width) < t) lp.x = s.x - lp.width
        if (lp.y - topInset() < t) lp.y = topInset()
        if (s.y - (lp.y + lp.height) < t) lp.y = s.y - lp.height
        update()
        saveRect()
    }

    // Each tool remembers where it was and how big.
    private fun saveRect() {
        if (maximized || !::root.isInitialized) return
        context.getSharedPreferences("blobbo_windows", Context.MODE_PRIVATE).edit()
            .putString(id, "${lp.x},${lp.y},${lp.width},${lp.height}").apply()
    }

    private fun loadRect() {
        val v = context.getSharedPreferences("blobbo_windows", Context.MODE_PRIVATE)
            .getString(id, null)?.split(",")?.mapNotNull { it.toIntOrNull() } ?: return
        if (v.size != 4) return
        lp.x = v[0]; lp.y = v[1]; lp.width = v[2]; lp.height = v[3]
        clamp()
    }

    private fun toggleMaximize() {
        val s = screen()
        if (!maximized) {
            saved[0] = lp.x; saved[1] = lp.y; saved[2] = lp.width; saved[3] = lp.height
            lp.x = 0; lp.y = topInset(); lp.width = s.x; lp.height = s.y - topInset() - bottomInset()
        } else {
            lp.x = saved[0]; lp.y = saved[1]; lp.width = saved[2]; lp.height = saved[3]
            clamp()
        }
        maximized = !maximized
        update()
    }

    // ---- focus (only while being used, so he doesn't steal the keyboard from the app underneath) ----

    private fun windowFocusable(on: Boolean) {
        val flag = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        if (((lp.flags and flag) == 0) == on) return
        if (!on) imm.hideSoftInputFromWindow(root.windowToken, 0)
        lp.flags = if (on) lp.flags and flag.inv() else lp.flags or flag
        update()
    }

    private inner class Root : FrameLayout(context) {
        override fun dispatchTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                // Only touches on the content take focus; moving or resizing must not disturb the app underneath.
                MotionEvent.ACTION_DOWN -> {
                    val edge = dp(14f)
                    if (e.y > TITLE_H && e.x > edge && e.x < width - edge && e.y < height - edge) windowFocusable(true)
                }
                MotionEvent.ACTION_OUTSIDE -> { windowFocusable(false); return false }
            }
            return super.dispatchTouchEvent(e)
        }

        override fun dispatchKeyEvent(e: KeyEvent): Boolean {
            if (e.keyCode == KeyEvent.KEYCODE_BACK) {
                if (e.action == KeyEvent.ACTION_UP) onBack()
                return true
            }
            return super.dispatchKeyEvent(e)
        }
    }

    // ---- title bar ----

    private fun titleBar(): View {
        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = XpTheme.titleBar(context)
            setPadding(dp(10f), 0, dp(8f), 0)
        }
        bar.addView(XpTheme.titleText(context, "$icon  $title"),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        bar.addView(XpTheme.captionButton(context, "_") { minimize() })
        bar.addView(XpTheme.captionButton(context, "□") { toggleMaximize() })
        bar.addView(XpTheme.captionButton(context, "✕", red = true) { close() })

        val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDoubleTap(e: MotionEvent): Boolean { toggleMaximize(); return true }
        })
        var dx = 0f; var dy = 0f; var sx = 0; var sy = 0
        bar.setOnTouchListener { _, e ->
            gestures.onTouchEvent(e)
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { dx = e.rawX; dy = e.rawY; sx = lp.x; sy = lp.y }
                MotionEvent.ACTION_MOVE -> if (!maximized) {
                    val s = screen()
                    lp.x = (sx + (e.rawX - dx)).toInt().coerceIn(0, s.x - lp.width)
                    lp.y = (sy + (e.rawY - dy)).toInt().coerceIn(topInset(), s.y - lp.height)
                    update()
                }
                MotionEvent.ACTION_UP -> if (!maximized) snap()
            }
            true
        }
        return bar
    }

    // ---- resize handles ----

    /** sx/sy: -1 resizes the left/top side, 1 the right/bottom side, 0 leaves that axis alone. */
    private fun handle(sx: Int, sy: Int, grip: Boolean = false): View {
        val v = object : View(context) {
            private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#6B6B6B"); strokeWidth = 2f * d; strokeCap = Paint.Cap.ROUND
            }
            override fun onDraw(c: Canvas) {
                if (!grip) return
                val w = width.toFloat(); val h = height.toFloat()
                for (i in 1..3) {
                    val o = i * 5f * d
                    c.drawLine(w - 6f * d, h - o - 3f * d, w - o - 6f * d, h - 6f * d, p)
                }
            }
        }
        var rx = 0f; var ry = 0f
        val r = IntArray(4)
        v.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    rx = e.rawX; ry = e.rawY
                    r[0] = lp.x; r[1] = lp.y; r[2] = lp.width; r[3] = lp.height
                }
                MotionEvent.ACTION_MOVE -> if (!maximized) {
                    val s = screen()
                    val ddx = (e.rawX - rx).toInt()
                    val ddy = (e.rawY - ry).toInt()
                    if (sx < 0) {
                        val nx = (r[0] + ddx).coerceIn(0, r[0] + r[2] - minW)
                        lp.x = nx; lp.width = r[0] + r[2] - nx
                    } else if (sx > 0) {
                        lp.width = (r[2] + ddx).coerceIn(minW, s.x - r[0])
                    }
                    if (sy < 0) {
                        val ny = (r[1] + ddy).coerceIn(topInset(), r[1] + r[3] - minH)
                        lp.y = ny; lp.height = r[1] + r[3] - ny
                    } else if (sy > 0) {
                        lp.height = (r[3] + ddy).coerceIn(minH, s.y - r[1])
                    }
                    update()
                }
                MotionEvent.ACTION_UP -> if (!maximized) snap()
            }
            true
        }
        return v
    }

    // ---- minimized bubble ----

    private inner class BubbleView(private val params: WindowManager.LayoutParams) : View(context) {
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 3f * d
        }
        private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = XpTheme.frameEdge; style = Paint.Style.STROKE; strokeWidth = 1.5f * d
        }
        private val glyph = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 24f * d; textAlign = Paint.Align.CENTER }
        private var dx = 0f; private var dy = 0f; private var sx = 0; private var sy = 0
        private var moved = false

        override fun onDraw(c: Canvas) {
            val r = width / 2f - line.strokeWidth
            fill.shader = LinearGradient(0f, 0f, 0f, height.toFloat(), XpTheme.titleTop, XpTheme.titleBottom, Shader.TileMode.CLAMP)
            c.drawCircle(width / 2f, height / 2f, r + line.strokeWidth / 2f, edge)
            c.drawCircle(width / 2f, height / 2f, r, fill)
            c.drawCircle(width / 2f, height / 2f, r, line)
            val fm = glyph.fontMetrics
            c.drawText(icon, width / 2f, height / 2f - (fm.ascent + fm.descent) / 2f, glyph)
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            val s = screen()
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { dx = e.rawX; dy = e.rawY; sx = params.x; sy = params.y; moved = false }
                MotionEvent.ACTION_MOVE -> {
                    if (abs(e.rawX - dx) > slop || abs(e.rawY - dy) > slop) moved = true
                    if (moved) {
                        params.x = (sx + (e.rawX - dx)).toInt().coerceIn(0, s.x - params.width)
                        params.y = (sy + (e.rawY - dy)).toInt().coerceIn(0, s.y - params.height)
                        try { wm.updateViewLayout(this, params) } catch (ex: Exception) { }
                    }
                }
                MotionEvent.ACTION_UP -> if (!moved) restore() else {
                    // Rest against the nearest side.
                    params.x = if (params.x + params.width / 2 < s.x / 2) 0 else s.x - params.width
                    try { wm.updateViewLayout(this, params) } catch (ex: Exception) { }
                }
            }
            return true
        }
    }
}
