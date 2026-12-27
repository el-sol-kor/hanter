package com.moa.terminal.terminal

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Looper
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.io.ByteArrayOutputStream
import java.time.Duration
import java.util.concurrent.TimeUnit

/**
 * JVM/Robolectric tests for the most failure-prone part of a terminal: the IME bridge.
 * These test the real TerminalView and its real InputConnection, not a re-implementation.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TerminalInputTest {
    private lateinit var context: Context
    private lateinit var view: TerminalView
    private lateinit var emulator: TerminalEmulator
    private lateinit var ic: InputConnection
    private val sent = ByteArrayOutputStream()
    private var armed: Pair<Boolean, Boolean> = false to false

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        view = TerminalView(context)
        emulator = TerminalEmulator(80, 24)
        view.setEmulator(emulator)
        view.inputEnabled = true
        view.onInput = { bytes -> sent.write(bytes) }
        view.onArmedChanged = { ctrl, alt -> armed = ctrl to alt }
        ic = view.onCreateInputConnection(EditorInfo())!!
    }

    private fun takeBytes(): ByteArray {
        val result = sent.toByteArray()
        sent.reset()
        return result
    }

    private fun takeText(): String = String(takeBytes(), Charsets.UTF_8)

    private fun putClipboard(text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("test", text))
    }

    @Test
    fun hangulCompositionIsOnlyRenderedLocallyAndCommittedAsWholeSyllables() {
        ic.setComposingText("ㅎ", 1)
        ic.setComposingText("하", 1)
        ic.setComposingText("한", 1)
        assertEquals(0, sent.size())
        ic.commitText("한", 1)
        assertArrayEquals("한".toByteArray(Charsets.UTF_8), takeBytes())
        ic.setComposingText("글", 1)
        assertEquals(0, sent.size())
        ic.commitText("글", 1)
        assertEquals("글", takeText())
        ic.commitText(" 한글 ABC", 1)
        assertEquals(" 한글 ABC", takeText())
        assertEquals(0, sent.size())
    }

    @Test
    fun finishComposingCommitsExactlyOnceAndEmptyCommitIsHarmless() {
        ic.setComposingText("테스트", 1)
        assertEquals(0, sent.size())
        assertTrue(ic.finishComposingText())
        assertEquals("테스트", takeText())
        ic.finishComposingText()
        ic.commitText("", 1)
        assertEquals(0, sent.size())
    }

    @Test
    fun backspaceWhileComposingOnlyEditsLocalPreedit() {
        ic.setComposingText("한글", 1)
        ic.deleteSurroundingText(1, 0)
        assertEquals(0, sent.size())
        ic.finishComposingText()
        assertEquals("한", takeText())
        ic.deleteSurroundingText(1, 0)
        assertArrayEquals(byteArrayOf(0x7F), takeBytes())
        ic.deleteSurroundingTextInCodePoints(2, 0)
        assertArrayEquals(byteArrayOf(0x7F, 0x7F), takeBytes())
    }

    @Test
    fun imeEnterCommitsCarriageReturnNotBareLineFeed() {
        ic.commitText("\n", 1)
        assertArrayEquals(byteArrayOf(0x0D), takeBytes())
        ic.setComposingText("한", 1)
        ic.commitText("한\n", 1)
        assertArrayEquals("한\r".toByteArray(Charsets.UTF_8), takeBytes())
        ic.performEditorAction(EditorInfo.IME_ACTION_DONE)
        assertArrayEquals(byteArrayOf(0x0D), takeBytes())
    }

    @Test
    fun ctrlAndAltAreExplicitOneShotLatchesThatNeverStick() {
        assertTrue(view.toggleCtrl())
        assertEquals(true to false, armed)
        ic.commitText("c", 1)
        assertArrayEquals(byteArrayOf(0x03), takeBytes())
        assertFalse(armed.first)
        assertFalse(armed.second)
        ic.commitText("c", 1)
        assertEquals("c", takeText())

        assertTrue(view.toggleAlt())
        ic.commitText("x", 1)
        assertArrayEquals(byteArrayOf(0x1B, 'x'.code.toByte()), takeBytes())
        assertFalse(armed.second)
        ic.commitText("x", 1)
        assertEquals("x", takeText())
    }

    @Test
    fun ctrlAndAltWithNonAsciiNeverCorruptHangul() {
        view.toggleCtrl()
        ic.commitText("한", 1)
        assertEquals("한", takeText())
        assertFalse(armed.first)
        view.toggleAlt()
        ic.commitText("글", 1)
        assertEquals("글", takeText())
        assertFalse(armed.second)
    }

    @Test
    fun ordinaryEnglishAndPunctuationAreSentVerbatim() {
        val sample = "abcXYZ 123 !@#$%^&*()_+-=[]{};:'\",.<>/?`~"
        ic.commitText(sample, 1)
        assertArrayEquals(sample.toByteArray(Charsets.UTF_8), takeBytes())
        assertTrue(takeBytes().isEmpty())
        assertFalse(armed.first)
        assertFalse(armed.second)
    }

    @Test
    fun modifierLatchExpiresAutomatically() {
        view.toggleAlt()
        assertTrue(armed.second)
        ShadowLooper.idleMainLooper(6_100, TimeUnit.MILLISECONDS)
        assertFalse(armed.second)
        ic.commitText("x", 1)
        assertEquals("x", takeText())
    }

    @Test
    fun losingWindowFocusClearsLatch() {
        view.toggleCtrl()
        assertTrue(armed.first)
        view.onWindowFocusChanged(false)
        assertFalse(armed.first)
        ic.commitText("c", 1)
        assertEquals("c", takeText())
    }

    @Test
    fun softKeyboardCtrlVUsesAndroidClipboardAndNeverSendsControlV() {
        putClipboard("echo 안녕하세요")
        view.toggleCtrl()
        ic.commitText("v", 1)
        assertEquals("echo 안녕하세요", takeText())
        assertFalse(armed.first)
        assertFalse(sent.toByteArray().contains(0x16.toByte()))
    }

    @Test
    fun hardwareCtrlVIsInterceptedAndModifierDoesNotStick() {
        putClipboard("clipboard text")
        val down = KeyEvent(0, 0, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_V, 0, KeyEvent.META_CTRL_ON)
        assertTrue(view.handleImeKeyEvent(down))
        assertEquals("clipboard text", takeText())
        val plain = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_V)
        view.handleImeKeyEvent(plain)
        assertEquals("v", takeText())
        assertFalse(armed.first)
    }

    @Test
    fun pasteIsWrappedOnlyWhenRemoteEnabledBracketedPaste() {
        putClipboard("echo 안녕\nls")
        emulator.feed("\u001b[?2004h")
        view.toggleCtrl()
        ic.commitText("v", 1)
        val expected = "\u001b[200~echo 안녕\nls\u001b[201~"
        assertEquals(expected, takeText())
        assertFalse(takeBytes().contains(0x16.toByte()))
        emulator.feed("\u001b[?2004l")
        view.toggleCtrl()
        ic.commitText("v", 1)
        assertEquals("echo 안녕\nls", takeText())
    }

    @Test
    fun physicalLetterKeyEventsHonorOnlyMetaStateOfThatEvent() {
        view.handleImeKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_A))
        assertEquals("a", takeText())
        view.handleImeKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_A))
        assertEquals("a", takeText())
        val ctrlC = KeyEvent(0, 0, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_C, 0, KeyEvent.META_CTRL_ON)
        view.handleImeKeyEvent(ctrlC)
        assertArrayEquals(byteArrayOf(0x03), takeBytes())
        view.handleImeKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_C))
        assertEquals("c", takeText())
        view.handleImeKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_C))
        assertEquals(0, sent.size())
    }

    @Test
    fun leftOnlyControlFlagStillProducesTmuxPrefixAndControlBytes() {
        val ctrlB = KeyEvent(0, 0, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_B, 0, KeyEvent.META_CTRL_LEFT_ON)
        assertTrue(view.handleImeKeyEvent(ctrlB))
        assertArrayEquals(byteArrayOf(0x02), takeBytes())
        val ctrlC = KeyEvent(0, 0, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_C, 0, KeyEvent.META_CTRL_LEFT_ON)
        assertTrue(view.handleImeKeyEvent(ctrlC))
        assertArrayEquals(byteArrayOf(0x03), takeBytes())
    }

    @Test
    fun capsLockMetaIsIncludedWhenResolvingPrintableText() {
        val capsA = MappedKeyEvent(KeyEvent.KEYCODE_A, KeyEvent.META_CAPS_LOCK_ON) { mask ->
            if ((mask and KeyEvent.META_CAPS_LOCK_ON) != 0) 'A'.code else 'a'.code
        }
        assertTrue(view.handleImeKeyEvent(capsA))
        assertEquals("A", takeText())
        val plainA = MappedKeyEvent(KeyEvent.KEYCODE_A, 0) { mask ->
            if ((mask and KeyEvent.META_CAPS_LOCK_ON) != 0) 'A'.code else 'a'.code
        }
        assertTrue(view.handleImeKeyEvent(plainA))
        assertEquals("a", takeText())
    }

    @Test
    fun altGrComposedHashAndEuroAreSentAsTextNotEscapePrefixes() {
        // UK-like layout: AltGr+3 is #. Android often reports this as Right Alt plus Ctrl-left.
        val hash = MappedKeyEvent(
            KeyEvent.KEYCODE_3,
            KeyEvent.META_ALT_RIGHT_ON or KeyEvent.META_CTRL_LEFT_ON
        ) { mask -> if ((mask and KeyEvent.META_ALT_RIGHT_ON) != 0) '#'.code else '3'.code }
        assertTrue(view.handleImeKeyEvent(hash))
        assertEquals("#", takeText())

        val euro = MappedKeyEvent(KeyEvent.KEYCODE_E, KeyEvent.META_ALT_RIGHT_ON) { mask ->
            if ((mask and KeyEvent.META_ALT_RIGHT_ON) != 0) '€'.code else 'e'.code
        }
        assertTrue(view.handleImeKeyEvent(euro))
        assertEquals("€", takeText())
    }

    @Test
    fun rightAltWithoutALayoutCompositionStillActsAsTerminalMeta() {
        val rightAltX = MappedKeyEvent(KeyEvent.KEYCODE_X, KeyEvent.META_ALT_RIGHT_ON) { 'x'.code }
        assertTrue(view.handleImeKeyEvent(rightAltX))
        assertEquals("\u001bx", takeText())
    }

    @Test
    fun arrowsRespectApplicationCursorModeAndModifiers() {
        view.handleImeKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_UP))
        assertEquals("\u001b[A", takeText())
        emulator.feed("\u001b[?1h")
        view.handleImeKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_UP))
        assertEquals("\u001bOA", takeText())
        view.toggleCtrl()
        view.sendAccessoryKeyCode(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertEquals("\u001b[1;5C", takeText())
        assertFalse(armed.first)
        view.sendAccessoryKeyCode(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertEquals("\u001bOC", takeText())
    }

    @Test
    fun disabledInputDropsEverythingWhileConnectingOrErrored() {
        view.inputEnabled = false
        ic.commitText("한글\n", 1)
        view.toggleCtrl()
        ic.commitText("c", 1)
        view.handleImeKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_A))
        assertEquals(0, sent.size())
    }

    @Test
    fun predictiveKeyboardClearingCompositionDoesNotDiscardUnderlinedWord() {
        // Hardware Bluetooth keyboards driven by predictive IMEs often clear the composing
        // region to "" immediately before committing the word. The old code dropped it here.
        ic.setComposingText("hello", 1)
        assertEquals(0, sent.size())
        ic.setComposingText("", 1)
        assertEquals("clearing composition must park the text, not send or lose it yet", 0, sent.size())
        ic.commitText("hello ", 1)
        assertEquals("hello ", takeText())
        assertEquals("the parked word must not be committed twice", 0, sent.size())
    }

    @Test
    fun emptyCommitAcceptsActiveCompositionAndClearThenSeparateSpaceCommitsOnce() {
        ic.setComposingText("world", 1)
        ic.commitText("", 1)
        assertEquals("world", takeText())

        ic.setComposingText("다음", 1)
        ic.setComposingText("", 1)
        ic.commitText(" ", 1)
        assertEquals("다음 ", takeText())
        assertEquals(0, sent.size())
    }

    @Test
    fun clearCompositionThenFinishOrEnterStillCommitsTheParkedWord() {
        ic.setComposingText("first", 1)
        ic.setComposingText("", 1)
        ic.finishComposingText()
        assertEquals("first", takeText())

        ic.setComposingText("second", 1)
        ic.setComposingText("", 1)
        ic.performEditorAction(EditorInfo.IME_ACTION_DONE)
        assertEquals("second\r", takeText())
    }
}

/** A synthetic physical keyboard whose KeyCharacterMap results are supplied per meta-state. */
private class MappedKeyEvent(
    keyCode: Int,
    metaState: Int,
    private val unicodeForMeta: (Int) -> Int
) : KeyEvent(0, 0, KeyEvent.ACTION_DOWN, keyCode, 0, metaState) {
    override fun getUnicodeChar(metaState: Int): Int = unicodeForMeta(metaState)

    override fun getUnicodeChar(): Int = unicodeForMeta(metaState)
}
