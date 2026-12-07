package com.example.blobbo.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.RectF
import android.graphics.drawable.Icon
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.provider.Settings
import android.view.Choreographer
import android.view.Gravity
import android.view.WindowManager
import com.example.blobbo.blob.BlobDims
import com.example.blobbo.blob.BlobHost
import com.example.blobbo.blob.BlobView
import com.example.blobbo.data.Prefs
import com.example.blobbo.blob.ScreenContext
import com.example.blobbo.sensors.AwarenessMonitor
import com.example.blobbo.sensors.GearMonitor
import com.example.blobbo.sensors.MotionSensor

/** Owns the overlay window, the frame loop and the sensor lifecycle. Simulation lives in the blob package. */
class OverlayService : Service(), BlobHost {

    companion object {
        const val ACTION_STOP = "com.example.blobbo.STOP"
        private const val CHANNEL_ID = "blobbo"
        private const val NOTIF_ID = 1
    }

    private lateinit var wm: WindowManager
    private lateinit var dims: BlobDims
    private lateinit var prefs: Prefs
    private var sensor: MotionSensor? = null
    private var gearMonitor: GearMonitor? = null
    private var awareness: AwarenessMonitor? = null
    private var menu: RadialMenu? = null
    private val utilities = mutableMapOf<String, UtilityWindow>()
    private var view: BlobView? = null
    private var lp: WindowManager.LayoutParams? = null
    private var active = false

