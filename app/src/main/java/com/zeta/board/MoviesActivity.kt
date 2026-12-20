package com.zeta.board

import android.app.Activity
import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import java.net.URLEncoder
import java.util.concurrent.Executors

/**
 * Movies: browse trending / popular / top rated / upcoming, search, see details (story, cast, trailer,
 * where to watch) and keep a My List. Data comes from TMDB. It tells you clearly when internet is off
 * and shows saved pages meanwhile. It never downloads or streams movie files.
 */
class MoviesActivity : Activity() {

    private val dens: Float by lazy { resources.displayMetrics.density }
    private fun dp(v: Int): Int = (v * dens).toInt()
    private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    private val ui = Handler(Looper.getMainLooper())
    private val pool = Executors.newFixedThreadPool(3)

    private val chipNames = listOf("Trending", "Popular", "Top Rated", "Upcoming", "In Cinemas", "My List")
    private val chipViews = ArrayList<TextView>()

    private lateinit var grid: GridView
    private lateinit var adapter: PosterAdapter
    private lateinit var skeleton: Skeleton
    private lateinit var stateView: StateView
    private lateinit var banner: NetBanner
    private lateinit var search: EditText
    private lateinit var clearBtn: TextView
    private lateinit var sectionTv: TextView
    private lateinit var detail: DetailPage
    private lateinit var watcher: NetWatcher

    private val items = ArrayList<Movie>()
    private var saved = HashSet<Int>()
    private var chipMode = 0
    private var mode = 0 // 0..4 chips, 5 My List, 6 search
    private var query = ""
    private var page = 0
    private var totalPages = 1
    private var loading = false
    private var gen = 0
    private var lastOff = false
    private var showingCached = false
    private var suppress = false
    private var moreFailed = false
    private var searchRun: Runnable? = null
    private var cols = 3
    private var lastRecover = 0L
    private var lastAnim = -1
    private var player: TrailerPlayer? = null

    // ------------------------------------------------------------ screen

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Pal.BG
        window.navigationBarColor = Pal.BG
        saved = MyList.ids(this)
        cols = (resources.configuration.screenWidthDp / 118).coerceIn(2, 5)

