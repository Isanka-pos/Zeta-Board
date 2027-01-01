package com.zeta.board

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.animation.LinearInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.max
import kotlin.math.sin

/**
 * The picture layer of the Movies card. It shows real movie pictures that zoom very slowly and melt into
 * each other. Before a picture is ready (or without internet) it shows a soft moving glow with one clean
 * play emblem, so the card never looks empty or broken.
 */
class HeroBackdrop(ctx: Context) : View(ctx) {
    private val d = ctx.resources.displayMetrics.density
    private val pic = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val mat = Matrix()
    private val tri = Path()
    private var cur: Bitmap? = null
    private var nxt: Bitmap? = null
    private var mix = 0f
    private var zoom = 0f
    private var zoomAnim: ValueAnimator? = null
    private var fadeAnim: ValueAnimator? = null
    private var glowA: RadialGradient? = null
    private var glowB: RadialGradient? = null

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        if (w <= 0 || h <= 0) return
        glowA = RadialGradient(
            w * 0.80f, h * 0.15f, w * 0.60f,
            Color.argb(150, 168, 85, 247), Color.argb(0, 168, 85, 247), Shader.TileMode.CLAMP
        )
        glowB = RadialGradient(
            w * 0.55f, h * 1.05f, w * 0.65f,
            Color.argb(120, 34, 211, 238), Color.argb(0, 34, 211, 238), Shader.TileMode.CLAMP
        )
    }

    /** Melts the new picture over the one on screen. */
    fun show(b: Bitmap) {
        if (b === cur || b === nxt) return
        fadeAnim?.removeAllListeners()
        fadeAnim?.cancel()
        // a fade still running is finished at once
        if (nxt != null) cur = nxt
        nxt = b
        mix = 0f
        val a = ValueAnimator.ofFloat(0f, 1f)
        a.duration = 900
        a.addUpdateListener {
            mix = it.animatedValue as Float
            invalidate()
        }
        a.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                if (nxt != null) cur = nxt
                nxt = null
                mix = 1f
                invalidate()
            }
        })
        a.start()
        fadeAnim = a
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (zoomAnim != null) return
        val a = ValueAnimator.ofFloat(0f, 1f)
        a.duration = 9000
        a.repeatMode = ValueAnimator.REVERSE
        a.repeatCount = ValueAnimator.INFINITE
        a.addUpdateListener {
            zoom = it.animatedValue as Float
            invalidate()
        }
        a.start()
        zoomAnim = a
    }

    override fun onDetachedFromWindow() {
        zoomAnim?.cancel()
        zoomAnim = null
        fadeAnim?.removeAllListeners()
        fadeAnim?.cancel()
        fadeAnim = null
        if (nxt != null) cur = nxt
        nxt = null
        mix = 1f
        super.onDetachedFromWindow()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == VISIBLE) zoomAnim?.resume() else zoomAnim?.pause()
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        if (cur == null) drawGlow(c, w, h, if (nxt != null) 1f - mix else 1f)
        cur?.let { drawPic(c, it, w, h, 255) }
        nxt?.let { drawPic(c, it, w, h, (mix * 255f).toInt().coerceIn(0, 255)) }
    }

    private fun drawPic(c: Canvas, b: Bitmap, w: Float, h: Float, alpha: Int) {
        if (b.isRecycled || b.width <= 0 || b.height <= 0) return
        val s = max(w / b.width, h / b.height) * (1.04f + 0.08f * zoom)
        mat.reset()
        mat.setScale(s, s)
        // the picture sits a little to the right, so the text on the left has the calm part
        mat.postTranslate((w - b.width * s) * 0.30f, (h - b.height * s) * 0.5f)
        pic.alpha = alpha
        c.drawBitmap(b, mat, pic)
    }

    private fun drawGlow(c: Canvas, w: Float, h: Float, a: Float) {
        val k = sin(zoom * Math.PI).toFloat()
        val al = (a * 255f).toInt().coerceIn(0, 255)
        c.save()
        c.translate(-w * 0.06f * k, 0f)
        fill.style = Paint.Style.FILL
        fill.shader = glowA
        fill.alpha = al
        c.drawRect(0f, 0f, w + w * 0.06f, h, fill)
        c.restore()
        c.save()
        c.translate(w * 0.05f * k, 0f)
        fill.shader = glowB
        fill.alpha = al
        c.drawRect(-w * 0.05f, 0f, w, h, fill)
        c.restore()
        fill.shader = null
        // one clean play emblem on the right
        val cx = w * 0.80f
        val cy = h * 0.46f
        val r = h * 0.27f
        fill.style = Paint.Style.STROKE
        fill.strokeWidth = d * 2.2f
        fill.color = Color.argb((46 * a).toInt().coerceIn(0, 255), 255, 255, 255)
        c.drawCircle(cx, cy, r, fill)
        fill.style = Paint.Style.FILL
        fill.color = Color.argb((60 * a).toInt().coerceIn(0, 255), 255, 255, 255)
        tri.reset()
        tri.moveTo(cx - r * 0.28f, cy - r * 0.46f)
        tri.lineTo(cx - r * 0.28f, cy + r * 0.46f)
        tri.lineTo(cx + r * 0.52f, cy)
        tri.close()
        c.drawPath(tri, fill)
    }
}

