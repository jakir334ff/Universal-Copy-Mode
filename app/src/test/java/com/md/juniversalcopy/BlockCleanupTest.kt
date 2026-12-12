package com.md.juniversalcopy

import com.md.juniversalcopy.ui.BlockCleanup
import com.md.juniversalcopy.ui.TextBlock
import org.junit.Assert.assertEquals
import org.junit.Test

class BlockCleanupTest {

    @Test fun dropsExactDuplicates() {
        val blocks = BlockCleanup.clean(
            listOf(
                TextBlock("Hello", 0, 0, 100, 40),
                TextBlock("Hello", 0, 0, 100, 40),
                TextBlock("World", 0, 50, 100, 90)
            )
        )
        assertEquals(listOf("Hello", "World"), blocks.map { it.text })
    }

    @Test fun keepsSameTextAtDifferentPlaces() {
        val blocks = BlockCleanup.clean(
            listOf(
                TextBlock("OK", 0, 0, 60, 40),
                TextBlock("OK", 0, 500, 60, 540)
            )
        )
        assertEquals(2, blocks.size)
    }

    @Test fun dropsChildWhoseTextIsInsideParent() {
        val blocks = BlockCleanup.clean(
            listOf(
                TextBlock("প্রথম লাইন\nদ্বিতীয় লাইন", 0, 0, 400, 120),
                TextBlock("প্রথম লাইন", 0, 0, 400, 55),
                TextBlock("দ্বিতীয় লাইন", 0, 60, 400, 115)
            )
        )
        assertEquals(listOf("প্রথম লাইন\nদ্বিতীয় লাইন"), blocks.map { it.text })
    }

    @Test fun keepsChildWithDifferentTextInsideParent() {
        val blocks = BlockCleanup.clean(
            listOf(
                TextBlock("শিরোনাম", 0, 0, 400, 120),
                TextBlock("বোতাম", 10, 70, 110, 110)
            )
        )
        assertEquals(2, blocks.size)
    }

    @Test fun readingOrderTopToBottom() {
        val blocks = BlockCleanup.clean(
            listOf(
                TextBlock("নিচের", 0, 300, 100, 340),
                TextBlock("উপরের", 0, 10, 100, 50)
            )
        )
        assertEquals(listOf("উপরের", "নিচের"), blocks.map { it.text })
    }

    @Test fun joinSelectedUsesNewlines() {
        val joined = BlockCleanup.joinSelected(
            listOf(
                TextBlock("এক", 0, 0, 10, 10),
                TextBlock("দুই", 0, 20, 10, 30)
            )
        )
        assertEquals("এক\nদুই", joined)
    }
}
