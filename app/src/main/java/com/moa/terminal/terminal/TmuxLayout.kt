package com.moa.terminal.terminal

import kotlin.math.abs

enum class TmuxDirection { UP, DOWN, LEFT, RIGHT }

/** Actual pane geometry reported by tmux itself; preferred over guessing borders from output. */
data class TmuxQueryPane(
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int,
    val active: Boolean
)

enum class TmuxDividerAxis { VERTICAL, HORIZONTAL }

/** Inclusive pane content rectangle in terminal cell coordinates (marks are not included). */
data class TmuxPaneRect(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
) {
    fun contains(row: Int, col: Int): Boolean = row in top..bottom && col in left..right
}

/**
 * A tmux pane border. A vertical divider occupies border column [index] over rows [start]..[end];
 * a horizontal divider occupies border row [index] over columns [start]..[end].
 */
data class TmuxDivider(
    val axis: TmuxDividerAxis,
    val index: Int,
    val start: Int,
    val end: Int
)

/**
 * Geometry inferred from what tmux actually drew on the terminal: the box-drawing borders and
 * the bottom window list. Tmux has no public "pane rectangles" escape sequence, so this stays a
 * deliberately conservative visual detector. A false negative only leaves ordinary touch scrolling.
 */
data class TmuxLayout(
    val cols: Int,
    val rows: Int,
    val panes: List<TmuxPaneRect>,
    val dividers: List<TmuxDivider>,
    val activePaneIndex: Int,
    val hasStatusBar: Boolean
) {
    fun paneAt(row: Int, col: Int): Int? = panes.indexOfFirst { it.contains(row, col) }.takeIf { it >= 0 }

    fun dividerNear(
        x: Float,
        y: Float,
        cellWidth: Float,
        cellHeight: Float,
        hitRadiusPx: Float
    ): TmuxDivider? {
        var best: TmuxDivider? = null
        var bestDistance = Float.MAX_VALUE
        for (divider in dividers) {
            if (divider.axis == TmuxDividerAxis.VERTICAL) {
                val lineX = (divider.index + 0.5f) * cellWidth
                val top = divider.start * cellHeight - hitRadiusPx
                val bottom = (divider.end + 1) * cellHeight + hitRadiusPx
                if (y !in top..bottom) continue
                val distance = abs(x - lineX)
                if (distance <= hitRadiusPx && distance < bestDistance) {
                    bestDistance = distance
                    best = divider
                }
            } else {
                val lineY = (divider.index + 0.5f) * cellHeight
                val left = divider.start * cellWidth - hitRadiusPx
                val right = (divider.end + 1) * cellWidth + hitRadiusPx
                if (x !in left..right) continue
                val distance = abs(y - lineY)
                if (distance <= hitRadiusPx && distance < bestDistance) {
                    bestDistance = distance
                    best = divider
                }
            }
        }
        return best
    }

    /** Panes on both sides of (or above/below) a divider. */
    fun panesTouching(divider: TmuxDivider): List<Int> {
        return panes.indices.filter { index ->
            val pane = panes[index]
            if (divider.axis == TmuxDividerAxis.VERTICAL) {
                val overlapsRows = pane.top <= divider.end && pane.bottom >= divider.start
                overlapsRows && (pane.right == divider.index - 1 || pane.left == divider.index + 1)
            } else {
                val overlapsColumns = pane.left <= divider.end && pane.right >= divider.start
                overlapsColumns && (pane.bottom == divider.index - 1 || pane.top == divider.index + 1)
            }
        }
    }

    /**
     * Shortest sequence of adjacent-pane moves between two panes. The caller sends one tmux
     * "prefix + arrow" for each entry so selecting a far pane still works after tmux moves focus.
     */
    fun pathDirections(from: Int, to: Int): List<TmuxDirection>? {
        if (from !in panes.indices || to !in panes.indices) return null
        if (from == to) return emptyList()
        val previous = IntArray(panes.size) { -1 }
        val direction = arrayOfNulls<TmuxDirection>(panes.size)
        val queue = ArrayDeque<Int>()
        previous[from] = from
        queue.add(from)
        var found = false
        while (queue.isNotEmpty() && !found) {
            val current = queue.removeFirst()
            for (next in panes.indices) {
                if (previous[next] != -1) continue
                val adjacent = adjacencyDirection(current, next) ?: continue
                previous[next] = current
                direction[next] = adjacent
                if (next == to) {
                    found = true
                    break
                }
                queue.add(next)
            }
        }
        if (!found) return null
        val result = ArrayDeque<TmuxDirection>()
        var cursor = to
        while (cursor != from) {
            result.addFirst(direction[cursor] ?: return null)
            cursor = previous[cursor]
        }
        return result.toList()
    }

    /** Direction to one adjacent pane, or null when the rectangles do not share a border. */
    fun adjacencyDirection(from: Int, to: Int): TmuxDirection? {
        if (from !in panes.indices || to !in panes.indices || from == to) return null
        val a = panes[from]
        val b = panes[to]
        val rowsOverlap = maxOf(a.top, b.top) <= minOf(a.bottom, b.bottom)
        val colsOverlap = maxOf(a.left, b.left) <= minOf(a.right, b.right)
        return when {
            rowsOverlap && b.left > a.right && b.left == a.right + 2 -> TmuxDirection.RIGHT
            rowsOverlap && b.right < a.left && b.right == a.left - 2 -> TmuxDirection.LEFT
            colsOverlap && b.top > a.bottom && b.top == a.bottom + 2 -> TmuxDirection.DOWN
            colsOverlap && b.bottom < a.top && b.bottom == a.top - 2 -> TmuxDirection.UP
            else -> null
        }
    }
}

