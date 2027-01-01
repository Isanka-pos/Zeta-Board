package com.zeta.board

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.content.ContentValues
import androidx.core.content.FileProvider
import java.io.File
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*

/** Photo Share: take or choose a photo, touch it up, then copy, share or save it. */
class PhotoShareActivity : Activity() {
    private lateinit var preview: ImageView
    private lateinit var status: TextView
    private var photo: Bitmap? = null
    private var job = 0

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun shade(radius: Int, vararg colors: Int) =
        GradientDrawable(GradientDrawable.Orientation.TL_BR, colors).also { it.cornerRadius = dp(radius).toFloat() }

    private fun label(value: String, size: Float, color: Int) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        gravity = Gravity.CENTER
    }

    private fun button(value: String, from: Long, to: Long, tap: () -> Unit) = label(value, 15f, Color.WHITE).apply {
        typeface = Typeface.DEFAULT_BOLD
        setPadding(dp(10), dp(15), dp(10), dp(15))
        background = shade(28, from.toInt(), to.toInt())
        setOnClickListener { tap() }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(18), dp(18), dp(18), dp(24))
        fun add(v: View, top: Int, height: Int = -2) =
            col.addView(v, LinearLayout.LayoutParams(-1, height).also { it.topMargin = dp(top) })

        val head = label("Photo Share", 25f, Color.WHITE)
        head.typeface = Typeface.DEFAULT_BOLD
        head.setCompoundDrawablesWithIntrinsicBounds(0, R.drawable.ic_ocr, 0, 0)
        head.compoundDrawablePadding = dp(8)
        head.setPadding(dp(16), dp(22), dp(16), dp(22))
        head.background = shade(24, 0xFF06B6D4.toInt(), 0xFF6366F1.toInt(), 0xFFD946EF.toInt())
        add(head, 0)

        fun pair(a: View, b: View) {
            val row = LinearLayout(this)
            row.addView(a, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(b, LinearLayout.LayoutParams(0, -2, 1f).also { it.leftMargin = dp(10) })
            add(row, 12)
        }
        pair(button("Camera", 0xFFF59E0B, 0xFFEF4444) { camera() }, button("Gallery", 0xFF10B981, 0xFF0891B2) { pick() })

        preview = ImageView(this)
        preview.adjustViewBounds = true
        preview.maxHeight = dp(260)
        preview.visibility = View.GONE
        add(preview, 14)

        status = label("Take a photo or choose one", 13f, Pal.MUTED)
        add(status, 12)

        pair(button("Rotate", 0xFF0EA5E9, 0xFF2563EB) { turn() }, button("Mirror", 0xFF14B8A6, 0xFF0D9488) { mirror() })
        pair(button("Copy", 0xFF6366F1, 0xFFA855F7) { copy() }, button("Share", 0xFFEC4899, 0xFFF97316) { share() })
        if (Build.VERSION.SDK_INT >= 29) add(button("Save to gallery", 0xFF22C55E, 0xFF15803D) { save() }, 12)

        val scroll = ScrollView(this)
        scroll.addView(col)
        val root = FrameLayout(this)
        root.fitsSystemWindows = true
        root.setBackgroundColor(Pal.BG)
        root.addView(scroll)
        setContentView(root)
    }

    private fun pick() {
        val i = Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE)
        try {
            startActivityForResult(i, 41)
        } catch (e: Exception) {
            toast("No gallery app found")
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (resultCode != RESULT_OK) return
        if (requestCode == 41 && uri != null) read(uri)
        if (requestCode == 42) read(Uri.fromFile(shot()))
    }

    private fun folder() = File(cacheDir, "photos").apply { mkdirs() }

    private fun shot() = File(folder(), "camera.jpg")

    private fun shareUri(file: File) = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)

    private fun camera() {
        try {
            shot().delete()
            val out = shareUri(shot())
            val i = Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, out)
            i.clipData = ClipData.newRawUri("photo", out)
            i.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivityForResult(i, 42)
        } catch (e: Exception) {
            toast("Could not open the camera")
        }
    }

    /** A smaller, upright copy of the photo, so big pictures do not run out of memory. */
    private fun load(uri: Uri): Bitmap? {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, size) }
        val opt = BitmapFactory.Options()
        opt.inSampleSize = 1
        while (maxOf(size.outWidth, size.outHeight) / opt.inSampleSize > 2560) opt.inSampleSize *= 2
        val bmp = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opt) } ?: return null
        val turn = contentResolver.openInputStream(uri)?.use {
            when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        } ?: 0f
        if (turn == 0f) return bmp
        return Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(turn) }, true)
    }

    private fun read(uri: Uri) {
        val mine = ++job
        status.text = "Opening..."
        Thread {
            val bmp = try { load(uri) } catch (e: Throwable) { null }
            runOnUiThread {
                if (mine != job || isFinishing || isDestroyed) return@runOnUiThread
                if (bmp == null) {
                    status.text = "Could not open that photo"
                } else {
                    show(bmp)
                    status.text = "Ready to copy or share"
                }
            }
        }.start()
    }

    private fun show(bmp: Bitmap) {
        photo = bmp
        preview.setImageBitmap(bmp)
        preview.visibility = View.VISIBLE
    }

    private fun change(matrix: Matrix) {
        val p = photo ?: return toast("Choose a photo first")
        try {
            show(Bitmap.createBitmap(p, 0, 0, p.width, p.height, matrix, true))
        } catch (e: OutOfMemoryError) {
            toast("This photo is too large to change")
        }
    }

    private fun turn() = change(Matrix().apply { postRotate(90f) })

    private fun mirror() = change(Matrix().apply { postScale(-1f, 1f) })

    /** Writes the photo as shown to a file that other apps may read. Only the last few are kept. */
    private fun export(): Uri? {
        val p = photo
        if (p == null) {
            toast("Choose a photo first")
            return null
        }
        return try {
            folder().listFiles { f -> f.name.startsWith("zeta_") }?.sortedByDescending { it.name }?.drop(4)?.forEach { it.delete() }
            val file = File(folder(), "zeta_${System.currentTimeMillis()}.jpg")
            file.outputStream().use { p.compress(Bitmap.CompressFormat.JPEG, 94, it) }
            shareUri(file)
        } catch (e: Exception) {
            toast("Could not prepare the photo")
            null
        }
    }

    private fun copy() {
        val uri = export() ?: return
        (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newUri(contentResolver, "photo", uri))
        toast("Photo copied")
    }

    private fun share() {
        val uri = export() ?: return
        val i = Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, uri)
        i.clipData = ClipData.newRawUri("photo", uri)
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(Intent.createChooser(i, "Share photo"))
    }

    private fun save() {
        val p = photo ?: return toast("Choose a photo first")
        var uri: Uri? = null
        try {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "zeta_${System.currentTimeMillis()}.jpg")
                put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
                put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/Zeta Board")
            }
            uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            contentResolver.openOutputStream(uri!!)!!.use { p.compress(Bitmap.CompressFormat.JPEG, 94, it) }
            toast("Saved to Pictures/Zeta Board")
        } catch (e: Exception) {
            uri?.let { contentResolver.delete(it, null, null) }
            toast("Could not save the photo")
        }
    }

    private fun toast(m: String) = Toast.makeText(this, m, Toast.LENGTH_SHORT).show()
}
