package com.zeta.board

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.*
import android.content.pm.PackageManager
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import android.util.LruCache
import android.view.*
import android.widget.*
import java.util.concurrent.Executors
import kotlin.math.*

class CollageActivity : Activity() {
    private class Pic(val uri: Uri, val album: String)

    private var state = Collage()
    private val bitmaps = HashMap<Uri, Bitmap>()
    private val loading = HashSet<Uri>()
    private val worker = Executors.newSingleThreadExecutor()
    private val thumbWorker = Executors.newFixedThreadPool(3)
    private val thumbs = object : LruCache<Uri, Bitmap>(16 * 1024) {
        override fun sizeOf(key: Uri, value: Bitmap) = value.byteCount / 1024
    }
    private var pics: List<Pic> = emptyList()
    private var shown: List<Pic> = emptyList()
    private var album: String? = null
    private var selected = -1
    private var busy = false
    private var tab = 0
    private var asked = false
    private var savedPage: View? = null
    private var spinner: View? = null

    private lateinit var root: FrameLayout
    private lateinit var board: Board
    private lateinit var empty: TextView
    private lateinit var count: TextView
    private lateinit var left: Icon
    private lateinit var done: Icon
    private lateinit var tabs: List<TextView>
    private lateinit var lines: List<View>
    private lateinit var galleryPage: FrameLayout
    private lateinit var gallery: GridView
    private lateinit var layoutPage: GridView
    private lateinit var borderPage: LinearLayout
    private lateinit var allow: TextView
    private lateinit var albumButton: TextView

