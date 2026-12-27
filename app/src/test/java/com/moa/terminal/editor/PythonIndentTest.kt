package com.moa.terminal.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PythonIndentTest {
    @Test
    fun colonAddsFourSpacesToPreservedIndent() {
        val old = "def greet(name):"
        val new = "$old\n"
        val result = PythonIndent.afterNewline(old, new, new.length)
        assertEquals("def greet(name):\n    ", result?.text)
        assertEquals(new.length + 4, result?.cursor)
    }

    @Test
    fun nestedBlockPreservesOuterIndent() {
        val old = "    if ready:"
        val new = "$old\n"
        val result = PythonIndent.afterNewline(old, new, new.length)
        assertEquals("    if ready:\n        ", result?.text)
    }

    @Test
    fun ordinaryLineKeepsIndentWithoutAddingMore() {
        val old = "    value = compute()"
        val new = "$old\n"
        val result = PythonIndent.afterNewline(old, new, new.length)
        assertEquals("    value = compute()\n    ", result?.text)
    }

    @Test
    fun topLevelLineGetsNoIndent() {
        val old = "x = 1"
        val new = "$old\n"
        val result = PythonIndent.afterNewline(old, new, new.length)
        assertEquals("x = 1\n", result?.text)
        assertEquals(new.length, result?.cursor)
    }

    @Test
    fun blankLineGetsNoStaleIndent() {
        val old = "    "
        val new = "$old\n"
        val result = PythonIndent.afterNewline(old, new, new.length)
        assertEquals("    \n", result?.text)
    }

    @Test
    fun commentEndingWithColonDoesNotIndent() {
        val old = "# note:"
        val new = "$old\n"
        val result = PythonIndent.afterNewline(old, new, new.length)
        assertEquals("# note:\n", result?.text)
    }

    @Test
    fun multiLinePasteIsNeverRewritten() {
        val old = "if x:"
        val new = "$old\n\n"
        assertNull(PythonIndent.afterNewline(old, new, new.length))
    }

    @Test
    fun ordinaryCharacterInsertionIsNotIndentation() {
        val old = "if x:"
        val new = "if x:y"
        assertNull(PythonIndent.afterNewline(old, new, new.length))
    }

    @Test
    fun midLinePasteWithNewlineIsNotTreatedAsEnter() {
        val old = "if x:y"
        val new = "if x:\ny"
        val result = PythonIndent.afterNewline(old, new, 6)
        assertEquals("if x:\n    y", result?.text)
        assertEquals(10, result?.cursor)
    }

    @Test
    fun otherCodeKeepsExistingIndentButDoesNotUsePythonColonOrHashRules() {
        val old = "        console.log(value);"
        val new = "$old\n"
        val result = PythonIndent.afterNewline(old, new, new.length, pythonMode = false)
        assertEquals("$old\n        ", result?.text)
        assertEquals(new.length + 8, result?.cursor)
        val label = "        done:"
        val labelNewline = "$label\n"
        assertEquals(labelNewline + "        ",
            PythonIndent.afterNewline(label, labelNewline, labelNewline.length, pythonMode = false)?.text)
        assertEquals("let x = 1\n", PythonIndent.afterNewline("let x = 1", "let x = 1\n", 10, pythonMode = false)?.text)
    }

    @Test
    fun enterAtLineEndWhereANewlineAlreadyExistsStillAddsIndent() {
        val old = "if a == 10:\n     print('10입니다.')\n     print('다음 줄')"
        val cursor = old.indexOf('\n', old.indexOf("print('10입니다.')"))
        val new = old.replaceRange(cursor, cursor, "\n")
        val result = PythonIndent.afterNewline(old, new, cursor + 1)
        val expected = old.replaceRange(cursor, cursor, "\n     ")
        assertEquals(expected, result?.text)
        assertEquals(cursor + 6, result?.cursor)
    }
}
