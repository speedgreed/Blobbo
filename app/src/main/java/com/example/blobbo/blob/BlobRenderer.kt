package com.example.blobbo.blob

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Draws Blobbo entirely in code. The body is drawn around the origin so deformation stays simple. */
class BlobRenderer(private val dims: BlobDims) {
    private val d = dims.d
    private val r = dims.r
    private val ry = dims.ry
    private val ink = Color.parseColor("#14171F")
    private val pink = Color.parseColor("#FF8FA8")

    private val rect = RectF()
    private val path = Path()

    private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(
            -0.35f * r, -0.5f * ry, 1.7f * r,
            Color.parseColor("#B9FBE0"), Color.parseColor("#78E0B2"), Shader.TileMode.CLAMP
        )
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4.4f * d
        strokeJoin = Paint.Join.ROUND
        color = ink
    }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3.3f * d
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = ink
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.DEFAULT_BOLD
        textAlign = Paint.Align.CENTER
        color = ink
    }

    fun draw(c: Canvas, body: BlobBody, face: BlobFace) {
        drawShadow(c, body)

        val bob = if (body.hovering) sin(body.time * 2.4f) * 3f * d else 0f
        c.save()
        c.translate(dims.cx, dims.cy + bob)
        c.rotate(body.angle)
        // Scale about the bottom of the body so it squashes into the "ground".
        c.translate(0f, ry)
        c.scale(body.scaleX, body.scaleY)
        c.translate(0f, -ry)
        drawTorso(c)
        drawFace(c, face)
        c.restore()

        if (face.mood == Mood.SLEEPY) drawZzz(c, body.time)
    }

    fun hit(x: Float, y: Float): Boolean {
        val dx = (x - dims.cx) / (r * 1.2f)
        val dy = (y - dims.cy) / (ry * 1.2f)
        return dx * dx + dy * dy <= 1f
    }

    // ---- shadow: smaller and lighter the higher Blobbo is ----

    private fun drawShadow(c: Canvas, body: BlobBody) {
        val h = body.height
        val w = r * (1.05f - 0.42f * h) * body.scaleX
        val cy = dims.cy + ry + (4f + 16f * h) * d
        val alpha = 80f - 45f * h
        fill.color = Color.BLACK
        for (i in 0..2) {
            val k = 1f - i * 0.22f
            fill.alpha = (alpha * (0.35f + 0.3f * i)).toInt()
            rect.set(dims.cx - w * k, cy - w * 0.2f * k, dims.cx + w * k, cy + w * 0.2f * k)
            c.drawOval(rect, fill)
        }
    }

    // ---- body ----

    private fun drawTorso(c: Canvas) {
        rect.set(-r, -ry, r, ry)
        c.drawOval(rect, bodyPaint)

        rect.set(-0.52f * r, 0.08f * ry, 0.52f * r, 0.86f * ry)
        fill.color = Color.parseColor("#E9FFF5")
        c.drawOval(rect, fill)
        stroke.color = Color.parseColor("#4FCB9B")
        c.drawOval(rect, stroke)
        stroke.color = ink

        c.save()
        c.rotate(-28f, -0.4f * r, -0.62f * ry)
        rect.set(-0.62f * r, -0.74f * ry, -0.2f * r, -0.5f * ry)
        fill.color = Color.argb(110, 255, 255, 255)
        c.drawOval(rect, fill)
        c.restore()

        rect.set(-r, -ry, r, ry)
        c.drawOval(rect, outline)
    }

    // ---- face ----

    private fun drawFace(c: Canvas, f: BlobFace) {
        c.save()
        c.translate(f.lookX * 0.07f * r, f.lookY * 0.05f * ry)
        val ex = 0.33f * r
        val ey = -0.2f * ry
        val er = 0.145f * r
        val bl = 1f - f.blink * 0.92f

        when (f.mood) {
            Mood.NEUTRAL -> {
                dot(c, -ex, ey, er, bl); dot(c, ex, ey, er, bl)
                dotMouth(c)
            }
            Mood.EXCITED -> {
                dot(c, -ex, ey, er * 1.15f, bl); dot(c, ex, ey, er * 1.15f, bl)
                glint(c, -ex, ey, er); glint(c, ex, ey, er)
                openMouth(c, 1f)
            }
            Mood.SURPRISED -> {
                dot(c, -ex, ey, er * 1.25f, 1f); dot(c, ex, ey, er * 1.25f, 1f)
                openMouth(c, 0.55f)
            }
            Mood.HAPPY -> {
                arcEye(c, -ex, ey, er, up = true); arcEye(c, ex, ey, er, up = true)
                smile(c)
            }
            Mood.SLEEPY -> {
                arcEye(c, -ex, ey, er, up = false); arcEye(c, ex, ey, er, up = false)
                dotMouth(c)
            }
            Mood.SQUISHED -> {
                path.reset()
                path.moveTo(-ex - er, ey - er); path.lineTo(-ex + er * 0.7f, ey); path.lineTo(-ex - er, ey + er)
                path.moveTo(ex + er, ey - er); path.lineTo(ex - er * 0.7f, ey); path.lineTo(ex + er, ey + er)
                c.drawPath(path, stroke)
                wave(c, 0.05f * ry)
            }
            Mood.CONFUSED -> {
                dot(c, -ex, ey, er * 1.25f, bl); dot(c, ex, ey - er * 0.6f, er * 0.8f, bl)
                wave(c, 0.09f * ry)
            }
            Mood.DIZZY -> {
                spiral(c, -ex, ey, er * 1.3f); spiral(c, ex, ey, er * 1.3f)
                wave(c, 0.09f * ry)
            }
        }
        c.restore()
    }

    private fun dot(c: Canvas, x: Float, y: Float, rad: Float, open: Float) {
        fill.color = ink
        rect.set(x - rad, y - rad * open, x + rad, y + rad * open)
        c.drawOval(rect, fill)
    }

    private fun glint(c: Canvas, x: Float, y: Float, er: Float) {
        fill.color = Color.WHITE
        c.drawCircle(x + er * 0.35f, y - er * 0.4f, er * 0.28f, fill)
    }

    private fun arcEye(c: Canvas, x: Float, y: Float, er: Float, up: Boolean) {
        path.reset()
        if (up) {
            path.moveTo(x - er, y + er * 0.5f)
            path.quadTo(x, y - er * 1.4f, x + er, y + er * 0.5f)
        } else {
            path.moveTo(x - er, y - er * 0.1f)
            path.quadTo(x, y + er * 1.2f, x + er, y - er * 0.1f)
        }
        c.drawPath(path, stroke)
    }

    private fun spiral(c: Canvas, cx: Float, cy: Float, rad: Float) {
        path.reset()
        val turns = 4f * PI.toFloat()
        for (i in 0..40) {
            val th = i / 40f * turns
            val rr = rad * th / turns
            val px = cx + rr * cos(th)
            val py = cy + rr * sin(th)
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        c.drawPath(path, stroke)
    }

    private fun dotMouth(c: Canvas) {
        fill.color = ink
        c.drawCircle(0f, 0.04f * ry, 0.05f * r, fill)
    }

    private fun smile(c: Canvas) {
        path.reset()
        path.moveTo(-0.17f * r, -0.02f * ry)
        path.quadTo(0f, 0.22f * ry, 0.17f * r, -0.02f * ry)
        c.drawPath(path, stroke)
    }

    private fun openMouth(c: Canvas, s: Float) {
        val w = 0.1f * r * (0.6f + 0.4f * s)
        val bottom = -0.02f * ry + 0.26f * ry * s
        rect.set(-w, -0.02f * ry, w, bottom)
        fill.color = ink
        c.drawOval(rect, fill)
        if (s > 0.9f) {
            fill.color = pink
            c.drawCircle(0f, bottom - 0.05f * r, 0.05f * r, fill)
        }
    }

    private fun wave(c: Canvas, amp: Float) {
        path.reset()
        val y = 0.04f * ry
        val step = 0.113f * r
        path.moveTo(-0.17f * r, y)
        for (i in 0 until 3) {
            val x0 = -0.17f * r + i * step
            path.quadTo(x0 + step / 2f, y + if (i % 2 == 0) -amp else amp, x0 + step, y)
        }
        c.drawPath(path, stroke)
    }

    private fun drawZzz(c: Canvas, t: Float) {
        text.color = ink
        for (i in 0..2) {
            val p = (t * 0.45f + i / 3f) % 1f
            text.alpha = (255 * sin(PI.toFloat() * p)).toInt().coerceIn(0, 255)
            text.textSize = (9f + 8f * p) * d
            c.drawText("z", dims.cx + 0.5f * r + p * 0.45f * r, dims.cy - ry * 0.75f - p * 26f * d, text)
        }
    }
}
