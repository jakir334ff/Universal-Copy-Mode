package com.md.juniversalcopy.data

import android.content.Context

object Prefs {
    private fun prefs(context: Context) =
        context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /**
     * Scanner OCR languages. v2 supports exactly two: English ("eng",
     * ML Kit) and Bangla ("ben", Tesseract). Any older saved value
     * (Arabic/Hindi from v1) is filtered out on read.
     */
    fun languages(context: Context): Set<String> {
        val saved = prefs(context).getStringSet("ocr_languages", setOf("eng", "ben"))
            ?: setOf("eng", "ben")
        val filtered = saved.filter { it == "eng" || it == "ben" }.toSet()
        return filtered.ifEmpty { setOf("eng", "ben") }
    }

    fun setLanguages(context: Context, languages: Set<String>) {
        val filtered = languages.filter { it == "eng" || it == "ben" }.toSet()
        prefs(context).edit()
            .putStringSet("ocr_languages", filtered.ifEmpty { setOf("eng") })
            .apply()
    }

    /** When on, text copied in other apps is saved when this app comes to the front. */
    fun autoSaveClipboard(context: Context): Boolean =
        prefs(context).getBoolean("auto_save_clipboard", false)

    fun setAutoSaveClipboard(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean("auto_save_clipboard", value).apply()
    }

    fun lastClipboardText(context: Context): String? =
        prefs(context).getString("last_clipboard_text", null)

    fun setLastClipboardText(context: Context, text: String) {
        prefs(context).edit().putString("last_clipboard_text", text).apply()
    }
}
