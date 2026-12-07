package com.example.blobbo.overlay

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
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
import com.example.blobbo.ui.Styles

/** Mini browser: back, forward, refresh, address bar. Searches with DuckDuckGo when you type words. */
class BrowserWindow(
    context: Context,
    wm: WindowManager,
    screen: () -> Point,
    onShown: () -> Unit,
    onClosed: (UtilityWindow) -> Unit
) : UtilityWindow(context, wm, screen, "Browser", "🌐", onShown, onClosed) {

    private lateinit var web: WebView
    private lateinit var address: EditText
    private lateinit var progress: ProgressBar
    private lateinit var back: TextView
    private lateinit var forward: TextView

    override fun createContent(): View {
        val d = context.resources.displayMetrics.density
        fun dp(v: Float) = (v * d).toInt()

        web = WebView(context).apply {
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
                    progress.progress = p
                    progress.visibility = if (p in 1..99) View.VISIBLE else View.GONE
                }
            }
        }

        back = navButton("◀") { if (web.canGoBack()) web.goBack() }
        forward = navButton("▶") { if (web.canGoForward()) web.goForward() }
        val refresh = navButton("⟳") { web.reload() }

        address = EditText(context).apply {
            setSingleLine()
            textSize = 14f
            setTextColor(Styles.ink)
            hint = "Search or type a web address"
            inputType = InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_GO
            setPadding(dp(8f), 0, dp(8f), 0)
            setOnEditorActionListener { v, action, e ->
                if (action == EditorInfo.IME_ACTION_GO || e?.keyCode == KeyEvent.KEYCODE_ENTER) {
                    web.loadUrl(toUrl(text.toString()))
                    clearFocus()
                    context.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(v.windowToken, 0)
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
            setBackgroundColor(Styles.bg)
            gravity = android.view.Gravity.CENTER_VERTICAL
            addView(back); addView(forward); addView(refresh)
            addView(address, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        }
        progress = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            visibility = View.GONE
        }

        web.loadUrl(HOME)
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(nav, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40f)))
            addView(progress, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(3f)))
            addView(web, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        }
    }

    private fun navButton(glyph: String, onClick: () -> Unit) = TextView(context).apply {
        text = glyph
        textSize = 16f
        gravity = android.view.Gravity.CENTER
        setTextColor(Styles.ink)
        layoutParams = LinearLayout.LayoutParams((38 * context.resources.displayMetrics.density).toInt(), ViewGroup.LayoutParams.MATCH_PARENT)
        setOnClickListener { onClick() }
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
    }
}
