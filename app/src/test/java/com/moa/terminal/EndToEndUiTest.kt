package com.moa.terminal

import android.graphics.Bitmap
import android.graphics.Canvas
import android.content.ClipboardManager
import android.content.Context
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent as AndroidKeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewConfiguration
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.filter
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import com.moa.terminal.data.AppRepository
import com.moa.terminal.data.HostConfig
import com.moa.terminal.data.Snippet
import com.moa.terminal.data.SnippetItem
import com.moa.terminal.sftp.SftpClient
import com.moa.terminal.sftp.SftpSort
import com.moa.terminal.terminal.TerminalView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.util.UUID

/**
 * Full-stack UI flows: real Compose tree + real TerminalView + real JSch transport to the local
 * test double. Only AndroidKeyStore is unavailable under Robolectric, so hosts are seeded in
 * memory (their password is used directly by JSch; no disk persistence is exercised here).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ko-rKR-w1280dp-h800dp-land-xhdpi")
class EndToEndUiTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private lateinit var vm: MoaViewModel
    private val port = (System.getenv("MOA_TEST_PORT") ?: "26379").toInt()
    private val host = HostConfig(
        name = "127.0.0.1", address = "127.0.0.1", port = port,
        username = "moa", password = "moa-pass-123"
    )

    private fun serverAvailable(): Boolean = try {
        Socket().use { it.connect(InetSocketAddress("127.0.0.1", port), 350); true }
    } catch (_: Throwable) {
        false
    }

    @Before
    fun setUp() {
        assumeTrue("optional local SSH/SFTP test server is not running", serverAvailable())
        vm = (rule.activity.application as MoaApplication).workspaceViewModel
        rule.runOnUiThread {
            vm.hosts.clear()
            vm.hosts.add(host)
            vm.snippets.clear()
        }
        rule.waitForIdle()
    }

    private fun saveScreenshot(name: String) {
        rule.waitForIdle()
        val dir = System.getenv("MOA_SCREENSHOT_DIR") ?: return
        // Prefer Compose's own capture: it composites embedded AndroidViews (the terminal canvas)
        // in their real z-order, unlike Robolectric's software decor.draw() fallback.
        try {
            val bitmap = rule.onAllNodes(androidx.compose.ui.test.isRoot()).onFirst().captureToImage().asAndroidBitmap()
            File(dir).mkdirs()
            File(dir, "$name.png").outputStream().use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
            return
        } catch (_: Throwable) {
            // Fall through to decor capture below.
        }
        try {
            val decor = rule.activity.window.decorView
            if (decor.width <= 0 || decor.height <= 0) return
            val bitmap = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            rule.runOnUiThread { decor.draw(canvas) }
            File(dir).mkdirs()
            File(dir, "$name.png").outputStream().use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
        } catch (t: Throwable) {
            println("SCREENSHOT_FAILED $name: $t")
        }
    }

    private fun waitUntil(timeoutMs: Long = 20_000, condition: () -> Boolean): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            try {
                rule.waitForIdle()
            } catch (_: Throwable) {
                shadowOf(Looper.getMainLooper()).idle()
            }
            if (condition()) return true
            Thread.sleep(35)
        }
        return condition()
    }

    private fun terminalText(session: TerminalSession): String =
        session.emulator.snapshot().lines.joinToString("\n") { line ->
            buildString {
                for (cell in line.cells) {
                    when {
                        cell == null -> append(' ')
                        cell.width == 0 -> Unit
                        else -> append(cell.text)
                    }
                }
            }.trimEnd()
        }

    private fun clickNav(label: String) {
        rule.onAllNodesWithText(label).filter(hasClickAction()).onFirst().performClick()
        rule.waitForIdle()
    }

    private fun scrollFileListTo(name: String) {
        rule.onNodeWithTag("sftp-file-list").performScrollToNode(hasText(name))
        rule.waitForIdle()
    }

    private fun findTerminalViews(root: View): List<TerminalView> {
        val result = ArrayList<TerminalView>()
        fun walk(v: View) {
            if (v is TerminalView) result.add(v)
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(root)
        return result
    }

    @Test
    fun snippetLaunchesTwoTabsKoreanImeWorksAndExitAutoCloses() {
        rule.runOnUiThread {
            val first = Snippet(
                name = "로컬 테스트",
                items = listOf(
                    SnippetItem(host.id, "로그인 셸", "moa-first-probe"),
                    SnippetItem(host.id, "두 번째 셸", "moa-start-probe")
                )
            )
            vm.snippets.add(first)
        }
        rule.waitForIdle()
        rule.onNodeWithText("로컬 테스트").assertIsDisplayed()
        rule.onNodeWithText("터미널 2개 · 탭 2개 열기").assertIsDisplayed()
        saveScreenshot("07-snippets-filled")

        rule.onNodeWithText("로컬 테스트").performClick()
        assertTrue("two tabs were not opened", waitUntil { vm.tabs.size == 2 })
        assertTrue("tabs did not connect: ${vm.tabs.map { it.state to it.errorMessage }}",
            waitUntil(25_000) { vm.tabs.size == 2 && vm.tabs.all { it.state == TabConnectionState.CONNECTED } })
        val first = vm.tabs[0]
        val second = vm.tabs[1]
        assertEquals("로그인 셸", first.title)
        assertEquals("두 번째 셸", second.title)
        assertEquals(first.id, vm.activeTabId)
        assertTrue("first shell prompt missing:\n${terminalText(first)}", waitUntil { terminalText(first).contains("moa-test$") })
        assertTrue("FIRST tab did not execute its start command:\n${terminalText(first)}",
            waitUntil { terminalText(first).contains("OUT:moa-first-probe") })
        // "OUT:" is produced only after the server received a complete command line. Matching
        // merely the echoed letters would not prove that the snippet command actually ran.
        assertTrue("second tab did not execute its start command:\n${terminalText(second)}",
            waitUntil { terminalText(second).contains("OUT:moa-start-probe") && terminalText(second).contains("moa-test$") })

        rule.onNodeWithText("로그인 셸").assertIsDisplayed()
        rule.onNodeWithText("두 번째 셸").assertIsDisplayed()
        // All tabs are expanded beside TMUX in the bottom action bar. There is no "탭 N" button
        // and no second tab-manager dialog. A tab chip has NO close button at all: closing is the
        // deliberate long-press drag to the centered trash target.
        assertEquals(0, rule.onAllNodesWithContentDescription("로그인 셸 탭 닫기").fetchSemanticsNodes().size)
        assertEquals(0, rule.onAllNodesWithContentDescription("두 번째 셸 탭 닫기").fetchSemanticsNodes().size)
        assertEquals(0, rule.onAllNodesWithText("탭 2").fetchSemanticsNodes().size)
        assertEquals(0, rule.onAllNodesWithText("탭 설정").fetchSemanticsNodes().size)

        val views = findTerminalViews(rule.activity.window.decorView)
        assertEquals("exactly one terminal surface should be attached for the active tab", 1, views.size)
        val terminalView = views.first()
        assertTrue(terminalView.inputEnabled)
        assertTrue("connected TerminalView must own focus for hardware keyboard input", terminalView.isFocused)

        // Hardware-key path on the real focused view: two letters and Enter must echo remotely.
        // This is separate from the InputConnection (soft IME) path exercised below.
        rule.runOnUiThread {
            for (code in listOf(android.view.KeyEvent.KEYCODE_H, android.view.KeyEvent.KEYCODE_I, android.view.KeyEvent.KEYCODE_ENTER)) {
                val now = SystemClock.uptimeMillis()
                val down = android.view.KeyEvent(now, now, android.view.KeyEvent.ACTION_DOWN, code, 0, 0)
                val up = android.view.KeyEvent(now, now, android.view.KeyEvent.ACTION_UP, code, 0, 0)
                assertTrue("focused terminal did not consume hardware key $code", terminalView.dispatchKeyEvent(down))
                terminalView.dispatchKeyEvent(up)
            }
        }
        assertTrue("hardware keyboard letters did not reach the remote shell:\n${terminalText(first)}",
            waitUntil { terminalText(first).lines().any { it.trim() == "OUT:hi" } })

        // Type Hangul through the real InputConnection in the same finalize pattern a soft IME uses.
        val ic: InputConnection = rule.runOnUiThread { terminalView.onCreateInputConnection(EditorInfo())!! }
        for (ch in "한글 테스트\r") {
            rule.runOnUiThread {
                if (ch.code in 0xAC00..0xD7A3) {
                    ic.setComposingText(ch.toString(), 1)
                }
                ic.commitText(ch.toString(), 1)
            }
            Thread.sleep(12)
        }
        assertTrue("Korean typed through IME did not round-trip:\n${terminalText(first)}",
            waitUntil { terminalText(first).lines().any { it.trim() == "OUT:한글 테스트" } })
        assertTrue("Korean syllables should be rendered as composed glyphs", terminalText(first).contains("한글 테스트"))
        saveScreenshot("08-terminal-korean-and-tabs")

        // Soft Ctrl latch via the bottom accessory row: visible, one-shot, and clears itself.
        rule.onNodeWithText("Ctrl").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("1회성: Ctrl · 다음 키에만 적용").assertIsDisplayed()
        rule.runOnUiThread { ic.commitText("c", 1) }
        assertTrue("Ctrl+C from one-shot latch was not delivered", waitUntil { terminalText(first).contains("^C") })
        assertTrue("Ctrl latch did not clear after use", waitUntil { rule.onAllNodesWithText("1회성: Ctrl · 다음 키에만 적용").fetchSemanticsNodes().isEmpty() })

        // Switch tabs using the always-visible inline list.
        rule.onNodeWithText("두 번째 셸").performClick()
        assertTrue(waitUntil { vm.activeTabId == second.id })
        assertTrue(waitUntil { terminalText(second).contains("moa-test$") })
        saveScreenshot("09-second-tab-active")

        // Long-press a tab and drag it over the neighboring chip to reorder live sessions.
        val secondCenter = rule.onNodeWithText("두 번째 셸").fetchSemanticsNode().boundsInRoot.center
        val firstCenter = rule.onNodeWithText("로그인 셸").fetchSemanticsNode().boundsInRoot.center
        rule.onNodeWithText("두 번째 셸").performTouchInput {
            down(center)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 250)
            moveTo(center + (firstCenter - secondCenter))
            advanceEventTime(120)
            up()
        }
        assertTrue("long-press drag did not reorder tabs: ${vm.tabs.map { it.title }}",
            waitUntil { vm.tabs.map { it.title } == listOf("두 번째 셸", "로그인 셸") })
        Thread.sleep(350)
        rule.waitForIdle()
        saveScreenshot("09b-terminal-tab-reordered")
        val reorderedSecondX = rule.onNodeWithText("두 번째 셸").fetchSemanticsNode().boundsInRoot.center.x
        val reorderedFirstX = rule.onNodeWithText("로그인 셸").fetchSemanticsNode().boundsInRoot.center.x
        assertTrue("the moved tab should now be drawn left of the other tab (second=$reorderedSecondX, first=$reorderedFirstX, order=${vm.tabs.map { it.title }})", reorderedSecondX < reorderedFirstX)

        // Long-press and drag a tab into the trash target in the middle of the terminal.
        // The root center is inside the target's generous hit area (also with the nav rail).
        val rootCenter = rule.onAllNodes(androidx.compose.ui.test.isRoot()).onFirst().fetchSemanticsNode().boundsInRoot.center
        val victimCenter = rule.onNodeWithText("로그인 셸").fetchSemanticsNode().boundsInRoot.center
        rule.onNodeWithText("로그인 셸").performTouchInput {
            down(center)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 250)
            moveTo(center + (rootCenter - victimCenter))
            advanceEventTime(120)
            up()
        }
        assertTrue("dragging a tab onto the trash target did not close it", waitUntil { vm.tabs.size == 1 })
        assertEquals(second.id, vm.activeTabId)
        assertEquals(0, rule.onAllNodesWithText("탭 설정").fetchSemanticsNodes().size)
        rule.waitForIdle()

        // exit on the remote shell must close the channel and automatically remove the last tab.
        rule.runOnUiThread { second.connection?.send("exit\r") }
        assertTrue("exit did not auto-close the tab", waitUntil(15_000) { vm.tabs.isEmpty() })
        assertTrue(waitUntil { vm.destination == MainDestination.SNIPPETS })
        rule.waitForIdle()
        rule.onNodeWithText("로컬 테스트").assertIsDisplayed()
    }

    @Test
    fun abnormalShellDisconnectKeepsTheTabAndOffersRetry() {
        rule.runOnUiThread {
            vm.snippets.add(
                Snippet(
                    name = "연결 끊김 확인",
                    items = listOf(SnippetItem(host.id, "유지될 탭", "drop-no-status"))
                )
            )
        }
        rule.waitForIdle()
        rule.onNodeWithText("연결 끊김 확인").performClick()
        assertTrue("abnormal EOF should keep the tab in ERROR state",
            waitUntil(25_000) { vm.tabs.size == 1 && vm.tabs[0].state == TabConnectionState.ERROR })
        val tab = vm.tabs.first()
        assertTrue("error should explain the unexpected disconnect: ${tab.errorMessage}",
            tab.errorMessage?.contains("예기치 않게") == true)
        rule.waitForIdle()
        rule.onNodeWithText("유지될 탭").assertIsDisplayed()
        rule.onNodeWithText("다시 시도").assertIsDisplayed()
        assertTrue("unexpected EOF must not auto-close the session", vm.tabs.any { it.id == tab.id })
        rule.runOnUiThread { vm.closeAllTabs() }
        assertTrue(waitUntil { vm.tabs.isEmpty() })
    }

    @Test
    fun tmuxTouchSheetPadCopyPaletteSendExpectedKeysWithoutCtrl() {
        val logPath = System.getenv("MOA_TEST_LOG")
        assumeTrue("MOA_TEST_LOG is needed for tmux byte verification", !logPath.isNullOrBlank())
        rule.runOnUiThread {
            vm.snippets.add(Snippet(name = "tmux 터치 테스트", items = listOf(SnippetItem(host.id, "tmux 작업", "tmux-demo"))))
        }
        rule.waitForIdle()
        rule.onNodeWithText("tmux 터치 테스트").performClick()
        assertTrue(waitUntil(25_000) { vm.tabs.size == 1 && vm.tabs[0].state == TabConnectionState.CONNECTED && terminalText(vm.tabs[0]).contains("TMUX_DEMO_READY") })
        val session = vm.tabs[0]
        assertTrue("tmux gestures should auto-arm for a tmux start command", session.tmuxGesturesEnabled)
        rule.waitForIdle()
        val density = rule.activity.resources.displayMetrics.density
        // Bottom controls are in ONE Esc/Ctrl row: icon-only TMUX at the left of Esc and the
        // fixed -/+ text-size icons plus icon-only keyboard at the far right.
        rule.onNodeWithContentDescription("TMUX 메뉴").assertIsDisplayed()
        rule.onNodeWithContentDescription("키보드").assertIsDisplayed()
        rule.onNodeWithContentDescription("글자 크기 줄이기").assertIsDisplayed()
        rule.onNodeWithContentDescription("글자 크기 키우기").assertIsDisplayed()
        val escBounds = rule.onNodeWithText("Esc").fetchSemanticsNode().boundsInRoot
        val tmuxBounds = rule.onNodeWithContentDescription("TMUX 메뉴").fetchSemanticsNode().boundsInRoot
        val minusBounds = rule.onNodeWithContentDescription("글자 크기 줄이기").fetchSemanticsNode().boundsInRoot
        val plusBounds = rule.onNodeWithContentDescription("글자 크기 키우기").fetchSemanticsNode().boundsInRoot
        val keyboardBounds = rule.onNodeWithContentDescription("키보드").fetchSemanticsNode().boundsInRoot
        assertTrue("TMUX icon must sit left of Esc", tmuxBounds.right <= escBounds.left + 1f)
        assertTrue("text size controls must be side by side", minusBounds.right <= plusBounds.left + 1f)
        assertTrue("plus icon must sit left of the keyboard icon", plusBounds.right <= keyboardBounds.left + 1f)
        assertTrue("keyboard icon must be at the far right of the key row",
            keyboardBounds.right >= rule.onNodeWithText("⌫").fetchSemanticsNode().boundsInRoot.right &&
                keyboardBounds.right >= escBounds.right)
        assertTrue("touch targets must stay at least 44dp wide",
            minOf(tmuxBounds.width, minusBounds.width, plusBounds.width, keyboardBounds.width) >= 44f * density)
        assertEquals(0, rule.onAllNodesWithText("메뉴").fetchSemanticsNodes().size)
        assertEquals(0, rule.onAllNodesWithText("제스처 ON").fetchSemanticsNodes().size)
        assertEquals(0, rule.onAllNodesWithText("키보드 숨기기").fetchSemanticsNodes().size)
        val originalFontSize = vm.settings.fontSizeSp
        rule.onNodeWithContentDescription("글자 크기 키우기").performClick()
        assertTrue(waitUntil { vm.settings.fontSizeSp == originalFontSize + 1 })
        rule.onNodeWithContentDescription("글자 크기 줄이기").performClick()
        assertTrue(waitUntil { vm.settings.fontSizeSp == originalFontSize })
        // Character count (not byte count): the server log also contains UTF-8 Korean text.
        val terminalView = findTerminalViews(rule.activity.window.decorView).first()

        // Give the real emulator an actual tmux-looking alternate screen: one vertical pane
        // border, the exact bottom window-list format, and the cursor in the left pane.
        rule.runOnUiThread {
            val cols = session.emulator.cols
            val rows = session.emulator.rows
            val center = cols / 2
            val frame = StringBuilder("\u001b[?1049h\u001b[2J")
            for (row in 1 until rows) frame.append("\u001b[${row};${center + 1}H│")
            frame.append("\u001b[${rows};1H\u001b[42m\u001b[30m[t] 0:zsh*  \"host.local\" 13:50 19-Dec-26\u001b[0m")
            frame.append("\u001b[4;4H")
            session.emulator.feed(frame.toString())
        }
        rule.waitForIdle()
        val cols = session.emulator.cols
        val rows = session.emulator.rows
        val cellW = terminalView.width.toFloat() / cols
        val cellH = terminalView.height.toFloat() / rows
        val centerCol = cols / 2
        val slop = ViewConfiguration.get(rule.activity).scaledTouchSlop.toFloat()
        val dragStep = 38f * density * 3f + 4f
        fun sendTouch(action: Int, x: Float, y: Float) {
            val now = SystemClock.uptimeMillis()
            val props = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_FINGER })
            val coords = arrayOf(MotionEvent.PointerCoords().apply { this.x = x; this.y = y; pressure = 1f; size = 1f })
            val ev = MotionEvent.obtain(now - 300, now, action, 1, props, coords, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
            terminalView.onTouchEvent(ev)
            ev.recycle()
        }
        fun logHex(): String = Regex("\"hex\":\\s*\"([0-9a-f]+)\"").findAll(File(logPath).readText(Charsets.UTF_8))
            .joinToString("") { it.groupValues[1] }

        // Physical Ctrl+B must still act as tmux prefix even when the keyboard reports only the
        // LEFT modifier flag (the case that broke external-keyboard Ctrl shortcuts).
        val keyboardBase = File(logPath).readText(Charsets.UTF_8).length
        rule.runOnUiThread {
            terminalView.handleImeKeyEvent(
                AndroidKeyEvent(0, 0, AndroidKeyEvent.ACTION_DOWN, AndroidKeyEvent.KEYCODE_B, 0, AndroidKeyEvent.META_CTRL_LEFT_ON)
            )
        }
        assertTrue("hardware Ctrl+B must reach tmux as the 0x02 prefix", waitUntil {
            File(logPath).readText(Charsets.UTF_8).substring(keyboardBase).contains("\"hex\": \"02\"")
        })
        val baselineLogLength = File(logPath).readText(Charsets.UTF_8).length

        // A tap in another pane selects it without Ctrl (prefix + Right arrow).
        val rightX = (centerCol + 1 + (cols - centerCol - 1) * 0.55f) * cellW
        val rightY = 4.5f * cellH
        sendTouch(MotionEvent.ACTION_DOWN, rightX, rightY)
        sendTouch(MotionEvent.ACTION_UP, rightX, rightY)
        assertTrue("tapping the right pane did not emit tmux select-pane", waitUntil {
            logHex().contains("021b5b43")
        })

        // Dragging the drawn pane border right resizes the active pane: prefix + Ctrl+Right.
        val borderX = (centerCol + 0.5f) * cellW
        val borderY = 5.5f * cellH
        sendTouch(MotionEvent.ACTION_DOWN, borderX, borderY)
        sendTouch(MotionEvent.ACTION_MOVE, borderX + slop + 5f, borderY)
        sendTouch(MotionEvent.ACTION_MOVE, borderX + slop + 5f + dragStep, borderY)
        sendTouch(MotionEvent.ACTION_UP, borderX + slop + 5f + dragStep, borderY)
        assertTrue("divider drag did not emit tmux resize keys", waitUntil {
            val appended = File(logPath).readText(Charsets.UTF_8).substring(baselineLogLength)
            Regex("\"hex\":\\s*\"([0-9a-f]+)\"").findAll(appended).joinToString("") { it.groupValues[1] }.contains("021b5b313b3543".repeat(3))
        })

        // A drag in the middle of a pane is scrolling, never pane selection/resize.
        val beforeScrollDrag = File(logPath).readText(Charsets.UTF_8)
        rule.runOnUiThread {
            // no tmux mouse mode in this demo frame: local alternate-screen scrollback is empty,
            // but the gesture must still not leak a single prefix/arrow byte.
            sendTouch(MotionEvent.ACTION_DOWN, 4.5f * cellW, 6.5f * cellH)
            sendTouch(MotionEvent.ACTION_MOVE, 4.5f * cellW + slop + 5f, 6.5f * cellH)
            sendTouch(MotionEvent.ACTION_MOVE, 4.5f * cellW + slop + 5f, 6.5f * cellH + dragStep)
            sendTouch(MotionEvent.ACTION_UP, 4.5f * cellW + slop + 5f, 6.5f * cellH + dragStep)
        }
        Thread.sleep(250)
        assertEquals("a pane-interior drag must not send tmux commands", beforeScrollDrag,
            File(logPath).readText(Charsets.UTF_8))

        rule.onNodeWithContentDescription("TMUX 메뉴").performClick()
        assertTrue(waitUntil { rule.onAllNodesWithText("터치로 제어하기").fetchSemanticsNodes().isNotEmpty() })
        assertEquals(0, rule.onAllNodesWithText("터미널 화면에서 한 손가락으로 드래그").fetchSemanticsNodes().size)
        assertEquals(0, rule.onAllNodesWithText("한 손가락 드래그 패드").fetchSemanticsNodes().size)
        assertEquals(0, rule.onAllNodesWithText("크기 조절").fetchSemanticsNodes().size)
        rule.onNodeWithText("좌우로 분할").performClick()
        assertTrue("tmux sheet did not dismiss after action", waitUntil { rule.onAllNodesWithText("터치로 제어하기").fetchSemanticsNodes().isEmpty() })
        rule.waitForIdle()

        // kill-pane is handed straight to tmux: no second app confirmation and no auto-answered y.
        rule.onNodeWithContentDescription("TMUX 메뉴").performClick()
        assertTrue(waitUntil { rule.onAllNodesWithText("터치로 제어하기").fetchSemanticsNodes().isNotEmpty() })
        rule.onNodeWithText("팬 닫기").performScrollTo().performClick()
        assertTrue("kill-pane should dismiss the sheet without an app confirmation", waitUntil {
            rule.onAllNodesWithText("터치로 제어하기").fetchSemanticsNodes().isEmpty()
        })
        assertEquals(0, rule.onAllNodesWithText("정말 닫을까요?", substring = true).fetchSemanticsNodes().size)
        rule.waitForIdle()
        var killHex = ""
        assertTrue("tmux should receive only prefix+x", waitUntil(5_000) {
            Thread.sleep(50)
            val appendedNow = File(logPath).readText(Charsets.UTF_8).substring(baselineLogLength)
            killHex = Regex("\"hex\":\\s*\"([0-9a-f]+)\"").findAll(appendedNow).joinToString("") { it.groupValues[1] }
            killHex.contains("0278")
        })
        assertFalse("the app must not auto-confirm tmux's own prompt", killHex.contains("027879"))

        // Copy mode: opened from the menu, then controlled entirely with the touch palette.
        rule.onNodeWithContentDescription("TMUX 메뉴").performClick()
        assertTrue(waitUntil { rule.onAllNodesWithText("터치로 제어하기").fetchSemanticsNodes().isNotEmpty() })
        rule.onNodeWithText("복사 모드").performScrollTo().performClick()
        assertTrue("copy palette did not appear", waitUntil { session.copyMode && rule.onAllNodesWithText("모드 종료(q)").fetchSemanticsNodes().isNotEmpty() })
        rule.onNodeWithText("선택 시작/해제").assertIsDisplayed()
        rule.onNodeWithText("커서 이동").assertIsDisplayed()
        saveScreenshot("10-tmux-copy-palette")
        rule.onNodeWithText("복사 후 종료").performClick()
        assertTrue("copy palette should close after copying", waitUntil { !session.copyMode })

        // Decode everything sent after the remote entered tmux demo mode.
        Thread.sleep(250)
        val appended = File(logPath).readText(Charsets.UTF_8).substring(baselineLogLength)
        val hex = Regex("\"hex\":\\s*\"([0-9a-f]+)\"").findAll(appended).joinToString("") { it.groupValues[1] }
        assertTrue("split-right prefix+% missing in $hex", hex.contains("0225"))
        assertTrue("tap select prefix+Right missing in $hex", hex.contains("021b5b43"))
        assertTrue("divider drag resize prefix+Ctrl+Right missing in $hex", hex.contains("021b5b313b3543"))
        assertTrue("copy-mode prefix+[ missing in $hex", hex.contains("025b"))
        assertTrue("copy confirm CR missing in $hex", hex.contains("0d"))
        assertFalse("no Ctrl+V byte should ever be sent as tmux input", hex.contains("16"))

        rule.runOnUiThread { vm.closeAllTabs() }
        assertTrue(waitUntil { vm.tabs.isEmpty() })
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun sftpEditorSaveMarkdownPreviewAndImageTouchFlow() {
        val repository = AppRepository(ApplicationProvider.getApplicationContext())
        val seed = SftpClient(host, repository)
        val original = "# UI 편집 테스트\n\n처음 내용입니다.\n"
        seed.connect()
        // A failed earlier run may have left the Save As target behind; start from a clean fixture.
        if (seed.exists("/ui-edit.md")) seed.deleteRecursive("/ui-edit.md")
        if (seed.exists("/ui-copy.md")) seed.deleteRecursive("/ui-copy.md")
        seed.saveText("/ui-edit.md", original)
        seed.close()

        // + can add both kinds of workspace tabs: a direct interactive terminal for a host,
        // and an independent SFTP browser tab.
        rule.onNodeWithContentDescription("탭 추가").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("add-tab-host-${host.id}").performClick()
        assertTrue("+ did not add a direct terminal tab", waitUntil(25_000) {
            vm.tabs.size == 1 && vm.tabs[0].state == TabConnectionState.CONNECTED
        })
        val directTerminal = vm.tabs[0]
        assertEquals(directTerminal.id, vm.activeTabId)
        assertEquals(MainDestination.TERMINAL, vm.destination)
        assertTrue(waitUntil { terminalText(directTerminal).contains("moa-test$") })
        rule.onNodeWithText(directTerminal.title).assertIsDisplayed()
        rule.onNodeWithContentDescription("탭 추가").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("add-tab-sftp-host-${host.id}").performClick()
        assertTrue("+ did not add an SFTP tab", waitUntil(25_000) {
            vm.sftpTabs.size == 1 && vm.activeWorkspaceTab is com.moa.terminal.SftpTab
        })
        rule.onNodeWithTag("workspace-tab-${vm.sftpTabs.first().id}").assertIsDisplayed()
        assertTrue("SFTP did not connect: ${vm.sftp.error}", waitUntil(25_000) { vm.sftp.connected && vm.sftp.entries.isNotEmpty() })
        assertTrue(waitUntil { rule.onAllNodesWithText("ui-edit.md").fetchSemanticsNodes().isNotEmpty() })
        rule.onNodeWithText("archive.bin").assertIsDisplayed()
        rule.onNodeWithText("images").assertIsDisplayed()
        assertEquals("host picker label should be removed", 0,
            rule.onAllNodesWithText("연결 호스트").fetchSemanticsNodes().size)
        val sftpDensity = rule.activity.resources.displayMetrics.density
        val selectorHeight = rule.onNodeWithTag("sftp-host-selector").fetchSemanticsNode().boundsInRoot.height / sftpDensity
        val sftpTitleHeight = rule.onNodeWithTag("sftp-title").fetchSemanticsNode().boundsInRoot.height / sftpDensity
        val rowHeight = rule.onNodeWithTag("sftp-row-archive.bin").fetchSemanticsNode().boundsInRoot.height / sftpDensity
        assertTrue("host selector should be a compact single-line control, was ${selectorHeight}dp", selectorHeight <= 38f)
        assertTrue("SFTP title should match the compact header, was ${sftpTitleHeight}dp", sftpTitleHeight <= 26f)
        assertTrue("file rows should be denser than the old 58dp layout, was ${rowHeight}dp", rowHeight <= 48f)
        // SFTP starts with newest-modified first and exposes a real sort-method button.
        assertEquals(SftpSort.MODIFIED_NEWEST, vm.sftp.sortMode)
        rule.onNodeWithTag("sftp-sort-button").assertIsDisplayed()
        rule.onNodeWithTag("sftp-sort-button").performClick()
        rule.onNodeWithText("이름 A→Z").performClick()
        assertTrue(waitUntil { vm.sftp.sortMode == SftpSort.NAME_ASC })
        val listedNames = vm.sftp.entries.filterNot { it.isDir }.map { it.name }
        assertEquals(listedNames.sorted(), listedNames)
        rule.onNodeWithTag("sftp-sort-button").performClick()
        rule.onNodeWithText("최근 수정순").performClick()
        assertTrue(waitUntil { vm.sftp.sortMode == SftpSort.MODIFIED_NEWEST })
        rule.waitForIdle()
        saveScreenshot("11-sftp-browser")

        // Markdown edit -> save -> preview.
        rule.onAllNodesWithText("SFTP").onFirst().assertIsDisplayed()
        assertEquals("the old SFTP subtitle strip should be removed", 0,
            rule.onAllNodesWithText("Mac의 파일을 탐색·편집·미리보기").fetchSemanticsNodes().size)
        rule.onNodeWithContentDescription("파일 업로드").assertIsDisplayed()
        scrollFileListTo("ui-edit.md")
        rule.onNodeWithContentDescription("ui-edit.md 작업 메뉴").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("다운로드").assertIsDisplayed()
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        rule.waitForIdle()
        rule.onNodeWithText("ui-edit.md").performClick()
        assertTrue("editor overlay did not open: ${vm.sftp.error}", waitUntil { vm.editor != null && vm.overlay is Overlay.Editor })
        rule.waitForIdle()
        rule.onNodeWithText("ui-edit.md").assertIsDisplayed()
        saveScreenshot("12-editor-markdown-source")
        val longParagraph = "가로로 매우 긴 줄은 화면 너비에서 여러 번 접혀도 논리 줄 번호는 한 번만 붙어야 합니다. ".repeat(8)
        val updated = "# UI 편집 테스트\n\n$longParagraph\n\n- [x] 저장 완료\n- [ ] 미리보기\n\n| 항목 | 값 |\n| --- | --- |\n| 한글 | ✅ |\n\n```python\nprint('안녕')\n```\n"
        rule.runOnUiThread {
            vm.editor!!.onValueChange(TextFieldValue(updated, TextRange(updated.length)))
        }
        rule.waitForIdle()
        saveScreenshot("12a-editor-wrapped-line-numbers")
        rule.onAllNodesWithText("저장").filter(hasClickAction()).onFirst().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("어떻게 저장할까요?").assertIsDisplayed()
        rule.onNodeWithTag("editor-overwrite").performClick()
        assertTrue("save did not finish: ${vm.editor?.error}", waitUntil(15_000) { vm.editor != null && !vm.editor!!.dirty && !vm.editor!!.saving })
        val verify = SftpClient(host, repository)
        verify.connect()
        assertEquals(updated, verify.readText("/ui-edit.md"))
        verify.close()

        // Save As starts from the Save button's explicit choice, keeps the original document,
        // and makes the editor follow the newly created document.
        val copiedText = updated + "복사본입니다.\n"
        rule.runOnUiThread {
            vm.editor!!.onValueChange(TextFieldValue(copiedText, TextRange(copiedText.length)))
        }
        rule.waitForIdle()
        rule.onNodeWithTag("editor-save-button").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("editor-save-as").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("새 이름으로 저장").assertIsDisplayed()
        rule.onNodeWithTag("editor-save-as-name").performTextReplacement("ui-copy.md")
        rule.onNodeWithTag("editor-save-as-confirm").performClick()
        assertTrue("Save As did not switch to the new file: ${vm.editor?.name}/${vm.editor?.error}",
            waitUntil(15_000) { vm.editor?.name == "ui-copy.md" && !vm.editor!!.dirty && !vm.editor!!.saving })
        val verifyCopy = SftpClient(host, repository)
        verifyCopy.connect()
        assertEquals("Save As must leave the original untouched", updated, verifyCopy.readText("/ui-edit.md"))
        assertEquals(copiedText, verifyCopy.readText("/ui-copy.md"))
        verifyCopy.close()

        rule.onNodeWithText("미리보기").performClick()
        assertTrue("Markdown preview did not activate", waitUntil { vm.editor?.preview == true })
        rule.waitForIdle()
        rule.onNodeWithText("편집").assertIsDisplayed()
        saveScreenshot("13-editor-markdown-preview")
        rule.onNodeWithText("편집").performClick()
        assertTrue(waitUntil { vm.editor?.preview == false })
        rule.waitForIdle()
        rule.onNodeWithContentDescription("편집기 닫기").performClick()
        assertTrue("editor did not close", waitUntil { vm.overlay == null })
        rule.waitForIdle()
        // Let the save confirmation snackbar leave so it cannot cover a bottom list row.
        waitUntil(9_000) { rule.onAllNodesWithText("파일을 저장했습니다", substring = true).fetchSemanticsNodes().isEmpty() }

        // The old Python helper strip and its focusable chips are gone. Code files still get
        // automatic indentation from the text field itself, and the gutter is present.
        scrollFileListTo("script.py")
        // Use the semantics click here: in this paused virtual-clock test the save snackbar can
        // remain over the bottom row indefinitely, whereas on a device it dismisses after seconds.
        rule.onNodeWithText("script.py").performSemanticsAction(SemanticsActions.OnClick)
        assertTrue(waitUntil { vm.overlay is Overlay.Editor && vm.editor?.name == "script.py" })
        rule.waitForIdle()
        assertEquals(0, rule.onAllNodesWithText("PYTHON").fetchSemanticsNodes().size)
        assertEquals(0, rule.onAllNodesWithText("Tab 4칸").fetchSemanticsNodes().size)
        assertEquals(0, rule.onAllNodesWithText("내어쓰기").fetchSemanticsNodes().size)
        assertEquals(0, rule.onAllNodesWithText("줄 맞춤: Enter", substring = true).fetchSemanticsNodes().size)
        rule.onNodeWithTag("editor-line-numbers").assertIsDisplayed()
        rule.onNodeWithTag("editor-text-field").assertIsDisplayed()
        saveScreenshot("12b-editor-code-line-numbers")

        // Exercise the real Compose text field with hardware key events. The old helper chips
        // stole Up; now Up stays in the editor, Shift+arrows select, and Ctrl shortcuts edit the
        // focused buffer through the same clipboard as Android.
        val codeEditor = vm.editor!!
        val originalCode = codeEditor.value.text
        val context = ApplicationProvider.getApplicationContext<Context>()
        val androidClipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        androidClipboard.clearPrimaryClip()
        rule.onNodeWithTag("editor-text-field").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("editor-text-field").assertIsFocused()

        val returnStart = originalCode.indexOf("return f")
        val returnColumn = 6
        val beforeUp = returnStart + returnColumn
        rule.runOnUiThread {
            codeEditor.onValueChange(TextFieldValue(originalCode, TextRange(beforeUp)))
        }
        rule.waitForIdle()
        rule.onNodeWithTag("editor-text-field").performKeyInput { pressKey(Key.DirectionUp) }
        rule.waitForIdle()
        assertTrue("Up should move to the previous line, not leave the editor", codeEditor.value.selection.end < beforeUp)
        rule.onNodeWithTag("editor-text-field").assertIsFocused()

        rule.runOnUiThread {
            codeEditor.onValueChange(TextFieldValue(originalCode, TextRange(0)))
        }
        rule.waitForIdle()
        rule.onNodeWithTag("editor-text-field").performKeyInput {
            keyDown(Key.ShiftLeft)
            pressKey(Key.DirectionRight)
            pressKey(Key.DirectionRight)
            keyUp(Key.ShiftLeft)
        }
        rule.waitForIdle()
        assertEquals(TextRange(0, 2), codeEditor.value.selection)
        assertEquals("# ", codeEditor.selectedText)

        rule.onNodeWithTag("editor-text-field").performKeyInput {
            keyDown(Key.CtrlLeft)
            pressKey(Key.C)
            keyUp(Key.CtrlLeft)
        }
        rule.waitForIdle()
        assertEquals("# ", androidClipboard.primaryClip?.getItemAt(0)?.text?.toString())
        rule.onNodeWithTag("editor-text-field").performKeyInput {
            keyDown(Key.CtrlLeft)
            pressKey(Key.X)
            keyUp(Key.CtrlLeft)
        }
        rule.waitForIdle()
        assertEquals(originalCode.removePrefix("# "), codeEditor.value.text)
        assertEquals(TextRange(0), codeEditor.value.selection)
        rule.onNodeWithTag("editor-text-field").performKeyInput {
            keyDown(Key.CtrlLeft)
            pressKey(Key.V)
            keyUp(Key.CtrlLeft)
        }
        rule.waitForIdle()
        assertEquals("Ctrl+V should restore the cut selection", originalCode, codeEditor.value.text)
        assertEquals(TextRange(2), codeEditor.value.selection)
        rule.onNodeWithTag("editor-text-field").performKeyInput {
            keyDown(Key.CtrlLeft)
            pressKey(Key.Z)
            keyUp(Key.CtrlLeft)
        }
        rule.waitForIdle()
        assertEquals(originalCode.removePrefix("# "), codeEditor.value.text)
        rule.onNodeWithTag("editor-text-field").performKeyInput {
            keyDown(Key.CtrlLeft)
            pressKey(Key.Y)
            keyUp(Key.CtrlLeft)
        }
        rule.waitForIdle()
        assertEquals("Ctrl+Y should redo the cut", originalCode, codeEditor.value.text)

        // Samsung external keyboards may set only META_CTRL_LEFT_ON (without the aggregate
        // META_CTRL_ON bit). Exercise the Activity's native-KeyEvent path with exactly that flag,
        // ensuring the IME never receives Ctrl+C as a literal "c".
        rule.runOnUiThread {
            codeEditor.onValueChange(TextFieldValue(originalCode, TextRange(0, 2)))
        }
        rule.waitForIdle()
        androidClipboard.clearPrimaryClip()
        fun dispatchHardwareCtrl(keyCode: Int) {
            rule.runOnUiThread {
                val now = SystemClock.uptimeMillis()
                val down = AndroidKeyEvent(now, now, AndroidKeyEvent.ACTION_DOWN, keyCode, 0, AndroidKeyEvent.META_CTRL_LEFT_ON)
                val up = AndroidKeyEvent(now, now + 1, AndroidKeyEvent.ACTION_UP, keyCode, 0, AndroidKeyEvent.META_CTRL_LEFT_ON)
                assertTrue("Activity did not consume hardware Ctrl+$keyCode", rule.activity.dispatchKeyEvent(down))
                rule.activity.dispatchKeyEvent(up)
            }
            rule.waitForIdle()
        }
        dispatchHardwareCtrl(AndroidKeyEvent.KEYCODE_C)
        assertEquals("# ", androidClipboard.primaryClip?.getItemAt(0)?.text?.toString())
        assertEquals("copy must not insert C or change the text", originalCode, codeEditor.value.text)
        dispatchHardwareCtrl(AndroidKeyEvent.KEYCODE_X)
        assertEquals(originalCode.removePrefix("# "), codeEditor.value.text)
        dispatchHardwareCtrl(AndroidKeyEvent.KEYCODE_V)
        assertEquals(originalCode, codeEditor.value.text)
        assertEquals(TextRange(2), codeEditor.value.selection)
        dispatchHardwareCtrl(AndroidKeyEvent.KEYCODE_Z)
        assertEquals(originalCode.removePrefix("# "), codeEditor.value.text)
        dispatchHardwareCtrl(AndroidKeyEvent.KEYCODE_Y)
        assertEquals(originalCode, codeEditor.value.text)

        fun dispatchNativeKey(keyCode: Int, meta: Int = 0) {
            rule.runOnUiThread {
                val now = SystemClock.uptimeMillis()
                val down = AndroidKeyEvent(now, now, AndroidKeyEvent.ACTION_DOWN, keyCode, 0, meta)
                val up = AndroidKeyEvent(now, now + 1, AndroidKeyEvent.ACTION_UP, keyCode, 0, meta)
                assertTrue("Activity did not consume native key $keyCode", rule.activity.dispatchKeyEvent(down))
                rule.activity.dispatchKeyEvent(up)
            }
            rule.waitForIdle()
        }
        rule.runOnUiThread { codeEditor.onValueChange(TextFieldValue(originalCode, TextRange(0))) }
        rule.waitForIdle()
        dispatchNativeKey(AndroidKeyEvent.KEYCODE_DPAD_RIGHT)
        assertEquals(TextRange(1), codeEditor.value.selection)
        dispatchNativeKey(AndroidKeyEvent.KEYCODE_DPAD_RIGHT)
        assertEquals(TextRange(2), codeEditor.value.selection)
        dispatchNativeKey(AndroidKeyEvent.KEYCODE_DPAD_LEFT)
        assertEquals(TextRange(1), codeEditor.value.selection)
        dispatchNativeKey(AndroidKeyEvent.KEYCODE_DPAD_LEFT)
        assertEquals(TextRange(0), codeEditor.value.selection)
        rule.onNodeWithTag("editor-text-field").assertIsFocused()
        dispatchNativeKey(
            AndroidKeyEvent.KEYCODE_DPAD_RIGHT,
            AndroidKeyEvent.META_SHIFT_ON or AndroidKeyEvent.META_SHIFT_RIGHT_ON
        )
        assertEquals(TextRange(0, 1), codeEditor.value.selection)
        assertEquals("#", codeEditor.selectedText)

        val printLineEnd = originalCode.indexOf("\n", originalCode.indexOf("return f"))
        rule.runOnUiThread { codeEditor.onValueChange(TextFieldValue(originalCode, TextRange(printLineEnd))) }
        rule.waitForIdle()
        dispatchNativeKey(AndroidKeyEvent.KEYCODE_ENTER)
        val line = originalCode.substring(originalCode.lastIndexOf('\n', printLineEnd - 1) + 1, printLineEnd)
        val lineIndent = line.takeWhile { it == ' ' }
        assertEquals("8 source spaces", 8, lineIndent.length)
        assertEquals(originalCode.replaceRange(printLineEnd, printLineEnd, "\n$lineIndent"), codeEditor.value.text)
        dispatchHardwareCtrl(AndroidKeyEvent.KEYCODE_Z)
        assertEquals(originalCode, codeEditor.value.text)

        val defStart = originalCode.indexOf("def greet")
        rule.runOnUiThread {
            codeEditor.onValueChange(TextFieldValue(originalCode, TextRange(defStart)))
        }
        rule.waitForIdle()
        rule.onNodeWithTag("editor-text-field").performKeyInput { pressKey(Key.Tab) }
        rule.waitForIdle()
        assertEquals(originalCode.replaceRange(defStart, defStart, "    "), codeEditor.value.text)
        rule.onNodeWithTag("editor-text-field").performKeyInput {
            keyDown(Key.CtrlLeft)
            pressKey(Key.Z)
            keyUp(Key.CtrlLeft)
        }
        rule.waitForIdle()
        assertEquals("Tab inserts one indent step and Ctrl+Z removes it", originalCode, codeEditor.value.text)
        assertFalse("keyboard exercise should leave the fixture unchanged", codeEditor.dirty)
        rule.onNodeWithTag("editor-text-field").assertIsFocused()

        rule.onNodeWithContentDescription("편집기 닫기").performClick()
        assertTrue(waitUntil { vm.overlay == null })
        rule.waitForIdle()

        // Image preview: real remote download + BitmapFactory decode + zoomable viewer.
        scrollFileListTo("images")
        rule.onNodeWithText("images").performClick()
        assertTrue(waitUntil { vm.sftp.path == "/images" && vm.sftp.entries.any { it.name == "sample.png" } })
        rule.waitForIdle()
        rule.onNodeWithText("sample.png").performClick()
        assertTrue("image overlay did not open: ${vm.sftp.error}", waitUntil(15_000) { vm.overlay is Overlay.Image })
        assertTrue("decoded image dimensions not shown", waitUntil(15_000) { rule.onAllNodesWithText("1600 × 900px", substring = true).fetchSemanticsNodes().isNotEmpty() })
        rule.waitForIdle()
        saveScreenshot("14-sftp-image-viewer")
        rule.onNodeWithContentDescription("이미지 닫기").performClick()
        assertTrue(waitUntil { vm.overlay == null })

        // Cleanup the temporary remote document.
        val cleanup = SftpClient(host, repository)
        cleanup.connect()
        cleanup.deleteRecursive("/ui-edit.md")
        cleanup.deleteRecursive("/ui-copy.md")
        cleanup.close()
        rule.runOnUiThread { vm.closeAllTabs() }
        assertTrue(waitUntil { vm.workspaceTabs.isEmpty() })
    }
}
