package com.example.blobbo.data

import android.content.Context
import android.content.SharedPreferences

class Prefs(context: Context) {
    private val sp: SharedPreferences = context.getSharedPreferences("blobbo", Context.MODE_PRIVATE)

    // Position is stored as a 0..1 fraction of the allowed area so it survives rotation.
    fun savePosition(fx: Float, fy: Float) {
        sp.edit().putFloat("fx", fx).putFloat("fy", fy).apply()
    }

    fun positionX() = sp.getFloat("fx", -1f)
    fun positionY() = sp.getFloat("fy", -1f)

    fun motionEnabled() = sp.getBoolean("motion", true)
    fun setMotionEnabled(on: Boolean) = sp.edit().putBoolean("motion", on).apply()

    fun tuckEnabled() = sp.getBoolean("tuck", true)
    fun setTuckEnabled(on: Boolean) = sp.edit().putBoolean("tuck", on).apply()

    fun accessoriesEnabled() = sp.getBoolean("accessories", true)
    fun setAccessoriesEnabled(on: Boolean) = sp.edit().putBoolean("accessories", on).apply()

    fun thoughtsEnabled() = sp.getBoolean("thoughts", true)
    fun setThoughtsEnabled(on: Boolean) = sp.edit().putBoolean("thoughts", on).apply()

    fun awarenessEnabled() = sp.getBoolean("awareness", false)
    fun setAwarenessEnabled(on: Boolean) = sp.edit().putBoolean("awareness", on).apply()

    fun dodgeEnabled() = sp.getBoolean("dodge", false)
    fun setDodgeEnabled(on: Boolean) = sp.edit().putBoolean("dodge", on).apply()

    // Sliders are stored as 0..100 and mapped to useful ranges.
    fun shakeLevel() = sp.getInt("shake", 50)
    fun setShakeLevel(v: Int) = sp.edit().putInt("shake", v).apply()
    fun sensitivity() = 0.5f + shakeLevel() / 100f

    fun activityLevel() = sp.getInt("activity", 38)
    fun setActivityLevel(v: Int) = sp.edit().putInt("activity", v).apply()
    fun activity() = 0.4f + activityLevel() / 100f * 1.6f

    /** Clears the saved spot; a changing token tells a running service to move him home now. */
    fun requestReset() {
        sp.edit().remove("fx").remove("fy").putLong(KEY_RESET, System.nanoTime()).apply()
    }

    fun register(l: SharedPreferences.OnSharedPreferenceChangeListener) =
        sp.registerOnSharedPreferenceChangeListener(l)

    fun unregister(l: SharedPreferences.OnSharedPreferenceChangeListener) =
        sp.unregisterOnSharedPreferenceChangeListener(l)

    companion object {
        const val KEY_RESET = "reset_token"
    }
}
