package com.example.blobbo.blob

import android.content.Context
import android.graphics.Canvas
import android.graphics.RectF
import android.os.SystemClock
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.hypot

interface BlobHost {
    fun place(x: Float, y: Float)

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
    private val brain = BlobBrain(body, face, gear, dims.d)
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

    fun spawn(x: Float, y: Float) {
        body.x = x
        body.y = y
    }

    fun isCalm() = body.isSettled() && !pressing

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
        renderer.draw(canvas, body, face, gear)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            // Best effort: Android may not deliver touches that land in other apps.
            MotionEvent.ACTION_OUTSIDE -> {
                gear.onTap()
                return false
            }
            MotionEvent.ACTION_DOWN -> {
                if (!renderer.hit(e.x, e.y)) return false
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
            body.release(tracker?.xVelocity ?: 0f, tracker?.yVelocity ?: 0f)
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
    }
}
