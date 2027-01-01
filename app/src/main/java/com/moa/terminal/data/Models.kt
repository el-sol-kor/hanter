package com.moa.terminal.data

import java.util.Locale
import java.util.UUID

enum class AppLanguage(val code: String) {
    KO("ko"),
    EN("en")
}

fun resolveAppLanguage(code: String): AppLanguage = when (code.lowercase(Locale.ROOT)) {
    "ko" -> AppLanguage.KO
    "en" -> AppLanguage.EN
    else -> if (Locale.getDefault().language.equals("ko", ignoreCase = true)) AppLanguage.KO else AppLanguage.EN
}

data class HostConfig(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val address: String,
    val port: Int = 22,
    val username: String,
    val password: String
)

data class SnippetItem(
    val hostId: String,
    val title: String = "",
    val command: String = ""
)

data class Snippet(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val items: List<SnippetItem>
)

object TerminalDefaults {
    const val TMUX_PREFIX_LABEL = "Ctrl+B"
    const val TMUX_PREFIX_BYTE = 0x02
    const val FONT_SIZE_SP = 15
    const val MIN_FONT_SIZE_SP = 11
    const val MAX_FONT_SIZE_SP = 24
}

/** Terminal font size, WakeLock timeout mode, UI language, and opt-in tmux notification bridge. */
data class AppSettings(
    val fontSizeSp: Int = TerminalDefaults.FONT_SIZE_SP,
    val unlimitedWakeLock: Boolean = false,
    val languageCode: String = "", // "" = system default (ko -> KO, others -> EN), "ko", "en"
    val tmuxNotificationBridgeEnabled: Boolean = false
)