/**
 * The Movies card at the top of the home page: a wide cinema banner. Real pictures of this week's trending
 * films slowly zoom and melt into each other behind a short text and an Explore button, and the film
 * on show is named in the corner. A soft light sweeps across now and then. Tapping it opens the Movies page.
 * Without internet (or a TMDB key) it keeps a clean animated look instead of pictures.
 */
class MoviesHero(ctx: Context, private val onOpen: () -> Unit) : FrameLayout(ctx) {
    companion object {
        /** The trending list is kept while the app runs, so the card is ready at once next time. */
        @Volatile
        private var cache: List<Movie>? = null
    }

    private val d = ctx.resources.displayMetrics.density
    private val rad = 24f * d
    private val ui = Handler(Looper.getMainLooper())
    private val sweepPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val mat = Matrix()
    private var sweep: LinearGradient? = null
    private var t = 0f
    private var anim: ValueAnimator? = null

    private val backdrop = HeroBackdrop(ctx)
    private val infoBox = LinearLayout(ctx)
    private val infoTitle = TextView(ctx)
    private val infoMeta = TextView(ctx)
    private val dots = LinearLayout(ctx)
    private val cta = LinearLayout(ctx)

    private var feats: List<Movie> = emptyList()
    private var idx = 0
    private var attached = false
    private var loading = false
    private var tries = 0
    private val rotate = Runnable { next() }

    private fun px(v: Float): Int = (v * d).toInt()

    init {
        setWillNotDraw(false)
        isClickable = true
        contentDescription = "Movies"
        elevation = 10f * d
        minimumHeight = px(178f)
        val bg = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(Color.parseColor("#34177A"), Color.parseColor("#14284F"), Color.parseColor("#0B1B33"))
        )
        bg.cornerRadius = rad
        bg.setStroke(px(1f).coerceAtLeast(1), Color.argb(110, 94, 234, 212))
        background = bg
        outlineProvider = ViewOutlineProvider.BACKGROUND
        clipToOutline = true