    // Held in a field because SharedPreferences only keeps a weak reference to listeners.
    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        applySettings(key)
    }

    private val frame = object : Choreographer.FrameCallback {
        private var last = 0L
        private var acc = 0f
        private var saveT = 0f

        fun reset() { last = 0L; acc = 0f }

        override fun doFrame(frameTimeNanos: Long) {
            if (!active) return
            if (last != 0L) {
                acc += (frameTimeNanos - last) / 1_000_000_000f
                // Resting Blobbo only needs ~30fps (breathing, blinking).
                val calm = view?.isCalm() == true
                if (!calm || acc >= 0.031f) {
                    view?.tick(acc.coerceAtMost(0.05f))
                    saveT += acc
                    acc = 0f
                    if (saveT > 3f) { saveT = 0f; savePosition() }
                }
            }
            last = frameTimeNanos
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            setActive(intent.action == Intent.ACTION_SCREEN_ON)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        // After a system restart Android may refuse a background foreground-start; give up cleanly.
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            startInForeground()
        } catch (e: Exception) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (view == null && !spawn()) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    private fun startInForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Blobbo", NotificationManager.IMPORTANCE_LOW)
        )
        val stopPi = PendingIntent.getService(
            this, 0,
            Intent(this, OverlayService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notif = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.btn_star_big_on)
            .setContentTitle("Blobbo is hanging out on your screen")
            .setContentText("Tap Send to bed when you need some peace")
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel),
                    "Send to bed",
                    stopPi
                ).build()
            )
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    private fun spawn(): Boolean {
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        prefs = Prefs(this)
        dims = BlobDims(resources.displayMetrics.density)

        val size = dims.win.toInt()
        val params = WindowManager.LayoutParams(
            size, size,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START }

        val b = bounds()
        val fx = prefs.positionX()
        val fy = prefs.positionY()
        val x = if (fx in 0f..1f) b.left + fx * (b.right - b.left) else b.right
        val y = if (fy in 0f..1f) b.top + fy * (b.bottom - b.top) else b.bottom
        params.x = x.toInt()
        params.y = y.toInt()

        val v = BlobView(this, this, dims)
        v.spawn(x, y)
        if (fy in 0f..0.9f) v.pinHere()
        try {
            wm.addView(v, params)
        } catch (e: Exception) {
            return false
        }
        lp = params
        view = v
        sensor = MotionSensor(this, v.motion)
        gearMonitor = GearMonitor(this, v.gear)
        awareness = AwarenessMonitor(this) { c -> view?.onContext(c) }
        menu = RadialMenu(this, wm, { id -> openUtility(id) }, { shown -> view?.setHold(shown) })
        v.onDoubleTap = { openMenu() }

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(screenReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(screenReceiver, filter)
        }
        prefs.register(prefListener)
        applySettings(null)
        setActive(getSystemService(PowerManager::class.java).isInteractive)
        return true
    }

    private fun setActive(on: Boolean) {
        if (on == active) return
        active = on
        frame.reset()
        if (!on) menu?.hide()
        val choreographer = Choreographer.getInstance()
        if (on) choreographer.postFrameCallback(frame) else choreographer.removeFrameCallback(frame)
        syncSensor()
    }

    /** Sensors and the gear monitor run only while the screen is on and their setting is enabled. */
    private fun syncSensor() {
        sensor?.let { if (active && prefs.motionEnabled()) it.start() else it.stop() }
        gearMonitor?.let { if (active && prefs.accessoriesEnabled()) it.start() else it.stop() }
        awareness?.let {
            if (active && prefs.awarenessEnabled() && AwarenessMonitor.hasUsageAccess(this)) it.start() else it.stop()
        }
    }

    private fun applySettings(key: String?) {
        val v = view ?: return
        sensor?.sensitivity = prefs.sensitivity()
        v.setActivity(prefs.activity())
        v.gear.enabled = prefs.accessoriesEnabled()
        v.tuckEnabled = prefs.tuckEnabled()
        v.dodgeEnabled = prefs.dodgeEnabled()
        syncSensor()
        if (key == Prefs.KEY_RESET) v.goHome()
    }

    private fun savePosition() {
        val v = view ?: return
        val b = bounds()
        val w = b.right - b.left
        val h = b.bottom - b.top
        if (w <= 0f || h <= 0f) return
        prefs.savePosition(
            ((v.body.x - b.left) / w).coerceIn(0f, 1f),
            ((v.body.y - b.top) / h).coerceIn(0f, 1f)
        )
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        sensor?.updateRotation()
    }

    // ---- double-tap menu and utility windows ----

    private fun openMenu() {
        val v = view ?: return
        menu?.show(
            v.body.x + dims.cx, v.body.y + dims.cy, screenSize(),
            listOf(
                RadialMenu.Item("browser", "🌐", "Browser"),
                RadialMenu.Item("sketch", "✏️", "Sketch"),
                RadialMenu.Item("notes", "📝", "Notes"),
                RadialMenu.Item("apps", "⭐", "Apps"),
                RadialMenu.Item("picker", "🎲", "Picker")
            )
        )
    }

    private fun openUtility(id: String) {
        utilities[id]?.let { it.bringUp(); return }
        val shown: () -> Unit = { bringBlobToFront() }
        val closed: (UtilityWindow) -> Unit = { done -> utilities.values.remove(done) }
        val size: () -> Point = { screenSize() }
        val w: UtilityWindow = when (id) {
            "browser" -> BrowserWindow(this, wm, size, shown, closed)
            "sketch" -> SketchWindow(this, wm, size, shown, closed)
            "notes" -> NotesWindow(this, wm, size, shown, closed)
            "apps" -> FavoritesWindow(this, wm, size, shown, closed)
            "picker" -> PickerWindow(this, wm, size, shown, closed)
            else -> return
        }
        utilities[id] = w
        w.show()
    }

    /** Windows added later sit on top, so re-add him to keep him floating above the tools. */
    private fun bringBlobToFront() {
        val v = view ?: return
        val p = lp ?: return
        try {
            wm.removeViewImmediate(v)
            wm.addView(v, p)
        } catch (e: Exception) { }
    }

    // ---- BlobHost ----

    override fun place(x: Float, y: Float) {
        val p = lp ?: return
        val v = view ?: return
        val nx = x.toInt()
        val ny = y.toInt()
        if (nx == p.x && ny == p.y) return
        p.x = nx
        p.y = ny
        try {
            wm.updateViewLayout(v, p)
        } catch (e: Exception) {
            // window was removed during shutdown
        }
    }

    /**
     * Window top-left range such that the body (not the window) touches the screen edges. Bars are
     * approximated; when he is tucked away in full screen he is smaller and the margins shrink.
     */
    override fun bounds(): RectF {
        val d = dims.d
        val s = screenSize()
        val k = view?.boundsScale ?: 1f
        val fs = view?.tucked ?: false
        val topMargin = (if (fs) 6f else 28f) * d
        val bottomMargin = (if (fs) 6f else 48f) * d
        return RectF(
            -(dims.cx - dims.r * k),
            topMargin - (dims.cy - dims.ry * k),
            s.x - dims.cx - dims.r * k,
            s.y - bottomMargin - dims.cy - dims.ry * k
        )
    }

    private fun screenSize(): Point {
        return if (Build.VERSION.SDK_INT >= 30) {
            val r = wm.currentWindowMetrics.bounds
            Point(r.width(), r.height())
        } else {
            val p = Point()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealSize(p)
            p
        }
    }

    override fun onDestroy() {
        if (view != null) {
            savePosition()
            prefs.unregister(prefListener)
            setActive(false)
            sensor?.stop()
            gearMonitor?.stop()
            awareness?.stop()
            menu?.hide()
            for (w in utilities.values.toList()) w.close()
            try { unregisterReceiver(screenReceiver) } catch (e: Exception) { }
            try { wm.removeView(view) } catch (e: Exception) { }
            view = null
        }
        super.onDestroy()
    }
}
