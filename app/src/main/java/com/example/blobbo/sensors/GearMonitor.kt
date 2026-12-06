package com.example.blobbo.sensors

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import com.example.blobbo.blob.BlobGear

/**
 * Watches the signals that decide his outfit: media volume, connected headphones, whether music is
 * playing, and screen brightness. Polls gently (1.5s) and only while the screen is on.
 */
class GearMonitor(private val context: Context, private val gear: BlobGear) {
    private val am = context.getSystemService(AudioManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private var running = false
    private var offSince = -1L
    private var lastBrightRoll = 0L

    private val poll = object : Runnable {
        override fun run() {
            check()
            if (running) handler.postDelayed(this, 1500L)
        }
    }

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) = check()
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) = check()
    }

    private val brightnessObserver = object : ContentObserver(handler) {
        override fun onChange(selfChange: Boolean) {
            // A brightness change is a qualifying event; the gear applies its own cooldown.
            if (brightness() > 0.5f) gear.qualifyingEvent()
        }
    }

    fun start() {
        if (running) return
        running = true
        am.registerAudioDeviceCallback(deviceCallback, handler)
        context.contentResolver.registerContentObserver(
            Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS), false, brightnessObserver
        )
        handler.post(poll)
    }

    fun stop() {
        if (!running) return
        running = false
        handler.removeCallbacks(poll)
        am.unregisterAudioDeviceCallback(deviceCallback)
        context.contentResolver.unregisterContentObserver(brightnessObserver)
        gear.headphonesWanted = false
        gear.musicPlaying = false
        offSince = -1L
    }

    private fun check() {
        val now = SystemClock.elapsedRealtime()
        val volume = am.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() /
            am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val want = volume > 0.5f || headphonesConnected()

        // Appear immediately, disappear only after the condition has been false for 2 seconds.
        if (want) {
            offSince = -1L
            gear.headphonesWanted = true
        } else if (gear.headphonesWanted) {
            if (offSince < 0L) offSince = now
            if (now - offSince > 2000L) gear.headphonesWanted = false
        }
        gear.musicPlaying = am.isMusicActive

        // While the screen is bright, take one sunglasses roll every 10 minutes.
        if (brightness() > 0.5f && now - lastBrightRoll >= 10 * 60_000L) {
            lastBrightRoll = now
            gear.qualifyingEvent()
        }
    }

    private fun headphonesConnected(): Boolean {
        for (dev in am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
            when (dev.type) {
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                AudioDeviceInfo.TYPE_WIRED_HEADSET,
                AudioDeviceInfo.TYPE_USB_HEADSET -> return true
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> if (isBluetoothHeadphones(dev)) return true
                else -> if (Build.VERSION.SDK_INT >= 31 && dev.type == AudioDeviceInfo.TYPE_BLE_HEADSET) return true
            }
        }
        return false
    }

    /**
     * Not every Bluetooth audio device is headphones (cars, speakers). Telling them apart needs the
     * optional Bluetooth permission; without it Bluetooth audio is simply not counted.
     */
    @SuppressLint("MissingPermission")
    private fun isBluetoothHeadphones(dev: AudioDeviceInfo): Boolean {
        if (Build.VERSION.SDK_INT >= 31 &&
            context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) return false
        return try {
            val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return false
            val cls = adapter.getRemoteDevice(dev.address).bluetoothClass?.deviceClass ?: return false
            cls == BluetoothClass.Device.AUDIO_VIDEO_HEADPHONES ||
                cls == BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET ||
                cls == BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE
        } catch (e: Exception) {
            false
        }
    }

    /** Brightness slider position 0..1 (with adaptive brightness this is the slider, not the live value). */
    private fun brightness(): Float = try {
        Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f
    } catch (e: Exception) {
        0f
    }
}
