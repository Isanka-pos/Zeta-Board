package com.zeta.board

import android.content.Context
import android.graphics.*
import android.net.Uri
import kotlin.math.*

data class Slot(val uri: Uri, val zoom: Float = 1f, val px: Float = 0f, val py: Float = 0f)

/** gap, margin and radius are in thousandths of the collage side. */
data class Collage(
    val slots: List<Slot> = emptyList(), val layout: Int = 0,
    val gap: Int = 7, val margin: Int = 0, val radius: Int = 15
)

/** Layout, drawing and decoding. The screen preview and the saved file use the same code. */
object CollageEngine {
    const val MAX = 20

    private fun r(l: Int, t: Int, right: Int, b: Int, cols: Int = 3, rows: Int = 3) =
        RectF(l / cols.toFloat(), t / rows.toFloat(), right / cols.toFloat(), b / rows.toFloat())

    private val five: List<List<RectF>> by lazy {
        listOf(
            listOf(r(0, 0, 3, 4, 6, 6), r(3, 0, 6, 2, 6, 6), r(3, 2, 6, 4, 6, 6), r(0, 4, 3, 6, 6, 6), r(3, 4, 6, 6, 6, 6)),
            listOf(r(0, 0, 1, 2), r(1, 0, 3, 2), r(0, 2, 1, 3), r(1, 2, 2, 3), r(2, 2, 3, 3)),
            listOf(r(0, 0, 2, 1), r(2, 0, 3, 1), r(0, 1, 3, 2), r(0, 2, 1, 3), r(1, 2, 3, 3)),
            listOf(r(0, 0, 1, 2), r(0, 2, 1, 3), r(1, 0, 2, 3), r(2, 0, 3, 1), r(2, 1, 3, 3)),
            listOf(r(0, 0, 3, 1, 6), r(3, 0, 6, 1, 6), r(0, 1, 6, 2, 6), r(0, 2, 3, 3, 6), r(3, 2, 6, 3, 6)),
            listOf(r(0, 0, 1, 3, 3, 6), r(0, 3, 1, 6, 3, 6), r(1, 0, 2, 6, 3, 6), r(2, 0, 3, 3, 3, 6), r(2, 3, 3, 6, 3, 6)),
            listOf(r(0, 0, 2, 1), r(2, 0, 3, 2), r(0, 1, 1, 3), r(1, 1, 2, 2), r(1, 2, 3, 3)),
            listOf(r(0, 0, 4, 2, 4), r(0, 2, 1, 3, 4), r(1, 2, 2, 3, 4), r(2, 2, 3, 3, 4), r(3, 2, 4, 3, 4))
        )
    }

    private fun rows(counts: List<Int>): List<RectF> {
        val out = ArrayList<RectF>()
        counts.forEachIndexed { r, n ->
            for (i in 0 until n) out.add(RectF(i / n.toFloat(), r / counts.size.toFloat(), (i + 1) / n.toFloat(), (r + 1) / counts.size.toFloat()))
        }
        return out
    }

    private fun split(n: Int, r: Int) = List(r) { n / r + if (it < n % r) 1 else 0 }

    private fun turned(l: List<RectF>) = l.map { RectF(it.top, it.left, it.bottom, it.right) }

    private fun flipped(l: List<RectF>) = l.map { RectF(it.left, 1 - it.bottom, it.right, 1 - it.top) }

    private fun hero(n: Int, share: Float): List<RectF> {
        val rest = n - 1
        val below = rows(split(rest, if (rest > 5) 2 else 1))
        return listOf(RectF(0f, 0f, 1f, share)) + below.map { RectF(it.left, share + it.top * (1 - share), it.right, share + it.bottom * (1 - share)) }
    }

    fun layouts(n: Int): List<List<RectF>> {
        if (n < 2) return listOf(rows(listOf(1)))
        val root = max(1, sqrt(n.toFloat()).roundToInt())
        val out = ArrayList<List<RectF>>()
        if (n == 5) out.addAll(five)
        for (count in listOf(root, root + 1, root - 1)) {
            if (count < 1 || count > n) continue
            val even = split(n, count)
            for (shape in listOf(even, even.reversed())) {
                val g = rows(shape)
                out.add(g)
                out.add(turned(g))
            }
        }
        if (n > 2) for (share in listOf(0.667f, 0.5f)) {
            val h = hero(n, share)
            out.add(h)
            out.add(turned(h))
            out.add(flipped(h))
            out.add(turned(flipped(h)))
        }
        return out.distinct()
    }

    fun cells(s: Collage, side: Float): List<RectF> {
        if (s.slots.isEmpty()) return emptyList()
        val half = s.gap * side / 2000f
        val pad = s.margin * side / 1000f + half
        val inner = side - 2 * pad
        val all = layouts(s.slots.size)
        return all[s.layout % all.size].map {
            RectF(pad + it.left * inner + half, pad + it.top * inner + half, pad + it.right * inner - half, pad + it.bottom * inner - half)
        }
    }

    /** How far the photo sticks out of its cell on each side pair, in pixels. */
    fun spare(slot: Slot, cell: RectF, bmp: Bitmap): PointF {
        val scale = max(cell.width() / bmp.width, cell.height() / bmp.height) * slot.zoom
        return PointF(bmp.width * scale - cell.width(), bmp.height * scale - cell.height())
    }

    fun photo(canvas: Canvas, s: Collage, slot: Slot, cell: RectF, bmp: Bitmap, side: Float) {
        val spare = spare(slot, cell, bmp)
        val x = cell.left - spare.x / 2 + slot.px * spare.x / 2
        val y = cell.top - spare.y / 2 + slot.py * spare.y / 2
        val radius = s.radius * side / 1000f
        val path = Path().apply { addRoundRect(cell, radius, radius, Path.Direction.CW) }
        canvas.save()
        canvas.clipPath(path)
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(bmp, null, RectF(x, y, x + cell.width() + spare.x, y + cell.height() + spare.y), p)
        canvas.restore()
    }

    fun decode(c: Context, uri: Uri, side: Int): Bitmap? = try {
        ImageDecoderCompat.load(c, uri, side)
    } catch (e: Exception) {
        android.util.Log.w("Collage", "decode failed", e)
        null
    } catch (e: OutOfMemoryError) {
        android.util.Log.w("Collage", "out of memory", e)
        null
    }
}

/** Decodes a photo upright and no larger than needed. */
object ImageDecoderCompat {
    fun load(c: Context, uri: Uri, side: Int): Bitmap? {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        c.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, size) }
        val opt = BitmapFactory.Options().apply { inSampleSize = 1 }
        // stay at or above the wanted size so the saved collage is sharp
        while (max(size.outWidth, size.outHeight) / (opt.inSampleSize * 2) >= side) opt.inSampleSize *= 2
        val bmp = c.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opt) } ?: return null
        val turn = c.contentResolver.openInputStream(uri)?.use {
            when (android.media.ExifInterface(it).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1)) {
                6 -> 90f
                3 -> 180f
                8 -> 270f
                else -> 0f
            }
        } ?: 0f
        return if (turn == 0f) bmp else Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(turn) }, true)
    }
}
