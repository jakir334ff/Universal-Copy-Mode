package com.md.juniversalcopy

import com.md.juniversalcopy.ocr.TextCleaner
import org.junit.Assert.assertEquals
import org.junit.Test

class TextCleanerTest {
    @Test fun cleanTrimsAndCollapsesBlankLines() {
        assertEquals("a\n\nb", TextCleaner.clean("\n a \n\n\n\nb \n"))
    }

    @Test fun mergeDropsDuplicateLines() {
        assertEquals(
            "Hello\nWorld\nবাংলা",
            TextCleaner.merge(listOf("Hello\nWorld", "hello\nবাংলা"))
        )
    }
}
