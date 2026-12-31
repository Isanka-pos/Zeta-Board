package com.zeta.board

import android.graphics.*
import android.graphics.drawable.Drawable
import android.widget.TextView

/** Small colour icons drawn in code (no emoji, no image files). Drawn on a 48 x 48 grid. */
class ZetaIcon(private val kind: Kind) : Drawable() {
    enum class Kind(val from: Int, val to: Int) {
        STATUS(0xFF10C46B.toInt(), 0xFF0DB4C8.toInt()),
        GUIDE(0xFF8B5CF6.toInt(), 0xFFD946EF.toInt()),
        SHIELD(0xFF3B82F6.toInt(), 0xFF6366F1.toInt()),
        EYE(0xFF06B6D4.toInt(), 0xFF3B82F6.toInt()),
        SAVE(0xFFF59E0B.toInt(), 0xFFEC4899.toInt()),
        CHECK(0xFF22C55E.toInt(), 0xFF0D9488.toInt()),
        PLAY(0xCC111827.toInt(), 0xCC374151.toInt())
    }

    private val tile = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = LinearGradient(0f, 0f, 48f, 48f, kind.from, kind.to, Shader.TileMode.CLAMP) }
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.5f; color = 0x55FFFFFF }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 3.6f; color = Color.WHITE
        strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }

    override fun draw(canvas: Canvas) {
        val b = bounds
        canvas.save()
        canvas.translate(b.left.toFloat(), b.top.toFloat())
        canvas.scale(b.width() / 48f, b.height() / 48f)
        val box = RectF(1f, 1f, 47f, 47f)
        canvas.drawRoundRect(box, 15f, 15f, tile)
        canvas.drawRoundRect(box, 15f, 15f, rim)
        val p = Path()
        when (kind) {
            Kind.STATUS -> {
                val ring = RectF(11f, 11f, 37f, 37f)
                for (i in 0 until 3) canvas.drawArc(ring, -80f + i * 120f, 96f, false, line)
                canvas.drawCircle(24f, 24f, 6f, fill)
            }
            Kind.GUIDE -> {
                p.moveTo(24f, 16f); p.cubicTo(20f, 12f, 14f, 12f, 10f, 14f); p.lineTo(10f, 34f)
                p.cubicTo(14f, 32f, 20f, 32f, 24f, 36f); p.cubicTo(28f, 32f, 34f, 32f, 38f, 34f)
                p.lineTo(38f, 14f); p.cubicTo(34f, 12f, 28f, 12f, 24f, 16f); p.lineTo(24f, 36f)
                canvas.drawPath(p, line)
            }
            Kind.SHIELD -> {
                p.moveTo(24f, 9f); p.lineTo(37f, 14f); p.lineTo(37f, 24f); p.cubicTo(37f, 32f, 31f, 37f, 24f, 40f)
                p.cubicTo(17f, 37f, 11f, 32f, 11f, 24f); p.lineTo(11f, 14f); p.close()
                p.moveTo(18f, 24f); p.lineTo(22.5f, 28.5f); p.lineTo(31f, 20f)
                canvas.drawPath(p, line)
            }
            Kind.EYE -> {
                p.moveTo(8f, 24f); p.quadTo(24f, 5f, 40f, 24f); p.quadTo(24f, 43f, 8f, 24f); p.close()
                canvas.drawPath(p, line)
                canvas.drawCircle(24f, 24f, 5.5f, fill)
            }
            Kind.SAVE -> {
                p.moveTo(24f, 10f); p.lineTo(24f, 28f)
                p.moveTo(17f, 22f); p.lineTo(24f, 29f); p.lineTo(31f, 22f)
                p.moveTo(12f, 32f); p.lineTo(12f, 37f); p.lineTo(36f, 37f); p.lineTo(36f, 32f)
                canvas.drawPath(p, line)
            }
            Kind.CHECK -> {
                p.moveTo(13f, 25f); p.lineTo(21f, 33f); p.lineTo(36f, 16f)
                line.strokeWidth = 5.5f
                canvas.drawPath(p, line)
            }
            Kind.PLAY -> {
                p.moveTo(18f, 14f); p.lineTo(35f, 24f); p.lineTo(18f, 34f); p.close()
                canvas.drawPath(p, fill)
            }
        }
        canvas.restore()
    }

    override fun setAlpha(alpha: Int) {
        tile.alpha = alpha
        line.alpha = alpha
        fill.alpha = alpha
        rim.alpha = alpha / 3
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        tile.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    companion object {
        private fun make(t: TextView, kind: Kind, dp: Int): ZetaIcon {
            val px = (dp * t.resources.displayMetrics.density).toInt()
            return ZetaIcon(kind).also { it.setBounds(0, 0, px, px) }
        }

        /** Icon above a centred title. */
        fun above(t: TextView, kind: Kind, dp: Int) {
            t.setCompoundDrawables(null, make(t, kind, dp), null, null)
            t.compoundDrawablePadding = (8 * t.resources.displayMetrics.density).toInt()
        }

        /** Icon just before the text. */
        fun before(t: TextView, kind: Kind, dp: Int) {
            t.setCompoundDrawables(make(t, kind, dp), null, null, null)
            t.compoundDrawablePadding = (7 * t.resources.displayMetrics.density).toInt()
        }
    }
}
