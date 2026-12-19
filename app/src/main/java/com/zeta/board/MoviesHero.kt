package com.zeta.board

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/** Three tilted 3D movie posters that sway gently, with a play button on the front one. */
class PosterStack(ctx: Context) : View(ctx) {
    private val d = ctx.resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rf = RectF()
    private val tri = Path()
    private var t = 0f
    private var anim: ValueAnimator? = null
    private val faces = arrayOfNulls<LinearGradient>(3)
    private val colors = arrayOf(
        intArrayOf(Color.parseColor("#FF7AB6"), Color.parseColor("#7B2FF7")),
        intArrayOf(Color.parseColor("#5EEAD4"), Color.parseColor("#2563EB")),
        intArrayOf(Color.parseColor("#FFD36B"), Color.parseColor("#F43F5E"))
    )
    private val edges = intArrayOf(Color.parseColor("#3B1580"), Color.parseColor("#123C8F"), Color.parseColor("#8A1B3A"))

    init {
        cameraDistance = 9000f * d
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        val cw = min(w, h) * 0.5f
        val ch = cw * 1.5f
        for (i in 0..2) {
            faces[i] = LinearGradient(
                -cw / 2f, -ch / 2f, cw / 2f, ch / 2f, colors[i][0], colors[i][1], Shader.TileMode.CLAMP
            )
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (anim != null) return
        val a = ValueAnimator.ofFloat(0f, 1f)
        a.duration = 4200
        a.repeatCount = ValueAnimator.INFINITE
        a.interpolator = LinearInterpolator()
        a.addUpdateListener {
            t = it.animatedValue as Float
            invalidate()
        }
        a.start()
        anim = a
    }

    override fun onDetachedFromWindow() {
        anim?.cancel()
        anim = null
        super.onDetachedFromWindow()
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val s = min(w, h)
        if (s <= 0f) return
        val cw = s * 0.5f
        val ch = cw * 1.5f
        val rad = cw * 0.14f
        val depth = cw * 0.07f
        val ph = (t * 2f * PI).toFloat()
        // back to front: left, right, centre
        val order = intArrayOf(0, 1, 2)
        val ang = floatArrayOf(-17f, 17f, 0f)
        val dx = floatArrayOf(-0.26f, 0.26f, 0f)
        for (i in order) {
            val bob = sin(ph + i * 2.1f) * s * 0.02f
            val sway = sin(ph * 1f + i * 1.3f) * 2.2f
            c.save()
            c.translate(w / 2f + dx[i] * s, h / 2f + bob + (if (i == 2) 0f else s * 0.03f))
            c.rotate(ang[i] + sway)
            // soft shadow
            p.style = Paint.Style.FILL
            p.shader = null
            for (k in 2 downTo 0) {
                p.color = Color.argb(30, 0, 0, 0)
                rf.set(-cw / 2f - k * d, -ch / 2f + depth + k * d, cw / 2f + k * d + depth * 0.5f, ch / 2f + depth * 1.8f + k * d * 1.5f)
                c.drawRoundRect(rf, rad, rad, p)
            }
            // thick edge
            p.color = edges[i]
            rf.set(-cw / 2f + depth * 0.5f, -ch / 2f + depth, cw / 2f + depth * 0.5f, ch / 2f + depth)
            c.drawRoundRect(rf, rad, rad, p)
            // face
            p.shader = faces[i]
            rf.set(-cw / 2f, -ch / 2f, cw / 2f, ch / 2f)
            c.drawRoundRect(rf, rad, rad, p)
            p.shader = null
            // shine
            p.color = Color.argb(70, 255, 255, 255)
            rf.set(-cw / 2f, -ch / 2f, cw / 2f, -ch / 2f + ch * 0.38f)
            c.drawRoundRect(rf, rad, rad, p)
            // lit edge
            p.style = Paint.Style.STROKE
            p.strokeWidth = d * 1.2f
            p.color = Color.argb(120, 255, 255, 255)
            rf.set(-cw / 2f + d * 0.6f, -ch / 2f + d * 0.6f, cw / 2f - d * 0.6f, ch / 2f - d * 0.6f)
            c.drawRoundRect(rf, rad, rad, p)
            if (i == 2) {
                // play button on the front poster
                p.style = Paint.Style.FILL
                p.color = Color.argb(70, 0, 0, 0)
                c.drawCircle(0f, cw * 0.06f, cw * 0.27f, p)
                p.color = Color.argb(235, 255, 255, 255)
                c.drawCircle(0f, 0f, cw * 0.27f, p)
                p.color = Color.parseColor("#E11D48")
                tri.reset()
                tri.moveTo(-cw * 0.07f, -cw * 0.14f)
                tri.lineTo(-cw * 0.07f, cw * 0.14f)
                tri.lineTo(cw * 0.15f, 0f)
                tri.close()
                c.drawPath(tri, p)
            }
            c.restore()
        }
    }
}

/**
 * The Movies card at the top of the home page: a 3D poster stack, a short about text and a Visit button.
 * A light sweeps across it now and then. Tapping it opens the Movies page.
 */
class MoviesHero(ctx: Context, private val onOpen: () -> Unit) : FrameLayout(ctx) {
    private val d = ctx.resources.displayMetrics.density
    private val rad = 26f * d
    private val sweepPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val clip = Path()
    private val rf = RectF()
    private val mat = Matrix()
    private var sweep: LinearGradient? = null
    private var t = 0f
    private var anim: ValueAnimator? = null

