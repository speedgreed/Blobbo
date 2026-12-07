package com.example.blobbo.sensors

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.Process
import com.example.blobbo.blob.ScreenContext

/**
 * Guesses what kind of app is in front. Optional: needs Usage Access. Only the foreground app's
 * package name is read, locally, and it is neither stored nor sent anywhere.
 */
class AwarenessMonitor(private val context: Context, private val onChange: (ScreenContext) -> Unit) {
    private val usm = context.getSystemService(UsageStatsManager::class.java)
    private val audio = context.getSystemService(AudioManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private var running = false
    private var foreground: String? = null
    private var current = ScreenContext.NONE
    private var pending = ScreenContext.NONE
    private var pendingCount = 0

    private val poll = object : Runnable {
        override fun run() {
            if (!running) return
            check()
            handler.postDelayed(this, 3000)
        }
    }

    fun start() {
        if (running) return
        running = true
        handler.post(poll)
    }

    fun stop() {
        if (!running) return
        running = false
        handler.removeCallbacks(poll)
        foreground = null
        pending = ScreenContext.NONE
        pendingCount = 0
        if (current != ScreenContext.NONE) { current = ScreenContext.NONE; onChange(current) }
    }

    private fun check() {
        val now = System.currentTimeMillis()
        try {
            val ev = usm.queryEvents(now - 60_000, now)
            val e = UsageEvents.Event()
            while (ev.hasNextEvent()) {
                ev.getNextEvent(e)
                if (e.eventType == UsageEvents.Event.ACTIVITY_RESUMED) foreground = e.packageName
            }
        } catch (ex: Exception) {
            return
        }
        val pkg = foreground
        var c = if (pkg == null || pkg == context.packageName || pkg.contains("launcher") || pkg == "com.android.systemui")
            ScreenContext.NONE else classify(pkg)
        if (c == ScreenContext.NONE && audio.isMusicActive) c = ScreenContext.MUSIC
        // Needs two matching polls in a row so quick app switches don't trigger reactions.
        if (c == current) { pendingCount = 0; return }
        if (c == pending) pendingCount++ else { pending = c; pendingCount = 1 }
        if (pendingCount >= 2) {
            current = c
            pendingCount = 0
            onChange(c)
        }
    }

    private fun classify(pkg: String): ScreenContext {
        val p = pkg.lowercase()
        fun has(vararg k: String) = k.any { p.contains(it) }
        return when {
            has("youtube", "netflix", "twitch", "primevideo", "disney", "hulu", "vlc", "mxtech", "tiktok", "video") ->
                ScreenContext.VIDEO
            has("spotify", "music", "soundcloud", "deezer", "podcast", "pandora") -> ScreenContext.MUSIC
            has("docs", "keep", "notion", "obsidian", "office", "word", "pdf", "reader", "classroom",
                "duolingo", "khan", "quizlet", "calculator", "notes", "kindle") -> ScreenContext.STUDY
            has("instagram", "facebook", "twitter", "snapchat", "whatsapp", "telegram", "discord", "reddit",
                "messenger", "threads", "messaging") -> ScreenContext.SOCIAL
            has("chrome", "firefox", "browser", "opera", "edge", "duckduckgo") -> ScreenContext.BROWSE
            else -> fromCategory(pkg)
        }
    }

    private fun fromCategory(pkg: String): ScreenContext = try {
        when (context.packageManager.getApplicationInfo(pkg, 0).category) {
            ApplicationInfo.CATEGORY_GAME -> ScreenContext.GAME
            ApplicationInfo.CATEGORY_VIDEO -> ScreenContext.VIDEO
            ApplicationInfo.CATEGORY_AUDIO -> ScreenContext.MUSIC
            ApplicationInfo.CATEGORY_SOCIAL -> ScreenContext.SOCIAL
            ApplicationInfo.CATEGORY_PRODUCTIVITY -> ScreenContext.STUDY
            else -> ScreenContext.NONE
        }
    } catch (e: Exception) {
        ScreenContext.NONE
    }

    companion object {
        fun hasUsageAccess(context: Context): Boolean {
            val ops = context.getSystemService(AppOpsManager::class.java)
            @Suppress("DEPRECATION")
            val mode = ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
            return mode == AppOpsManager.MODE_ALLOWED
        }
    }
}
