package com.moa.terminal.terminal


/**
 * Self-contained VT100/xterm-compatible screen model and parser.
 *
 * Feeding is synchronized; UI rendering reads immutable snapshots, so network output can keep
 * arriving while the user is scrolling, selecting text or dragging a tmux pane boundary.
 *
 * Supported highlights: UTF-8 including wide Hangul/CJK/emoji, 256/true colours, SGR attributes,
 * scrollback, alternate screen (47/1047/1049), DEC line drawing, cursor save/restore, scroll
 * regions, insert/delete, DECCKM, bracketed paste, OSC titles and basic terminal replies (DA/DSR).
 */
class TerminalEmulator(initialCols: Int = 80, initialRows: Int = 24) {
    /** UI views subscribe here so remote output is drawn immediately, not on the next keypress. */
    private val changeListeners = mutableListOf<() -> Unit>()
    /** Increments whenever remote bytes are fed; used to wait for tmux's redraw to settle. */
    @Volatile
    var outputRevision: Long = 0L
        private set

    @Synchronized
    fun addChangeListener(listener: () -> Unit) {
        if (changeListeners.none { it === listener }) changeListeners.add(listener)
    }

    @Synchronized
    fun removeChangeListener(listener: () -> Unit) {
        changeListeners.removeAll { it === listener }
    }

    @Volatile
    var cols: Int = initialCols.coerceAtLeast(1)
        private set
    @Volatile
    var rows: Int = initialRows.coerceAtLeast(1)
        private set

    private var mainGrid: MutableList<TerminalLine> = MutableList(rows) { TerminalLine(cols) }
    private var altGrid: MutableList<TerminalLine> = MutableList(rows) { TerminalLine(cols) }
    private var grid: MutableList<TerminalLine> = mainGrid
    private val history = ArrayDeque<TerminalLine>()

    private var usingAlt = false
    private var curX = 0
    private var curY = 0
    private var pendingWrap = false
    private var style = TextStyle()
    private var autoWrap = true
    private var originMode = false
    private var insertMode = false
    private var cursorVisible = true
    private var appCursorKeys = false
    private var bracketedPaste = false
    private var mouseTrackingMode = 0
    private var sgrMouse = false
    private var cursorShape = 0
    private var scrollTop = 0
    private var scrollBottom = rows - 1
    private var tabStops = BooleanArray(cols) { it % 8 == 0 }
    private var g0 = 'B'
    private var g1 = 'B'
    private var gl = 0
    private var lastGraphicCp = 0
    private var savedMain: SavedCursor? = null
    private var savedAlt: SavedCursor? = null

    private data class SavedCursor(
        val x: Int,
        val y: Int,
        val style: TextStyle,
        val originMode: Boolean,
        val autoWrap: Boolean,
        val pendingWrap: Boolean,
        val g0: Char,
        val g1: Char,
        val gl: Int
    )

    var title: String = ""
        private set

    var onTitleChanged: ((String) -> Unit)? = null
    var onBell: (() -> Unit)? = null
    var onReply: ((String) -> Unit)? = null
    var onAgentSignal: ((AgentSignal) -> Unit)? = null

    private enum class State { GROUND, ESCAPE, CSI, OSC, OSC_ESC, DCS, DCS_ESC, IGNORE, IGNORE_ESC, CHARSET, ESC_HASH, ESC_SKIP }

    private var state = State.GROUND
    private val csiParams = StringBuilder()
    private val csiIntermediate = StringBuilder()
    private var csiPrefix = '\u0000'
    private val oscBuffer = StringBuilder()
    private val dcsBuffer = StringBuilder()
    private var charsetTarget = 0
    private var highSurrogate = '\u0000'

    init {
        reset()
    }

    // ------------------------------------------------------------------ public API

    @Synchronized
    fun reset() {
        mainGrid = MutableList(rows) { TerminalLine(cols) }
        altGrid = MutableList(rows) { TerminalLine(cols) }
        grid = mainGrid
        history.clear()
        usingAlt = false
        curX = 0
        curY = 0
        pendingWrap = false
        style = TextStyle()
        autoWrap = true
        originMode = false
        insertMode = false
        cursorVisible = true
        appCursorKeys = false
        bracketedPaste = false
        mouseTrackingMode = 0
        sgrMouse = false
        cursorShape = 0
        scrollTop = 0
        scrollBottom = rows - 1
        tabStops = BooleanArray(cols) { it % 8 == 0 }
        g0 = 'B'
        g1 = 'B'
        gl = 0
        lastGraphicCp = 0
        savedMain = null
        savedAlt = null
        state = State.GROUND
        csiParams.setLength(0)
        csiIntermediate.setLength(0)
        csiPrefix = '\u0000'
        oscBuffer.setLength(0)
        dcsBuffer.setLength(0)
        highSurrogate = '\u0000'
    }

    @Synchronized
    fun feed(chars: CharArray, length: Int) {
        for (i in 0 until length) {
            processChar(chars[i])
        }
        outputRevision++
        // Listener is a non-blocking View.postInvalidate(), safe while holding the emulator lock.
        changeListeners.toList().forEach { it() }
    }

