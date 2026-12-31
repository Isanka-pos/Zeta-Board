package com.zeta.board

import android.Manifest
import android.animation.ValueAnimator
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.animation.DecelerateInterpolator
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import android.widget.VideoView
import java.io.File
import java.util.concurrent.Executors

/** The full screen Status Saver: a gallery of WhatsApp statuses with a viewer, saving and re-posting. */
class StatusActivity : Activity() {

    private class SquareCell(c: Activity) : FrameLayout(c) {
        val image = ImageView(c)
        val play = TextView(c)
        val saved = TextView(c)
        val selection = View(c)
        val check = ImageView(c)

        override fun onMeasure(widthSpec: Int, heightSpec: Int) {
            super.onMeasure(widthSpec, widthSpec)
        }
    }

    private val dens: Float by lazy { resources.displayMetrics.density }
    private fun dp(v: Int): Int = (v * dens).toInt()
    private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    private val handler = Handler(Looper.getMainLooper())
    private val work = Executors.newSingleThreadExecutor()
    private val thumbs = Executors.newFixedThreadPool(3)

    private var listing: StatusRepo.Listing? = null
    private var shown: List<StatusItem> = emptyList()
    private var savedSet: Set<String> = emptySet()
    private val selected = LinkedHashSet<String>()
    private var filter = 0
    private var gallery: List<StatusItem> = emptyList()
    private var showSetup = false
    private var busy = false
    private var loadGen = 0
    private var viewing: StatusItem? = null
    private var pendingSave: List<StatusItem>? = null

    private lateinit var subtitle: TextView
    private lateinit var chipRow: LinearLayout
    private lateinit var selectAll: TextView
    private val chips = ArrayList<TextView>()
    private lateinit var grid: GridView
    private lateinit var emptyScroll: ScrollView
    private lateinit var emptyBox: LinearLayout
    private lateinit var bar: LinearLayout
    private lateinit var barCount: TextView
    private lateinit var viewer: FrameLayout
    private lateinit var viewerImage: ImageView
    private lateinit var viewerVideo: VideoView
    private lateinit var viewerSave: TextView

