package com.md.juniversalcopy.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Bundle
import android.view.MotionEvent
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.md.juniversalcopy.capture.OcrResultHolder
import com.md.juniversalcopy.data.Repository
import com.md.juniversalcopy.ocr.OcrEngine
import com.md.juniversalcopy.ocr.OcrResult
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min

/**
 * Text-selection screen shown after a capture.
 * - Drag on the screenshot to crop an area and OCR only that part.
 * - Switch between blocks / lines / words and tick what to copy.
 * - Copying always also saves permanently into Room.
 */
class ResultActivity : ComponentActivity() {

    private lateinit var cropView: CropImageView
    private lateinit var listContainer: LinearLayout
    private lateinit var fullTextInput: EditText
    private var result: OcrResult? = null
    private var mode = MODE_LINES
    private val checkBoxes = ArrayList<CheckBox>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        result = OcrResultHolder.result
        val bitmap = OcrResultHolder.bitmap
        if (result == null && bitmap == null) {
            Toast.makeText(this, "কোনো লেখা পাওয়া যায়নি", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        buildUi(bitmap)
        showResult()
    }

    private fun buildUi(bitmap: Bitmap?) {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Ui.BG)
            setPadding(Ui.dp(context, 16), Ui.dp(context, 16), Ui.dp(context, 16), Ui.dp(context, 16))
        }
        root.addView(Ui.title(this, "লেখা বেছে নাও"))
        result?.notes?.forEach { root.addView(Ui.muted(this, it)) }

