package com.example.blobbo.blob

/**
 * Latest phone motion in screen axes (x right, y down).
 * gx/gy: gravity pull as a fraction of 1g within the screen plane (0,1 = upright, 0,0 = flat).
 * ax/ay: how hard Blobbo is pushed relative to the phone, in m/s^2. shake: 0..1, decays on its own.
 */
class MotionState {
    var gx = 0f
    var gy = 1f
    var ax = 0f
    var ay = 0f
    var shake = 0f

    fun reset() {
        gx = 0f; gy = 1f; ax = 0f; ay = 0f; shake = 0f
    }
}