    private val adapter = object : BaseAdapter() {
        override fun getCount(): Int = shown.size
        override fun getItem(position: Int): Any = shown[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convert: View?, parent: ViewGroup?): View {
            val cell = (convert as? SquareCell) ?: newCell()
            bind(cell, shown[position])
            return cell
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AntiTamper.check(this)
        if (!AntiTamper.ok) {
            finish()
            return
        }
        if (!RemoteCfg.toolOn(Tools.STATUS)) {
            Toast.makeText(this, RemoteCfg.offMessage(), Toast.LENGTH_LONG).show()
            finish()
            return
        }
        setContentView(build())
    }

    override fun onResume() {
        super.onResume()
        if (!::grid.isInitialized) return
        load()
        if (viewing?.video == true) viewerVideo.start()
    }

    override fun onPause() {
        if (::viewerVideo.isInitialized && viewing?.video == true) viewerVideo.pause()
        super.onPause()
    }

    override fun onDestroy() {
        work.shutdown()
        thumbs.shutdownNow()
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        when {
            viewing != null -> closeViewer()
            selected.isNotEmpty() -> clearSelection()
            showSetup -> {
                showSetup = false
                render()
            }
            else -> super.onBackPressed()
        }
    }

    // ---------- screen ----------

    private fun build(): View {
        val root = FrameLayout(this)
        root.setBackgroundColor(Pal.BG)
        root.addView(AuroraView(this), FrameLayout.LayoutParams(MATCH, MATCH))
        val page = LinearLayout(this)
        page.orientation = LinearLayout.VERTICAL
        root.addView(page, FrameLayout.LayoutParams(MATCH, MATCH))

        val header = LinearLayout(this)
        header.gravity = Gravity.CENTER_VERTICAL
        header.setPadding(dp(12), dp(14), dp(12), dp(10))
        header.addView(iconButton(R.drawable.ic_back, "Back") { finish() }, LinearLayout.LayoutParams(dp(42), dp(42)))
        val titles = LinearLayout(this)
        titles.orientation = LinearLayout.VERTICAL
        titles.setPadding(dp(12), 0, dp(8), 0)
        val heading = text("Status Saver", 23f, Color.WHITE, true)
        heading.typeface = Typeface.create("sans-serif-black", Typeface.NORMAL)
        titles.addView(heading)
        shine(heading)
        subtitle = text("Loading\u2026", 12f, Pal.MUTED, false)
        titles.addView(subtitle)
        header.addView(titles, LinearLayout.LayoutParams(0, WRAP, 1f))
        header.addView(iconButton(R.drawable.ic_tune, "Status folders") {
            showSetup = !showSetup
            selected.clear()
            render()
        }, LinearLayout.LayoutParams(dp(42), dp(42)))
        page.addView(header)

        chipRow = LinearLayout(this)
        chipRow.gravity = Gravity.CENTER_VERTICAL
        chipRow.setPadding(dp(12), 0, dp(12), dp(10))
        listOf("All", "Photos", "Videos", "Saved").forEachIndexed { i, name ->
            val chip = button(name, false) {
                filter = i
                selected.clear()
                render()
                rise(grid, 0)
            }
            chips.add(chip)
            chip.setPadding(dp(4), dp(11), dp(4), dp(11))
            chipRow.addView(chip, LinearLayout.LayoutParams(0, WRAP, 1f).also { it.setMargins(dp(4), 0, dp(4), 0) })
        }
        val all = text("Select all", 13f, Pal.CYAN, true)
        all.gravity = Gravity.END
        all.setPadding(dp(8), 0, dp(18), dp(10))
        all.setOnClickListener {
            shown.forEach { selected.add(it.key) }
            selectionChanged()
        }
        page.addView(chipRow)
        selectAll = all
        page.addView(all, LinearLayout.LayoutParams(MATCH, WRAP))

        val content = FrameLayout(this)
        grid = GridView(this)
        grid.numColumns = GridView.AUTO_FIT
        grid.columnWidth = dp(108)
        grid.stretchMode = GridView.STRETCH_COLUMN_WIDTH
        grid.horizontalSpacing = dp(6)
        grid.verticalSpacing = dp(6)
        grid.setPadding(dp(12), 0, dp(12), dp(16))
        grid.clipToPadding = false
        grid.selector = ColorDrawable(Color.TRANSPARENT)
        grid.isVerticalScrollBarEnabled = false
        grid.adapter = adapter
        grid.setOnItemClickListener { _, _, position, _ ->
            val item = shown.getOrNull(position) ?: return@setOnItemClickListener
            if (selected.isEmpty()) openViewer(item) else toggle(item)
        }
        grid.setOnItemLongClickListener { _, _, position, _ ->
            shown.getOrNull(position)?.let { toggle(it) }
            true
        }
        content.addView(grid, FrameLayout.LayoutParams(MATCH, MATCH))
        emptyScroll = ScrollView(this)
        emptyScroll.isFillViewport = true
        emptyBox = LinearLayout(this)
        emptyBox.orientation = LinearLayout.VERTICAL
        emptyBox.gravity = Gravity.CENTER_HORIZONTAL
        emptyBox.setPadding(dp(24), dp(24), dp(24), dp(32))
        emptyScroll.addView(emptyBox, ViewGroup.LayoutParams(MATCH, WRAP))
        content.addView(emptyScroll, FrameLayout.LayoutParams(MATCH, MATCH))
        page.addView(content, LinearLayout.LayoutParams(MATCH, 0, 1f))

        bar = LinearLayout(this)
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.setPadding(dp(12), dp(10), dp(12), dp(14))
        bar.setBackgroundColor(Pal.CARD)
        bar.addView(iconButton(R.drawable.ic_close, "Clear selection") { clearSelection() }, LinearLayout.LayoutParams(dp(40), dp(40)))
        barCount = text("", 14f, Color.WHITE, true)
        barCount.setPadding(dp(8), 0, 0, 0)
        bar.addView(barCount, LinearLayout.LayoutParams(0, WRAP, 1f))
        bar.addView(button("My status", false) { send(selectedItems(), true) })
        bar.addView(button("Share", false) { send(selectedItems(), false) }, LinearLayout.LayoutParams(WRAP, WRAP).also { it.leftMargin = dp(8) })
        bar.addView(button("Save", true) { save(selectedItems()) }, LinearLayout.LayoutParams(WRAP, WRAP).also { it.leftMargin = dp(8) })
        bar.visibility = View.GONE
        page.addView(bar, LinearLayout.LayoutParams(MATCH, WRAP))

        root.addView(buildViewer(), FrameLayout.LayoutParams(MATCH, MATCH))
        paintChips()
        return root
    }

    // ---------- content ----------

    private fun load() {
        val g = ++loadGen
        work.execute {
            val l = StatusRepo.list(this)
            val s = StatusRepo.savedNames(this)
            val mine = StatusRepo.gallery(this)
            handler.post {
                if (g != loadGen || isFinishing || isDestroyed) return@post
                val first = listing == null
                listing = l
                savedSet = s
                gallery = mine
                selected.retainAll((l.items + mine).map { it.key }.toSet())
                render()
                if (first) rise(grid, 0)
            }
        }
    }

    private fun render() {
        val l = listing ?: return
        val setup = showSetup || (filter != 3 && (l.folders == 0 || (l.broken == l.folders && l.items.isEmpty())))
        shown = when (filter) {
            1 -> l.items.filter { !it.video }
            2 -> l.items.filter { it.video }
            3 -> gallery
            else -> l.items
        }
        subtitle.text = if (filter == 3) "${gallery.size} saved by Zeta Board" else if (l.folders == 0) "Set up once to begin" else "${l.items.size} statuses \u2022 tap to view, hold to select"
        chipRow.visibility = if (setup) View.GONE else View.VISIBLE
        paintChips()
        val empty = setup || shown.isEmpty()
        selectAll.visibility = if (empty) View.GONE else View.VISIBLE
        grid.visibility = if (empty) View.GONE else View.VISIBLE
        emptyScroll.visibility = if (empty) View.VISIBLE else View.GONE
        if (empty) buildEmpty(l, setup)
        adapter.notifyDataSetChanged()
        updateBar()
    }

    private fun buildEmpty(l: StatusRepo.Listing, setup: Boolean) {
        emptyBox.removeAllViews()
        val icon = ImageView(this)
        icon.setImageResource(R.drawable.ic_status)
        icon.setColorFilter(Pal.CYAN)
        emptyBox.addView(icon, LinearLayout.LayoutParams(dp(56), dp(56)).also { it.topMargin = dp(20) })

        fun add(v: View, top: Int, width: Int = MATCH) {
            emptyBox.addView(v, LinearLayout.LayoutParams(width, WRAP).also { it.topMargin = dp(top) })
        }

        val title = when {
            !setup && filter == 3 -> "Nothing saved yet"
            !setup -> "No statuses yet"
            l.folders == 0 -> "Allow WhatsApp statuses"
            l.broken > 0 -> "Folder access was lost"
            else -> "Status folders"
        }
        add(text(title, 18f, Color.WHITE, true).also { it.gravity = Gravity.CENTER }, 16)
        val info = if (!setup && filter == 3) {
            "Statuses you save will show up here."
        } else if (!setup) {
            "Open WhatsApp \u2192 Status and view a few, then come back."
        } else {
            "Tap a button, then \u201CUse this folder\u201D and \u201CAllow\u201D. Only statuses you have viewed appear here."
        }
        add(text(info, 13f, Pal.MUTED, false).also { it.gravity = Gravity.CENTER }, 8)
        if (!setup) return

        val connected = StatusRepo.folders(this).associateBy { StatusRepo.kindOf(it.docId) }
        listOf("wa" to "WhatsApp", "w4b" to "WhatsApp Business").forEachIndexed { i, (kind, name) ->
            val f = connected[kind]
            val row = LinearLayout(this)
            row.orientation = LinearLayout.VERTICAL
            row.gravity = Gravity.CENTER_HORIZONTAL
            row.setPadding(dp(16), dp(16), dp(16), dp(16))
            row.background = round(Pal.CARD, 20, if (f != null) Pal.CYAN else Pal.STROKE)
            val texts = LinearLayout(this)
            texts.orientation = LinearLayout.VERTICAL
            texts.gravity = Gravity.CENTER_HORIZONTAL
            texts.addView(text(name, 15f, Color.WHITE, true))
            val state = text(if (f != null) "\u2713 Connected" else "Not connected", 12f, Pal.MUTED, false)
            if (f != null) {
                state.typeface = Typeface.create("sans-serif-black", Typeface.NORMAL)
                state.setTextColor(Color.WHITE)
                state.letterSpacing = 0.03f
                state.setShadowLayer(dp(2).toFloat(), 0f, dp(1).toFloat(), Color.argb(90, 0, 0, 0))
                state.setPadding(dp(12), dp(6), dp(12), dp(6))
                state.background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(Color.rgb(16, 163, 90), Color.rgb(13, 180, 170))).also {
                    it.cornerRadius = dp(20).toFloat()
                    it.setStroke(dp(1), Color.argb(150, 140, 255, 200))
                }
            }
            texts.addView(state, LinearLayout.LayoutParams(WRAP, WRAP).also { it.topMargin = dp(6) })
            row.addView(texts, LinearLayout.LayoutParams(MATCH, WRAP))
            row.addView(button(if (f != null) "Remove" else "Allow", f == null) {
                if (f == null) setup(kind) else {
                    StatusRepo.remove(this, f)
                    load()
                }
            }, LinearLayout.LayoutParams(MATCH, WRAP).also { it.topMargin = dp(14) })
            add(row, if (i == 0) 22 else 12)
            rise(row, 60L * i)
        }
    }

