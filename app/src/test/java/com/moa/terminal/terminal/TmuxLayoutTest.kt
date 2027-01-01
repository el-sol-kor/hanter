package com.moa.terminal.terminal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TmuxLayoutTest {
    private fun grid(width: Int, height: Int): Array<CharArray> =
        Array(height) { CharArray(width) { ' ' } }

    private fun snapshot(
        cells: Array<CharArray>,
        cursorRow: Int = 0,
        cursorCol: Int = 0
    ): TerminalSnapshot {
        val cols = cells[0].size
        val lines = cells.map { row ->
            TerminalLine(cols).apply {
                for (x in 0 until cols) {
                    if (row[x] != ' ') this.cells[x] = Cell(row[x].toString(), TextStyle())
                }
            }
        }
        return TerminalSnapshot(
            cols = cols,
            rows = cells.size,
            lines = lines,
            cursorRow = cursorRow,
            cursorCol = cursorCol,
            cursorVisible = true,
            appCursorKeys = false,
            bracketedPaste = false,
            usingAltScreen = true,
            cursorShape = 0
        )
    }

    @Test
    fun detectsTwoPanesFromTheirVerticalBoxDrawingBorder() {
        val cells = grid(80, 24)
        for (row in 0..22) cells[row][40] = '│'
        "[tmux] 0:zsh*  \"june.local\" 13:50 19-Dec-26".forEachIndexed { x, ch -> cells[23][x] = ch }
        val layout = TmuxLayoutDetector.detect(snapshot(cells, cursorRow = 4, cursorCol = 7))
        assertNotNull(layout)
        layout!!
        assertTrue(layout.hasStatusBar)
        assertEquals(2, layout.panes.size)
        assertEquals(TmuxPaneRect(0, 0, 39, 22), layout.panes[0])
        assertEquals(TmuxPaneRect(41, 0, 79, 22), layout.panes[1])
        assertEquals(listOf(TmuxDivider(TmuxDividerAxis.VERTICAL, 40, 0, 22)), layout.dividers)
        assertEquals(0, layout.activePaneIndex)
        assertEquals(1, layout.paneAt(8, 60))
        assertEquals(listOf(TmuxDirection.RIGHT), layout.pathDirections(0, 1))
        assertEquals(listOf(TmuxDirection.LEFT), layout.pathDirections(1, 0))
    }

    @Test
    fun detectsMixedSplitWithLeftPaneFullHeightAndTwoRightPanes() {
        val cells = grid(40, 14)
        for (row in 0..12) cells[row][15] = '│'
        for (col in 16..39) cells[6][col] = '─'
        cells[6][15] = '├'
        "[t] 0:zsh*".forEachIndexed { x, ch -> cells[13][x] = ch }
        val layout = TmuxLayoutDetector.detect(snapshot(cells, cursorRow = 3, cursorCol = 4))!!
        assertEquals(3, layout.panes.size)
        assertEquals(TmuxPaneRect(0, 0, 14, 12), layout.panes[0])
        assertEquals(TmuxPaneRect(16, 0, 39, 5), layout.panes[1])
        assertEquals(TmuxPaneRect(16, 7, 39, 12), layout.panes[2])
        assertEquals(0, layout.activePaneIndex)
        assertEquals(2, layout.paneAt(10, 25))
        val horizontal = layout.dividers.first { it.axis == TmuxDividerAxis.HORIZONTAL }
        assertEquals(listOf(1, 2), layout.panesTouching(horizontal))
        assertEquals(listOf(TmuxDirection.RIGHT), layout.pathDirections(0, 2))
    }

    @Test
    fun nearestDividerHasAGenerousHitAreaButDoesNotStealPaneTaps() {
        val cells = grid(40, 14)
        for (row in 0..12) cells[row][15] = '│'
        for (col in 16..39) cells[6][col] = '─'
        cells[6][15] = '├'
        "[t] 0:zsh*".forEachIndexed { x, ch -> cells[13][x] = ch }
        val layout = TmuxLayoutDetector.detect(snapshot(cells, cursorRow = 3, cursorCol = 4))!!
        val centerX = 15.5f * 12f
        assertNotNull(layout.dividerNear(centerX + 20f, 100f, 12f, 24f, 24f))
        assertNull(layout.dividerNear(centerX - 40f, 100f, 12f, 24f, 24f))
        val y = 6.5f * 24f
        assertEquals(TmuxDividerAxis.HORIZONTAL, layout.dividerNear(28.5f * 12f, y + 12f, 12f, 24f, 24f)?.axis)
    }

    @Test
    fun aNormalPromptWithoutTmuxEvidenceIsNotMisclassified() {
        val cells = grid(40, 10)
        "june@june ~ %".forEachIndexed { x, ch -> cells[4][x] = ch }
        val snap = snapshot(cells, cursorRow = 4, cursorCol = 13)
        assertNull(TmuxLayoutDetector.detect(snap, hint = false))
        val hinted = TmuxLayoutDetector.detect(snap, hint = true)
        assertNotNull(hinted)
        assertEquals(1, hinted!!.panes.size)
        assertTrue(hinted.dividers.isEmpty())
        assertTrue(hinted.pathDirections(0, 0)!!.isEmpty())
    }

    @Test
    fun statusLineAloneIdentifiesOnePaneTmuxForInteractiveStarts() {
        val cells = grid(50, 12)
        "[z] 1:python*  \"june.local\" 13:54 19-Dec-26".forEachIndexed { x, ch -> cells[11][x] = ch }
        val layout = TmuxLayoutDetector.detect(snapshot(cells, cursorRow = 2, cursorCol = 2))!!
        assertTrue(layout.hasStatusBar)
        assertEquals(1, layout.panes.size)
        assertEquals(TmuxPaneRect(0, 0, 49, 10), layout.panes[0])
    }

    @Test
    fun coloredTmuxBorderWinsOverEmbeddedGraphBarsWhenSelectingPanes() {
        val lines = MutableList(12) { TerminalLine(30) }
        val borderStyle = TextStyle(fg = 0xFF4ADE80.toInt())
        for (col in 0 until 30) lines[1].cells[col] = Cell("─", borderStyle)
        // A bar chart's own normal-colored vertical separator must not look like another pane split.
        for (row in 2..10) lines[row].cells[5] = Cell("│", TextStyle())
        val snapshot = TerminalSnapshot(
            cols = 30, rows = 12, lines = lines,
            cursorRow = 0, cursorCol = 3, cursorVisible = true,
            appCursorKeys = false, bracketedPaste = false, usingAltScreen = true, cursorShape = 0
        )
        val layout = TmuxLayoutDetector.detectForInteraction(snapshot)!!
        assertEquals(2, layout.panes.size)
        assertEquals(TmuxPaneRect(0, 2, 29, 11), layout.panes[1])
        assertEquals(listOf(TmuxDirection.DOWN), layout.pathDirections(0, 1))
    }

    @Test
    fun hasStatusBarDetectsTmuxBottomAndTopBarsWithoutMatchingPlainShellOrDividers() {
        val plain = grid(40, 10)
        "user@host ~ %".forEachIndexed { x, ch -> plain[4][x] = ch }
        assertFalse(TmuxLayoutDetector.hasStatusBar(snapshot(plain, cursorRow = 4, cursorCol = 13)))

        val dividerOnly = grid(40, 10)
        for (col in 0 until 40) dividerOnly[5][col] = '─'
        assertFalse(TmuxLayoutDetector.hasStatusBar(snapshot(dividerOnly, cursorRow = 2, cursorCol = 0)))

        val bottomBar = grid(50, 12)
        "[tmux] 0:zsh*  \"host.local\" 13:50 19-Dec-26".forEachIndexed { x, ch -> bottomBar[11][x] = ch }
        assertTrue(TmuxLayoutDetector.hasStatusBar(snapshot(bottomBar, cursorRow = 2, cursorCol = 2)))

        val topBar = grid(50, 12)
        "[0] 0:bash*  \"host.local\" 22:30".forEachIndexed { x, ch -> topBar[0][x] = ch }
        assertTrue(TmuxLayoutDetector.hasStatusBar(snapshot(topBar, cursorRow = 2, cursorCol = 2)))
    }
}
