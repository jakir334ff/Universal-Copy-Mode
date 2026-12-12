package com.md.juniversalcopy.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import kotlin.math.abs
import kotlin.math.min

/**
 * Draws tappable boxes around text blocks and lets the user toggle-select
 * them by tapping — the heart of the in-place Copy Mode experience.
 *
 * Used two ways with the same visual language:
 *  - Accessibility overlay: no background bitmap (the real app shows
 *    through, slightly dimmed), block bounds are screen pixels.
 *  - Scanner: the captured bitmap is drawn edge-to-edge behind the boxes,
 *    block bounds are bitmap pixels.
 *
 * Content is fit-centred into the view; taps are mapped back to content
 * coordinates.
 */
class SelectionView(context: Context) : View(context) {

    var blocks: List<TextBlock> = emptyList()
        set(value) {
            field = value
            selected.clear()
            invalidate()
            onSelectionChanged?.invoke(0)
        }

    /** Optional background image (scanner). Null = transparent + dim. */
    var backgroundBitmap: Bitmap? = null
        set(value) {
            field = value
            invalidate()
        }

    /** Content size the block bounds refer to (screen or bitmap pixels). */
    var contentWidth: Int = 0
    var contentHeight: Int = 0

    var onSelectionChanged: ((Int) -> Unit)? = null

    private val selected = LinkedHashSet<Int>()

    private val dimPaint = Paint().apply { color = Color.argb(110, 10, 6, 40) }
    private val boxStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = Ui.dp(context, 2).toFloat()
        color = Ui.ACCENT
    }
    private val boxFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(70, 255, 77, 141)
    }
    private val checkCircle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Ui.ACCENT
    }
    private val checkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = Ui.dp(context, 2).toFloat()
        strokeCap = Paint.Cap.ROUND
        color = Color.WHITE
    }
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    private fun scale(): Float {
        if (contentWidth <= 0 || contentHeight <= 0 || width == 0 || height == 0) return 1f
        return min(width.toFloat() / contentWidth, height.toFloat() / contentHeight)
    }

    private fun offsetX(): Float = (width - contentWidth * scale()) / 2f
    private fun offsetY(): Float = (height - contentHeight * scale()) / 2f

    private fun toViewRect(block: TextBlock): RectF {
        val s = scale()
        val pad = Ui.dp(context, 3).toFloat()
        return RectF(
            offsetX() + block.left * s - pad,
            offsetY() + block.top * s - pad,
            offsetX() + block.right * s + pad,
            offsetY() + block.bottom * s + pad
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val bitmap = backgroundBitmap
        if (bitmap != null && contentWidth > 0 && contentHeight > 0) {
            canvas.drawColor(Color.BLACK)
            val dest = RectF(
                offsetX(), offsetY(),
                offsetX() + contentWidth * scale(),
                offsetY() + contentHeight * scale()
            )
            canvas.drawBitmap(bitmap, null, dest, bitmapPaint)
            canvas.drawRect(dest, dimPaint)
        } else {
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), dimPaint)
        }

        val radius = Ui.dp(context, 8).toFloat()
        blocks.forEachIndexed { index, block ->
            val rect = toViewRect(block)
            if (index in selected) {
                canvas.drawRoundRect(rect, radius, radius, boxFill)
            }
            canvas.drawRoundRect(rect, radius, radius, boxStroke)
            if (index in selected) drawCheck(canvas, rect)
        }
    }

    private fun drawCheck(canvas: Canvas, rect: RectF) {
        val r = Ui.dp(context, 11).toFloat()
        val cx = rect.right - r * 0.4f
        val cy = rect.top + r * 0.4f
        canvas.drawCircle(cx, cy, r, checkCircle)
        val s = r * 0.55f
        canvas.drawLine(cx - s, cy, cx - s * 0.25f, cy + s * 0.75f, checkPaint)
        canvas.drawLine(cx - s * 0.25f, cy + s * 0.75f, cx + s, cy - s * 0.75f, checkPaint)
    }

    private var downX = 0f
    private var downY = 0f

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (abs(event.x - downX) < Ui.dp(context, 24) &&
                    abs(event.y - downY) < Ui.dp(context, 24)
                ) {
                    handleTap(event.x, event.y)
                }
                performClick()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun handleTap(viewX: Float, viewY: Float) {
        val s = scale()
        if (s <= 0f) return
        val contentX = (viewX - offsetX()) / s
        val contentY = (viewY - offsetY()) / s
        // Smallest block under the finger wins (nested boxes stay usable),
        // with a little finger-friendly slack around each box.
        val slack = Ui.dp(context, 6) / s
        val hit = blocks.indices
            .filter { i ->
                val b = blocks[i]
                contentX >= b.left - slack && contentX <= b.right + slack &&
                    contentY >= b.top - slack && contentY <= b.bottom + slack
            }
            .minByOrNull { blocks[it].area }
            ?: return
        if (hit in selected) selected.remove(hit) else selected.add(hit)
        invalidate()
        onSelectionChanged?.invoke(selected.size)
    }

    fun selectAll() {
        selected.clear()
        selected.addAll(blocks.indices)
        invalidate()
        onSelectionChanged?.invoke(selected.size)
    }

    fun clearSelection() {
        selected.clear()
        invalidate()
        onSelectionChanged?.invoke(0)
    }

    fun selectedCount(): Int = selected.size

    /** Selected blocks in reading order (the list is already sorted). */
    fun selectedBlocks(): List<TextBlock> =
        blocks.filterIndexed { index, _ -> index in selected }

    fun selectedText(): String = BlockCleanup.joinSelected(selectedBlocks())
}

