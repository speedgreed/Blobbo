package com.example.blobbo.blob

import android.graphics.RectF
import kotlin.math.abs
import kotlin.math.hypot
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
    /** True while the phone is roughly upright, i.e. the bottom edge is a floor. */
    var gravityDown = true
        private set
    var shakeLevel = 0f
        private set
    /** 0 on the floor .. 1 at the top; drives the shadow. */
    var height = 0f
        private set
    var time = 0f
        private set
    /** 0..1 smoothed acceleration; drives jetpack flames. */
    var thrust = 0f
        private set
    var wobble = 0f
    var breath = 1f
    var wiggleT = 0f
        private set

    /** Set by the view while the jetpack is on: lean/stretch follow acceleration instead of velocity. */
    var jetActive = false
    /** Extra head tilt for confident poses, in degrees. */
    var poseTilt = 0f

    val shaking: Boolean get() = shakeLevel > 0.15f

    private var a = 0f
    private var av = 0f
    private var stretch = 0f
    private var rot = 0f
    private var rotV = 0f
    private var spinT = -1f
    private var spinDir = 1f
    private var spinCool = 0f
    private var hx = 0f
    private var hy = 0f
    private var hoverCap = 600f * d
    private var sx = 0f
    private var sy = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var pvx = 0f
    private var pvy = 0f
    private var accX = 0f
    private var accY = 0f

    private val gravity = 2600f * d
    private val restitution = 0.5f
    private val minBounce = 260f * d

    val scaleX: Float get() = 1f + deform()
    val scaleY: Float get() = 1f - deform() * 0.9f
    val angle: Float get() = rot + spinAngle()

    private fun wob() = max(wobble, shakeLevel * 0.9f)

    private fun deform() =
        a + stretch + sin(time * 2.1f) * 0.012f * breath + sin(time * 19f) * 0.05f * wob()

    private fun spinAngle(): Float {
        if (spinT < 0f) return 0f
        return 360f * spinDir * (spinT * spinT * (3f - 2f * spinT))
    }

    // Small tilts and hand jitter are ignored so he doesn't drift while the phone is held still.
    private fun dead(v: Float) = if (abs(v) < 0.07f) 0f else v
    private fun soft(v: Float) = if (v > 1.5f) v - 1.5f else if (v < -1.5f) v + 1.5f else 0f
    private fun push(acc: Float) = (soft(acc) * 265f * d).coerceIn(-6000f * d, 6000f * d)

    fun step(dt: Float, b: RectF, m: MotionState) {
        if (dt <= 0f) return
        time += dt
        onFloor = false
        shakeLevel = m.shake
        gravityDown = m.gy > 0.6f

        if (held) {
            val k = min(1f, dt * 14f)
            sx += ((x - lastX) / dt - sx) * k
            sy += ((y - lastY) / dt - sy) * k
            lastX = x
            lastY = y
            accX = 0f
            accY = 0f
        } else {
            val gxe = dead(m.gx)
            val gye = dead(m.gy)
            var gAx = 0f
            var gAy = 0f
            if (hovering) {
                vx += ((hx - x) * 14f - vx * 6.5f + gxe * 400f * d) * dt
                vy += ((hy - y) * 14f - vy * 6.5f) * dt
                val sp = hypot(vx, vy)
                if (sp > hoverCap) {
                    vx *= hoverCap / sp
                    vy *= hoverCap / sp
                }
            } else {
                gAx = gxe * gravity
                gAy = gye * gravity
                vx += gAx * dt
                vy += gAy * dt
                vx -= vx * 0.35f * dt
            }
            // Phone acceleration pushes him the opposite way, and tumbles him.
            vx += push(m.ax) * dt
            vy += push(m.ay) * dt
            rotV += soft(m.ax) * 250f * dt

            // Acceleration without gravity or wall hits: this is what the jetpack "feels".
            val ka = min(1f, dt * 15f)
            accX += ((vx - pvx) / dt - gAx - accX) * ka
            accY += ((vy - pvy) / dt - gAy - accY) * ka

            spinCool -= dt
            if (shakeLevel > 0.55f && spinCool <= 0f && spinT < 0f) {
                spin()
                spinCool = 1.3f
            }

            x += vx * dt
            y += vy * dt
            collide(b, dt)
            sx = vx
            sy = vy
            pvx = vx
            pvy = vy
        }

        val tt = min(1f, hypot(accX, accY) / (5000f * d))
        thrust += (tt - thrust) * min(1f, dt * (if (tt > thrust) 20f else 6f))

        height = ((b.bottom - y) / max(1f, b.bottom - b.top)).coerceIn(0f, 1f)
        animate(dt)
    }

    private fun collide(b: RectF, dt: Float) {
        if (x < b.left) {
            x = b.left
            if (vx < 0f) vx = bounce(-vx, true)
        } else if (x > b.right) {
            x = b.right
            if (vx > 0f) vx = -bounce(vx, true)
        }
        if (y < b.top) {
            y = b.top
            if (vy < 0f) vy = bounce(-vy, false)
        } else if (y > b.bottom) {
            y = b.bottom
            if (vy > 0f) vy = -bounce(vy, false)
        }

        val fk = min(1f, 6f * dt)
        val onBottom = y >= b.bottom - 1f
        if (onBottom || y <= b.top + 1f) vx -= vx * fk
        if (x <= b.left + 1f || x >= b.right - 1f) vy -= vy * fk
        onFloor = !hovering && onBottom && vy >= 0f
    }

    /** Returns the rebound speed (positive); slow hits just stop so he doesn't jitter against a wall. */
    private fun bounce(speed: Float, horizontal: Boolean): Float {
        if (speed <= minBounce) return 0f
        impact(speed, horizontal)
        return speed * restitution
    }

    /** Squash along the hit axis; the spring then overshoots back. */
    private fun impact(speed: Float, horizontal: Boolean) {
        val amt = (speed / (1800f * d)).coerceIn(0f, 1f) * 0.34f
        a += if (horizontal) -amt else amt
    }

    private fun animate(dt: Float) {
        av += (-300f * a - 13f * av) * dt
        a += av * dt

        var tgt = if (abs(sy) > abs(sx)) -min(1f, abs(sy) / (1500f * d)) * 0.14f
        else min(1f, abs(sx) / (1500f * d)) * 0.08f
        // Lean with motion; while dragged, trail behind the finger instead.
        var lean = (if (held) -1f else 1f) * (sx / (1100f * d)).coerceIn(-1f, 1f) * 14f

        if (jetActive) {
            // Stretch along the thrust axis while accelerating, squash while braking, tilt into the push.
            val accN = min(1f, hypot(accX, accY) / (5000f * d))
            val braking = accX * sx + accY * sy < 0f
            val axis = if (abs(accY) > abs(accX)) -1f else 1f
            tgt = axis * accN * (if (braking) -0.09f else 0.12f)
            lean += (accX / (5000f * d)).coerceIn(-1f, 1f) * 18f
        }
        stretch += (tgt - stretch) * min(1f, dt * 12f)

        val shake = if (wiggleT > 0f) sin(time * 22f) * 9f * min(1f, wiggleT * 3f) else 0f
        val target = lean + shake + poseTilt + sin(time * 17f) * 8f * wob()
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
        abs(rot - poseTilt) < 1.5f && wobble == 0f && shakeLevel < 0.05f && thrust < 0.02f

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
        pvx = vx; pvy = vy
    }

    fun teleport(nx: Float, ny: Float) {
        x = nx; y = ny
        vx = 0f; vy = 0f; pvx = 0f; pvy = 0f
        hovering = false
    }

    fun hover(tx: Float, ty: Float, maxSpeed: Float = 600f * d) {
        hx = tx; hy = ty
        hoverCap = maxSpeed
        hovering = true
    }

    fun endHover() { hovering = false }
    fun hop(up: Float, side: Float) { vy = -up; vx = side }
    fun squash(amt: Float) { a += amt }
    fun wiggle(seconds: Float) { wiggleT = seconds }
    fun spin() {
        spinDir = if (Random.nextBoolean()) 1f else -1f
        spinT = 0f
    }
}
