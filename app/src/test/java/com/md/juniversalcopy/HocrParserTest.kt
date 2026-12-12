package com.md.juniversalcopy

import com.md.juniversalcopy.ocr.HocrParser
import org.junit.Assert.assertEquals
import org.junit.Test

class HocrParserTest {

    @Test fun parsesBanglaLinesWithBoxes() {
        val hocr = """
            <div class='ocr_page' title='image ""; bbox 0 0 1000 2000'>
             <p class='ocr_par' title="bbox 10 20 900 200">
              <span class='ocr_line' id='line_1_1' title="bbox 10 20 500 70; baseline 0 -5">
               <span class='ocrx_word' title='bbox 10 20 200 70'>আমি</span>
               <span class='ocrx_word' title='bbox 210 20 500 70'>বাংলায়</span>
              </span>
              <span class='ocr_line' id='line_1_2' title="bbox 10 90 400 140; baseline 0 -5">
               <span class='ocrx_word' title='bbox 10 90 400 140'>গান গাই</span>
              </span>
             </p>
            </div>
        """.trimIndent()

        val lines = HocrParser.parseLines(hocr)
        assertEquals(2, lines.size)
        assertEquals("আমি বাংলায়", lines[0].text)
        assertEquals(10, lines[0].left)
        assertEquals(500, lines[0].right)
        assertEquals("গান গাই", lines[1].text)
        assertEquals(90, lines[1].top)
    }

    @Test fun emptyInputGivesEmptyList() {
        assertEquals(0, HocrParser.parseLines("").size)
        assertEquals(0, HocrParser.parseLines("<html></html>").size)
    }
}