    init {
        setWillNotDraw(false)
        isClickable = true
        elevation = 10f * d
        val bg = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(Color.parseColor("#34177A"), Color.parseColor("#14284F"), Color.parseColor("#0B1B33"))
        )
        bg.cornerRadius = rad
        bg.setStroke((1.2f * d).toInt().coerceAtLeast(1), Color.argb(120, 94, 234, 212))
        background = bg

        val row = LinearLayout(ctx)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding((8 * d).toInt(), (10 * d).toInt(), (16 * d).toInt(), (10 * d).toInt())

        row.addView(PosterStack(ctx), LinearLayout.LayoutParams((118 * d).toInt(), (128 * d).toInt()))

        val col = LinearLayout(ctx)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding((4 * d).toInt(), 0, 0, 0)

        val tag = TextView(ctx)
        tag.text = "NEW"
        tag.setTextColor(Color.parseColor("#0B1B33"))
        tag.textSize = 10f
        tag.typeface = Typeface.DEFAULT_BOLD
        tag.letterSpacing = 0.12f
        tag.setPadding((8 * d).toInt(), (2 * d).toInt(), (8 * d).toInt(), (2 * d).toInt())
        tag.background = mvRound(Pal.CYAN, 8f * d)
        col.addView(tag, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val title = TextView(ctx)
        title.text = "Movies"
        title.setTextColor(Color.WHITE)
        title.textSize = 25f
        title.typeface = Typeface.DEFAULT_BOLD
        col.addView(title, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).also { it.topMargin = (4 * d).toInt() })

        val about = TextView(ctx)
        about.text = "Find any film, watch the trailer, meet the cast and see where to watch it."
        about.setTextColor(Color.parseColor("#C9C3E8"))
        about.textSize = 12.5f
        about.setLineSpacing(0f, 1.12f)
        col.addView(about, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).also { it.topMargin = (3 * d).toInt() })

        val visit = TextView(ctx)
        visit.text = "Visit  \u2192"
        visit.setTextColor(Color.WHITE)
        visit.textSize = 13.5f
        visit.typeface = Typeface.DEFAULT_BOLD
        visit.gravity = Gravity.CENTER
        visit.setPadding((20 * d).toInt(), (9 * d).toInt(), (20 * d).toInt(), (9 * d).toInt())
        val g = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(Pal.CYAN, Pal.PURPLE))
        g.cornerRadius = 24f * d
        visit.background = g
        col.addView(visit, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).also { it.topMargin = (10 * d).toInt() })

        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        addView(row, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        setOnClickListener { onOpen() }
    }

    override fun setPressed(pressed: Boolean) {
        super.setPressed(pressed)
        animate().cancel()
        if (pressed) {
            animate().scaleX(0.97f).scaleY(0.97f).setDuration(100).start()
        } else {
            animate().scaleX(1f).scaleY(1f).setDuration(260).setInterpolator(OvershootInterpolator(2f)).start()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        clip.reset()
        rf.set(0f, 0f, w.toFloat(), h.toFloat())
        clip.addRoundRect(rf, rad, rad, Path.Direction.CW)
        val band = w * 0.35f
        sweep = LinearGradient(
            0f, 0f, band, 0f,
            intArrayOf(Color.argb(0, 255, 255, 255), Color.argb(46, 255, 255, 255), Color.argb(0, 255, 255, 255)),
            null, Shader.TileMode.CLAMP
        )
        sweepPaint.shader = sweep
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (anim != null) return
        val a = ValueAnimator.ofFloat(0f, 1f)
        a.duration = 4600
        a.repeatCount = ValueAnimator.INFINITE
        a.interpolator = LinearInterpolator()
        a.addUpdateListener {
            t = it.animatedValue as Float
            invalidate()
        }
        a.start()
        anim = a
    }

    override fun onDetachedFromWindow() {
        anim?.cancel()
        anim = null
        super.onDetachedFromWindow()
    }

    override fun dispatchDraw(c: Canvas) {
        super.dispatchDraw(c)
        val w = width.toFloat()
        val h = height.toFloat()
        // the light sweeps across during the first 45 percent of each cycle, then rests
        val k = t / 0.45f
        if (k >= 1f || sweep == null) return
        val band = w * 0.35f
        c.save()
        c.clipPath(clip)
        mat.reset()
        mat.setTranslate(-band + (w + band) * k, 0f)
        sweep?.setLocalMatrix(mat)
        sweepPaint.shader = sweep
        c.drawRect(0f, 0f, w, h, sweepPaint)
        c.restore()
    }
}
