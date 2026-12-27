package com.moa.terminal.editor

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorStateTest {
    private fun state(text: String, name: String = "notes.txt", cursor: Int = 0): EditorState {
        val editor = EditorState("/docs/$name", name, text)
        editor.onValueChange(TextFieldValue(text, TextRange(cursor)))
        return editor
    }

    private fun EditorState.selection() = value.selection

    @Test
    fun arrowUpStaysInEditorAndMovesToPreviousLogicalLine() {
        val editor = state("abc\n12\nxyzw", cursor = 6)
        editor.moveVertically(EditorMove.UP)
        assertEquals(TextRange(2), editor.selection())
        editor.moveVertically(EditorMove.DOWN)
        assertEquals(TextRange(6), editor.selection())
        editor.moveVertically(EditorMove.DOWN)
        assertEquals(TextRange(9), editor.selection())
    }

    @Test
    fun arrowUpAndDownAtDocumentEdgesDoNotLeaveText() {
        val editor = state("first\nlast", cursor = 3)
        editor.moveVertically(EditorMove.UP)
        assertEquals(TextRange(0), editor.selection())
        editor.onValueChange(TextFieldValue(editor.value.text, TextRange(editor.value.text.length)))
        editor.moveVertically(EditorMove.DOWN)
        assertEquals(TextRange(editor.value.text.length), editor.selection())
    }

    @Test
    fun plainLeftAndRightMoveTheTextCaretInsteadOfAnyToolbarFocus() {
        val editor = state("ab\ncd", cursor = 0)
        editor.moveHorizontally(EditorMove.RIGHT)
        assertEquals(TextRange(1), editor.selection())
        editor.moveHorizontally(EditorMove.RIGHT)
        assertEquals(TextRange(2), editor.selection())
        editor.moveHorizontally(EditorMove.RIGHT)
        assertEquals(TextRange(3), editor.selection())
        editor.moveHorizontally(EditorMove.LEFT)
        assertEquals(TextRange(2), editor.selection())
        editor.extendSelection(EditorMove.RIGHT)
        assertEquals(TextRange(2, 3), editor.selection())
        editor.moveHorizontally(EditorMove.LEFT)
        assertEquals(TextRange(2), editor.selection())
        editor.extendSelection(EditorMove.LEFT)
        assertEquals(TextRange(1, 2), editor.selection())
        editor.moveHorizontally(EditorMove.RIGHT)
        assertEquals(TextRange(2), editor.selection())
        editor.onValueChange(TextFieldValue(editor.value.text, TextRange(editor.value.text.length)))
        editor.moveHorizontally(EditorMove.RIGHT)
        assertEquals(TextRange(editor.value.text.length), editor.selection())
        editor.moveHorizontally(EditorMove.LEFT)
        assertEquals(TextRange(editor.value.text.length - 1), editor.selection())
    }

    @Test
    fun shiftArrowSelectsAndShrinksAcrossTheAnchor() {
        val editor = state("abcd", cursor = 2)
        editor.extendSelection(EditorMove.RIGHT)
        assertEquals(TextRange(2, 3), editor.selection())
        editor.extendSelection(EditorMove.LEFT)
        assertEquals(TextRange(2, 2), editor.selection())
        editor.extendSelection(EditorMove.LEFT)
        assertEquals(TextRange(1, 2), editor.selection())
        editor.extendSelection(EditorMove.LEFT)
        assertEquals(TextRange(0, 2), editor.selection())
        assertEquals("ab", editor.selectedText)
        editor.extendSelection(EditorMove.RIGHT)
        assertEquals(TextRange(1, 2), editor.selection())
        editor.extendSelection(EditorMove.RIGHT)
        assertEquals(TextRange(2, 2), editor.selection())
        assertNull(editor.selectedText)
    }

    @Test
    fun shiftUpAndDownExtendByLogicalLineKeepingColumn() {
        val editor = state("abcd\nxy\n1234", cursor = 1)
        editor.extendSelection(EditorMove.DOWN)
        assertEquals(TextRange(1, 6), editor.selection())
        assertEquals("bcd\nx", editor.selectedText)
        editor.extendSelection(EditorMove.DOWN)
        assertEquals(TextRange(1, 9), editor.selection())
        editor.extendSelection(EditorMove.UP)
        assertEquals(TextRange(1, 6), editor.selection())
        editor.extendSelection(EditorMove.UP)
        assertEquals(TextRange(1, 1), editor.selection())
        editor.extendSelection(EditorMove.UP)
        assertEquals(TextRange(0, 1), editor.selection())
        editor.extendSelection(EditorMove.RIGHT)
        editor.extendSelection(EditorMove.RIGHT)
        editor.extendSelection(EditorMove.RIGHT)
        assertEquals(TextRange(1, 3), editor.selection())
        assertEquals("bc", editor.selectedText)
    }

    @Test
    fun shiftArrowMovesAcrossWholeSurrogatePair() {
        val text = "a🚀b"
        val editor = state(text, cursor = 3)
        editor.extendSelection(EditorMove.LEFT)
        assertEquals(TextRange(1, 3), editor.selection())
        assertEquals("🚀", editor.selectedText)
    }

    @Test
    fun copySelectionDoesNotEditAndNoSelectionCopiesNothing() {
        val editor = state("hello world", cursor = 0)
        assertNull(editor.copySelection())
        editor.extendSelection(EditorMove.RIGHT)
        editor.extendSelection(EditorMove.RIGHT)
        editor.extendSelection(EditorMove.RIGHT)
        assertEquals("hel", editor.copySelection())
        assertEquals("hello world", editor.value.text)
        assertFalse(editor.dirty)
        assertFalse(editor.undoAvailable)
    }

    @Test
    fun cutPasteUndoRedoUseOneSnapshotPerExplicitEdit() {
        val editor = state("hello world")
        editor.onValueChange(TextFieldValue(editor.value.text, TextRange(6, 11)))
        assertEquals("world", editor.selectedText)

        assertEquals("world", editor.cutSelection())
        assertEquals("hello ", editor.value.text)
        assertEquals(TextRange(6), editor.selection())

        assertTrue(editor.undo())
        assertEquals("hello world", editor.value.text)
        assertTrue(editor.redo())
        assertEquals("hello ", editor.value.text)

        assertTrue(editor.pasteClipboardText("there"))
        assertEquals("hello there", editor.value.text)
        assertEquals(TextRange(11), editor.selection())
        assertTrue(editor.undo())
        assertEquals("hello ", editor.value.text)
        assertTrue(editor.redo())
        assertEquals("hello there", editor.value.text)
    }

    @Test
    fun pasteReplacesSelectionAndNormalisesWindowsNewlinesInOneUndoStep() {
        val editor = state("abcdef", cursor = 1)
        editor.extendSelection(EditorMove.RIGHT)
        editor.extendSelection(EditorMove.RIGHT)
        editor.extendSelection(EditorMove.RIGHT)
        assertEquals("bcd", editor.selectedText)
        assertTrue(editor.pasteClipboardText("X\r\nY"))
        assertEquals("aX\nYef", editor.value.text)
        assertEquals(TextRange(4), editor.selection())
        assertTrue(editor.undo())
        assertEquals("abcdef", editor.value.text)
        assertTrue(editor.redo())
        assertEquals("aX\nYef", editor.value.text)
    }

    @Test
    fun emptyClipboardPasteIsIgnored() {
        val editor = state("abc", cursor = 2)
        assertFalse(editor.pasteClipboardText(""))
        assertEquals("abc", editor.value.text)
        assertFalse(editor.undoAvailable)
    }

    @Test
    fun tabInsertsExactlyFourSpacesOneStepAtATime() {
        val editor = state("x = 1", cursor = 0)
        editor.insertIndent()
        assertEquals("    x = 1", editor.value.text)
        assertEquals(TextRange(4), editor.selection())
        editor.insertIndent()
        assertEquals("        x = 1", editor.value.text)
        assertEquals(TextRange(8), editor.selection())
        assertTrue(editor.undo())
        assertEquals("    x = 1", editor.value.text)
        assertTrue(editor.undo())
        assertEquals("x = 1", editor.value.text)
    }

    @Test
    fun tabIndentsEverySelectedLineTogether() {
        val editor = state("one\ntwo\nthree")
        editor.onValueChange(TextFieldValue(editor.value.text, TextRange(1, 8)))
        editor.insertIndent()
        assertEquals("    one\n    two\nthree", editor.value.text)
        assertTrue(editor.undo())
        assertEquals("one\ntwo\nthree", editor.value.text)
    }

    @Test
    fun pythonAutoIndentStillHandlesColonAndNestedBlocks() {
        val editor = EditorState("/docs/script.py", "script.py", "def f():")
        editor.onValueChange(TextFieldValue("def f():\n", TextRange(9)))
        assertEquals("def f():\n    ", editor.value.text)
        assertEquals(TextRange(13), editor.selection())
        val nested = editor.value.text + "if x:\n"
        editor.onValueChange(TextFieldValue(nested, TextRange(nested.length)))
        val expected = "def f():\n    if x:\n        "
        assertEquals(expected, editor.value.text)
        assertEquals(TextRange(expected.length), editor.selection())
    }

    @Test
    fun pythonIndentAlsoWorksWhenTheImeLeavesACompositionRangeOnEnter() {
        val old = "if a == 10:\n     print('10입니다.')"
        val editor = EditorState("/docs/script.py", "script.py", old)
        val newline = "$old\n"
        editor.onValueChange(
            TextFieldValue(newline, TextRange(newline.length), composition = TextRange(old.length - 3, old.length))
        )
        assertEquals("$newline     ", editor.value.text)
        assertEquals(TextRange(newline.length + 5), editor.selection())
    }

    @Test
    fun enterOnAnIndentedLineInTheMiddleOfPythonFileKeepsItsIndent() {
        val old = "if a == 10:\n     print('10입니다.')\n     print('끝')"
        val editor = EditorState("/docs/script.py", "script.py", old)
        val cursor = old.indexOf('\n', old.indexOf("print('10입니다.')"))
        val typed = old.replaceRange(cursor, cursor, "\n")
        editor.onValueChange(TextFieldValue(typed, TextRange(cursor + 1), composition = TextRange(cursor, cursor + 1)))
        val expected = old.replaceRange(cursor, cursor, "\n     ")
        assertEquals(expected, editor.value.text)
        assertEquals(TextRange(cursor + 6), editor.selection())
    }

    @Test
    fun explicitHardwareEnterInheritsTheIndentOfTheLineBeingEdited() {
        val old = "if a == 10:\n     print('10입니다.')"
        val editor = EditorState("/docs/script.py", "script.py", old)
        editor.onValueChange(TextFieldValue(old, TextRange(old.length)))
        editor.insertNewline()
        val expected = "$old\n     "
        assertEquals(expected, editor.value.text)
        assertEquals(TextRange(expected.length), editor.selection())
        assertTrue(editor.undo())
        assertEquals(old, editor.value.text)
    }

    @Test
    fun explicitEnterPreservesNestedPythonIndentAndAddsAfterColon() {
        val old = "def greet(name):\n    if name:\n        value = 1"
        val editor = EditorState("/docs/script.py", "script.py", old)
        editor.onValueChange(TextFieldValue(old, TextRange(old.length)))
        editor.insertNewline()
        assertEquals("$old\n        ", editor.value.text)
        assertTrue(editor.undo())
        val block = "def greet(name):"
        editor.onValueChange(TextFieldValue(block, TextRange(block.length)))
        editor.insertNewline()
        assertEquals("def greet(name):\n    ", editor.value.text)
    }

    @Test
    fun explicitEnterInKotlinKeepsPreviousIndentWithoutPythonColonUnit() {
        val old = "fun main() {\n    println(1)"
        val editor = EditorState("/docs/Main.kt", "Main.kt", old)
        editor.onValueChange(TextFieldValue(old, TextRange(old.length)))
        editor.insertNewline()
        assertEquals("$old\n    ", editor.value.text)
    }

    @Test
    fun activeCursorFollowsTheMovingEndOfAShiftSelection() {
        val editor = state("abcd\nxy\n1234", cursor = 8)
        editor.extendSelection(EditorMove.UP)
        assertEquals(8, editor.value.selection.end)
        assertEquals(5, editor.activeCursorOffset)
        editor.extendSelection(EditorMove.DOWN)
        assertEquals(8, editor.activeCursorOffset)
        editor.moveVertically(EditorMove.UP)
        assertEquals(editor.value.selection.end, editor.activeCursorOffset)
    }

    @Test
    fun viewportScrollTargetOnlyMovesWhenTheCaretWouldBeHidden() {
        assertEquals(null, EditorViewport.scrollTarget(0, 640f, 30f, 54f, 8f))
        assertEquals(0, EditorViewport.scrollTarget(300, 640f, 3f, 27f, 8f))
        assertEquals(166, EditorViewport.scrollTarget(0, 640f, 774f, 798f, 8f))
        assertEquals(null, EditorViewport.scrollTarget(166, 640f, 774f, 798f, 8f))
        assertEquals(null, EditorViewport.scrollTarget(0, 0f, 10f, 30f, 8f))
    }

    @Test
    fun otherCodeFilesInheritPreviousIndentWithoutPythonColonRule() {
        val old = "fun f() {\n    println(1)"
        val editor = EditorState("/docs/Main.kt", "Main.kt", old)
        val newline = "$old\n"
        editor.onValueChange(TextFieldValue(newline, TextRange(newline.length)))
        assertEquals("$old\n    ", editor.value.text)
        assertEquals(TextRange(old.length + 5), editor.selection())

        val js = EditorState("/docs/app.js", "app.js", "    if (ready):")
        val jsNewline = "    if (ready):\n"
        js.onValueChange(TextFieldValue(jsNewline, TextRange(jsNewline.length)))
        assertEquals("    if (ready):\n    ", js.value.text)
    }

    @Test
    fun proseAndMarkdownDoNotInheritIndent() {
        for (name in listOf("notes.txt", "README.md")) {
            val old = "    quoted paragraph"
            val editor = EditorState("/docs/$name", name, old)
            val newline = "$old\n"
            editor.onValueChange(TextFieldValue(newline, TextRange(newline.length)))
            assertEquals("$old\n", editor.value.text)
        }
    }

    @Test
    fun saveAsUpdatesIdentitySavedTextAndCodeLanguage() {
        val editor = EditorState("/docs/old.txt", "old.txt", "print('hi')\n")
        assertFalse(editor.isCode)
        editor.onValueChange(TextFieldValue("print('hi')\nprint('new')\n", TextRange(26)))
        assertTrue(editor.dirty)
        editor.markSavedAs("/docs/new.py", "new.py", editor.value.text)
        assertEquals("/docs/new.py", editor.path)
        assertEquals("new.py", editor.name)
        assertEquals(editor.value.text, editor.savedText)
        assertFalse(editor.dirty)
        assertTrue(editor.isPython)
        assertTrue(editor.isCode)
    }

    @Test
    fun undoRestoresTypingBurstAndRedoAfterExplicitEdit() {
        val editor = EditorState("/docs/a.txt", "a.txt", "")
        editor.onValueChange(TextFieldValue("a", TextRange(1)))
        editor.onValueChange(TextFieldValue("ab", TextRange(2)))
        editor.onValueChange(TextFieldValue("abc", TextRange(3)))
        assertTrue(editor.undo())
        assertEquals("", editor.value.text)
        assertTrue(editor.redo())
        assertEquals("abc", editor.value.text)
        assertTrue(editor.undo())
        editor.insertIndent()
        assertEquals("    ", editor.value.text)
        assertFalse(editor.redoAvailable)
        assertTrue(editor.undo())
        assertEquals("", editor.value.text)
    }

    @Test
    fun onlyLogicalLineStartsGetNumbersSoWrappedRowsAreSkipped() {
        val text = "a very long first logical line\nsecond\n\nlast"
        assertEquals(1, EditorLineNumbers.numberOfLineStartingAt(text, 0))
        assertNull("a soft-wrapped continuation row must not get a second number",
            EditorLineNumbers.numberOfLineStartingAt(text, 12))
        val second = text.indexOf("second")
        assertEquals(2, EditorLineNumbers.numberOfLineStartingAt(text, second))
        val empty = text.indexOf("\n\n") + 1
        assertEquals(3, EditorLineNumbers.numberOfLineStartingAt(text, empty))
        val last = text.indexOf("last")
        assertEquals(4, EditorLineNumbers.numberOfLineStartingAt(text, last))
    }
}
