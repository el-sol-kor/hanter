package com.moa.terminal.terminal

import kotlin.math.roundToInt

/**
 * tmux redistributes cells equally when its client resizes, so a shrink/grow round trip erodes
 * a user-adjusted split. For a two-pane split return an absolute resize-pane command for the
 * active pane that restores the saved ratio at the new viewport size. Targeting the active pane
 * with -x/-y works on older tmux releases too (the newer {top}/{left} targets may not exist).
 */
internal fun tmuxRestoreTwoPaneCommand(saved: TmuxLayout, current: TmuxLayout): String? {
    if (!sameTwoPaneTopology(saved, current)) return null
    val old = sortedPanels(saved)
    val now = sortedPanels(current)
    val oldHorizontal = isHorizontal(saved)
    return if (oldHorizontal) {
        val oldTotal = old.last().bottom - old.first().top + 1
        val newTotal = now.last().bottom - now.first().top + 1
        val oldFirst = old.first().bottom - old.first().top + 1
        val newFirst = now.first().bottom - now.first().top + 1
        val target = desiredFirst(oldFirst, oldTotal, newTotal) ?: return null
        val activeIsFirst = sameRect(current.panes.getOrNull(current.activePaneIndex), now.first())
        val activeTarget = if (activeIsFirst) target else newTotal - target - 1
        val newActive = if (activeIsFirst) newFirst else now.last().bottom - now.last().top + 1
        if (newActive == activeTarget) null else "resize-pane -y $activeTarget"
    } else {
        val oldTotal = old.last().right - old.first().left + 1
        val newTotal = now.last().right - now.first().left + 1
        val oldFirst = old.first().right - old.first().left + 1
        val newFirst = now.first().right - now.first().left + 1
        val target = desiredFirst(oldFirst, oldTotal, newTotal) ?: return null
        val activeIsFirst = sameRect(current.panes.getOrNull(current.activePaneIndex), now.first())
        val activeTarget = if (activeIsFirst) target else newTotal - target - 1
        val newActive = if (activeIsFirst) newFirst else now.last().right - now.last().left + 1
        if (newActive == activeTarget) null else "resize-pane -x $activeTarget"
    }
}

/** True only when the visible two-pane split already has the saved proportion. */
internal fun tmuxTwoPaneMatches(saved: TmuxLayout, current: TmuxLayout): Boolean {
    return sameTwoPaneTopology(saved, current) && tmuxRestoreTwoPaneCommand(saved, current) == null
}

private fun sameTwoPaneTopology(saved: TmuxLayout, current: TmuxLayout): Boolean {
    if (saved.panes.size != 2 || current.panes.size != 2) return false
    return isHorizontal(saved) == isHorizontal(current)
}

private fun sortedPanels(layout: TmuxLayout): List<TmuxPaneRect> =
    layout.panes.sortedWith(compareBy({ it.top }, { it.left }))

private fun isHorizontal(layout: TmuxLayout): Boolean =
    layout.dividers.any { it.axis == TmuxDividerAxis.HORIZONTAL }

private fun sameRect(a: TmuxPaneRect?, b: TmuxPaneRect): Boolean = a == b

private fun desiredFirst(oldFirst: Int, oldTotal: Int, newTotal: Int): Int? {
    if (oldTotal < 3 || newTotal < 3) return null
    return (oldFirst.toDouble() * (newTotal - 1) / (oldTotal - 1)).roundToInt()
        .coerceIn(1, newTotal - 2)
}
