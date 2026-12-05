package com.example.blobbo.blob

import android.graphics.RectF
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Position, velocity and squishiness. Coordinates are the overlay window's top-left in screen px.
 * Deformation is one spring: positive = wider/shorter, negative = taller/narrower.
 */
class BlobBody(private val d: Float) {
    var x = 0f
    var y = 0f
    var vx = 0f
        private set
    var vy = 0f
        private set
    var held = false
        private set
    var hovering = false
        private set
    var onFloor = false
        private set
    /** 0 on the floor .. 1 at the top; drives the shadow. */
    var height = 0f
        private set
    var time = 0f
        private set
    var wobble = 0f
    var breath = 1f
    var wiggleT = 0f
        private set

    private var a = 0f
    private var av = 0f
    private var stretch = 0f
    private var rot = 0f
    private var rotV = 0f
    private var spinT = -1f
    private var spinDir = 1f
    private var hx = 0f
    private var hy = 0f
    private var sx = 0f
    private var sy = 0f
    private var lastX = 0f
    private var lastY = 0f

    private val gravity = 2600f * d
    private val restitution = 0.5f
    private val minBounce = 260f * d

    val scaleX: Float get() = 1f + deform()
    val scaleY: Float get() = 1f - deform() * 0.9f
    val angle: Float get() = rot + spinAngle()

    private fun deform() =
        a + stretch + sin(time * 2.1f) * 0.012f * breath + sin(time * 19f) * 0.05f * wobble

    private fun spinAngle(): Float {
        if (spinT < 0f) return 0f
        return 360f * spinDir * (spinT * spinT * (3f - 2f * spinT))
    }

    fun step(dt: Float, b: RectF) {
        if (dt <= 0f) return
        time += dt
        onFloor = false

        if (held) {
            val k = min(1f, dt * 14f)
            sx += ((x - lastX) / dt - sx) * k
            sy += ((y - lastY) / dt - sy) * k
            lastX = x
            lastY = y
        } else {
            if (hovering) {
                vx += ((hx - x) * 14f - vx * 6.5f) * dt
                vy += ((hy - y) * 14f - vy * 6.5f) * dt
            } else {
                vy += gravity * dt
                vx -= vx * 0.35f * dt
            }
            x += vx * dt
            y += vy * dt
            collide(b, dt)
            sx = vx
            sy = vy
        }

        height = ((b.bottom - y) / max(1f, b.bottom - b.top)).coerceIn(0f, 1f)
        animate(dt)
    }

    private fun collide(b: RectF, dt: Float) {
        if (x < b.left) {
            x = b.left
            if (vx < 0f) { impact(-vx, true); vx = -vx * restitution }
        } else if (x > b.right) {
            x = b.right
            if (vx > 0f) { impact(vx, true); vx = -vx * restitution }
        }
        if (y < b.top) {
            y = b.top
            if (vy < 0f) { impact(-vy, false); vy = -vy * restitution }
        } else if (y >= b.bottom) {
            y = b.bottom
            if (vy > minBounce) { impact(vy, false); vy = -vy * restitution } else vy = 0f
        }
        if (y >= b.bottom - 1f && !hovering) {
            vx -= vx * min(1f, 6f * dt)
            onFloor = vy >= 0f
        }
    }

    /** Squash along the hit axis; the spring then overshoots back. */
    private fun impact(speed: Float, horizontal: Boolean) {
        val amt = (speed / (1800f * d)).coerceIn(0f, 1f) * 0.34f
        a += if (horizontal) -amt else amt
    }

    private fun animate(dt: Float) {
        av += (-300f * a - 13f * av) * dt
        a += av * dt

        val tgt = if (abs(sy) > abs(sx)) -min(1f, abs(sy) / (1500f * d)) * 0.14f
        else min(1f, abs(sx) / (1500f * d)) * 0.08f
        stretch += (tgt - stretch) * min(1f, dt * 12f)

        // Lean with motion; while dragged, trail behind the finger instead.
        val lean = (if (held) -1f else 1f) * (sx / (1100f * d)).coerceIn(-1f, 1f) * 14f
        val shake = if (wiggleT > 0f) sin(time * 22f) * 9f * min(1f, wiggleT * 3f) else 0f
        val target = lean + shake + sin(time * 17f) * 8f * wobble
        rotV += ((target - rot) * 90f - rotV * 11f) * dt
        rot += rotV * dt

        if (wiggleT > 0f) wiggleT -= dt
        if (spinT >= 0f) {
            spinT += dt / 0.9f
            if (spinT >= 1f) spinT = -1f
        }
    }

    fun isSettled() = !held && !hovering && onFloor && abs(vx) < 8f * d &&
        abs(a) < 0.02f && abs(av) < 0.3f && wiggleT <= 0f && spinT < 0f &&
        abs(rot) < 1.5f && wobble == 0f

    fun speed01(): Float = min(1f, abs(sx) / (1500f * d) + abs(sy) / (1500f * d))

    fun grab() {
        held = true
        hovering = false
        vx = 0f; vy = 0f; sx = 0f; sy = 0f
        lastX = x; lastY = y
    }

    fun release(ivx: Float, ivy: Float) {
        held = false
        val cap = 4000f * d
        vx = (ivx * 0.8f).coerceIn(-cap, cap)
        vy = (ivy * 0.8f).coerceIn(-cap, cap)
    }

    fun hover(tx: Float, ty: Float) { hx = tx; hy = ty; hovering = true }
    fun endHover() { hovering = false }
    fun hop(up: Float, side: Float) { vy = -up; vx = side }
    fun squash(amt: Float) { a += amt }
    fun wiggle(seconds: Float) { wiggleT = seconds }
    fun spin() {
        spinDir = if (Random.nextBoolean()) 1f else -1f
        spinT = 0f
    }
}
