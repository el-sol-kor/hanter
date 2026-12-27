package com.moa.terminal.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.moa.terminal.sftp.RemoteFileKinds

enum class EditorMove { LEFT, RIGHT, UP, DOWN }

/**
 * Maps a visual line start reported by a text layout to its logical line number. Soft-wrapped
 * continuation rows start in the middle of a line (the previous character is not a newline), so
 * they deliberately get null and no gutter number is drawn for them.
 */
object EditorLineNumbers {
    fun numberOfLineStartingAt(text: String, start: Int): Int? {
        val safe = start.coerceIn(0, text.length)
        if (safe != 0 && text[safe - 1] != '\n') return null
        return text.substring(0, safe).count { it == '\n' } + 1
    }
}

/** Pixel maths used to keep the active caret inside the vertically scrolled editor viewport. */
object EditorViewport {
    fun scrollTarget(
        currentScroll: Int,
        viewportHeight: Float,
        caretTop: Float,
        caretBottom: Float,
        margin: Float
    ): Int? {
        if (viewportHeight <= 0f) return null
        val visibleTop = currentScroll + margin
        val visibleBottom = currentScroll + viewportHeight - margin
        return when {
            caretTop < visibleTop -> kotlin.math.floor((caretTop - margin).toDouble()).toInt().coerceAtLeast(0)
            caretBottom > visibleBottom ->
                kotlin.math.ceil((caretBottom - viewportHeight + margin).toDouble()).toInt().coerceAtLeast(0)
            else -> null
        }
    }
}

/**
 * Compose-facing editor buffer. Kept in the ViewModel so rotation, host changes and IME layout
 * changes never lose unsaved text. Undo snapshots are grouped into short typing bursts.
 *
 * Selection movement and clipboard edits are explicit so hardware Ctrl/Shift shortcuts work the
 * same regardless of the keyboard's IME, and so every edit is undoable.
 */