    private fun setup(kind: String) {
        showSetup = false
        startActivity(Intent(this, StatusSetupActivity::class.java).putExtra("kind", kind))
    }

    private fun newCell(): SquareCell {
        val cell = SquareCell(this)
        cell.image.scaleType = ImageView.ScaleType.CENTER_CROP
        cell.image.background = round(Pal.TILE, 14, null)
        cell.image.clipToOutline = true
        cell.addView(cell.image, FrameLayout.LayoutParams(MATCH, MATCH))

        cell.play.text = "\u25B6"
        cell.play.textSize = 11f
        cell.play.setTextColor(Color.WHITE)
        cell.play.gravity = Gravity.CENTER
        cell.play.background = round(Color.argb(150, 0, 0, 0), 13, null)
        cell.addView(cell.play, FrameLayout.LayoutParams(dp(26), dp(26), Gravity.BOTTOM or Gravity.START).also { it.setMargins(dp(7), 0, 0, dp(7)) })

        cell.saved.text = "\u2713 Saved"
        cell.saved.textSize = 10f
        cell.saved.typeface = Typeface.DEFAULT_BOLD
        cell.saved.setTextColor(Color.WHITE)
        cell.saved.setPadding(dp(7), dp(2), dp(7), dp(2))
        cell.saved.background = round(Color.argb(200, 20, 140, 70), 9, null)
        cell.addView(cell.saved, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM or Gravity.END).also { it.setMargins(0, 0, dp(7), dp(7)) })

