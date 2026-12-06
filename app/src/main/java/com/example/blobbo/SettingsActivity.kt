package com.example.blobbo

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.Toast
import com.example.blobbo.data.Prefs
import com.example.blobbo.ui.Styles

class SettingsActivity : Activity() {

    private lateinit var prefs: Prefs
    private lateinit var overlayStatus: android.widget.TextView
    private lateinit var btStatus: android.widget.TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        val pad = Styles.dp(this, 24f)

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }

        column.addView(Styles.label(this, "Settings", 30f, bold = true))

        val motion = Switch(this).apply {
            text = "Phone motion physics"
            textSize = 16f
            setTextColor(Styles.ink)
            isChecked = prefs.motionEnabled()
            setOnCheckedChangeListener { _, on -> prefs.setMotionEnabled(on) }
        }
        column.addView(motion)
        column.addView(Styles.label(this, "Tilt the phone and he slides, shake it and he tumbles.", 13f, color = Styles.soft))

        column.addView(Styles.label(this, "", 4f))
        column.addView(Switch(this).apply {
            text = "Tuck away in full screen"
            textSize = 16f
            setTextColor(Styles.ink)
            isChecked = prefs.tuckEnabled()
            setOnCheckedChangeListener { _, on -> prefs.setTuckEnabled(on) }
        })
        column.addView(
            Styles.label(
                this,
                "When a video or game hides the status bar, Blobbo shrinks and floats into the nearest corner.",
                13f, color = Styles.soft
            )
        )
        column.addView(Styles.label(this, "", 4f))
        column.addView(Switch(this).apply {
            text = "Accessories"
            textSize = 16f
            setTextColor(Styles.ink)
            isChecked = prefs.accessoriesEnabled()
            setOnCheckedChangeListener { _, on -> prefs.setAccessoriesEnabled(on) }
        })
        column.addView(
            Styles.label(
                this,
                "Headphones when your volume is above 50% or headphones are connected. " +
                    "Sunglasses sometimes when the screen is bright or you tap a lot. " +
                    "A jetpack for the occasional flight.",
                13f, color = Styles.soft
            )
        )
        column.addView(Styles.label(this, "Bluetooth headphones (optional)", 14f, bold = true))
        btStatus = Styles.label(this, "", 13f, color = Styles.soft)
        column.addView(btStatus)
        column.addView(
            Styles.label(
                this,
                "Android only lets Blobbo tell headphones from a car stereo or speaker if you " +
                    "allow Bluetooth access. Skip it and he will only notice wired headphones and your volume level.",
                13f, color = Styles.soft
            )
        )
        if (Build.VERSION.SDK_INT >= 31) {
            column.addView(Styles.pill(this, "Allow Bluetooth detection") {
                requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT), 3)
            })
        }

        column.addView(Styles.label(this, "Shake sensitivity", 16f, bold = true))
        column.addView(slider(prefs.shakeLevel()) { prefs.setShakeLevel(it) })

        column.addView(Styles.label(this, "How active Blobbo is", 16f, bold = true))
        column.addView(slider(prefs.activityLevel()) { prefs.setActivityLevel(it) })

        column.addView(Styles.pill(this, "Reset Blobbo's position") {
            prefs.requestReset()
            Toast.makeText(this, "Blobbo went home", Toast.LENGTH_SHORT).show()
        })

        column.addView(Styles.label(this, "Permissions", 16f, bold = true))
        overlayStatus = Styles.label(this, "", 13f, color = Styles.soft)
        column.addView(overlayStatus)
        column.addView(Styles.pill(this, "Open overlay permission") {
            startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            )
        })
        column.addView(
            Styles.label(this, "Motion sensors need no permission. Blobbo only reads them while the screen is on.", 13f, color = Styles.soft)
        )

        setContentView(ScrollView(this).apply {
            setBackgroundColor(Styles.bg)
            addView(column)
        })
    }

    override fun onResume() {
        super.onResume()
        btStatus.text = when {
            Build.VERSION.SDK_INT < 31 -> "Handled automatically on this Android version."
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED ->
                "Allowed. Blobbo can recognise Bluetooth headphones."
            else -> "Not allowed (optional)."
        }
        overlayStatus.text = if (Settings.canDrawOverlays(this)) {
            "Display over other apps: allowed (needed so Blobbo can float above your apps)"
        } else {
            "Display over other apps: not allowed yet"
        }
    }

    private fun slider(start: Int, onChange: (Int) -> Unit) = SeekBar(this).apply {
        max = 100
        progress = start
        setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, value: Int, fromUser: Boolean) {
                if (fromUser) onChange(value)
            }

            override fun onStartTrackingTouch(bar: SeekBar) = Unit
            override fun onStopTrackingTouch(bar: SeekBar) = Unit
        })
    }
}