    @Synchronized
    fun feed(text: String) = feed(text.toCharArray(), text.length)

    @Synchronized
    fun resize(newCols: Int, newRows: Int) {
        val c = newCols.coerceAtLeast(1)
        val r = newRows.coerceAtLeast(1)
        if (c == cols && r == rows) return
        val oldRows = rows
        val shrink = oldRows - r
        if (shrink > 0) {
            // Shrinking rows (for example when the IME opens) must not hide content at the top
            // when the cursor is already visible: blank rows at the bottom are simply dropped.
            // Only when the cursor would end up below the new bottom do we move just enough top
            // lines into scrollback so that the cursor line stays visible.
            val mainCursorY = if (usingAlt) savedMain?.y ?: -1 else curY
            if (mainCursorY >= r) {
                val remove = mainCursorY - (r - 1)
                repeat(remove) {
                    history.addLast(mainGrid.removeAt(0))
                    while (history.size > MAX_SCROLLBACK) history.removeFirst()
                }
                if (!usingAlt) curY = (curY - remove).coerceAtLeast(0)
                savedMain = savedMain?.let { it.copy(y = (it.y - remove).coerceAtLeast(0)) }
            }
            while (mainGrid.size > r) mainGrid.removeAt(mainGrid.size - 1)
            while (mainGrid.size < r) mainGrid.add(TerminalLine(cols))

            val altCursorY = if (usingAlt) curY else savedAlt?.y ?: -1
            if (altCursorY >= r) {
                val remove = altCursorY - (r - 1)
                repeat(remove) { if (altGrid.isNotEmpty()) altGrid.removeAt(0) }
                if (usingAlt) curY = (curY - remove).coerceAtLeast(0)
                savedAlt = savedAlt?.let { it.copy(y = (it.y - remove).coerceAtLeast(0)) }
            }
            while (altGrid.size > r) altGrid.removeAt(altGrid.size - 1)
            while (altGrid.size < r) altGrid.add(TerminalLine(cols))
        } else {
            repeat(r - oldRows) {
                mainGrid.add(TerminalLine(c))
                altGrid.add(TerminalLine(c))
            }
        }
        cols = c
        rows = r
        mainGrid.forEach { it.resizeColumns(c) }
        while (mainGrid.size > rows) mainGrid.removeAt(mainGrid.size - 1)
        while (mainGrid.size < rows) mainGrid.add(TerminalLine(c))
        altGrid.forEach { it.resizeColumns(c) }
        while (altGrid.size > rows) altGrid.removeAt(altGrid.size - 1)
        while (altGrid.size < rows) altGrid.add(TerminalLine(c))
        history.forEach { it.resizeColumns(c) }
        grid = if (usingAlt) altGrid else mainGrid
        curX = curX.coerceIn(0, cols - 1)
        curY = curY.coerceIn(0, rows - 1)
        pendingWrap = false
        scrollTop = 0
        scrollBottom = rows - 1
        tabStops = BooleanArray(cols) { it % 8 == 0 }
        savedMain = savedMain?.let { it.copy(x = it.x.coerceIn(0, cols - 1), y = it.y.coerceIn(0, rows - 1)) }
        savedAlt = savedAlt?.let { it.copy(x = it.x.coerceIn(0, cols - 1), y = it.y.coerceIn(0, rows - 1)) }
    }

    @Synchronized
    fun historySize(): Int = if (usingAlt) 0 else history.size

    @Synchronized
    fun isAlternateScreen(): Boolean = usingAlt

    @Synchronized
    fun isAppCursorKeys(): Boolean = appCursorKeys

    @Synchronized
    fun isBracketedPaste(): Boolean = bracketedPaste

    @Synchronized
    fun isMouseTrackingEnabled(): Boolean = mouseTrackingMode != 0

    @Synchronized
    fun isSgrMouseEnabled(): Boolean = sgrMouse

    @Synchronized
    fun snapshot(scrollOffset: Int = 0): TerminalSnapshot {
        val offset = if (usingAlt) 0 else scrollOffset.coerceIn(0, history.size)
        val out = ArrayList<TerminalLine>(rows)
        if (usingAlt || offset == 0) {
            for (y in 0 until rows) out.add(grid[y].copy())
        } else {
            val historyCount = minOf(rows, offset)
            val start = history.size - historyCount
            for (i in 0 until historyCount) out.add(history[start + i].copy())
            val screenCount = rows - historyCount
            for (y in 0 until screenCount) out.add(grid[y].copy())
        }
        return TerminalSnapshot(
            cols = cols,
            rows = rows,
            lines = out,
            cursorRow = curY,
            cursorCol = curX,
            cursorVisible = cursorVisible && offset == 0,
            appCursorKeys = appCursorKeys,
            bracketedPaste = bracketedPaste,
            usingAltScreen = usingAlt,
            cursorShape = cursorShape
        )
    }

    // ------------------------------------------------------------------ parser

