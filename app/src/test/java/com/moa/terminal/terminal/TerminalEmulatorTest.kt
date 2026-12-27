package com.moa.terminal.terminal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TerminalEmulatorTest {
    private fun lineText(emulator: TerminalEmulator, row: Int): String {
        val line = emulator.snapshot().lines[row]
        val sb = StringBuilder()
        for (cell in line.cells) {
            when {
                cell == null -> sb.append(' ')
                cell.width == 0 -> Unit
                else -> sb.append(cell.text)
            }
        }
        return sb.toString().trimEnd()
    }

    @Test
    fun hangulSyllablesUseTwoCellsAndStayIntact() {
        val em = TerminalEmulator(20, 3)
        em.feed("한글 테스트")
        val snap = em.snapshot()
        assertEquals("한글 테스트", lineText(em, 0))
        assertEquals("한", snap.lines[0].cells[0]?.text)
        assertEquals(2, snap.lines[0].cells[0]?.width)
        assertEquals(0, snap.lines[0].cells[1]?.width)
        assertEquals("글", snap.lines[0].cells[2]?.text)
        assertEquals(11, snap.cursorCol)
        assertEquals(0, snap.cursorRow)
    }

    @Test
    fun wideCharacterAtRightEdgeWrapsBeforePrinting() {
        val em = TerminalEmulator(5, 3)
        em.feed("가나다")
        val snap = em.snapshot()
        assertEquals("가나", lineText(em, 0))
        assertEquals("다", lineText(em, 1))
        assertTrue(snap.lines[0].wrapped)
        assertEquals(1, snap.cursorRow)
        assertEquals(2, snap.cursorCol)
    }

    @Test
    fun combiningMarkAttachesToPreviousCell() {
        val em = TerminalEmulator(10, 2)
        em.feed("e\u0301X")
        val snap = em.snapshot()
        assertEquals("e\u0301", snap.lines[0].cells[0]?.text)
        assertEquals(1, snap.lines[0].cells[0]?.width)
        assertEquals("X", snap.lines[0].cells[1]?.text)
        assertEquals(2, snap.cursorCol)
    }

    @Test
    fun sgrBasicAndExtendedColorsAreParsed() {
        val em = TerminalEmulator(20, 2)
        em.feed("\u001b[31;1;44mX\u001b[0mY")
        var snap = em.snapshot()
        val x = snap.lines[0].cells[0]!!
        assertEquals(TerminalPalette.colors[1], x.style.fg)
        assertEquals(TerminalPalette.colors[4], x.style.bg)
        assertTrue(x.style.flags and FLAG_BOLD != 0)
        assertEquals(DEFAULT_FG, snap.lines[0].cells[1]!!.style.fg)

        em.feed("\r\u001b[38;2;18;52;86;48;5;214mZ")
        snap = em.snapshot()
        val z = snap.lines[0].cells[0]!!
        assertEquals(0xFF123456.toInt(), z.style.fg)
        assertEquals(TerminalPalette.colors[214], z.style.bg)
    }

    @Test
    fun cursorAddressingAndEraseInLine() {
        val em = TerminalEmulator(10, 3)
        em.feed("hello\r\nworld")
        em.feed("\u001b[1;2H")
        var snap = em.snapshot()
        assertEquals(0, snap.cursorRow)
        assertEquals(1, snap.cursorCol)
        em.feed("\u001b[2K")
        assertEquals("", lineText(em, 0))
        assertEquals("world", lineText(em, 1))
        snap = em.snapshot()
        assertEquals(0, snap.cursorRow)
        assertEquals(1, snap.cursorCol)
    }

    @Test
    fun primaryScrollbackKeepsOldLinesAndSnapshotOffsetShowsThem() {
        val em = TerminalEmulator(10, 2)
        em.feed("one\r\ntwo\r\nthree")
        val live = em.snapshot()
        assertEquals("two", lineText(em, 0))
        assertEquals("three", lineText(em, 1))
        assertEquals(1, em.historySize())
        assertTrue(live.cursorVisible)
        val scrolled = em.snapshot(1)
        assertEquals("one", scrolled.lines[0].asText())
        assertEquals("two", scrolled.lines[1].asText())
        assertFalse(scrolled.cursorVisible)
        assertEquals("one", em.snapshot(999).lines[0].asText())
    }

    private fun TerminalLine.asText(): String = buildString {
        for (cell in cells) {
            if (cell == null) append(' ') else if (cell.width != 0) append(cell.text)
        }
    }.trimEnd()

    @Test
    fun alternateScreenRestoresMainScreenAndCursor() {
        val em = TerminalEmulator(20, 3)
        em.feed("main")
        em.feed("\u001b[?1049h")
        var snap = em.snapshot()
        assertTrue(snap.usingAltScreen)
        assertEquals("", lineText(em, 0))
        em.feed("alt")
        assertEquals("alt", lineText(em, 0))
        em.feed("\u001b[?1049l")
        snap = em.snapshot()
        assertFalse(snap.usingAltScreen)
        assertEquals("main", lineText(em, 0))
        assertEquals(4, snap.cursorCol)
        assertEquals(0, snap.cursorRow)
    }

    @Test
    fun privateModesOscTitleAndDeviceReplies() {
        val em = TerminalEmulator(20, 3)
        val replies = StringBuilder()
        em.onReply = { replies.append(it) }
        em.feed("\u001b[?2004h\u001b[?1h")
        assertTrue(em.isBracketedPaste())
        assertTrue(em.isAppCursorKeys())
        em.feed("\u001b]2;빌드 서버 — zsh\u0007")
        assertEquals("빌드 서버 — zsh", em.title)
        em.feed("\u001b[6n\u001b[c")
        assertEquals("\u001b[1;1R\u001b[?1;2c", replies.toString())
        em.feed("\u001b[?2004l\u001b[?1l")
        assertFalse(em.isBracketedPaste())
        assertFalse(em.isAppCursorKeys())
    }

    @Test
    fun shrinkingRowsMovesTopLinesToScrollbackAndKeepsCursorOnContent() {
        val em = TerminalEmulator(10, 4)
        em.feed("a\r\nb\r\nc\r\nd")
        assertEquals(3, em.snapshot().cursorRow)
        em.resize(10, 2)
        val snap = em.snapshot()
        assertEquals(2, em.historySize())
        assertEquals("c", lineText(em, 0))
        assertEquals("d", lineText(em, 1))
        assertEquals(1, snap.cursorRow)
        em.resize(10, 4)
        assertEquals(4, em.snapshot().rows)
        assertEquals("c", lineText(em, 0))
        assertEquals("d", lineText(em, 1))
        assertEquals("", lineText(em, 2))
    }

    @Test
    fun shrinkingRowsKeepsPromptAtTopWhenCursorIsAlreadyVisible() {
        val em = TerminalEmulator(40, 31)
        em.feed("moa-test$ ")
        assertEquals(0, em.snapshot().cursorRow)
        em.resize(40, 29)
        val snap = em.snapshot()
        assertEquals("moa-test$", lineText(em, 0))
        assertEquals(0, snap.cursorRow)
        assertEquals(10, snap.cursorCol)
        assertEquals("IME-open shrink must not push a top prompt into scrollback", 0, em.historySize())
        em.resize(40, 20)
        assertEquals("moa-test$", lineText(em, 0))
        assertEquals(0, em.historySize())
    }

    @Test
    fun shrinkingColumnsNeverLeavesHalfWideGlyph() {
        val em = TerminalEmulator(6, 2)
        em.feed("한글")
        em.resize(3, 2)
        val snap = em.snapshot()
        assertEquals("한글", lineText(em, 0))
        // The second syllable no longer fits as a wide glyph, so it is normalized to width 1.
        assertEquals(1, snap.lines[0].cells[2]?.width)
        assertEquals(2, snap.cursorCol)
    }

    @Test
    fun decLineDrawingAndTabsAndCarriageReturn() {
        val em = TerminalEmulator(20, 2)
        em.feed("\u001b(0q\u001b(Bq")
        assertEquals("─q", lineText(em, 0))
        em.feed("\r\tX")
        val snap = em.snapshot()
        assertEquals(8, snap.lines[0].cells.indexOfFirst { it?.text == "X" })
        assertEquals(9, snap.cursorCol)
    }

    @Test
    fun newlineOnLastRowPushesScrollback() {
        val em = TerminalEmulator(8, 2)
        em.feed("first\r\nsecond")
        em.feed("\r\nthird")
        assertEquals(1, em.historySize())
        assertEquals("second", lineText(em, 0))
        assertEquals("third", lineText(em, 1))
    }

    @Test
    fun wideGlyphContinuationFromWrappedInputCanBeOverwrittenSafely() {
        val em = TerminalEmulator(5, 2)
        em.feed("가나다")
        em.feed("\u001b[1;4HX")
        val snap = em.snapshot()
        assertNotNull(snap.lines[0].cells[3])
        assertEquals("X", snap.lines[0].cells[3]?.text)
        assertEquals("다", snap.lines[1].cells[0]?.text)
    }

    @Test
    fun remoteOutputNotifiesRenderListenerImmediatelyAndCanBeDetached() {
        val em = TerminalEmulator(20, 3)
        var redrawRequests = 0
        val listener: () -> Unit = { redrawRequests++ }
        em.addChangeListener(listener)
        em.feed("a")
        assertEquals("every remote echo chunk must request a redraw without waiting for another key", 1, redrawRequests)
        em.removeChangeListener(listener)
        em.feed("b")
        assertEquals(1, redrawRequests)
    }
}
