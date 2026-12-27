package com.moa.terminal.terminal

import android.content.Context
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.ViewConfiguration
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream

/**
 * Touch no longer has separate "resize mode" and "select mode" pads. It is inferred from tmux's
 * drawn pane borders: tap a pane to select it, drag a border to resize, drag anywhere else to
 * scroll. Mouse-aware alternate-screen apps (tmux with `mouse on`) receive xterm wheel reports.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TerminalGestureTest {
    private lateinit var context: Context
    private lateinit var view: TerminalView
    private lateinit var emulator: TerminalEmulator
    private val sent = ByteArrayOutputStream()
    private val downTime = SystemClock.uptimeMillis()
    private var eventTime = downTime

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        view = TerminalView(context)
        emulator = TerminalEmulator(80, 24)
        view.setEmulator(emulator)
        view.inputEnabled = true
        view.onInput = { bytes -> sent.write(bytes) }
    }

    private fun event(action: Int, x: Float, y: Float): MotionEvent {
        eventTime += 16
        val properties = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_FINGER })
        val coords = arrayOf(MotionEvent.PointerCoords().apply { this.x = x; this.y = y; pressure = 1f; size = 1f })
        return MotionEvent.obtain(downTime, eventTime, action, 1, properties, coords, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
    }

    private fun dispatch(action: Int, x: Float, y: Float): Boolean = view.onTouchEvent(event(action, x, y))

    private fun takeText(): String {
        val result = String(sent.toByteArray(), Charsets.US_ASCII)
        sent.reset()
        return result
    }

    private fun cw(): Float {
        val field = TerminalView::class.java.getDeclaredField("cellWidth")
        field.isAccessible = true
        return field.get(view) as Float
    }

    private fun ch(): Float {
        val field = TerminalView::class.java.getDeclaredField("cellHeight")
        field.isAccessible = true
        return field.get(view) as Float
    }

    private fun scrollOffset(): Int {
        val field = TerminalView::class.java.getDeclaredField("scrollOffset")
        field.isAccessible = true
        return field.get(view) as Int
    }

    /** Draw tmux's actual alternate-screen pane border, bottom window list and optional mouse modes. */
    private fun feedTmuxVerticalSplit(
        mouse: Boolean = false,
        cursorRow: Int = 3,
        cursorCol: Int = 5
    ) {
        val screen = StringBuilder("\u001b[?1049h\u001b[2J")
        for (row in 1..23) screen.append("\u001b[${row};41H│")
        screen.append("\u001b[24;1H\u001b[42m\u001b[30m[t] 0:zsh*  \"host.local\" 13:50 19-Dec-26\u001b[0m")
        if (mouse) screen.append("\u001b[?1000h\u001b[?1002h\u001b[?1006h")
        screen.append("\u001b[${cursorRow + 1};${cursorCol + 1}H")
        emulator.feed(screen.toString())
        sent.reset()
    }

    private fun tapCell(col: Int, row: Int) {
        val x = (col + 0.5f) * cw()
        val y = (row + 0.5f) * ch()
        dispatch(MotionEvent.ACTION_DOWN, x, y)
        dispatch(MotionEvent.ACTION_UP, x, y)
    }

    private fun drag(startX: Float, startY: Float, dx: Float, dy: Float, slop: Float = ViewConfiguration.get(context).scaledTouchSlop + 4f) {
        dispatch(MotionEvent.ACTION_DOWN, startX, startY)
        dispatch(MotionEvent.ACTION_MOVE, startX + dx.coerceAtLeast(0f) * 0f + slop, startY)
        dispatch(MotionEvent.ACTION_MOVE, startX + slop + dx, startY + dy)
        dispatch(MotionEvent.ACTION_UP, startX + slop + dx, startY + dy)
    }

    @Test
    fun tapInsideOtherPaneSelectsItEvenWithoutAStartCommandHint() {
        view.tmuxGesturesEnabled = false
        feedTmuxVerticalSplit()
        tapCell(10, 5)
        assertEquals("tap inside the active left pane shouldn't send tmux keys", "", takeText())
        tapCell(60, 5)
        assertEquals("\u0002\u001b[C", takeText())
    }

    @Test
    fun tappingFromTheRightPaneSelectsTheLeftPane() {
        feedTmuxVerticalSplit(cursorRow = 4, cursorCol = 60)
        tapCell(10, 4)
        assertEquals("\u0002\u001b[D", takeText())
    }

    @Test
    fun draggingAVerticalDividerResizesItRightAndLeft() {
        feedTmuxVerticalSplit()
        val x = (40 + 0.5f) * cw()
        val y = (5 + 0.5f) * ch()
        val threshold = 38f * context.resources.displayMetrics.density
        val step = (threshold * 2 + 4f).toFloat()
        drag(x, y, step, 0f)
        assertEquals("\u0002\u001b[1;5C".repeat(2), takeText())
        drag(x, y, -step, 0f)
        assertEquals("\u0002\u001b[1;5D".repeat(2), takeText())
        view.tmuxPrefixByte = 0x01
        drag(x, y, step, 0f)
        assertEquals("\u0001\u001b[1;5C".repeat(2), takeText())
    }

    @Test
    fun draggingAHorizontalDividerUsesUpDownResizeCommands() {
        view.tmuxGesturesEnabled = true
        emulator.feed("\u001b[?1049h\u001b[2J")
        for (col in 1..80) emulator.feed("\u001b[13;${col}H─")
        for (row in 1..12) emulator.feed("\u001b[${row};41H│")
        emulator.feed("\u001b[24;1H[t] 0:zsh*")
        val x = (10 + 0.5f) * cw()
        val y = (12 + 0.5f) * ch()
        val threshold = 38f * context.resources.displayMetrics.density
        val step = threshold * 2 + 4f
        drag(x, y, 0f, step)
        assertEquals("\u0002\u001b[1;5B".repeat(2), takeText())
    }

    @Test
    fun draggingOrdinaryAreaScrollsLocallyAndNeverSelectsOrResizesPanes() {
        for (i in 0 until 60) emulator.feed("history line $i\r\n")
        assertTrue(emulator.historySize() > 0)
        val startY = 3.5f * ch()
        drag(20f * cw(), startY, 0f, ch() * 3f)
        assertEquals("ordinary touch scroll must not emit tmux control bytes", "", takeText())
        assertTrue("dragging down should reveal older local scrollback", scrollOffset() > 0)
    }

    @Test
    fun tmuxWithMouseOnReceivesWheelUpReportsForDragDown() {
        feedTmuxVerticalSplit(mouse = true)
        val x = 20.5f * cw()
        val startY = 4.5f * ch()
        val slop = ViewConfiguration.get(context).scaledTouchSlop + 4f
        val finalY = startY + slop + ch() * 2f
        dispatch(MotionEvent.ACTION_DOWN, x, startY)
        dispatch(MotionEvent.ACTION_MOVE, x, startY + slop)
        dispatch(MotionEvent.ACTION_MOVE, x, finalY)
        dispatch(MotionEvent.ACTION_UP, x, finalY)
        val expectedRow = (finalY / ch()).toInt().coerceIn(0, 23) + 1
        assertEquals("\u001b[<64;21;${expectedRow}M".repeat(2), takeText())
    }

    @Test
    fun tmuxDragAwayFromBordersWithoutMouseReportingSendsNoArrows() {
        feedTmuxVerticalSplit(mouse = false)
        val x = 20.5f * cw()
        val y = 5.5f * ch()
        drag(x, y, 0f, ch() * 3f)
        assertEquals("a drag in pane text is scroll, not a pane selection command", "", takeText())
    }

    @Test
    fun tinyMovementBelowTouchSlopIsStillATap() {
        feedTmuxVerticalSplit()
        val x = 60.5f * cw()
        val y = 5.5f * ch()
        dispatch(MotionEvent.ACTION_DOWN, x, y)
        dispatch(MotionEvent.ACTION_MOVE, x + 1f, y + 1f)
        dispatch(MotionEvent.ACTION_UP, x + 1f, y + 1f)
        assertEquals("\u0002\u001b[C", takeText())
    }
}
