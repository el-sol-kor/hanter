package com.moa.terminal.terminal

import java.util.Base64

enum class AgentSignalSource { CLAUDE_CODE, ANTIGRAVITY }

enum class AgentSignalKind {
    CLAUDE_PERMISSION_REQUEST,
    CLAUDE_NOTIFICATION,
    CLAUDE_PRE_COMPACT,
    CLAUDE_STOP,
    AGY_WORKING,
    AGY_IDLE,
    AGY_BLOCKED,
    AGY_DONE,
    AGY_ERROR,
    AGY_CLEAR
}

data class AgentSignal(
    val source: AgentSignalSource,
    val kind: AgentSignalKind,
    /** Human-readable reason supplied by the agent, already stripped of control characters. */
    val reason: String?,
    /** OSC 7501 blocked sub-kind (permission/question/auth), when supplied. */
    val detailKind: String? = null
)

/**
 * Parsers for agent-originated terminal notifications. This is deliberately independent of the
 * Android notification layer so protocol edge cases can be unit tested without a device.
 */
object AgentProtocolParser {
    private val claudeTitle = Regex("""^Claude Code\s*[·:|-]\s*(PermissionRequest|PreCompact|Notification|Stop)\b""")

    /** [data] is the OSC payload after "ESC ]" and before BEL/ST, for example "7501;state=done". */
    fun parseOsc(data: String): AgentSignal? {
        if (data.length > 12_000) return null
        return when {
            data.startsWith("7501;") -> parseProgramStatus(data.substring(5))
            data.startsWith("777;") -> parseOsc777(data.substring(4))
            else -> null
        }
    }

    /**
     * Program Status Protocol root report. We alert only on Antigravity's blocked/done/error.
     * working/idle/clear are returned so the caller can reset its transition tracking silently.
     */
    fun parseProgramStatus(body: String): AgentSignal? {
        var state: String? = null
        var app: String? = null
        var kind: String? = null
        var message: String? = null
        var sawRecordId = false
        for (part in body.split(':')) {
            val eq = part.indexOf('=')
            if (eq <= 0) continue
            val key = part.substring(0, eq).trim()
            val value = part.substring(eq + 1).trim()
            if (key.length > 16) return null
            when (key) {
                "state" -> state = value
                "app" -> app = value
                "kind" -> kind = value
                "msg" -> message = decodeStatusText(value, 2048)?.takeIf { it.isNotEmpty() } ?: return null
                "id" -> if (value.isNotEmpty()) sawRecordId = true
            }
        }
        // Child records describe subagents/tasks, not the top-level conversation state.
        if (sawRecordId) return null
        val normalizedApp = app?.lowercase().orEmpty()
        if (!normalizedApp.startsWith("antigravity") && normalizedApp != "agy") return null
        val signalKind = when (state) {
            "working" -> AgentSignalKind.AGY_WORKING
            "idle" -> AgentSignalKind.AGY_IDLE
            "blocked" -> AgentSignalKind.AGY_BLOCKED
            "done" -> AgentSignalKind.AGY_DONE
            "error" -> AgentSignalKind.AGY_ERROR
            "clear" -> AgentSignalKind.AGY_CLEAR
            else -> return null
        }
        return AgentSignal(
            source = AgentSignalSource.ANTIGRAVITY,
            kind = signalKind,
            reason = message,
            detailKind = kind?.takeIf { it in setOf("permission", "question", "auth") }
        )
    }

    /**
     * OSC 777 as emitted by tools/hanter-claude-hook.py:
     * ESC ] 777 ; notify ; "Claude Code · <event>" ; <reason> BEL
     */
    private fun parseOsc777(body: String): AgentSignal? {
        val parts = body.split(';', limit = 3)
        if (parts.size < 3 || parts[0] != "notify") return null
        val event = claudeTitle.find(parts[1].trim())?.groupValues?.getOrNull(1) ?: return null
        val kind = when (event) {
            "PermissionRequest" -> AgentSignalKind.CLAUDE_PERMISSION_REQUEST
            "Notification" -> AgentSignalKind.CLAUDE_NOTIFICATION
            "PreCompact" -> AgentSignalKind.CLAUDE_PRE_COMPACT
            "Stop" -> AgentSignalKind.CLAUDE_STOP
            else -> return null
        }
        return AgentSignal(AgentSignalSource.CLAUDE_CODE, kind, sanitizeAgentText(parts[2]))
    }

    private fun decodeStatusText(encoded: String, maxDecodedBytes: Int): String? {
        if (encoded.isEmpty() || encoded.length > 2732) return null
        return try {
            val bytes = Base64.getDecoder().decode(encoded)
            if (bytes.size > maxDecodedBytes) null
            else sanitizeAgentText(String(bytes, Charsets.UTF_8)) ?: ""
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    /** Notification text is untrusted terminal output: normalize whitespace and drop controls/bidi. */
    fun sanitizeAgentText(raw: String?, maxCodePoints: Int = 320): String? {
        if (raw.isNullOrEmpty()) return null
        val out = StringBuilder()
        var codePoints = 0
        var pendingSpace = false
        var i = 0
        while (i < raw.length && codePoints < maxCodePoints) {
            val cp = raw.codePointAt(i)
            i += Character.charCount(cp)
            if (Character.isWhitespace(cp) || Character.isSpaceChar(cp)) {
                if (out.isNotEmpty()) pendingSpace = true
                continue
            }
            val type = Character.getType(cp)
            if (type == Character.CONTROL.toInt() || type == Character.FORMAT.toInt() ||
                type == Character.SURROGATE.toInt() || type == Character.UNASSIGNED.toInt() ||
                type == Character.PRIVATE_USE.toInt()
            ) continue
            if (pendingSpace) {
                out.append(' ')
                pendingSpace = false
            }
            out.appendCodePoint(cp)
            codePoints++
        }
        return out.toString().trim().takeIf { it.isNotEmpty() }
    }
}