object TmuxLayoutDetector {
    private val bracketedWindow = Regex("""\[[^\]\r\n]{1,40}]\s*\d+:[^\s]+""")
    private val plainWindow = Regex("""(^|\s)\d+:[^\s]+""")

    /** True when the terminal currently draws a tmux status bar at the bottom (or top) row. */
    fun hasStatusBar(snapshot: TerminalSnapshot): Boolean =
        snapshot.cols >= 2 && snapshot.rows >= 2 &&
            (looksLikeStatusRow(snapshot, snapshot.rows - 1) || looksLikeStatusRow(snapshot, 0))

    /**
     * Layout used by touch selection and divider dragging. Colored tmux borders are authoritative:
     * uncolored │/─ glyphs inside a bar graph must not split a pane into fake subpanes. Older or
     * custom tmux themes using default-colored borders still get the traditional detector fallback.
     */
    fun detectForInteraction(snapshot: TerminalSnapshot, hint: Boolean = false): TmuxLayout? {
        val styled = detect(snapshot, hint, styledBordersOnly = true)
        if (styled != null && styled.dividers.isNotEmpty()) return styled
        return detect(snapshot, hint)
    }

    fun detect(
        snapshot: TerminalSnapshot,
        hint: Boolean = false,
        styledBordersOnly: Boolean = false
    ): TmuxLayout? {
        if (snapshot.cols < 2 || snapshot.rows < 2) return null
        val statusRow = looksLikeStatusRow(snapshot, snapshot.rows - 1)
        val contentBottom = snapshot.rows - if (statusRow) 2 else 1
        if (contentBottom < 0) return null

        val panes = ArrayList<TmuxPaneRect>()
        val dividers = ArrayList<TmuxDivider>()

        fun split(left: Int, top: Int, right: Int, bottom: Int) {
            if (right - left < 2 || bottom - top < 2) {
                if (right >= left && bottom >= top) panes.add(TmuxPaneRect(left, top, right, bottom))
                return
            }
            val width = right - left + 1
            val height = bottom - top + 1
            val rowThreshold = kotlin.math.ceil(width * 0.75).toInt().coerceAtLeast(3)
            for (row in (top + 1) until bottom) {
                var count = 0
                for (col in left..right) {
                    if (isBorderCell(snapshot, row, col, styledBordersOnly)) count++
                }
                if (count >= rowThreshold) {
                    dividers.add(TmuxDivider(TmuxDividerAxis.HORIZONTAL, row, left, right))
                    split(left, top, right, row - 1)
                    split(left, row + 1, right, bottom)
                    return
                }
            }
            val columnThreshold = kotlin.math.ceil(height * 0.75).toInt().coerceAtLeast(3)
            for (col in (left + 1) until right) {
                var count = 0
                for (row in top..bottom) {
                    if (isBorderCell(snapshot, row, col, styledBordersOnly)) count++
                }
                if (count >= columnThreshold) {
                    dividers.add(TmuxDivider(TmuxDividerAxis.VERTICAL, col, top, bottom))
                    split(left, top, col - 1, bottom)
                    split(col + 1, top, right, bottom)
                    return
                }
            }
            panes.add(TmuxPaneRect(left, top, right, bottom))
        }

        split(0, 0, snapshot.cols - 1, contentBottom)
        if (panes.isEmpty()) return null
        if (!hint && !statusRow && dividers.isEmpty()) return null

        val cursorRow = snapshot.cursorRow.coerceIn(0, contentBottom)
        val cursorCol = snapshot.cursorCol.coerceIn(0, snapshot.cols - 1)
        var active = panes.indexOfFirst { it.contains(cursorRow, cursorCol) }
        if (active < 0) {
            active = panes.indices.minByOrNull { index ->
                val p = panes[index]
                val dx = when {
                    cursorCol < p.left -> p.left - cursorCol
                    cursorCol > p.right -> cursorCol - p.right
                    else -> 0
                }
                val dy = when {
                    cursorRow < p.top -> p.top - cursorRow
                    cursorRow > p.bottom -> cursorRow - p.bottom
                    else -> 0
                }
                dx + dy
            } ?: 0
        }
        return TmuxLayout(
            cols = snapshot.cols,
            rows = contentBottom + 1,
            panes = panes,
            dividers = dividers,
            activePaneIndex = active,
            hasStatusBar = statusRow
        )
    }

