package com.md.juniversalcopy.ocr

import com.md.juniversalcopy.ui.TextBlock

/**
 * Extracts text lines with bounding boxes from Tesseract's hOCR output,
 * so Bangla scanner results get the same tappable boxes as English ones.
 * Pure string parsing — unit-tested on the JVM.
 *
 * hOCR line shape:
 * <span class='ocr_line' id='line_1_1' title="bbox 10 20 300 60; baseline 0 -5">
 *   <span class='ocrx_word' ...>শব্দ</span> ...
 * </span>
 */
object HocrParser {

    private val bboxRegex = Regex("""bbox\s+(\d+)\s+(\d+)\s+(\d+)\s+(\d+)""")
    private val tagRegex = Regex("""<[^>]+>""")

    fun parseLines(hocr: String): List<TextBlock> {
        if (hocr.isBlank()) return emptyList()
        val blocks = ArrayList<TextBlock>()
        // Split into one chunk per ocr_line; the chunk starts with the
        // line's own title="bbox ..." and contains its word spans.
        val chunks = hocr.split("ocr_line")
        for (chunk in chunks.drop(1)) {
            val bbox = bboxRegex.find(chunk) ?: continue
            // Only the part up to the end of this line element: word spans
            // close before the line span, and the next ocr_par/ocr_carea
            // marks a new region. Cutting at the first closing sequence of
            // the line keeps stray text from following elements out.
            val body = chunk.substringAfter(">", "")
                // The split leaves the next line's partial "<span class='"
                // at the end of this chunk; drop any incomplete tag.
                .replace(Regex("<[^>]*$"), " ")
            val text = unescape(
                body.replace(tagRegex, " ")
                    .replace(Regex("\\s+"), " ")
                    .trim()
            )
            if (text.isEmpty()) continue
            val (left, top, right, bottom) = bbox.destructured
            blocks += TextBlock(
                text = text,
                left = left.toInt(),
                top = top.toInt(),
                right = right.toInt(),
                bottom = bottom.toInt()
            )
        }
        return blocks
    }

    private fun unescape(text: String): String = text
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&amp;", "&")
}
