package com.example.blobbo.ui

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/** Shared soft mint look for the app's own screens. */
object Styles {
    val bg = Color.parseColor("#EFFFF8")
    val mint = Color.parseColor("#78E0B2")
    val ink = Color.parseColor("#14171F")
    val soft = Color.parseColor("#4A5568")

    fun dp(ctx: Context, v: Float) = (v * ctx.resources.displayMetrics.density).toInt()

    fun pill(ctx: Context, label: String, onClick: () -> Unit) = Button(ctx).apply {
        text = label
        isAllCaps = false
        textSize = 16f
        setTextColor(ink)
        stateListAnimator = null
        background = GradientDrawable().apply {
            setColor(mint)
            cornerRadius = dp(ctx, 26f).toFloat()
            setStroke(dp(ctx, 2f), ink)
        }
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 52f)
        ).apply { topMargin = dp(ctx, 10f) }
        setOnClickListener { onClick() }
    }

    fun label(ctx: Context, content: String, size: Float = 15f, bold: Boolean = false, color: Int = ink) =
        TextView(ctx).apply {
            text = content
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(ctx, 14f) }
        }
}
