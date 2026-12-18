package com.zeta.board

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.max

val MV_GOLD: Int = Color.parseColor("#FFC83D")
val MV_RED: Int = Color.parseColor("#FF5C7A")

fun mvRound(color: Int, radiusPx: Float, stroke: Int = 0, strokePx: Int = 0): GradientDrawable {
    val g = GradientDrawable()
    g.setColor(color)
    g.cornerRadius = radiusPx
    if (stroke != 0 && strokePx > 0) g.setStroke(strokePx, stroke)
    return g
}

/** A Wi-Fi symbol with a red slash whose waves pulse one after another. */
class WifiOffIcon(ctx: Context) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val rf = RectF()
    private var t = 0f
    private var anim: ValueAnimator? = null

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (anim != null) return
        val a = ValueAnimator.ofFloat(0f, 1f)
        a.duration = 1500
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
        if (w <= 0f || h <= 0f) return
        val cx = w / 2f
        val cy = h * 0.74f
        p.strokeWidth = w * 0.075f
        for (i in 0..2) {
            val r = w * (0.2f + 0.15f * i)
            val x = abs(t * 3f - (i + 0.5f))
            val a = 0.25f + 0.75f * max(0f, 1f - x)
            p.color = Pal.CYAN
            p.alpha = (255 * a).toInt()
            rf.set(cx - r, cy - r, cx + r, cy + r)
            c.drawArc(rf, 225f, 90f, false, p)
        }
        p.style = Paint.Style.FILL
        p.color = Pal.CYAN
        p.alpha = 255
        c.drawCircle(cx, cy, w * 0.055f, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = w * 0.085f
        p.color = MV_RED
        p.alpha = 255
        c.drawLine(w * 0.2f, h * 0.14f, w * 0.8f, h * 0.88f, p)
    }
}

/** A poster in the movie grid: picture, title, rating and a heart when it is in My List. */
class PosterCell(ctx: Context) : FrameLayout(ctx) {
    private val d = ctx.resources.displayMetrics.density
    private val img = ImageView(ctx)
    private val title = TextView(ctx)
    private val rating = TextView(ctx)
    private val heart = TextView(ctx)
    private val letter = TextView(ctx)

    init {
        val r = 14f * d
        background = mvRound(Pal.TILE, r, Pal.STROKE, d.toInt().coerceAtLeast(1))
        clipToOutline = true
        outlineProvider = android.view.ViewOutlineProvider.BACKGROUND

        letter.gravity = Gravity.CENTER
        letter.setTextColor(Pal.MUTED)
        letter.textSize = 28f
        letter.text = "\uD83C\uDFAC"
        addView(letter, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        img.scaleType = ImageView.ScaleType.CENTER_CROP
        addView(img, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        val scrim = View(ctx)
        scrim.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.TRANSPARENT, Color.argb(235, 8, 5, 20))
        )
        addView(scrim, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (84 * d).toInt(), Gravity.BOTTOM))

        title.setTextColor(Color.WHITE)
        title.textSize = 12.5f
        title.typeface = Typeface.DEFAULT_BOLD
        title.maxLines = 2
        title.ellipsize = android.text.TextUtils.TruncateAt.END
        title.setPadding((8 * d).toInt(), 0, (8 * d).toInt(), (8 * d).toInt())
        addView(title, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))

        rating.setTextColor(MV_GOLD)
        rating.textSize = 11f
        rating.typeface = Typeface.DEFAULT_BOLD
        rating.setPadding((7 * d).toInt(), (3 * d).toInt(), (7 * d).toInt(), (3 * d).toInt())
        rating.background = mvRound(Color.argb(190, 0, 0, 0), 10f * d)
        val rlp = LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END)
        rlp.setMargins(0, (6 * d).toInt(), (6 * d).toInt(), 0)
        addView(rating, rlp)

        heart.text = "\u2665"
        heart.setTextColor(MV_RED)
        heart.textSize = 16f
        heart.setPadding((6 * d).toInt(), (1 * d).toInt(), (6 * d).toInt(), (1 * d).toInt())
        heart.background = mvRound(Color.argb(190, 0, 0, 0), 10f * d)
        val hlp = LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.START)
        hlp.setMargins((6 * d).toInt(), (6 * d).toInt(), 0, 0)
        addView(heart, hlp)
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val w = MeasureSpec.getSize(widthSpec)
        super.onMeasure(
            MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec((w * 1.5f).toInt(), MeasureSpec.EXACTLY)
        )
    }

    fun bind(m: Movie, saved: Boolean) {
        title.text = if (m.year.isNotEmpty()) m.title + " (" + m.year + ")" else m.title
        rating.visibility = if (m.rating > 0.0) View.VISIBLE else View.GONE
        rating.text = "\u2605 " + String.format(java.util.Locale.US, "%.1f", m.rating)
        heart.visibility = if (saved) View.VISIBLE else View.GONE
        val url = Tmdb.img("w342", m.poster)
        letter.visibility = if (url == null) View.VISIBLE else View.GONE
        MovieImages.load(context, url, img)
    }
}

