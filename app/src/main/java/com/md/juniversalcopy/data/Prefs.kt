package com.md.juniversalcopy.data

import android.content.Context

object Prefs {
    private fun prefs(context: Context) =
        context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** OCR languages: eng (ML Kit Latin), ben + ara (Tesseract), hin (ML Kit Devanagari). */
    fun languages(context: Context): Set<String> =
        prefs(context).getStringSet("ocr_languages", setOf("eng", "ben")) ?: setOf("eng")

    fun setLanguages(context: Context, languages: Set<String>) {
        prefs(context).edit().putStringSet("ocr_languages", languages).apply()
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
