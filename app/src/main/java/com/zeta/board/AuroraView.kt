package com.zeta.board

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.SystemClock
import android.view.View
import kotlin.math.cos
import kotlin.math.sin

/** Soft colour glows drifting slowly behind a screen. Cheap: three circles, about 20 frames a second. */
class AuroraView(c: Context) : View(c) {
    private val colors = intArrayOf(Pal.PURPLE, Pal.CYAN, Color.rgb(236, 72, 153))
    private val paints = colors.map { Paint(Paint.ANTI_ALIAS_FLAG) }
    private var radius = 0f

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        radius = w * 0.75f
        paints.forEachIndexed { i, p ->
            val rgb = colors[i] and 0x00FFFFFF
            p.shader = RadialGradient(0f, 0f, radius.coerceAtLeast(1f), rgb or (46 shl 24), rgb, Shader.TileMode.CLAMP)
        }
    }

    override fun onDraw(canvas: Canvas) {
        val moving = ValueAnimator.areAnimatorsEnabled()
        val t = if (moving) (SystemClock.uptimeMillis() % 3_600_000L) / 1000.0 else 0.0
        paints.forEachIndexed { i, p ->
            val a = t * (0.16 + i * 0.05) + i * 2.1
            val x = width * (0.5f + 0.45f * cos(a).toFloat())
            val y = height * (0.18f + i * 0.32f + 0.10f * sin(a * 1.3).toFloat())
            canvas.save()
            canvas.translate(x, y)
            canvas.drawCircle(0f, 0f, radius, p)
            canvas.restore()
        }
        if (moving) postInvalidateDelayed(50)
    }
}