/** A red card that slides in when internet goes away and turns green when it comes back. */
class NetBanner(ctx: Context, private val onRetry: () -> Unit) : LinearLayout(ctx) {
    private val d = ctx.resources.displayMetrics.density
    private val icon = WifiOffIcon(ctx)
    private val ok = TextView(ctx)
    private val title = TextView(ctx)
    private val sub = TextView(ctx)
    private val retry = TextView(ctx)
    private val handler = Handler(Looper.getMainLooper())
    private var state = 0 // 0 hidden, 1 offline, 2 back online
    private val hideRun = Runnable { hide() }

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding((12 * d).toInt(), (10 * d).toInt(), (12 * d).toInt(), (10 * d).toInt())
        visibility = View.GONE

        addView(icon, LayoutParams((38 * d).toInt(), (38 * d).toInt()))
        ok.text = "\u2713"
        ok.setTextColor(Pal.GREEN)
        ok.textSize = 26f
        ok.typeface = Typeface.DEFAULT_BOLD
        ok.gravity = Gravity.CENTER
        ok.visibility = View.GONE
        addView(ok, LayoutParams((38 * d).toInt(), (38 * d).toInt()))

        val col = LinearLayout(ctx)
        col.orientation = VERTICAL
        col.setPadding((10 * d).toInt(), 0, (8 * d).toInt(), 0)
        title.setTextColor(Color.WHITE)
        title.textSize = 14f
        title.typeface = Typeface.DEFAULT_BOLD
        sub.setTextColor(Color.parseColor("#E6D9F2"))
        sub.textSize = 11.5f
        col.addView(title)
        col.addView(sub)
        addView(col, LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        retry.text = "Retry"
        retry.setTextColor(Color.WHITE)
        retry.textSize = 12.5f
        retry.typeface = Typeface.DEFAULT_BOLD
        retry.setPadding((12 * d).toInt(), (7 * d).toInt(), (12 * d).toInt(), (7 * d).toInt())
        retry.background = mvRound(Color.argb(60, 255, 255, 255), 16f * d)
        retry.setOnClickListener { onRetry() }
        addView(retry, LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    fun offline(t: String, s: String) {
        handler.removeCallbacks(hideRun)
        state = 1
        title.text = t
        sub.text = s
        background = mvRound(Color.parseColor("#3A1424"), 18f * d, MV_RED, d.toInt().coerceAtLeast(1))
        icon.visibility = View.VISIBLE
        ok.visibility = View.GONE
        retry.visibility = View.VISIBLE
        show()
    }

    /** Only does something when the offline card is showing. */
    fun online() {
        if (state != 1) return
        state = 2
        title.text = "Back online"
        sub.text = "Refreshing your movies\u2026"
        background = mvRound(Color.parseColor("#0F3326"), 18f * d, Pal.GREEN, d.toInt().coerceAtLeast(1))
        icon.visibility = View.GONE
        ok.visibility = View.VISIBLE
        retry.visibility = View.GONE
        handler.removeCallbacks(hideRun)
        handler.postDelayed(hideRun, 1800)
    }

    val isOffline: Boolean get() = state == 1

    fun hide() {
        handler.removeCallbacks(hideRun)
        state = 0
        if (visibility != View.VISIBLE) return
        animate().cancel()
        animate().alpha(0f).translationY(-12f * d).setDuration(180).withEndAction {
            if (state == 0) visibility = View.GONE
        }.start()
    }

    private fun show() {
        animate().cancel()
        if (visibility == View.VISIBLE && alpha == 1f && translationY == 0f) return
        visibility = View.VISIBLE
        alpha = 0f
        translationY = -16f * d
        animate().alpha(1f).translationY(0f).setDuration(340).setInterpolator(OvershootInterpolator(1.3f)).start()
    }

    override fun onDetachedFromWindow() {
        handler.removeCallbacks(hideRun)
        super.onDetachedFromWindow()
    }
}

/** Big centred message used for "offline", "nothing found" and "something went wrong". */
class StateView(ctx: Context, private val onRetry: () -> Unit) : LinearLayout(ctx) {
    enum class Kind { OFFLINE, EMPTY, ERROR }

    private val d = ctx.resources.displayMetrics.density
    private val wifi = WifiOffIcon(ctx)
    private val glyph = TextView(ctx)
    private val title = TextView(ctx)
    private val sub = TextView(ctx)
    private val retry = TextView(ctx)
    var kind: Kind = Kind.EMPTY
        private set
    val showing: Boolean get() = visibility == View.VISIBLE

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER
        setPadding((28 * d).toInt(), 0, (28 * d).toInt(), (40 * d).toInt())
        visibility = View.GONE

        addView(wifi, LayoutParams((112 * d).toInt(), (112 * d).toInt()))
        glyph.textSize = 56f
        glyph.gravity = Gravity.CENTER
        addView(glyph, LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        title.setTextColor(Color.WHITE)
        title.textSize = 19f
        title.typeface = Typeface.DEFAULT_BOLD
        title.gravity = Gravity.CENTER
        val tlp = LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        tlp.topMargin = (14 * d).toInt()
        addView(title, tlp)

        sub.setTextColor(Pal.MUTED)
        sub.textSize = 13.5f
        sub.gravity = Gravity.CENTER
        sub.setLineSpacing(0f, 1.15f)
        val slp = LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        slp.topMargin = (8 * d).toInt()
        addView(sub, slp)

        retry.text = "Try again"
        retry.setTextColor(Color.WHITE)
        retry.textSize = 14.5f
        retry.typeface = Typeface.DEFAULT_BOLD
        retry.gravity = Gravity.CENTER
        retry.setPadding((26 * d).toInt(), (11 * d).toInt(), (26 * d).toInt(), (11 * d).toInt())
        val g = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(Pal.CYAN, Pal.PURPLE))
        g.cornerRadius = 24f * d
        retry.background = g
        retry.setOnClickListener { onRetry() }
        val rlp = LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        rlp.topMargin = (20 * d).toInt()
        addView(retry, rlp)
    }

    fun show(k: Kind, t: String, s: String, canRetry: Boolean) {
        kind = k
        title.text = t
        sub.text = s
        wifi.visibility = if (k == Kind.OFFLINE) View.VISIBLE else View.GONE
        glyph.visibility = if (k == Kind.OFFLINE) View.GONE else View.VISIBLE
        glyph.text = if (k == Kind.EMPTY) "\uD83C\uDFAC" else "\u26A0\uFE0F"
        retry.visibility = if (canRetry) View.VISIBLE else View.GONE
        if (visibility != View.VISIBLE) {
            visibility = View.VISIBLE
            alpha = 0f
            translationY = 18f * d
            animate().cancel()
            animate().alpha(1f).translationY(0f).setDuration(300).start()
        }
    }

    fun hide() {
        animate().cancel()
        visibility = View.GONE
    }
}

/** Grey placeholder posters that softly pulse while the first page loads. */
class Skeleton(ctx: Context, cols: Int, rows: Int) : LinearLayout(ctx) {
    private var anim: ValueAnimator? = null

    init {
        orientation = VERTICAL
        val d = ctx.resources.displayMetrics.density
        for (r in 0 until rows) {
            val row = LinearLayout(ctx)
            row.orientation = HORIZONTAL
            for (c in 0 until cols) {
                val cell = object : View(ctx) {
                    override fun onMeasure(w: Int, h: Int) {
                        val ww = MeasureSpec.getSize(w)
                        setMeasuredDimension(ww, (ww * 1.5f).toInt())
                    }
                }
                cell.background = mvRound(Pal.TILE, 14f * d)
                val lp = LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                lp.setMargins((4 * d).toInt(), (5 * d).toInt(), (4 * d).toInt(), (5 * d).toInt())
                row.addView(cell, lp)
            }
            addView(row, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (anim != null) return
        val a = ValueAnimator.ofFloat(0.45f, 1f)
        a.duration = 800
        a.repeatMode = ValueAnimator.REVERSE
        a.repeatCount = ValueAnimator.INFINITE
        a.addUpdateListener { alpha = it.animatedValue as Float }
        a.start()
        anim = a
    }

    override fun onDetachedFromWindow() {
        anim?.cancel()
        anim = null
        alpha = 1f
        super.onDetachedFromWindow()
    }
}