        val root = FrameLayout(this)
        root.setBackgroundColor(Pal.BG)

        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(14), dp(10), dp(14), 0)
        col.addView(topBar(), LinearLayout.LayoutParams(MATCH, WRAP))
        col.addView(searchBar(), LinearLayout.LayoutParams(MATCH, WRAP).also { it.topMargin = dp(10) })
        col.addView(chipRow(), LinearLayout.LayoutParams(MATCH, WRAP).also { it.topMargin = dp(10) })
        sectionTv = TextView(this)
        sectionTv.setTextColor(Color.WHITE)
        sectionTv.textSize = 15.5f
        sectionTv.typeface = Typeface.DEFAULT_BOLD
        sectionTv.maxLines = 1
        sectionTv.ellipsize = TextUtils.TruncateAt.END
        sectionTv.setPadding(dp(2), 0, dp(2), 0)
        col.addView(sectionTv, LinearLayout.LayoutParams(MATCH, WRAP).also { it.topMargin = dp(16) })

        banner = NetBanner(this) { retryNow() }

        val content = FrameLayout(this)
        grid = GridView(this)
        grid.numColumns = cols
        grid.horizontalSpacing = dp(8)
        grid.verticalSpacing = dp(10)
        grid.stretchMode = GridView.STRETCH_COLUMN_WIDTH
        grid.setPadding(0, dp(10), 0, dp(24))
        grid.clipToPadding = false
        grid.setSelector(android.R.color.transparent)
        grid.isVerticalScrollBarEnabled = false
        adapter = PosterAdapter()
        grid.adapter = adapter
        grid.setOnItemClickListener { _, v, pos, _ ->
            if (pos in 0 until items.size) {
                tick(v)
                hideKeyboard()
                detail.show(items[pos])
            }
        }
        grid.setOnItemLongClickListener { _, v, pos, _ ->
            if (pos in 0 until items.size) {
                tick(v, HapticFeedbackConstants.LONG_PRESS)
                toggleSaved(items[pos])
                adapter.notifyDataSetChanged()
                if (mode == 5) showMyList()
            }
            true
        }
        grid.setOnScrollListener(object : AbsListView.OnScrollListener {
            override fun onScrollStateChanged(view: AbsListView?, scrollState: Int) {}
            override fun onScroll(view: AbsListView?, first: Int, visible: Int, total: Int) {
                if (total > 0 && mode != 5 && first + visible >= total - 6) loadNext()
            }
        })
        content.addView(grid, FrameLayout.LayoutParams(MATCH, MATCH))

        skeleton = Skeleton(this, cols, 3)
        skeleton.setPadding(0, dp(10), 0, 0)
        skeleton.visibility = View.GONE
        content.addView(skeleton, FrameLayout.LayoutParams(MATCH, WRAP))

        stateView = StateView(this) { retryNow() }
        content.addView(stateView, FrameLayout.LayoutParams(MATCH, MATCH))

        col.addView(content, LinearLayout.LayoutParams(MATCH, 0, 1f))
        root.addView(col, FrameLayout.LayoutParams(MATCH, MATCH))

        detail = DetailPage()
        detail.visibility = View.GONE
        root.addView(detail, FrameLayout.LayoutParams(MATCH, MATCH))
        val bl = FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM)
        bl.setMargins(dp(14), 0, dp(14), dp(16))
        root.addView(banner, bl)

        setContentView(root)
        watcher = NetWatcher(this) { st -> onNet(st) }

        paintChips()
        reload()
    }

    override fun onStart() {
        super.onStart()
        watcher.start()
        onNet(Net.state(this))
    }

    override fun onStop() {
        player?.dismiss()
        watcher.stop()
        super.onStop()
    }

    override fun onDestroy() {
        player?.dismiss()
        player = null
        searchRun?.let { ui.removeCallbacks(it) }
        gen++
        pool.shutdownNow()
        super.onDestroy()
    }

    override fun onBackPressed() {
        when {
            detail.open -> detail.back()
            search.text.isNotEmpty() -> search.setText("")
            else -> super.onBackPressed()
        }
    }

    /** A short tick under the finger when something is tapped. */
    private fun tick(v: View?, kind: Int = HapticFeedbackConstants.VIRTUAL_KEY) {
        try {
            v?.performHapticFeedback(kind)
        } catch (e: Exception) {
        }
    }

    private fun playTrailer(key: String, title: String) {
        player?.dismiss()
        val p = TrailerPlayer(this, key, title)
        player = p
        p.show()
    }

    private fun hideKeyboard() {
        try {
            val im = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            im.hideSoftInputFromWindow(search.windowToken, 0)
            search.clearFocus()
        } catch (e: Exception) {
        }
    }

    private fun topBar(): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL

        val back = ImageView(this)
        back.setImageResource(R.drawable.ic_back)
        back.setColorFilter(Color.WHITE)
        back.setPadding(dp(11), dp(11), dp(11), dp(11))
        back.background = GlossDrawable(dp(15).toFloat(), resources.displayMetrics.density)
        back.contentDescription = "Back"
        back.setOnClickListener { onBackPressed() }
        row.addView(back, LinearLayout.LayoutParams(dp(46), dp(46)))

        val names = LinearLayout(this)
        names.orientation = LinearLayout.VERTICAL
        names.setPadding(dp(12), 0, 0, 0)
        val t = TextView(this)
        t.text = "Movies"
        t.setTextColor(Color.WHITE)
        t.textSize = 21f
        t.typeface = Typeface.DEFAULT_BOLD
        val s = TextView(this)
        s.text = "Search, details and where to watch"
        s.setTextColor(Pal.MUTED)
        s.textSize = 12f
        names.addView(t)
        names.addView(s)
        row.addView(names, LinearLayout.LayoutParams(0, WRAP, 1f))

        val badge = FrameLayout(this)
        val bg = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(Pal.CYAN, Pal.PURPLE))
        bg.shape = GradientDrawable.OVAL
        badge.background = bg
        val bi = ImageView(this)
        bi.setImageResource(R.drawable.ic_movie)
        bi.setColorFilter(Color.WHITE)
        badge.addView(bi, FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER))
        row.addView(badge, LinearLayout.LayoutParams(dp(40), dp(40)))

        return row
    }

    private fun searchBar(): View {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.HORIZONTAL
        box.gravity = Gravity.CENTER_VERTICAL
        box.setPadding(dp(14), 0, dp(6), 0)
        box.background = mvRound(Pal.CARD, dp(26).toFloat(), Pal.STROKE, 1)

        val ic = ImageView(this)
        ic.setImageResource(R.drawable.ic_search)
        ic.setColorFilter(Pal.MUTED)
        box.addView(ic, LinearLayout.LayoutParams(dp(20), dp(20)))

        search = EditText(this)
        search.hint = "Search movies\u2026"
        search.setHintTextColor(Pal.MUTED)
        search.setTextColor(Color.WHITE)
        search.textSize = 15f
        search.background = null
        search.setSingleLine(true)
        search.inputType = InputType.TYPE_CLASS_TEXT
        search.imeOptions = EditorInfo.IME_ACTION_SEARCH
        search.setPadding(dp(10), dp(14), dp(8), dp(14))
        search.setOnEditorActionListener { _, id, _ ->
            if (id == EditorInfo.IME_ACTION_SEARCH) {
                hideKeyboard()
                true
            } else {
                false
            }
        }
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (suppress) return
                val q = s?.toString()?.trim() ?: ""
                clearBtn.visibility = if (q.isEmpty()) View.GONE else View.VISIBLE
                searchRun?.let { ui.removeCallbacks(it) }
                val r = Runnable {
                    if (q.isEmpty()) {
                        if (mode == 6) {
                            mode = chipMode
                            paintChips()
                            reload()
                        }
                    } else {
                        mode = 6
                        query = q
                        paintChips()
                        reload()
                    }
                }
                searchRun = r
                ui.postDelayed(r, 450)
            }
        })
        box.addView(search, LinearLayout.LayoutParams(0, WRAP, 1f))

        clearBtn = TextView(this)
        clearBtn.text = "\u2715"
        clearBtn.setTextColor(Pal.MUTED)
        clearBtn.textSize = 16f
        clearBtn.gravity = Gravity.CENTER
        clearBtn.visibility = View.GONE
        clearBtn.setOnClickListener { search.setText("") }
        box.addView(clearBtn, LinearLayout.LayoutParams(dp(40), dp(40)))
        return box
    }

    private fun chipRow(): View {
        val hs = HorizontalScrollView(this)
        hs.isHorizontalScrollBarEnabled = false
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        for ((i, name) in chipNames.withIndex()) {
            val c = TextView(this)
            c.text = name
            c.textSize = 13.5f
            c.typeface = Typeface.DEFAULT_BOLD
            c.gravity = Gravity.CENTER
            c.setPadding(dp(16), dp(9), dp(16), dp(9))
            c.setOnClickListener { pickChip(i) }
            chipViews.add(c)
            val lp = LinearLayout.LayoutParams(WRAP, WRAP)
            lp.rightMargin = dp(8)
            row.addView(c, lp)
        }
        hs.addView(row)
        return hs
    }

    private fun paintChips() {
        for ((i, c) in chipViews.withIndex()) {
            val on = mode == i
            if (on) {
                c.background = GlossDrawable(dp(13).toFloat(), resources.displayMetrics.density, intArrayOf(Pal.CYAN, Pal.PURPLE))
                c.setTextColor(Color.WHITE)
            } else {
                c.background = GlossDrawable(dp(13).toFloat(), resources.displayMetrics.density)
                c.setTextColor(Pal.MUTED)
            }
            if (i == chipNames.size - 1) {
                c.setCompoundDrawablesRelative(
                    mvIcon(this, R.drawable.ic_heart_fill, if (on) Color.WHITE else MV_RED, dp(14)), null, null, null
                )
                c.compoundDrawablePadding = dp(6)
            }
        }
    }

    private fun pickChip(i: Int) {
        val cv = chipViews[i]
        tick(cv)
        cv.animate().cancel()
        cv.scaleX = 0.9f
        cv.scaleY = 0.9f
        cv.animate().scaleX(1f).scaleY(1f).setDuration(260)
            .setInterpolator(android.view.animation.OvershootInterpolator(3f)).start()
        chipMode = i
        mode = i
        if (search.text.isNotEmpty()) {
            suppress = true
            search.setText("")
            suppress = false
            clearBtn.visibility = View.GONE
        }
        searchRun?.let { ui.removeCallbacks(it) }
        hideKeyboard()
        paintChips()
        reload()
    }

    // ------------------------------------------------------------ list

    private inner class PosterAdapter : BaseAdapter() {
        override fun getCount(): Int = items.size
        override fun getItem(position: Int): Any = items[position]
        override fun getItemId(position: Int): Long = items[position].id.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val cell = (convertView as? PosterCell) ?: PosterCell(this@MoviesActivity)
            val m = items[position]
            cell.bind(m, saved.contains(m.id))
            if (position > lastAnim) {
                // a poster that shows for the first time slides up, one after the other
                lastAnim = position
                cell.enter((position % cols) * 50L + minOf(position / cols, 4) * 60L)
            }
            return cell
        }
    }

    private fun toggleSaved(m: Movie) {
        val now = MyList.toggle(this, m)
        saved = MyList.ids(this)
        Toast.makeText(this, if (now) "Added to My List" else "Removed from My List", Toast.LENGTH_SHORT).show()
    }

    private fun retryNow() {
        if (detail.open) detail.retryIfFailed() else reload()
        syncBanner()
    }

    /** Shows the "no internet" card while there is no internet and something on screen needs it. It stays until internet is back. */
    private fun syncBanner(forceOffline: Boolean = false) {
        val st = Net.state(this)
        val off = Net.isOff(st) || forceOffline
        val needed = detail.open || (mode != 5 && items.isNotEmpty())
        if (off && needed) {
            val shown = if (Net.isOff(st) || st == NetState.NO_INTERNET) st else NetState.NO_NETWORK
            banner.offline(
                Net.title(shown),
                if (detail.open) "Some details may be missing until you are back online."
                else "Showing saved movies. We'll refresh when you're back online."
            )
        } else if (off && banner.isOffline) {
            banner.hide()
        }
    }

    private fun updateSection() {
        sectionTv.text = when (mode) {
            0 -> "Trending this week"
            1 -> "Popular right now"
            2 -> "All-time top rated"
            3 -> "Coming soon"
            4 -> "Now in cinemas"
            5 -> if (items.isNotEmpty()) "My List  \u2022  " + items.size else "My List"
            else -> "Results for \u201C$query\u201D"
        }
    }

    private fun reload() {
        gen++
        lastAnim = -1
        items.clear()
        adapter.notifyDataSetChanged()
        page = 0
        totalPages = 1
        loading = false
        showingCached = false
        moreFailed = false
        stateView.hide()
        updateSection()
        if (mode == 5) {
            showMyList()
            syncBanner()
            return
        }
        if (!Tmdb.ready) {
            skeleton.visibility = View.GONE
            stateView.show(
                StateView.Kind.ERROR, "Movies isn't set up yet",
                "This build has no TMDB key. Add a free TMDB key (TMDB_KEY) and build again.", false
            )
            return
        }
        skeleton.visibility = View.VISIBLE
        loadNext()
    }

    private fun showMyList() {
        skeleton.visibility = View.GONE
        items.clear()
        items.addAll(MyList.all(this))
        saved = MyList.ids(this)
        adapter.notifyDataSetChanged()
        grid.setSelection(0)
        page = 1
        totalPages = 1
        updateSection()
        if (items.isEmpty()) {
            stateView.show(
                StateView.Kind.EMPTY, "Your list is empty",
                "Open a movie and tap My List, or press and hold any poster, to keep it here. It works without internet.",
                false
            )
        } else {
            stateView.hide()
        }
    }

    private fun request(next: Int): Pair<String, String> = when (mode) {
        1 -> Pair("/movie/popular", "page=$next")
        2 -> Pair("/movie/top_rated", "page=$next")
        3 -> Pair("/movie/upcoming", "page=$next")
        4 -> Pair("/movie/now_playing", "page=$next")
        6 -> Pair("/search/movie", "query=" + URLEncoder.encode(query, "UTF-8") + "&include_adult=false&page=$next")
        else -> Pair("/trending/movie/week", "page=$next")
    }

    private fun loadNext() {
        if (loading || mode == 5 || page >= totalPages || !Tmdb.ready || moreFailed) return
        loading = true
        val myGen = gen
        val next = page + 1
        val (path, q) = request(next)
        val app = applicationContext
        try {
            pool.execute {
                val f = Tmdb.get(app, path, q)
                ui.post {
                    if (!isDestroyed && myGen == gen) onFetched(f, next)
                }
            }
        } catch (e: Exception) {
            loading = false
        }
    }

    private fun onFetched(f: Fetch, pg: Int) {
        loading = false
        skeleton.visibility = View.GONE
        val j = f.json
        if (j == null) {
            if (pg == 1) {
                showFailure(f.error ?: "server")
            } else {
                if (!moreFailed) Toast.makeText(this, "Couldn't load more movies", Toast.LENGTH_SHORT).show()
                moreFailed = true
            }
            return
        }
        page = pg
        totalPages = j.optInt("total_pages", 1).coerceIn(1, 500)
        val arr = j.optJSONArray("results") ?: JSONArray()
        val have = HashSet<Int>()
        for (m in items) have.add(m.id)
        for (i in 0 until arr.length()) {
            val m = arr.optJSONObject(i)?.let { Movie.fromTmdb(it) } ?: continue
            if (have.add(m.id)) items.add(m)
        }
        adapter.notifyDataSetChanged()
        if (pg == 1) grid.setSelection(0)

        if (items.isEmpty()) {
            val what = if (mode == 6) "No movies match \u201C$query\u201D" else "No movies to show"
            stateView.show(StateView.Kind.EMPTY, what, "Try another name or check the spelling.", false)
        } else {
            stateView.hide()
        }

        showingCached = f.cached && f.error != null
        val st = Net.state(this)
        if (f.error == "timeout" && f.cached) {
            banner.offline("Connection is slow", "Showing saved movies. Tap Retry to try again.")
        } else if (f.error == null && !Net.isOff(st)) {
            if (banner.isOffline) banner.online()
        } else {
            syncBanner(f.cached && f.error == "offline")
        }
    }

    private fun showFailure(err: String) {
        banner.hide()
        val st = Net.state(this)
        when (err) {
            "offline" -> stateView.show(StateView.Kind.OFFLINE, Net.title(st), Net.hint(st), true)
            "timeout" -> stateView.show(
                StateView.Kind.ERROR, "Taking too long",
                "The movie server didn't answer in time. Check your connection and try again.", true
            )
            "key" -> stateView.show(
                StateView.Kind.ERROR, "Movies isn't set up yet",
                "The TMDB key in this build is missing or was not accepted.", false
            )
            else -> stateView.show(
                StateView.Kind.ERROR, "Something went wrong",
                "We couldn't load movies right now. Please try again in a moment.", true
            )
        }
        syncBanner()
    }

    private fun onNet(st: NetState) {
        if (isDestroyed) return
        if (Net.isOff(st)) {
            lastOff = true
            if (stateView.showing && stateView.kind == StateView.Kind.OFFLINE) {
                stateView.show(StateView.Kind.OFFLINE, Net.title(st), Net.hint(st), true)
            }
            syncBanner()
        } else if (st == NetState.ONLINE) {
            // real internet is back: clear the warning card and load again whatever was waiting for it
            val stuck = lastOff || banner.isOffline || showingCached || moreFailed ||
                (stateView.showing && stateView.kind != StateView.Kind.EMPTY && Tmdb.ready)
            val now = System.currentTimeMillis()
            if (stuck && now - lastRecover > 3000L) {
                lastRecover = now
                lastOff = false
                banner.online()
                if (mode != 5 && (stateView.showing || showingCached)) {
                    reload()
                } else if (moreFailed) {
                    moreFailed = false
                    loadNext()
                }
                detail.retryIfFailed()
            }
        }
    }

    // ------------------------------------------------------------ detail page

    private inner class DetailPage : FrameLayout(this@MoviesActivity) {
        private val scroll = ScrollView(this@MoviesActivity)
        private val body = LinearLayout(this@MoviesActivity)
        private val stack = ArrayList<Movie>()
        private val pulses = ArrayList<ValueAnimator>()
        private var curGen = 0
        private var heartIc: ImageView? = null
        private var failed = false
        private var curMovie: Movie? = null
        private var shownId = -1
        private var listBtn: ActionPill? = null
        var open = false
            private set

        init {
            setBackgroundColor(Pal.BG)
            isClickable = true
            scroll.isVerticalScrollBarEnabled = false
            body.orientation = LinearLayout.VERTICAL
            scroll.addView(body, ViewGroup.LayoutParams(MATCH, WRAP))
            addView(scroll, LayoutParams(MATCH, MATCH))
        }

        fun show(m: Movie) {
            stack.add(m)
            if (!open) {
                open = true
                visibility = View.VISIBLE
                translationY = resources.displayMetrics.heightPixels.toFloat()
                animate().cancel()
                animate().translationY(0f).setDuration(280).setInterpolator(DecelerateInterpolator()).start()
            }
            render(m, null, null)
            fetch(m)
            syncBanner()
        }

        /** Called when internet is back: loads the details again if they had failed. */
        fun retryIfFailed() {
            val m = curMovie
            if (open && failed && m != null) {
                render(m, null, null)
                fetch(m)
            }
        }

        fun back() {
            if (!open) return
            if (stack.size > 1) {
                stack.removeAt(stack.size - 1)
                val m = stack[stack.size - 1]
                render(m, null, null)
                fetch(m)
            } else {
                close()
            }
        }

        private fun close() {
            open = false
            stack.clear()
            curGen++
            stopPulses()
            animate().cancel()
            animate().translationY(resources.displayMetrics.heightPixels.toFloat()).setDuration(220).withEndAction {
                if (!open) visibility = View.GONE
            }.start()
            saved = MyList.ids(this@MoviesActivity)
            adapter.notifyDataSetChanged()
            if (mode == 5) showMyList()
            syncBanner()
        }

        private fun stopPulses() {
            for (a in pulses) a.cancel()
            pulses.clear()
        }

        private fun pulse(v: View) {
            val a = ValueAnimator.ofFloat(0.35f, 0.9f)
            a.duration = 750
            a.repeatMode = ValueAnimator.REVERSE
            a.repeatCount = ValueAnimator.INFINITE
            a.addUpdateListener { v.alpha = it.animatedValue as Float }
            a.start()
            pulses.add(a)
        }

        private fun fetch(m: Movie) {
            val myGen = ++curGen
            val app = applicationContext
            val region = Tmdb.region()
            try {
                pool.execute {
                    val f = Tmdb.get(app, "/movie/${m.id}", "append_to_response=credits,videos,similar,watch/providers")
                    val d = f.json?.let {
                        try {
                            Detail.parse(it, region)
                        } catch (e: Exception) {
                            null
                        }
                    }
                    ui.post {
                        if (!isDestroyed && open && myGen == curGen) render(m, d, if (d == null) (f.error ?: "server") else null)
                    }
                }
            } catch (e: Exception) {
            }
        }

        private fun text(s: String, size: Float, color: Int, bold: Boolean = false): TextView {
            val t = TextView(this@MoviesActivity)
            t.text = s
            t.textSize = size
            t.setTextColor(color)
            if (bold) t.typeface = Typeface.DEFAULT_BOLD
            return t
        }

        private fun heading(s: String): View {
            val ctx = this@MoviesActivity
            val row = LinearLayout(ctx)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.setPadding(dp(16), dp(24), dp(16), dp(10))
            val bar = View(ctx)
            val bg = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Pal.CYAN, Pal.PURPLE))
            bg.cornerRadius = dp(2).toFloat()
            bar.background = bg
            row.addView(bar, LinearLayout.LayoutParams(dp(4), dp(18)))
            val t = text(s, 17f, Color.WHITE, true)
            t.setPadding(dp(10), 0, 0, 0)
            row.addView(t, LinearLayout.LayoutParams(WRAP, WRAP))
            return row
        }

        private fun toggle(m: Movie) {
            toggleSaved(m)
            heartIc?.let { paintHeart(it, saved.contains(m.id), true) }
            listBtn?.let { paintList(it, saved.contains(m.id)) }
        }

        private fun circle(content: View, backdrop: ImageView?, glass: MutableList<View>, onClick: () -> Unit): FrameLayout {
            val f = FrameLayout(this@MoviesActivity)
            f.background = GlossDrawable(dp(14).toFloat(), resources.displayMetrics.density)
            glass.add(f)
            f.setOnClickListener {
                tick(f)
                onClick()
            }
            f.addView(content, LayoutParams(MATCH, MATCH))
            return f
        }

        private fun pill(label: String, icon: Int, filled: Boolean, on: Boolean, onClick: () -> Unit): ActionPill {
            val b = ActionPill(this@MoviesActivity, filled)
            b.set(label, icon, Color.WHITE)
            b.alpha = if (on) 1f else 0.45f
            if (on) b.setOnClickListener {
                tick(b)
                onClick()
            }
            return b
        }

        private fun paintHeart(v: ImageView, on: Boolean, pop: Boolean) {
            v.setImageResource(if (on) R.drawable.ic_heart_fill else R.drawable.ic_heart)
            v.setColorFilter(if (on) MV_RED else Color.WHITE)
            if (pop) {
                v.animate().cancel()
                v.scaleX = 0.6f
                v.scaleY = 0.6f
                v.animate().scaleX(1f).scaleY(1f).setDuration(320)
                    .setInterpolator(android.view.animation.OvershootInterpolator(3.5f)).start()
            }
        }

        private fun paintList(b: ActionPill, inList: Boolean) {
            b.set(
                if (inList) "In My List" else "My List",
                if (inList) R.drawable.ic_heart_fill else R.drawable.ic_heart,
                if (inList) MV_RED else Color.WHITE
            )
        }

        private fun openTrailer(key: String) {
            playTrailer(key, curMovie?.title ?: "")
        }

        private fun render(m: Movie, d: Detail?, err: String?) {
            stopPulses()
            curMovie = m
            failed = d == null && err != null
            body.removeAllViews()
            val ctx = this@MoviesActivity

            // picture header with back and heart
            val head = FrameLayout(ctx)
            // the picture box has the same shape as the picture (16:9), so the whole photo is shown, not a cut-out
            val hasBd = m.backdrop != null
            val headH = (resources.displayMetrics.widthPixels * 9f / 16f).toInt().coerceIn(dp(190), dp(320))
            val bd = ImageView(ctx)
            // a movie with no wide picture shows its whole poster in the middle instead of a zoomed piece of it
            bd.scaleType = if (hasBd) ImageView.ScaleType.CENTER_CROP else ImageView.ScaleType.FIT_CENTER
            bd.setBackgroundColor(Pal.TILE)
            val glass = ArrayList<View>()
            MovieImages.load(ctx, Tmdb.img(if (hasBd) "w1280" else "w500", m.backdrop ?: m.poster), bd) {
                for (g in glass) g.invalidate()
            }
            head.addView(bd, FrameLayout.LayoutParams(MATCH, MATCH))
            val fade = View(ctx)
            fade.background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.argb(120, 0, 0, 0), Color.TRANSPARENT, Pal.BG)
            )
            head.addView(fade, FrameLayout.LayoutParams(MATCH, MATCH))

            val backIc = ImageView(ctx)
            backIc.setImageResource(R.drawable.ic_back)
            backIc.setColorFilter(Color.WHITE)
            backIc.setPadding(dp(11), dp(11), dp(11), dp(11))
            val backBtn = circle(backIc, if (hasBd) bd else null, glass) { back() }
            val blp = FrameLayout.LayoutParams(dp(44), dp(44), Gravity.TOP or Gravity.START)
            blp.setMargins(dp(14), dp(14), 0, 0)
            head.addView(backBtn, blp)

            val hi = ImageView(ctx)
            hi.setPadding(dp(11), dp(11), dp(11), dp(11))
            paintHeart(hi, saved.contains(m.id), false)
            heartIc = hi
            val heartWrap = circle(hi, if (hasBd) bd else null, glass) { toggle(m) }
            val hlp = FrameLayout.LayoutParams(dp(44), dp(44), Gravity.TOP or Gravity.END)
            hlp.setMargins(0, dp(14), dp(14), 0)
            head.addView(heartWrap, hlp)
            // big play button in the middle of the picture when there is a trailer
            val tk = d?.trailerKey
            if (tk != null) {
                val pb = FrameLayout(ctx)
                val pg = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(Pal.CYAN, Pal.PURPLE))
                pg.shape = GradientDrawable.OVAL
                pg.setStroke(dp(2), Color.argb(150, 255, 255, 255))
                pb.background = pg
                pb.elevation = dp(8).toFloat()
                pb.contentDescription = "Play trailer"
                val pi = ImageView(ctx)
                pi.setImageResource(R.drawable.ic_play)
                pi.setColorFilter(Color.WHITE)
                val pilp = FrameLayout.LayoutParams(dp(28), dp(28), Gravity.CENTER)
                pilp.leftMargin = dp(3)
                pb.addView(pi, pilp)
                pb.setOnClickListener {
                    tick(pb)
                    openTrailer(tk)
                }
                head.addView(pb, FrameLayout.LayoutParams(dp(58), dp(58), Gravity.CENTER))
                val br = ValueAnimator.ofFloat(1f, 1.09f)
                br.duration = 900
                br.repeatMode = ValueAnimator.REVERSE
                br.repeatCount = ValueAnimator.INFINITE
                br.addUpdateListener {
                    val v = it.animatedValue as Float
                    pb.scaleX = v
                    pb.scaleY = v
                }
                br.start()
                pulses.add(br)
            }
            body.addView(head, LinearLayout.LayoutParams(MATCH, headH))

            // poster + title + facts
            val info = LinearLayout(ctx)
            info.orientation = LinearLayout.HORIZONTAL
            info.setPadding(dp(16), 0, dp(16), 0)
            // the whole poster as a clean card
            info.clipChildren = false
            info.clipToPadding = false
            val poster = PosterPic(ctx)
            MovieImages.load(ctx, Tmdb.img("w342", m.poster), poster.image)
            val plp = LinearLayout.LayoutParams(dp(112), WRAP)
            // the poster sits below the picture (it no longer covers a part of it), so both are seen whole
            plp.topMargin = dp(16)
            info.addView(poster, plp)

            val facts = LinearLayout(ctx)
            facts.orientation = LinearLayout.VERTICAL
            facts.setPadding(dp(14), dp(14), 0, 0)
            val title = text(m.title, 21f, Color.WHITE, true)
            title.maxLines = 3
            title.ellipsize = TextUtils.TruncateAt.END
            facts.addView(title)
            val bits = ArrayList<String>()
            if (m.year.isNotEmpty()) bits.add(m.year)
            if (d != null && d.runtime > 0) bits.add((d.runtime / 60).toString() + "h " + (d.runtime % 60) + "m")
            if (bits.isNotEmpty()) {
                val meta = text(bits.joinToString("  \u2022  "), 13f, Pal.MUTED)
                meta.setPadding(0, dp(4), 0, 0)
                facts.addView(meta)
            }
            if (m.rating > 0.0) {
                val rr = LinearLayout(ctx)
                rr.orientation = LinearLayout.HORIZONTAL
                rr.gravity = Gravity.CENTER_VERTICAL
                rr.addView(RatingRing(ctx, m.rating), LinearLayout.LayoutParams(dp(46), dp(46)))
                val rt = text("Audience\nscore", 11.5f, Pal.MUTED)
                rt.setPadding(dp(8), 0, 0, 0)
                rr.addView(rt, LinearLayout.LayoutParams(WRAP, WRAP))
                facts.addView(rr, LinearLayout.LayoutParams(WRAP, WRAP).also { it.topMargin = dp(10) })
            }
            if (d != null && d.genres.isNotEmpty()) {
                val gs = HorizontalScrollView(ctx)
                gs.isHorizontalScrollBarEnabled = false
                val pr = LinearLayout(ctx)
                for (gn in d.genres) {
                    val pill = text(gn, 11.5f, Pal.CYAN, true)
                    pill.setPadding(dp(10), dp(4), dp(10), dp(4))
                    pill.background = mvRound(Color.argb(36, 34, 211, 238), dp(12).toFloat(), Color.argb(90, 34, 211, 238), 1)
                    pr.addView(pill, LinearLayout.LayoutParams(WRAP, WRAP).also { it.rightMargin = dp(6) })
                }
                gs.addView(pr)
                facts.addView(gs, LinearLayout.LayoutParams(MATCH, WRAP).also { it.topMargin = dp(10) })
            }
            info.addView(facts, LinearLayout.LayoutParams(0, WRAP, 1f))
            body.addView(info, LinearLayout.LayoutParams(MATCH, WRAP))

            // actions
            val acts = LinearLayout(ctx)
            acts.orientation = LinearLayout.HORIZONTAL
            acts.setPadding(dp(16), dp(16), dp(16), 0)
            val key = d?.trailerKey
            val trailerLabel = if (d == null && err == null) "Trailer\u2026" else if (key != null) "Trailer" else "No trailer"
            val trailer = pill(trailerLabel, R.drawable.ic_play, true, key != null) {
                if (key != null) openTrailer(key)
            }
            acts.addView(trailer, LinearLayout.LayoutParams(0, WRAP, 1.15f))
            val lb = pill("", R.drawable.ic_heart, false, true) { toggle(m) }
            paintList(lb, saved.contains(m.id))
            listBtn = lb
            acts.addView(lb, LinearLayout.LayoutParams(0, WRAP, 1f).also { it.leftMargin = dp(8) })
            val share = pill("Share", R.drawable.ic_share, false, true) {
                val send = Intent(Intent.ACTION_SEND)
                send.type = "text/plain"
                val yr = if (m.year.isNotEmpty()) " (" + m.year + ")" else ""
                send.putExtra(Intent.EXTRA_TEXT, m.title + yr + "\nhttps://www.themoviedb.org/movie/" + m.id)
                try {
                    startActivity(Intent.createChooser(send, "Share movie"))
                } catch (e: Exception) {
                }
            }
            acts.addView(share, LinearLayout.LayoutParams(0, WRAP, 0.85f).also { it.leftMargin = dp(8) })
            body.addView(acts, LinearLayout.LayoutParams(MATCH, WRAP))

            // problem loading the details
            if (d == null && err != null) {
                val st = Net.state(ctx)
                val offline = err == "offline"
                val card = LinearLayout(ctx)
                card.orientation = LinearLayout.HORIZONTAL
                card.gravity = Gravity.CENTER_VERTICAL
                card.setPadding(dp(12), dp(10), dp(12), dp(10))
                card.background = mvRound(Color.parseColor("#3A1424"), dp(16).toFloat(), MV_RED, 1)
                val ic3 = Icon3D(ctx)
                ic3.kind = if (offline) Icon3D.Kind.OFFLINE else Icon3D.Kind.WARN
                card.addView(ic3, LinearLayout.LayoutParams(dp(54), dp(54)))
                val tx = LinearLayout(ctx)
                tx.orientation = LinearLayout.VERTICAL
                tx.setPadding(dp(10), 0, dp(8), 0)
                tx.addView(text(if (offline) Net.title(st) else "Couldn't load the details", 13.5f, Color.WHITE, true))
                tx.addView(text(if (offline) "Showing basic info only. Details need internet." else "Please try again in a moment.", 11.5f, Color.parseColor("#E6D9F2")))
                card.addView(tx, LinearLayout.LayoutParams(0, WRAP, 1f))
                val retry = text("Retry", 12.5f, Color.WHITE, true)
                retry.setPadding(dp(12), dp(7), dp(12), dp(7))
                retry.background = GlossDrawable(dp(12).toFloat(), resources.displayMetrics.density)
                retry.setOnClickListener {
                    render(m, null, null)
                    fetch(m)
                }
                card.addView(retry)
                body.addView(card, LinearLayout.LayoutParams(MATCH, WRAP).also {
                    it.setMargins(dp(16), dp(14), dp(16), 0)
                })
            }

            // story
            val story = (d?.overview?.takeIf { it.isNotBlank() } ?: m.overview)
            if (d != null && d.tagline.isNotBlank()) {
                val tl = text("\u201C" + d.tagline + "\u201D", 13.5f, Pal.CYAN)
                tl.typeface = Typeface.create(Typeface.DEFAULT, Typeface.ITALIC)
                tl.setPadding(dp(16), dp(18), dp(16), 0)
                body.addView(tl)
            }
            body.addView(heading("Story"))
            if (story.isNotBlank()) {
                val st = text(story, 14f, Color.parseColor("#E6E1F7"))
                st.setLineSpacing(0f, 1.2f)
                st.setPadding(dp(16), 0, dp(16), 0)
                body.addView(st)
                if (story.length > 240) {
                    st.maxLines = 5
                    st.ellipsize = TextUtils.TruncateAt.END
                    val more = text("Read more", 13f, Pal.CYAN, true)
                    more.setPadding(dp(16), dp(8), dp(16), dp(2))
                    more.setOnClickListener {
                        if (st.maxLines == 5) {
                            st.maxLines = Int.MAX_VALUE
                            more.text = "Show less"
                        } else {
                            st.maxLines = 5
                            more.text = "Read more"
                        }
                    }
                    body.addView(more)
                }
            } else {
                val st = text("No story has been added for this movie yet.", 13.5f, Pal.MUTED)
                st.setPadding(dp(16), 0, dp(16), 0)
                body.addView(st)
            }

            val storyEnd = body.childCount
            if (d == null && err == null) {
                // loading placeholders for the rest
                for (w in intArrayOf(70, 90, 55)) {
                    val bar = ShimmerView(ctx, dp(6).toFloat())
                    val lp = LinearLayout.LayoutParams(dp(w * 3), dp(12))
                    lp.setMargins(dp(16), dp(16), 0, 0)
                    body.addView(bar, lp)
                }
            }

            if (d != null) {
                renderWatch(d)
                renderCast(d)
                renderSimilar(d)
            }

            val foot = View(ctx)
            body.addView(foot, LinearLayout.LayoutParams(MATCH, dp(36)))
            // sections slide up one after the other; when the details arrive only the new sections do
            val again = shownId == m.id && d != null
            shownId = m.id
            reveal(if (again) storyEnd else 0)
            scroll.scrollTo(0, 0)
        }

        private fun reveal(from: Int) {
            val n = body.childCount
            for (i in from until n) {
                val v = body.getChildAt(i)
                v.alpha = 0f
                v.translationY = dp(14).toFloat()
                v.animate().alpha(1f).translationY(0f)
                    .setStartDelay(minOf(i - from, 9) * 45L).setDuration(300)
                    .setInterpolator(DecelerateInterpolator()).start()
            }
        }

        private fun renderWatch(d: Detail) {
            val ctx = this@MoviesActivity
            body.addView(heading("Where to watch"))
            if (d.providers.isEmpty()) {
                val t = text("Not listed for streaming, rent or buy in your region yet.", 13.5f, Pal.MUTED)
                t.setPadding(dp(16), 0, dp(16), 0)
                body.addView(t)
                return
            }
            if (d.region != Tmdb.region()) {
                val t = text("Showing availability in " + d.region + " (nothing listed for " + Tmdb.region() + ")", 12f, Pal.MUTED)
                t.setPadding(dp(16), 0, dp(16), dp(6))
                body.addView(t)
            }
            for (kind in listOf("Stream", "Rent", "Buy")) {
                val list = d.providers.filter { it.kind == kind }
                if (list.isEmpty()) continue
                val lab = text(kind.uppercase(), 11f, Pal.CYAN, true)
                lab.letterSpacing = 0.12f
                lab.setPadding(dp(16), dp(10), dp(16), dp(6))
                body.addView(lab)
                val row = LinearLayout(ctx)
                row.orientation = LinearLayout.HORIZONTAL
                row.setPadding(dp(16), 0, dp(8), 0)
                for (p in list) {
                    val cell = LinearLayout(ctx)
                    cell.orientation = LinearLayout.VERTICAL
                    cell.gravity = Gravity.CENTER_HORIZONTAL
                    val logo = ImageView(ctx)
                    logo.scaleType = ImageView.ScaleType.CENTER_CROP
                    logo.background = mvRound(Pal.TILE, dp(12).toFloat())
                    logo.clipToOutline = true
                    logo.outlineProvider = ViewOutlineProvider.BACKGROUND
                    MovieImages.load(ctx, Tmdb.img("w92", p.logo), logo)
                    cell.addView(logo, LinearLayout.LayoutParams(dp(50), dp(50)))
                    val nm = text(p.name, 10.5f, Pal.MUTED)
                    nm.maxLines = 2
                    nm.gravity = Gravity.CENTER
                    nm.ellipsize = TextUtils.TruncateAt.END
                    cell.addView(nm, LinearLayout.LayoutParams(dp(64), WRAP).also { it.topMargin = dp(4) })
                    row.addView(cell, LinearLayout.LayoutParams(dp(68), WRAP))
                }
                val hs = HorizontalScrollView(ctx)
                hs.isHorizontalScrollBarEnabled = false
                hs.addView(row)
                body.addView(hs, LinearLayout.LayoutParams(MATCH, WRAP))
            }
            val link = d.providerLink
            if (link != null) {
                val b = text("See all options  \u2192", 13f, Pal.CYAN, true)
                b.setPadding(dp(16), dp(12), dp(16), 0)
                b.setOnClickListener {
                    try {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)))
                    } catch (e: Exception) {
                    }
                }
                body.addView(b)
            }
        }

        private fun renderCast(d: Detail) {
            if (d.cast.isEmpty()) return
            val ctx = this@MoviesActivity
            body.addView(heading("Cast"))
            val row = LinearLayout(ctx)
            row.orientation = LinearLayout.HORIZONTAL
            row.setPadding(dp(16), 0, dp(8), 0)
            for (c in d.cast) {
                val cell = LinearLayout(ctx)
                cell.orientation = LinearLayout.VERTICAL
                cell.gravity = Gravity.CENTER_HORIZONTAL
                val photo = ImageView(ctx)
                photo.scaleType = ImageView.ScaleType.CENTER_CROP
                val bg = GradientDrawable()
                bg.shape = GradientDrawable.OVAL
                bg.setColor(Pal.TILE)
                photo.background = bg
                photo.clipToOutline = true
                photo.outlineProvider = ViewOutlineProvider.BACKGROUND
                MovieImages.load(ctx, Tmdb.img("w185", c.photo), photo)
                val ring = FrameLayout(ctx)
                val rg = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(Pal.CYAN, Pal.PURPLE))
                rg.shape = GradientDrawable.OVAL
                ring.background = rg
                ring.setPadding(dp(2), dp(2), dp(2), dp(2))
                ring.addView(photo, FrameLayout.LayoutParams(MATCH, MATCH))
                cell.addView(ring, LinearLayout.LayoutParams(dp(72), dp(72)))
                val nm = text(c.name, 11.5f, Color.WHITE, true)
                nm.maxLines = 2
                nm.gravity = Gravity.CENTER
                nm.ellipsize = TextUtils.TruncateAt.END
                cell.addView(nm, LinearLayout.LayoutParams(dp(78), WRAP).also { it.topMargin = dp(6) })
                if (c.role.isNotBlank()) {
                    val rl = text(c.role, 10.5f, Pal.MUTED)
                    rl.maxLines = 2
                    rl.gravity = Gravity.CENTER
                    rl.ellipsize = TextUtils.TruncateAt.END
                    cell.addView(rl, LinearLayout.LayoutParams(dp(78), WRAP))
                }
                row.addView(cell, LinearLayout.LayoutParams(dp(84), WRAP))
            }
            val hs = HorizontalScrollView(ctx)
            hs.isHorizontalScrollBarEnabled = false
            hs.addView(row)
            body.addView(hs, LinearLayout.LayoutParams(MATCH, WRAP))
        }

        private fun renderSimilar(d: Detail) {
            if (d.similar.isEmpty()) return
            val ctx = this@MoviesActivity
            body.addView(heading("You may also like"))
            val row = LinearLayout(ctx)
            row.orientation = LinearLayout.HORIZONTAL
            row.setPadding(dp(16), 0, dp(8), 0)
            for (s in d.similar) {
                val cell = PosterCell(ctx)
                cell.bind(s, saved.contains(s.id))
                cell.setOnClickListener { show(s) }
                row.addView(cell, LinearLayout.LayoutParams(dp(112), WRAP).also { it.rightMargin = dp(10) })
            }
            val hs = HorizontalScrollView(ctx)
            hs.isHorizontalScrollBarEnabled = false
            hs.addView(row)
            body.addView(hs, LinearLayout.LayoutParams(MATCH, WRAP))
        }
    }
}
