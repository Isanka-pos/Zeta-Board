package com.zeta.board

import android.app.Application

class ZetaApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AntiTamper.check(this)
        Crash.init(this)
        RemoteCfg.init(this)
        ScreenGuard.install(this)
        Push.subscribe(this)
        // auto save was removed: stop the background job that older versions left behind
        try {
            (getSystemService(JOB_SCHEDULER_SERVICE) as android.app.job.JobScheduler).cancel(4109)
        } catch (e: Exception) {
        }
        Prefs.removeAll(this, listOf("status_auto"))
        // the old translate panel kept a history and optional server settings; none of that exists any more, so wipe it
        Prefs.removeAll(this, listOf("tr_history", "tr_hist", "tr_key", "tr_url", "tr_email", "tr_provider", "tr_from"))
        if (AppleEmoji.enabled(this)) AppleEmoji.load(this) {}
    }
}
