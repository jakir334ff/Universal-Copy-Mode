package com.md.juniversalcopy.ui

/**
 * One tappable piece of text on screen / in a scanned image.
 * Bounds are in "content" pixels: screen pixels for the accessibility
 * overlay, bitmap pixels for the scanner. Pure data, no Android types,
 * so the cleanup logic below is unit-testable on the JVM.
 */
data class TextBlock(
    val text: String,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
    val area: Long get() = width.toLong() * height.toLong()

    fun containsPoint(x: Float, y: Float): Boolean =
        x >= left && x <= right && y >= top && y <= bottom

    /** True when [other] sits (almost) completely inside this block. */
    fun contains(other: TextBlock, tolerance: Int = 4): Boolean =
        other.left >= left - tolerance && other.top >= top - tolerance &&
            other.right <= right + tolerance && other.bottom <= bottom + tolerance

    /** Intersection-over-union of the two bounds, 0f..1f. */
    fun overlapRatio(other: TextBlock): Float {
        val l = maxOf(left, other.left)
        val t = maxOf(top, other.top)
        val r = minOf(right, other.right)
        val b = minOf(bottom, other.bottom)
        if (r <= l || b <= t) return 0f
        val intersection = (r - l).toLong() * (b - t).toLong()
        val union = area + other.area - intersection
        return if (union <= 0L) 0f else intersection.toFloat() / union.toFloat()
    }
}

/**
 * Turns the raw pile of text nodes from the accessibility tree (or OCR
 * engines) into a clean list of tappable blocks: no exact duplicates, no
 * child block whose text is already inside a bigger parent block, reading
 * order top-to-bottom.
 */
object BlockCleanup {

    fun normalize(text: String): String =
        text.replace('\u00A0', ' ')
            .lines()
            .map { it.replace(Regex("\\s+"), " ").trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")

    private fun key(text: String): String = normalize(text).lowercase()

    fun clean(raw: List<TextBlock>, maxBlocks: Int = 150): List<TextBlock> {
        // 1. Normalize text, drop empties and degenerate bounds.
        var blocks = raw.mapNotNull { block ->
            val text = normalize(block.text)
            if (text.isEmpty() || block.width <= 0 || block.height <= 0) null
            else block.copy(text = text)
        }

        // 2. Drop exact duplicates and near-identical overlapping copies
        //    (same text, bounds almost the same): keep the larger one.
        blocks = blocks.sortedByDescending { it.area }
        val kept = ArrayList<TextBlock>()
        for (block in blocks) {
            val duplicate = kept.any { existing ->
                key(existing.text) == key(block.text) &&
                    (existing.contains(block) || existing.overlapRatio(block) > 0.7f)
            }
            if (!duplicate) kept += block
        }
        blocks = kept

        // 3. Drop a block when a bigger block contains it AND already
        //    contains its text (typical: a container's contentDescription
        //    repeating its children's text, or a paragraph node over its
        //    line nodes). The bigger block stays tappable as one piece.
        blocks = blocks.filter { block ->
            blocks.none { other ->
                other !== block &&
                    other.area > block.area &&
                    other.contains(block) &&
                    key(other.text).contains(key(block.text))
            }
        }

        // 4. Cap the count (keep the biggest), then reading order.
        if (blocks.size > maxBlocks) {
            blocks = blocks.sortedByDescending { it.area }.take(maxBlocks)
        }
        return blocks.sortedWith(compareBy({ it.top }, { it.left }))
    }

    /** Joins the selected blocks (already in reading order) for copying. */
    fun joinSelected(selected: List<TextBlock>): String =
        selected.joinToString("\n") { it.text }.trim()
}
