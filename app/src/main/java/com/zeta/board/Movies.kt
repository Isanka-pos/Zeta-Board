package com.zeta.board

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.LruCache
import android.widget.ImageView
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.Executors

/** Reads a string from a JSON object; a missing value or a JSON null gives "" (never the text "null"). */
fun JSONObject.str(key: String): String = if (isNull(key)) "" else optString(key, "")

class Movie(
    val id: Int,
    val title: String,
    val year: String,
    val rating: Double,
    val poster: String?,
    val backdrop: String?,
    val overview: String
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("title", title).put("year", year).put("rating", rating)
        .put("poster", poster ?: "").put("backdrop", backdrop ?: "").put("overview", overview)

    companion object {
        /** One entry of a TMDB list (trending, popular, search, similar ...). */
        fun fromTmdb(o: JSONObject): Movie? {
            val id = o.optInt("id", 0)
            val title = o.str("title")
            if (id == 0 || title.isBlank()) return null
            val date = o.str("release_date")
            return Movie(
                id, title,
                if (date.length >= 4) date.substring(0, 4) else "",
                o.optDouble("vote_average", 0.0),
                o.str("poster_path").ifBlank { null },
                o.str("backdrop_path").ifBlank { null },
                o.str("overview")
            )
        }

        /** An entry saved in My List. */
        fun fromSaved(o: JSONObject): Movie? {
            val id = o.optInt("id", 0)
            val title = o.str("title")
            if (id == 0 || title.isBlank()) return null
            return Movie(
                id, title, o.str("year"), o.optDouble("rating", 0.0),
                o.str("poster").ifBlank { null }, o.str("backdrop").ifBlank { null }, o.str("overview")
            )
        }
    }
}

class Cast(val name: String, val role: String, val photo: String?)

class Prov(val name: String, val kind: String, val logo: String?)

class Detail(
    val tagline: String,
    val overview: String,
    val runtime: Int,
    val genres: List<String>,
    val cast: List<Cast>,
    val trailerKey: String?,
    val similar: List<Movie>,
    val region: String,
    val providers: List<Prov>,
    val providerLink: String?
) {
    companion object {
        fun parse(j: JSONObject, wantRegion: String): Detail {
            val genres = ArrayList<String>()
            j.optJSONArray("genres")?.let { a ->
                for (i in 0 until a.length()) a.optJSONObject(i)?.str("name")?.takeIf { it.isNotBlank() }?.let { genres.add(it) }
            }
            val cast = ArrayList<Cast>()
            j.optJSONObject("credits")?.optJSONArray("cast")?.let { a ->
                for (i in 0 until minOf(a.length(), 16)) {
                    val o = a.optJSONObject(i) ?: continue
                    val n = o.str("name")
                    if (n.isNotBlank()) cast.add(Cast(n, o.str("character"), o.str("profile_path").ifBlank { null }))
                }
            }
            var trailer: String? = null
            j.optJSONObject("videos")?.optJSONArray("results")?.let { a ->
                var teaser: String? = null
                for (i in 0 until a.length()) {
                    val o = a.optJSONObject(i) ?: continue
                    if (o.str("site") != "YouTube") continue
                    val k = o.str("key")
                    if (k.isBlank()) continue
                    if (o.str("type") == "Trailer" && trailer == null) trailer = k
                    if (o.str("type") == "Teaser" && teaser == null) teaser = k
                }
                if (trailer == null) trailer = teaser
            }
            val similar = ArrayList<Movie>()
            j.optJSONObject("similar")?.optJSONArray("results")?.let { a ->
                for (i in 0 until minOf(a.length(), 14)) {
                    a.optJSONObject(i)?.let { Movie.fromTmdb(it) }?.let { m -> if (m.poster != null) similar.add(m) }
                }
            }
            // where to watch: the person's country first, otherwise the US list, otherwise nothing
            var region = wantRegion
            val provs = ArrayList<Prov>()
            var link: String? = null
            val all = j.optJSONObject("watch/providers")?.optJSONObject("results")
            if (all != null) {
                var r = all.optJSONObject(wantRegion)
                if (r == null) {
                    r = all.optJSONObject("US")
                    region = "US"
                }
                if (r != null) {
                    link = r.str("link").ifBlank { null }
                    for ((key, kind) in listOf("flatrate" to "Stream", "rent" to "Rent", "buy" to "Buy")) {
                        val a = r.optJSONArray(key) ?: continue
                        for (i in 0 until a.length()) {
                            val o = a.optJSONObject(i) ?: continue
                            val n = o.str("provider_name")
                            if (n.isNotBlank()) provs.add(Prov(n, kind, o.str("logo_path").ifBlank { null }))
                        }
                    }
                }
            }
            return Detail(
                j.str("tagline"), j.str("overview"), j.optInt("runtime", 0), genres, cast, trailer, similar,
                region, provs, link
            )
        }
    }
}

// ---------------------------------------------------------------- network state

enum class NetState { ONLINE, NO_INTERNET, NO_NETWORK, AIRPLANE }