class EditorState(
    path: String,
    name: String,
    initialText: String
) {
    var path by mutableStateOf(path)
        private set
    var name by mutableStateOf(name)
        private set
    var value by mutableStateOf(TextFieldValue(initialText, TextRange(0)))
        private set
    var savedText by mutableStateOf(initialText)
        private set
    val isMarkdown: Boolean get() = RemoteFileKinds.isMarkdown(name)
    val isPython: Boolean get() = RemoteFileKinds.isPython(name)
    val isCode: Boolean get() = RemoteFileKinds.isCode(name)
    var preview by mutableStateOf(false)
    var saving by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var undoCount by mutableIntStateOf(0)
        private set
    var redoCount by mutableIntStateOf(0)
        private set
    var saveChoiceRequest by mutableIntStateOf(0)
        private set

    private val undoStack = ArrayDeque<String>()
    private val redoStack = ArrayDeque<String>()
    private var undoChars = 0L
    private var redoChars = 0L
    private var lastUndoAt = 0L

    private fun pushUndo(snapshot: String) {
        undoStack.addLast(snapshot)
        undoChars += snapshot.length
        while (undoStack.size > 1 && (undoStack.size > UNDO_LIMIT || undoChars > UNDO_MAX_TOTAL_CHARS)) {
            undoChars -= undoStack.removeFirst().length
        }
    }

    private fun pushRedo(snapshot: String) {
        redoStack.addLast(snapshot)
        redoChars += snapshot.length
        while (redoStack.size > 1 && (redoStack.size > UNDO_LIMIT || redoChars > UNDO_MAX_TOTAL_CHARS)) {
            redoChars -= redoStack.removeFirst().length
        }
    }

    private fun clearRedo() {
        redoStack.clear()
        redoChars = 0L
    }
    private var selectionAnchor: Int? = null
    private var selectionFocus: Int? = null

    val dirty: Boolean
        get() = value.text != savedText
    val undoAvailable: Boolean get() = undoCount > 0
    val redoAvailable: Boolean get() = redoCount > 0
    val lineCount: Int get() = value.text.count { it == '\n' } + 1
    /** Active end of a keyboard selection (which may be the start of a reversed selection). */
    val activeCursorOffset: Int
        get() = selectionFocus?.coerceIn(0, value.text.length) ?: value.selection.end
    val selectedText: String?
        get() {
            val start = minOf(value.selection.start, value.selection.end).coerceIn(0, value.text.length)
            val end = maxOf(value.selection.start, value.selection.end).coerceIn(start, value.text.length)
            return if (start == end) null else value.text.substring(start, end)
        }

    fun onValueChange(newValue: TextFieldValue) {
        val old = value
        if (newValue.text == old.text) {
            value = newValue
            selectionAnchor = null
            selectionFocus = null
            return
        }
        var processed = newValue
        if (isCode) {
            val auto = PythonIndent.afterNewline(old.text, newValue.text, newValue.selection.end, isPython)
            if (auto != null && auto.text != newValue.text) {
                processed = TextFieldValue(auto.text, TextRange(auto.cursor), composition = null)
            }
        }
        val now = System.currentTimeMillis()
        if (now - lastUndoAt > 650L || undoStack.isEmpty()) {
            pushUndo(old.text)
            clearRedo()
            undoCount = undoStack.size
            redoCount = 0
        }
        lastUndoAt = now
        selectionAnchor = null
        selectionFocus = null
        value = processed
        error = null
    }

    /** Tab inserts exactly one four-space indentation step. Multiple selected lines indent together. */
    fun insertIndent() {
        val v = value
        val text = v.text
        val rawStart = minOf(v.selection.start, v.selection.end).coerceIn(0, text.length)
        val rawEnd = maxOf(v.selection.start, v.selection.end).coerceIn(rawStart, text.length)
        if (rawStart == rawEnd) {
            val newText = text.replaceRange(rawStart, rawStart, PythonIndent.UNIT)
            recordExplicitEdit(TextFieldValue(newText, TextRange(rawStart + PythonIndent.UNIT.length), composition = null))
            return
        }
        val starts = ArrayList<Int>()
        var lineStart = lineStartAt(text, rawStart)
        while (lineStart < rawEnd) {
            starts.add(lineStart)
            val newline = text.indexOf('\n', lineStart)
            if (newline < 0 || newline + 1 >= rawEnd) break
            lineStart = newline + 1
        }
        if (starts.isEmpty()) return
        val builder = StringBuilder(text)
        for (position in starts.asReversed()) builder.insert(position, PythonIndent.UNIT)
        val added = PythonIndent.UNIT.length
        val newStart = rawStart + added * starts.count { it <= rawStart }
        val newEnd = rawEnd + added * starts.count { it < rawEnd }
        recordExplicitEdit(TextFieldValue(builder.toString(), TextRange(newStart, newEnd), composition = null))
    }

    fun dedentCurrentLine() {
        val v = value
        val cursor = v.selection.min.coerceIn(0, v.text.length)
        val lineStart = lineStartAt(v.text, cursor)
        val lineEndRaw = v.text.indexOf('\n', lineStart)
        val lineEnd = if (lineEndRaw < 0) v.text.length else lineEndRaw
        val line = v.text.substring(lineStart, lineEnd)
        val remove = when {
            line.startsWith("\t") -> 1
            else -> {
                var n = 0
                while (n < 4 && n < line.length && line[n] == ' ') n++
                n
            }
        }
        if (remove <= 0) return
        val newText = v.text.removeRange(lineStart, lineStart + remove)
        val newSelectionStart = (v.selection.start - if (v.selection.start > lineStart) minOf(remove, v.selection.start - lineStart) else 0).coerceAtLeast(0)
        val newSelectionEnd = (v.selection.end - if (v.selection.end > lineStart) minOf(remove, v.selection.end - lineStart) else 0).coerceAtLeast(0)
        recordExplicitEdit(TextFieldValue(newText, TextRange(newSelectionStart, newSelectionEnd), composition = null))
    }

    /**
     * Plain Up/Down stays inside the editor and moves by logical line, retaining the column.
     * A non-empty selection collapses toward the direction of travel first, as in a desktop editor.
     */
    fun moveVertically(direction: EditorMove) {
        require(direction == EditorMove.UP || direction == EditorMove.DOWN)
        val v = value
        val selection = v.selection
        if (!selection.collapsed) {
            val target = if (direction == EditorMove.UP) selection.min else selection.max
            setCaret(target)
            return
        }
        val target = verticalTarget(v.text, selection.end, direction)
        setCaret(target)
    }

    /** Plain Left/Right moves the actual text caret (or collapses a selection), never focus. */
    fun moveHorizontally(direction: EditorMove) {
        require(direction == EditorMove.LEFT || direction == EditorMove.RIGHT)
        val v = value
        val selection = v.selection
        if (!selection.collapsed) {
            setCaret(if (direction == EditorMove.LEFT) selection.min else selection.max)
            return
        }
        val target = if (direction == EditorMove.LEFT) {
            previousBoundary(v.text, selection.end)
        } else {
            nextBoundary(v.text, selection.end)
        }
        setCaret(target)
    }

    /**
     * Hardware Enter is handled at the Activity before focus traversal/IME. Inserting the
     * newline plus inherited code indentation here guarantees the same behaviour even when an
     * external keyboard reports Enter only at the native KeyEvent layer.
     */
    fun insertNewline() {
        val v = value
        val text = v.text
        val start = minOf(v.selection.start, v.selection.end).coerceIn(0, text.length)
        val end = maxOf(v.selection.start, v.selection.end).coerceIn(start, text.length)
        val newText = text.replaceRange(start, end, "\n")
        var processed = TextFieldValue(newText, TextRange(start + 1), composition = null)
        if (isCode && start == end) {
            val auto = PythonIndent.afterNewline(text, newText, start + 1, isPython)
            if (auto != null) processed = TextFieldValue(auto.text, TextRange(auto.cursor), composition = null)
        }
        recordExplicitEdit(processed)
    }

    /**
     * Shift+arrow extends from a remembered anchor. Extending and then reversing direction shrinks
     * the selection before it grows past the anchor, just like a desktop text editor.
     */
    fun extendSelection(direction: EditorMove) {
        val v = value
        val text = v.text
        val selection = v.selection
        var anchor = selectionAnchor
        var focus = selectionFocus
        if (anchor == null || focus == null ||
            minOf(anchor, focus) != selection.min || maxOf(anchor, focus) != selection.max
        ) {
            anchor = if (selection.collapsed) selection.end else selection.start
            focus = selection.end
        }
        val nextFocus = when (direction) {
            EditorMove.LEFT -> previousBoundary(text, focus)
            EditorMove.RIGHT -> nextBoundary(text, focus)
            EditorMove.UP -> verticalTarget(text, focus, EditorMove.UP)
            EditorMove.DOWN -> verticalTarget(text, focus, EditorMove.DOWN)
        }
        selectionAnchor = anchor
        selectionFocus = nextFocus
        value = v.copy(
            selection = TextRange(minOf(anchor, nextFocus), maxOf(anchor, nextFocus)),
            composition = null
        )
    }

    /** Returns the selected text for Ctrl+C without changing the buffer. */
    fun copySelection(): String? = selectedText

    /** Ctrl+X: returns the removed text and records one undo step. */
    fun cutSelection(): String? {
        val selected = selectedText ?: return null
        val start = minOf(value.selection.start, value.selection.end)
        val end = maxOf(value.selection.start, value.selection.end)
        val newText = value.text.removeRange(start, end)
        recordExplicitEdit(TextFieldValue(newText, TextRange(start), composition = null))
        return selected
    }

    /** Ctrl+V: replaces the selection (or inserts at the caret) as a single undoable edit. */
    fun pasteClipboardText(clipboard: String): Boolean {
        if (clipboard.isEmpty()) return false
        val text = clipboard.replace("\r\n", "\n").replace('\r', '\n')
        val v = value
        val start = minOf(v.selection.start, v.selection.end).coerceIn(0, v.text.length)
        val end = maxOf(v.selection.start, v.selection.end).coerceIn(start, v.text.length)
        val newText = v.text.replaceRange(start, end, text)
        recordExplicitEdit(TextFieldValue(newText, TextRange(start + text.length), composition = null))
        return true
    }

    fun selectAll() {
        val end = value.text.length
        selectionAnchor = 0
        selectionFocus = end
        value = value.copy(selection = TextRange(0, end), composition = null)
    }

    fun requestSaveChoice() {
        saveChoiceRequest++
    }

    private fun setCaret(target: Int) {
        val safe = target.coerceIn(0, value.text.length)
        value = value.copy(selection = TextRange(safe), composition = null)
        selectionAnchor = safe
        selectionFocus = safe
    }

    private fun recordExplicitEdit(newValue: TextFieldValue) {
        val old = value
        selectionAnchor = null
        selectionFocus = null
        if (old.text == newValue.text) {
            value = newValue
            return
        }
        pushUndo(old.text)
        clearRedo()
        undoCount = undoStack.size
        redoCount = 0
        lastUndoAt = System.currentTimeMillis()
        value = newValue
        error = null
    }

    fun undo(): Boolean {
        val prev = undoStack.removeLastOrNull() ?: return false
        undoChars = (undoChars - prev.length).coerceAtLeast(0L)
        pushRedo(value.text)
        undoCount = undoStack.size
        redoCount = redoStack.size
        lastUndoAt = 0L
        selectionAnchor = null
        selectionFocus = null
        value = TextFieldValue(prev, TextRange(prev.length), composition = null)
        error = null
        return true
    }

    fun redo(): Boolean {
        val next = redoStack.removeLastOrNull() ?: return false
        redoChars = (redoChars - next.length).coerceAtLeast(0L)
        pushUndo(value.text)
        undoCount = undoStack.size
        redoCount = redoStack.size
        lastUndoAt = 0L
        selectionAnchor = null
        selectionFocus = null
        value = TextFieldValue(next, TextRange(next.length), composition = null)
        error = null
        return true
    }

    fun markSaved(submittedText: String) {
        savedText = submittedText
        error = null
    }

    /** After Save As succeeds, subsequent overwrite saves target the new remote document. */
    fun markSavedAs(newPath: String, newName: String, submittedText: String) {
        path = newPath
        name = newName
        savedText = submittedText
        error = null
    }

    private fun lineStartAt(text: String, offset: Int): Int {
        val safe = offset.coerceIn(0, text.length)
        return if (safe == 0) 0 else text.lastIndexOf('\n', safe - 1) + 1
    }

    private fun previousBoundary(text: String, offset: Int): Int {
        if (offset <= 0) return 0
        return try {
            text.offsetByCodePoints(offset.coerceAtMost(text.length), -1)
        } catch (_: Throwable) {
            (offset - 1).coerceAtLeast(0)
        }
    }

    private fun nextBoundary(text: String, offset: Int): Int {
        if (offset >= text.length) return text.length
        return try {
            text.offsetByCodePoints(offset.coerceAtLeast(0), 1)
        } catch (_: Throwable) {
            (offset + 1).coerceAtMost(text.length)
        }
    }

    private fun verticalTarget(text: String, offset: Int, direction: EditorMove): Int {
        val safe = offset.coerceIn(0, text.length)
        val start = lineStartAt(text, safe)
        val column = safe - start
        if (direction == EditorMove.UP) {
            if (start == 0) return 0
            val previousStart = lineStartAt(text, start - 1)
            val previousEnd = start - 1
            return previousStart + minOf(column, previousEnd - previousStart)
        }
        val lineEnd = text.indexOf('\n', safe).let { if (it < 0) text.length else it }
        if (lineEnd >= text.length) return text.length
        val nextStart = lineEnd + 1
        val nextEnd = text.indexOf('\n', nextStart).let { if (it < 0) text.length else it }
        return nextStart + minOf(column, nextEnd - nextStart)
    }

    companion object {
        private const val UNDO_LIMIT = 40
        private const val UNDO_MAX_TOTAL_CHARS = 8_000_000L
    }
}