        // 1 the picture layer
        addView(backdrop, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        // 2 soft shades so the text is always easy to read
        val shadeSide = View(ctx)
        shadeSide.background = GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(
                Color.argb(245, 11, 10, 30), Color.argb(205, 11, 10, 30),
                Color.argb(70, 11, 10, 30), Color.argb(0, 11, 10, 30)
            )
        )
        addView(shadeSide, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val shadeBottom = View(ctx)
        shadeBottom.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.argb(70, 0, 0, 0), Color.argb(0, 0, 0, 0), Color.argb(175, 6, 5, 18))
        )
        addView(shadeBottom, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        // 3 text on the left
        val row = LinearLayout(ctx)
        row.orientation = LinearLayout.HORIZONTAL
        val col = LinearLayout(ctx)
        col.orientation = LinearLayout.VERTICAL
        col.gravity = Gravity.CENTER_VERTICAL
        col.setPadding(px(18f), px(16f), px(6f), px(16f))
        // the Explore button grows a little as it breathes, so its edges must not be trimmed
        col.clipChildren = false
        col.clipToPadding = false
        row.clipChildren = false

        val brand = LinearLayout(ctx)
        brand.orientation = LinearLayout.HORIZONTAL
        brand.gravity = Gravity.CENTER_VERTICAL
        val bi = ImageView(ctx)
        bi.setImageResource(R.drawable.ic_movie)
        bi.setColorFilter(Pal.CYAN)
        brand.addView(bi, LinearLayout.LayoutParams(px(15f), px(15f)))
        val bt = TextView(ctx)
        bt.text = "ZETA MOVIES"
        bt.setTextColor(Pal.CYAN)
        bt.textSize = 10f
        bt.typeface = Typeface.DEFAULT_BOLD
        bt.letterSpacing = 0.16f
        bt.setPadding(px(6f), 0, 0, 0)
        brand.addView(bt, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        col.addView(brand, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val title = TextView(ctx)
        title.text = "Movies"
        title.setTextColor(Color.WHITE)
        title.textSize = 29f
        title.typeface = Typeface.DEFAULT_BOLD
        title.setShadowLayer(8f * d, 0f, 2f * d, Color.argb(140, 0, 0, 0))
        col.addView(
            title,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).also { it.topMargin = px(4f) }
        )

        val about = TextView(ctx)
        about.text = "Trailers, cast and where to watch \u2013 every film in one place."
        about.setTextColor(Color.parseColor("#D2CCEE"))
        about.textSize = 12.5f
        about.setLineSpacing(0f, 1.12f)
        col.addView(
            about,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).also { it.topMargin = px(3f) }
        )

        cta.orientation = LinearLayout.HORIZONTAL
        cta.gravity = Gravity.CENTER
        cta.setPadding(px(16f), px(9f), px(20f), px(9f))
        cta.background = GlossDrawable(14f * d, d, intArrayOf(Pal.CYAN, Pal.PURPLE))
        val pi = ImageView(ctx)
        pi.setImageResource(R.drawable.ic_play)
        pi.setColorFilter(Color.WHITE)
        cta.addView(pi, LinearLayout.LayoutParams(px(16f), px(16f)))
        val ct = TextView(ctx)
        ct.text = "Explore"
        ct.setTextColor(Color.WHITE)
        ct.textSize = 13.5f
        ct.typeface = Typeface.DEFAULT_BOLD
        ct.setPadding(px(6f), 0, 0, 0)
        cta.addView(ct, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        col.addView(
            cta,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).also { it.topMargin = px(12f) }
        )

        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.25f))
        row.addView(View(ctx), LinearLayout.LayoutParams(0, 1, 0.75f))
        addView(row, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL))

        // 4 the film on show, bottom right (hidden until a picture is ready)
        infoBox.orientation = LinearLayout.VERTICAL
        infoBox.gravity = Gravity.END
        infoBox.visibility = View.GONE
        val live = TextView(ctx)
        live.text = "TRENDING NOW"
        live.setTextColor(MV_GOLD)
        live.textSize = 8.5f
        live.typeface = Typeface.DEFAULT_BOLD
        live.letterSpacing = 0.16f
        live.gravity = Gravity.END
        infoBox.addView(live, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        infoTitle.setTextColor(Color.WHITE)
        infoTitle.textSize = 13f
        infoTitle.typeface = Typeface.DEFAULT_BOLD
        infoTitle.maxLines = 2
        infoTitle.ellipsize = TextUtils.TruncateAt.END
        infoTitle.gravity = Gravity.END
        infoTitle.setShadowLayer(6f * d, 0f, 1f * d, Color.argb(160, 0, 0, 0))
        infoBox.addView(
            infoTitle,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).also { it.topMargin = px(2f) }
        )
        infoMeta.setTextColor(MV_GOLD)
        infoMeta.textSize = 11f
        infoMeta.typeface = Typeface.DEFAULT_BOLD
        infoMeta.gravity = Gravity.END
        infoBox.addView(infoMeta, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        dots.orientation = LinearLayout.HORIZONTAL
        dots.gravity = Gravity.CENTER_VERTICAL or Gravity.END
        infoBox.addView(
            dots,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).also { it.topMargin = px(8f) }
        )
        val ilp = LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.END)
        ilp.setMargins(0, 0, px(16f), px(14f))
        addView(infoBox, ilp)

        setOnClickListener { onOpen() }
    }

    override fun setPressed(pressed: Boolean) {
        val was = isPressed
        super.setPressed(pressed)
        animate().cancel()
        if (pressed) {
            // a short tick under the finger
            if (!was) performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            animate().scaleX(0.97f).scaleY(0.97f).setDuration(100).start()
        } else {
            animate().scaleX(1f).scaleY(1f).setDuration(260).setInterpolator(OvershootInterpolator(2f)).start()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        val band = w * 0.35f
        sweep = LinearGradient(
            0f, 0f, band, 0f,
            intArrayOf(Color.argb(0, 255, 255, 255), Color.argb(46, 255, 255, 255), Color.argb(0, 255, 255, 255)),
            null, Shader.TileMode.CLAMP
        )
        sweepPaint.shader = sweep
        // the film name never runs under the text on the left
        val cap = (w * 0.36f).toInt()
        infoTitle.maxWidth = cap
        infoMeta.maxWidth = cap
    }

    // ------------------------------------------------------------ the films

    private fun startFeatured() {
        val c = cache
        if (c != null) {
            setFeats(c)
            return
        }
        if (!Tmdb.ready || loading) return
        loading = true
        val app = context.applicationContext
        Thread {
            val list = ArrayList<Movie>()
            try {
                val f = Tmdb.get(app, "/trending/movie/week", "page=1")
                val a = f.json?.optJSONArray("results")
                if (a != null) {
                    for (i in 0 until a.length()) {
                        val m = a.optJSONObject(i)?.let { Movie.fromTmdb(it) } ?: continue
                        if (m.backdrop != null) list.add(m)
                        if (list.size >= 6) break
                    }
                }
            } catch (e: Exception) {
            }
            ui.post {
                loading = false
                if (list.isNotEmpty()) {
                    cache = list
                    if (attached) setFeats(list)
                } else if (attached && tries < 3) {
                    // no internet yet: look again a little later
                    tries++
                    ui.postDelayed({ if (attached) startFeatured() }, 15000)
                }
            }
        }.start()
    }

    private fun setFeats(list: List<Movie>) {
        if (list.isEmpty() || feats.isNotEmpty()) return
        feats = list
        idx = 0
        dots.removeAllViews()
        for (i in list.indices) {
            val v = View(context)
            dots.addView(v, LinearLayout.LayoutParams(px(5f), px(5f)).also { it.leftMargin = px(4f) })
        }
        showFilm(0)
    }

    private fun showFilm(i: Int) {
        if (feats.isEmpty() || !attached) return
        idx = i
        val m = feats[i]
        ui.removeCallbacks(rotate)
        MovieImages.get(context, Tmdb.img("w780", m.backdrop)) { bmp ->
            if (!attached || idx != i) return@get
            if (bmp != null) {
                backdrop.show(bmp)
                setInfo(m)
            }
            if (feats.size > 1) ui.postDelayed(rotate, 5500)
        }
    }

    private fun setInfo(m: Movie) {
        infoTitle.text = m.title
        val bits = ArrayList<String>()
        if (m.rating > 0.0) bits.add("\u2605 " + String.format(java.util.Locale.US, "%.1f", m.rating))
        if (m.year.isNotEmpty()) bits.add(m.year)
        infoMeta.text = bits.joinToString("  \u2022  ")
        infoMeta.visibility = if (bits.isEmpty()) View.GONE else View.VISIBLE
        for (k in 0 until dots.childCount) {
            val v = dots.getChildAt(k)
            val on = k == idx
            v.background = mvRound(if (on) Color.WHITE else Color.argb(110, 255, 255, 255), 3f * d)
            val lp = v.layoutParams as LinearLayout.LayoutParams
            lp.width = if (on) px(14f) else px(5f)
            v.layoutParams = lp
        }
        if (infoBox.visibility != View.VISIBLE) {
            infoBox.visibility = View.VISIBLE
            infoBox.alpha = 0f
            infoBox.animate().alpha(1f).setDuration(400).start()
        }
    }

    private fun next() {
        if (!attached || feats.isEmpty()) return
        showFilm((idx + 1) % feats.size)
    }

    // ------------------------------------------------------------ life of the card

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        attached = true
        if (anim == null) {
            val a = ValueAnimator.ofFloat(0f, 1f)
            a.duration = 4600
            a.repeatCount = ValueAnimator.INFINITE
            a.interpolator = LinearInterpolator()
            a.addUpdateListener {
                t = it.animatedValue as Float
                // the Explore button breathes very gently
                val br = 1f + 0.035f * sin(t * 2f * Math.PI.toFloat())
                cta.scaleX = br
                cta.scaleY = br
                // the light moves only in the first part of each round, so most frames cost nothing
                if (t < 0.45f) invalidate()
            }
            a.start()
            anim = a
        }
        if (feats.isEmpty()) startFeatured() else showFilm(idx)
    }

    override fun onDetachedFromWindow() {
        attached = false
        ui.removeCallbacksAndMessages(null)
        anim?.cancel()
        anim = null
        super.onDetachedFromWindow()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == VISIBLE) {
            anim?.resume()
            if (attached && feats.size > 1) {
                ui.removeCallbacks(rotate)
                ui.postDelayed(rotate, 5500)
            }
        } else {
            anim?.pause()
            ui.removeCallbacks(rotate)
        }
    }

    override fun dispatchDraw(c: Canvas) {
        super.dispatchDraw(c)
        val w = width.toFloat()
        val h = height.toFloat()
        // the light sweeps across during the first 45 percent of each cycle, then rests
        val k = t / 0.45f
        val sw = sweep
        if (k >= 1f || sw == null || w <= 0f) return
        val band = w * 0.35f
        mat.reset()
        mat.setTranslate(-band + (w + band) * k, 0f)
        sw.setLocalMatrix(mat)
        sweepPaint.shader = sw
        c.drawRect(0f, 0f, w, h, sweepPaint)
    }
}