object Net {
    fun state(c: Context): NetState {
        return try {
            val cm = c.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val n = cm.activeNetwork
            val caps = if (n != null) cm.getNetworkCapabilities(n) else null
            if (caps == null || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
                val air = try {
                    Settings.Global.getInt(c.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1
                } catch (e: Exception) {
                    false
                }
                if (air) NetState.AIRPLANE else NetState.NO_NETWORK
            } else if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
                NetState.ONLINE
            } else {
                NetState.NO_INTERNET
            }
        } catch (e: Exception) {
            NetState.ONLINE
        }
    }

    fun isOff(s: NetState) = s == NetState.NO_NETWORK || s == NetState.AIRPLANE

    fun title(s: NetState): String = when (s) {
        NetState.NO_NETWORK -> "No internet connection"
        NetState.AIRPLANE -> "Airplane mode is on"
        NetState.NO_INTERNET -> "Connected, but no internet"
        else -> "You're offline"
    }

    fun hint(s: NetState): String = when (s) {
        NetState.NO_NETWORK -> "Mobile data is off or there is no signal. Turn on mobile data or connect to Wi-Fi."
        NetState.AIRPLANE -> "Turn off airplane mode, then turn on mobile data or Wi-Fi."
        NetState.NO_INTERNET -> "Your phone is on a network that isn't giving internet. Check your data balance or router."
        else -> "Check your connection and try again."
    }
}

/** Tells the screen when internet goes away or comes back. */
class NetWatcher(private val c: Context, private val onChange: (NetState) -> Unit) {
    private val cm = c.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val ui = Handler(Looper.getMainLooper())
    private var cb: ConnectivityManager.NetworkCallback? = null
    private val ping = Runnable { onChange(Net.state(c)) }

    fun start() {
        if (cb != null) return
        val n = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = kick()
            override fun onLost(network: Network) = kick()
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = kick()
        }
        try {
            cm.registerDefaultNetworkCallback(n)
            cb = n
        } catch (e: Exception) {
            Crash.log("netwatch", e)
        }
    }

    // wait a moment: Android reports a lost network a little before it reports the next one
    private fun kick() {
        ui.removeCallbacks(ping)
        ui.postDelayed(ping, 400)
    }

    fun stop() {
        ui.removeCallbacks(ping)
        cb?.let {
            try {
                cm.unregisterNetworkCallback(it)
            } catch (e: Exception) {
            }
        }
        cb = null
    }
}

// ---------------------------------------------------------------- TMDB

class Fetch(val json: JSONObject?, val cached: Boolean, val error: String?)

object Tmdb {
    private const val BASE = "https://api.themoviedb.org/3"
    private const val FRESH_MS = 5 * 60 * 1000L

    private val key: String get() = BuildConfig.TMDB_KEY.trim()
    val ready: Boolean get() = key.isNotBlank()

    fun img(size: String, path: String?): String? = if (path.isNullOrBlank()) null else "https://image.tmdb.org/t/p/$size$path"

    fun region(): String = Locale.getDefault().country.ifBlank { "US" }

    fun md5(s: String): String {
        val d = MessageDigest.getInstance("MD5").digest(s.toByteArray())
        val sb = StringBuilder()
        for (b in d) sb.append(String.format("%02x", b))
        return sb.toString()
    }

    /**
     * Gets one TMDB page. Answers from the saved copy when it is fresh, and also when the network fails
     * (then [Fetch.error] says why and [Fetch.cached] is true). Never throws.
     */
    fun get(c: Context, path: String, query: String = ""): Fetch {
        val q = "language=en-US" + (if (query.isNotEmpty()) "&$query" else "")
        val dir = File(c.cacheDir, "tmdb")
        dir.mkdirs()
        val f = File(dir, md5("$path?$q") + ".json")
        if (f.exists() && System.currentTimeMillis() - f.lastModified() < FRESH_MS) {
            readSaved(f)?.let { return Fetch(it, false, null) }
        }
        val st = Net.state(c)
        if (Net.isOff(st)) return fallback(f, "offline")
        if (!ready) return Fetch(null, false, "key")

        var conn: HttpURLConnection? = null
        try {
            val bearer = key.startsWith("eyJ")
            val url = URL("$BASE$path?$q" + (if (bearer) "" else "&api_key=$key"))
            conn = url.openConnection() as HttpURLConnection
            conn.connectTimeout = 12000
            conn.readTimeout = 15000
            conn.setRequestProperty("Accept", "application/json")
            if (bearer) conn.setRequestProperty("Authorization", "Bearer $key")
            val code = conn.responseCode
            if (code == 401 || code == 403) return Fetch(null, false, "key")
            if (code !in 200..299) return fallback(f, "server")
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val j = JSONObject(body)
            try {
                f.writeText(body)
                trim(dir)
            } catch (e: Exception) {
            }
            return Fetch(j, false, null)
        } catch (e: SocketTimeoutException) {
            return fallback(f, "timeout")
        } catch (e: IOException) {
            return fallback(f, "offline")
        } catch (e: Exception) {
            return fallback(f, "server")
        } finally {
            try {
                conn?.disconnect()
            } catch (e: Exception) {
            }
        }
    }

