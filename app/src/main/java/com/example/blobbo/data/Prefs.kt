package com.example.blobbo.data

import android.content.Context

class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("blobbo", Context.MODE_PRIVATE)

    // Position is stored as a 0..1 fraction of the allowed area so it survives rotation.
    fun savePosition(fx: Float, fy: Float) {
        sp.edit().putFloat("fx", fx).putFloat("fy", fy).apply()
    }

    fun positionX() = sp.getFloat("fx", -1f)
    fun positionY() = sp.getFloat("fy", -1f)
}
