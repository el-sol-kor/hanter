package com.moa.terminal.terminal

import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentSignalTest {
    private fun b64(text: String): String = Base64.getEncoder().encodeToString(text.toByteArray(Charsets.UTF_8))
    private fun esc(): Char = '\u001b'

    @Test
    fun parsesAgyBlockedDoneAndErrorWithDecodedReasonsAndKind() {
        val blocked = AgentProtocolParser.parseOsc(
            "7501;state=blocked:kind=permission:app=antigravity:msg=${b64("Approve Bash?")}"
        )!!
        assertEquals(AgentSignalKind.AGY_BLOCKED, blocked.kind)
        assertEquals("permission", blocked.detailKind)
        assertEquals("Approve Bash?", blocked.reason)

        val done = AgentProtocolParser.parseOsc(
            "7501;state=done:app=antigravity:msg=${b64("You chose Red!\nDone.")}"
        )!!
        assertEquals(AgentSignalKind.AGY_DONE, done.kind)
        assertEquals("You chose Red! Done.", done.reason)

        val error = AgentProtocolParser.parseOsc(
            "7501;state=error:app=antigravity:msg=${b64("Provider unavailable")}"
        )!!
        assertEquals(AgentSignalKind.AGY_ERROR, error.kind)
        assertEquals("Provider unavailable", error.reason)
    }

    @Test
    fun ignoresUnrelatedProgramsAndMalformedStatus() {
        assertNull(AgentProtocolParser.parseOsc("7501;state=done:app=someone-else"))
        assertNull(AgentProtocolParser.parseOsc("7501;state=done:app=antigravity:msg=not-base64!"))
        assertNull(AgentProtocolParser.parseOsc("7501;state=unknown:app=antigravity"))
        assertNull(AgentProtocolParser.parseOsc("7501;state=done:app=antigravity:id=subagent:msg=${b64("child")}"))
    }

    @Test
    fun parsesAllClaudeEventsIncludingSemicolonsInReason() {
        val events = mapOf(
            "PermissionRequest" to AgentSignalKind.CLAUDE_PERMISSION_REQUEST,
            "Notification" to AgentSignalKind.CLAUDE_NOTIFICATION,
            "PreCompact" to AgentSignalKind.CLAUDE_PRE_COMPACT,
            "Stop" to AgentSignalKind.CLAUDE_STOP
        )
        for ((event, kind) in events) {
            val parsed = AgentProtocolParser.parseOsc("777;notify;Claude Code · $event;Bash: run; compare a;b")!!
            assertEquals(kind, parsed.kind)
            assertEquals(AgentSignalSource.CLAUDE_CODE, parsed.source)
            assertEquals("Bash: run; compare a;b", parsed.reason)
        }
        assertNull(AgentProtocolParser.parseOsc("777;notify;Some other app;hello"))
    }

    @Test
    fun stripsControlAndBidiCharactersFromNotificationReason() {
        val dirty = "  approve\u001b[31m\u202E\u0007 deploy\nnow  "
        assertEquals("approve[31m deploy now", AgentProtocolParser.sanitizeAgentText(dirty))
        assertNull(AgentProtocolParser.sanitizeAgentText("\u202E\u0007"))
    }

    @Test
    fun terminalEmulatorAcceptsRawAndTmxWrappedStatusSequences() {
        val emulator = TerminalEmulator(80, 24)
        val received = ArrayList<AgentSignal>()
        emulator.onAgentSignal = { received.add(it) }
        val inner = "${esc()}]7501;state=done:app=antigravity:msg=${b64("All checks passed")}${esc()}\\"
        emulator.feed(inner)
        assertEquals(1, received.size)
        assertEquals(AgentSignalKind.AGY_DONE, received[0].kind)
        assertEquals("All checks passed", received[0].reason)

        // tmux DCS passthrough: ESC P tmux; <inner with every ESC doubled> ESC backslash
        val doubled = inner.replace("\u001b", "\u001b\u001b")
        val wrapped = "${esc()}Ptmux;$doubled${esc()}\\"
        emulator.feed(wrapped)
        assertEquals(2, received.size)
        assertEquals("All checks passed", received[1].reason)
        val screen = emulator.snapshot().lines.joinToString("") { line ->
            line.cells.joinToString("") { it?.text ?: "" }
        }
        assertFalse(screen.contains("7501"))
        assertFalse(screen.contains("All checks passed"))
    }

    @Test
    fun rawPaneBridgeParserHandlesSplitWritesAndKeepsMultipleEvents() {
        val parser = AgentOscStreamParser()
        val first = "${esc()}]7501;state=working:app=antigravity\u0007plain"
        val second = "${esc()}]7501;state=error:app=antigravity:msg=${b64("Network down")}${esc()}\\"
        val all = first + second
        val found = ArrayList<AgentSignal>()
        for (piece in listOf(all.substring(0, 17), all.substring(17, 73), all.substring(73))) {
            found += parser.feed(piece.toCharArray(), piece.length)
        }
        assertEquals(listOf(AgentSignalKind.AGY_WORKING, AgentSignalKind.AGY_ERROR), found.map { it.kind })
        assertEquals("Network down", found.last().reason)
        assertTrue(found.first().reason == null)
    }
}
