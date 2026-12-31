package com.zeta.board

import android.graphics.*
import android.graphics.drawable.Drawable

/** The frame around a status: colourful while it is new, grey once it has been opened. */
class StoryRing(private val seen: Boolean, private val width: Float, private val radius: Float) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = width
    }

    override fun onBoundsChange(bounds: Rect) {
        if (seen) paint.color = 0x66FFFFFF
        else paint.shader = LinearGradient(
            bounds.left.toFloat(), bounds.bottom.toFloat(), bounds.right.toFloat(), bounds.top.toFloat(),
            intArrayOf(0xFF22C55E.toInt(), 0xFF06B6D4.toInt(), 0xFFA855F7.toInt()), null, Shader.TileMode.CLAMP
        )
    }

    override fun draw(canvas: Canvas) {
        val box = RectF(bounds)
        box.inset(width / 2f, width / 2f)
        canvas.drawRoundRect(box, radius, radius, paint)
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
