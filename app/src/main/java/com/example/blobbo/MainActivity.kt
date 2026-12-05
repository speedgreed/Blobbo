package com.example.blobbo

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import com.example.blobbo.overlay.OverlayService
import com.example.blobbo.ui.Styles

class MainActivity : Activity() {

    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = Styles.dp(this, 24f)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Styles.bg)
            setPadding(pad, pad, pad, pad)
        }

        root.addView(Styles.label(this, "Blobbo", 38f, bold = true).apply { gravity = Gravity.CENTER })
        status = Styles.label(this, "", 15f, color = Styles.soft).apply { gravity = Gravity.CENTER }
        root.addView(status)

        root.addView(Styles.pill(this, "Wake up Blobbo") { wakeUp() })
        root.addView(Styles.pill(this, "Send Blobbo to bed") {
            stopService(Intent(this, OverlayService::class.java))
        })
        root.addView(Styles.pill(this, "Settings") {
            startActivity(Intent(this, SettingsActivity::class.java))
        })
        setContentView(root)

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }

    override fun onResume() {
        super.onResume()
        status.text = if (Settings.canDrawOverlays(this)) {
            "Ready. Blobbo can float over your apps."
        } else {
            "Blobbo needs permission to display over other apps. Tap Wake up and flip the switch."
        }
    }

    private fun wakeUp() {
        if (!Settings.canDrawOverlays(this)) {
            startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            )
            return
        }
        startForegroundService(Intent(this, OverlayService::class.java))
        moveTaskToBack(true)
    }
}
