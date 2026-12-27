package com.moa.terminal.terminal

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.os.Looper
import android.view.KeyEvent
import android.view.inputmethod.InputMethodManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1280dp-h800dp-land-xhdpi")
class TerminalKeyboardVisibilityTest {
    private fun attachView(): Pair<TerminalView, InputMethodManager> {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val view = TerminalView(activity)
        view.setEmulator(TerminalEmulator(80, 24))
        view.inputEnabled = true
        view.onInput = {}
        activity.setContentView(view)
        activity.window.decorView.requestLayout()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(view.requestFocus())
        val imm = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        return view to imm
    }

    private fun idleKeyboardDelay() {
        ShadowLooper.idleMainLooper(150, java.util.concurrent.TimeUnit.MILLISECONDS)
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun withoutHardwareKeyboardAutomaticInputStillShowsTheTouchKeyboard() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertFalse(isPhysicalKeyboardConnected(context))
        val (view, imm) = attachView()
        view.physicalKeyboardOverride = false
        view.requestTerminalInput(true)
        idleKeyboardDelay()
        assertTrue(shadowOf(imm).isSoftInputVisible)
    }

    @Test
    fun hardwareKeyboardSuppressesAutomaticImeButExplicitButtonCanOpenAndPhysicalKeyHidesIt() {
        val (view, imm) = attachView()
        view.physicalKeyboardOverride = true

        view.requestTerminalInput(true)
        idleKeyboardDelay()
        assertFalse("automatic focus must not open the touch keyboard", shadowOf(imm).isSoftInputVisible)

        // The keyboard button is an explicit choice, so it may still open the IME with hardware.
        view.requestTerminalInput(true, allowWithPhysicalKeyboard = true)
        idleKeyboardDelay()
        assertTrue(shadowOf(imm).isSoftInputVisible)

        // Physical keyboards sometimes deliver through InputConnection.sendKeyEvent; deviceId
        // distinguishes that route from a virtual on-screen keyboard.
        val physicalA = KeyEvent(0, 0, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_A, 0, 0, 1, 30)
        assertTrue(view.handleImeKeyEvent(physicalA))
        idleKeyboardDelay()
        assertFalse("physical key input must dismiss the touch keyboard", shadowOf(imm).isSoftInputVisible)
    }

    @Test
    fun virtualImeKeyEventsDoNotDismissAnExplicitlyOpenedKeyboardWithHardwareConnected() {
        val (view, imm) = attachView()
        view.physicalKeyboardOverride = true
        view.requestTerminalInput(true, allowWithPhysicalKeyboard = true)
        idleKeyboardDelay()
        assertTrue(shadowOf(imm).isSoftInputVisible)
        val virtualA = KeyEvent(0, 0, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_A, 0, 0, -1, 30)
        view.handleImeKeyEvent(virtualA)
        idleKeyboardDelay()
        assertTrue(shadowOf(imm).isSoftInputVisible)
    }

    @Test
    fun exposedHardwareKeyboardConfigurationIsRecognized() {
        val exposed = Configuration().apply {
            hardKeyboardHidden = Configuration.HARDKEYBOARDHIDDEN_NO
        }
        val hidden = Configuration().apply {
            hardKeyboardHidden = Configuration.HARDKEYBOARDHIDDEN_YES
        }
        assertTrue(hasExposedHardwareKeyboard(exposed))
        assertFalse(hasExposedHardwareKeyboard(hidden))
    }
}
