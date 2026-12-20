package com.zeta.board

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Matrix
import android.graphics.Outline
import android.graphics.Rect
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.animation.LinearInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

val MV_GOLD: Int = Color.parseColor("#FFC83D")
val MV_RED: Int = Color.parseColor("#FF5C7A")

fun mvRound(color: Int, radiusPx: Float, stroke: Int = 0, strokePx: Int = 0): GradientDrawable {
    val g = GradientDrawable()
    g.setColor(color)
    g.cornerRadius = radiusPx
    if (stroke != 0 && strokePx > 0) g.setStroke(strokePx, stroke)
    return g
}

/** A vector icon in one colour, ready to use as a compound drawable of a TextView. */
fun mvIcon(ctx: Context, res: Int, color: Int, sizePx: Int): Drawable? {
    val dr = ctx.getDrawable(res)?.mutate() ?: return null
    dr.setTint(color)
    dr.setBounds(0, 0, sizePx, sizePx)
    return dr
}

private fun mvAlpha(color: Int, f: Float): Int =
    Color.argb((Color.alpha(color) * f).toInt().coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

/**
 * A glossy 3D icon tile: a thick rounded tile with a shine, a symbol on it and a soft shadow.
 * It floats up and down and turns gently left and right.
 */
class Icon3D(ctx: Context) : View(ctx) {
    enum class Kind { OFFLINE, ONLINE, WARN, PLAY }

    private val d = ctx.resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rf = RectF()
    private val tri = Path()
    private var t = 0f
    private var anim: ValueAnimator? = null
    private var face: LinearGradient? = null
    private var gloss: LinearGradient? = null

    var kind: Kind = Kind.OFFLINE
        set(v) {
            field = v
            rebuild()
            invalidate()
        }

    init {
        cameraDistance = 9000f * d
    }

    private fun topColor() = when (kind) {
        Kind.OFFLINE -> Color.parseColor("#FF8AA0")
        Kind.ONLINE -> Color.parseColor("#6EF0A5")
        Kind.WARN -> Color.parseColor("#FFD36B")
        Kind.PLAY -> Color.parseColor("#B79BFF")
    }

    private fun bottomColor() = when (kind) {
        Kind.OFFLINE -> Color.parseColor("#E0284F")
        Kind.ONLINE -> Color.parseColor("#17A34A")
        Kind.WARN -> Color.parseColor("#F59E0B")
        Kind.PLAY -> Color.parseColor("#6D3BEA")
    }

    private fun depthColor() = when (kind) {
        Kind.OFFLINE -> Color.parseColor("#8F1535")
        Kind.ONLINE -> Color.parseColor("#0B6B31")
        Kind.WARN -> Color.parseColor("#9A5B00")
        Kind.PLAY -> Color.parseColor("#3B1D9A")
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        rebuild()
    }

    private fun rebuild() {
        val s = min(width, height).toFloat()
        if (s <= 0f) return
        val pw = s * 0.72f
        val top0 = s * 0.05f
        face = LinearGradient(0f, top0, 0f, top0 + pw, topColor(), bottomColor(), Shader.TileMode.CLAMP)
        gloss = LinearGradient(
            0f, top0, 0f, top0 + pw * 0.55f,
            Color.argb(120, 255, 255, 255), Color.argb(0, 255, 255, 255), Shader.TileMode.CLAMP
        )
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (anim != null) return
        val a = ValueAnimator.ofFloat(0f, 1f)
        a.duration = 2600
        a.repeatCount = ValueAnimator.INFINITE
        a.interpolator = LinearInterpolator()
        a.addUpdateListener {
            t = it.animatedValue as Float
            rotationY = (sin(t * 2f * PI) * 14.0).toFloat()
            invalidate()
        }
        a.start()
        anim = a
    }

    override fun onDetachedFromWindow() {
        anim?.cancel()
        anim = null
        rotationY = 0f
        super.onDetachedFromWindow()
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val s = min(w, h)
        if (s <= 0f) return
        val pw = s * 0.72f
        val left = (w - pw) / 2f
        val top0 = s * 0.05f
        val depth = s * 0.07f
        val rad = pw * 0.26f
        val ph = (t * 2f * PI).toFloat()
        val bob = sin(ph) * s * 0.022f

        // soft shadow on the ground, smaller while the tile floats higher
        val sc = 1f + bob / s * 3f
        for (i in 2 downTo 0) {
            p.style = Paint.Style.FILL
            p.shader = null
            p.color = Color.argb(34, 0, 0, 0)
            val sw = pw * 0.82f * sc + i * s * 0.05f
            val sh = s * 0.07f * sc + i * s * 0.02f
            val cy = top0 + pw + depth + s * 0.075f
            rf.set(w / 2f - sw / 2f, cy - sh / 2f, w / 2f + sw / 2f, cy + sh / 2f)
            c.drawOval(rf, p)
        }

        c.save()
        c.translate(0f, bob)
        // the thick side of the tile
        p.style = Paint.Style.FILL
        p.color = depthColor()
        val steps = max(3, (depth / d).toInt())
        for (i in steps downTo 1) {
            val off = depth * i / steps
            rf.set(left, top0 + off, left + pw, top0 + off + pw)
            c.drawRoundRect(rf, rad, rad, p)
        }
        // the face
        rf.set(left, top0, left + pw, top0 + pw)
        p.shader = face
        c.drawRoundRect(rf, rad, rad, p)
        // the shine
        rf.set(left, top0, left + pw, top0 + pw * 0.55f)
        p.shader = gloss
        c.drawRoundRect(rf, rad, rad, p)
        p.shader = null
        // the lit edge
        p.style = Paint.Style.STROKE
        p.strokeWidth = d * 1.4f
        p.color = Color.argb(120, 255, 255, 255)
        rf.set(left + d * 0.7f, top0 + d * 0.7f, left + pw - d * 0.7f, top0 + pw - d * 0.7f)
        c.drawRoundRect(rf, rad, rad, p)

        val cx = left + pw / 2f
        val cy = top0 + pw / 2f
        // the symbol: first its shadow, then the white symbol
        c.save()
        c.translate(0f, depth * 0.45f)
        glyph(c, cx, cy, pw, Color.argb(85, 0, 0, 0), ph)
        c.restore()
        glyph(c, cx, cy, pw, Color.WHITE, ph)
        c.restore()
    }

    private fun glyph(c: Canvas, cx: Float, cy: Float, pw: Float, color: Int, ph: Float) {
        p.shader = null
        p.strokeCap = Paint.Cap.ROUND
        p.strokeJoin = Paint.Join.ROUND
        when (kind) {
            Kind.OFFLINE -> {
                val wy = cy + pw * 0.16f
                p.style = Paint.Style.STROKE
                p.strokeWidth = pw * 0.075f
                val x = t * 3f
                for (i in 0..2) {
                    val r = pw * (0.13f + 0.115f * i)
                    val a = 0.3f + 0.7f * max(0f, 1f - abs(x - (i + 0.5f)))
                    p.color = mvAlpha(color, a)
                    rf.set(cx - r, wy - r, cx + r, wy + r)
                    c.drawArc(rf, 225f, 90f, false, p)
                }
                p.color = color
                p.style = Paint.Style.FILL
                c.drawCircle(cx, wy, pw * 0.045f, p)
                p.style = Paint.Style.STROKE
                p.strokeWidth = pw * 0.09f
                c.drawLine(cx - pw * 0.27f, cy - pw * 0.25f, cx + pw * 0.27f, cy + pw * 0.29f, p)
            }
            Kind.ONLINE -> {
                p.style = Paint.Style.STROKE
                p.strokeWidth = pw * 0.115f
                p.color = color
                tri.reset()
                tri.moveTo(cx - pw * 0.2f, cy + pw * 0.02f)
                tri.lineTo(cx - pw * 0.05f, cy + pw * 0.17f)
                tri.lineTo(cx + pw * 0.22f, cy - pw * 0.14f)
                c.drawPath(tri, p)
            }
            Kind.WARN -> {
                p.style = Paint.Style.STROKE
                p.strokeWidth = pw * 0.125f
                p.color = color
                c.drawLine(cx, cy - pw * 0.23f, cx, cy + pw * 0.05f, p)
                p.style = Paint.Style.FILL
                c.drawCircle(cx, cy + pw * 0.21f, pw * 0.07f, p)
            }
            Kind.PLAY -> {
                p.style = Paint.Style.STROKE
                p.strokeWidth = pw * 0.07f
                p.color = color
                c.drawCircle(cx, cy, pw * 0.27f, p)
                p.style = Paint.Style.FILL
                tri.reset()
                tri.moveTo(cx - pw * 0.07f, cy - pw * 0.14f)
                tri.lineTo(cx - pw * 0.07f, cy + pw * 0.14f)
                tri.lineTo(cx + pw * 0.15f, cy)
                tri.close()
                c.drawPath(tri, p)
            }
        }
    }
}

/** A 3D heart. Liked: glossy red with a pop and a little burst. Not liked: a glass heart outline. */
class Heart3D(ctx: Context) : View(ctx) {
    private val d = ctx.resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val heart = Path()
    private val rf = RectF()
    private var face: LinearGradient? = null
    private var pop = 1f
    private var burst = 1f
    private var popAnim: ValueAnimator? = null
    private var burstAnim: ValueAnimator? = null

    var liked: Boolean = false
        private set

    fun setLiked(v: Boolean, animate: Boolean) {
        val was = liked
        liked = v
        if (animate && v && !was) {
            popAnim?.cancel()
            val a = ValueAnimator.ofFloat(0.6f, 1f)
            a.duration = 480
            a.interpolator = OvershootInterpolator(3.2f)
            a.addUpdateListener {
                pop = it.animatedValue as Float
                invalidate()
            }
            a.start()
            popAnim = a
            burstAnim?.cancel()
            val b = ValueAnimator.ofFloat(0f, 1f)
            b.duration = 560
            b.addUpdateListener {
                burst = it.animatedValue as Float
                invalidate()
            }
            b.start()
            burstAnim = b
        } else if (animate && !v && was) {
            popAnim?.cancel()
            val a = ValueAnimator.ofFloat(1.2f, 1f)
            a.duration = 220
            a.addUpdateListener {
                pop = it.animatedValue as Float
                invalidate()
            }
            a.start()
            popAnim = a
        } else {
            pop = 1f
            burst = 1f
        }
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        val s = min(w, h).toFloat()
        val cx = w / 2f
        val cy = h / 2f + s * 0.03f
        heart.reset()
        heart.moveTo(cx, cy + s * 0.34f)
        heart.cubicTo(cx - s * 0.66f, cy + s * 0.08f, cx - s * 0.58f, cy - s * 0.46f, cx, cy - s * 0.15f)
        heart.cubicTo(cx + s * 0.58f, cy - s * 0.46f, cx + s * 0.66f, cy + s * 0.08f, cx, cy + s * 0.34f)
        heart.close()
        face = LinearGradient(
            0f, cy - s * 0.4f, 0f, cy + s * 0.36f,
            Color.parseColor("#FF9DB1"), Color.parseColor("#E11D48"), Shader.TileMode.CLAMP
        )
    }

    override fun onDetachedFromWindow() {
        popAnim?.cancel()
        burstAnim?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val s = min(w, h)
        if (s <= 0f) return
        val cx = w / 2f
        val cy = h / 2f
        c.save()
        c.scale(pop, pop, cx, cy)
        // thick side
        p.style = Paint.Style.FILL
        p.shader = null
        val depth = s * 0.075f
        p.color = if (liked) Color.parseColor("#9F1239") else Color.argb(70, 0, 0, 0)
        val steps = max(3, (depth / d).toInt())
        for (i in steps downTo 1) {
            c.save()
            c.translate(0f, depth * i / steps)
            c.drawPath(heart, p)
            c.restore()
        }
        // face
        if (liked) {
            p.shader = face
            c.drawPath(heart, p)
            p.shader = null
        } else {
            p.color = Color.argb(40, 255, 255, 255)
            c.drawPath(heart, p)
        }
        p.style = Paint.Style.STROKE
        p.strokeWidth = s * 0.055f
        p.strokeJoin = Paint.Join.ROUND
        p.color = if (liked) Color.argb(110, 255, 255, 255) else Color.argb(210, 255, 255, 255)
        c.drawPath(heart, p)
        // shine
        p.style = Paint.Style.FILL
        p.color = Color.argb(if (liked) 150 else 90, 255, 255, 255)
        rf.set(cx - s * 0.36f, cy - s * 0.27f, cx - s * 0.12f, cy - s * 0.12f)
        c.save()
        c.rotate(-32f, rf.centerX(), rf.centerY())
        c.drawOval(rf, p)
        c.restore()
        c.restore()
        // little burst when it becomes liked
        if (burst < 1f) {
            for (i in 0 until 8) {
                val ang = (i * 45f) * (PI / 180.0)
                val r = s * (0.38f + 0.34f * burst)
                p.color = if (i % 2 == 0) Color.argb(((1f - burst) * 255).toInt(), 255, 112, 140)
                else Color.argb(((1f - burst) * 255).toInt(), 255, 200, 61)
                val rr = s * 0.045f * (1f - burst * 0.5f)
                c.drawCircle(cx + (Math.cos(ang) * r).toFloat(), cy + (Math.sin(ang) * r).toFloat(), rr, p)
            }
        }
    }
}

/** A soft shadow under a card. The card face sits above it and leaves [depth] free at the bottom. */
fun mvDrawCardEdge(c: Canvas, p: Paint, rf: RectF, width: Int, height: Int, depth: Float, rad: Float, d: Float) {
    val fh = height - depth
    if (width <= 0 || fh <= 0f) return
    p.style = Paint.Style.FILL
    p.shader = null
    for (i in 3 downTo 1) {
        p.color = Color.argb(26, 0, 0, 0)
        val grow = (3 - i) * d * 0.6f
        rf.set(d * i * 0.5f + grow, fh * 0.5f + depth * 0.3f + grow, width - d * i * 0.5f - grow, height.toFloat() - grow * 0.2f)
        c.drawRoundRect(rf, rad, rad, p)
    }
}

/** The poster picture on the movie page: a clean rounded card with a soft shadow. */
class PosterPic(ctx: Context) : FrameLayout(ctx) {
    private val d = ctx.resources.displayMetrics.density
    private val depth = 6f * d
    private val rad = 14f * d
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rf = RectF()
    val image = ImageView(ctx)

    init {
        setWillNotDraw(false)
        clipChildren = false
        clipToPadding = false
        val face = FrameLayout(ctx)
        face.background = mvRound(Pal.TILE, rad, Pal.STROKE, d.toInt().coerceAtLeast(1))
        face.clipToOutline = true
        face.outlineProvider = ViewOutlineProvider.BACKGROUND
        val flp = LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        flp.setMargins(0, 0, 0, depth.toInt())
        addView(face, flp)
        // film icon shows behind the poster while it loads or when a movie has no poster
        val ph = ImageView(ctx)
        ph.setImageResource(R.drawable.ic_movie)
        ph.setColorFilter(Color.argb(110, 165, 155, 201))
        face.addView(ph, LayoutParams((40 * d).toInt(), (40 * d).toInt(), Gravity.CENTER))
        image.scaleType = ImageView.ScaleType.CENTER_CROP
        face.addView(image, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val shine = View(ctx)
        val sg = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(Color.argb(85, 255, 255, 255), Color.argb(0, 255, 255, 255), Color.argb(0, 255, 255, 255))
        )
        sg.cornerRadius = rad
        shine.background = sg
        face.addView(shine, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val w = MeasureSpec.getSize(widthSpec)
        super.onMeasure(
            MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec((w * 1.5f + depth).toInt(), MeasureSpec.EXACTLY)
        )
    }

    override fun onDraw(c: Canvas) {
        mvDrawCardEdge(c, p, rf, width, height, depth, rad, d)
    }
}

/**
 * Frosted glass like Apple's: it shows a blurred copy of the picture behind the button, a white tint,
 * a soft light from the top and a thin bright edge. With no picture it is a frosted tint over the page.
 * Use it as the background of a view that sits in the same parent as [src].
 */
class GlassDrawable(private val host: View, private val src: ImageView?, private val corner: Float) : Drawable() {
    private val d = host.resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bp = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val path = Path()
    private val rf = RectF()
    private val mat = Matrix()
    private var blurSrc: Bitmap? = null
    private var blurred: Bitmap? = null
    private var sheen: LinearGradient? = null
    private var sheenH = -1f

    /** A tiny copy of the picture; drawn large with filtering it looks blurred. Made once per picture. */
    private fun blur(): Bitmap? {
        val b = (src?.drawable as? BitmapDrawable)?.bitmap ?: return null
        if (b !== blurSrc) {
            blurSrc = b
            blurred = try {
                val w1 = max(8, b.width / 20)
                val h1 = max(8, b.height / 20)
                val s1 = Bitmap.createScaledBitmap(b, w1, h1, true)
                Bitmap.createScaledBitmap(s1, max(4, w1 / 2), max(4, h1 / 2), true)
            } catch (e: Exception) {
                null
            }
        }
        return blurred
    }

    override fun draw(c: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        rf.set(b)
        val r = min(corner, min(rf.width(), rf.height()) / 2f)
        path.reset()
        path.addRoundRect(rf, r, r, Path.Direction.CW)
        c.save()
        c.clipPath(path)

        val bl = blur()
        val s = src
        p.style = Paint.Style.FILL
        p.shader = null
        if (s != null && bl != null && s.width > 0 && s.height > 0) {
            val vw = s.width.toFloat()
            val vh = s.height.toFloat()
            val sc = max(vw / bl.width, vh / bl.height)
            mat.reset()
            mat.setScale(sc, sc)
            mat.postTranslate((vw - bl.width * sc) / 2f - (host.x - s.x), (vh - bl.height * sc) / 2f - (host.y - s.y))
            c.drawBitmap(bl, mat, bp)
            p.color = Color.argb(50, 0, 0, 0)
            c.drawRect(rf, p)
            p.color = Color.argb(44, 255, 255, 255)
            c.drawRect(rf, p)
        } else {
            p.color = Color.argb(30, 255, 255, 255)
            c.drawRect(rf, p)
        }
        if (sheen == null || sheenH != rf.height()) {
            sheenH = rf.height()
            sheen = LinearGradient(
                0f, rf.top, 0f, rf.bottom,
                Color.argb(80, 255, 255, 255), Color.argb(6, 255, 255, 255), Shader.TileMode.CLAMP
            )
        }
        p.shader = sheen
        c.drawRect(rf, p)
        p.shader = null
        c.restore()

        p.style = Paint.Style.STROKE
        p.strokeWidth = d * 1.1f
        p.color = Color.argb(115, 255, 255, 255)
        rf.inset(d * 0.55f, d * 0.55f)
        path.reset()
        path.addRoundRect(rf, max(0f, r - d * 0.55f), max(0f, r - d * 0.55f), Path.Direction.CW)
        c.drawPath(path, p)
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/** A poster in the movie grid: a clean rounded card with the picture, title, year, a rating badge and a heart. */
class PosterCell(ctx: Context) : FrameLayout(ctx) {
    private val d = ctx.resources.displayMetrics.density
    private val depth = 5f * d
    private val rad = 14f * d
    private val face = FrameLayout(ctx)
    private val img = ImageView(ctx)
    private val title = TextView(ctx)
    private val sub = TextView(ctx)
    private val rating = TextView(ctx)
    private val heart = Heart3D(ctx)
    private val holder = ImageView(ctx)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rf = RectF()

    init {
        setWillNotDraw(false)
        clipChildren = false
        clipToPadding = false

        face.background = mvRound(Pal.TILE, rad, Pal.STROKE, d.toInt().coerceAtLeast(1))
        face.clipToOutline = true
        face.outlineProvider = ViewOutlineProvider.BACKGROUND
        val flp = LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        flp.setMargins(0, 0, 0, depth.toInt())
        addView(face, flp)

        // shown only while a movie has no poster
        holder.setImageResource(R.drawable.ic_movie)
        holder.setColorFilter(Color.argb(110, 165, 155, 201))
        holder.scaleType = ImageView.ScaleType.FIT_CENTER
        face.addView(holder, LayoutParams((38 * d).toInt(), (38 * d).toInt(), Gravity.CENTER))

        img.scaleType = ImageView.ScaleType.CENTER_CROP
        face.addView(img, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        val scrim = View(ctx)
        scrim.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.TRANSPARENT, Color.argb(120, 8, 5, 20), Color.argb(240, 8, 5, 20))
        )
        face.addView(scrim, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (90 * d).toInt(), Gravity.BOTTOM))

        val texts = LinearLayout(ctx)
        texts.orientation = LinearLayout.VERTICAL
        texts.setPadding((9 * d).toInt(), 0, (9 * d).toInt(), (8 * d).toInt())
        title.setTextColor(Color.WHITE)
        title.textSize = 12.5f
        title.typeface = Typeface.DEFAULT_BOLD
        title.maxLines = 2
        title.ellipsize = android.text.TextUtils.TruncateAt.END
        texts.addView(title, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        sub.setTextColor(Color.parseColor("#B8B0D8"))
        sub.textSize = 10.5f
        sub.maxLines = 1
        texts.addView(sub, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).also { it.topMargin = (1 * d).toInt() })
        face.addView(texts, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))

        rating.setTextColor(MV_GOLD)
        rating.textSize = 10.5f
        rating.typeface = Typeface.DEFAULT_BOLD
        rating.setPadding((7 * d).toInt(), (3 * d).toInt(), (7 * d).toInt(), (3 * d).toInt())
        rating.background = mvRound(Color.argb(185, 8, 5, 20), 10f * d)
        val rlp = LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END)
        rlp.setMargins(0, (6 * d).toInt(), (6 * d).toInt(), 0)
        face.addView(rating, rlp)

        heart.setLiked(true, false)
        val hlp = LayoutParams((28 * d).toInt(), (28 * d).toInt(), Gravity.TOP or Gravity.START)
        hlp.setMargins((4 * d).toInt(), (4 * d).toInt(), 0, 0)
        face.addView(heart, hlp)
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val w = MeasureSpec.getSize(widthSpec)
        super.onMeasure(
            MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec((w * 1.5f + depth).toInt(), MeasureSpec.EXACTLY)
        )
    }

    override fun onDraw(c: Canvas) {
        mvDrawCardEdge(c, p, rf, width, height, depth, rad, d)
    }

    override fun setPressed(pressed: Boolean) {
        super.setPressed(pressed)
        animate().cancel()
        if (pressed) {
            animate().scaleX(0.95f).scaleY(0.95f).setDuration(110).start()
        } else {
            animate().scaleX(1f).scaleY(1f).setDuration(260)
                .setInterpolator(OvershootInterpolator(2.2f)).start()
        }
    }

    private var boundId = -1

    /** Slides the poster up and fades it in (used the first time a poster appears in the list). */
    fun enter(delayMs: Long) {
        face.animate().cancel()
        face.alpha = 0f
        face.translationY = 18f * d
        face.animate().alpha(1f).translationY(0f).setStartDelay(delayMs).setDuration(320)
            .setInterpolator(android.view.animation.DecelerateInterpolator()).start()
    }

    fun bind(m: Movie, saved: Boolean) {
        animate().cancel()
        scaleX = 1f
        scaleY = 1f
        if (boundId != m.id) {
            // a reused view gets a clean start; the same movie again keeps a running entrance
            boundId = m.id
            face.animate().cancel()
            face.alpha = 1f
            face.translationY = 0f
        }
        title.text = m.title
        sub.text = m.year
        sub.visibility = if (m.year.isEmpty()) View.GONE else View.VISIBLE
        rating.visibility = if (m.rating > 0.0) View.VISIBLE else View.GONE
        rating.text = "\u2605 " + String.format(java.util.Locale.US, "%.1f", m.rating)
        heart.visibility = if (saved) View.VISIBLE else View.GONE
        val url = Tmdb.img("w342", m.poster)
        holder.visibility = if (url == null) View.VISIBLE else View.GONE
        MovieImages.load(context, url, img)
    }
}