    private fun processChar(c: Char) {
        if (highSurrogate != '\u0000') {
            if (c.isLowSurrogate()) {
                val cp = Character.toCodePoint(highSurrogate, c)
                highSurrogate = '\u0000'
                if (state == State.GROUND) printRune(cp) else {
                    // High surrogate should only be pending in ground state.
                    printRune(0xFFFD)
                }
                return
            } else {
                highSurrogate = '\u0000'
                if (state == State.GROUND) printRune(0xFFFD)
            }
        }
        if (state == State.GROUND && c.isHighSurrogate()) {
            highSurrogate = c
            return
        }
        when (state) {
            State.GROUND -> ground(c)
            State.ESCAPE -> escape(c)
            State.CSI -> csi(c)
            State.OSC -> osc(c)
            State.OSC_ESC -> {
                if (c == '\\') finishOsc()
                state = State.GROUND
            }
            State.DCS -> dcs(c)
            State.DCS_ESC -> {
                if (c == '\\') {
                    finishDcs()
                    state = State.GROUND
                } else {
                    // tmux doubles every ESC inside its DCS tmux; passthrough envelope.
                    if (dcsBuffer.length < MAX_DCS_CHARS) dcsBuffer.append('\u001b')
                    if (c != '\u001b' && dcsBuffer.length < MAX_DCS_CHARS) dcsBuffer.append(c)
                    state = State.DCS
                }
            }
            State.IGNORE -> if (c == '\u001b') state = State.IGNORE_ESC
            State.IGNORE_ESC -> {
                if (c == '\\') state = State.GROUND
                else if (c != '\u001b') state = State.IGNORE
            }
            State.CHARSET -> {
                if (charsetTarget == 0) g0 = c else if (charsetTarget == 1) g1 = c
                state = State.GROUND
            }
            State.ESC_HASH -> {
                if (c == '8') {
                    grid = if (usingAlt) altGrid else mainGrid
                    for (line in grid) {
                        line.wrapped = false
                        for (x in 0 until cols) line.cells[x] = Cell("E", TextStyle(), 1)
                    }
                    curX = 0
                    curY = 0
                    pendingWrap = false
                }
                state = State.GROUND
            }
            State.ESC_SKIP -> state = State.GROUND
        }
    }

    private fun ground(c: Char) {
        when {
            c == '\u001b' -> {
                state = State.ESCAPE
            }
            c == '\u0007' -> onBell?.invoke()
            c == '\b' -> {
                curX = (curX - 1).coerceAtLeast(0)
                pendingWrap = false
            }
            c == '\t' -> {
                curX = nextTabStop(curX)
                pendingWrap = false
            }
            c == '\n' || c == '\u000b' || c == '\u000c' -> index()
            c == '\r' -> {
                curX = 0
                pendingWrap = false
            }
            c == '\u000e' -> gl = 1
            c == '\u000f' -> gl = 0
            c == '\u007f' -> Unit
            c < ' ' -> Unit
            c in '\u0080'..'\u009f' -> Unit
            c.isLowSurrogate() -> printRune(0xFFFD)
            c.isHighSurrogate() -> Unit // handled before entering ground()
            else -> printRune(c.code)
        }
    }

    private fun escape(c: Char) {
        if (c == '\u001b') {
            state = State.ESCAPE
            return
        }
        if (c in '\u0000'..'\u001f') {
            if (c == '\u0018' || c == '\u001a') {
                state = State.GROUND
                return
            }
            when (c) {
                '\u0007' -> onBell?.invoke()
                '\b' -> curX = (curX - 1).coerceAtLeast(0)
                '\t' -> curX = nextTabStop(curX)
                '\n', '\u000b', '\u000c' -> index()
                '\r' -> curX = 0
                '\u000e' -> gl = 1
                '\u000f' -> gl = 0
            }
            return
        }
        state = State.GROUND
        when (c) {
            '[' -> beginCsi()
            ']' -> {
                oscBuffer.setLength(0)
                state = State.OSC
            }
            'P' -> {
                dcsBuffer.setLength(0)
                state = State.DCS
            }
            '_', '^', 'X' -> state = State.IGNORE
            '(' -> {
                charsetTarget = 0
                state = State.CHARSET
            }
            ')' -> {
                charsetTarget = 1
                state = State.CHARSET
            }
            '*', '+' -> {
                charsetTarget = 2
                state = State.CHARSET
            }
            '#' -> state = State.ESC_HASH
            '%', ' ', '-', '.', '/', '$' -> state = State.ESC_SKIP
            '7' -> saveCursor()
            '8' -> restoreCursor()
            'D' -> index()
            'E' -> {
                curX = 0
                index()
                pendingWrap = false
            }
            'M' -> reverseIndex()
            'H' -> setTabStop(curX)
            'c' -> reset()
            'Z' -> onReply?.invoke("\u001b[?1;2c")
            else -> Unit
        }
    }

    private fun beginCsi() {
        state = State.CSI
        csiParams.setLength(0)
        csiIntermediate.setLength(0)
        csiPrefix = '\u0000'
    }

