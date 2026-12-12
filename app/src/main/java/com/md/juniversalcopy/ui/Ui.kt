package com.md.juniversalcopy.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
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

object Ui {
    val BG = Color.parseColor("#0F1115")
    val SURFACE = Color.parseColor("#161B22")
    val BORDER = Color.parseColor("#30363D")
    val TEXT = Color.parseColor("#F2F3F5")
    val MUTED = Color.parseColor("#9AA3B2")
    val BLUE = Color.parseColor("#1F6FEB")
    val GREEN = Color.parseColor("#238636")
    val RED = Color.parseColor("#F85149")

    fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()

    fun title(context: Context, text: String): TextView = TextView(context).apply {
        this.text = text
        textSize = 22f
        setTextColor(TEXT)
        setTypeface(typeface, Typeface.BOLD)
    }

    fun muted(context: Context, text: String): TextView = TextView(context).apply {
        this.text = text
        textSize = 14f
        setTextColor(MUTED)
        setLineSpacing(0f, 1.25f)
    }

    fun button(context: Context, text: String, background: Int = BLUE): Button =
        Button(context).apply {
            this.text = text
            isAllCaps = false
            textSize = 16f
            setTextColor(Color.WHITE)
            setBackgroundColor(background)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(context, 8) }
        }

    fun row(context: Context, vararg views: View): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            views.forEach { view ->
                val params = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                params.marginEnd = dp(context, 8)
                view.layoutParams = params
                addView(view)
            }
        }

    fun formatDate(timestamp: Long): String =
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Locale.getDefault())
            .format(Date(timestamp))

    fun sourceLabel(source: String): String = when (source) {
        "ocr" -> "স্ক্রিন থেকে (Copy Mode)"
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
        CoroutineScope(Dispatchers.Main).launch {
            val saved = Repository.save(context, trimmed, source)
            Toast.makeText(
                context,
                if (saved != null) "কপি হয়েছে ✅ Saved Copies-এও সেভ হয়েছে"
                else "কপি হয়েছে ✅ (আগেই Saved Copies-এ আছে)",
                Toast.LENGTH_LONG
            ).show()
            done?.invoke()
        }
    }
}
