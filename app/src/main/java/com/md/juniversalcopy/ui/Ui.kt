package com.md.juniversalcopy.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.md.juniversalcopy.data.Prefs
import com.md.juniversalcopy.data.Repository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import java.util.Locale

/**
 * Shared look for the whole app: deep indigo background, soft cards,
 * indigo primary + pink accent (own JUNIVERSALCOPY branding), big
 * rounded touch targets, Bengali-first labels.
 */
object Ui {
    val BG = Color.parseColor("#14102E")
    val SURFACE = Color.parseColor("#211B45")
    val SURFACE_LIGHT = Color.parseColor("#2C2560")
    val BORDER = Color.parseColor("#3D3480")
    val TEXT = Color.parseColor("#F5F3FF")
    val MUTED = Color.parseColor("#B9B3E0")
    val PRIMARY = Color.parseColor("#5B4DFF")
    val ACCENT = Color.parseColor("#FF4D8D")
    val GREEN = Color.parseColor("#1FA97A")
    val RED = Color.parseColor("#FF6B6B")
    val AMBER = Color.parseColor("#FFB020")

    fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()

    fun rounded(color: Int, radiusDp: Int, context: Context, strokeColor: Int? = null): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(context, radiusDp).toFloat()
            setColor(color)
            if (strokeColor != null) setStroke(dp(context, 1), strokeColor)
        }

    fun title(context: Context, text: String, size: Float = 24f): TextView =
        TextView(context).apply {
            this.text = text
            textSize = size
            setTextColor(TEXT)
            setTypeface(typeface, Typeface.BOLD)
            setLineSpacing(0f, 1.15f)
        }

    fun muted(context: Context, text: String, size: Float = 15f): TextView =
        TextView(context).apply {
            this.text = text
            textSize = size
            setTextColor(MUTED)
            setLineSpacing(0f, 1.3f)
        }

    fun body(context: Context, text: String, size: Float = 16f): TextView =
        TextView(context).apply {
            this.text = text
            textSize = size
            setTextColor(TEXT)
            setLineSpacing(0f, 1.3f)
        }

    /** Big friendly rounded button, full width by default. */
    fun button(
        context: Context,
        text: String,
        background: Int = PRIMARY,
        textColor: Int = Color.WHITE,
        size: Float = 17f
    ): Button = Button(context).apply {
        this.text = text
        isAllCaps = false
        textSize = size
        setTextColor(textColor)
        setTypeface(typeface, Typeface.BOLD)
        this.background = rounded(background, 16, context)
        minHeight = dp(context, 54)
        setPadding(dp(context, 16), dp(context, 12), dp(context, 16), dp(context, 12))
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(context, 10) }
    }

    /** Soft rounded card container. */
    fun card(context: Context): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(SURFACE, 20, context, BORDER)
        setPadding(dp(context, 18), dp(context, 16), dp(context, 18), dp(context, 16))
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(context, 14) }
    }

    fun row(context: Context, vararg views: View): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            views.forEachIndexed { index, view ->
                val params = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                if (index > 0) params.marginStart = dp(context, 8)
                view.layoutParams = params
                addView(view)
            }
        }

    fun spacer(context: Context, heightDp: Int): View = View(context).apply {
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(context, heightDp)
        )
    }

    fun formatDate(timestamp: Long): String =
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Locale.getDefault())
            .format(Date(timestamp))

    fun sourceLabel(source: String): String = when (source) {
        "copy_mode" -> "Copy Mode থেকে"
        "ocr", "scanner" -> "Scanner থেকে"
        "image" -> "ছবি থেকে"
        "clipboard" -> "Clipboard থেকে"
        "share" -> "শেয়ার থেকে"
        else -> "নিজে সেভ করা"
    }

    /**
     * The one place every copy goes through: writes the Android clipboard AND
     * permanently saves the text in Room, so a copy is never lost when the
     * clipboard is replaced by another app.
     */
    fun copyAndSave(context: Context, text: String, source: String, done: (() -> Unit)? = null) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            Toast.makeText(context, "কপি করার মতো লেখা নেই", Toast.LENGTH_SHORT).show()
            return
        }
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("JUNIVERSALCOPY", trimmed))
        Prefs.setLastClipboardText(context, trimmed)
        Toast.makeText(context, "কপি হয়েছে ✅", Toast.LENGTH_SHORT).show()
        CoroutineScope(Dispatchers.Main).launch {
            Repository.save(context, trimmed, source)
            done?.invoke()
        }
    }
}