    private fun csi(c: Char) {
        if (c == '\u001b') {
            state = State.ESCAPE
            return
        }
        if (c == '\u0018' || c == '\u001a') {
            state = State.GROUND
            return
        }
        if (c in '\u0000'..'\u001f') {
            when (c) {
                '\u0007' -> onBell?.invoke()
                '\b' -> curX = (curX - 1).coerceAtLeast(0)
                '\t' -> curX = nextTabStop(curX)
                '\n', '\u000b', '\u000c' -> index()
                '\r' -> curX = 0
                '\u000e' -> gl = 1
                '\u000f' -> gl = 0
            }
            return
        }
        if (c in '\u007f'..'\u009f') return
        when (c) {
            in '0'..'9', ';', ':' -> {
                if (csiIntermediate.isEmpty()) {
                    if (csiParams.length < 256) csiParams.append(if (c == ':') ';' else c)
                }
            }
            '?', '>', '<', '=' -> {
                if (csiParams.isEmpty() && csiIntermediate.isEmpty() && csiPrefix == '\u0000') csiPrefix = c
            }
            in ' '..'/' -> {
                if (csiIntermediate.length < 8) csiIntermediate.append(c)
            }
            in '@'..'~' -> {
                val params = parseParams(csiParams.toString())
                val prefix = csiPrefix
                val inter = csiIntermediate.toString()
                state = State.GROUND
                csiParams.setLength(0)
                csiIntermediate.setLength(0)
                csiPrefix = '\u0000'
                dispatchCsi(c, params, prefix, inter)
            }
        }
    }

    private fun parseParams(raw: String): IntArray {
        if (raw.isEmpty()) return IntArray(0)
        val parts = raw.split(';')
        return IntArray(parts.size) { parts[it].toIntOrNull() ?: -1 }
    }

    private fun osc(c: Char) {
        when (c) {
            '\u0007' -> {
                finishOsc()
                state = State.GROUND
            }
            '\u001b' -> state = State.OSC_ESC
            '\u0018', '\u001a' -> state = State.GROUND
            else -> if (oscBuffer.length < 8192) oscBuffer.append(c)
        }
    }

    private fun finishOsc() {
        val data = oscBuffer.toString()
        oscBuffer.setLength(0)
        handleOsc(data)
    }

    private fun handleOsc(data: String) {
        val sep = data.indexOf(';')
        if (sep > 0) {
            val command = data.substring(0, sep)
            if (command == "0" || command == "2") {
                val newTitle = data.substring(sep + 1).take(256)
                if (newTitle != title) {
                    title = newTitle
                    onTitleChanged?.invoke(newTitle)
                }
            }
        }
        AgentProtocolParser.parseOsc(data)?.let { onAgentSignal?.invoke(it) }
    }

    private fun dcs(c: Char) {
        when (c) {
            '\u001b' -> state = State.DCS_ESC
            '\u0018', '\u001a' -> state = State.GROUND
            else -> if (dcsBuffer.length < MAX_DCS_CHARS) dcsBuffer.append(c)
        }
    }

    private fun finishDcs() {
        val data = dcsBuffer.toString()
        dcsBuffer.setLength(0)
        if (!data.startsWith("tmux;")) return
        // tmux's allow-passthrough envelope may carry one or more inner OSC notifications.
        val inner = data.substring(5)
        var pos = 0
        while (pos < inner.length) {
            val start = inner.indexOf("\u001b]", pos)
            if (start < 0) break
            var end = inner.indexOf('\u0007', start + 2)
            var terminator = 1
            val st = inner.indexOf("\u001b\\", start + 2)
            if (st >= 0 && (end < 0 || st < end)) {
                end = st
                terminator = 2
            }
            if (end < 0) break
            handleOsc(inner.substring(start + 2, end))
            pos = end + terminator
        }
    }

    // ------------------------------------------------------------------ CSI dispatch

    private fun positive(params: IntArray, index: Int, default: Int): Int {
        val v = if (index < params.size) params[index] else -1
        return if (v <= 0) default else v
    }

