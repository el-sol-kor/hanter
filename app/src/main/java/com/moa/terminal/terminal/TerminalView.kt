package com.moa.terminal.terminal

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.util.AttributeSet
import android.view.ActionMode
import android.view.HapticFeedbackConstants
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedText
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import com.moa.terminal.R
import com.moa.terminal.ui.AppLocale
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Terminal surface with deliberate, app-owned input handling.
 *
 * Korean IME safety: composing text is rendered locally as a pre-edit overlay and is NOT sent to
 * the PTY. Only finalized text is transmitted as one UTF-8 write. This prevents jamo from being
 * echoed, re-composed or erased by the remote shell line discipline.
 *
 * Modifier safety: soft Ctrl/Alt are explicit one-shot latches owned by this view. They never use
 * Android's MetaKeyKeyListener, auto-expire, and clear after one key or when focus is lost. Text
 * committed by an IME is sent verbatim unless the user explicitly armed a latch for that keystroke.
 */
class TerminalView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    var onInput: ((ByteArray) -> Unit)? = null
    var onResize: ((Int, Int, Int, Int) -> Unit)? = null
    /** Called with the current visible terminal before an IME/rotation resize reflows it. */
    var onBeforeViewportResize: ((TerminalSnapshot) -> Unit)? = null
    /** A finger finished resizing a tmux divider; its resulting layout is a new user preference. */
    var onTmuxDividerResizeFinished: (() -> Unit)? = null
    /** Asynchronously asks tmux for authoritative pane geometry without touching its stdin. */
    var onQueryTmuxPanes: (((List<TmuxQueryPane>?) -> Unit) -> Unit)? = null
    var onArmedChanged: ((Boolean, Boolean) -> Unit)? = null
    var inputEnabled: Boolean = true
    var tmuxGesturesEnabled: Boolean = false
    var tmuxPrefixByte: Int = 0x02

    private val density = resources.displayMetrics.density
    private val scaledDensity = resources.displayMetrics.scaledDensity
    private val handler = Handler(Looper.getMainLooper())

    // Black glass + phosphor-green chrome. Program ANSI colours stay intact in TerminalTypes.kt.
    private val bgColor = 0xFF020403.toInt()
    private val fgColor = 0xFFE2FFE9.toInt()
    private val accentColor = 0xFF33FF66.toInt()
    private val cursorTextColor = 0xFF02150A.toInt()
    private val selectionColor = 0x5533FF66

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.MONOSPACE
        style = Paint.Style.FILL
    }
    private val fillPaint = Paint().apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
    }
    private val hudPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }

    private var emulator: TerminalEmulator? = null
    private val invalidateQueued = AtomicBoolean(false)
    private val invalidateRunnable = Runnable {
        invalidateQueued.set(false)
        invalidate()
    }
    private val emulatorChangeListener: () -> Unit = {
        if (invalidateQueued.compareAndSet(false, true)) {
            if (isAttachedToWindow) {
                postOnAnimation(invalidateRunnable)
            } else {
                handler.postDelayed(invalidateRunnable, 16L)
            }
        }
    }
    private val runBuilder = StringBuilder(256)
    private val tempRect = RectF()
    private val tempPoint = PointF()
    private var fontSizeSp: Float = 15f
    private var fontPx: Float = 15f * scaledDensity
    private var cellWidth: Float = 9f * density
    private var cellHeight: Float = 20f * density
    private var baseline: Float = 16f * density
    private var scrollOffset: Int = 0
    private var scrollRemainder: Float = 0f

    // ---------------------------------------------------------------- IME composition & modifiers
    private var composingText: String = ""
    /** Some IMEs clear composing with an empty event immediately before their real commit. */
    private var deferredComposingText: String? = null
    private var ctrlArmed = false
    private var altArmed = false
    private val modifierExpiry = Runnable {
        if (ctrlArmed || altArmed) disarmSoftModifiers()
    }

    // ---------------------------------------------------------------- gesture state
    private enum class TouchMode { NONE, TAP_PENDING, SCROLL, DIVIDER_RESIZE, SELECTION }
    private var touchMode = TouchMode.NONE
    private var downX = 0f
    private var downY = 0f
    private var lastScrollY = 0f
    private var lastTouchX = 0f
    private var lastTouchY = 0f
    private var tmuxAccumX = 0f
    private var tmuxAccumY = 0f
    private var gestureLayout: TmuxLayout? = null
    private var gestureDivider: TmuxDivider? = null
    /** Optimistic target while tmux's asynchronous redraw still shows the previous active pane. */
    private var pendingTmuxPaneTarget: Int? = null
    private var pendingTmuxPaneAt = 0L
    private var tmuxPaneQueryInFlight = false
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private val longPressTimeout = ViewConfiguration.getLongPressTimeout().toLong()
    private val tmuxStepThreshold = 38f * density
    private val longPressRunnable = Runnable {
        val em = emulator
        if (touchMode == TouchMode.TAP_PENDING && em != null) {
            touchMode = TouchMode.SELECTION
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            startSelectionAt(downX, downY)
        }
    }

    // ---------------------------------------------------------------- selection state
    private var selectionActive = false
    private var selectionSnapshot: TerminalSnapshot? = null
    private var selRawAnchorLine = 0
    private var selRawAnchorCol = 0
    private var selRawFocusLine = 0
    private var selRawFocusCol = 0
    private var actionMode: ActionMode? = null
    private val handleRadius = 10f * density
    private val handleHitRadius = 26f * density
    private enum class SelDrag { NONE, EXTEND_FOCUS, START_HANDLE, END_HANDLE }
    private var selDrag = SelDrag.NONE
    private var selectionFromLongPress = false

    private var hudText: String? = null
    private val hudHide = Runnable {
        hudText = null
        invalidate()
    }

    init {
        isFocusable = true
        isFocusableInTouchMode = true
        setWillNotDraw(false)
        recomputeMetrics()
    }

    fun setEmulator(newEmulator: TerminalEmulator) {
        if (emulator === newEmulator) return
        if (hasPendingImeText()) finishImeComposing()
        actionMode?.finish()
        emulator?.removeChangeListener(emulatorChangeListener)
        emulator = newEmulator
        newEmulator.addChangeListener(emulatorChangeListener)
        scrollOffset = 0
        scrollRemainder = 0f
        pendingTmuxPaneTarget = null
        invalidate()
        post { syncTerminalSize() }
    }

    fun setTerminalFontSize(sp: Float) {
        if (fontSizeSp == sp) return
        fontSizeSp = sp
        recomputeMetrics()
        requestLayout()
        post { syncTerminalSize() }
        invalidate()
    }

    private fun recomputeMetrics() {
        fontPx = fontSizeSp * scaledDensity
        textPaint.textSize = fontPx
        textPaint.typeface = Typeface.MONOSPACE
        val fm = textPaint.fontMetrics
        cellWidth = ceil(max(textPaint.measureText("M"), textPaint.measureText("0"))).coerceAtLeast(4f)
        val textHeight = fm.descent - fm.ascent
        val lineGap = 4f * density
        cellHeight = ceil(textHeight + lineGap).coerceAtLeast(fontPx)
        baseline = (cellHeight - textHeight) / 2f - fm.ascent
    }

    private fun syncTerminalSize() {
        val em = emulator ?: return
        if (width <= 0 || height <= 0) return
        val c = max(2, (width / cellWidth).toInt())
        val r = max(1, (height / cellHeight).toInt())
        if (em.cols != c || em.rows != r) {
            onBeforeViewportResize?.invoke(em.snapshot())
            if (selectionActive) actionMode?.finish()
            em.resize(c, r)
            scrollOffset = scrollOffset.coerceIn(0, em.historySize())
            invalidate()
        }
        onResize?.invoke(c, r, width, height)
    }

    internal fun terminalSnapshot(): TerminalSnapshot? = emulator?.snapshot()

    /** Called by Compose after wiring callbacks so the initial PTY size is not missed. */
    fun notifySizeListenerReady() {
        post { syncTerminalSize() }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w != oldw || h != oldh) syncTerminalSize()
    }

    // ================================================================ rendering

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(bgColor)
        val em = emulator ?: return
        val snapshot = if (selectionActive) selectionSnapshot ?: return else em.snapshot(scrollOffset)
        val sel = if (selectionActive) normalizedSelection() else null
        drawSnapshot(canvas, snapshot, sel)
        if (selectionActive) {
            drawSelectionHandles(canvas)
        } else if (hasPendingImeText()) {
            // The remote cursor is still at the start of the local pre-edit. Drawing its solid
            // block underneath the composing glyphs hides Korean strokes, so show only the
            // pre-edit text with a slim caret after it until the IME commits.
            drawComposing(canvas, snapshot)
        } else {
            drawCursor(canvas, snapshot)
        }
        drawHud(canvas)
    }

    private fun drawSnapshot(canvas: Canvas, snap: TerminalSnapshot, selection: Pair<CellPos, CellPos>?) {
        val cols = snap.cols
        val rowsVisible = snap.rows
        for (y in 0 until min(rowsVisible, snap.lines.size)) {
            val line = snap.lines[y]
            val top = y * cellHeight
            if (selection != null) {
                val (start, end) = selection
                if (y in start.line..end.line) {
                    val from = if (y == start.line) start.col else 0
                    val to = if (y == end.line) end.col else cols
                    if (to > from) {
                        fillPaint.color = selectionColor
                        canvas.drawRect(from * cellWidth, top, to * cellWidth, top + cellHeight, fillPaint)
                    }
                }
            }
            val upTo = min(cols, line.cells.size)
            var x = 0
            while (x < upTo) {
                val cell = line.cells[x]
                if (cell == null || cell.width == 0) {
                    x++
                    continue
                }
                val st = cell.style
                // Coalesce consecutive width-1 cells sharing the exact same style into one draw call.
                var runEnd = x + cell.width
                if (isAsciiBatchCell(cell)) {
                    runBuilder.setLength(0)
                    runBuilder.append(cell.text)
                    while (runEnd < upTo) {
                        val next = line.cells[runEnd] ?: break
                        if (!isAsciiBatchCell(next) || next.style != st) break
                        runBuilder.append(next.text)
                        runEnd++
                    }
                    drawCellRun(canvas, x, runEnd - x, top, st, runBuilder)
                } else {
                    drawCellRun(canvas, x, cell.width, top, st, cell.text)
                }
                x = runEnd
            }
        }
        textPaint.isFakeBoldText = false
        textPaint.textSkewX = 0f
    }

    private fun drawCellRun(
        canvas: Canvas,
        startCol: Int,
        spanCols: Int,
        top: Float,
        st: TextStyle,
        text: CharSequence
    ) {
        var fg = if (st.fg == DEFAULT_FG) fgColor else st.fg
        var bg = if (st.bg == DEFAULT_BG) bgColor else st.bg
        if ((st.flags and FLAG_INVERSE) != 0) {
            val temp = fg
            fg = bg
            bg = temp
        }
        if ((st.flags and FLAG_HIDDEN) != 0) fg = bg
        val x0 = startCol * cellWidth
        val x1 = (startCol + spanCols) * cellWidth
        if (bg != bgColor) {
            fillPaint.color = bg
            canvas.drawRect(x0, top, x1, top + cellHeight, fillPaint)
        }
        val bold = (st.flags and FLAG_BOLD) != 0
        val dim = (st.flags and FLAG_DIM) != 0
        val alpha = if (dim) 170 else 255
        val effectsColor = (fg and 0x00FFFFFF) or (alpha shl 24)
        textPaint.color = effectsColor
        textPaint.isFakeBoldText = bold
        textPaint.textSkewX = if ((st.flags and FLAG_ITALIC) != 0) -0.18f else 0f
        if (text.isNotEmpty() && !(text.length == 1 && text[0] == ' ')) {
            canvas.drawText(text, 0, text.length, x0, top + baseline, textPaint)
        }
        if ((st.flags and FLAG_UNDERLINE) != 0) {
            fillPaint.color = effectsColor
            val thickness = max(1f, density)
            canvas.drawRect(x0, top + baseline + 1.5f * density, x1, top + baseline + 1.5f * density + thickness, fillPaint)
        }
        if ((st.flags and FLAG_STRIKE) != 0) {
            fillPaint.color = effectsColor
            val thickness = max(1f, density)
            val sy = top + baseline - fontPx * 0.28f
            canvas.drawRect(x0, sy, x1, sy + thickness, fillPaint)
        }
    }

    private fun drawCursor(canvas: Canvas, snap: TerminalSnapshot) {
        if (!snap.cursorVisible) return
        val row = snap.cursorRow.coerceIn(0, snap.rows - 1)
        val col = snap.cursorCol.coerceIn(0, snap.cols - 1)
        val x = col * cellWidth
        val y = row * cellHeight
        val shape = snap.cursorShape
        val focused = hasFocus()
        fillPaint.color = if (focused) accentColor else 0x801DA84A.toInt()
        when {
            shape == 3 || shape == 4 -> {
                canvas.drawRect(x, y + cellHeight - max(2f, 2.2f * density), x + cellWidth, y + cellHeight, fillPaint)
            }
            shape == 5 || shape == 6 -> {
                canvas.drawRect(x, y + 1f * density, x + max(2f, 2.2f * density), y + cellHeight - 1f * density, fillPaint)
            }
            focused -> {
                canvas.drawRect(x, y, x + cellWidth, y + cellHeight, fillPaint)
                val cell = snap.lines.getOrNull(row)?.cells?.getOrNull(col)
                if (cell != null && cell.width > 0 && cell.text.isNotBlank()) {
                    strokePaint.color = cursorTextColor
                    textPaint.color = cursorTextColor
                    textPaint.isFakeBoldText = (cell.style.flags and FLAG_BOLD) != 0
                    canvas.drawText(cell.text, x, y + baseline, textPaint)
                    textPaint.isFakeBoldText = false
                }
            }
            else -> {
                strokePaint.color = accentColor
                canvas.drawRect(x + strokePaint.strokeWidth / 2, y + strokePaint.strokeWidth / 2,
                    x + cellWidth - strokePaint.strokeWidth / 2, y + cellHeight - strokePaint.strokeWidth / 2, strokePaint)
            }
        }
    }

    private fun drawComposing(canvas: Canvas, snap: TerminalSnapshot) {
        val text = composingText.ifEmpty { deferredComposingText ?: "" }
        if (text.isEmpty()) return
        val row = snap.cursorRow.coerceIn(0, snap.rows - 1)
        val col = snap.cursorCol.coerceIn(0, snap.cols - 1)
        val x = col * cellWidth
        val y = row * cellHeight
        textPaint.isFakeBoldText = false
        textPaint.textSkewX = 0f
        textPaint.textSize = fontPx
        val measured = textPaint.measureText(text)
        // Keep only the glyphs in bright terminal green. There is deliberately no tinted box or
        // underline: both looked like a selected/coloured word and made Hangul harder to read.
        textPaint.color = accentColor
        canvas.drawText(text, x, y + baseline, textPaint)
        val caretX = x + measured + 2f * density
        val caretWidth = max(1.5f * density, density)
        fillPaint.color = accentColor
        canvas.drawRect(caretX, y + 3f * density, caretX + caretWidth, y + cellHeight - 3f * density, fillPaint)
        // Restore default size used everywhere else.
        textPaint.textSize = fontPx
    }

    private fun drawHud(canvas: Canvas) {
        val text = hudText ?: return
        hudPaint.textSize = 13f * scaledDensity
        val padH = 14f * density
        val padV = 8f * density
        val tw = hudPaint.measureText(text)
        val fm = hudPaint.fontMetrics
        val boxW = tw + padH * 2
        val boxH = (fm.descent - fm.ascent) + padV * 2
        val left = (width - boxW) / 2f
        val bottom = height - 18f * density
        val top = bottom - boxH
        tempRect.set(left, top, left + boxW, bottom)
        fillPaint.color = 0xEE092014.toInt()
        canvas.drawRoundRect(tempRect, 12f * density, 12f * density, fillPaint)
        strokePaint.color = 0x5533FF66
        canvas.drawRoundRect(tempRect, 12f * density, 12f * density, strokePaint)
        hudPaint.color = accentColor
        canvas.drawText(text, left + boxW / 2f, top + padV - fm.ascent, hudPaint)
    }

    private fun showHud(text: String) {
        hudText = text
        handler.removeCallbacks(hudHide)
        handler.postDelayed(hudHide, 950)
        invalidate()
    }

    // ================================================================ selection

    private data class CellPos(val line: Int, val col: Int)

    private fun normalizedSelection(): Pair<CellPos, CellPos>? {
        val snap = selectionSnapshot ?: return null
        var a = CellPos(selRawAnchorLine.coerceIn(0, snap.rows - 1), selRawAnchorCol.coerceIn(0, snap.cols))
        var b = CellPos(selRawFocusLine.coerceIn(0, snap.rows - 1), selRawFocusCol.coerceIn(0, snap.cols))
        if (b.line < a.line || (b.line == a.line && b.col < a.col)) {
            val t = a
            a = b
            b = t
        }
        // If the start landed on the continuation half of a wide character, include the whole glyph.
        if (a.col > 0 && snap.lines.getOrNull(a.line)?.cells?.getOrNull(a.col)?.width == 0) {
            a = a.copy(col = a.col - 1)
        }
        return a to b
    }

    private fun cellAt(snap: TerminalSnapshot, x: Float, y: Float): CellPos {
        val line = (y / cellHeight).toInt().coerceIn(0, snap.rows - 1)
        val col = (x / cellWidth).toInt().coerceIn(0, snap.cols - 1)
        return CellPos(line, col)
    }

    private fun handlePoint(pos: CellPos, isStart: Boolean, out: PointF = PointF()): PointF {
        val x = (pos.col * cellWidth).coerceIn(handleRadius, max(handleRadius, width - handleRadius))
        val rawY = (pos.line + 1) * cellHeight + 7f * density
        val y = rawY.coerceIn(handleRadius, max(handleRadius, height - handleRadius))
        out.set(x, y)
        return out
    }

    private fun drawSelectionHandles(canvas: Canvas) {
        val (start, end) = normalizedSelection() ?: return
        drawSingleHandle(canvas, start, true)
        drawSingleHandle(canvas, end, false)
    }

    private fun drawSingleHandle(canvas: Canvas, pos: CellPos, isStart: Boolean) {
        val p = handlePoint(pos, isStart, tempPoint)
        val lineBottom = ((pos.line + 1) * cellHeight).coerceAtMost(height.toFloat() - 1f)
        strokePaint.color = accentColor
        strokePaint.strokeWidth = 2.2f * density
        val stemTop = (lineBottom - 7f * density).coerceAtMost(p.y - handleRadius)
        if (p.y > stemTop) canvas.drawLine(p.x, stemTop, p.x, p.y, strokePaint)
        fillPaint.color = accentColor
        canvas.drawCircle(p.x, p.y, handleRadius, fillPaint)
        fillPaint.color = 0xFF02150A.toInt()
        if (isStart) {
            tempRect.set(p.x - 1.7f * density, p.y - 4f * density, p.x + 1.7f * density, p.y + 4f * density)
            canvas.drawRoundRect(tempRect, 2f * density, 2f * density, fillPaint)
        } else {
            tempRect.set(p.x - 3.5f * density, p.y - 1.5f * density, p.x + 3.5f * density, p.y + 1.5f * density)
            canvas.drawRoundRect(tempRect, 2f * density, 2f * density, fillPaint)
        }
    }

    private fun startSelectionAt(x: Float, y: Float) {
        val em = emulator ?: return
        val snap = em.snapshot(scrollOffset)
        selectionSnapshot = snap
        selectionActive = true
        selDrag = SelDrag.EXTEND_FOCUS
        selectionFromLongPress = true
        val pos = cellAt(snap, x, y)
        val line = snap.lines.getOrNull(pos.line)
        val cell = line?.cells?.getOrNull(pos.col)
        if (cell == null || cell.width == 0 || cell.text.isBlank()) {
            // Blank area: start an empty selection at that cell; dragging still selects text.
            selRawAnchorLine = pos.line
            selRawAnchorCol = pos.col
            selRawFocusLine = pos.line
            selRawFocusCol = pos.col
        } else {
            var left = pos.col
            var right = pos.col
            while (left > 0 && isSelectableCell(line.cells.getOrNull(left - 1))) left--
            while (right < snap.cols && isSelectableCell(line.cells.getOrNull(right))) right++
            // Normalize to the base of a wide glyph at the left boundary.
            while (left > 0 && line.cells.getOrNull(left)?.width == 0) left--
            selRawAnchorLine = pos.line
            selRawAnchorCol = left
            selRawFocusLine = pos.line
            selRawFocusCol = right
        }
        actionMode = startActionMode(actionModeCallback, ActionMode.TYPE_FLOATING)
        if (actionMode == null) {
            clearSelectionState()
            return
        }
        updateActionTitle()
        invalidate()
    }

    private fun isSelectableCell(cell: Cell?): Boolean {
        if (cell == null) return false
        if (cell.width == 0) return true
        return cell.text.isNotBlank()
    }

    private fun updateActionTitle() {
        val snap = selectionSnapshot ?: return
        val text = selectedText()
        val s = AppLocale.strings
        val title = if (text.isEmpty()) s.selectionTitleEmpty else s.selectionTitleCount(text.length)
        runCatching { actionMode?.title = title }
        runCatching { actionMode?.subtitle = null }
        if (snap.rows == 0) return
    }

    private fun selectedText(): String {
        val snap = selectionSnapshot ?: return ""
        val (start, end) = normalizedSelection() ?: return ""
        if (start == end) return ""
        val sb = StringBuilder()
        for (lineIndex in start.line..end.line) {
            val line = snap.lines.getOrNull(lineIndex) ?: continue
            val from = if (lineIndex == start.line) start.col else 0
            val to = if (lineIndex == end.line) end.col else snap.cols
            val lineText = StringBuilder()
            var col = from.coerceAtLeast(0)
            val limit = to.coerceAtMost(snap.cols)
            while (col < limit) {
                val cell = line.cells.getOrNull(col)
                if (cell == null) {
                    lineText.append(' ')
                } else if (cell.width != 0) {
                    lineText.append(cell.text)
                }
                col++
            }
            sb.append(lineText.toString().trimEnd(' '))
            if (lineIndex < end.line && !line.wrapped) sb.append('\n')
        }
        return sb.toString()
    }

    private fun selectAll() {
        val snap = selectionSnapshot ?: return
        selRawAnchorLine = 0
        selRawAnchorCol = 0
        selRawFocusLine = snap.rows - 1
        selRawFocusCol = snap.cols
        invalidate()
        updateActionTitle()
    }

    private fun clearSelectionState() {
        selectionActive = false
        selectionSnapshot = null
        selDrag = SelDrag.NONE
        selectionFromLongPress = false
        if (touchMode == TouchMode.SELECTION) touchMode = TouchMode.NONE
        invalidate()
    }

    private val actionModeCallback = object : ActionMode.Callback {
        override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
            val s = AppLocale.strings
            menu.add(Menu.NONE, ACTION_COPY, 0, s.actionCopy)
                .setIcon(R.drawable.ic_copy)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
            menu.add(Menu.NONE, ACTION_PASTE, 1, s.actionPaste)
                .setIcon(R.drawable.ic_paste)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
            menu.add(Menu.NONE, ACTION_SELECT_ALL, 2, s.actionSelectAll)
                .setIcon(R.drawable.ic_select_all)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
            menu.add(Menu.NONE, ACTION_SHARE, 3, s.actionShare)
                .setIcon(R.drawable.ic_share)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
            return true
        }

        override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean {
            val hasText = selectedText().isNotEmpty()
            menu.findItem(ACTION_COPY)?.isEnabled = hasText
            menu.findItem(ACTION_SHARE)?.isEnabled = hasText
            return true
        }

        override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
            return when (item.itemId) {
                ACTION_COPY -> {
                    val text = selectedText()
                    if (text.isNotEmpty()) {
                        copyToClipboard(text)
                        Toast.makeText(context, AppLocale.strings.toastCopiedTerminal, Toast.LENGTH_SHORT).show()
                    }
                    mode.finish()
                    true
                }
                ACTION_PASTE -> {
                    val text = readClipboardText()
                    if (text.isNullOrEmpty()) {
                        Toast.makeText(context, AppLocale.strings.toastClipboardEmpty, Toast.LENGTH_SHORT).show()
                        true
                    } else {
                        mode.finish()
                        performClipboardPaste(text)
                        true
                    }
                }
                ACTION_SELECT_ALL -> {
                    selectAll()
                    mode.invalidate()
                    true
                }
                ACTION_SHARE -> {
                    val text = selectedText()
                    if (text.isNotEmpty()) {
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, text)
                        }
                        runCatching { context.startActivity(Intent.createChooser(send, AppLocale.strings.shareTerminalTextTitle)) }
                    }
                    true
                }
                else -> false
            }
        }

        override fun onDestroyActionMode(mode: ActionMode?) {
            if (actionMode === mode) actionMode = null
            clearSelectionState()
        }
    }

    private fun handleSelectionTouch(event: MotionEvent): Boolean {
        val snap = selectionSnapshot
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                selDrag = SelDrag.NONE
                if (snap != null) {
                    val (start, end) = normalizedSelection() ?: (CellPos(0, 0) to CellPos(0, 0))
                    val startP = handlePoint(start, true)
                    val endP = handlePoint(end, false)
                    when {
                        hypot(event.x - startP.x, event.y - startP.y) <= handleHitRadius -> {
                            selRawAnchorLine = start.line
                            selRawAnchorCol = start.col
                            selRawFocusLine = end.line
                            selRawFocusCol = end.col
                            selDrag = SelDrag.START_HANDLE
                            selectionFromLongPress = false
                        }
                        hypot(event.x - endP.x, event.y - endP.y) <= handleHitRadius -> {
                            selRawAnchorLine = start.line
                            selRawAnchorCol = start.col
                            selRawFocusLine = end.line
                            selRawFocusCol = end.col
                            selDrag = SelDrag.END_HANDLE
                            selectionFromLongPress = false
                        }
                        else -> {
                            val pos = cellAt(snap, event.x, event.y)
                            selRawAnchorLine = pos.line
                            selRawAnchorCol = pos.col
                            selRawFocusLine = pos.line
                            selRawFocusCol = pos.col
                            selDrag = SelDrag.EXTEND_FOCUS
                            selectionFromLongPress = false
                            updateActionTitle()
                            invalidate()
                        }
                    }
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (snap == null) return true
                val pos = cellAt(snap, event.x, event.y)
                when (selDrag) {
                    SelDrag.START_HANDLE -> {
                        selRawAnchorLine = pos.line
                        selRawAnchorCol = pos.col
                    }
                    SelDrag.END_HANDLE -> {
                        selRawFocusLine = pos.line
                        selRawFocusCol = min(snap.cols, pos.col + 1)
                    }
                    SelDrag.EXTEND_FOCUS -> {
                        selRawFocusLine = pos.line
                        selRawFocusCol = min(snap.cols, pos.col + 1)
                    }
                    SelDrag.NONE -> Unit
                }
                if (selDrag != SelDrag.NONE) {
                    updateActionTitle()
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val wasLongPress = selectionFromLongPress
                selectionFromLongPress = false
                selDrag = SelDrag.NONE
                val normalized = normalizedSelection()
                val empty = normalized == null || normalized.first == normalized.second
                if (empty && !wasLongPress) {
                    actionMode?.finish()
                } else {
                    runCatching { actionMode?.invalidate() }
                    updateActionTitle()
                }
                touchMode = TouchMode.NONE
                invalidate()
                return true
            }
            else -> return true
        }
    }

    // ================================================================ clipboard

    private fun clipboardManager(): ClipboardManager? =
        context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager

    private fun copyToClipboard(text: String) {
        runCatching {
            clipboardManager()?.setPrimaryClip(ClipData.newPlainText(AppLocale.strings.terminalTextClipLabel, text))
        }
    }

    private fun readClipboardText(): String? {
        return try {
            val cm = clipboardManager() ?: return null
            val clip = cm.primaryClip ?: return null
            if (clip.itemCount == 0) return null
            clip.getItemAt(0).coerceToText(context)?.toString()
        } catch (_: Throwable) {
            null
        }
    }

    /** Handles Ctrl+V / Ctrl+Shift+V entirely inside the app. The PTY and tmux never see 0x16. */
    private fun performClipboardPaste(prefetched: String? = null) {
        val text = prefetched ?: readClipboardText()
        if (text.isNullOrEmpty()) {
            Toast.makeText(context, AppLocale.strings.toastClipboardNoPasteText, Toast.LENGTH_SHORT).show()
            return
        }
        val em = emulator ?: return
        if (!inputEnabled) return
        composingText = ""
        val payload = if (em.isBracketedPaste()) "\u001b[200~$text\u001b[201~" else text
        onInput?.invoke(payload.toByteArray(Charsets.UTF_8))
        scrollOffset = 0
        scrollRemainder = 0f
        invalidate()
    }

    // ================================================================ touch & tmux gestures

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (selectionActive || touchMode == TouchMode.SELECTION) return handleSelectionTouch(event)
        parent?.requestDisallowInterceptTouchEvent(true)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                lastScrollY = event.y
                lastTouchX = event.x
                lastTouchY = event.y
                tmuxAccumX = 0f
                tmuxAccumY = 0f
                scrollRemainder = 0f
                touchMode = TouchMode.TAP_PENDING
                // Infer tmux deliberately at gesture start. A tap later selects the pane under
                // the finger, a drag starting on a pane border resizes it, and every other drag
                // remains ordinary terminal scrollback swiping.
                gestureLayout = if (scrollOffset == 0 && inputEnabled) {
                    emulator?.let { em ->
                        TmuxLayoutDetector.detectForInteraction(em.snapshot(scrollOffset), tmuxGesturesEnabled)
                    }
                } else {
                    null
                }
                gestureDivider = gestureLayout?.dividerNear(
                    event.x,
                    event.y,
                    cellWidth,
                    cellHeight,
                    tmuxDividerHitRadius
                )
                handler.removeCallbacks(longPressRunnable)
                handler.postDelayed(longPressRunnable, longPressTimeout)
                return true
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                // One-finger design: an extra finger never switches modes or cancels the gesture.
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                when (touchMode) {
                    TouchMode.TAP_PENDING -> {
                        if (hypot(event.x - downX, event.y - downY) > touchSlop) {
                            handler.removeCallbacks(longPressRunnable)
                            val divider = gestureDivider
                            val layout = gestureLayout
                            if (divider != null && layout != null) {
                                touchMode = TouchMode.DIVIDER_RESIZE
                                beginDividerResize(layout, divider)
                                lastTouchX = event.x
                                lastTouchY = event.y
                                tmuxAccumX = 0f
                                tmuxAccumY = 0f
                            } else {
                                touchMode = TouchMode.SCROLL
                                lastScrollY = event.y
                                scrollRemainder = 0f
                            }
                        }
                    }
                    TouchMode.SCROLL -> {
                        val dy = event.y - lastScrollY
                        lastScrollY = event.y
                        lastTouchX = event.x
                        lastTouchY = event.y
                        applyScrollDrag(dy)
                    }
                    TouchMode.DIVIDER_RESIZE -> handleDividerResize(event.x, event.y)
                    else -> Unit
                }
                return true
            }
            MotionEvent.ACTION_POINTER_UP -> {
                return true
            }
            MotionEvent.ACTION_UP -> {
                handler.removeCallbacks(longPressRunnable)
                val mode = touchMode
                val layout = gestureLayout
                touchMode = TouchMode.NONE
                gestureLayout = null
                gestureDivider = null
                if (mode == TouchMode.DIVIDER_RESIZE) onTmuxDividerResizeFinished?.invoke()
                if (mode == TouchMode.TAP_PENDING) {
                    if (scrollOffset != 0) {
                        scrollOffset = 0
                        scrollRemainder = 0f
                        invalidate()
                    } else if (layout != null) {
                        requestTmuxPaneSelection(layout, event.x, event.y)
                    }
                    performClick()
                    // Tapping a terminal/tmux pane only focuses it. The on-screen keyboard must
                    // stay collapsed until the keyboard button is tapped.
                    requestTerminalInput(showKeyboard = false)
                }
                tmuxAccumX = 0f
                tmuxAccumY = 0f
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                handler.removeCallbacks(longPressRunnable)
                val wasDivider = touchMode == TouchMode.DIVIDER_RESIZE
                touchMode = TouchMode.NONE
                gestureLayout = null
                gestureDivider = null
                if (wasDivider) onTmuxDividerResizeFinished?.invoke()
                tmuxAccumX = 0f
                tmuxAccumY = 0f
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun applyScrollDrag(dy: Float) {
        val em = emulator ?: return
        if (em.isMouseTrackingEnabled()) {
            // tmux (mouse on) uses an alternate screen, where local scrollback is empty. Xterm
            // wheel-up/down reports let tmux itself enter copy-mode and scroll the pane content.
            scrollRemainder += dy / cellHeight
            val steps = scrollRemainder.toInt()
            if (steps != 0) {
                scrollRemainder -= steps
                if (inputEnabled) {
                    val button = if (steps > 0) 64 else 65
                    repeat(abs(steps).coerceAtMost(32)) {
                        emitMouseWheel(button, lastTouchX, lastTouchY)
                    }
                }
            }
            return
        }
        val maxOffset = em.historySize()
        if (maxOffset <= 0) return
        scrollRemainder += dy / cellHeight
        val steps = scrollRemainder.toInt()
        if (steps != 0) {
            scrollRemainder -= steps
            val next = (scrollOffset + steps).coerceIn(0, maxOffset)
            if (next != scrollOffset) {
                scrollOffset = next
                invalidate()
            }
        }
    }

    private fun emitMouseWheel(button: Int, x: Float, y: Float) {
        val em = emulator ?: return
        val col = (x / cellWidth).toInt().coerceIn(0, em.cols - 1)
        val row = (y / cellHeight).toInt().coerceIn(0, em.rows - 1)
        val sequence = if (em.isSgrMouseEnabled()) {
            "\u001b[<$button;${col + 1};${row + 1}M"
        } else {
            buildString {
                append("\u001b[M")
                append((button + 32).toChar())
                append((col + 33).toChar())
                append((row + 33).toChar())
            }
        }
        onInput?.invoke(sequence.toByteArray(Charsets.US_ASCII))
    }

    private val tmuxDividerHitRadius: Float = 24f * density

    private fun requestTmuxPaneSelection(fallback: TmuxLayout, x: Float, y: Float) {
        val query = onQueryTmuxPanes
        if (query == null || tmuxPaneQueryInFlight) {
            if (query == null) selectTmuxPaneAt(fallback, x, y)
            return
        }
        tmuxPaneQueryInFlight = true
        query { panes ->
            post {
                tmuxPaneQueryInFlight = false
                if (!isAttachedToWindow || !inputEnabled) return@post
                val em = emulator ?: return@post
                if (panes != null && panes.any { it.active }) {
                    val rects = panes.map {
                        TmuxPaneRect(it.left, it.top, it.left + it.width - 1, it.top + it.height - 1)
                    }
                    val authoritative = TmuxLayout(
                        cols = em.cols,
                        rows = em.rows,
                        panes = rects,
                        dividers = emptyList(),
                        activePaneIndex = panes.indexOfFirst { it.active },
                        hasStatusBar = true
                    )
                    selectTmuxPaneAt(authoritative, x, y)
                } else {
                    // Non-default tmux sockets/servers may reject the auxiliary command: keep
                    // the visual path as a fallback rather than breaking touch controls.
                    selectTmuxPaneAt(fallback, x, y)
                }
            }
        }
    }

    /** A tap inside a pane sends the shortest prefix+arrow path to select it. */
    private fun selectTmuxPaneAt(layout: TmuxLayout, x: Float, y: Float) {
        if (!inputEnabled || onInput == null) return
        val col = (x / cellWidth).toInt().coerceIn(0, layout.cols - 1)
        val row = (y / cellHeight).toInt().coerceIn(0, layout.rows - 1)
        val target = layout.paneAt(row, col) ?: return
        val now = SystemClock.uptimeMillis()
        var confirmedActive = layout.activePaneIndex
        val pending = pendingTmuxPaneTarget
        if (pending != null && pending in layout.panes.indices && now - pendingTmuxPaneAt <= 800L) {
            if (confirmedActive == pending) {
                pendingTmuxPaneTarget = null
            } else {
                // A second rapid tap must be relative to the selection already on its way to tmux.
                // Sending another direction based on the stale cursor would undo the first tap.
                confirmedActive = pending
            }
        } else {
            pendingTmuxPaneTarget = null
        }
        if (target == confirmedActive) {
            return
        }
        val path = layout.pathDirections(confirmedActive, target) ?: return
        for (direction in path) sendTmuxDirection(direction, resize = false)
        pendingTmuxPaneTarget = target
        pendingTmuxPaneAt = now
    }

    /**
     * tmux resize-pane changes the edge of the active pane. If the finger is on a border that does
     * not touch the active pane, first move focus to an adjacent pane; after that every drag step
     * is just prefix + Ctrl+arrow, with the direction equal to the divider movement.
     */
    private fun beginDividerResize(layout: TmuxLayout, divider: TmuxDivider) {
        if (!inputEnabled || onInput == null) return
        val adjacent = layout.panesTouching(divider)
        if (layout.activePaneIndex !in adjacent) {
            val target = adjacent
                .mapNotNull { pane -> layout.pathDirections(layout.activePaneIndex, pane)?.let { pane to it } }
                .minByOrNull { it.second.size }
            target?.second?.forEach { direction -> sendTmuxDirection(direction, resize = false) }
        }
    }

    private fun handleDividerResize(x: Float, y: Float) {
        val divider = gestureDivider ?: return
        val dx = x - lastTouchX
        val dy = y - lastTouchY
        lastTouchX = x
        lastTouchY = y
        val vertical = divider.axis == TmuxDividerAxis.VERTICAL
        if (vertical) tmuxAccumX += dx else tmuxAccumY += dy
        var guard = 0
        while (guard++ < 8) {
            val accumulated = if (vertical) tmuxAccumX else tmuxAccumY
            if (abs(accumulated) < tmuxStepThreshold) break
            val positive = accumulated > 0f
            if (vertical) {
                tmuxAccumX -= if (positive) tmuxStepThreshold else -tmuxStepThreshold
            } else {
                tmuxAccumY -= if (positive) tmuxStepThreshold else -tmuxStepThreshold
            }
            val direction = if (vertical) {
                if (positive) TmuxDirection.RIGHT else TmuxDirection.LEFT
            } else {
                if (positive) TmuxDirection.DOWN else TmuxDirection.UP
            }
            sendTmuxDirection(direction, resize = true)
        }
    }

    private fun sendTmuxDirection(direction: TmuxDirection, resize: Boolean) {
        if (!inputEnabled || onInput == null) return
        val letter = when (direction) {
            TmuxDirection.UP -> 'A'
            TmuxDirection.DOWN -> 'B'
            TmuxDirection.RIGHT -> 'C'
            TmuxDirection.LEFT -> 'D'
        }
        val prefix = tmuxPrefixByte.toByte()
        val arrow = if (resize) "\u001b[1;5$letter" else "\u001b[$letter"
        onInput?.invoke(byteArrayOf(prefix) + arrow.toByteArray(Charsets.US_ASCII))
        val s = AppLocale.strings
        showHud(if (resize) s.hudPaneResize(arrowLabel(direction)) else s.hudPaneSelect(arrowLabel(direction)))
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    private fun arrowLabel(direction: TmuxDirection): String = when (direction) {
        TmuxDirection.UP -> "↑"
        TmuxDirection.DOWN -> "↓"
        TmuxDirection.RIGHT -> "→"
        TmuxDirection.LEFT -> "←"
    }

    // ================================================================ focus & keyboard

    private var inputFocusRetries = 0
    /** Test seam; production leaves this null and asks Android for the current input devices. */
    internal var physicalKeyboardOverride: Boolean? = null
    private var allowSoftKeyboardWithHardware = false
    private var keyboardExplicitlyRequested = false

    private fun hasPhysicalKeyboard(): Boolean =
        physicalKeyboardOverride ?: isPhysicalKeyboardConnected(context)

    private val showKeyboardRunnable = Runnable {
        // A tab switch can detach this view between scheduling and delivery. Re-check at delivery;
        // never show an IME for a stale tab or an active text selection.
        if (isAttachedToWindow && isFocused && !selectionActive &&
            keyboardExplicitlyRequested &&
            (allowSoftKeyboardWithHardware || !hasPhysicalKeyboard())
        ) {
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.showSoftInput(this, 0)
        }
    }

    /**
     * Gives the terminal keyboard focus. The visible keyboard button is the only path that opens
     * the software IME; automatic focus never opens it, regardless of an external keyboard.
     */
    fun requestTerminalInput(showKeyboard: Boolean = true, allowWithPhysicalKeyboard: Boolean = false) {
        if (selectionActive) return
        if (!isAttachedToWindow) {
            // Compose creates the AndroidView during layout. A connection can become CONNECTED
            // before the view is attached (especially on slow software-emulated devices), so a
            // single timed call used to be lost and the terminal never owned hardware key focus.
            // View.post before attachment is queued by Android and delivered once attached.
            post { if (!selectionActive) requestTerminalInput(showKeyboard, allowWithPhysicalKeyboard) }
            return
        }
        if (!isFocused) {
            val gained = requestFocus()
            if (!gained) {
                if (inputFocusRetries < 8) {
                    inputFocusRetries++
                    post { if (!selectionActive) requestTerminalInput(showKeyboard, allowWithPhysicalKeyboard) }
                } else {
                    inputFocusRetries = 0
                }
                return
            }
        }
        inputFocusRetries = 0
        if (showKeyboard) {
            keyboardExplicitlyRequested = true
            handler.removeCallbacks(showKeyboardRunnable)
            allowSoftKeyboardWithHardware = allowWithPhysicalKeyboard
            if (hasPhysicalKeyboard() && !allowWithPhysicalKeyboard) {
                // Switching to a terminal tab or tapping it should dismiss an IME that was opened
                // elsewhere for a layout-based soft keyboard. Hardware focus stays active.
                hideKeyboardOnly()
            } else {
                handler.postDelayed(showKeyboardRunnable, 80)
            }
        }
    }

    /** Tab entry/tap focus without the keyboard: also collapses an IME restored from another app. */
    fun focusWithoutKeyboard() {
        keyboardExplicitlyRequested = false
        requestTerminalInput(showKeyboard = false)
        handler.post {
            if (!keyboardExplicitlyRequested) hideKeyboardOnly()
        }
    }

    /** Commit any pre-edit first so hiding the keyboard can never discard a half-composed syllable. */
    fun hideKeyboardOnly() {
        keyboardExplicitlyRequested = false
        handler.removeCallbacks(showKeyboardRunnable)
        if (hasPendingImeText()) finishImeComposing()
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(windowToken, 0)
    }

    fun toggleCtrl(): Boolean {
        ctrlArmed = !ctrlArmed
        scheduleModifierExpiry()
        onArmedChanged?.invoke(ctrlArmed, altArmed)
        invalidate()
        return ctrlArmed
    }

    fun toggleAlt(): Boolean {
        altArmed = !altArmed
        scheduleModifierExpiry()
        onArmedChanged?.invoke(ctrlArmed, altArmed)
        invalidate()
        return altArmed
    }

    private fun scheduleModifierExpiry() {
        handler.removeCallbacks(modifierExpiry)
        if (ctrlArmed || altArmed) handler.postDelayed(modifierExpiry, 6_000)
    }

    private fun disarmSoftModifiers(notify: Boolean = true) {
        handler.removeCallbacks(modifierExpiry)
        if (!ctrlArmed && !altArmed) return
        ctrlArmed = false
        altArmed = false
        if (notify) onArmedChanged?.invoke(false, false)
        invalidate()
    }

    fun sendAccessoryKey(code: Int, alt: Boolean = false, ctrl: Boolean = false, shift: Boolean = false) {
        if (!inputEnabled) return
        val seq = when (code) {
            ACCESSORY_ESC -> "\u001b"
            ACCESSORY_TAB -> if (shift) "\u001b[Z" else "\t"
            else -> return
        }
        val bytes = (if (alt) "\u001b" else "") + seq
        sendProtocolBytes(bytes.toByteArray(Charsets.US_ASCII), disarm = true)
    }

    /** Injects a named key (arrows, Home/End, PgUp/PgDn, Esc, Tab …) using the current soft latches. */
    fun sendAccessoryKeyCode(keyCode: Int) {
        if (!inputEnabled) return
        handleKeyDown(KeyEvent(KeyEvent.ACTION_DOWN, keyCode), fromIme = true)
    }

    private fun sendProtocolBytes(bytes: ByteArray, disarm: Boolean) {
        if (!inputEnabled) return
        if (disarm && (ctrlArmed || altArmed)) disarmSoftModifiers()
        emulator?.let { if (hasPendingImeText()) finishImeComposing() }
        scrollOffset = 0
        scrollRemainder = 0f
        onInput?.invoke(bytes)
        invalidate()
    }

    override fun onFocusChanged(gainFocus: Boolean, direction: Int, previouslyFocusedRect: Rect?) {
        super.onFocusChanged(gainFocus, direction, previouslyFocusedRect)
        if (!gainFocus) {
            if (hasPendingImeText()) finishImeComposing()
            disarmSoftModifiers()
            handler.removeCallbacks(longPressRunnable)
        }
        invalidate()
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (!hasWindowFocus) {
            handler.removeCallbacks(longPressRunnable)
            disarmSoftModifiers()
        } else if (!keyboardExplicitlyRequested) {
            handler.post {
                // Returning from a browser/editor may restore its IME over the terminal. The
                // default terminal state is collapsed unless our keyboard button opened it.
                if (!keyboardExplicitlyRequested && isAttachedToWindow) hideKeyboardOnly()
            }
        }
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        emulator?.addChangeListener(emulatorChangeListener)
    }

    override fun onDetachedFromWindow() {
        emulator?.removeChangeListener(emulatorChangeListener)
        removeCallbacks(invalidateRunnable)
        invalidateQueued.set(false)
        if (hasPendingImeText()) finishImeComposing()
        handler.removeCallbacksAndMessages(null)
        actionMode?.finish()
        disarmSoftModifiers(notify = false)
        super.onDetachedFromWindow()
    }

    // ================================================================ InputConnection

    override fun onCheckIsTextEditor(): Boolean = true

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection {
        outAttrs.inputType = InputType.TYPE_CLASS_TEXT or
            InputType.TYPE_TEXT_FLAG_MULTI_LINE or
            InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        outAttrs.imeOptions = EditorInfo.IME_ACTION_NONE or
            EditorInfo.IME_FLAG_NO_ENTER_ACTION or
            EditorInfo.IME_FLAG_NO_EXTRACT_UI or
            EditorInfo.IME_FLAG_NO_FULLSCREEN
        outAttrs.initialCapsMode = 0
        outAttrs.initialSelStart = 0
        outAttrs.initialSelEnd = 0
        return TerminalInputConnection(this)
    }

    private inner class TerminalInputConnection(view: View) : BaseInputConnection(view, true) {
        override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
            commitImeText(text?.toString() ?: "")
            return true
        }

        override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean {
            setImeComposing(text?.toString() ?: "")
            return true
        }

        override fun finishComposingText(): Boolean {
            finishImeComposing()
            return true
        }

        override fun setComposingRegion(start: Int, end: Int): Boolean = true

        override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
            handleImeDelete(beforeLength)
            return true
        }

        override fun deleteSurroundingTextInCodePoints(beforeLength: Int, afterLength: Int): Boolean {
            handleImeDelete(beforeLength)
            return true
        }

        override fun sendKeyEvent(event: KeyEvent?): Boolean {
            return event?.let { handleImeKeyEvent(it) } ?: false
        }

        override fun getTextBeforeCursor(n: Int, flags: Int): CharSequence? = composingText.takeLast(n.coerceAtLeast(0))
        override fun getTextAfterCursor(n: Int, flags: Int): CharSequence? = ""
        override fun getSelectedText(flags: Int): CharSequence? = null
        override fun getExtractedText(request: ExtractedTextRequest?, flags: Int): ExtractedText? = null

        override fun performEditorAction(actionCode: Int): Boolean {
            performEnterFromIme()
            return true
        }

        override fun requestCursorUpdates(cursorUpdateMode: Int): Boolean = false
    }

    fun setImeComposing(text: String) {
        val clean = text.replace("\r", "").replace("\n", "").take(512)
        if (clean == composingText) return
        if (clean.isEmpty()) {
            // Do not throw away underlined text on an empty composing update. Several
            // predictive keyboards (notably hardware-key Bluetooth IMEs) clear the composing
            // region first and then issue commitText/finishComposing. Park it for that commit.
            if (composingText.isNotEmpty()) {
                deferredComposingText = composingText
                composingText = ""
                invalidate()
            }
            return
        }
        val deferred = deferredComposingText
        if (deferred != null) {
            deferredComposingText = null
            if (clean.startsWith(deferred)) {
                // The IME restored the whole word as composing: never prefix it twice.
                composingText = clean
                scrollOffset = 0
                scrollRemainder = 0f
                invalidate()
                return
            }
            // A new composition started after an empty clear: the old word is now committed.
            sendCommittedText(deferred)
        }
        scrollOffset = 0
        scrollRemainder = 0f
        composingText = clean
        invalidate()
    }

    fun commitImeText(text: String) {
        val incoming = text
        val deferred = deferredComposingText
        if (deferred != null) {
            deferredComposingText = null
            composingText = ""
            // If the follow-up commit already contains the parked word, send it once only.
            // Otherwise the IME split its commit (for example old word then a separate space).
            val combined = when {
                incoming.isEmpty() -> deferred
                incoming.startsWith(deferred) -> incoming
                else -> deferred + incoming
            }
            sendCommittedText(combined)
            invalidate()
            return
        }
        if (incoming.isEmpty()) {
            // commitText("") with an active composition means "accept the underlined text".
            // The old implementation cleared composingText and silently discarded the word.
            finishImeComposing()
            return
        }
        composingText = ""
        sendCommittedText(incoming)
        invalidate()
    }

    fun finishImeComposing() {
        if (!hasPendingImeText()) return
        val pending = (deferredComposingText ?: "") + composingText
        deferredComposingText = null
        composingText = ""
        sendCommittedText(pending)
        invalidate()
    }

    internal fun hasUncommittedImeText(): Boolean = hasPendingImeText()

    private fun hasPendingImeText(): Boolean = composingText.isNotEmpty() || deferredComposingText != null

    private fun dropLastCodePoint(text: String): String {
        if (text.isEmpty()) return text
        val cp = text.codePointBefore(text.length)
        return text.substring(0, text.length - Character.charCount(cp))
    }

    fun handleImeDelete(beforeLength: Int) {
        val count = beforeLength.coerceAtLeast(0)
        if (count == 0) return
        if (composingText.isNotEmpty()) {
            var t = composingText
            repeat(count.coerceAtMost(64)) { t = dropLastCodePoint(t) }
            composingText = t
            invalidate()
            return
        }
        val deferred = deferredComposingText
        if (deferred != null) {
            var t: String = deferred
            repeat(count.coerceAtMost(64)) { t = dropLastCodePoint(t) }
            deferredComposingText = t.ifEmpty { null }
            invalidate()
            return
        }
        if (!inputEnabled) return
        val bytes = ByteArray(count.coerceIn(1, 64)) { 0x7f }
        scrollOffset = 0
        scrollRemainder = 0f
        onInput?.invoke(bytes)
        invalidate()
    }

    fun performEnterFromIme() {
        if (hasPendingImeText()) finishImeComposing()
        if (inputEnabled) {
            disarmSoftModifiers()
            scrollOffset = 0
            onInput?.invoke(byteArrayOf('\r'.code.toByte()))
            invalidate()
        }
    }

    private fun sendCommittedText(raw: String) {
        if (!inputEnabled) return
        val ctrl = ctrlArmed
        val alt = altArmed
        // IMEs may commit "\n" for their Enter key; a PTY expects CR. Multi-line IME commits are
        // treated as typed input (not bracketed paste), so normalize each line break to CR too.
        val normalized = raw.replace("\r\n", "\r").replace('\n', '\r')
        var payload = normalized
        // Ctrl+V typed on a soft keyboard arrives as committed text, not a KeyEvent. It is still
        // reserved for Android clipboard paste and must never become 0x16 for tmux/readline.
        if (ctrl && normalized.length == 1 && normalized[0].lowercaseChar() == 'v') {
            disarmSoftModifiers()
            performClipboardPaste()
            return
        }
        if ((ctrl || alt) && normalized.length == 1) {
            val ch = normalized[0]
            if (ch.code in 0x20..0x7e) {
                payload = encodeModifiedAscii(ch, ctrl, alt)
            }
        }
        if (ctrl || alt) disarmSoftModifiers()
        scrollOffset = 0
        scrollRemainder = 0f
        onInput?.invoke(payload.toByteArray(Charsets.UTF_8))
    }

    private fun encodeModifiedAscii(ch: Char, ctrl: Boolean, alt: Boolean): String {
        val out = ByteArrayOutputStream()
        if (alt) out.write(0x1b)
        if (ctrl) {
            val upper = ch.uppercaseChar()
            val code = when {
                ch == ' ' || ch == '@' -> 0
                ch == '?' -> 0x7f
                upper in 'A'..'Z' -> upper - 'A' + 1
                ch in '['..'_' -> ch - '@'
                ch == '/' -> 0x1f
                else -> ch.code and 0x1f
            }
            out.write(code)
        } else {
            out.write(ch.code)
        }
        return String(out.toByteArray(), Charsets.US_ASCII)
    }

    fun handleImeKeyEvent(event: KeyEvent): Boolean {
        return when (event.action) {
            KeyEvent.ACTION_DOWN -> handleKeyDown(event, fromIme = true)
            KeyEvent.ACTION_UP -> true
            else -> false
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        return handleKeyDown(event, fromIme = false)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        return !isSystemKey(keyCode)
    }

    private fun isSystemKey(keyCode: Int): Boolean =
        keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_HOME ||
            keyCode == KeyEvent.KEYCODE_APP_SWITCH || keyCode == KeyEvent.KEYCODE_VOLUME_UP ||
            keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_MUTE ||
            keyCode == KeyEvent.KEYCODE_POWER || keyCode == KeyEvent.KEYCODE_CAMERA

    private fun isModifierKey(keyCode: Int): Boolean = keyCode in listOf(
        KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.KEYCODE_CTRL_RIGHT,
        KeyEvent.KEYCODE_ALT_LEFT, KeyEvent.KEYCODE_ALT_RIGHT,
        KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_SHIFT_RIGHT,
        KeyEvent.KEYCODE_META_LEFT, KeyEvent.KEYCODE_META_RIGHT,
        KeyEvent.KEYCODE_CAPS_LOCK, KeyEvent.KEYCODE_NUM_LOCK,
        KeyEvent.KEYCODE_SCROLL_LOCK, KeyEvent.KEYCODE_FUNCTION,
        KeyEvent.KEYCODE_SYM, KeyEvent.KEYCODE_LANGUAGE_SWITCH
    )

    private fun handleKeyDown(event: KeyEvent, fromIme: Boolean): Boolean {
        val key = event.keyCode
        if (isModifierKey(key)) return true
        if (isSystemKey(key)) return false
        if (hasPhysicalKeyboard() &&
            (!fromIme || event.deviceId != KeyCharacterMap.VIRTUAL_KEYBOARD)
        ) {
            // External keyboards sometimes report through InputConnection.sendKeyEvent rather
            // than View.onKeyDown. Both routes hide a lingering touch keyboard on real key input.
            hideKeyboardOnly()
        }
        val em = emulator ?: return false
        if (!inputEnabled) return true

        if (composingText.isEmpty() && key == KeyEvent.KEYCODE_DEL && deferredComposingText?.isNotEmpty() == true) {
            deferredComposingText = dropLastCodePoint(deferredComposingText ?: "").ifEmpty { null }
            invalidate()
            return true
        }
        if (composingText.isNotEmpty() && key == KeyEvent.KEYCODE_DEL) {
            composingText = dropLastCodePoint(composingText)
            invalidate()
            return true
        }
        if (hasPendingImeText()) finishImeComposing()

        // Read modifier state from this physical event only. Never keep a separate "real modifier"
        // store that could stay stuck; soft latches above are the only persistent modifiers.
        val meta = event.metaState
        // Some external keyboards report only the left/right modifier flag (for example
        // META_CTRL_LEFT_ON) without Android's aggregate META_CTRL_ON. Include all bits so the
        // physical Ctrl+B prefix and Ctrl+arrow reach tmux exactly like the original shortcuts.
        val ctrl = event.isCtrlPressed ||
            (meta and (KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON or KeyEvent.META_CTRL_RIGHT_ON)) != 0 ||
            ctrlArmed
        val alt = event.isAltPressed ||
            (meta and (KeyEvent.META_ALT_ON or KeyEvent.META_ALT_LEFT_ON or KeyEvent.META_ALT_RIGHT_ON)) != 0 ||
            altArmed
        val shift = event.isShiftPressed ||
            (meta and (KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON or KeyEvent.META_SHIFT_RIGHT_ON)) != 0
        val disarmNeeded = ctrlArmed || altArmed
        val rightAlt = (meta and KeyEvent.META_ALT_RIGHT_ON) != 0

        // Resolve printable text with the full text-relevant modifier state. Passing only Shift
        // lost Caps Lock and AltGr composed characters. AltGr is commonly reported as Right Alt,
        // or as Ctrl+Left plus Alt (or Ctrl+Alt). A right/AltGr modified key whose Unicode text
        // differs from the same key without Alt is a text character, not an ESC meta prefix.
        val baseTextMeta = meta and (
            KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON or KeyEvent.META_SHIFT_RIGHT_ON or
                KeyEvent.META_CAPS_LOCK_ON or KeyEvent.META_NUM_LOCK_ON or KeyEvent.META_SCROLL_LOCK_ON
            )
        val altTextMeta = baseTextMeta or (meta and (
            KeyEvent.META_ALT_ON or KeyEvent.META_ALT_LEFT_ON or KeyEvent.META_ALT_RIGHT_ON
            ))
        fun printableUnicode(mask: Int): Int {
            var cp = event.getUnicodeChar(mask)
            if (cp == 0) cp = event.unicodeChar
            return if (cp != 0 && !Character.isISOControl(cp)) cp else 0
        }
        val baseTextCodePoint = printableUnicode(baseTextMeta)
        val altTextCodePoint = printableUnicode(altTextMeta)
        val altGrComposition = !ctrlArmed && !altArmed && alt && (rightAlt || ctrl) &&
            altTextCodePoint != 0 && altTextCodePoint != baseTextCodePoint
        val textCodePoint = if (altGrComposition) altTextCodePoint else baseTextCodePoint

        // Ctrl+V is always an Android paste in Moa Terminal - never ^V to tmux or the shell.
        if (key == KeyEvent.KEYCODE_V && ctrl && !altGrComposition) {
            if (disarmNeeded) disarmSoftModifiers()
            performClipboardPaste()
            return true
        }

        val mod = 1 + (if (shift) 1 else 0) + (if (alt) 2 else 0) + (if (ctrl) 4 else 0)
        val sequence: String? = when (key) {
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> (if (alt) "\u001b" else "") + "\r"
            KeyEvent.KEYCODE_DEL -> {
                val prefix = if (alt) "\u001b" else ""
                prefix + if (ctrl) "\b" else "\u007f"
            }
            KeyEvent.KEYCODE_FORWARD_DEL -> csiTilde(3, mod)
            KeyEvent.KEYCODE_INSERT -> csiTilde(2, mod)
            KeyEvent.KEYCODE_PAGE_UP -> csiTilde(5, mod)
            KeyEvent.KEYCODE_PAGE_DOWN -> csiTilde(6, mod)
            KeyEvent.KEYCODE_MOVE_HOME -> if (mod == 1) "\u001b[H" else "\u001b[1;${mod}H"
            KeyEvent.KEYCODE_MOVE_END -> if (mod == 1) "\u001b[F" else "\u001b[1;${mod}F"
            KeyEvent.KEYCODE_DPAD_UP -> arrowSequence('A', mod, em.isAppCursorKeys())
            KeyEvent.KEYCODE_DPAD_DOWN -> arrowSequence('B', mod, em.isAppCursorKeys())
            KeyEvent.KEYCODE_DPAD_RIGHT -> arrowSequence('C', mod, em.isAppCursorKeys())
            KeyEvent.KEYCODE_DPAD_LEFT -> arrowSequence('D', mod, em.isAppCursorKeys())
            KeyEvent.KEYCODE_ESCAPE -> if (alt) "\u001b\u001b" else "\u001b"
            KeyEvent.KEYCODE_TAB -> when {
                shift && !ctrl && !alt -> "\u001b[Z"
                alt -> "\u001b\t"
                else -> "\t"
            }
            KeyEvent.KEYCODE_DPAD_CENTER -> "\r"
            KeyEvent.KEYCODE_F1 -> functionKey(1, 'P', mod)
            KeyEvent.KEYCODE_F2 -> functionKey(2, 'Q', mod)
            KeyEvent.KEYCODE_F3 -> functionKey(3, 'R', mod)
            KeyEvent.KEYCODE_F4 -> functionKey(4, 'S', mod)
            KeyEvent.KEYCODE_F5 -> csiTilde(15, mod)
            KeyEvent.KEYCODE_F6 -> csiTilde(17, mod)
            KeyEvent.KEYCODE_F7 -> csiTilde(18, mod)
            KeyEvent.KEYCODE_F8 -> csiTilde(19, mod)
            KeyEvent.KEYCODE_F9 -> csiTilde(20, mod)
            KeyEvent.KEYCODE_F10 -> csiTilde(21, mod)
            KeyEvent.KEYCODE_F11 -> csiTilde(23, mod)
            KeyEvent.KEYCODE_F12 -> csiTilde(24, mod)
            else -> null
        }
        if (sequence != null) {
            sendProtocolBytes(sequence.toByteArray(Charsets.US_ASCII), disarm = true)
            return true
        }

        // Printable keys: follow the layout's Unicode value (covers hardware Korean layouts,
        // Caps Lock, Shift and AltGr text) rather than reinterpreting the US key code.
        if (textCodePoint != 0) {
            val text = String(Character.toChars(textCodePoint))
            if ((ctrl || alt) && !altGrComposition && textCodePoint in 0x20..0x7e) {
                val payload = encodeModifiedAscii(textCodePoint.toChar(), ctrl, alt)
                if (disarmNeeded) disarmSoftModifiers()
                scrollOffset = 0
                scrollRemainder = 0f
                onInput?.invoke(payload.toByteArray(Charsets.US_ASCII))
                invalidate()
            } else {
                if (disarmNeeded) disarmSoftModifiers()
                scrollOffset = 0
                scrollRemainder = 0f
                onInput?.invoke(text.toByteArray(Charsets.UTF_8))
                invalidate()
            }
            return true
        }
        if (disarmNeeded) disarmSoftModifiers()
        return false
    }

    private fun arrowSequence(letter: Char, mod: Int, appCursor: Boolean): String =
        if (mod == 1) "\u001b${if (appCursor) 'O' else '['}$letter" else "\u001b[1;$mod$letter"

    private fun csiTilde(number: Int, mod: Int): String =
        if (mod == 1) "\u001b[${number}~" else "\u001b[${number};${mod}~"

    private fun functionKey(number: Int, letter: Char, mod: Int): String =
        if (mod == 1) "\u001bO$letter" else "\u001b[1;${mod}$letter"

    companion object {
        const val ACCESSORY_ESC = 1
        const val ACCESSORY_TAB = 2
        const val DIRECTION_UP = 0
        const val DIRECTION_DOWN = 1
        const val DIRECTION_RIGHT = 2
        const val DIRECTION_LEFT = 3
        private const val ACTION_COPY = 1001
        private const val ACTION_PASTE = 1002
        private const val ACTION_SELECT_ALL = 1003
        private const val ACTION_SHARE = 1004
    }
}

/**
 * Only plain ASCII is guaranteed to use the primary monospaced font whose advance defines
 * [cellWidth]. Shade/block glyphs such as ░ █ and box-drawing │ can come from a fallback font
 * with a different advance, so batching them shifts every following glyph to the right.
 */
internal fun isAsciiBatchCell(cell: Cell): Boolean =
    cell.width == 1 && cell.text.length == 1 && cell.text[0].code in 0x20..0x7E
