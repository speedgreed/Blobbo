package com.example.blobbo.blob

import android.os.SystemClock
import kotlin.math.min
import kotlin.random.Random

/**
 * What Blobbo is wearing. The monitor sets the targets, update() eases the visible amounts (0..1).
 * The jetpack is not a permanent item: the brain straps it on only while he flies.
 */
class BlobGear {
    var enabled = true
        set(value) {
            field = value
            if (!value) { sunglassesOn = false; jetOn = false }
        }

    var headphonesWanted = false
    var musicPlaying = false

    var sunglassesOn = false
        private set

    var jetOn = false
        set(value) { field = value && enabled }

    val headphones: Boolean get() = enabled && headphonesWanted

    var hpAmt = 0f
        private set
    var sgAmt = 0f
        private set
    var jetAmt = 0f
        private set

    private var until = 0L
    private var lastRoll = 0L
    private val taps = LongArray(6)
    private var tapIdx = 0

    fun update(dt: Float) {
        val k = min(1f, dt * 6f)
        hpAmt += ((if (headphones) 1f else 0f) - hpAmt) * k
        sgAmt += ((if (sunglassesOn) 1f else 0f) - sgAmt) * k
        jetAmt += ((if (jetOn) 1f else 0f) - jetAmt) * min(1f, dt * 8f)
        if (sunglassesOn && SystemClock.elapsedRealtime() > until) sunglassesOn = false
    }

    /** 20% chance, at most once a minute, and only when a qualifying event calls this (never per frame). */
    fun qualifyingEvent() {
        val now = SystemClock.elapsedRealtime()
        if (!enabled || sunglassesOn || now - lastRoll < 60_000L) return
        lastRoll = now
        if (Random.nextFloat() < 0.2f) {
            sunglassesOn = true
            until = now + 120_000L + Random.nextLong(120_000L)
        }
    }

    /** "Frequent tapping" means 6 taps within 3 seconds. */
    fun onTap() {
        val now = SystemClock.elapsedRealtime()
        taps[tapIdx] = now
        tapIdx = (tapIdx + 1) % taps.size
        val oldest = taps[tapIdx]
        if (oldest != 0L && now - oldest < 3000L) {
            taps.fill(0L)
            qualifyingEvent()
        }
    }
}
