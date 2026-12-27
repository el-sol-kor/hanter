package com.moa.terminal.terminal

const val DEFAULT_FG: Int = -1
const val DEFAULT_BG: Int = -2

const val FLAG_BOLD: Int = 1
const val FLAG_DIM: Int = 1 shl 1
const val FLAG_ITALIC: Int = 1 shl 2
const val FLAG_UNDERLINE: Int = 1 shl 3
const val FLAG_BLINK: Int = 1 shl 4
const val FLAG_INVERSE: Int = 1 shl 5
const val FLAG_HIDDEN: Int = 1 shl 6
const val FLAG_STRIKE: Int = 1 shl 7

data class TextStyle(
    val fg: Int = DEFAULT_FG,
    val bg: Int = DEFAULT_BG,
    val flags: Int = 0
)

/**
 * Null cells in a line are untouched blanks with the default style.
 * A width-0 cell is the right half of a double-width character.
 */
data class Cell(val text: String, val style: TextStyle, val width: Int = 1)

class TerminalLine(cols: Int) {
    var cells: Array<Cell?> = arrayOfNulls(cols)
    var wrapped: Boolean = false

    fun copy(): TerminalLine {
        val line = TerminalLine(cells.size)
        line.cells = cells.copyOf()
        line.wrapped = wrapped
        return line
    }

    fun resizeColumns(newCols: Int) {
        if (newCols == cells.size) return
        val next = arrayOfNulls<Cell>(newCols)
        val count = minOf(newCols, cells.size)
        System.arraycopy(cells, 0, next, 0, count)
        cells = next
        if (newCols == 0) return
        // Never leave half of a wide glyph at the right edge after a resize.
        for (x in 0 until newCols) {
            val c = cells[x] ?: continue
            if (c.width == 2) {
                if (x + 1 >= newCols) {
                    cells[x] = Cell(c.text, c.style, 1)
                } else {
                    cells[x + 1] = Cell("", c.style, 0)
                }
            } else if (c.width == 0) {
                val prev = if (x > 0) cells[x - 1] else null
                if (prev == null || prev.width != 2) cells[x] = null
            }
        }
        wrapped = false
    }
}

data class TerminalSnapshot(
    val cols: Int,
    val rows: Int,
    val lines: List<TerminalLine>,
    val cursorRow: Int,
    val cursorCol: Int,
    val cursorVisible: Boolean,
    val appCursorKeys: Boolean,
    val bracketedPaste: Boolean,
    val usingAltScreen: Boolean,
    val cursorShape: Int
)

object TerminalPalette {
    val colors: IntArray = IntArray(256).also { p ->
        val base = intArrayOf(
            0xFF111827.toInt(), 0xFFF87171.toInt(), 0xFF4ADE80.toInt(), 0xFFFACC15.toInt(),
            0xFF60A5FA.toInt(), 0xFFC084FC.toInt(), 0xFF22D3EE.toInt(), 0xFFE5E7EB.toInt(),
            0xFF64748B.toInt(), 0xFFFCA5A5.toInt(), 0xFF86EFAC.toInt(), 0xFFFDE047.toInt(),
            0xFF93C5FD.toInt(), 0xFFD8B4FE.toInt(), 0xFF67E8F9.toInt(), 0xFFFFFFFF.toInt()
        )
        System.arraycopy(base, 0, p, 0, 16)
        val levels = intArrayOf(0, 95, 135, 175, 215, 255)
        var idx = 16
        for (r in levels.indices) {
            for (g in levels.indices) {
                for (b in levels.indices) {
                    p[idx++] = (0xFF shl 24) or (levels[r] shl 16) or (levels[g] shl 8) or levels[b]
                }
            }
        }
        for (i in 0 until 24) {
            val v = 8 + i * 10
            p[232 + i] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }
    }

    fun indexColor(index: Int): Int = if (index in 0..255) colors[index] else colors[7]
}

/**
 * wcwidth-style width calculation sufficient for terminal output, including Hangul syllables,
 * East Asian wide characters, combining marks and emoji.
 */