        if (bitmap != null) {
            cropView = CropImageView(this).apply {
                setImageBitmap(bitmap)
                adjustViewBounds = true
                maxHeight = Ui.dp(context, 300)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = Ui.dp(context, 10) }
            }
            root.addView(cropView)
            root.addView(Ui.muted(this, "ছবির ওপর আঙুল টেনে অংশ বেছে নাও, তারপর নিচের বোতামে শুধু ওই অংশের লেখা পড়ো।"))
            root.addView(Ui.button(this, "✂️ বেছে নেওয়া অংশের লেখা পড়ো", Ui.BLUE).apply {
                setOnClickListener { ocrCroppedArea(bitmap) }
            })
        }

        root.addView(Ui.row(
            this,
            Ui.button(this, "ব্লক", Ui.SURFACE).apply { setOnClickListener { mode = MODE_BLOCKS; showResult() } },
            Ui.button(this, "লাইন", Ui.SURFACE).apply { setOnClickListener { mode = MODE_LINES; showResult() } },
            Ui.button(this, "শব্দ", Ui.SURFACE).apply { setOnClickListener { mode = MODE_WORDS; showResult() } }
        ))

        listContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(listContainer)

        fullTextInput = EditText(this).apply {
            hint = "পুরো লেখা (চাইলে ঠিক করে নাও)"
            setTextColor(Ui.TEXT)
            setHintTextColor(Ui.MUTED)
            setBackgroundColor(Ui.SURFACE)
            minLines = 4
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = Ui.dp(context, 12) }
        }
        root.addView(fullTextInput)

        root.addView(Ui.row(
            this,
            Ui.button(this, "📋 বেছে নেওয়া কপি + সেভ", Ui.GREEN).apply {
                setOnClickListener {
                    val selected = checkBoxes.filter { it.isChecked }
                        .joinToString(if (mode == MODE_WORDS) " " else "\n") { it.text.toString() }
                    Ui.copyAndSave(this@ResultActivity, selected, OcrResultHolder.source)
                }
            },
            Ui.button(this, "📋 সব কপি + সেভ", Ui.BLUE).apply {
                setOnClickListener {
                    Ui.copyAndSave(this@ResultActivity, fullTextInput.text.toString(), OcrResultHolder.source)
                }
            }
        ))
        root.addView(Ui.row(
            this,
            Ui.button(this, "💾 শুধু সেভ", Ui.SURFACE).apply {
                setOnClickListener { saveOnly() }
            },
            Ui.button(this, "বন্ধ", Ui.SURFACE).apply {
                setOnClickListener { finish() }
            }
        ))

        setContentView(ScrollView(this).apply {
            setBackgroundColor(Ui.BG)
            addView(root)
        })
    }

    private fun showResult() {
        val current = result ?: return
        fullTextInput.setText(current.fullText)
        listContainer.removeAllViews()
        checkBoxes.clear()
        val pieces: List<String> = when (mode) {
            MODE_BLOCKS -> current.blocks.map { it.text }
            MODE_WORDS -> current.blocks.flatMap { it.words }
            else -> current.blocks.flatMap { it.lines }.ifEmpty {
                current.fullText.lines().filter { it.isNotBlank() }
            }
        }
        if (pieces.isEmpty()) {
            listContainer.addView(Ui.muted(this, "কোনো লেখা পাওয়া যায়নি। পরিষ্কার স্ক্রিনে আবার চেষ্টা করো, অথবা Settings-এ ঠিক ভাষা বেছে নাও।"))
            return
        }
        pieces.forEach { piece ->
            val box = CheckBox(this).apply {
                text = piece
                isChecked = true
                setTextColor(Ui.TEXT)
                textSize = 16f
                setPadding(Ui.dp(context, 6), Ui.dp(context, 6), Ui.dp(context, 6), Ui.dp(context, 6))
            }
            checkBoxes += box
            listContainer.addView(box)
        }
    }

    private fun ocrCroppedArea(bitmap: Bitmap) {
        val crop = cropView.cropBitmap(bitmap)
        if (crop == null) {
            Toast.makeText(this, "আগে ছবির ওপর আঙুল টেনে অংশ বেছে নাও", Toast.LENGTH_LONG).show()
            return
        }
        Toast.makeText(this, "লেখা পড়ছি…", Toast.LENGTH_SHORT).show()
        lifecycleScope.launch {
            result = OcrEngine.recognize(this@ResultActivity, crop)
            showResult()
        }
    }

    private fun saveOnly() {
        val text = fullTextInput.text.toString().trim()
        if (text.isEmpty()) {
            Toast.makeText(this, "সেভ করার মতো লেখা নেই", Toast.LENGTH_SHORT).show()
            return
        }
        lifecycleScope.launch {
            val saved = Repository.save(this@ResultActivity, text, OcrResultHolder.source)
            Toast.makeText(
                this@ResultActivity,
                if (saved != null) "Saved Copies-এ সেভ হয়েছে ✅" else "আগেই Saved Copies-এ আছে",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    override fun onDestroy() {
        OcrResultHolder.clear()
        super.onDestroy()
    }

    companion object {
        private const val MODE_BLOCKS = 0
        private const val MODE_LINES = 1
        private const val MODE_WORDS = 2
    }
}

/** ImageView with a drag-to-select rectangle, mapped back to bitmap pixels. */
class CropImageView(context: android.content.Context) : ImageView(context) {
    private var startX = 0f
    private var startY = 0f
    private var endX = 0f
    private var endY = 0f
    private var selecting = false
    private val paint = Paint().apply {
        color = Color.parseColor("#1F6FEB")
        style = Paint.Style.STROKE
        strokeWidth = 4f
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                startX = event.x; startY = event.y
                endX = event.x; endY = event.y
                selecting = true
                parent?.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> {
                endX = event.x; endY = event.y
                invalidate()
            }
            MotionEvent.ACTION_UP -> parent?.requestDisallowInterceptTouchEvent(false)
        }
        return true
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (selecting) {
            canvas.drawRect(
                RectF(min(startX, endX), min(startY, endY), max(startX, endX), max(startY, endY)),
                paint
            )
        }
    }

    fun cropBitmap(bitmap: Bitmap): Bitmap? {
        if (!selecting || width == 0 || height == 0) return null
        val scaleX = bitmap.width.toFloat() / width
        val scaleY = bitmap.height.toFloat() / height
        val left = (min(startX, endX) * scaleX).toInt().coerceIn(0, bitmap.width - 1)
        val top = (min(startY, endY) * scaleY).toInt().coerceIn(0, bitmap.height - 1)
        val right = (max(startX, endX) * scaleX).toInt().coerceIn(left + 1, bitmap.width)
        val bottom = (max(startY, endY) * scaleY).toInt().coerceIn(top + 1, bitmap.height)
        if (right - left < 20 || bottom - top < 20) return null
        return Bitmap.createBitmap(bitmap, left, top, right - left, bottom - top)
    }
}
