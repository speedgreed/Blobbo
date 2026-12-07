package com.example.blobbo.overlay

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Point
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import com.example.blobbo.ui.XpTheme
import java.io.File

/** Drawing pad: colours, brush sizes, eraser, undo/redo, clear, save to Pictures, and a see-through mode. */
class SketchWindow(
    context: Context,
    wm: WindowManager,
    screen: () -> Point,
    onShown: () -> Unit,
    onClosed: (UtilityWindow) -> Unit
) : UtilityWindow(context, wm, screen, "sketch", "Sketchpad", "✏️", onShown, onClosed) {

    override val startHeightDp = 460f
    override val paintFace = false

    private class Stroke(val path: Path, val color: Int, val size: Float, val erase: Boolean)

    private lateinit var pad: SketchCanvas
    private lateinit var eraserBtn: View
    private lateinit var seeBtn: View

    override fun createContent(): View {
        pad = SketchCanvas()
        val colors = intArrayOf(
            Color.BLACK, Color.parseColor("#E02020"), Color.parseColor("#F28C0F"),
            Color.parseColor("#2EAA2E"), Color.parseColor("#1F6FE0"), Color.parseColor("#8A3FD6")
        )
        val swatches = ArrayList<View>()
        fun paintSwatches() {
            for (i in swatches.indices) {
                val on = colors[i] == pad.ink && !pad.eraser
                swatches[i].background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(colors[i])
                    setStroke(dp(if (on) 3f else 1f), if (on) XpTheme.frame else XpTheme.fieldEdge)
                }
            }
        }
        fun sync() {
            paintSwatches()
            eraserBtn.alpha = if (pad.eraser) 1f else 0.55f
            seeBtn.alpha = if (pad.seeThrough) 1f else 0.55f
        }

        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4f), dp(4f), dp(4f), dp(4f))
        }
        for (c in colors) {
            val v = View(context)
            v.setOnClickListener { pad.ink = c; pad.eraser = false; sync() }
            bar.addView(v, LinearLayout.LayoutParams(dp(24f), dp(24f)).apply { marginStart = dp(4f) })
            swatches.add(v)
        }
        bar.addView(XpTheme.toolButton(context, "S") { pad.brush = dp(3f).toFloat() })
        bar.addView(XpTheme.toolButton(context, "M") { pad.brush = dp(7f).toFloat() })
        bar.addView(XpTheme.toolButton(context, "L") { pad.brush = dp(15f).toFloat() })
        eraserBtn = XpTheme.toolButton(context, "⌫") { pad.eraser = !pad.eraser; sync() }
        bar.addView(eraserBtn)
        bar.addView(XpTheme.toolButton(context, "↶") { pad.undo() })
        bar.addView(XpTheme.toolButton(context, "↷") { pad.redo() })
        bar.addView(XpTheme.toolButton(context, "🗑") { pad.clearAll() })
        bar.addView(XpTheme.toolButton(context, "💾") { save() })
        seeBtn = XpTheme.toolButton(context, "👁") {
            pad.seeThrough = !pad.seeThrough
            sync()
            toast(if (pad.seeThrough) "See-through: draw over your apps" else "Solid paper")
        }
        bar.addView(seeBtn)

        val scroll = HorizontalScrollView(context).apply {
            setBackgroundColor(XpTheme.face)
            isHorizontalScrollBarEnabled = false
            addView(bar)
        }
        sync()
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(pad, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        }
    }

    private fun save() {
        val bmp = pad.export() ?: return
        val name = "Blobbo_${System.currentTimeMillis()}.png"
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, name)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Blobbo")
                }
                val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)!!
                context.contentResolver.openOutputStream(uri)!!.use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                toast("Saved to Pictures/Blobbo")
            } else {
                val dir = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES)!!
                File(dir, name).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                toast("Saved in the Blobbo app folder")
            }
        } catch (e: Exception) {
            toast("Couldn't save the picture")
        }
    }

    override fun onDestroyContent() {
        pad.release()
    }

    /** Strokes are kept as paths and drawn onto a bitmap, so undo just redraws and the eraser can cut to transparent. */
    private inner class SketchCanvas : View(context) {
        var ink = Color.BLACK
        var brush = dp(7f).toFloat()
        var eraser = false
        var seeThrough = false
            set(v) { field = v; invalidate() }

        private val strokes = ArrayList<Stroke>()
        private val undone = ArrayList<Stroke>()
        private var bmp: Bitmap? = null
        private var bc: Canvas? = null
        private var cur: Stroke? = null
        private var lx = 0f
        private var ly = 0f
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val clear = PorterDuffXfermode(PorterDuff.Mode.CLEAR)

        override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
            if (w <= 0 || h <= 0) return
            bmp?.recycle()
            val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            bmp = b
            bc = Canvas(b)
            replay()
        }

        private fun drawStroke(c: Canvas, s: Stroke) {
            paint.color = s.color
            paint.strokeWidth = s.size
            paint.xfermode = if (s.erase) clear else null
            c.drawPath(s.path, paint)
            paint.xfermode = null
        }

        private fun replay() {
            val c = bc ?: return
            bmp?.eraseColor(0)
            for (s in strokes) drawStroke(c, s)
            invalidate()
        }

        fun undo() {
            if (strokes.isEmpty()) return
            undone.add(strokes.removeAt(strokes.size - 1))
            replay()
        }

        fun redo() {
            if (undone.isEmpty()) return
            strokes.add(undone.removeAt(undone.size - 1))
            replay()
        }

        fun clearAll() {
            strokes.clear(); undone.clear()
            replay()
        }

        fun release() {
            bmp?.recycle(); bmp = null; bc = null
        }

        fun export(): Bitmap? {
            val src = bmp ?: return null
            val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
            val c = Canvas(out)
            if (!seeThrough) c.drawColor(Color.WHITE)
            c.drawBitmap(src, 0f, 0f, null)
            return out
        }

        override fun onDraw(c: Canvas) {
            if (!seeThrough) c.drawColor(Color.WHITE)
            bmp?.let { c.drawBitmap(it, 0f, 0f, null) }
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            val x = e.x
            val y = e.y
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    undone.clear()
                    val p = Path()
                    p.moveTo(x, y)
                    p.lineTo(x + 0.1f, y)
                    cur = Stroke(p, ink, if (eraser) brush * 2f else brush, eraser)
                    lx = x; ly = y
                    paintCurrent()
                }
                MotionEvent.ACTION_MOVE -> {
                    cur?.path?.quadTo(lx, ly, (x + lx) / 2f, (y + ly) / 2f)
                    lx = x; ly = y
                    paintCurrent()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    cur?.let { strokes.add(it) }
                    cur = null
                }
            }
            return true
        }

        private fun paintCurrent() {
            val s = cur ?: return
            bc?.let { drawStroke(it, s) }
            invalidate()
        }
    }
}