/**
 * The bottom action bar shared by the accessibility overlay and the
 * scanner: Select all / Clear / (Scanner) / Close on one row, one big
 * Copy button below it. The Copy button shows how many blocks are picked.
 */
class SelectionBar(
    context: Context,
    showScanner: Boolean,
    private val onSelectAll: () -> Unit,
    private val onClear: () -> Unit,
    private val onScanner: (() -> Unit)?,
    private val onClose: () -> Unit,
    private val onCopy: () -> Unit
) : LinearLayout(context) {

    private val copyButton: Button

    init {
        orientation = VERTICAL
        background = Ui.rounded(Ui.BG, 24, context, Ui.BORDER)
        setPadding(
            Ui.dp(context, 14), Ui.dp(context, 12),
            Ui.dp(context, 14), Ui.dp(context, 14)
        )

        val topRow = LinearLayout(context).apply { orientation = HORIZONTAL }
        fun smallButton(text: String, action: () -> Unit): Button =
            Ui.button(context, text, Ui.SURFACE_LIGHT, size = 15f).apply {
                minHeight = Ui.dp(context, 50)
                setOnClickListener { action() }
            }

        val buttons = ArrayList<Button>()
        buttons += smallButton("সব বেছে নাও") { onSelectAll() }
        buttons += smallButton("বাদ দাও") { onClear() }
        if (showScanner && onScanner != null) {
            buttons += smallButton("📷 Scanner") { onScanner?.invoke() }
        }
        buttons += smallButton("✕ বন্ধ") { onClose() }
        buttons.forEachIndexed { index, button ->
            val params = LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            if (index > 0) params.marginStart = Ui.dp(context, 8)
            button.layoutParams = params
            topRow.addView(button)
        }
        addView(topRow)

        copyButton = Ui.button(context, "📋 কপি করো", Ui.ACCENT, size = 19f).apply {
            minHeight = Ui.dp(context, 60)
            setOnClickListener { onCopy() }
        }
        addView(copyButton)
        setSelectedCount(0)
    }

    fun setSelectedCount(count: Int) {
        copyButton.text = if (count > 0) "📋 কপি করো (${count}টা বেছে নিয়েছ)" else "📋 কপি করো"
        copyButton.isEnabled = count > 0
        copyButton.alpha = if (count > 0) 1f else 0.45f
    }
}