    private fun glyphAt(snapshot: TerminalSnapshot, row: Int, col: Int): Char {
        val cell = snapshot.lines.getOrNull(row)?.cells?.getOrNull(col) ?: return ' '
        if (cell.width == 0) return ' '
        return cell.text.firstOrNull() ?: ' '
    }

    /**
     * A colored tmux border is UI chrome. Graphics drawn inside a pane can contain │/─ too
     * (for example a bar graph), usually in the normal foreground color. Restoration must not
     * mistake an embedded bar separator for an actual pane divider.
     */
    private fun isBorderCell(snapshot: TerminalSnapshot, row: Int, col: Int, styledOnly: Boolean): Boolean {
        if (!isBorderGlyph(glyphAt(snapshot, row, col))) return false
        if (!styledOnly) return true
        val style = snapshot.lines.getOrNull(row)?.cells?.getOrNull(col)?.style ?: return false
        return style.fg != DEFAULT_FG || style.bg != DEFAULT_BG || (style.flags and FLAG_INVERSE) != 0
    }

    private fun isBorderGlyph(ch: Char): Boolean =
        ch in '\u2500'..'\u257F' || ch == '|' || ch == '-'

    private fun rowText(snapshot: TerminalSnapshot, row: Int): String {
        val line = snapshot.lines.getOrNull(row) ?: return ""
        return buildString {
            for (cell in line.cells) {
                if (cell == null) append(' ')
                else if (cell.width != 0) append(cell.text.ifEmpty { " " })
            }
        }
    }

    private fun looksLikeStatusRow(snapshot: TerminalSnapshot, row: Int): Boolean {
        val text = rowText(snapshot, row).trim()
        if (text.isEmpty()) return false
        if (bracketedWindow.containsMatchIn(text)) return true
        if (!plainWindow.containsMatchIn(text)) return false
        val line = snapshot.lines.getOrNull(row) ?: return false
        val colored = line.cells.count { cell ->
            cell != null && cell.width != 0 &&
                (cell.style.bg != DEFAULT_BG || (cell.style.flags and FLAG_INVERSE) != 0)
        }
        return colored >= snapshot.cols / 2
    }
}
