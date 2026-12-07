package com.example.blobbo.blob

import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

enum class Mood { NEUTRAL, HAPPY, EXCITED, SURPRISED, SQUISHED, SLEEPY, CONFUSED, DIZZY, SMUG, THINK }

class BlobFace {
    /** Resting expression; temporary reactions override it via show(). */
    var base = Mood.NEUTRAL
    var mood = Mood.NEUTRAL
        private set
    var lookX = 0f
        private set
    var lookY = 0f
        private set
    var blink = 0f
        private set

    private var heldMood = Mood.NEUTRAL
    private var holdT = 0f
    private var blinkIn = 2f
    private var blinkT = 0f
    private var tgtX = 0f
    private var tgtY = 0f

    fun show(m: Mood, seconds: Float) {
        heldMood = m
        holdT = seconds
    }

    fun lookAt(x: Float, y: Float) {
        tgtX = x.coerceIn(-1f, 1f)
        tgtY = y.coerceIn(-1f, 1f)
    }

    fun update(dt: Float) {
        if (holdT > 0f) holdT -= dt
        mood = if (holdT > 0f) heldMood else base

        blinkIn -= dt
        if (blinkIn <= 0f && blinkT <= 0f) {
            blinkT = BLINK_LEN
            blinkIn = 2f + Random.nextFloat() * 3.5f
        }
        if (blinkT > 0f) {
            blinkT -= dt
            blink = sin(PI.toFloat() * (1f - blinkT / BLINK_LEN).coerceIn(0f, 1f))
        } else {
            blink = 0f
        }

        val k = (dt * 10f).coerceAtMost(1f)
        lookX += (tgtX - lookX) * k
        lookY += (tgtY - lookY) * k
    }

    private companion object {
        const val BLINK_LEN = 0.16f
    }
}