    private fun dispatchCsi(final: Char, params: IntArray, prefix: Char, inter: String) {
        if (inter.isNotEmpty()) {
            if (inter == " " && final == 'q') {
                cursorShape = (if (params.isEmpty()) 0 else params[0]).coerceIn(0, 6)
            }
            return
        }
        if (prefix == '?') {
            when (final) {
                'h', 'l' -> privateModes(params, final == 'h')
                'n' -> if (params.firstOrNull() == 6) {
                    val col = curX.coerceIn(0, cols - 1) + 1
                    val row = curY.coerceIn(0, rows - 1) + 1
                    onReply?.invoke("\u001b[?$row;$col R".replace(" R", "R"))
                }
            }
            return
        }
        if (prefix == '>') {
            if (final == 'c') onReply?.invoke("\u001b[>0;0;0c")
            return
        }
        if (prefix != '\u0000') return

        when (final) {
            'A' -> moveUp(positive(params, 0, 1))
            'B' -> moveDown(positive(params, 0, 1))
            'C' -> moveRight(positive(params, 0, 1))
            'D' -> moveLeft(positive(params, 0, 1))
            'E' -> {
                moveDown(positive(params, 0, 1))
                curX = 0
            }
            'F' -> {
                moveUp(positive(params, 0, 1))
                curX = 0
            }
            'G', '`' -> {
                curX = (positive(params, 0, 1) - 1).coerceIn(0, cols - 1)
                pendingWrap = false
            }
            'H', 'f' -> setCursorPosition(positive(params, 0, 1), positive(params, 1, 1))
            'I' -> {
                repeat(positive(params, 0, 1)) { curX = nextTabStop(curX) }
                pendingWrap = false
            }
            'Z' -> {
                repeat(positive(params, 0, 1)) { curX = previousTabStop(curX) }
                pendingWrap = false
            }
            'J' -> eraseInDisplay(if (params.isEmpty()) 0 else params[0].coerceAtLeast(0))
            'K' -> eraseInLine(if (params.isEmpty()) 0 else params[0].coerceAtLeast(0))
            'L' -> insertLines(positive(params, 0, 1))
            'M' -> deleteLines(positive(params, 0, 1))
            '@' -> insertChars(positive(params, 0, 1))
            'P' -> deleteChars(positive(params, 0, 1))
            'X' -> eraseChars(positive(params, 0, 1))
            'S' -> scrollUpRegion(positive(params, 0, 1), recordHistory = false)
            'T' -> {
                if (params.size <= 1) scrollDownRegion(positive(params, 0, 1))
            }
            'b' -> repeat(positive(params, 0, 1).coerceAtMost(1000)) {
                if (lastGraphicCp != 0) printRune(lastGraphicCp, rememberRepeat = false)
            }
            'c' -> if (params.isEmpty() || params[0] == 0) onReply?.invoke("\u001b[?1;2c")
            'd' -> {
                val row = positive(params, 0, 1) - 1
                curY = if (originMode) (scrollTop + row).coerceIn(scrollTop, scrollBottom) else row.coerceIn(0, rows - 1)
                pendingWrap = false
            }
            'e' -> moveDown(positive(params, 0, 1))
            'a' -> moveRight(positive(params, 0, 1))
            'g' -> when (if (params.isEmpty()) 0 else params[0]) {
                0 -> setTabStop(curX, false)
                3 -> tabStops.fill(false)
            }
            'h' -> if (prefix == '\u0000') ansiModes(params, true)
            'l' -> if (prefix == '\u0000') ansiModes(params, false)
            'm' -> applySgr(params)
            'n' -> when (params.firstOrNull()) {
                5 -> onReply?.invoke("\u001b[0n")
                6 -> {
                    val col = curX.coerceIn(0, cols - 1) + 1
                    val row = curY.coerceIn(0, rows - 1) + 1
                    onReply?.invoke("\u001b[$row;${col}R")
                }
            }
            'r' -> setScrollRegion(params)
            's' -> if (params.isEmpty()) saveCursor()
            'u' -> if (params.isEmpty()) restoreCursor()
            't' -> {
                if (params.size == 1 && params[0] == 18) onReply?.invoke("\u001b[8;${rows};${cols}t")
            }
            'q' -> Unit
        }
    }

    private fun ansiModes(params: IntArray, enable: Boolean) {
        for (p in params) {
            when (p) {
                4 -> insertMode = enable
                20 -> Unit
            }
        }
    }

    private fun privateModes(params: IntArray, enable: Boolean) {
        for (p in params) {
            when (p) {
                1 -> appCursorKeys = enable
                6 -> {
                    originMode = enable
                    homeCursor()
                }
                7 -> autoWrap = enable
                25 -> cursorVisible = enable
                47 -> if (enable) enterAltScreen(save = false, clear = false) else leaveAltScreen(restore = false, clear = false)
                1047 -> if (enable) enterAltScreen(save = false, clear = true) else leaveAltScreen(restore = false, clear = true)
                1048 -> if (enable) saveCursor() else restoreCursor()
                1049 -> if (enable) enterAltScreen(save = true, clear = true) else leaveAltScreen(restore = true, clear = false)
                2004 -> bracketedPaste = enable
                1000, 1002, 1003 -> {
                    if (enable) mouseTrackingMode = p
                    else mouseTrackingMode = 0
                }
                1006 -> sgrMouse = enable
                else -> Unit
            }
        }
    }

    private fun enterAltScreen(save: Boolean, clear: Boolean) {
        if (usingAlt) return
        if (save) saveCursor()
        usingAlt = true
        grid = altGrid
        if (clear) {
            for (y in 0 until rows) altGrid[y] = TerminalLine(cols)
        }
        curX = 0
        curY = 0
        pendingWrap = false
        scrollTop = 0
        scrollBottom = rows - 1
        savedAlt = null
    }

    private fun leaveAltScreen(restore: Boolean, clear: Boolean) {
        if (!usingAlt) return
        usingAlt = false
        grid = mainGrid
        if (clear) {
            for (y in 0 until rows) altGrid[y] = TerminalLine(cols)
        }
        scrollTop = 0
        scrollBottom = rows - 1
        if (restore && savedMain != null) {
            restoreCursorFrom(savedMain!!)
        } else {
            curX = curX.coerceIn(0, cols - 1)
            curY = curY.coerceIn(0, rows - 1)
            pendingWrap = false
        }
    }

    // ------------------------------------------------------------------ cursor & modes

