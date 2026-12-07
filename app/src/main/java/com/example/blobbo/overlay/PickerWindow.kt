package com.example.blobbo.overlay

import android.content.Context
import android.graphics.Point
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import com.example.blobbo.ui.XpTheme

/** Can't decide? Type options (one per line or comma separated) and let him pick, or flip a coin or roll a die. */
class PickerWindow(
    context: Context,
    wm: WindowManager,
    screen: () -> Point,
    onShown: () -> Unit,
    onClosed: (UtilityWindow) -> Unit
) : UtilityWindow(context, wm, screen, "picker", "Random picker", "🎲", onShown, onClosed) {

    override val startHeightDp = 400f

    private val store = context.getSharedPreferences("blobbo_picker", Context.MODE_PRIVATE)
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var choices: EditText
    private lateinit var outcome: TextView
    private var rolling = false

    override fun createContent(): View {
        choices = EditText(context).apply {
            gravity = Gravity.TOP or Gravity.START
            minLines = 3
            textSize = 15f
            setTextColor(XpTheme.text)
            hint = "One option per line, or separate with commas"
            background = XpTheme.fieldBackground(context)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            setPadding(dp(8f), dp(6f), dp(8f), dp(6f))
            setText(store.getString("options", "Pizza\nTacos\nSushi"))
            setOnFocusChangeListener { v, has -> if (has) showKeyboard(v) }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    store.edit().putString("options", s?.toString() ?: "").apply()
                }
            })
        }
        outcome = TextView(context).apply {
            textSize = 26f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(XpTheme.frame)
            gravity = Gravity.CENTER
            text = "?"
        }
        val buttons = LinearLayout(context).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(8f), 0, dp(4f))
            addView(XpTheme.textButton(context, "🎯 Pick") { roll(parseOptions()) })
            addView(XpTheme.textButton(context, "🪙 Coin") { roll(listOf("Heads", "Tails")) })
            addView(XpTheme.textButton(context, "🎲 d6") { roll((1..6).map { it.toString() }) })
            addView(XpTheme.textButton(context, "d20") { roll((1..20).map { it.toString() }) })
        }
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8f), dp(8f), dp(8f), dp(8f))
            addView(choices, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(buttons, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(outcome, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        }
    }

    private fun parseOptions() = choices.text.toString().split('\n', ',').map { it.trim() }.filter { it.isNotEmpty() }

    /** Flickers through the options, slowing down, then settles on the answer. */
    private fun roll(options: List<String>) {
        if (rolling) return
        if (options.isEmpty()) { outcome.text = "Add some options first"; return }
        hideKeyboard(choices)
        rolling = true
        var step = 0
        fun tick() {
            if (step < 14) {
                outcome.text = options.random()
                step++
                handler.postDelayed({ tick() }, 40L + step * 22L)
            } else {
                outcome.text = "➜ " + options.random()
                rolling = false
            }
        }
        tick()
    }

    override fun onDestroyContent() {
        handler.removeCallbacksAndMessages(null)
    }
}
