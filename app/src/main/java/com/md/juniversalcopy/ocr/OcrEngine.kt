package com.md.juniversalcopy.ocr

import android.content.Context
import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.googlecode.tesseract.android.TessBaseAPI
import com.md.juniversalcopy.data.Prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URL
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class OcrBlock(val text: String, val lines: List<String>, val words: List<String>)

data class OcrResult(
    val fullText: String,
    val blocks: List<OcrBlock>,
    /** Human-readable notes, e.g. a language pack that still needs downloading. */
    val notes: List<String> = emptyList()
)

/**
 * On-device OCR.
 *
 * - English / Latin script and Hindi (Devanagari): Google ML Kit, bundled models, offline.
 * - Bengali and Arabic: ML Kit ships no model for these scripts, so Tesseract is used.
 *   Its language data (a few MB) is downloaded once on first use, then works offline.
 *
 * Screenshots are processed on the phone and never uploaded anywhere.
 */
object OcrEngine {

    suspend fun recognize(context: Context, bitmap: Bitmap): OcrResult =
        withContext(Dispatchers.Default) {
            val languages = Prefs.languages(context)
            val notes = ArrayList<String>()
            val blocks = ArrayList<OcrBlock>()
            val texts = ArrayList<String>()

            if ("eng" in languages) {
                runCatching {
                    val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                    val result = recognizer.processImage(bitmap)
                    recognizer.close()
                    result
                }.onSuccess { result ->
                    texts += result.text
                    result.textBlocks.forEach { block ->
                        blocks += OcrBlock(
                            text = block.text,
                            lines = block.lines.map { it.text },
                            words = block.lines.flatMap { line -> line.elements.map { it.text } }
                        )
                    }
                }.onFailure { notes += "English OCR ব্যর্থ হয়েছে: ${it.message}" }
            }

            if ("hin" in languages) {
                runCatching {
                    val recognizer = TextRecognition.getClient(
                        DevanagariTextRecognizerOptions.Builder().build()
                    )
                    val result = recognizer.processImage(bitmap)
                    recognizer.close()
                    result.text
                }.onSuccess { texts += it }
                    .onFailure { notes += "Hindi OCR ব্যর্থ হয়েছে: ${it.message}" }
            }

            val tessLanguages = listOf("ben", "ara").filter { it in languages }
            if (tessLanguages.isNotEmpty()) {
                val missing = tessLanguages.filter { !languageDataReady(context, it) }
                if (missing.isNotEmpty()) {
                    notes += "ভাষার ফাইল নামানো হচ্ছে (${missing.joinToString(", ")}) — প্রথমবার ইন্টারনেট লাগবে।"
                    missing.forEach { lang ->
                        runCatching { downloadLanguageData(context, lang) }
                            .onFailure { notes += "$lang ভাষার ফাইল নামানো যায়নি। ইন্টারনেট দেখে আবার চেষ্টা করো।" }
                    }
                }
                val ready = tessLanguages.filter { languageDataReady(context, it) }
                if (ready.isNotEmpty()) {
                    runCatching { recognizeWithTesseract(context, bitmap, ready.joinToString("+")) }
                        .onSuccess { text ->
                            texts += text
                            TextCleaner.clean(text)
                                .split(Regex("\n\\s*\n"))
                                .filter { it.isNotBlank() }
                                .forEach { paragraph ->
                                    blocks += OcrBlock(
                                        text = paragraph,
                                        lines = paragraph.lines(),
                                        words = paragraph.split(Regex("\\s+")).filter { it.isNotBlank() }
                                    )
                                }
                        }
                        .onFailure { notes += "বাংলা/আরবি OCR ব্যর্থ হয়েছে: ${it.message}" }
                }
            }

            OcrResult(
                fullText = TextCleaner.merge(texts),
                blocks = blocks.filter { it.text.isNotBlank() },
                notes = notes
            )
        }

    private suspend fun TextRecognizer.processImage(bitmap: Bitmap) =
        suspendCancellableCoroutine { cont ->
            process(InputImage.fromBitmap(bitmap, 0))
                .addOnSuccessListener { cont.resume(it) }
                .addOnFailureListener { cont.resumeWithException(it) }
        }

    private fun tessDataDir(context: Context): File =
        File(context.filesDir, "tessdata").apply { mkdirs() }

    fun languageDataReady(context: Context, language: String): Boolean {
        val file = File(tessDataDir(context), "$language.traineddata")
        return file.exists() && file.length() > 100_000
    }

    private fun downloadLanguageData(context: Context, language: String) {
        val target = File(tessDataDir(context), "$language.traineddata")
        val temp = File(tessDataDir(context), "$language.traineddata.tmp")
        URL("https://github.com/tesseract-ocr/tessdata_fast/raw/main/$language.traineddata")
            .openStream().use { input ->
                temp.outputStream().use { output -> input.copyTo(output) }
            }
        check(temp.length() > 100_000) { "downloaded file too small" }
        temp.renameTo(target)
    }

    private fun recognizeWithTesseract(context: Context, bitmap: Bitmap, languages: String): String {
        val tess = TessBaseAPI()
        try {
            val dataPath = context.filesDir.absolutePath
            check(tess.init(dataPath, languages)) { "Tesseract init failed for $languages" }
            // Tesseract works best on a plain ARGB bitmap.
            val argb = if (bitmap.config == Bitmap.Config.ARGB_8888) bitmap
                       else bitmap.copy(Bitmap.Config.ARGB_8888, false)
            tess.setImage(argb)
            return tess.getUTF8Text() ?: ""
        } finally {
            runCatching { tess.recycle() }
        }
    }
}