    private fun saveCursor() {
        val saved = SavedCursor(curX, curY, style, originMode, autoWrap, pendingWrap, g0, g1, gl)
        if (usingAlt) savedAlt = saved else savedMain = saved
    }

    private fun restoreCursor() {
        val saved = (if (usingAlt) savedAlt else savedMain) ?: return
        restoreCursorFrom(saved)
    }

    private fun restoreCursorFrom(saved: SavedCursor) {
        curX = saved.x.coerceIn(0, cols - 1)
        curY = saved.y.coerceIn(0, rows - 1)
        style = saved.style
        originMode = saved.originMode
        autoWrap = saved.autoWrap
        pendingWrap = saved.pendingWrap
        g0 = saved.g0
        g1 = saved.g1
        gl = saved.gl
    }

    private fun homeCursor() {
        curX = 0
        curY = if (originMode) scrollTop else 0
        pendingWrap = false
    }

    private fun setCursorPosition(row1: Int, col1: Int) {
        val row = (row1 - 1).coerceAtLeast(0)
        val col = (col1 - 1).coerceAtLeast(0)
        if (originMode) {
            curY = (scrollTop + row).coerceIn(scrollTop, scrollBottom)
        } else {
            curY = row.coerceIn(0, rows - 1)
        }
        curX = col.coerceIn(0, cols - 1)
        pendingWrap = false
    }

    private fun moveUp(n: Int) {
        val top = if (curY >= scrollTop) scrollTop else 0
        curY = (curY - n).coerceAtLeast(top)
        pendingWrap = false
    }

    private fun moveDown(n: Int) {
        val bottom = if (curY <= scrollBottom) scrollBottom else rows - 1
        curY = (curY + n).coerceAtMost(bottom)
        pendingWrap = false
    }

    private fun moveLeft(n: Int) {
        curX = (curX - n).coerceAtLeast(0)
        pendingWrap = false
    }

    private fun moveRight(n: Int) {
        curX = (curX + n).coerceAtMost(cols - 1)
        pendingWrap = false
    }

    private fun setScrollRegion(params: IntArray) {
        val top = positive(params, 0, 1).coerceIn(1, rows)
        val bottom = positive(params, 1, rows).coerceIn(1, rows)
        if (top < bottom) {
            scrollTop = top - 1
            scrollBottom = bottom - 1
            homeCursor()
        }
    }

    private fun setTabStop(x: Int, set: Boolean = true) {
        if (x in 0 until cols) tabStops[x] = set
    }

    private fun nextTabStop(from: Int): Int {
        var x = from + 1
        while (x < cols) {
            if (tabStops[x]) return x
            x++
        }
        return cols - 1
    }

    private fun previousTabStop(from: Int): Int {
        var x = from - 1
        while (x > 0) {
            if (tabStops[x]) return x
            x--
        }
        return 0
    }

    // ------------------------------------------------------------------ printing

    private fun printRune(cp: Int, rememberRepeat: Boolean = true) {
        var width = TerminalWidth.codepointWidth(cp)
        if (width == 0) {
            appendCombining(cp)
            return
        }
        if (cp < 128) {
            val designator = if (gl == 0) g0 else g1
            if (designator == '0') {
                val mapped = decSpecial(cp)
                if (mapped != cp) width = TerminalWidth.codepointWidth(mapped)
                printGlyph(mapped, width, rememberRepeat)
                return
            }
        }
        printGlyph(cp, width, rememberRepeat)
    }

    private fun printGlyph(cp: Int, rawWidth: Int, rememberRepeat: Boolean) {
        var width = rawWidth
        if (width > cols) width = 1
        if (pendingWrap) {
            if (autoWrap && width > 0) {
                grid[curY].wrapped = true
                curX = 0
                indexInternal()
                pendingWrap = false
            } else {
                curX = cols - 1
                pendingWrap = false
            }
        }
        if (width == 2 && curX == cols - 1) {
            if (autoWrap) {
                grid[curY].wrapped = true
                curX = 0
                indexInternal()
                pendingWrap = false
            } else {
                width = 1
            }
        }
        val line = grid[curY]
        if (insertMode && width < cols) {
            for (x in cols - 1 downTo curX + width) line.cells[x] = line.cells[x - width]
            for (x in curX until (curX + width).coerceAtMost(cols)) line.cells[x] = null
        }
        eraseGlyphAt(line, curX)
        if (width == 2) eraseGlyphAt(line, curX + 1)
        val text = String(Character.toChars(cp))
        line.cells[curX] = Cell(text, style, width)
        if (width == 2) line.cells[curX + 1] = Cell("", style, 0)
        if (rememberRepeat) lastGraphicCp = cp
        curX += width
        if (curX >= cols) {
            if (autoWrap) {
                curX = cols
                pendingWrap = true
            } else {
                curX = cols - 1
                pendingWrap = false
            }
        } else {
            pendingWrap = false
        }
    }

    private fun appendCombining(cp: Int) {
        var x = if (pendingWrap) cols - 1 else curX - 1
        if (x !in 0 until cols) return
        if (grid[curY].cells[x]?.width == 0) x--
        if (x !in 0 until cols) return
        val base = grid[curY].cells[x] ?: return
        val combined = base.text + String(Character.toChars(cp))
        grid[curY].cells[x] = base.copy(text = combined)
    }

