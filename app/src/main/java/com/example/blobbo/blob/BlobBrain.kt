package com.example.blobbo.blob

import android.graphics.RectF
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * Picks idle behaviours and reacts to touch. Weighted by energy and by what he is wearing,
 * with a short memory so he doesn't repeat himself.
 */
class BlobBrain(
    private val body: BlobBody,
    private val face: BlobFace,
    private val gear: BlobGear,
    private val d: Float
) {
    private enum class Act {
        REST, STILL, HOP, EXCITED, LEVITATE, SPIN, WIGGLE, NAP, CONFUSED, WATCH, DANCE, POSE, FLY, DODGE
    }

    private var act = Act.REST
    private var actT = 0f
    private var actDur = 2f
    private var phase = 0
    private var count = 0
    private var dir = 0f
    private var lookT = 0f
    private var beatT = 0f
    private var beats = 0
    private var wx = 0f
    private var wy = 0f
    private var energy = 0.7f
    private var bounds = RectF()
    private var wasShaking = false
    private val recent = ArrayDeque<Act>()
    /** Set while he is tucked into a corner (full screen): he stays put. */
    var tucked = false

    /** True while the double-tap menu is open: he stays exactly where he is, doing nothing. */
    var hold = false
        set(v) {
            field = v
            if (v) {
                begin(Act.REST)
                if (body.hovering && !body.held) body.pin(body.x, body.y)
            }
        }
    var screen = ScreenContext.NONE
        private set
    private var ctxCool = 0f
    private var dodgeCool = 0f
    private var dodgeDir = 1f

    /** Higher = fewer long rests and more movement (from settings). */
    var activity = 1f

    fun update(dt: Float, b: RectF) {
        bounds = b
        if (body.held) return
        if (hold) { actT = 0f; lookAround(dt); return }

        val shaking = body.shaking
        if (shaking) face.show(if (body.shakeLevel > 0.6f) Mood.DIZZY else Mood.SURPRISED, 0.4f)
        else if (wasShaking) face.show(Mood.DIZZY, 1.6f)
        wasShaking = shaking

        // Sideways/upside-down phone or shaking: no scripted behaviour, just look around.
        if (!body.gravityDown || shaking) {
            if (body.hovering) body.endHover()
            if (act != Act.REST) begin(Act.REST)
            lookAround(dt)
            return
        }
        actT += dt
        ctxCool -= dt
        dodgeCool -= dt
        when (act) {
            Act.REST -> { lookAround(dt); if (actT > actDur) next() }
            Act.STILL, Act.WIGGLE, Act.WATCH, Act.POSE -> if (actT > actDur) next()
            Act.CONFUSED -> { face.lookAt(sin(actT * 4f), 0f); if (actT > actDur) next() }
            Act.HOP, Act.EXCITED -> hop()
            Act.LEVITATE -> levitate()
            Act.SPIN -> if (actT > 1.1f) next()
            Act.NAP -> if (actT > actDur) wake()
            Act.DANCE -> dance(dt)
            Act.FLY -> fly()
            Act.DODGE -> dodgeStep()
        }
    }

    // ---- touch reactions ----

    fun onTouchDown() {
        body.squash(0.12f)
        face.show(Mood.SQUISHED, 0.3f)
    }

    fun onPress(progress: Float) {
        body.wobble = progress
        face.show(if (progress > 0.7f) Mood.DIZZY else Mood.SQUISHED, 0.2f)
    }

    fun onTouchEnd() { body.wobble = 0f }

    fun onDragStart() {
        begin(Act.REST)
        face.show(Mood.SURPRISED, 0.5f)
    }

    fun onDragMove(speed: Float) {
        body.wobble = 0.35f + 0.65f * speed
        face.show(if (speed > 0.5f) Mood.SQUISHED else Mood.SURPRISED, 0.25f)
    }

    fun onDragEnd() {
        body.wobble = 0f
        face.show(Mood.SURPRISED, 0.7f)
        begin(Act.REST)
    }

    fun reset() {
        begin(Act.REST)
        face.show(Mood.HAPPY, 1f)
    }

    fun onLongPressRelease() {
        body.squash(-0.15f)
        face.show(Mood.HAPPY, 1f)
    }

    fun onTap() {
        if (act == Act.NAP) { wake(); return }
        if (body.hovering) {
            body.squash(0.1f); body.wiggle(0.8f); face.show(Mood.HAPPY, 1f)
            return
        }
        face.show(Mood.SURPRISED, 0.25f)
        // (hovering, including pinned, was handled above, so he is on a floor or falling here)
        if (!body.onFloor) { body.squash(0.1f); return }
        when (Random.nextInt(5)) {
            0 -> { begin(Act.HOP); count = 1; dir = 0f }
            1 -> begin(Act.WIGGLE)
            2 -> begin(Act.CONFUSED)
            3 -> { begin(Act.EXCITED); count = 2 }
            else -> begin(Act.SPIN)
        }
    }

    // ---- screen awareness and dodging ----

    /** What the foreground app looks like; he reacts to a change only some of the time. */
    fun onContext(c: ScreenContext) {
        screen = c
        if (hold || c == ScreenContext.NONE || ctxCool > 0f || Random.nextFloat() > 0.6f) return
        if (act == Act.NAP || body.held) return
        ctxCool = 45f
        when (c) {
            ScreenContext.VIDEO -> { begin(Act.WATCH); face.show(Mood.SURPRISED, 1.5f) }
            ScreenContext.GAME -> { if (body.onFloor || body.pinned) { begin(Act.EXCITED); count = 2 } }
            ScreenContext.MUSIC -> begin(Act.DANCE)
            ScreenContext.STUDY -> begin(Act.STILL)
            ScreenContext.BROWSE, ScreenContext.SOCIAL -> begin(Act.WATCH)
            ScreenContext.NONE -> Unit
        }
    }

    /** A touch landed nearby in another app: scoot away along the floor (best effort). */
    fun dodge(touchX: Float, bodyCx: Float) {
        if (hold || dodgeCool > 0f || body.held || body.pinned || !body.onFloor) return
        if (act == Act.DODGE || act == Act.FLY || act == Act.NAP) return
        dodgeCool = 2f
        dodgeDir = if (touchX < bodyCx) 1f else -1f
        begin(Act.DODGE)
    }

    private fun dodgeStep() {
        when (phase) {
            0 -> {
                val dist = (110f + Random.nextFloat() * 90f) * d * dodgeDir
                wx = (body.x + dist).coerceIn(bounds.left, bounds.right)
                wy = bounds.bottom
                body.hover(wx, wy, 1400f * d)
                phase = 1; actT = 0f
            }
            1 -> if (distTo(wx, wy) < 20f * d || actT > 1.5f) { body.endHover(); phase = 2 }
            2 -> if (body.onFloor) next()
        }
    }

    fun onDoubleTap() {
        if (hold) return
        if (body.hovering) { body.wiggle(1f); face.show(Mood.EXCITED, 1f) }
        else if (body.onFloor) { begin(Act.SPIN); face.show(Mood.EXCITED, 1.2f) }
    }

    // ---- behaviour selection ----

    private fun next() {
        if (!body.onFloor && !body.pinned) { begin(Act.REST); actDur = 0.3f; return }
        adjustEnergy(act)
        // Floating where the user put him: skip anything that needs a floor or moves him away.
        val free = if (body.pinned) 0f else 1f
        // Moving on his own (needs no floor) is fine from a floating spot, but not while tucked away.
        val roam = if (tucked) 0f else 1f
        val e = energy
        val hp = gear.headphones
        val sg = gear.sunglassesOn
        val music = hp && gear.musicPlaying
        val musicNow = music || screen == ScreenContext.MUSIC
        val watching = screen == ScreenContext.VIDEO || screen == ScreenContext.GAME ||
            screen == ScreenContext.BROWSE || screen == ScreenContext.SOCIAL
        val calm = if (screen == ScreenContext.STUDY) 0.3f else 1f
        val gameBoost = if (screen == ScreenContext.GAME) 2f else 1f
        // Headphones: more dancing, less attention to surroundings. Sunglasses: more posing.
        val base = mapOf(
            Act.REST to 3f / activity,
            Act.STILL to 1f / activity,
            Act.HOP to 2f * (0.5f + e) * free * calm,
            Act.EXCITED to 0.8f * e * free * calm * gameBoost,
            Act.LEVITATE to 1.4f * (0.4f + e) * roam * (if (gear.enabled) 1f else 0f),
            Act.SPIN to 0.7f * (0.5f + e) * calm,
            Act.WIGGLE to 1f,
            Act.NAP to (1.2f - e) * 2.2f * (if (musicNow) 0.3f else 1f),
            Act.CONFUSED to 0.6f * (if (hp) 0.3f else if (sg) 0.5f else 1f),
            Act.WATCH to 1.2f * (if (hp) 0.3f else 1f) * (if (watching) 2.5f else 1f),
            Act.DANCE to (if (music) 4f else if (screen == ScreenContext.MUSIC) 2f else if (hp) 1.6f else 0.4f) * calm,
            Act.POSE to (if (sg) 1.8f else 0f),
            Act.FLY to (if (gear.enabled) 0.7f * (0.4f + e) * roam * calm else 0f),
            Act.DODGE to 0f
        )
        val weights = base.mapValues { (a, w) -> w * 0.3f.pow(recent.count { it == a }) }
        var r = Random.nextFloat() * weights.values.sum()
        var pick = Act.REST
        for ((a, w) in weights) {
            r -= w
            if (r <= 0f) { pick = a; break }
        }
        recent.addLast(pick)
        if (recent.size > 3) recent.removeFirst()
        begin(pick)
    }

    private fun adjustEnergy(done: Act) {
        energy = when (done) {
            Act.HOP, Act.EXCITED, Act.SPIN, Act.LEVITATE, Act.DODGE -> energy - 0.06f
            Act.FLY -> energy - 0.08f
            Act.DANCE -> energy - 0.04f
            Act.REST, Act.STILL, Act.WATCH -> energy + 0.02f
            else -> energy
        }.coerceIn(0.1f, 1f)
    }

    private fun begin(a: Act) {
        act = a; actT = 0f; phase = 0; count = 0
        face.base = when {
            a == Act.NAP -> Mood.SLEEPY
            screen == ScreenContext.STUDY && (a == Act.REST || a == Act.STILL) -> Mood.THINK
            else -> Mood.NEUTRAL
        }
        body.breath = if (a == Act.NAP) 2.5f else 1f
        body.poseTilt = 0f
        val rnd = Random.nextFloat()
        when (a) {
            Act.REST -> actDur = (1.5f + rnd * 2.5f) / activity
            Act.STILL -> actDur = (2f + rnd * 3f) / activity
            Act.HOP -> {
                count = 1 + Random.nextInt(3)
                dir = listOf(-1f, 0f, 1f).random()
                face.show(Mood.HAPPY, 0.8f)
            }
            Act.EXCITED -> { count = 3 + Random.nextInt(3); dir = 0f; face.show(Mood.EXCITED, 2.5f) }
            Act.LEVITATE -> {
                wx = bounds.left + (bounds.right - bounds.left) * (0.1f + Random.nextFloat() * 0.8f)
                wy = pickY()
                body.hover(wx, wy)
                actDur = 6f + rnd * 6f
                face.show(Mood.HAPPY, 1.2f)
            }
            Act.SPIN -> { body.hop(380f * d, 0f); body.spin(); face.show(Mood.HAPPY, 1.2f) }
            Act.WIGGLE -> { actDur = 1.4f; body.wiggle(1.4f); face.show(Mood.HAPPY, 1.4f) }
            Act.NAP -> actDur = 6f + rnd * 4f
            Act.CONFUSED -> { actDur = 2.6f; body.wiggle(0.5f); face.show(Mood.CONFUSED, 2.6f) }
            Act.WATCH -> {
                actDur = 3f + rnd * 2f
                if (screen == ScreenContext.VIDEO || screen == ScreenContext.GAME) face.lookAt(0f, -0.3f)
                else face.lookAt(Random.nextFloat() * 2f - 1f, (Random.nextFloat() * 2f - 1f) * 0.6f)
            }
            Act.DANCE -> { actDur = 6f + rnd * 4f; beatT = 0f; beats = 0; face.show(Mood.HAPPY, actDur) }
            Act.POSE -> {
                actDur = 2.4f
                body.poseTilt = if (Random.nextBoolean()) 12f else -12f
                body.squash(-0.1f)
                face.show(Mood.SMUG, actDur)
                if (Random.nextInt(3) == 0) { body.hop(300f * d, 0f); body.spin() }
            }
            Act.FLY -> { count = 2 + Random.nextInt(3); body.squash(0.15f); face.show(Mood.EXCITED, 2f) }
            Act.DODGE -> { body.squash(0.15f); face.show(Mood.SURPRISED, 0.8f) }
        }
    }

    private fun wake() {
        body.squash(-0.28f)
        energy = 0.9f
        begin(Act.STILL)
        actDur = 0.8f
        face.show(Mood.SURPRISED, 0.7f)
    }

    private fun lookAround(dt: Float) {
        // With headphones on he is absorbed: eyes stay put, slightly down.
        if (gear.headphones) { face.lookAt(0f, 0.25f); return }
        if (screen == ScreenContext.STUDY) { face.lookAt(-0.6f, -0.7f); return }
        lookT -= dt
        if (lookT <= 0f) {
            lookT = 0.8f + Random.nextFloat() * 2f
            face.lookAt(Random.nextFloat() * 2f - 1f, (Random.nextFloat() * 2f - 1f) * 0.5f)
        }
    }

    // ---- multi-step behaviours ----

    /** phase 0: crouch, 1: wait for the crouch to read, 2: airborne until landed. */
    private fun hop() {
        val fast = act == Act.EXCITED
        when (phase) {
            0 -> { body.squash(if (fast) 0.12f else 0.18f); phase = 1; actT = 0f }
            1 -> if (actT > (if (fast) 0.1f else 0.18f)) {
                val up = (if (fast) 430f else 520f + Random.nextFloat() * 180f) * d
                if (dir > 0f && body.x > bounds.right - 40f * d) dir = -1f
                if (dir < 0f && body.x < bounds.left + 40f * d) dir = 1f
                body.hop(up, dir * (150f + Random.nextFloat() * 170f) * d)
                phase = 2; actT = 0f
            }
            2 -> if (actT > 0.3f && body.onFloor) {
                count--
                if (count > 0) phase = 0 else next()
            }
        }
    }

    private fun levitate() {
        if (phase == 0) {
            if (count == 0 && actT > actDur * 0.4f) {
                count = 1
                if (Random.nextBoolean()) body.spin() else body.wiggle(1f)
            }
            if (actT > actDur) {
                // Landed in the top half: he simply stays floating there.
                if (inTopHalf(wy)) { body.pin(wx, wy); next() } else { body.endHover(); phase = 1 }
            }
        } else if (body.onFloor) {
            next()
        }
    }

    /** Bob on every beat, with an occasional little spin. */
    private fun dance(dt: Float) {
        beatT += dt
        if (beatT >= 0.46f) {
            beatT -= 0.46f
            beats++
            body.squash(0.07f)
            if (beats % 2 == 0 && body.onFloor) body.hop(170f * d, 0f) else body.wiggle(0.25f)
            if (beats % 8 == 0 && Random.nextInt(3) == 0) body.spin()
        }
        if (actT > actDur) next()
    }

    /** Jetpack flight: a few waypoints, an optional barrel roll, then a soft landing. */
    private fun fly() {
        when (phase) {
            0 -> if (actT > 0.2f) { nextWaypoint(); phase = 1; actT = 0f }
            1 -> if (distTo(wx, wy) < 30f * d || actT > 3.5f) {
                count--
                if (count > 0) {
                    if (Random.nextInt(3) == 0) body.spin()
                    nextWaypoint()
                    actT = 0f
                } else {
                    wx = bounds.left + (bounds.right - bounds.left) * (0.1f + Random.nextFloat() * 0.8f)
                    wy = if (Random.nextFloat() < TOP_CHANCE) bounds.top + (bounds.bottom - bounds.top) * (0.05f + Random.nextFloat() * 0.4f) else bounds.bottom
                    body.hover(wx, wy, 700f * d)
                    phase = 2; actT = 0f
                }
            }
            2 -> if (distTo(wx, wy) < 20f * d || actT > 4f) {
                if (inTopHalf(wy)) { body.pin(wx, wy); next() } else { body.endHover(); phase = 3 }
            }
            3 -> if (body.onFloor) next()
        }
    }

    private fun nextWaypoint() {
        val w = bounds.right - bounds.left
        val h = bounds.bottom - bounds.top
        wx = bounds.left + w * (0.05f + Random.nextFloat() * 0.9f)
        wy = bounds.top + h * (0.1f + Random.nextFloat() * 0.65f)
        body.hover(wx, wy, 1000f * d)
    }

    private fun inTopHalf(y: Float) = y < (bounds.top + bounds.bottom) / 2f

    /** 60% of the time he picks a spot in the top half of the screen. */
    private fun pickY(): Float {
        val h = bounds.bottom - bounds.top
        val f = if (Random.nextFloat() < TOP_CHANCE) 0.05f + Random.nextFloat() * 0.42f else 0.55f + Random.nextFloat() * 0.35f
        return bounds.top + h * f
    }

    private companion object {
        const val TOP_CHANCE = 0.6f
    }

    private fun distTo(x: Float, y: Float) = hypot(body.x - x, body.y - y)
}