/** A glass card at the bottom of the screen. It stays while there is no internet and turns green when it is back. */
class NetBanner(ctx: Context, private val onRetry: () -> Unit) : LinearLayout(ctx) {
    private val d = ctx.resources.displayMetrics.density
    private val icon = Icon3D(ctx)
    private val title = TextView(ctx)
    private val sub = TextView(ctx)
    private val retry = TextView(ctx)
    private val handler = Handler(Looper.getMainLooper())
    private var state = 0 // 0 hidden, 1 offline, 2 back online
    private val hideRun = Runnable { hide() }

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding((8 * d).toInt(), (6 * d).toInt(), (12 * d).toInt(), (6 * d).toInt())
        elevation = 14f * d
        visibility = View.GONE
        isClickable = true

        addView(icon, LayoutParams((60 * d).toInt(), (60 * d).toInt()))

        val col = LinearLayout(ctx)
        col.orientation = VERTICAL
        col.setPadding((6 * d).toInt(), 0, (8 * d).toInt(), 0)
        title.setTextColor(Color.WHITE)
        title.textSize = 14.5f
        title.typeface = Typeface.DEFAULT_BOLD
        sub.setTextColor(Color.parseColor("#CFC6E6"))
        sub.textSize = 11.5f
        col.addView(title)
        col.addView(sub)
        addView(col, LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        retry.text = "Retry"
        retry.setTextColor(Color.WHITE)
        retry.textSize = 12.5f
        retry.typeface = Typeface.DEFAULT_BOLD
        retry.setPadding((14 * d).toInt(), (8 * d).toInt(), (14 * d).toInt(), (8 * d).toInt())
        retry.background = mvRound(Color.argb(70, 255, 255, 255), 18f * d)
        retry.setOnClickListener { onRetry() }
        addView(retry, LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    val isOffline: Boolean get() = state == 1

    fun offline(t: String, s: String) {
        handler.removeCallbacks(hideRun)
        state = 1
        title.text = t
        sub.text = s
        icon.kind = Icon3D.Kind.OFFLINE
        background = mvRound(Color.argb(248, 30, 14, 40), 26f * d, Color.argb(210, 255, 92, 122), (1.5f * d).toInt())
        retry.visibility = View.VISIBLE
        show()
    }

    /** Only does something while the offline card is showing. */
    fun online() {
        if (state != 1) return
        state = 2
        title.text = "Back online"
        sub.text = "Refreshing your movies\u2026"
        icon.kind = Icon3D.Kind.ONLINE
        background = mvRound(Color.argb(248, 10, 36, 28), 26f * d, Color.argb(210, 74, 222, 128), (1.5f * d).toInt())
        retry.visibility = View.GONE
        handler.removeCallbacks(hideRun)
        handler.postDelayed(hideRun, 2000)
    }

    fun hide() {
        handler.removeCallbacks(hideRun)
        state = 0
        if (visibility != View.VISIBLE) return
        animate().cancel()
        animate().alpha(0f).translationY(28f * d).setDuration(220).withEndAction {
            if (state == 0) visibility = View.GONE
        }.start()
    }

    private fun show() {
        animate().cancel()
        if (visibility == View.VISIBLE && alpha == 1f && translationY == 0f) return
        visibility = View.VISIBLE
        alpha = 0f
        translationY = 40f * d
        animate().alpha(1f).translationY(0f).setDuration(420).setInterpolator(OvershootInterpolator(1.2f)).start()
    }

    override fun onDetachedFromWindow() {
        handler.removeCallbacks(hideRun)
        super.onDetachedFromWindow()
    }
}

/** Big centred message used for "offline", "nothing found" and "something went wrong", with a 3D icon. */
class StateView(ctx: Context, private val onRetry: () -> Unit) : LinearLayout(ctx) {
    enum class Kind { OFFLINE, EMPTY, ERROR }

    private val d = ctx.resources.displayMetrics.density
    private val icon = Icon3D(ctx)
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

        addView(icon, LayoutParams((150 * d).toInt(), (150 * d).toInt()))

        title.setTextColor(Color.WHITE)
        title.textSize = 19f
        title.typeface = Typeface.DEFAULT_BOLD
        title.gravity = Gravity.CENTER
        val tlp = LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        tlp.topMargin = (8 * d).toInt()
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
        icon.kind = when (k) {
            Kind.OFFLINE -> Icon3D.Kind.OFFLINE
            Kind.EMPTY -> Icon3D.Kind.PLAY
            Kind.ERROR -> Icon3D.Kind.WARN
        }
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

/** A placeholder block with a soft light that sweeps across it while something loads. */
class ShimmerView(ctx: Context, private val cornerPx: Float, private val ratio: Float = 0f) : View(ctx) {
    private val base = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sheen = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rf = RectF()
    private val mat = Matrix()
    private var shader: LinearGradient? = null
    private var band = 0f
    private var phase = 0f
    private var anim: ValueAnimator? = null

    init {
        base.color = Pal.TILE
    }

    override fun onMeasure(w: Int, h: Int) {
        if (ratio > 0f) {
            val ww = MeasureSpec.getSize(w)
            setMeasuredDimension(ww, (ww * ratio).toInt())
        } else {
            super.onMeasure(w, h)
        }
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        band = w * 0.6f
        if (band <= 0f) return
        shader = LinearGradient(
            0f, 0f, band, 0f,
            intArrayOf(Color.argb(0, 255, 255, 255), Color.argb(38, 255, 255, 255), Color.argb(0, 255, 255, 255)),
            null, Shader.TileMode.CLAMP
        )
        sheen.shader = shader
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (anim != null) return
        val a = ValueAnimator.ofFloat(0f, 1f)
        a.duration = 1300
        a.repeatCount = ValueAnimator.INFINITE
        a.interpolator = LinearInterpolator()
        a.addUpdateListener {
            phase = it.animatedValue as Float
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
        rf.set(0f, 0f, w, h)
        c.drawRoundRect(rf, cornerPx, cornerPx, base)
        val sh = shader ?: return
        mat.reset()
        mat.setTranslate(-band + (w + band) * phase, 0f)
        sh.setLocalMatrix(mat)
        sheen.shader = sh
        c.drawRoundRect(rf, cornerPx, cornerPx, sheen)
    }
}

/** Placeholder posters with a shimmer while the first page loads. */
class Skeleton(ctx: Context, cols: Int, rows: Int) : LinearLayout(ctx) {
    init {
        orientation = VERTICAL
        val d = ctx.resources.displayMetrics.density
        for (r in 0 until rows) {
            val row = LinearLayout(ctx)
            row.orientation = HORIZONTAL
            for (c in 0 until cols) {
                val cell = ShimmerView(ctx, 14f * d, 1.5f)
                val lp = LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                lp.setMargins((4 * d).toInt(), (5 * d).toInt(), (4 * d).toInt(), (5 * d).toInt())
                row.addView(cell, lp)
            }
            addView(row, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
    }
}

/** A pill button with an icon and a label centred together. Filled = gradient, otherwise frosted glass. */
class ActionPill(ctx: Context, filled: Boolean) : LinearLayout(ctx) {
    private val d = ctx.resources.displayMetrics.density
    private val icon = ImageView(ctx)
    private val label = TextView(ctx)

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER
        setPadding((8 * d).toInt(), (12 * d).toInt(), (8 * d).toInt(), (12 * d).toInt())
        minimumHeight = (48 * d).toInt()
        if (filled) {
            background = GlossDrawable(16f * d, d, intArrayOf(Pal.CYAN, Pal.PURPLE))
            // a soft coloured glow under the main button
            outlineProvider = ViewOutlineProvider.BACKGROUND
            elevation = 7f * d
            if (Build.VERSION.SDK_INT >= 28) {
                outlineSpotShadowColor = Pal.PURPLE
                outlineAmbientShadowColor = Pal.CYAN
            }
        } else {
            background = GlossDrawable(16f * d, d)
        }
        addView(icon, LayoutParams((16 * d).toInt(), (16 * d).toInt()))
        label.setTextColor(Color.WHITE)
        label.textSize = 14f
        label.typeface = Typeface.DEFAULT_BOLD
        label.maxLines = 1
        label.letterSpacing = 0.02f
        label.setPadding((7 * d).toInt(), 0, 0, 0)
        addView(label, LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    override fun setPressed(pressed: Boolean) {
        super.setPressed(pressed)
        animate().cancel()
        if (pressed) {
            animate().scaleX(0.95f).scaleY(0.95f).setDuration(90).start()
        } else {
            animate().scaleX(1f).scaleY(1f).setDuration(240).setInterpolator(OvershootInterpolator(2.4f)).start()
        }
    }

    fun set(text: String, res: Int, tint: Int) {
        label.text = text
        icon.setImageResource(res)
        icon.setColorFilter(tint)
    }
}

/** A round score badge: a ring that fills up to the rating (green high, gold middle, red low) with the number inside. */
class RatingRing(ctx: Context, private val score: Double) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rf = RectF()
    private var prog = 0f
    private var anim: ValueAnimator? = null

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        anim?.cancel()
        val a = ValueAnimator.ofFloat(0f, 1f)
        a.duration = 800
        a.interpolator = android.view.animation.DecelerateInterpolator()
        a.addUpdateListener {
            prog = it.animatedValue as Float
            invalidate()
        }
        a.start()
        anim = a
    }

    override fun onDetachedFromWindow() {
        anim?.cancel()
        anim = null
        prog = 1f
        super.onDetachedFromWindow()
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val s = min(w, h)
        if (s <= 0f) return
        val stroke = s * 0.11f
        val cx = w / 2f
        val cy = h / 2f
        val r = (s - stroke) / 2f
        p.style = Paint.Style.FILL
        p.color = Color.argb(130, 8, 5, 20)
        c.drawCircle(cx, cy, r + stroke / 2f, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = stroke
        p.strokeCap = Paint.Cap.ROUND
        p.color = Color.argb(45, 255, 255, 255)
        rf.set(cx - r, cy - r, cx + r, cy + r)
        c.drawArc(rf, 0f, 360f, false, p)
        p.color = when {
            score >= 7.0 -> Color.parseColor("#4ADE80")
            score >= 5.5 -> MV_GOLD
            else -> MV_RED
        }
        c.drawArc(rf, -90f, 360f * (score / 10.0).toFloat().coerceIn(0f, 1f) * prog, false, p)
        p.style = Paint.Style.FILL
        p.color = Color.WHITE
        p.typeface = Typeface.DEFAULT_BOLD
        p.textAlign = Paint.Align.CENTER
        p.textSize = s * 0.33f
        c.drawText(String.format(java.util.Locale.US, "%.1f", score), cx, cy - (p.ascent() + p.descent()) / 2f, p)
        p.textAlign = Paint.Align.LEFT
    }
}

/**
 * A dark glossy tile like an iPhone settings icon: deep black gradient, a bright rim that fades away from the
 * top left, a soft shine on the upper half, a light that sweeps over it now and then, and a glow while pressed.
 * Give [colors] for a coloured button that keeps the same rim and shine.
 */
class GlossDrawable(private val corner: Float, private val d: Float, private val colors: IntArray? = null) : Drawable() {
    private val basePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val innerPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shinePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sweepPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pressPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rf = RectF()
    private val path = Path()
    private val mat = Matrix()
    private var sweepShader: LinearGradient? = null
    private var sweepW = 0f
    private var sweep = -1f
    private var press = 0f
    private var pressed = false
    private var r = 0f
    private var anim: ValueAnimator? = null
    private var pressAnim: ValueAnimator? = null

    init {
        rimPaint.style = Paint.Style.STROKE
        innerPaint.style = Paint.Style.STROKE
    }

    override fun onBoundsChange(b: Rect) {
        super.onBoundsChange(b)
        val w = b.width().toFloat()
        val h = b.height().toFloat()
        if (w <= 0f || h <= 0f) return
        r = min(corner, min(w, h) / 2f)
        val x0 = b.left.toFloat()
        val y0 = b.top.toFloat()
        val x1 = b.right.toFloat()
        val y1 = b.bottom.toFloat()
        basePaint.shader = if (colors != null) {
            LinearGradient(x0, y0, x1, y1, colors, null, Shader.TileMode.CLAMP)
        } else {
            LinearGradient(
                x0, y0, x1, y1,
                intArrayOf(Color.rgb(54, 54, 58), Color.rgb(21, 21, 23), Color.rgb(4, 4, 5)),
                floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
            )
        }
        rimPaint.strokeWidth = d * 1.4f
        rimPaint.shader = LinearGradient(
            x0, y0, x1, y1,
            intArrayOf(Color.argb(240, 255, 255, 255), Color.argb(80, 255, 255, 255), Color.argb(26, 255, 255, 255)),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
        )
        innerPaint.strokeWidth = d
        innerPaint.shader = LinearGradient(
            x0, y0, x1, y1,
            intArrayOf(Color.argb(70, 255, 255, 255), Color.argb(0, 255, 255, 255)), null, Shader.TileMode.CLAMP
        )
        shinePaint.shader = LinearGradient(
            0f, y0, 0f, y0 + h * 0.55f, Color.argb(54, 255, 255, 255), Color.argb(0, 255, 255, 255), Shader.TileMode.CLAMP
        )
        sweepW = w * 0.7f
        sweepShader = LinearGradient(
            0f, 0f, sweepW, 0f,
            intArrayOf(Color.argb(0, 255, 255, 255), Color.argb(80, 255, 255, 255), Color.argb(0, 255, 255, 255)),
            null, Shader.TileMode.CLAMP
        )
        sweepPaint.shader = sweepShader
    }

    override fun draw(c: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        rf.set(b)
        c.drawRoundRect(rf, r, r, basePaint)
        c.save()
        path.reset()
        path.addRoundRect(rf, r, r, Path.Direction.CW)
        c.clipPath(path)
        c.drawRect(rf.left, rf.top, rf.right, rf.top + rf.height() * 0.55f, shinePaint)
        val sh = sweepShader
        if (sweep in 0f..1f && sh != null) {
            mat.setTranslate(rf.left - sweepW + (rf.width() + sweepW) * sweep, 0f)
            sh.setLocalMatrix(mat)
            c.drawRect(rf, sweepPaint)
        }
        if (press > 0f) {
            pressPaint.color = Color.argb((50 * press).toInt().coerceIn(0, 255), 255, 255, 255)
            c.drawRect(rf, pressPaint)
        }
        c.restore()
        val h1 = rimPaint.strokeWidth / 2f
        rf.inset(h1, h1)
        c.drawRoundRect(rf, max(0f, r - h1), max(0f, r - h1), rimPaint)
        val gap = d * 1.2f
        rf.inset(gap, gap)
        c.drawRoundRect(rf, max(0f, r - h1 - gap), max(0f, r - h1 - gap), innerPaint)
    }

    override fun getOutline(outline: Outline) {
        outline.setRoundRect(bounds, r)
    }

    override fun isStateful(): Boolean = true

    override fun onStateChange(state: IntArray): Boolean {
        val p = state.contains(android.R.attr.state_pressed)
        if (p == pressed) return false
        pressed = p
        pressAnim?.cancel()
        val a = ValueAnimator.ofFloat(press, if (p) 1f else 0f)
        a.duration = if (p) 90L else 260L
        a.addUpdateListener {
            press = it.animatedValue as Float
            invalidateSelf()
        }
        a.start()
        pressAnim = a
        return true
    }

    override fun setVisible(visible: Boolean, restart: Boolean): Boolean {
        val changed = super.setVisible(visible, restart)
        if (visible) startAnim() else stopAnim()
        return changed
    }

    private fun startAnim() {
        if (anim != null) return
        val a = ValueAnimator.ofFloat(0f, 1f)
        a.duration = 4400
        a.repeatCount = ValueAnimator.INFINITE
        a.interpolator = LinearInterpolator()
        a.addUpdateListener {
            if (callback == null) {
                stopAnim()
                return@addUpdateListener
            }
            val t = it.animatedValue as Float
            // the light moves only in the first part of each round, then it rests
            val s = if (t < 0.2f) t / 0.2f else -1f
            if (s != sweep) {
                sweep = s
                invalidateSelf()
            }
        }
        a.start()
        // buttons side by side do not flash together
        a.currentPlayTime = (Math.random() * 4400.0).toLong()
        anim = a
    }

    private fun stopAnim() {
        anim?.cancel()
        anim = null
        pressAnim?.cancel()
        pressAnim = null
        sweep = -1f
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
