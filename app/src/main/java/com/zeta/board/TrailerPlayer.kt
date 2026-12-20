package com.zeta.board

import android.app.Activity
import android.app.Dialog
import android.content.res.ColorStateList
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import kotlin.math.min

/**
 * Plays a trailer inside the app, in a full screen window with a close button. The video is the normal
 * YouTube player, so nothing is downloaded or saved. If a trailer cannot be played here (the owner turned
 * embedding off, or the connection fails) the "Open in YouTube" button still works.
 */
class TrailerPlayer(private val act: Activity, rawKey: String, private val title: String) {
    private val key: String = rawKey.filter { it.isLetterOrDigit() || it == '_' || it == '-' }
    private val d = act.resources.displayMetrics.density
    private val dialog = Dialog(act, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
    private val root = FrameLayout(act)
    private var web: WebView? = null
    private var custom: View? = null
    private var customCb: WebChromeClient.CustomViewCallback? = null
    private lateinit var spinner: ProgressBar
    private lateinit var failText: TextView

    private fun px(v: Int): Int = (v * d).toInt()

    val isShowing: Boolean get() = dialog.isShowing

    fun show() {
        if (key.isEmpty()) {
            openOutside()
            return
        }
        if (Net.isOff(Net.state(act))) {
            Toast.makeText(act, "No internet connection", Toast.LENGTH_SHORT).show()
            return
        }
        val w = try {
            WebView(act)
        } catch (e: Exception) {
            // no WebView on this phone: use the YouTube app or browser instead
            openOutside()
            return
        }
        web = w
        build(w)
        dialog.setContentView(root)
        dialog.window?.let {
            it.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.BLACK))
            it.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            it.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            it.setWindowAnimations(android.R.style.Animation_Dialog)
        }
        dialog.setOnKeyListener { _, code, ev ->
            if (code == KeyEvent.KEYCODE_BACK && ev.action == KeyEvent.ACTION_UP) {
                if (custom != null) hideCustom() else dismiss()
                true
            } else {
                false
            }
        }
        dialog.setOnDismissListener { cleanup() }
        dialog.show()
    }

    fun dismiss() {
        try {
            if (dialog.isShowing) dialog.dismiss() else cleanup()
        } catch (e: Exception) {
        }
    }

    private fun build(w: WebView) {
        root.setBackgroundColor(Color.BLACK)

        // the video, always 16:9 and never bigger than the screen
        val stage = object : FrameLayout(act) {
            override fun onMeasure(widthSpec: Int, heightSpec: Int) {
                val ww = MeasureSpec.getSize(widthSpec)
                val hh = MeasureSpec.getSize(heightSpec)
                val use = if (hh > 0) min(ww, hh * 16 / 9) else ww
                super.onMeasure(
                    MeasureSpec.makeMeasureSpec(use, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(use * 9 / 16, MeasureSpec.EXACTLY)
                )
            }
        }
        stage.setBackgroundColor(Color.BLACK)
        root.addView(stage, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))

        val s = w.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.mediaPlaybackRequiresUserGesture = false
        s.allowFileAccess = false
        s.allowContentAccess = false
        s.setSupportMultipleWindows(false)
        s.cacheMode = WebSettings.LOAD_DEFAULT
        w.setBackgroundColor(Color.BLACK)
        w.isVerticalScrollBarEnabled = false
        w.isHorizontalScrollBarEnabled = false
        w.webChromeClient = object : WebChromeClient() {
            override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                if (custom != null) {
                    callback.onCustomViewHidden()
                    return
                }
                custom = view
                customCb = callback
                root.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                stage.visibility = View.INVISIBLE
            }

            override fun onHideCustomView() {
                hideCustom()
            }
        }
        w.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true

            override fun onPageFinished(view: WebView, url: String?) {
                spinner.visibility = View.GONE
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) {
                    spinner.visibility = View.GONE
                    failText.visibility = View.VISIBLE
                }
            }
        }
        stage.addView(w, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        spinner = ProgressBar(act)
        spinner.isIndeterminate = true
        spinner.indeterminateTintList = ColorStateList.valueOf(Pal.CYAN)
        stage.addView(spinner, FrameLayout.LayoutParams(px(36), px(36), Gravity.CENTER))

        failText = TextView(act)
        failText.text = "Couldn't load the trailer here.\nTry Open in YouTube."
        failText.setTextColor(Color.parseColor("#D2CCEE"))
        failText.textSize = 13.5f
        failText.gravity = Gravity.CENTER
        failText.visibility = View.GONE
        stage.addView(failText, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))

        // title and close button
        val top = LinearLayout(act)
        top.orientation = LinearLayout.HORIZONTAL
        top.gravity = Gravity.CENTER_VERTICAL
        top.setPadding(px(18), px(14), px(14), 0)
        val tt = TextView(act)
        tt.text = if (title.isBlank()) "Trailer" else "Trailer  \u2022  $title"
        tt.setTextColor(Color.WHITE)
        tt.textSize = 14f
        tt.typeface = Typeface.DEFAULT_BOLD
        tt.maxLines = 1
        tt.ellipsize = android.text.TextUtils.TruncateAt.END
        top.addView(tt, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val x = ImageView(act)
        x.setImageResource(R.drawable.ic_close)
        x.setColorFilter(Color.WHITE)
        x.setPadding(px(11), px(11), px(11), px(11))
        x.background = GlossDrawable(px(14).toFloat(), d)
        x.contentDescription = "Close"
        x.setOnClickListener { dismiss() }
        top.addView(x, LinearLayout.LayoutParams(px(42), px(42)))
        root.addView(top, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP))

        // open outside the app
        val out = TextView(act)
        out.text = "Open in YouTube"
        out.setTextColor(Color.WHITE)
        out.textSize = 13f
        out.typeface = Typeface.DEFAULT_BOLD
        out.setPadding(px(20), px(11), px(20), px(11))
        out.background = GlossDrawable(px(16).toFloat(), d)
        out.setOnClickListener { openOutside() }
        root.addView(
            out,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
                .also { it.bottomMargin = px(30) }
        )

        val html = "<html><head><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">" +
            "<style>html,body{margin:0;height:100%;background:#000}iframe{border:0;width:100%;height:100%}</style></head><body>" +
            "<iframe src=\"https://www.youtube.com/embed/" + key + "?autoplay=1&playsinline=1&rel=0&modestbranding=1&fs=1\" " +
            "allow=\"autoplay; encrypted-media; fullscreen; picture-in-picture\" allowfullscreen></iframe></body></html>"
        w.loadDataWithBaseURL("https://www.youtube.com", html, "text/html", "utf-8", null)
    }

    private fun hideCustom() {
        val v = custom ?: return
        root.removeView(v)
        custom = null
        customCb?.onCustomViewHidden()
        customCb = null
        for (i in 0 until root.childCount) root.getChildAt(i).visibility = View.VISIBLE
    }

    private fun openOutside() {
        try {
            act.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=$key")))
        } catch (e: Exception) {
            Toast.makeText(act, "Couldn't open the trailer", Toast.LENGTH_SHORT).show()
        }
    }

    private fun cleanup() {
        val w = web ?: return
        web = null
        try {
            if (custom != null) hideCustom()
            w.stopLoading()
            w.loadUrl("about:blank")
            (w.parent as? ViewGroup)?.removeView(w)
            w.destroy()
        } catch (e: Exception) {
        }
    }
}