    private fun readSaved(f: File): JSONObject? = try {
        JSONObject(f.readText())
    } catch (e: Exception) {
        null
    }

    private fun fallback(f: File, err: String): Fetch {
        val j = if (f.exists()) readSaved(f) else null
        return Fetch(j, j != null, err)
    }

    private fun trim(dir: File) {
        val files = dir.listFiles() ?: return
        if (files.size <= 150) return
        files.sortedBy { it.lastModified() }.take(files.size - 110).forEach { it.delete() }
    }
}

// ---------------------------------------------------------------- My List

object MyList {
    private const val KEY = "movie_list"

    fun all(c: Context): List<Movie> {
        val out = ArrayList<Movie>()
        try {
            val a = JSONArray(Prefs.getS(c, KEY, "[]"))
            for (i in 0 until a.length()) a.optJSONObject(i)?.let { Movie.fromSaved(it) }?.let { out.add(it) }
        } catch (e: Exception) {
        }
        return out
    }

    fun ids(c: Context): HashSet<Int> = HashSet(all(c).map { it.id })

    /** Adds the movie, or removes it when it is already saved. Returns true when it is in the list now. */
    fun toggle(c: Context, m: Movie): Boolean {
        val list = ArrayList(all(c))
        val at = list.indexOfFirst { it.id == m.id }
        val now: Boolean
        if (at >= 0) {
            list.removeAt(at)
            now = false
        } else {
            list.add(0, m)
            now = true
        }
        val a = JSONArray()
        for (x in list) a.put(x.toJson())
        Prefs.setS(c, KEY, a.toString())
        return now
    }
}

// ---------------------------------------------------------------- pictures

object MovieImages {
    private val mem = object : LruCache<String, Bitmap>(((Runtime.getRuntime().maxMemory() / 1024L) / 10L).toInt()) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }
    private val pool = Executors.newFixedThreadPool(4)
    private val ui = Handler(Looper.getMainLooper())

    fun load(c: Context, url: String?, iv: ImageView, fade: Boolean = true, onDone: (() -> Unit)? = null) {
        iv.tag = url
        iv.animate().cancel()
        if (url == null) {
            iv.setImageDrawable(null)
            return
        }
        val hit = mem.get(url)
        if (hit != null) {
            iv.setImageBitmap(hit)
            iv.alpha = 1f
            onDone?.invoke()
            return
        }
        iv.setImageDrawable(null)
        val app = c.applicationContext
        try {
            pool.execute {
                // the view was reused for another picture while this one waited: skip the download
                if (iv.tag != url) return@execute
                val bmp = fetch(app, url)
                if (bmp != null) {
                    mem.put(url, bmp)
                    ui.post {
                        if (iv.tag == url) {
                            iv.setImageBitmap(bmp)
                            if (fade) {
                                iv.alpha = 0f
                                iv.animate().alpha(1f).setDuration(220).start()
                            } else {
                                iv.alpha = 1f
                            }
                            onDone?.invoke()
                        }
                    }
                }
            }
        } catch (e: Exception) {
        }
    }

    /** Gives the picture to [onBitmap] on the main thread (null when it could not be loaded). Never throws. */
    fun get(c: Context, url: String?, onBitmap: (Bitmap?) -> Unit) {
        if (url == null) {
            onBitmap(null)
            return
        }
        val hit = mem.get(url)
        if (hit != null) {
            onBitmap(hit)
            return
        }
        val app = c.applicationContext
        try {
            pool.execute {
                val bmp = fetch(app, url)
                if (bmp != null) mem.put(url, bmp)
                ui.post { onBitmap(bmp) }
            }
        } catch (e: Exception) {
            onBitmap(null)
        }
    }

    private fun fetch(c: Context, url: String): Bitmap? {
        val dir = File(c.cacheDir, "tmdbimg")
        dir.mkdirs()
        val f = File(dir, Tmdb.md5(url))
        if (f.exists()) {
            val b = BitmapFactory.decodeFile(f.absolutePath)
            if (b != null) return b
            f.delete()
        }
        var conn: HttpURLConnection? = null
        try {
            conn = URL(url).openConnection() as HttpURLConnection
            conn.connectTimeout = 10000
            conn.readTimeout = 12000
            if (conn.responseCode !in 200..299) return null
            val tmp = File(dir, f.name + ".tmp")
            conn.inputStream.use { input -> tmp.outputStream().use { out -> input.copyTo(out) } }
            if (!tmp.renameTo(f)) {
                tmp.delete()
                return null
            }
            val files = dir.listFiles()
            if (files != null && files.size > 400) files.sortedBy { it.lastModified() }.take(150).forEach { it.delete() }
            return BitmapFactory.decodeFile(f.absolutePath)
        } catch (e: Exception) {
            return null
        } finally {
            try {
                conn?.disconnect()
            } catch (e: Exception) {
            }
        }
    }
}
