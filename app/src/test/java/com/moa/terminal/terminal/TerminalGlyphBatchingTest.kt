package com.moa.terminal.terminal

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TerminalGlyphBatchingTest {
    private fun cell(text: String, width: Int = 1) = Cell(text, TextStyle(), width)

    @Test
    fun onlySingleColumnAsciiMayShareOneTextDrawCall() {
        assertTrue(isAsciiBatchCell(cell("M")))
        assertTrue(isAsciiBatchCell(cell(" ")))
        assertFalse(isAsciiBatchCell(cell("░")))
        assertFalse(isAsciiBatchCell(cell("█")))
        assertFalse(isAsciiBatchCell(cell("│")))
        assertFalse(isAsciiBatchCell(cell("한", width = 2)))
        assertFalse(isAsciiBatchCell(cell("", width = 0)))
    }
}
