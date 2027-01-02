package com.moa.terminal

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.moa.terminal.editor.EditorMove
import com.moa.terminal.ui.AppLocale
import com.moa.terminal.ui.MoaTheme

class MainActivity : ComponentActivity() {
    /**
     * Some external keyboards report a left/right Ctrl flag without Compose's aggregate Ctrl flag,
     * and the IME can turn an unhandled Ctrl+C into a literal "c". Hardware shortcuts are therefore
     * consumed here, before the IME sees them, using Android's native key code and all Ctrl bits.
     */
    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            val vm = (application as MoaApplication).workspaceViewModel
            val editor = vm.editor
            if (editor != null && vm.overlay is Overlay.Editor && !editor.preview) {
                // Navigation belongs to the text caret while the editor is open. Consuming these
                // native events here prevents Android focus traversal from jumping to the touch
                // toolbar (back, save, undo…), regardless of which external keyboard is attached.
                val direction = when (event.keyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> EditorMove.LEFT
                    KeyEvent.KEYCODE_DPAD_RIGHT -> EditorMove.RIGHT
                    KeyEvent.KEYCODE_DPAD_UP -> EditorMove.UP
                    KeyEvent.KEYCODE_DPAD_DOWN -> EditorMove.DOWN
                    else -> null
                }
                if (direction != null) {
                    if (event.isShiftPressed) {
                        editor.extendSelection(direction)
                    } else if (direction == EditorMove.LEFT || direction == EditorMove.RIGHT) {
                        editor.moveHorizontally(direction)
                    } else {
                        editor.moveVertically(direction)
                    }
                    return true
                }
                if (event.keyCode == KeyEvent.KEYCODE_TAB) {
                    if (event.isShiftPressed) editor.dedentCurrentLine() else editor.insertIndent()
                    return true
                }
                if (event.keyCode == KeyEvent.KEYCODE_ENTER || event.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER) {
                    if (!editor.saving) editor.insertNewline()
                    return true
                }
            }
            if (event.hasControlModifier() && editor != null && vm.overlay is Overlay.Editor &&
                !editor.preview && !editor.saving
            ) {
                val handled = when (event.keyCode) {
                    KeyEvent.KEYCODE_C -> {
                        editor.copySelection()?.let(::putClipboardText)
                        true
                    }
                    KeyEvent.KEYCODE_X -> {
                        editor.cutSelection()?.let(::putClipboardText)
                        true
                    }
                    KeyEvent.KEYCODE_V -> {
                        val pasted = clipboardText()
                        if (pasted != null) editor.pasteClipboardText(pasted)
                        true
                    }
                    KeyEvent.KEYCODE_A -> {
                        editor.selectAll()
                        true
                    }
                    KeyEvent.KEYCODE_Z -> {
                        if (event.isShiftPressed) editor.redo() else editor.undo()
                        true
                    }
                    KeyEvent.KEYCODE_Y -> {
                        editor.redo()
                        true
                    }
                    KeyEvent.KEYCODE_S -> {
                        if (event.isShiftPressed) false else {
                            editor.requestSaveChoice()
                            true
                        }
                    }
                    else -> false
                }
                if (handled) return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun KeyEvent.hasControlModifier(): Boolean =
        isCtrlPressed || (metaState and (
            KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON or KeyEvent.META_CTRL_RIGHT_ON
            )) != 0

    private fun clipboard(): ClipboardManager? =
        getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager

    private fun putClipboardText(text: String) {
        runCatching { clipboard()?.setPrimaryClip(ClipData.newPlainText(AppLocale.strings.editorClipLabel, text)) }
    }

    private fun clipboardText(): String? = runCatching {
        val manager = clipboard() ?: return@runCatching null
        val clip = manager.primaryClip ?: return@runCatching null
        if (clip.itemCount == 0) null else clip.getItemAt(0).coerceToText(this)?.toString()
    }.getOrNull()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        openRequestedTab(intent)
        setContent {
            MoaTheme {
                MoaApp((application as MoaApplication).workspaceViewModel)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        (application as MoaApplication).workspaceViewModel.setActivityActive(true)
    }

    override fun onPause() {
        (application as MoaApplication).workspaceViewModel.setActivityActive(false)
        super.onPause()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openRequestedTab(intent)
    }

    private fun openRequestedTab(intent: Intent?) {
        val id = intent?.getStringExtra(AgentNotificationCenter.EXTRA_TAB_ID) ?: return
        val vm = (application as MoaApplication).workspaceViewModel
        if (vm.workspaceTabs.any { it.id == id }) vm.selectTab(id)
        intent.removeExtra(AgentNotificationCenter.EXTRA_TAB_ID)
    }
}
