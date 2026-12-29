package com.moa.terminal.terminal

/**
 * Extracts agent notifications from a raw pane-output stream. Used for tmux's pipe-pane bridge
 * because released tmux versions (through 3.8) consume OSC 7501 instead of forwarding it.
 */
class AgentOscStreamParser {
    private var state = TEXT
    private val buffer = StringBuilder()

    fun feed(chars: CharArray, length: Int): List<AgentSignal> {
        var found: MutableList<AgentSignal>? = null
        for (i in 0 until length) {
            val c = chars[i]
            when (state) {
                TEXT -> if (c == '\u001b') state = ESC
                ESC -> when (c) {
                    ']' -> {
                        buffer.setLength(0)
                        state = OSC
                    }
                    '\u001b' -> state = ESC
                    else -> state = TEXT
                }
                OSC -> when (c) {
                    '\u0007' -> {
                        AgentProtocolParser.parseOsc(buffer.toString())?.let {
                            if (found == null) found = ArrayList(1)
                            found!!.add(it)
                        }
                        state = TEXT
                    }
                    '\u001b' -> state = OSC_ESC
                    '\u0018', '\u001a' -> state = TEXT
                    else -> if (buffer.length < MAX_OSC_CHARS) buffer.append(c)
                }
                OSC_ESC -> {
                    if (c == '\\') {
                        AgentProtocolParser.parseOsc(buffer.toString())?.let {
                            if (found == null) found = ArrayList(1)
                            found!!.add(it)
                        }
                        state = TEXT
                    } else if (c == ']') {
                        buffer.setLength(0)
                        state = OSC
                    } else {
                        state = ESC
                    }
                }
            }
        }
        return found ?: emptyList()
    }

    private companion object {
        const val TEXT = 0
        const val ESC = 1
        const val OSC = 2
        const val OSC_ESC = 3
        const val MAX_OSC_CHARS = 12_000
    }
}
