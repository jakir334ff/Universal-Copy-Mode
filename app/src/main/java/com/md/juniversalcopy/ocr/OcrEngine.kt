package com.md.juniversalcopy.ocr

import android.content.Context
import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.googlecode.tesseract.android.TessBaseAPI
import com.md.juniversalcopy.data.Prefs
import com.md.juniversalcopy.ui.BlockCleanup
import com.md.juniversalcopy.ui.TextBlock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URL
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class OcrResult(
    val fullText: String,
    /** Tappable text lines with bounds in bitmap pixels, reading order. */
    val blocks: List<TextBlock>,
    /** Human-readable notes, e.g. a language pack that still needs downloading. */
    val notes: List<String> = emptyList()
)

/**
 * On-device Scanner OCR, Bangla + English only.
 *
 * - English / Latin script: Google ML Kit, bundled model, offline.
 *   Gives line bounding boxes directly.
 * - Bangla: ML Kit has no Bengali model, so Tesseract is used. Its
 *   language data (a few MB) downloads once on first use, then works
 *   offline. Line boxes come from Tesseract's hOCR output.
 *
 * Screenshots are processed on the phone and never uploaded anywhere.
 */
object OcrEngine {

    suspend fun recognize(context: Context, bitmap: Bitmap): OcrResult =
        withContext(Dispatchers.Default) {
            val languages = Prefs.languages(context)
            val notes = ArrayList<String>()
            val texts = ArrayList<String>()
            var englishBlocks: List<TextBlock> = emptyList()
            var banglaBlocks: List<TextBlock> = emptyList()

            if ("eng" in languages) {
                runCatching {
                    val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                    try {
                        recognizer.processImage(bitmap)
                    } finally {
                        recognizer.close()
                    }
                }.onSuccess { result ->
                    texts += result.text
                    englishBlocks = result.textBlocks.flatMap { block ->
                        block.lines.mapNotNull { line ->
                            val box = line.boundingBox ?: return@mapNotNull null
                            TextBlock(line.text, box.left, box.top, box.right, box.bottom)
                        }
                    }
                }.onFailure { notes += "English OCR ব্যর্থ হয়েছে: ${it.message}" }
            }

            if ("ben" in languages) {
                if (!languageDataReady(context, "ben")) {
                    notes += "বাংলা ভাষার ফাইল নামানো হচ্ছে — প্রথমবার ইন্টারনেট লাগবে, তারপর অফলাইনে চলবে।"
                    runCatching { downloadLanguageData(context, "ben") }
                        .onFailure {
                            notes += "বাংলা ভাষার ফাইল নামানো যায়নি। ইন্টারনেট দেখে আবার চেষ্টা করো।"
                        }
                }
                if (languageDataReady(context, "ben")) {
                    runCatching { recognizeBangla(context, bitmap) }
                        .onSuccess { (text, blocks) ->
                            texts += text
                            banglaBlocks = blocks
                        }
                        .onFailure { notes += "বাংলা OCR ব্যর্থ হয়েছে: ${it.message}" }
                }
            }

            OcrResult(
                fullText = TextCleaner.merge(texts),
                blocks = mergeBlocks(englishBlocks, banglaBlocks),
                notes = notes
            )
        }

    /**
     * Merges the two engines' lines. Where an English-engine line and a
     * Bangla-engine line cover the same pixels, the one that actually
     * contains Bangla script wins (ML Kit Latin produces gibberish on
     * Bangla text); identical lines are de-duplicated by BlockCleanup.
     */
    private fun mergeBlocks(
        english: List<TextBlock>,
        bangla: List<TextBlock>
    ): List<TextBlock> {
        if (bangla.isEmpty()) return BlockCleanup.clean(english)
        if (english.isEmpty()) return BlockCleanup.clean(bangla)
        val keptEnglish = english.filter { eng ->
            bangla.none { ben ->
                ben.overlapRatio(eng) > 0.45f && containsBangla(ben.text)
            }
        }
        return BlockCleanup.clean(keptEnglish + bangla)
    }

    private fun containsBangla(text: String): Boolean =
        text.any { it in '\u0980'..'\u09FF' }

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

    /** Returns full text plus line blocks with bounding boxes. */
    private fun recognizeBangla(context: Context, bitmap: Bitmap): Pair<String, List<TextBlock>> {
        val tess = TessBaseAPI()
        try {
            val dataPath = context.filesDir.absolutePath
            check(tess.init(dataPath, "ben")) { "Tesseract init failed for ben" }
            // Tesseract works best on a plain ARGB bitmap.
            val argb = if (bitmap.config == Bitmap.Config.ARGB_8888) bitmap
                       else bitmap.copy(Bitmap.Config.ARGB_8888, false)
            tess.setImage(argb)
            val text = tess.getUTF8Text() ?: ""
            val blocks = runCatching { HocrParser.parseLines(tess.getHOCRText(0) ?: "") }
                .getOrDefault(emptyList())
            return text to blocks
        } finally {
            runCatching { tess.recycle() }
        }
    }
}
