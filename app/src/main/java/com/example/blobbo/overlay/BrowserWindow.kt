package com.example.blobbo.overlay

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.ContextThemeWrapper
import android.webkit.WebSettings
import android.graphics.Point
import android.net.Uri
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.content.res.ColorStateList
import com.example.blobbo.ui.XpTheme

/** Mini browser: back, forward, refresh, address bar. Searches with DuckDuckGo when you type words. */
class BrowserWindow(
    context: Context,
    wm: WindowManager,
    screen: () -> Point,
    onShown: () -> Unit,
    onClosed: (UtilityWindow) -> Unit
) : UtilityWindow(context, wm, screen, "browser", "Browser", "🌐", onShown, onClosed) {

    private lateinit var web: WebView
    private lateinit var address: EditText
    private lateinit var loadBar: ProgressBar
    private lateinit var back: TextView
    private lateinit var forward: TextView

    override fun createContent(): View {
        val d = context.resources.displayMetrics.density
        fun dp(v: Float) = (v * d).toInt()

        // A dark theme on the WebView's context is what lets Android darken pages on newer versions.
        web = WebView(ContextThemeWrapper(context, android.R.style.Theme_Material_NoActionBar)).apply {
            setBackgroundColor(DARK_BG)
            if (Build.VERSION.SDK_INT >= 33) {
                settings.isAlgorithmicDarkeningAllowed = true
            } else if (Build.VERSION.SDK_INT >= 29) {
                @Suppress("DEPRECATION")
                settings.forceDark = WebSettings.FORCE_DARK_ON
            }
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.setSupportZoom(true)
            settings.builtInZoomControls = true
            settings.displayZoomControls = false
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                    // Links that open other apps (market:, intent:) are ignored rather than crashing.
                    val s = r.url.scheme
                    return s != "http" && s != "https"
                }

                override fun onPageStarted(v: WebView, url: String, icon: Bitmap?) {
                    if (!address.hasFocus()) address.setText(url)
                    syncButtons()
                }

                override fun doUpdateVisitedHistory(v: WebView, url: String, isReload: Boolean) = syncButtons()
            }
            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(v: WebView, p: Int) {
                    loadBar.progress = p
                    loadBar.visibility = if (p in 1..99) View.VISIBLE else View.GONE
                }
            }
        }

        back = XpTheme.greenRound(context, "◀") { if (web.canGoBack()) web.goBack() }
        forward = XpTheme.greenRound(context, "▶") { if (web.canGoForward()) web.goForward() }
        val refresh = XpTheme.toolButton(context, "⟳") { web.reload() }
        val go = XpTheme.greenRound(context, "➜", 28f) { submit() }

        address = EditText(context).apply {
            setSingleLine()
            textSize = 14f
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#9AA0A6"))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#3C4048"))
                cornerRadius = dp(3f).toFloat()
                setStroke(dp(1f), Color.parseColor("#5F6368"))
            }
            hint = "Search or type a web address"
            inputType = InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_GO
            setPadding(dp(8f), 0, dp(8f), 0)
            setOnEditorActionListener { v, action, e ->
                if (action == EditorInfo.IME_ACTION_GO || e?.keyCode == KeyEvent.KEYCODE_ENTER) {
                    submit()
                    true
                } else false
            }
            // The window only becomes focusable once touched, so the keyboard needs a nudge.
            setOnFocusChangeListener { v, has ->
                if (has) v.postDelayed({
                    context.getSystemService(InputMethodManager::class.java).showSoftInput(v, InputMethodManager.SHOW_IMPLICIT)
                }, 150)
            }
        }

        val nav = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#2A2D33"))
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(dp(3f), dp(4f), dp(4f), dp(4f))
            addView(back); addView(forward); addView(refresh)
            addView(address, LinearLayout.LayoutParams(0, dp(30f), 1f).apply { setMargins(dp(5f), 0, dp(2f), 0) })
            addView(go)
        }
        loadBar = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progressTintList = ColorStateList.valueOf(android.graphics.Color.parseColor("#2EAA2E"))
            visibility = View.GONE
        }

        web.loadUrl(HOME)
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(nav, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(38f)))
            addView(loadBar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(3f)))
            addView(web, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        }
    }

    private fun submit() {
        web.loadUrl(toUrl(address.text.toString()))
        address.clearFocus()
        context.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(address.windowToken, 0)
    }

    private fun syncButtons() {
        back.alpha = if (web.canGoBack()) 1f else 0.3f
        forward.alpha = if (web.canGoForward()) 1f else 0.3f
    }

    private fun toUrl(raw: String): String {
        val t = raw.trim()
        return when {
            t.isEmpty() -> HOME
            t.startsWith("http://") || t.startsWith("https://") -> t
            !t.contains(' ') && t.contains('.') -> "https://$t"
            else -> "https://duckduckgo.com/?q=" + Uri.encode(t)
        }
    }

    override fun onBack(): Boolean {
        if (!web.canGoBack()) return false
        web.goBack()
        return true
    }

    override fun onPaused() = web.onPause()
    override fun onResumed() = web.onResume()

    override fun onDestroyContent() {
        web.stopLoading()
        (web.parent as? ViewGroup)?.removeView(web)
        web.destroy()
    }

    private companion object {
        const val HOME = "https://duckduckgo.com"
        val DARK_BG = Color.parseColor("#1E1F22")
    }
}
