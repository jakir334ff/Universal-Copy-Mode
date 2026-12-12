package com.md.juniversalcopy.capture

import android.graphics.Bitmap
import com.md.juniversalcopy.ocr.OcrResult

/** Hands the screenshot + OCR result from the capture service to the result screen. */
object OcrResultHolder {
    var bitmap: Bitmap? = null
    var result: OcrResult? = null
    var source: String = "ocr"

    fun clear() {
        bitmap = null
        result = null
    }
}