    private fun eraseGlyphAt(line: TerminalLine, x: Int) {
        if (x !in 0 until cols) return
        val c = line.cells[x] ?: return
        if (c.width == 0) {
            if (x > 0 && line.cells[x - 1]?.width == 2) line.cells[x - 1] = null
            line.cells[x] = null
        } else if (c.width == 2) {
            line.cells[x] = null
            if (x + 1 < cols && line.cells[x + 1]?.width == 0) line.cells[x + 1] = null
        } else {
            line.cells[x] = null
        }
    }

    private fun decSpecial(cp: Int): Int {
        if (cp !in 0x60..0x7e) return cp
        return DEC_SPECIAL_MAP[cp - 0x60]
    }

    // ------------------------------------------------------------------ scroll & erase

    private fun index() {
        pendingWrap = false
        if (curY == scrollBottom) {
            scrollUpRegion(1, recordHistory = true)
        } else if (curY < rows - 1) {
            curY++
        }
    }

    /** Linefeed caused by pending autowrap already wrapped; still scrolls when at the bottom. */
    private fun indexInternal() {
        pendingWrap = false
        if (curY == scrollBottom) {
            scrollUpRegion(1, recordHistory = true)
        } else if (curY < rows - 1) {
            curY++
        }
    }

    private fun reverseIndex() {
        pendingWrap = false
        if (curY == scrollTop) {
            scrollDownRegion(1)
        } else if (curY > 0) {
            curY--
        }
    }

    private fun scrollUpRegion(count: Int, recordHistory: Boolean) {
        val regionHeight = scrollBottom - scrollTop + 1
        val n = count.coerceIn(0, regionHeight)
        if (n <= 0) return
        val fullRegion = scrollTop == 0 && scrollBottom == rows - 1
        val toHistory = recordHistory && fullRegion && !usingAlt
        repeat(n) {
            val removed = grid.removeAt(scrollTop)
            grid.add(scrollBottom, TerminalLine(cols))
            if (toHistory) {
                history.addLast(removed)
                while (history.size > MAX_SCROLLBACK) history.removeFirst()
            }
        }
    }

    private fun scrollDownRegion(count: Int) {
        val regionHeight = scrollBottom - scrollTop + 1
        val n = count.coerceIn(0, regionHeight)
        if (n <= 0) return
        repeat(n) {
            grid.removeAt(scrollBottom)
            grid.add(scrollTop, TerminalLine(cols))
        }
    }

    private fun blankCell(): Cell? =
        if (style.bg == DEFAULT_BG) null else Cell(" ", TextStyle(fg = DEFAULT_FG, bg = style.bg, flags = 0), 1)

    private fun normalizeWide(line: TerminalLine) {
        var x = 0
        while (x < cols) {
            val c = line.cells[x]
            if (c == null) {
                x++
                continue
            }
            if (c.width == 2) {
                if (x + 1 >= cols) {
                    line.cells[x] = c.copy(width = 1)
                } else {
                    line.cells[x + 1] = Cell("", c.style, 0)
                    x++
                }
            } else if (c.width == 0) {
                line.cells[x] = null
            }
            x++
        }
    }

    private fun eraseRange(y: Int, fromInclusive: Int, toExclusive: Int, resetWrapOnFull: Boolean = true) {
        if (y !in 0 until rows) return
        val from = fromInclusive.coerceIn(0, cols)
        val to = toExclusive.coerceIn(0, cols)
        if (from >= to) return
        val line = grid[y]
        val blank = blankCell()
        for (x in from until to) line.cells[x] = blank
        normalizeWide(line)
        if (resetWrapOnFull && from == 0 && to == cols) line.wrapped = false
    }

    private fun eraseInLine(mode: Int) {
        when (mode) {
            0 -> eraseRange(curY, curX, cols, resetWrapOnFull = false)
            1 -> eraseRange(curY, 0, curX + 1)
            2 -> eraseRange(curY, 0, cols)
        }
    }

    private fun eraseInDisplay(mode: Int) {
        when (mode) {
            0 -> {
                eraseRange(curY, curX, cols, resetWrapOnFull = false)
                for (y in curY + 1 until rows) eraseRange(y, 0, cols)
            }
            1 -> {
                for (y in 0 until curY) eraseRange(y, 0, cols)
                eraseRange(curY, 0, curX + 1)
            }
            2 -> {
                for (y in 0 until rows) eraseRange(y, 0, cols)
            }
            3 -> {
                for (y in 0 until rows) eraseRange(y, 0, cols)
                history.clear()
            }
        }
    }

    private fun insertChars(n: Int) {
        if (curX >= cols) return
        val count = n.coerceIn(1, cols - curX)
        val line = grid[curY]
        for (x in cols - 1 downTo curX + count) line.cells[x] = line.cells[x - count]
        val blank = blankCell()
        for (x in curX until curX + count) line.cells[x] = blank
        normalizeWide(line)
    }

