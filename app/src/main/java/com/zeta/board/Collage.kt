package com.zeta.board

import android.content.Context
import android.graphics.*
import android.net.Uri
import kotlin.math.*

data class Slot(val uri: Uri, val zoom: Float = 1f, val px: Float = 0f, val py: Float = 0f)

data class Collage(
    val slots: List<Slot> = emptyList(), val layout: Int = 0, val ratio: Int = 0,
    val gap: Int = 12, val radius: Int = 16, val back: Int = 0, val effect: Int = 0
)

/** Layout, drawing and decoding. The screen preview and the saved file use the same code. */
object CollageEngine {
    val ratioNames = listOf("1:1", "4:5", "9:16", "16:9")
    val ratios = listOf(1f, 0.8f, 9f / 16f, 16f / 9f)
    val backs = listOf(
        intArrayOf(-1, -1), intArrayOf(Color.BLACK, Color.BLACK), intArrayOf(0, 0),
        intArrayOf(0xFF06B6D4.toInt(), 0xFF6366F1.toInt()), intArrayOf(0xFFEC4899.toInt(), 0xFFF97316.toInt()),
        intArrayOf(0xFF10B981.toInt(), 0xFF0F766E.toInt()), intArrayOf(0xFFA855F7.toInt(), 0xFF1E1B4B.toInt())
    )
    val effectNames = listOf("Original", "Bright", "Contrast", "Vivid", "Warm", "B&W", "Sepia")

    private fun rows(counts: List<Int>): List<RectF> {
        val out = ArrayList<RectF>()
        counts.forEachIndexed { r, n ->
            for (i in 0 until n) out.add(RectF(i / n.toFloat(), r / counts.size.toFloat(), (i + 1) / n.toFloat(), (r + 1) / counts.size.toFloat()))
        }
        return out
    }

    private fun split(n: Int, r: Int) = List(r) { n / r + if (it < n % r) 1 else 0 }

    private fun turned(l: List<RectF>) = l.map { RectF(it.top, it.left, it.bottom, it.right) }

    private fun hero(n: Int, share: Float): List<RectF> {
        val rest = n - 1
        val below = rows(split(rest, if (rest > 4) 2 else 1))
        return listOf(RectF(0f, 0f, 1f, share)) + below.map { RectF(it.left, share + it.top * (1 - share), it.right, share + it.bottom * (1 - share)) }
    }

    fun layouts(n: Int): List<List<RectF>> {
        if (n < 2) return listOf(rows(listOf(1)))
        val r = max(1, sqrt(n.toFloat()).roundToInt())
        val grid = rows(split(n, r))
        val tall = rows(split(n, min(n, r + 1)))
        return listOf(grid, turned(grid), tall, turned(tall), hero(n, 0.6f), turned(hero(n, 0.6f)), hero(n, 0.45f)).distinct()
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

    fun cells(s: Collage, w: Float, h: Float): List<RectF> {
        val half = s.gap * min(w, h) / 1000f / 2f
        val all = layouts(s.slots.size)
        return all[s.layout % all.size].map {
            RectF(it.left * (w - 2 * half) + 2 * half, it.top * (h - 2 * half) + 2 * half, it.right * (w - 2 * half), it.bottom * (h - 2 * half))
        }
    }

    private fun matrix(effect: Int): ColorMatrix {
        fun scale(r: Float, g: Float, b: Float, add: Float) = ColorMatrix(floatArrayOf(r, 0f, 0f, 0f, add, 0f, g, 0f, 0f, add, 0f, 0f, b, 0f, add, 0f, 0f, 0f, 1f, 0f))
        return when (effect) {
            1 -> scale(1f, 1f, 1f, 30f)
            2 -> scale(1.25f, 1.25f, 1.25f, -32f)
            3 -> ColorMatrix().apply { setSaturation(1.5f) }
            4 -> scale(1.1f, 1.02f, 0.88f, 0f)
            5 -> ColorMatrix().apply { setSaturation(0f) }
            6 -> ColorMatrix().apply { setSaturation(0f); postConcat(scale(1.1f, 0.95f, 0.75f, 8f)) }
            else -> ColorMatrix()
        }
    }

    fun back(canvas: Canvas, s: Collage, w: Float, h: Float) {
        val c = backs[s.back]
        val p = Paint()
        p.shader = LinearGradient(0f, 0f, w, h, c[0], c[1], Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, p)
    }

    fun photo(canvas: Canvas, s: Collage, slot: Slot, cell: RectF, bmp: Bitmap, w: Float, h: Float) {
        val scale = max(cell.width() / bmp.width, cell.height() / bmp.height) * slot.zoom
        val bw = bmp.width * scale
        val bh = bmp.height * scale
        val x = cell.centerX() - bw / 2 + slot.px * (bw - cell.width()) / 2
        val y = cell.centerY() - bh / 2 + slot.py * (bh - cell.height()) / 2
        val radius = s.radius * min(w, h) / 1000f
        val path = Path().apply { addRoundRect(cell, radius, radius, Path.Direction.CW) }
        canvas.save()
        canvas.clipPath(path)
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        p.colorFilter = ColorMatrixColorFilter(matrix(s.effect))
        canvas.drawBitmap(bmp, null, RectF(x, y, x + bw, y + bh), p)
        canvas.restore()
    }
}

/** Decodes a photo upright and no larger than needed. */
object ImageDecoderCompat {
    fun load(c: Context, uri: Uri, side: Int): Bitmap? {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        c.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, size) }
        val opt = BitmapFactory.Options().apply { inSampleSize = 1 }
        while (max(size.outWidth, size.outHeight) / opt.inSampleSize > side) opt.inSampleSize *= 2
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
