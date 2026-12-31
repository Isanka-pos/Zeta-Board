package com.zeta.board

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import java.io.File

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