    private val screen = Color.rgb(36, 36, 36)
    private val panel = Color.rgb(39, 39, 39)
    private val grey = Color.rgb(150, 150, 150)
    private val mint = Color.rgb(27, 229, 178)

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun label(value: String, size: Float, color: Int = Color.WHITE) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        gravity = Gravity.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }

    private fun bold(value: String) = android.text.SpannableString(value).apply {
        setSpan(android.text.style.StyleSpan(Typeface.BOLD), 0, length, 0)
    }

    private fun chevron() = object : android.graphics.drawable.Drawable() {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = dp(2) * 1.25f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        override fun draw(c: Canvas) {
            val w = bounds.width().toFloat()
            val h = bounds.height().toFloat()
            c.drawPath(Path().apply { moveTo(w * 0.1f, h * 0.75f); lineTo(w * 0.5f, h * 0.25f); lineTo(w * 0.9f, h * 0.75f) }, p)
        }

        override fun getIntrinsicWidth() = dp(14)
        override fun getIntrinsicHeight() = dp(10)
        override fun setAlpha(alpha: Int) { p.alpha = alpha }
        override fun setColorFilter(filter: ColorFilter?) { p.colorFilter = filter }
        @Deprecated("Deprecated in Java")
        override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    private fun pill(color: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(30).toFloat() }

    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved)
        actionBar?.hide()
        window.statusBarColor = screen
        window.navigationBarColor = screen

        val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        val stage = FrameLayout(this)
        board = Board(this)
        stage.addView(board, FrameLayout.LayoutParams(-1, -1))
        empty = label("Choose 1-20 photos to create beautiful collage.", 16f, grey)
        empty.setPadding(dp(16), 0, dp(16), 0)
        stage.addView(empty, FrameLayout.LayoutParams(-1, -1))
        page.addView(stage, LinearLayout.LayoutParams(-1, 0, 1f))

        count = label("", 12f, grey).apply { gravity = Gravity.START; setPadding(dp(12), 0, 0, dp(8)) }
        page.addView(count)

        val bar = LinearLayout(this).apply { setBackgroundColor(panel); gravity = Gravity.CENTER_VERTICAL }
        left = Icon(this, "close") { if (state.slots.isEmpty()) finish() else askClear() }
        done = Icon(this, "check") { save() }
        bar.addView(left, LinearLayout.LayoutParams(dp(56), dp(50)))
        bar.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        val names = listOf("Gallery", "Layout", "Border")
        val underline = ArrayList<View>()
        tabs = names.mapIndexed { i, name ->
            val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val t = label(name, 15f)
            box.addView(t, LinearLayout.LayoutParams(-1, 0, 1f))
            val line = View(this).apply { setBackgroundColor(Color.WHITE) }
            underline.add(line)
            box.addView(line, LinearLayout.LayoutParams(-1, dp(2)))
            box.setOnClickListener { show(i) }
            bar.addView(box, LinearLayout.LayoutParams(dp(72), dp(50)))
            t
        }
        lines = underline
        bar.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        bar.addView(done, LinearLayout.LayoutParams(dp(56), dp(50)))
        page.addView(bar)

        val content = FrameLayout(this).apply { setBackgroundColor(panel) }

        galleryPage = FrameLayout(this)
        gallery = GridView(this).apply {
            numColumns = 4
            horizontalSpacing = dp(1)
            verticalSpacing = dp(1)
            adapter = photos
        }
        galleryPage.addView(gallery)
        allow = label("Allow photo access", 14f).apply {
            background = pill(Color.rgb(70, 70, 70))
            setPadding(dp(20), dp(12), dp(20), dp(12))
            setOnClickListener { askAccess() }
        }
        galleryPage.addView(allow, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        albumButton = label("ALBUM", 13f).apply {
            setCompoundDrawablesWithIntrinsicBounds(null, null, chevron(), null)
            compoundDrawablePadding = dp(8)
            background = pill(Color.argb(235, 60, 60, 60))
            setPadding(dp(16), dp(9), dp(16), dp(9))
            setOnClickListener { pickAlbum() }
        }
        galleryPage.addView(albumButton, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.END).apply { setMargins(0, 0, dp(8), dp(8)) })
        content.addView(galleryPage)

        layoutPage = GridView(this).apply {
            numColumns = 4
            verticalSpacing = dp(24)
            setPadding(dp(8), dp(12), dp(8), dp(12))
            clipToPadding = false
            adapter = layoutIcons
        }
        content.addView(layoutPage)

        borderPage = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_VERTICAL }
        slider("inner", 50, state.gap) { state.copy(gap = it) }
        slider("outer", 60, state.margin) { state.copy(margin = it) }
        slider("corner", 100, state.radius) { state.copy(radius = it) }
        content.addView(borderPage)

        page.addView(content, LinearLayout.LayoutParams(-1, (resources.displayMetrics.heightPixels * 0.3f).toInt()))

        root = FrameLayout(this)
        root.fitsSystemWindows = true
        root.setBackgroundColor(screen)
        root.addView(page)
        setContentView(root)
        show(0)
        refresh()
    }

    private fun slider(kind: String, top: Int, start: Int, make: (Int) -> Collage) {
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        row.addView(Icon(this, kind) {}, LinearLayout.LayoutParams(dp(56), dp(48)))
        val bar = SeekBar(this).apply {
            max = top
            progress = start
            progressTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
            thumbTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
        }
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onStartTrackingTouch(s: SeekBar) {}
            override fun onStopTrackingTouch(s: SeekBar) {}
            override fun onProgressChanged(s: SeekBar, value: Int, user: Boolean) {
                if (user && !busy) { state = make(value); board.invalidate() }
            }
        })
        row.addView(bar, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(28) })
        borderPage.addView(row)
    }

    private fun show(i: Int) {
        tab = i
        galleryPage.visibility = if (i == 0) View.VISIBLE else View.GONE
        layoutPage.visibility = if (i == 1) View.VISIBLE else View.GONE
        borderPage.visibility = if (i == 2) View.VISIBLE else View.GONE
        count.visibility = if (i == 0) View.VISIBLE else View.INVISIBLE
        lines.forEachIndexed { n, v -> v.visibility = if (n == i) View.VISIBLE else View.INVISIBLE }
        tabs.forEachIndexed { n, t -> t.alpha = if (n == i) 1f else 0.8f }
    }

    private fun refresh() {
        if (selected >= state.slots.size) selected = -1
        empty.visibility = if (state.slots.isEmpty()) View.VISIBLE else View.GONE
        count.text = "Select 1-${CollageEngine.MAX} photos (${state.slots.size})"
        left.kind = if (state.slots.isEmpty()) "close" else "trash"
        left.invalidate()
        done.alpha = if (state.slots.isEmpty() || busy) 0.35f else 1f
        photos.notifyDataSetChanged()
        layoutIcons.notifyDataSetChanged()
        board.invalidate()
    }

    // ---- choosing photos ----

    private fun add(uri: Uri) {
        if (busy) return
        if (state.slots.size >= CollageEngine.MAX) return toast("${CollageEngine.MAX} photos is the limit")
        state = state.copy(slots = state.slots + Slot(uri), layout = 0)
        selected = -1
        if (uri !in bitmaps && loading.add(uri)) worker.execute {
            val bmp = CollageEngine.decode(this, uri, 600)
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                loading.remove(uri)
                if (state.slots.none { it.uri == uri }) return@runOnUiThread
                if (bmp != null) bitmaps[uri] = bmp else {
                    state = state.copy(slots = state.slots.filter { it.uri != uri }, layout = 0)
                    toast("This photo could not be opened")
                }
                refresh()
            }
        }
        refresh()
    }

    private fun removeOne(uri: Uri) {
        if (busy) return
        val at = state.slots.indexOfLast { it.uri == uri }
        if (at < 0) return
        state = state.copy(slots = state.slots.filterIndexed { i, _ -> i != at }, layout = 0)
        selected = -1
        if (state.slots.none { it.uri == uri }) bitmaps.remove(uri)
        refresh()
    }

    private fun askClear() {
        if (busy) return
        AlertDialog.Builder(this).setMessage(bold("Remove all photos from this collage?"))
            .setPositiveButton(bold("Remove")) { _, _ ->
                state = state.copy(slots = emptyList(), layout = 0)
                bitmaps.clear()
                selected = -1
                refresh()
                show(0)
            }.setNegativeButton(bold("Cancel"), null).show()
    }

    private val readName: String
        get() = if (Build.VERSION.SDK_INT >= 33) "android.permission.READ_MEDIA_IMAGES" else Manifest.permission.READ_EXTERNAL_STORAGE

    private fun granted(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    private fun fullAccess() = granted(readName)

    private fun someAccess() = fullAccess() ||
        (Build.VERSION.SDK_INT >= 34 && granted("android.permission.READ_MEDIA_VISUAL_USER_SELECTED"))

    private fun askAccess() {
        // after "don't ask again" only the system settings can change the answer
        val prefs = getSharedPreferences("collage", MODE_PRIVATE)
        if (!someAccess() && prefs.getBoolean("asked", false) && !shouldShowRequestPermissionRationale(readName)) {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            return
        }
        prefs.edit().putBoolean("asked", true).apply()
        val wanted = if (Build.VERSION.SDK_INT >= 34) arrayOf(readName, "android.permission.READ_MEDIA_VISUAL_USER_SELECTED")
            else arrayOf(readName)
        requestPermissions(wanted, 61)
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, permissions, results)
        if (code == 61) loadPhotos()
        if (code == 62) {
            if (results.firstOrNull() == PackageManager.PERMISSION_GRANTED) save()
            else toast("Storage permission is needed to save")
        }
    }

    override fun onResume() {
        super.onResume()
        if (someAccess()) loadPhotos()
        else if (!asked) { asked = true; askAccess() }
    }

    private fun loadPhotos() {
        allow.visibility = if (fullAccess()) View.GONE else View.VISIBLE
        allow.text = if (someAccess()) "Allow more photos" else "Allow photo access"
        // with partial access the button moves out of the way of the pictures
        (allow.layoutParams as FrameLayout.LayoutParams).gravity =
            if (someAccess()) Gravity.BOTTOM or Gravity.START else Gravity.CENTER
        allow.requestLayout()
        albumButton.visibility = if (someAccess()) View.VISIBLE else View.GONE
        if (!someAccess() || worker.isShutdown) return
        worker.execute {
            val list = ArrayList<Pic>()
            try {
                val base = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                contentResolver.query(base, arrayOf("_id", "bucket_display_name"), null, null, "date_added DESC")?.use {
                    while (it.moveToNext()) list.add(Pic(ContentUris.withAppendedId(base, it.getLong(0)), it.getString(1) ?: "Other"))
                }
            } catch (e: Exception) {
                android.util.Log.w("Collage", "gallery query failed", e)
            }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                pics = list
                filter()
            }
        }
    }

    private fun filter() {
        shown = album?.let { a -> pics.filter { it.album == a } } ?: pics
        photos.notifyDataSetChanged()
    }

    private fun pickAlbum() {
        val menu = PopupMenu(this, albumButton)
        val names = listOf("All photos") + pics.map { it.album }.distinct()
        names.forEachIndexed { i, n -> menu.menu.add(0, i, i, bold(n)) }
        menu.setOnMenuItemClickListener {
            album = if (it.itemId == 0) null else names[it.itemId]
            filter()
            gallery.setSelection(0)
            true
        }
        menu.show()
    }

    private val photos = object : BaseAdapter() {
        override fun getCount() = shown.size
        override fun getItem(i: Int) = shown[i]
        override fun getItemId(i: Int) = i.toLong()
        override fun getView(i: Int, old: View?, parent: ViewGroup): View {
            val tile = old as? Tile ?: Tile(this@CollageActivity)
            tile.bind(shown[i].uri)
            return tile
        }
    }

    /** One gallery picture with how often it is used and a minus button. */
    private inner class Tile(c: Context) : View(c) {
        private var uri: Uri? = null
        private var downX = 0f
        private var downY = 0f
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        init {
            setOnClickListener {
                val u = uri ?: return@setOnClickListener
                val used = state.slots.any { it.uri == u }
                if (used && downX > width * 0.55f && downY < height * 0.45f) removeOne(u) else add(u)
            }
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (e.actionMasked == MotionEvent.ACTION_DOWN) { downX = e.x; downY = e.y }
            return super.onTouchEvent(e)
        }

        override fun onMeasure(w: Int, h: Int) {
            val side = MeasureSpec.getSize(w)
            setMeasuredDimension(side, side)
        }

        fun bind(u: Uri) {
            uri = u
            invalidate()
            if (thumbs.get(u) != null || thumbWorker.isShutdown) return
            thumbWorker.execute {
                if (uri != u) return@execute
                val bmp = try {
                    if (Build.VERSION.SDK_INT >= 29) contentResolver.loadThumbnail(u, android.util.Size(300, 300), null)
                    else CollageEngine.decode(this@CollageActivity, u, 240)
                } catch (e: Exception) {
                    android.util.Log.w("Collage", "thumbnail failed", e)
                    null
                } ?: return@execute
                thumbs.put(u, bmp)
                postInvalidate()
            }
        }

        override fun onDraw(c: Canvas) {
            val u = uri ?: return
            val w = width.toFloat()
            c.drawColor(Color.rgb(55, 55, 55))
            thumbs.get(u)?.let {
                val s = min(it.width, it.height)
                val x = (it.width - s) / 2
                val y = (it.height - s) / 2
                c.drawBitmap(it, Rect(x, y, x + s, y + s), RectF(0f, 0f, w, w), paint)
            }
            val used = state.slots.count { it.uri == u }
            if (used == 0) return
            c.drawColor(Color.argb(150, 0, 0, 0))
            paint.color = Color.WHITE
            paint.textSize = w * 0.19f
            paint.typeface = Typeface.DEFAULT_BOLD
            c.drawText(used.toString(), w * 0.12f, w * 0.27f, paint)
            paint.color = mint
            c.drawCircle(w * 0.79f, w * 0.21f, w * 0.13f, paint)
            paint.color = Color.BLACK
            c.drawRect(w * 0.72f, w * 0.2f, w * 0.86f, w * 0.222f, paint)
        }
    }

    // ---- layouts ----

    private val layoutIcons = object : BaseAdapter() {
        private var list = emptyList<List<RectF>>()
        override fun notifyDataSetChanged() {
            list = if (state.slots.isEmpty()) emptyList() else CollageEngine.layouts(state.slots.size)
            super.notifyDataSetChanged()
        }
        override fun getCount() = list.size
        override fun getItem(i: Int) = list[i]
        override fun getItemId(i: Int) = i.toLong()
        override fun getView(i: Int, old: View?, parent: ViewGroup): View {
            val cells = list[i]
            val v = object : View(this@CollageActivity) {
                override fun onDraw(c: Canvas) {
                    val side = dp(40).toFloat()
                    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeWidth = dp(2).toFloat()
                        color = if (i == state.layout) Color.WHITE else Color.rgb(115, 115, 115)
                    }
                    val x = (width - side) / 2
                    val y = (height - side) / 2
                    cells.forEach { c.drawRect(x + it.left * side, y + it.top * side, x + it.right * side, y + it.bottom * side, p) }
                }
            }
            v.setOnClickListener {
                if (!busy) {
                    state = state.copy(layout = i)
                    selected = -1
                    notifyDataSetChanged()
                    board.invalidate()
                }
            }
            v.layoutParams = AbsListView.LayoutParams(-1, dp(48))
            return v
        }
    }

    // ---- saving and sharing ----

    private fun save() {
        if (busy || state.slots.isEmpty()) return
        if (loading.isNotEmpty()) return toast("Photos are still loading")
        if (Build.VERSION.SDK_INT < 29 && !granted(Manifest.permission.WRITE_EXTERNAL_STORAGE)) {
            requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), 62)
            return
        }
        busy = true
        selected = -1
        refresh()
        spinner = ProgressBar(this).apply {
            indeterminateTintList = android.content.res.ColorStateList.valueOf(mint)
        }.also { root.addView(it, FrameLayout.LayoutParams(dp(56), dp(56), Gravity.CENTER)) }
        val s = state
        worker.execute {
            val side = 1920
            var uri: Uri? = null
            var out: Bitmap? = null
            val ok = try {
                val bmp = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
                out = bmp
                val canvas = Canvas(bmp)
                canvas.drawColor(Color.WHITE)
                // one full photo at a time keeps memory low
                CollageEngine.cells(s, side.toFloat()).forEachIndexed { i, cell ->
                    val full = CollageEngine.decode(this, s.slots[i].uri, side) ?: error("A photo is no longer available")
                    CollageEngine.photo(canvas, s, s.slots[i], cell, full, side.toFloat())
                    full.recycle()
                }
                val target = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, "ZetaCollage_${System.currentTimeMillis()}.jpg")
                    put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
                    if (Build.VERSION.SDK_INT >= 29) put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/Zeta Board")
                }) ?: error("Gallery refused the file")
                uri = target
                (contentResolver.openOutputStream(target) ?: error("Cannot write")).use {
                    check(bmp.compress(Bitmap.CompressFormat.JPEG, 95, it))
                }
                true
            } catch (e: Throwable) {
                android.util.Log.e("Collage", "save failed", e)
                uri?.let { contentResolver.delete(it, null, null) }
                false
            }
            out?.recycle()
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                busy = false
                spinner?.let { root.removeView(it) }
                spinner = null
                refresh()
                val result = uri
                if (ok && result != null) showSaved(result, s) else toast("Save failed. Check free storage")
            }
        }
    }

    private fun card() = GradientDrawable().apply {
        setColor(Color.argb(28, 255, 255, 255))
        cornerRadius = dp(22).toFloat()
        setStroke(dp(1), Color.argb(40, 255, 255, 255))
    }

    private fun showSaved(uri: Uri, s: Collage) {
        val page = FrameLayout(this).apply {
            setBackgroundColor(screen)
            isClickable = true
        }
        page.addView(AuroraView(this), FrameLayout.LayoutParams(-1, -1))
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(16), 0, dp(16), dp(24))
        }

        val top = LinearLayout(this)
        top.addView(Icon(this, "back") { closeSaved() }, LinearLayout.LayoutParams(dp(48), dp(56)))
        top.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        top.addView(Icon(this, "home") { finish() }, LinearLayout.LayoutParams(dp(48), dp(56)))
        column.addView(top, LinearLayout.LayoutParams(-1, -2))

        val preview = object : View(this) {
            override fun onDraw(c: Canvas) {
                val side = width.toFloat()
                c.drawColor(Color.WHITE)
                CollageEngine.cells(s, side).forEachIndexed { i, cell ->
                    bitmaps[s.slots[i].uri]?.let { CollageEngine.photo(c, s, s.slots[i], cell, it, side) }
                }
            }
        }
        preview.elevation = dp(10).toFloat()
        val view = View.OnClickListener {
            open(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "image/jpeg").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        }
        preview.setOnClickListener(view)
        val big = (resources.displayMetrics.widthPixels * 0.72f).toInt()
        column.addView(preview, LinearLayout.LayoutParams(big, big))

        // the tick drops in under the photo once the photo has appeared
        val mark = SavedMark(this)
        column.addView(mark, LinearLayout.LayoutParams(dp(150), dp(120)))
        val words = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        words.addView(label("Saved", 24f))
        words.addView(label("Pictures/Zeta Board", 13f, grey))
        column.addView(words)

        val sharing = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = card()
            setPadding(dp(8), dp(14), dp(8), dp(14))
        }
        sharing.addView(label("Share to", 14f).apply { gravity = Gravity.START; setPadding(dp(10), 0, 0, dp(12)) })
        val row = LinearLayout(this)
        fun target(name: String, icon: View, pack: String?) {
            val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
            box.addView(icon, LinearLayout.LayoutParams(dp(48), dp(48)))
            box.addView(label(name, 11f), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
            val tap = View.OnClickListener { share(uri, pack) }
            box.setOnClickListener(tap)
            icon.setOnClickListener(tap)
            row.addView(box, LinearLayout.LayoutParams(dp(74), -2))
        }
        target("Other", Icon(this, "share") {}.apply { background = pill(Color.rgb(75, 75, 75)) }, null)
        listOf("WhatsApp" to "com.whatsapp", "Business" to "com.whatsapp.w4b",
            "Facebook" to "com.facebook.katana", "Messenger" to "com.facebook.orca").forEach { (name, pack) ->
            val logo = try { packageManager.getApplicationIcon(pack) } catch (e: PackageManager.NameNotFoundException) { null }
            if (logo != null) target(name, ImageView(this).apply {
                setImageDrawable(logo)
                outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(v: View, o: Outline) = o.setOval(0, 0, v.width, v.height)
                }
                clipToOutline = true
            }, pack)
        }
        sharing.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(row) })
        column.addView(sharing, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(18) })

        val actions = LinearLayout(this)
        fun action(name: String, tap: View.OnClickListener) {
            val button = label(name, 13f).apply {
                background = card()
                setPadding(dp(4), dp(15), dp(4), dp(15))
                setOnClickListener(tap)
            }
            actions.addView(button, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(4), 0, dp(4), 0) })
        }
        action("Edit again", View.OnClickListener { closeSaved() })
        action("New collage", View.OnClickListener {
            state = Collage()
            bitmaps.clear()
            closeSaved()
            refresh()
            show(0)
        })
        action("View photo", view)
        column.addView(actions, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })

        page.addView(ScrollView(this).apply { addView(column) })
        savedPage = page
        root.addView(page)

        preview.alpha = 0f
        preview.scaleX = 0.8f
        preview.scaleY = 0.8f
        preview.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(350).start()
        words.alpha = 0f
        words.animate().alpha(1f).setStartDelay(800).setDuration(300).start()
        mark.play(350)
    }

    private fun share(uri: Uri, pack: String?) {
        val send = Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri("collage", uri)
        open(if (pack != null) send.setPackage(pack) else Intent.createChooser(send, "Share collage"))
    }

    private fun open(i: Intent) {
        try {
            startActivity(i)
        } catch (e: ActivityNotFoundException) {
            toast("No app can open this")
        }
    }

    private fun closeSaved() {
        savedPage?.let { root.removeView(it) }
        savedPage = null
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            savedPage != null -> closeSaved()
            tab != 0 -> show(0)
            state.slots.isNotEmpty() -> AlertDialog.Builder(this).setMessage(bold("Leave without saving changes?"))
                .setPositiveButton(bold("Leave")) { _, _ -> finish() }.setNegativeButton(bold("Stay"), null).show()
            else -> finish()
        }
    }

    private fun toast(m: String) = Toast.makeText(this, bold(m), Toast.LENGTH_SHORT).show()

    override fun onDestroy() {
        worker.shutdown()
        thumbWorker.shutdownNow()
        super.onDestroy()
    }

    /** Icons drawn with code, so they stay sharp on every screen and need no picture files. */
    private inner class Icon(c: Context, var kind: String, tint: Int = Color.WHITE, private val size: Int = 22, tap: () -> Unit) : View(c) {
        private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = tint
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tint }

        init { setOnClickListener { tap() } }

        override fun onDraw(c: Canvas) {
            val u = dp(size) / 20f
            c.translate(width / 2f - 10 * u, height / 2f - 10 * u)
            c.scale(u, u) // from here on the icon is 20 x 20
            fun stroke(w: Float, vararg v: Float) {
                line.strokeWidth = w
                val path = Path().apply {
                    moveTo(v[0], v[1])
                    for (i in 2 until v.size step 2) lineTo(v[i], v[i + 1])
                }
                c.drawPath(path, line)
            }
            fun shape(vararg v: Float) {
                val path = Path().apply {
                    moveTo(v[0], v[1])
                    for (i in 2 until v.size step 2) lineTo(v[i], v[i + 1])
                    close()
                }
                c.drawPath(path, fill)
            }
            fun block(a: Float, b: Float, x: Float, y: Float, r: Float) = c.drawRoundRect(RectF(a, b, x, y), r, r, fill)
            fun frame(color: Int) {
                line.color = color
                line.strokeWidth = 2f
                c.drawRoundRect(RectF(2f, 2f, 18f, 18f), 2f, 2f, line)
            }
            fun divide(color: Int) {
                line.color = color
                stroke(2f, 10f, 2f, 10f, 18f)
                stroke(2f, 10f, 10f, 18f, 10f)
            }
            val dim = Color.rgb(85, 85, 85)
            when (kind) {
                "close" -> { stroke(2.6f, 3f, 3f, 17f, 17f); stroke(2.6f, 17f, 3f, 3f, 17f) }
                "check" -> stroke(3f, 2f, 10.5f, 7.5f, 16f, 18f, 4.5f)
                "back" -> { stroke(2.6f, 3f, 10f, 18f, 10f); stroke(2.6f, 10f, 3f, 3f, 10f, 10f, 17f) }
                "home" -> shape(10f, 0f, 21f, 10f, 17.5f, 10f, 17.5f, 19f, 12.5f, 19f, 12.5f, 13f, 7.5f, 13f, 7.5f, 19f, 2.5f, 19f, 2.5f, 10f, -1f, 10f)
                "trash" -> {
                    block(7f, 1f, 13f, 4f, 1f)
                    block(2f, 3f, 18f, 6f, 1f)
                    block(4f, 7.5f, 16f, 19f, 2f)
                }
                "share" -> {
                    stroke(2f, 4.5f, 10f, 15f, 4f)
                    stroke(2f, 4.5f, 10f, 15f, 16f)
                    c.drawCircle(4.5f, 10f, 3.2f, fill)
                    c.drawCircle(15.5f, 4f, 3.2f, fill)
                    c.drawCircle(15.5f, 16f, 3.2f, fill)
                }
                "inner" -> { frame(dim); divide(Color.WHITE) }
                "outer" -> { divide(dim); frame(Color.WHITE) }
                "corner" -> {
                    line.strokeWidth = 2.4f
                    stroke(2.4f, 2f, 3f, 9f, 3f)
                    c.drawArc(RectF(1f, 3f, 17f, 19f), -90f, 90f, false, line)
                    stroke(2.4f, 17f, 11f, 17f, 18f)
                }
            }
        }
    }

    /** A mint badge that drops in, bounces, draws its tick and sends out a burst. */
    private inner class SavedMark(c: Context) : View(c) {
        private var t = 0f
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val tick = Path()
        private val part = Path()
        private val animator = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1200
            interpolator = android.view.animation.LinearInterpolator()
            addUpdateListener { t = it.animatedValue as Float; invalidate() }
        }

        fun play(delay: Long) {
            animator.startDelay = delay
            animator.start()
        }

        override fun onDetachedFromWindow() {
            animator.cancel()
            super.onDetachedFromWindow()
        }

        override fun onDraw(c: Canvas) {
            if (t <= 0f) return
            val cx = width / 2f
            val cy = height / 2f
            val r = dp(34).toFloat()

            // drop with a small bounce
            val d = (t / 0.4f).coerceAtMost(1f) - 1f
            val eased = 1f + 2.7f * d * d * d + 1.7f * d * d
            val y = cy - dp(60) * (1f - eased)

            val burst = ((t - 0.5f) / 0.5f).coerceIn(0f, 1f)
            if (burst > 0f && burst < 1f) {
                val fade = (255 * (1f - burst)).toInt()
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = dp(3).toFloat()
                paint.color = mint
                paint.alpha = fade
                c.drawCircle(cx, cy, r + dp(24) * burst, paint)
                paint.style = Paint.Style.FILL
                for (i in 0 until 10) {
                    val a = i * PI / 5
                    val far = r + dp(8) + dp(30) * burst
                    paint.color = if (i % 2 == 0) mint else Color.WHITE
                    paint.alpha = fade
                    c.drawCircle(cx + far * cos(a).toFloat(), cy + far * sin(a).toFloat(), dp(3) * (1f - burst / 2), paint)
                }
            }

            paint.style = Paint.Style.FILL
            paint.color = mint
            c.drawCircle(cx, y, r, paint)

            val draw = ((t - 0.35f) / 0.35f).coerceIn(0f, 1f)
            if (draw <= 0f) return
            tick.reset()
            tick.moveTo(cx - r * 0.45f, y + r * 0.02f)
            tick.lineTo(cx - r * 0.12f, y + r * 0.34f)
            tick.lineTo(cx + r * 0.48f, y - r * 0.3f)
            val measure = PathMeasure(tick, false)
            part.reset()
            measure.getSegment(0f, measure.length * draw, part, true)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = dp(7).toFloat()
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeJoin = Paint.Join.ROUND
            paint.color = Color.WHITE
            c.drawPath(part, paint)
        }
    }

    /** The live preview: drag and pinch a photo, tap two photos to swap them. */
    private inner class Board(c: Context) : View(c) {
        private var side = 0f
        private var offX = 0f
        private var offY = 0f
        private var active = -1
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
            side = min(width, height).toFloat()
            offX = (width - side) / 2
            offY = (height - side) / 2
            if (state.slots.isEmpty()) return
            c.save()
            c.translate(offX, offY)
            c.drawRect(0f, 0f, side, side, Paint().apply { color = Color.WHITE })
            val hole = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(220, 220, 220) }
            val mark = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = dp(3).toFloat(); color = mint }
            CollageEngine.cells(state, side).forEachIndexed { i, cell ->
                val bmp = bitmaps[state.slots[i].uri]
                if (bmp != null) CollageEngine.photo(c, state, state.slots[i], cell, bmp, side) else c.drawRect(cell, hole)
                if (i == selected) c.drawRect(cell, mark)
            }
            c.restore()
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (busy || state.slots.isEmpty()) return false
            pinch.onTouchEvent(e)
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    moved = 0f
                    pinched = false
                    active = CollageEngine.cells(state, side).indexOfFirst { it.contains(e.x - offX, e.y - offY) }
                    lastX = e.x
                    lastY = e.y
                }
                MotionEvent.ACTION_MOVE -> if (e.pointerCount == 1 && !pinched) {
                    val dx = e.x - lastX
                    val dy = e.y - lastY
                    moved += abs(dx) + abs(dy)
                    val cell = CollageEngine.cells(state, side).getOrNull(active)
                    val bmp = state.slots.getOrNull(active)?.let { bitmaps[it.uri] }
                    if (cell != null && bmp != null) edit {
                        val spare = CollageEngine.spare(it, cell, bmp)
                        it.copy(
                            px = if (spare.x > 1f) (it.px + dx * 2 / spare.x).coerceIn(-1f, 1f) else it.px,
                            py = if (spare.y > 1f) (it.py + dy * 2 / spare.y).coerceIn(-1f, 1f) else it.py
                        )
                    }
                    lastX = e.x
                    lastY = e.y
                }
                MotionEvent.ACTION_UP -> if (moved < dp(8) && !pinched && active >= 0) {
                    if (selected >= 0 && selected != active) {
                        val list = state.slots.toMutableList()
                        java.util.Collections.swap(list, selected, active)
                        state = state.copy(slots = list)
                        selected = -1
                    } else selected = if (selected == active) -1 else active
                    invalidate()
                }
            }
            return true
        }
    }
}
