package com.moa.terminal.editor

data class IndentResult(val text: String, val cursor: Int)

/**
 * Minimal, predictable automatic indentation for source-code files.
 * It only reacts to a single newly typed newline and preserves the previous line's indentation.
 * Python additionally gets one unit after a block-opening colon. Existing lines are never rewritten.
 */
object PythonIndent {
    const val UNIT = "    "

    fun afterNewline(
        oldText: String,
        newText: String,
        newCursor: Int,
        pythonMode: Boolean = true
    ): IndentResult? {
        // Compare at the reported caret rather than with a longest-common-prefix diff. When Enter
        // is pressed at the end of a line that already has a following newline, the inserted and
        // existing newlines are identical: a prefix diff consumes one of them and wrongly reports
        // "no newline inserted", which was why mid-file Python lines never got auto-indentation.
        val newlineIndex = newCursor - 1
        if (newlineIndex !in 0 until newText.length || newText[newlineIndex] != '\n') return null
        if (newText.removeRange(newlineIndex, newlineIndex + 1) != oldText) {
            // A predictive IME may deliver ordinary characters and the final newline in one
            // commit. Keep the original prefix/suffix proof for that batch case; the direct
            // single-character check above handles a newline in front of an existing newline.
            if (oldText.length > newText.length) return null
            var prefix = 0
            val maxPrefix = minOf(oldText.length, newText.length)
            while (prefix < maxPrefix && oldText[prefix] == newText[prefix]) prefix++
            var suffix = 0
            while (suffix < oldText.length - prefix &&
                oldText[oldText.length - 1 - suffix] == newText[newText.length - 1 - suffix]
            ) suffix++
            if (oldText.length - prefix - suffix != 0) return null
            val inserted = newText.substring(prefix, newText.length - suffix)
            if (!inserted.endsWith('\n') || inserted.count { it == '\n' } != 1) return null
            if (newCursor != prefix + inserted.length) return null
        }

        val beforeNewline = newText.substring(0, newlineIndex)
        val lineStart = beforeNewline.lastIndexOf('\n') + 1
        val previousLine = beforeNewline.substring(lineStart)
        if (previousLine.isBlank()) return IndentResult(newText, newCursor)
        var indent = previousLine.takeWhile { it == ' ' || it == '\t' }
        val trimmed = previousLine.trimEnd()
        val trimmedStart = trimmed.trimStart()
        if (pythonMode && trimmed.endsWith(':') && !trimmedStart.startsWith("#")) {
            indent += UNIT
        }
        if (indent.isEmpty()) return IndentResult(newText, newCursor)
        val modified = newText.substring(0, newCursor) + indent + newText.substring(newCursor)
        return IndentResult(modified, newCursor + indent.length)
    }
}
