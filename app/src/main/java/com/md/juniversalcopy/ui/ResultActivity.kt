package com.md.juniversalcopy.ui

import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import com.md.juniversalcopy.capture.OcrResultHolder

/**
 * Scanner result screen. It deliberately feels like the Copy Mode
 * overlay, not like "going inside the app": the captured screen fills
 * the display edge-to-edge, OCR lines are tappable boxes on top of it,
 * and the same bottom bar (সব বেছে নাও / বাদ দাও / ✕ বন্ধ / big কপি
 * করো) sits below. Copying or closing returns to the previous app.
 *
 * If OCR found no boxed lines but did find text, the text is shown as
 * tappable rows instead so nothing is ever a dead end.
 */
class ResultActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val result = OcrResultHolder.result
        val bitmap = OcrResultHolder.bitmap
        if (result == null && bitmap == null) {
            Toast.makeText(this, "কোনো লেখা পাওয়া যায়নি", Toast.LENGTH_LONG).show()
            finish()
            return
        }

        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }

        val selection = SelectionView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        if (bitmap != null) {
            selection.contentWidth = bitmap.width
            selection.contentHeight = bitmap.height
            selection.backgroundBitmap = bitmap
        }
        root.addView(selection)

        // Header hint, floating over the image like the overlay.
        root.addView(TextView(this).apply {
            text = "যে লেখা কপি করবে, বাক্সগুলোতে চাপ দিয়ে বেছে নাও"
            setTextColor(Color.WHITE)
            textSize = 15f
            gravity = Gravity.CENTER
            background = Ui.rounded(Color.argb(200, 20, 16, 46), 16, context)
            setPadding(
                Ui.dp(context, 16), Ui.dp(context, 10),
                Ui.dp(context, 16), Ui.dp(context, 10)
            )
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP
            ).apply {
                val margin = Ui.dp(this@ResultActivity, 12)
                setMargins(margin, margin, margin, 0)
            }
        })

        val notes = result?.notes.orEmpty()
        val blocks = result?.blocks.orEmpty()
        val fallbackLines = if (blocks.isEmpty()) {
            result?.fullText?.lines()?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
        } else emptyList()

        // Text-row fallback (OCR text without boxes) + notes, above the bar.
        var fallbackSelection: (() -> String)? = null
        if (fallbackLines.isNotEmpty() || notes.isNotEmpty()) {
            val panel = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = Ui.rounded(Ui.BG, 20, context, Ui.BORDER)
                setPadding(
                    Ui.dp(context, 16), Ui.dp(context, 12),
                    Ui.dp(context, 16), Ui.dp(context, 12)
                )
            }
            notes.forEach { panel.addView(Ui.muted(this, it)) }
            if (fallbackLines.isNotEmpty()) {
                panel.addView(Ui.body(this, "লেখায় চাপ দিয়ে বেছে নাও:"))
                val chosen = LinkedHashSet<Int>()
                fallbackLines.forEachIndexed { index, line ->
                    val row = Ui.body(this, "☐  $line", 16f).apply {
                        setPadding(
                            Ui.dp(context, 10), Ui.dp(context, 10),
                            Ui.dp(context, 10), Ui.dp(context, 10)
                        )
                        background = Ui.rounded(Ui.SURFACE, 12, context)
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        ).apply { topMargin = Ui.dp(context, 6) }
                        setOnClickListener {
                            if (index in chosen) {
                                chosen.remove(index)
                                text = "☐  $line"
                                background = Ui.rounded(Ui.SURFACE, 12, context)
                            } else {
                                chosen.add(index)
                                text = "☑  $line"
                                background = Ui.rounded(Ui.PRIMARY, 12, context)
                            }
                            updateBarCount(chosen.size)
                        }
                    }
                    panel.addView(row)
                }
                fallbackSelection = {
                    fallbackLines.filterIndexed { index, _ -> index in chosen }
                        .joinToString("\n")
                }
                // Select-all / clear also drive the fallback rows via the
                // bar callbacks below.
                fallbackSelectAll = {
                    chosen.clear()
                    chosen.addAll(fallbackLines.indices)
                    refreshFallbackRows(panel, fallbackLines, chosen)
                    updateBarCount(chosen.size)
                }
                fallbackClear = {
                    chosen.clear()
                    refreshFallbackRows(panel, fallbackLines, chosen)
                    updateBarCount(0)
                }
            }
            val scroll = ScrollView(this).apply {
                addView(panel)
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM
                ).apply {
                    val margin = Ui.dp(this@ResultActivity, 12)
                    setMargins(margin, 0, margin, Ui.dp(context, 168))
                    height = ViewGroup.LayoutParams.WRAP_CONTENT
                }
            }
            // Keep the panel from covering the whole image.
            scroll.post {
                val maxHeight = (root.height * 0.45f).toInt()
                if (maxHeight > 0 && scroll.height > maxHeight) {
                    scroll.layoutParams = (scroll.layoutParams as FrameLayout.LayoutParams)
                        .apply { height = maxHeight }
                }
            }
            root.addView(scroll)
        }

        if (blocks.isEmpty() && fallbackLines.isEmpty()) {
            root.addView(emptyCard(notes))
        }

        val bar = SelectionBar(
            context = this,
            showScanner = false,
            onSelectAll = {
                selection.selectAll()
                fallbackSelectAll?.invoke()
            },
            onClear = {
                selection.clearSelection()
                fallbackClear?.invoke()
            },
            onScanner = null,
            onClose = { finish() },
            onCopy = {
                val text = selection.selectedText()
                    .ifEmpty { fallbackSelection?.invoke().orEmpty() }
                if (text.isNotEmpty()) {
                    Ui.copyAndSave(this, text, OcrResultHolder.source)
                    finish()
                }
            }
        )
        barRef = bar
        selection.onSelectionChanged = { count ->
            if (fallbackLines.isEmpty()) bar.setSelectedCount(count)
        }
        selection.blocks = blocks
        root.addView(
            bar,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            ).apply {
                val margin = Ui.dp(this@ResultActivity, 12)
                setMargins(margin, 0, margin, margin)
            }
        )

        setContentView(root)
    }

    private var barRef: SelectionBar? = null
    private var fallbackSelectAll: (() -> Unit)? = null
    private var fallbackClear: (() -> Unit)? = null

    private fun updateBarCount(count: Int) {
        barRef?.setSelectedCount(count)
    }

    private fun refreshFallbackRows(
        panel: LinearLayout,
        lines: List<String>,
        chosen: Set<Int>
    ) {
        // Rows were added after the notes + heading; find them by tag-less
        // position from the end of the panel.
        val firstRow = panel.childCount - lines.size
        lines.forEachIndexed { index, line ->
            val row = panel.getChildAt(firstRow + index) as? TextView ?: return@forEachIndexed
            val isChosen = index in chosen
            row.text = (if (isChosen) "☑  " else "☐  ") + line
            row.background = Ui.rounded(
                if (isChosen) Ui.PRIMARY else Ui.SURFACE, 12, this
            )
        }
    }

    private fun emptyCard(notes: List<String>): View {
        val card = Ui.card(this).apply {
            addView(Ui.title(context, "কোনো লেখা পাওয়া যায়নি", 19f))
            addView(Ui.muted(
                context,
                "পরিষ্কার, বড় লেখা আছে এমন স্ক্রিনে আবার Scanner চালাও। " +
                    "বাংলা লেখার জন্য প্রথমবার ইন্টারনেটে ভাষার ফাইল নামা লাগতে পারে।"
            ))
            notes.forEach { addView(Ui.muted(context, it)) }
            addView(Ui.button(context, "বন্ধ করো", Ui.ACCENT).apply {
                setOnClickListener { finish() }
            })
        }
        card.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER
        ).apply {
            val margin = Ui.dp(this@ResultActivity, 24)
            setMargins(margin, 0, margin, 0)
        }
        return card
    }

    override fun onDestroy() {
        OcrResultHolder.clear()
        super.onDestroy()
    }
}
