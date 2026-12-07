package com.example.blobbo.blob

import android.content.Context
import android.graphics.Canvas
import android.graphics.RectF
import android.os.Build
import android.os.SystemClock
import android.view.MotionEvent
import android.view.WindowInsets
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.hypot

interface BlobHost {
    fun place(x: Float, y: Float)

    fun showBubble(text: String, seconds: Float)

    /** Allowed range for the window's top-left, already adjusted so the body (not the window) meets the edges. */
    fun bounds(): RectF
}

/** Owns the simulation objects and turns touches into brain/body calls. */
class BlobView(
    context: Context,
    private val host: BlobHost,
    private val dims: BlobDims
) : View(context) {

    val body = BlobBody(dims.d)
    private val face = BlobFace()

    /** Headphones, sunglasses and jetpack state; written by the gear monitor and the brain. */
    val gear = BlobGear()
    private val brain = BlobBrain(body, face, gear, dims.d).also { b ->
        b.onThought = { t, s -> if (thoughtsEnabled && !fullscreen) host.showBubble(t, s) }
    }
    private val renderer = BlobRenderer(dims)

    /** Written by the service's motion sensor; read by the physics each tick. */
    val motion = MotionState()

    /** Hook for the radial menu (a later stage). */
    var onDoubleTap: (() -> Unit)? = null

    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var tracker: VelocityTracker? = null
    private var pressing = false
    private var dragging = false
    private var downRawX = 0f
    private var downRawY = 0f
    private var downBodyX = 0f
    private var downBodyY = 0f
    private var downTime = 0L
    private var lastTapTime = 0L

    var thoughtsEnabled = true
    var dodgeEnabled = false
    val currentScale: Float get() = scale

    fun onContext(c: ScreenContext) = brain.onContext(c)

    // ---- full-screen tucking ----
    /** Settings switch; when off he never hides. */
    var tuckEnabled = true
    var fullscreen = false
        private set
    /** Size the body will settle at; the service uses it so he can still reach the screen edges. */
    val boundsScale: Float get() = if (fullscreen) TUCK_SCALE else 1f
    private var scale = 1f
    private var fsCandidate = false
    private var fsTimer = 0f
    private var wasPinned = false
    private var prevX = 0f
    private var prevY = 0f

    init {
        // Best effort: when another app hides the status bar (video, game), our window sees it too.
        setOnApplyWindowInsetsListener { _, insets ->
            fsCandidate = statusBarHidden(insets)
            insets
        }
    }

    @Suppress("DEPRECATION")
    private fun statusBarHidden(insets: WindowInsets): Boolean =
        if (Build.VERSION.SDK_INT >= 30) !insets.isVisible(WindowInsets.Type.statusBars())
        else (windowSystemUiVisibility and View.SYSTEM_UI_FLAG_FULLSCREEN) != 0

    /** Debounced so a bar flickering for a moment does not move him. */
    private fun updateFullscreen(dt: Float) {
        val want = fsCandidate && tuckEnabled
        if (want == fullscreen) { fsTimer = 0f; return }
        fsTimer += dt
        if (fsTimer < 0.8f) return
        fsTimer = 0f
        fullscreen = want
        if (want) tuck() else untuck()
    }

    /** Shrink and float into the nearest corner so he stays out of the way of the video or game. */
    private fun tuck() {
        wasPinned = body.pinned
        prevX = body.x
        prevY = body.y
        brain.reset()
        val b = host.bounds()
        val cx = if (body.x < (b.left + b.right) / 2f) b.left else b.right
        val cy = if (body.y < (b.top + b.bottom) / 2f) b.top else b.bottom
        body.pin(cx, cy)
    }

    private fun untuck() {
        brain.reset()
        if (wasPinned) body.pin(prevX, prevY) else body.endHover()
    }

    fun spawn(x: Float, y: Float) {
        body.x = x
        body.y = y
    }

    fun isCalm() = body.isSettled() && !pressing

    /** Used on startup so he reappears floating where he was left instead of dropping to the floor. */
    fun pinHere() {
        body.pin(body.x, body.y)
    }

    fun setActivity(level: Float) {
        brain.activity = level
    }

    fun goHome() {
        val b = host.bounds()
        body.teleport(b.right, b.bottom)
        brain.reset()
    }

    fun tick(dt: Float) {
        val b: RectF = host.bounds()
        if (pressing && !dragging) {
            val held = SystemClock.uptimeMillis() - downTime - LONG_MS
            if (held > 0) brain.onPress((held / 2500f).coerceIn(0f, 1f))
        }
        if (dragging) brain.onDragMove(body.speed01())

        updateFullscreen(dt)
        scale += ((if (fullscreen) TUCK_SCALE else 1f) - scale) * minOf(1f, dt * 6f)
        // He can't move through the air without the jetpack, but can idle floating or bounce without it.
        gear.jetOn = body.travelling
        gear.update(dt)
        body.jetActive = gear.jetAmt > 0.3f
        brain.update(dt, b)
        body.step(dt, b, motion)
        face.update(dt)
        renderer.update(dt, body, gear)
        host.place(body.x, body.y)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        canvas.save()
        canvas.scale(scale, scale, dims.cx, dims.cy)
        renderer.draw(canvas, body, face, gear)
        canvas.restore()
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            // Best effort: Android may not deliver touches that land in other apps.
            MotionEvent.ACTION_OUTSIDE -> {
                gear.onTap()
                // Newer Android zeroes the position of touches in other apps, so only use real ones.
                if (dodgeEnabled && !pressing && (e.rawX != 0f || e.rawY != 0f)) {
                    val bx = body.x + dims.cx
                    val by = body.y + dims.cy
                    if (hypot(e.rawX - bx, e.rawY - by) < 110f * dims.d) brain.dodge(e.rawX, bx)
                }
                return false
            }
            MotionEvent.ACTION_DOWN -> {
                // Undo the shrink so the touch area matches what is drawn.
                val ux = dims.cx + (e.x - dims.cx) / scale
                val uy = dims.cy + (e.y - dims.cy) / scale
                if (!renderer.hit(ux, uy)) return false
                gear.onTap()
                tracker = VelocityTracker.obtain().also { it.addMovement(e) }
                downRawX = e.rawX; downRawY = e.rawY
                downBodyX = body.x; downBodyY = body.y
                downTime = SystemClock.uptimeMillis()
                pressing = true
                dragging = false
                brain.onTouchDown()
            }
            MotionEvent.ACTION_MOVE -> {
                if (!pressing) return false
                tracker?.addMovement(e)
                val dx = e.rawX - downRawX
                val dy = e.rawY - downRawY
                if (!dragging && hypot(dx, dy) > slop) {
                    dragging = true
                    body.grab()
                    brain.onDragStart()
                }
                if (dragging) {
                    val b = host.bounds()
                    body.x = (downBodyX + dx).coerceIn(b.left, b.right)
                    body.y = (downBodyY + dy).coerceIn(b.top, b.bottom)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!pressing) return false
                tracker?.addMovement(e)
                finishTouch(e.actionMasked == MotionEvent.ACTION_UP)
            }
            else -> return super.onTouchEvent(e)
        }
        return true
    }

    private fun finishTouch(isUp: Boolean) {
        val now = SystemClock.uptimeMillis()
        pressing = false
        brain.onTouchEnd()
        if (dragging) {
            tracker?.computeCurrentVelocity(1000)
            body.release(tracker?.xVelocity ?: 0f, tracker?.yVelocity ?: 0f, host.bounds())
            brain.onDragEnd()
            dragging = false
        } else if (isUp) {
            when {
                now - downTime >= LONG_MS -> brain.onLongPressRelease()
                now - lastTapTime < DOUBLE_MS -> {
                    brain.onDoubleTap()
                    onDoubleTap?.invoke()
                    lastTapTime = 0L
                }
                else -> {
                    brain.onTap()
                    lastTapTime = now
                }
            }
        }
        tracker?.recycle()
        tracker = null
    }

    private companion object {
        const val LONG_MS = 450L
        const val DOUBLE_MS = 300L
        const val TUCK_SCALE = 0.7f
    }
}
