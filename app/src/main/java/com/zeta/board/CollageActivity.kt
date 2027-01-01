package com.zeta.board

import android.app.Activity
import android.app.AlertDialog
import android.content.*
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.*
import android.widget.*
import androidx.core.content.FileProvider
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.*

class CollageActivity : Activity() {
    private var state = Collage()
    private val undo = ArrayList<Collage>()
    private val redo = ArrayList<Collage>()
    private val bitmaps = HashMap<Uri, Bitmap>()
    private val worker = Executors.newSingleThreadExecutor()
    private var selected = -1
    private var busy = false
    private lateinit var board: Board
    private lateinit var hint: TextView
    private lateinit var layoutRow: LinearLayout
    private lateinit var gapBar: SeekBar
    private lateinit var radiusBar: SeekBar

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun shade(a: Int, b: Int) = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(a, b)).apply { cornerRadius = dp(18).toFloat() }

    private fun chip(text: String, a: Long = 0xFF312E81, b: Long = 0xFF4C1D95, tap: () -> Unit) = TextView(this).apply {
        this.text = text
        textSize = 13f
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        setPadding(dp(16), dp(11), dp(16), dp(11))
        background = shade(a.toInt(), b.toInt())
        setOnClickListener { if (!busy) tap() }
    }

    private fun strip(parent: LinearLayout, views: List<View>): LinearLayout {
        val row = LinearLayout(this)
        views.forEach { row.addView(it, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(8) }) }
        parent.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(row) },
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        return row
    }

    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved)
        val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(12), dp(14), dp(12)) }
        page.addView(TextView(this).apply {
            text = "Photo Collage Studio"
            textSize = 21f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
        })
        hint = TextView(this).apply { textSize = 12f; setTextColor(Pal.MUTED) }
        page.addView(hint)
        board = Board(this)
        page.addView(board, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(8) })

        val tools = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        strip(tools, listOf(
            chip("Add photos", 0xFF0891B2, 0xFF10B981) { pick(1) },
            chip("Replace") { if (selected < 0) toast("Tap a photo first") else pick(2) },
            chip("Remove") { remove() },
            chip("Undo") { step(undo, redo) },
            chip("Redo") { step(redo, undo) },
            chip("Reset") { change(state.copy(slots = state.slots.map { Slot(it.uri) }, effect = 0)) },
            chip("Save", 0xFFDB2777, 0xFFF97316) { export(false) },
            chip("Share", 0xFFDB2777, 0xFFF97316) { export(true) }
        ))
        layoutRow = strip(tools, emptyList())
        strip(tools, CollageEngine.ratioNames.mapIndexed { i, n -> chip(n) { change(state.copy(ratio = i)) } })
        strip(tools, CollageEngine.backs.mapIndexed { i, c ->
            chip(if (c[0] == 0) "Clear" else "     ", c[0].toLong(), c[1].toLong()) { change(state.copy(back = i)) }
        })
        strip(tools, CollageEngine.effectNames.mapIndexed { i, n -> chip(n) { change(state.copy(effect = i)) } })
        gapBar = slider(tools, "Spacing", 60) { state.copy(gap = it) }
        radiusBar = slider(tools, "Corners", 80) { state.copy(radius = it) }
        page.addView(ScrollView(this).apply { addView(tools) }, LinearLayout.LayoutParams(-1, dp(250)))

        val root = FrameLayout(this)
        root.fitsSystemWindows = true
        root.background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(Pal.BG, Pal.BG2))
        root.addView(page)
        setContentView(root)
        refresh()
    }

    private fun slider(parent: LinearLayout, name: String, top: Int, make: (Int) -> Collage): SeekBar {
        parent.addView(TextView(this).apply { text = name; setTextColor(Pal.MUTED); setPadding(0, dp(10), 0, 0) })
        val bar = SeekBar(this).apply { max = top }
        var before = state
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onStartTrackingTouch(s: SeekBar) { before = state }
            override fun onProgressChanged(s: SeekBar, value: Int, user: Boolean) {
                if (user) { state = make(value); board.invalidate() }
            }
            override fun onStopTrackingTouch(s: SeekBar) = remember(before)
        })
        parent.addView(bar)
        return bar
    }

    private fun remember(before: Collage) {
        if (before == state) return
        undo.add(before)
        if (undo.size > 30) undo.removeAt(0)
        redo.clear()
    }

    private fun change(next: Collage) {
        val before = state
        state = next
        remember(before)
        refresh()
    }

    private fun step(from: ArrayList<Collage>, to: ArrayList<Collage>) {
        if (from.isEmpty()) return toast("Nothing more to change")
        to.add(state)
        state = from.removeAt(from.lastIndex)
        selected = -1
        refresh()
    }

    private fun refresh() {
        if (selected >= state.slots.size) selected = -1
        gapBar.progress = state.gap
        radiusBar.progress = state.radius
        hint.text = if (state.slots.isEmpty()) "Add 2 to 12 photos to begin"
            else "${state.slots.size} photos. Drag or pinch to adjust. Tap two photos to swap"
        layoutRow.removeAllViews()
        if (state.slots.size > 1) CollageEngine.layouts(state.slots.size).forEachIndexed { i, cells ->
            val thumb = object : View(this) {
                override fun onDraw(c: Canvas) {
                    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (i == state.layout) Pal.CYAN else Pal.PURPLE }
                    cells.forEach { c.drawRoundRect(it.left * width + 3, it.top * height + 3, it.right * width - 3, it.bottom * height - 3, 6f, 6f, p) }
                }
            }
            thumb.setOnClickListener { if (!busy) change(state.copy(layout = i)) }
            layoutRow.addView(thumb, LinearLayout.LayoutParams(dp(48), dp(48)).apply { rightMargin = dp(10) })
        }
        board.invalidate()
    }

    private fun remove() {
        if (selected < 0) return toast("Tap a photo first")
        val list = state.slots.filterIndexed { i, _ -> i != selected }
        selected = -1
        change(state.copy(slots = list, layout = 0))
    }

    private fun pick(code: Int) {
        val i = Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE)
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, code == 1)
        try {
            startActivityForResult(i, code)
        } catch (e: ActivityNotFoundException) {
            toast("No gallery app found")
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(code: Int, result: Int, data: Intent?) {
        super.onActivityResult(code, result, data)
        if (result != RESULT_OK || data == null) return
        val clip = data.clipData
        val uris = if (clip != null) List(clip.itemCount) { clip.getItemAt(it).uri } else listOfNotNull(data.data)
        val have = state.slots.map { it.uri }.toSet()
        val fresh = uris.distinct().filter { it !in have }.take(if (code == 2) 1 else 12 - have.size)
        if (fresh.isEmpty()) return toast("No new photos added (12 is the limit)")
        val target = selected
        busy = true
        hint.text = "Loading photos..."
        worker.execute {
            val loaded = fresh.mapNotNull { u -> CollageEngine.decode(this, u, 900)?.let { u to it } }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                busy = false
                bitmaps.putAll(loaded)
                if (loaded.size < fresh.size) toast("Some photos could not be opened")
                val list = state.slots.toMutableList()
                if (code == 2 && target in list.indices && loaded.isNotEmpty()) list[target] = Slot(loaded[0].first)
                else if (code == 1) list.addAll(loaded.map { Slot(it.first) })
                change(state.copy(slots = list, layout = if (code == 1) 0 else state.layout))
                refresh()
            }
        }
    }

    private fun export(share: Boolean) {
        if (state.slots.size < 2) return toast("Add at least 2 photos")
        if (!share && Build.VERSION.SDK_INT < 29) return toast("On this Android version, use Share to save")
        val sides = intArrayOf(1080, 2048, 3072)
        val names = arrayOf("Standard JPEG", "High JPEG", "Maximum JPEG", "Standard PNG", "High PNG", "Maximum PNG")
        AlertDialog.Builder(this).setTitle("Quality and format")
            .setItems(names) { _, i -> write(share, sides[i % 3], i >= 3) }.show()
    }

    private fun write(share: Boolean, side: Int, png: Boolean) {
        if (busy) return
        busy = true
        hint.text = "Creating your collage..."
        val s = state
        worker.execute {
            var uri: Uri? = null
            var bmp: Bitmap? = null
            val ok = try {
                val r = CollageEngine.ratios[s.ratio]
                val w = if (r >= 1) side else (side * r).toInt()
                val h = if (r >= 1) (side / r).toInt() else side
                val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                bmp = out
                val canvas = Canvas(out)
                CollageEngine.back(canvas, s, w.toFloat(), h.toFloat())
                // one full photo at a time keeps memory low
                CollageEngine.cells(s, w.toFloat(), h.toFloat()).forEachIndexed { i, cell ->
                    val full = CollageEngine.decode(this, s.slots[i].uri, side) ?: error("A photo is no longer available")
                    CollageEngine.photo(canvas, s, s.slots[i], cell, full, w.toFloat(), h.toFloat())
                    full.recycle()
                }
                val ext = if (png) "png" else "jpg"
                val mime = if (png) "image/png" else "image/jpeg"
                val name = "ZetaCollage_${System.currentTimeMillis()}.$ext"
                uri = if (share) {
                    val dir = File(cacheDir, "photos").apply { mkdirs() }
                    dir.listFiles()?.forEach { it.delete() }
                    FileProvider.getUriForFile(this, "$packageName.fileprovider", File(dir, name))
                } else {
                    contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                        put(MediaStore.MediaColumns.MIME_TYPE, mime)
                        put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/Zeta Board")
                    })
                }
                val stream = if (share) File(File(cacheDir, "photos"), name).outputStream() else contentResolver.openOutputStream(uri!!)!!
                stream.use { check(out.compress(if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 95, it)) }
                true
            } catch (e: Throwable) {
                android.util.Log.e("Collage", "export failed", e)
                if (!share) uri?.let { contentResolver.delete(it, null, null) }
                false
            }
            bmp?.recycle()
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                busy = false
                refresh()
                val done = uri
                if (!ok || done == null) toast("Export failed. Check storage or try a lower quality")
                else if (!share) toast("Saved to Pictures/Zeta Board")
                else startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(if (png) "image/png" else "image/jpeg")
                    .putExtra(Intent.EXTRA_STREAM, done).apply { clipData = ClipData.newRawUri("collage", done) }
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Share collage"))
            }
        }
    }

    private fun toast(m: String) = Toast.makeText(this, m, Toast.LENGTH_SHORT).show()

    override fun onDestroy() {
        worker.shutdown()
        super.onDestroy()
    }

    /** The live preview with drag, pinch and tap to swap. */
    private inner class Board(c: Context) : View(c) {
        private val area = RectF()
        private var active = -1
        private var before = state
        private var lastX = 0f
        private var lastY = 0f
        private var moved = 0f
        private var pinched = false
        private val pinch = ScaleGestureDetector(c, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(d: ScaleGestureDetector): Boolean {
                pinched = true
                edit { it.copy(zoom = (it.zoom * d.scaleFactor).coerceIn(1f, 4f)) }
                return true
            }
        })

        private fun edit(f: (Slot) -> Slot) {
            if (active !in state.slots.indices) return
            state = state.copy(slots = state.slots.mapIndexed { i, s -> if (i == active) f(s) else s })
            invalidate()
        }

        override fun onDraw(c: Canvas) {
            val r = CollageEngine.ratios[state.ratio]
            val w = min(width.toFloat(), height * r)
            val h = w / r
            area.set((width - w) / 2, (height - h) / 2, (width + w) / 2, (height + h) / 2)
            c.save()
            c.translate(area.left, area.top)
            CollageEngine.back(c, state, w, h)
            if (state.slots.isNotEmpty()) CollageEngine.cells(state, w, h).forEachIndexed { i, cell ->
                bitmaps[state.slots[i].uri]?.let { CollageEngine.photo(c, state, state.slots[i], cell, it, w, h) }
                if (i == selected) c.drawRect(cell, Paint().apply { style = Paint.Style.STROKE; strokeWidth = dp(3).toFloat(); color = Pal.CYAN })
            }
            c.restore()
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (busy || state.slots.isEmpty()) return false
            pinch.onTouchEvent(e)
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    before = state
                    moved = 0f
                    pinched = false
                    active = CollageEngine.cells(state, area.width(), area.height()).indexOfFirst { it.contains(e.x - area.left, e.y - area.top) }
                    lastX = e.x
                    lastY = e.y
                    parent.requestDisallowInterceptTouchEvent(true)
                }
                MotionEvent.ACTION_MOVE -> if (e.pointerCount == 1 && !pinched) {
                    val dx = e.x - lastX
                    val dy = e.y - lastY
                    moved += abs(dx) + abs(dy)
                    edit { it.copy(px = (it.px + dx * 4 / area.width()).coerceIn(-1f, 1f), py = (it.py + dy * 4 / area.height()).coerceIn(-1f, 1f)) }
                    lastX = e.x
                    lastY = e.y
                }
                MotionEvent.ACTION_UP -> if (moved < dp(8) && !pinched && active >= 0) {
                    state = before
                    if (selected >= 0 && selected != active) {
                        val list = state.slots.toMutableList()
                        java.util.Collections.swap(list, selected, active)
                        selected = -1
                        change(state.copy(slots = list))
                    } else {
                        selected = if (selected == active) -1 else active
                        invalidate()
                    }
                } else remember(before)
                MotionEvent.ACTION_CANCEL -> remember(before)
            }
            return true
        }
    }
}
