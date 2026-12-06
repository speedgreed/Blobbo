package com.example.blobbo.sensors

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import android.view.WindowManager
import com.example.blobbo.blob.MotionState
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Feeds MotionState from the phone's sensors. Prefers the fused gravity + linear-acceleration
 * sensors (no false "shakes" when you simply rotate the phone); falls back to the raw accelerometer.
 * Only registered while the screen is on and the setting is enabled.
 */
class MotionSensor(context: Context, private val state: MotionState) : SensorEventListener {
    private val sm = context.getSystemService(SensorManager::class.java)
    private val wm = context.getSystemService(WindowManager::class.java)
    private val gravitySensor: Sensor? = sm.getDefaultSensor(Sensor.TYPE_GRAVITY)
    private val linearSensor: Sensor? = sm.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
    private val accelSensor: Sensor? = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val fused = gravitySensor != null && linearSensor != null

    var sensitivity = 1f

    private var running = false
    private var rotation = Surface.ROTATION_0
    private var primed = false
    private var gX = 0f
    private var gY = 0f
    private var gZ = 0f
    private var events = 0
    private var tx = 0f
    private var ty = 0f

    fun start() {
        if (running) return
        updateRotation()
        primed = false
        val rate = SensorManager.SENSOR_DELAY_GAME
        running = if (fused) {
            sm.registerListener(this, gravitySensor, rate)
            sm.registerListener(this, linearSensor, rate)
            true
        } else if (accelSensor != null) {
            sm.registerListener(this, accelSensor, rate)
            true
        } else false
    }

    fun stop() {
        if (!running) return
        sm.unregisterListener(this)
        running = false
        state.reset()
    }

    @Suppress("DEPRECATION")
    fun updateRotation() {
        rotation = wm.defaultDisplay.rotation
    }

    override fun onSensorChanged(e: SensorEvent) {
        // Re-read the display rotation now and then in case a config change was missed.
        if (++events % 50 == 0) updateRotation()
        remap(e.values[0], e.values[1])
        when (e.sensor.type) {
            Sensor.TYPE_GRAVITY -> setGravity(tx, ty)
            Sensor.TYPE_LINEAR_ACCELERATION -> setLinear(tx, ty, e.values[2])
            else -> {
                val z = e.values[2]
                if (!primed) { gX = tx; gY = ty; gZ = z; primed = true }
                gX += (tx - gX) * 0.08f
                gY += (ty - gY) * 0.08f
                gZ += (z - gZ) * 0.08f
                setGravity(gX, gY)
                setLinear(tx - gX, ty - gY, z - gZ)
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    /** Device axes -> current screen axes (x right, y up), accounting for display rotation. */
    private fun remap(x: Float, y: Float) {
        when (rotation) {
            Surface.ROTATION_90 -> { tx = -y; ty = x }
            Surface.ROTATION_180 -> { tx = -x; ty = -y }
            Surface.ROTATION_270 -> { tx = y; ty = -x }
            else -> { tx = x; ty = y }
        }
    }

    // Sensors read the reaction to gravity, so the pull on screen is the opposite of x and y-up flipped to y-down.
    private fun setGravity(x: Float, y: Float) {
        state.gx = (-x / G).coerceIn(-1f, 1f)
        state.gy = (y / G).coerceIn(-1f, 1f)
    }

    private fun setLinear(lx: Float, ly: Float, lz: Float) {
        // Blobbo is pushed the opposite way to the phone's acceleration.
        state.ax = -lx
        state.ay = ly
        val m = sqrt(lx * lx + ly * ly + lz * lz)
        val target = ((m - 6f / sensitivity) / (14f / sensitivity)).coerceIn(0f, 1f)
        state.shake = max(target, state.shake * 0.97f)
    }

    private companion object {
        const val G = 9.81f
    }
}