object TerminalWidth {
    fun codepointWidth(cp: Int): Int {
        if (cp == 0) return 0
        if (cp < 32 || cp in 0x7F..0x9F) return 0
        if (cp in 0x0300..0x036F || cp in 0x1AB0..0x1AFF || cp in 0x1DC0..0x1DFF ||
            cp in 0x20D0..0x20FF || cp in 0xFE20..0xFE2F
        ) return 0
        if (cp in 0x1160..0x11FF) return 0 // Hangul Jungseong/Jongseong combine with a choseong
        if (cp in 0x200B..0x200F || cp in 0x202A..0x202E || cp in 0x2060..0x206F ||
            cp in 0xFE00..0xFE0F || cp == 0xFEFF || cp in 0xE0100..0xE01EF ||
            cp in 0x1F3FB..0x1F3FF || cp == 0x20E3
        ) return 0
        when (Character.getType(cp)) {
            Character.NON_SPACING_MARK.toInt(),
            Character.ENCLOSING_MARK.toInt(),
            Character.COMBINING_SPACING_MARK.toInt(),
            Character.FORMAT.toInt() -> return 0
        }
        return if (isWide(cp)) 2 else 1
    }

    private fun isWide(cp: Int): Boolean =
        cp in 0x1100..0x115F ||
            cp in 0x231A..0x231B ||
            cp in 0x2329..0x232A ||
            cp in 0x23E9..0x23EC ||
            cp in 0x23F0..0x23F0 ||
            cp in 0x23F3..0x23F3 ||
            cp in 0x25FD..0x25FE ||
            cp in 0x2614..0x2615 ||
            cp in 0x2648..0x2653 ||
            cp in 0x26A1..0x26A1 ||
            cp in 0x26AA..0x26AB ||
            cp in 0x26BD..0x26BE ||
            cp in 0x26C4..0x26C5 ||
            cp in 0x26CE..0x26CE ||
            cp in 0x26D4..0x26D4 ||
            cp in 0x26EA..0x26EA ||
            cp in 0x26F2..0x26F3 ||
            cp in 0x26F5..0x26F5 ||
            cp in 0x26FA..0x26FA ||
            cp in 0x26FD..0x26FD ||
            cp in 0x2705..0x2705 ||
            cp in 0x270A..0x270B ||
            cp in 0x2728..0x2728 ||
            cp in 0x274C..0x274C ||
            cp in 0x274E..0x274E ||
            cp in 0x2753..0x2755 ||
            cp in 0x2757..0x2757 ||
            cp in 0x2795..0x2797 ||
            cp in 0x27B0..0x27B0 ||
            cp in 0x27BF..0x27BF ||
            cp in 0x2B1B..0x2B1C ||
            cp in 0x2B50..0x2B50 ||
            cp in 0x2B55..0x2B55 ||
            cp in 0x2E80..0x303E ||
            cp in 0x3041..0x33FF ||
            cp in 0x3400..0x4DBF ||
            cp in 0x4E00..0x9FFF ||
            cp in 0xA000..0xA4CF ||
            cp in 0xA960..0xA97F ||
            cp in 0xAC00..0xD7A3 ||
            cp in 0xF900..0xFAFF ||
            cp in 0xFE10..0xFE19 ||
            cp in 0xFE30..0xFE6F ||
            cp in 0xFF00..0xFF60 ||
            cp in 0xFFE0..0xFFE6 ||
            cp in 0x16FE0..0x16FFF ||
            cp in 0x17000..0x18AFF ||
            cp in 0x1B000..0x1B2FF ||
            cp in 0x1F004..0x1F004 ||
            cp in 0x1F0CF..0x1F0CF ||
            cp in 0x1F18E..0x1F18E ||
            cp in 0x1F191..0x1F19A ||
            cp in 0x1F1E6..0x1F1FF ||
            cp in 0x1F200..0x1F2FF ||
            cp in 0x1F300..0x1FAFF ||
            cp in 0x20000..0x3FFFD
}
