package com.zeta.board

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable

/** A rounded shape with a gradient fill, a gradient neon edge and a soft glow around it. */
class NeonDrawable(c: Context, private val fill: IntArray, private val edge: IntArray, radiusDp: Int) : Drawable() {
    private val d = c.resources.displayMetrics.density
    private val radius = radiusDp * d
    private val box = RectF()
    private val body = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    override fun draw(canvas: Canvas) {
        val b = bounds
        // the glow is drawn inside the bounds, so no parent has to switch clipping off
        box.set(b.left + 4 * d, b.top + 4 * d, b.right - 4 * d, b.bottom - 4 * d)
        body.shader = LinearGradient(box.left, box.top, box.right, box.bottom, fill, null, Shader.TileMode.CLAMP)
        canvas.drawRoundRect(box, radius, radius, body)
        line.shader = LinearGradient(box.left, box.bottom, box.right, box.top, edge, null, Shader.TileMode.CLAMP)
        for ((width, alpha) in listOf(8f to 28, 5f to 55, 1.5f to 255)) {
            line.strokeWidth = width * d
            line.alpha = alpha
            canvas.drawRoundRect(box, radius, radius, line)
        }
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/** Dark page background with glowing purple streaks in the corners. */
class NeonBackdrop(c: Context) : Drawable() {
    private val d = c.resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }

    override fun draw(canvas: Canvas) {
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        canvas.drawColor(Color.parseColor("#07031A"))
        streak(canvas, w * 0.68f, h * 0.22f, w, h * 0.07f)
        streak(canvas, w * 0.80f, h * 0.24f, w, h * 0.15f)
        streak(canvas, 0f, h * 0.90f, w * 0.34f, h)
        streak(canvas, w * 0.62f, h, w, h * 0.91f)
    }

    private fun streak(c: Canvas, x1: Float, y1: Float, x2: Float, y2: Float) {
        for ((width, alpha) in listOf(18f to 18, 8f to 45, 2f to 220)) {
            p.strokeWidth = width * d
            p.color = Color.argb(alpha, 190, 50, 255)
            c.drawLine(x1, y1, x2, y2, p)
        }
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.OPAQUE
}
