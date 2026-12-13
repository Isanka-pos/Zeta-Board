package com.zeta.board

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import java.io.File
import java.util.concurrent.Executors

/**
 * Auto save: once a status folder is allowed, new statuses are copied to the gallery by themselves.
 * It runs when the keyboard or the app is opened, and from a 15-minute system job for the times in between.
 */
object StatusAuto {
    const val KEY = "status_auto"
    private const val JOB_ID = 4109
    private const val INTERVAL_MS = 15L * 60L * 1000L
    private const val GAP_MS = 60_000L

    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    @Volatile
    private var lastRun = 0L

    fun isOn(c: Context): Boolean = Prefs.getB(c, KEY, true)

    private fun active(c: Context): Boolean =
        AntiTamper.ok && isOn(c) && RemoteCfg.toolOn(Tools.STATUS) && StatusRepo.folders(c).isNotEmpty()

    /** Starts or stops the background job to match the switch and the folders. */
    fun schedule(c: Context) {
        try {
            val js = c.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
            if (!isOn(c) || StatusRepo.folders(c).isEmpty()) {
                js.cancel(JOB_ID)
                return
            }
            if (js.getPendingJob(JOB_ID) != null) return
            js.schedule(
                JobInfo.Builder(JOB_ID, ComponentName(c, StatusJobService::class.java))
                    .setPeriodic(INTERVAL_MS)
                    .setPersisted(true)
                    .build()
            )
        } catch (e: Exception) {
            Crash.log("statusSchedule", e)
        }
    }

    /** Saves everything new in the background. [done] gets the number saved, on the main thread. */
    fun kick(c: Context, done: ((Int) -> Unit)? = null) {
        val app = c.applicationContext
        lastRun = System.currentTimeMillis()
        io.execute {
            val n = try {
                run(app)
            } catch (e: Throwable) {
                0
            }
            if (done != null) main.post { done(n) }
        }
    }

    /** For places that are called very often (every time the keyboard shows). */
    fun kickThrottled(c: Context) {
        if (System.currentTimeMillis() - lastRun >= GAP_MS) kick(c)
    }

    private fun run(c: Context): Int {
        if (!active(c)) return 0
        val done = StatusRepo.savedNames(c)
        var n = 0
        for (x in StatusRepo.list(c, Int.MAX_VALUE).items) {
            if (!isOn(c)) break
            if (x.name in done) continue
            // a file written a moment ago may still be incomplete: take it next time
            val age = System.currentTimeMillis() - x.modified
            if (x.modified > 0L && age in 0L until 4000L) continue
            when (StatusIO.save(c, x)) {
                StatusIO.Saved.OK -> {
                    n++
                    StatusRepo.markSaved(c, x.name)
                }
                StatusIO.Saved.EXISTS -> StatusRepo.markSaved(c, x.name)
                StatusIO.Saved.NEED_PERMISSION -> return n
                StatusIO.Saved.FAIL -> {}
            }
        }
        return n
    }
}

class StatusJobService : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        StatusAuto.kick(this) { jobFinished(params, false) }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = true
}

/** Sends statuses on to WhatsApp (where "My status" is at the top of the list) or to any app. */
object StatusShare {
    private fun build(c: Context, files: List<File>, mimes: List<String>): Intent {
        val uris = ArrayList<Uri>()
        for (f in files) uris.add(StickerSender.uriFor(c, f))
        val majors = mimes.map { it.substringBefore('/') }.toSet()
        val type = if (uris.size == 1) mimes[0] else if (majors.size == 1) majors.first() + "/*" else "*/*"
        val send = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        }
        val clip = ClipData.newRawUri("status", uris[0])
        for (i in 1 until uris.size) clip.addItem(ClipData.Item(uris[i]))
        send.clipData = clip
        send.setType(type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        return send
    }

    fun any(c: Context, files: List<File>, mimes: List<String>): Boolean {
        if (files.isEmpty()) return false
        return try {
            c.startActivity(
                Intent.createChooser(build(c, files, mimes), "Share status")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            )
            true
        } catch (e: Exception) {
            Crash.log("statusShare", e)
            false
        }
    }

    /** Opens WhatsApp with the files attached; the user picks "My status". Falls back to the share sheet. */
    fun toMyStatus(c: Context, files: List<File>, mimes: List<String>, business: Boolean): Boolean {
        if (files.isEmpty()) return false
        val apps = listOf("com.whatsapp", "com.whatsapp.w4b").let { if (business) it.reversed() else it }
        for (pkg in apps) {
            try {
                c.startActivity(build(c, files, mimes).setPackage(pkg))
                return true
            } catch (e: ActivityNotFoundException) {
                // this WhatsApp is not installed: try the other one
            } catch (e: Exception) {
                Crash.log("statusRepost", e)
            }
        }
        return any(c, files, mimes)
    }
}