    private fun deleteChars(n: Int) {
        if (curX >= cols) return
        val count = n.coerceIn(1, cols - curX)
        val line = grid[curY]
        for (x in curX until cols - count) line.cells[x] = line.cells[x + count]
        val blank = blankCell()
        for (x in cols - count until cols) line.cells[x] = blank
        normalizeWide(line)
    }

    private fun eraseChars(n: Int) {
        if (curX >= cols) return
        eraseRange(curY, curX, (curX + n).coerceAtMost(cols), resetWrapOnFull = false)
    }

    private fun insertLines(n: Int) {
        if (curY !in scrollTop..scrollBottom) return
        val count = n.coerceIn(1, scrollBottom - curY + 1)
        repeat(count) {
            grid.removeAt(scrollBottom)
            grid.add(curY, TerminalLine(cols))
        }
        curX = 0
        pendingWrap = false
    }

    private fun deleteLines(n: Int) {
        if (curY !in scrollTop..scrollBottom) return
        val count = n.coerceIn(1, scrollBottom - curY + 1)
        repeat(count) {
            grid.removeAt(curY)
            grid.add(scrollBottom, TerminalLine(cols))
        }
        curX = 0
        pendingWrap = false
    }

    // ------------------------------------------------------------------ SGR

    private fun applySgr(rawParams: IntArray) {
        val params = if (rawParams.isEmpty()) intArrayOf(0) else rawParams
        var fg = style.fg
        var bg = style.bg
        var flags = style.flags
        var i = 0
        while (i < params.size) {
            val p = if (params[i] < 0) 0 else params[i]
            when {
                p == 0 -> {
                    fg = DEFAULT_FG
                    bg = DEFAULT_BG
                    flags = 0
                }
                p == 1 -> flags = flags or FLAG_BOLD
                p == 2 -> flags = flags or FLAG_DIM
                p == 3 -> flags = flags or FLAG_ITALIC
                p == 4 -> flags = flags or FLAG_UNDERLINE
                p == 5 || p == 6 -> flags = flags or FLAG_BLINK
                p == 7 -> flags = flags or FLAG_INVERSE
                p == 8 -> flags = flags or FLAG_HIDDEN
                p == 9 -> flags = flags or FLAG_STRIKE
                p == 21 -> flags = flags and FLAG_BOLD.inv()
                p == 22 -> flags = flags and (FLAG_BOLD or FLAG_DIM).inv()
                p == 23 -> flags = flags and FLAG_ITALIC.inv()
                p == 24 -> flags = flags and FLAG_UNDERLINE.inv()
                p == 25 -> flags = flags and FLAG_BLINK.inv()
                p == 27 -> flags = flags and FLAG_INVERSE.inv()
                p == 28 -> flags = flags and FLAG_HIDDEN.inv()
                p == 29 -> flags = flags and FLAG_STRIKE.inv()
                p in 30..37 -> fg = TerminalPalette.colors[p - 30]
                p == 39 -> fg = DEFAULT_FG
                p in 40..47 -> bg = TerminalPalette.colors[p - 40]
                p == 49 -> bg = DEFAULT_BG
                p in 90..97 -> fg = TerminalPalette.colors[p - 90 + 8]
                p in 100..107 -> bg = TerminalPalette.colors[p - 100 + 8]
                p == 38 || p == 48 -> {
                    val isForeground = p == 38
                    val mode = if (i + 1 < params.size) params[i + 1] else -1
                    if (mode == 5) {
                        val indexValue = if (i + 2 < params.size) params[i + 2] else -1
                        if (indexValue >= 0) {
                            val color = TerminalPalette.indexColor(indexValue)
                            if (isForeground) fg = color else bg = color
                        }
                        i += 2
                    } else if (mode == 2) {
                        var r = if (i + 2 < params.size) params[i + 2] else -1
                        var g = if (i + 3 < params.size) params[i + 3] else -1
                        var b = if (i + 4 < params.size) params[i + 4] else -1
                        if (r < 0) { // 38;2;;r;g;b or colon form with omitted colour-space id
                            r = if (i + 3 < params.size) params[i + 3] else -1
                            g = if (i + 4 < params.size) params[i + 4] else -1
                            b = if (i + 5 < params.size) params[i + 5] else -1
                            i += 1
                        }
                        if (r >= 0 && g >= 0 && b >= 0) {
                            val color = (0xFF shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)
                            if (isForeground) fg = color else bg = color
                        }
                        i += 4
                    }
                }
            }
            i++
        }
        style = TextStyle(fg = fg, bg = bg, flags = flags)
    }

    companion object {
        const val MAX_SCROLLBACK = 5000
        private const val MAX_DCS_CHARS = 16_384
        private val DEC_SPECIAL_MAP = intArrayOf(
            0x25C6, 0x2592, 0x2409, 0x240C, 0x240D, 0x240A, 0x00B0, 0x00B1,
            0x2424, 0x240B, 0x2518, 0x2510, 0x250C, 0x2514, 0x253C, 0x23BA,
            0x23BB, 0x2500, 0x23BC, 0x23BD, 0x251C, 0x2524, 0x2534, 0x252C,
            0x2502, 0x2264, 0x2265, 0x03C0, 0x2260, 0x00A3, 0x00B7
        )
    }
}
