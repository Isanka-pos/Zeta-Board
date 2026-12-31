package com.zeta.board

import android.graphics.LinearGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.view.View
import android.widget.TextView

/** One place for the fonts of every Status Saver screen, so they all look the same. */
object StatusType {
    private val HEAVY: Typeface = Typeface.create("sans-serif-black", Typeface.NORMAL)
    private val STRONG: Typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    private val BODY: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private val LABEL: Typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
    private val ACCENT: Typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD_ITALIC)

    /** Screen and card titles. */
    fun title(t: TextView) {
        t.typeface = HEAVY
        t.letterSpacing = 0.02f
    }

    /** Names, step headings, counters. */
    fun strong(t: TextView) {
        t.typeface = STRONG
        t.letterSpacing = 0.01f
    }

    /** Explanations. */
    fun body(t: TextView) {
        t.typeface = BODY
        t.setLineSpacing(0f, 1.12f)
    }

    /** Small spaced capitals: subtitles and section names. */
    fun label(t: TextView) {
        t.typeface = LABEL
        t.isAllCaps = true
        t.letterSpacing = 0.12f
    }

    /** Buttons and tabs. */
    fun button(t: TextView) {
        t.typeface = HEAVY
        t.letterSpacing = 0.04f
    }

    /** One short elegant line, such as a footnote. */
    fun accent(t: TextView) {
        t.typeface = ACCENT
        t.letterSpacing = 0.01f
    }

    /** Colour gradient across the written part of a one-line title. */
    fun gradient(t: TextView, vararg colors: Int) {
        t.addOnLayoutChangeListener(View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            val layout = t.layout ?: return@OnLayoutChangeListener
            val left = t.compoundPaddingLeft + layout.getLineLeft(0)
            val width = layout.getLineWidth(0)
            if (width <= 0f) return@OnLayoutChangeListener
            t.paint.shader = LinearGradient(left, 0f, left + width, 0f, colors, null, Shader.TileMode.CLAMP)
            t.invalidate()
        })
    }
}
