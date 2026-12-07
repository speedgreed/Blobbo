package com.example.blobbo.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView

/** Retro "Luna" look shared by every floating tool window: glossy blue frame, cream toolbars, green and red buttons. */
object XpTheme {
    val frame = Color.parseColor("#0A4FD6")
    val frameEdge = Color.parseColor("#00228C")
    val titleTop = Color.parseColor("#4FA3FF")
    val titleMid = Color.parseColor("#0A5FE8")
    val titleBottom = Color.parseColor("#0642BE")
    val face = Color.parseColor("#ECE9D8")
    val faceDark = Color.parseColor("#C9C5B2")
    val fieldEdge = Color.parseColor("#7F9DB9")
    val text = Color.parseColor("#1B1B1B")
    val titleShadow = Color.parseColor("#0A1F66")

    fun dp(ctx: Context, v: Float) = (v * ctx.resources.displayMetrics.density).toInt()

    fun gradient(top: Int, bottom: Int, radius: Float = 0f, edge: Int = 0, edgeW: Int = 0, oval: Boolean = false) =
        GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(top, bottom)).apply {
            if (oval) shape = GradientDrawable.OVAL else cornerRadius = radius
            if (edgeW > 0) setStroke(edgeW, edge)
        }

    fun windowFrame(ctx: Context) = GradientDrawable().apply {
        setColor(frame)
        cornerRadius = dp(ctx, 10f).toFloat()
        setStroke(dp(ctx, 1f), frameEdge)
    }

    fun titleBar(ctx: Context): GradientDrawable {
        val r = dp(ctx, 10f).toFloat()
        return GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(titleTop, titleMid, titleBottom)).apply {
            cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
        }
    }

    fun titleText(ctx: Context, content: String) = TextView(ctx).apply {
        text = content
        textSize = 14f
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(Color.WHITE)
        setShadowLayer(dp(ctx, 1.5f).toFloat(), dp(ctx, 1f).toFloat(), dp(ctx, 1f).toFloat(), titleShadow)
        maxLines = 1
    }

    /** Small square caption button: blue by default, red for close. */
    fun captionButton(ctx: Context, glyph: String, red: Boolean = false, onClick: () -> Unit) = TextView(ctx).apply {
        text = glyph
        textSize = 13f
        setTypeface(typeface, Typeface.BOLD)
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        background = if (red) gradient(Color.parseColor("#F29A7B"), Color.parseColor("#D13A16"), dp(ctx, 4f).toFloat(), Color.WHITE, dp(ctx, 1.5f))
        else gradient(Color.parseColor("#6AAEFF"), Color.parseColor("#1553D8"), dp(ctx, 4f).toFloat(), Color.WHITE, dp(ctx, 1.5f))
        layoutParams = LinearLayout.LayoutParams(dp(ctx, 24f), dp(ctx, 24f)).apply { marginStart = dp(ctx, 3f) }
        setOnClickListener { onClick() }
    }

    /** Round green button, like the classic back/forward arrows. */
    fun greenRound(ctx: Context, glyph: String, size: Float = 30f, onClick: () -> Unit) = TextView(ctx).apply {
        text = glyph
        textSize = 13f
        setTypeface(typeface, Typeface.BOLD)
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        background = gradient(Color.parseColor("#8BE58B"), Color.parseColor("#259225"), edge = Color.WHITE, edgeW = dp(ctx, 1.5f), oval = true)
        layoutParams = LinearLayout.LayoutParams(dp(ctx, size), dp(ctx, size)).apply { marginStart = dp(ctx, 3f) }
        setOnClickListener { onClick() }
    }

    /** Flat toolbar button on the cream background. */
    fun toolButton(ctx: Context, glyph: String, onClick: () -> Unit) = TextView(ctx).apply {
        text = glyph
        textSize = 16f
        gravity = Gravity.CENTER
        setTextColor(this@XpTheme.text)
        background = gradient(Color.WHITE, faceDark, dp(ctx, 4f).toFloat(), fieldEdge, dp(ctx, 1f))
        layoutParams = LinearLayout.LayoutParams(dp(ctx, 30f), dp(ctx, 28f)).apply { marginStart = dp(ctx, 3f) }
        setOnClickListener { onClick() }
    }

    /** Wide text button for toolbars. */
    fun textButton(ctx: Context, label: String, onClick: () -> Unit) = TextView(ctx).apply {
        text = label
        textSize = 13f
        gravity = Gravity.CENTER
        setTextColor(this@XpTheme.text)
        setPadding(dp(ctx, 10f), dp(ctx, 5f), dp(ctx, 10f), dp(ctx, 5f))
        background = gradient(Color.WHITE, faceDark, dp(ctx, 4f).toFloat(), fieldEdge, dp(ctx, 1f))
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { marginStart = dp(ctx, 3f) }
        setOnClickListener { onClick() }
    }

    fun fieldBackground(ctx: Context) = GradientDrawable().apply {
        setColor(Color.WHITE)
        cornerRadius = dp(ctx, 3f).toFloat()
        setStroke(dp(ctx, 1f), fieldEdge)
    }

    fun fill() = ViewGroup.LayoutParams.MATCH_PARENT
}