        cell.selection.background = GradientDrawable().also {
            it.cornerRadius = dp(14).toFloat()
            it.setColor(Color.argb(80, 168, 85, 247))
            it.setStroke(dp(3), Pal.PURPLE)
        }
        cell.addView(cell.selection, FrameLayout.LayoutParams(MATCH, MATCH))

        cell.check.setImageResource(R.drawable.ic_check)
        cell.check.setColorFilter(Color.WHITE)
        cell.check.setPadding(dp(4), dp(4), dp(4), dp(4))
        cell.check.background = round(Pal.PURPLE, 12, null)
        cell.addView(cell.check, FrameLayout.LayoutParams(dp(24), dp(24), Gravity.TOP or Gravity.END).also { it.setMargins(0, dp(7), dp(7), 0) })
        return cell
    }

    private fun bind(cell: SquareCell, item: StatusItem) {
        val on = item.key in selected
        cell.play.visibility = if (item.video) View.VISIBLE else View.GONE
        cell.saved.visibility = if (!on && item.name in savedSet) View.VISIBLE else View.GONE
        cell.selection.visibility = if (on) View.VISIBLE else View.GONE
        cell.check.visibility = if (on) View.VISIBLE else View.GONE
        // cells are reused while scrolling: the tag stops a late picture landing in the wrong one
        if (cell.image.tag == item.key && cell.image.drawable != null) return
        cell.image.tag = item.key
        val cached = StatusIO.cachedThumb(item)
        cell.image.setImageBitmap(cached)
        if (cached != null || thumbs.isShutdown) return
        thumbs.execute {
            if (cell.image.tag != item.key) return@execute
            val b = StatusIO.thumb(this, item, dp(130)) ?: return@execute
            handler.post { if (cell.image.tag == item.key) cell.image.setImageBitmap(b) }
        }
    }

    // ---------- selection ----------

    private fun toggle(item: StatusItem) {
        if (!selected.remove(item.key)) selected.add(item.key)
        selectionChanged()
    }

    private fun clearSelection() {
        selected.clear()
        selectionChanged()
    }

    private fun selectionChanged() {
        adapter.notifyDataSetChanged()
        updateBar()
    }

    private fun updateBar() {
        val appear = bar.visibility != View.VISIBLE && selected.isNotEmpty()
        bar.visibility = if (selected.isEmpty()) View.GONE else View.VISIBLE
        if (appear) rise(bar, 0)
        barCount.text = "${selected.size}"
    }

    private fun selectedItems(): List<StatusItem> = shown.filter { it.key in selected }

    // ---------- viewer ----------

    private fun buildViewer(): View {
        viewer = FrameLayout(this)
        viewer.setBackgroundColor(Color.BLACK)
        viewer.isClickable = true
        viewer.visibility = View.GONE

        val media = FrameLayout(this)
        viewerImage = ImageView(this)
        viewerImage.scaleType = ImageView.ScaleType.FIT_CENTER
        media.addView(viewerImage, FrameLayout.LayoutParams(MATCH, MATCH))
        viewerVideo = VideoView(this)
        viewerVideo.setOnPreparedListener {
            it.isLooping = true
            viewerVideo.start()
        }
        viewerVideo.setOnErrorListener { _, _, _ ->
            toast("Can't play this video")
            true
        }
        // tap the video to pause or play
        viewerVideo.setOnTouchListener { _, e ->
            if (e.action == android.view.MotionEvent.ACTION_DOWN) {
                if (viewerVideo.isPlaying) viewerVideo.pause() else viewerVideo.start()
            }
            true
        }
        media.addView(viewerVideo, FrameLayout.LayoutParams(MATCH, MATCH, Gravity.CENTER))
        viewer.addView(media, FrameLayout.LayoutParams(MATCH, MATCH).also { it.setMargins(0, dp(64), 0, dp(78)) })

        viewer.addView(
            iconButton(R.drawable.ic_close, "Close") { closeViewer() },
            FrameLayout.LayoutParams(dp(44), dp(44), Gravity.TOP or Gravity.START).also { it.setMargins(dp(12), dp(12), 0, 0) }
        )

        val actions = LinearLayout(this)
        actions.gravity = Gravity.CENTER
        actions.setPadding(dp(10), dp(12), dp(10), dp(18))
        val mine = button("My status", false) { viewing?.let { send(listOf(it), true) } }
        val share = button("Share", false) { viewing?.let { send(listOf(it), false) } }
        viewerSave = button("Save", true) { viewing?.let { save(listOf(it)) } }
        for (v in listOf(mine, share, viewerSave)) {
            actions.addView(v, LinearLayout.LayoutParams(0, WRAP, 1f).also { it.setMargins(dp(5), 0, dp(5), 0) })
        }
        viewer.addView(actions, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM))
        return viewer
    }

    private fun openViewer(item: StatusItem) {
        viewing = item
        viewer.visibility = View.VISIBLE
        viewer.alpha = 0f
        viewer.scaleX = 0.94f
        viewer.scaleY = 0.94f
        viewer.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(200).start()
        viewerSave.text = if (filter == 3 || item.name in savedSet) "\u2713 Saved" else "Save"
        if (item.video) {
            viewerImage.visibility = View.GONE
            viewerVideo.visibility = View.VISIBLE
            viewerVideo.setVideoURI(item.uri)
        } else {
            viewerVideo.visibility = View.GONE
            viewerImage.visibility = View.VISIBLE
            viewerImage.setImageBitmap(StatusIO.cachedThumb(item))
            val px = resources.displayMetrics.widthPixels
            work.execute {
                val b = StatusIO.preview(this, item, px) ?: return@execute
                handler.post { if (viewing?.key == item.key) viewerImage.setImageBitmap(b) }
            }
        }
    }

    private fun closeViewer() {
        viewing = null
        viewer.animate().cancel()
        viewerVideo.stopPlayback()
        viewerVideo.visibility = View.GONE
        viewerImage.setImageBitmap(null)
        viewer.visibility = View.GONE
    }

    // ---------- actions ----------

    private fun save(picks: List<StatusItem>) {
        if (picks.isEmpty() || busy) return
        busy = true
        work.execute {
            var ok = 0
            var had = 0
            var fail = 0
            var needPermission = false
            for (x in picks) {
                when (StatusIO.save(this, x)) {
                    StatusIO.Saved.OK -> {
                        ok++
                        StatusRepo.markSaved(this, x.name)
                    }
                    StatusIO.Saved.EXISTS -> {
                        had++
                        StatusRepo.markSaved(this, x.name)
                    }
                    StatusIO.Saved.NEED_PERMISSION -> needPermission = true
                    StatusIO.Saved.FAIL -> fail++
                }
            }
            val s = StatusRepo.savedNames(this)
            handler.post {
                busy = false
                if (isFinishing || isDestroyed) return@post
                if (needPermission && Build.VERSION.SDK_INT < 29) {
                    pendingSave = picks
                    requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), 51)
                    return@post
                }
                savedSet = s
                if (viewing?.let { it.name in s } == true) viewerSave.text = "\u2713 Saved"
                clearSelection()
                toast(
                    when {
                        fail > 0 -> "Saved $ok, $fail failed"
                        ok > 0 -> "Saved $ok to your gallery"
                        had > 0 -> "Already in your gallery"
                        else -> "Couldn't save"
                    }
                )
            }
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != 51) return
        val picks = pendingSave
        pendingSave = null
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED && picks != null) {
            save(picks)
        } else {
            toast("Storage access is needed to save")
        }
    }

    /** [myStatus] true = open WhatsApp to post on the user's own status, false = the share sheet. */
    private fun send(items: List<StatusItem>, myStatus: Boolean) {
        val picks = items.take(20)
        if (picks.isEmpty() || busy) return
        busy = true
        work.execute {
            val files = ArrayList<File>()
            val mimes = ArrayList<String>()
            for (x in picks) {
                val f = StatusIO.toCache(this, x) ?: continue
                files.add(f)
                mimes.add(x.mime)
            }
            handler.post {
                busy = false
                if (isFinishing || isDestroyed) return@post
                val ok = if (myStatus) {
                    StatusShare.toMyStatus(this, files, mimes, picks.first().business)
                } else {
                    StatusShare.any(this, files, mimes)
                }
                if (!ok) toast("Couldn't open that status")
            }
        }
    }

    // ---------- motion ----------

    private fun rise(v: View, delay: Long) {
        v.alpha = 0f
        v.translationY = dp(18).toFloat()
        v.animate().alpha(1f).translationY(0f).setStartDelay(delay).setDuration(260).setInterpolator(DecelerateInterpolator()).start()
    }

    /** A small squeeze while the finger is down. Returns false so the click still happens. */
    private fun press(v: View) {
        v.setOnTouchListener { view, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> view.animate().scaleX(0.94f).scaleY(0.94f).setDuration(80).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> view.animate().scaleX(1f).scaleY(1f).setDuration(140).start()
            }
            false
        }
    }

    /** One light sweep across the title when the screen opens. */
    private fun shine(t: TextView) {
        t.post {
            val w = t.width.toFloat()
            if (w <= 0f) return@post
            val g = LinearGradient(0f, 0f, w, 0f, intArrayOf(Color.WHITE, Pal.CYAN, Pal.PURPLE, Color.WHITE), null, Shader.TileMode.CLAMP)
            val m = Matrix()
            t.paint.shader = g
            ValueAnimator.ofFloat(-w, w).apply {
                duration = 1400
                addUpdateListener {
                    m.setTranslate(it.animatedValue as Float, 0f)
                    g.setLocalMatrix(m)
                    t.invalidate()
                }
                start()
            }
        }
    }

    // ---------- small helpers ----------

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun text(s: String, size: Float, color: Int, bold: Boolean): TextView {
        val t = TextView(this)
        t.text = s
        t.textSize = size
        t.setTextColor(color)
        if (bold) t.typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        return t
    }

    private fun round(color: Int, radius: Int, stroke: Int?): GradientDrawable {
        val g = GradientDrawable()
        g.setColor(color)
        g.cornerRadius = dp(radius).toFloat()
        if (stroke != null) g.setStroke(dp(1), stroke)
        return g
    }

    private fun primary(): GradientDrawable {
        val g = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(Pal.CYAN, Pal.PURPLE))
        g.cornerRadius = dp(22).toFloat()
        return g
    }

    private fun button(s: String, filled: Boolean, onClick: () -> Unit): TextView {
        val t = text(s, 13f, Color.WHITE, true)
        t.gravity = Gravity.CENTER
        t.maxLines = 1
        t.setPadding(dp(14), dp(10), dp(14), dp(10))
        t.background = if (filled) primary() else round(Pal.CARD, 22, Pal.STROKE)
        t.setOnClickListener { onClick() }
        press(t)
        return t
    }

    private fun paintChips() {
        chips.forEachIndexed { i, t ->
            t.background = if (i == filter) primary() else round(Pal.CARD, 22, Pal.STROKE)
            t.setTextColor(if (i == filter) Color.WHITE else Pal.MUTED)
        }
    }

    private fun iconButton(res: Int, label: String, onClick: () -> Unit): ImageView {
        val v = ImageView(this)
        v.setImageResource(res)
        v.setColorFilter(Color.WHITE)
        v.setPadding(dp(10), dp(10), dp(10), dp(10))
        v.background = round(Pal.CARD, 22, Pal.STROKE)
        v.contentDescription = label
        v.setOnClickListener { onClick() }
        press(v)
        return v
    }
}
