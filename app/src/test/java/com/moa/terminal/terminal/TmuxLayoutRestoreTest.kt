package com.moa.terminal.terminal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TmuxLayoutRestoreTest {
    private fun layout(cols: Int, rows: Int, panes: List<TmuxPaneRect>, axis: TmuxDividerAxis, index: Int): TmuxLayout {
        val divider = if (axis == TmuxDividerAxis.VERTICAL) {
            TmuxDivider(axis, index, panes.first().top, panes.first().bottom)
        } else {
            TmuxDivider(axis, index, panes.first().left, panes.first().right)
        }
        return TmuxLayout(cols, rows, panes, listOf(divider), 0, hasStatusBar = false)
    }

    @Test
    fun restoresSavedLeftPaneWidthAfterErodedHorizontalSplit() {
        val saved = layout(80, 24, listOf(
            TmuxPaneRect(0, 0, 39, 23),
            TmuxPaneRect(41, 0, 79, 23)
        ), TmuxDividerAxis.VERTICAL, 40)
        val eroded = layout(80, 24, listOf(
            TmuxPaneRect(0, 0, 42, 23),
            TmuxPaneRect(44, 0, 79, 23)
        ), TmuxDividerAxis.VERTICAL, 43)
        assertEquals("resize-pane -x 40", tmuxRestoreTwoPaneCommand(saved, eroded))
        assertNull(tmuxRestoreTwoPaneCommand(saved, saved))
        org.junit.Assert.assertTrue(tmuxTwoPaneMatches(saved, saved))
        org.junit.Assert.assertFalse(tmuxTwoPaneMatches(saved, eroded))
    }

    @Test
    fun rescalesSavedTopPaneHeightForSmallerKeyboardViewport() {
        val saved = layout(80, 24, listOf(
            TmuxPaneRect(0, 0, 79, 15),
            TmuxPaneRect(0, 17, 79, 23)
        ), TmuxDividerAxis.HORIZONTAL, 16)
        val keyboard = layout(80, 12, listOf(
            TmuxPaneRect(0, 0, 79, 6),
            TmuxPaneRect(0, 8, 79, 11)
        ), TmuxDividerAxis.HORIZONTAL, 7)
        assertEquals("resize-pane -y 8", tmuxRestoreTwoPaneCommand(saved, keyboard))
    }

    @Test
    fun leavesMoreComplexLayoutsToExplicitTmuxGestures() {
        val three = TmuxLayout(80, 24, listOf(
            TmuxPaneRect(0, 0, 39, 23),
            TmuxPaneRect(41, 0, 79, 11),
            TmuxPaneRect(41, 13, 79, 23)
        ), emptyList(), 0, false)
        assertNull(tmuxRestoreTwoPaneCommand(three, three))
        org.junit.Assert.assertFalse(tmuxTwoPaneMatches(three, three))
    }

    @Test
    fun targetsBottomActivePaneWithItsDesiredHeightForOlderTmux() {
        val saved = layout(80, 24, listOf(
            TmuxPaneRect(0, 0, 79, 15),
            TmuxPaneRect(0, 17, 79, 23)
        ), TmuxDividerAxis.HORIZONTAL, 16)
        val keyboard = layout(80, 12, listOf(
            TmuxPaneRect(0, 0, 79, 6),
            TmuxPaneRect(0, 8, 79, 11)
        ), TmuxDividerAxis.HORIZONTAL, 7)
        val bottomActive = keyboard.copy(activePaneIndex = 1)
        assertEquals("resize-pane -y 3", tmuxRestoreTwoPaneCommand(saved, bottomActive))
    }
}
