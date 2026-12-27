package com.moa.terminal.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.moa.terminal.MoaViewModel
import com.moa.terminal.TabConnectionState
import com.moa.terminal.TerminalSession
import com.moa.terminal.data.TerminalDefaults
import com.moa.terminal.terminal.TerminalView
import kotlin.math.abs

private enum class TmuxSpecial { NORMAL, RENAME_WINDOW, KILL_PANE, KILL_WINDOW, COPY_MODE, COMMAND_PROMPT }

private data class TmuxAction(
    val label: String,
    val hint: String,
    val badge: String,
    val keys: String,
    val special: TmuxSpecial = TmuxSpecial.NORMAL
)

private fun prefixOf(): String = TerminalDefaults.TMUX_PREFIX_BYTE.toChar().toString()

private fun sendTmuxKeys(vm: MoaViewModel, session: TerminalSession, keys: String): Boolean {
    if (session.state != TabConnectionState.CONNECTED) {
        vm.emitMessage(AppLocale.strings.tmuxNeedConnected)
        return false
    }
    vm.sendSessionRaw(session, prefixOf() + keys)
    return true
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TmuxControlSheet(vm: MoaViewModel, session: TerminalSession, onDismiss: () -> Unit) {
    val s = LocalStrings.current
    val wideIntro = LocalConfiguration.current.screenWidthDp >= 800
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var renameOpen by remember { mutableStateOf(false) }
    var commandOpen by remember { mutableStateOf(false) }

    val paneActions = remember(s) {
        val activePane = if (s.isKorean) "선택한 팬" else "active pane"
        listOf(
            TmuxAction(s.tmuxSplitRight, "\u200b%", "┃", "%"),
            TmuxAction(s.tmuxSplitDown, "\u200b\"", "━", "\""),
            TmuxAction(s.tmuxNewWindow, "\u200bc", "＋", "c"),
            TmuxAction(s.tmuxRenameWindow, "\u200b,", "✎", ",", TmuxSpecial.RENAME_WINDOW),
            TmuxAction(s.tmuxZoomPane, "\u200bz", "⤢", "z"),
            TmuxAction(s.tmuxKillPane, "\u200bx", "✕", "x", TmuxSpecial.KILL_PANE),
            TmuxAction(s.tmuxKillWindow, "\u200b&", "⊠", "&", TmuxSpecial.KILL_WINDOW),
            TmuxAction(s.tmuxNextPane, "\u200bo", "◎", "o"),
            TmuxAction(s.tmuxLastPane, "\u200b;", "↩", ";"),
            TmuxAction(s.tmuxSwapPrev, "\u200b{ · $activePane", "⇄", "{"),
            TmuxAction(s.tmuxSwapNext, "\u200b} · $activePane", "⇄", "}"),
            TmuxAction(s.tmuxRotatePanes, "\u200bCtrl+O", "↻", "\u000f"),
            TmuxAction(s.tmuxNextLayout, "\u200bSpace", "▥", " "),
            TmuxAction(s.tmuxBreakPane, "\u200b!", "⧉", "!"),
            TmuxAction(s.tmuxPrevWindow, "\u200bp", "◀", "p"),
            TmuxAction(s.tmuxNextWindow, "\u200bn", "▶", "n"),
            TmuxAction(s.tmuxLastWindow, "\u200bl", "↩", "l"),
            TmuxAction(s.tmuxChooseTree, "\u200bw", "☰", "w"),
            TmuxAction(s.tmuxFindWindow, "\u200bf", "⌕", "f")
        )
    }
    val bufferActions = remember(s) {
        listOf(
            TmuxAction(s.tmuxCopyMode, s.tmuxCopyModeHint, "⌁", "[", TmuxSpecial.COPY_MODE),
            TmuxAction(s.tmuxPasteBuffer, s.tmuxPasteBufferHint, "▤", "]"),
            TmuxAction(s.tmuxListBuffers, "\u200b=", "≣", "="),
            TmuxAction(s.tmuxDeleteBuffer, "\u200b-", "－", "-")
        )
    }
    val sessionActions = remember(s) {
        listOf(
            TmuxAction(s.tmuxSessionList, "\u200bs", "▦", "s"),
            TmuxAction(s.tmuxDetach, "\u200bd", "⇱", "d"),
            TmuxAction(s.tmuxClock, "\u200bt", "◷", "t"),
            TmuxAction(s.tmuxShowMessages, "\u200b~", "…", "~"),
            TmuxAction(s.tmuxListKeys, "\u200b?", "?", "?"),
            TmuxAction(s.tmuxCommandPrompt, s.tmuxCommandPromptHint, ">_", "", TmuxSpecial.COMMAND_PROMPT)
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MoaSurface,
        contentColor = MoaText,
        dragHandle = {
            Box(Modifier.padding(top = 10.dp, bottom = 4.dp).size(width = 40.dp, height = 4.dp).clip(RoundedCornerShape(2.dp)).background(MoaFaint))
        }
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, bottom = 28.dp)
        ) {
            Text(
                s.tmuxSheetIntro,
                color = MoaText,
                fontSize = if (wideIntro) 10.5.sp else 9.5.sp,
                lineHeight = 16.sp,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
            )
            Spacer(Modifier.height(14.dp))

            ActionSection(s.tmuxSectionPanes, paneActions) { action ->
                when (action.special) {
                    TmuxSpecial.NORMAL -> if (sendTmuxKeys(vm, session, action.keys)) onDismiss()
                    TmuxSpecial.RENAME_WINDOW -> renameOpen = true
                    TmuxSpecial.KILL_PANE, TmuxSpecial.KILL_WINDOW ->
                        if (sendTmuxKeys(vm, session, action.keys)) onDismiss()
                    TmuxSpecial.COPY_MODE -> {
                        if (sendTmuxKeys(vm, session, "[")) {
                            session.copyMode = true
                            onDismiss()
                        }
                    }
                    TmuxSpecial.COMMAND_PROMPT -> commandOpen = true
                }
            }
            Spacer(Modifier.height(14.dp))
            ActionSection(s.tmuxSectionBuffer, bufferActions) { action ->
                when (action.special) {
                    TmuxSpecial.COPY_MODE -> {
                        if (sendTmuxKeys(vm, session, "[")) {
                            session.copyMode = true
                            onDismiss()
                        }
                    }
                    else -> if (sendTmuxKeys(vm, session, action.keys)) onDismiss()
                }
            }
            Spacer(Modifier.height(14.dp))
            ActionSection(s.tmuxSectionSession, sessionActions) { action ->
                when (action.special) {
                    TmuxSpecial.COMMAND_PROMPT -> commandOpen = true
                    else -> if (sendTmuxKeys(vm, session, action.keys)) onDismiss()
                }
            }
        }
    }

    if (renameOpen) {
        TmuxTextPromptDialog(
            title = s.tmuxRenameDialogTitle,
            description = s.tmuxRenameDialogDesc,
            placeholder = s.tmuxRenameDialogPlaceholder,
            confirmLabel = s.change,
            onDismiss = { renameOpen = false },
            onConfirm = { text ->
                renameOpen = false
                if (text.isNotBlank() && sendTmuxKeys(vm, session, "," + text + "\r")) onDismiss()
            }
        )
    }
    if (commandOpen) {
        TmuxTextPromptDialog(
            title = s.tmuxCommandDialogTitle,
            description = s.tmuxCommandDialogDesc,
            placeholder = "split-window -h -c '#{pane_current_path}'",
            confirmLabel = s.execute,
            onDismiss = { commandOpen = false },
            onConfirm = { text ->
                commandOpen = false
                val cmd = text.trim()
                if (cmd.isNotEmpty() && sendTmuxKeys(vm, session, ":" + cmd + "\r")) onDismiss()
            }
        )
    }
}

@Composable
private fun ActionSection(title: String, actions: List<TmuxAction>, onClick: (TmuxAction) -> Unit) {
    Text(title, color = MoaMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 2.dp, bottom = 7.dp))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        actions.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { action ->
                    TmuxActionButton(action, Modifier.weight(1f)) { onClick(action) }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun TmuxActionButton(action: TmuxAction, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(
        modifier = modifier.clip(RoundedCornerShape(15.dp)).clickable(onClick = onClick),
        shape = RoundedCornerShape(15.dp),
        color = MoaPanel,
        border = BorderStroke(1.dp, MoaBorder)
    ) {
        Row(Modifier.heightIn(min = 58.dp).padding(horizontal = 11.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(MoaTeal.copy(alpha = 0.1f)), contentAlignment = Alignment.Center) {
                Text(action.badge, color = MoaTealBright, fontWeight = FontWeight.Bold, fontSize = if (action.badge.length > 1) 13.sp else 18.sp, maxLines = 1)
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(action.label, color = MoaText, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (action.hint.isNotEmpty()) {
                    Text(action.hint, color = MoaFaint, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
fun DragPad(
    modifier: Modifier,
    title: String,
    subtitle: String,
    accent: Color,
    threshold: Dp = 38.dp,
    onStep: (Int) -> Unit
) {
    val latest by rememberUpdatedState(onStep)
    val thresholdPx = with(LocalDensity.current) { threshold.toPx() }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(MoaBg)
            .border(1.dp, accent.copy(alpha = 0.32f), RoundedCornerShape(16.dp))
            .pointerInput(thresholdPx) {
                var accX = 0f
                var accY = 0f
                detectDragGestures(
                    onDragStart = {
                        accX = 0f
                        accY = 0f
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        accX += dragAmount.x
                        accY += dragAmount.y
                        var guard = 0
                        while ((abs(accX) >= thresholdPx || abs(accY) >= thresholdPx) && guard++ < 8) {
                            val horizontal = abs(accX) >= abs(accY)
                            if (horizontal) {
                                val dir = if (accX > 0) TerminalView.DIRECTION_RIGHT else TerminalView.DIRECTION_LEFT
                                accX -= if (dir == TerminalView.DIRECTION_RIGHT) thresholdPx else -thresholdPx
                                accY = 0f
                                latest(dir)
                            } else {
                                val dir = if (accY > 0) TerminalView.DIRECTION_DOWN else TerminalView.DIRECTION_UP
                                accY -= if (dir == TerminalView.DIRECTION_DOWN) thresholdPx else -thresholdPx
                                accX = 0f
                                latest(dir)
                            }
                        }
                    }
                )
            }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, color = MoaText, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            Spacer(Modifier.height(3.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("←", color = accent, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text("↑", color = accent, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text("↓", color = accent, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text("→", color = accent, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            }
            Spacer(Modifier.height(3.dp))
            Text(subtitle, color = MoaMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun TmuxTextPromptDialog(
    title: String,
    description: String,
    placeholder: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    val s = LocalStrings.current
    var text by remember { mutableStateOf("") }
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(22.dp), color = MoaSurface, border = BorderStroke(1.dp, MoaBorder)) {
            Column(Modifier.padding(20.dp)) {
                Text(title, color = MoaText, fontWeight = FontWeight.Bold, fontSize = 19.sp)
                Spacer(Modifier.height(6.dp))
                Text(description, color = MoaMuted, fontSize = 13.sp, lineHeight = 19.sp)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(500).replace("\n", "") },
                    placeholder = { Text(placeholder, fontSize = 13.sp) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(13.dp)
                )
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text(s.cancel) }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = { onConfirm(text) },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MoaTeal, contentColor = Color(0xFF0A0A0A))
                    ) { Text(confirmLabel, fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}

@Composable
private fun CopyPaletteButton(label: String, accent: Boolean = false, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = if (accent) MoaTeal else MoaSurfaceHigh,
        border = BorderStroke(1.dp, if (accent) MoaTeal else MoaBorder)
    ) {
        Text(
            label,
            color = if (accent) Color(0xFF0A0A0A) else MoaText,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
        )
    }
}

@Composable
fun CopyModePalette(vm: MoaViewModel, session: TerminalSession) {
    val s = LocalStrings.current
    var searchOpen by remember { mutableStateOf(false) }
    fun sendRaw(text: String) {
        if (session.state == TabConnectionState.CONNECTED) vm.sendSessionRaw(session, text)
    }
    Surface(
        modifier = Modifier.fillMaxWidth().padding(8.dp),
        shape = RoundedCornerShape(18.dp),
        color = MoaPanel.copy(alpha = 0.97f),
        border = BorderStroke(1.dp, MoaTeal.copy(alpha = 0.42f)),
        shadowElevation = 8.dp
    ) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.clip(RoundedCornerShape(7.dp)).background(MoaTeal.copy(alpha = 0.15f)).padding(horizontal = 8.dp, vertical = 3.dp)) {
                    Text(s.copyModeBadge, color = MoaTealBright, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
                Spacer(Modifier.width(8.dp))
                Text(s.copyModeHint, color = MoaMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                TextButton(onClick = {
                    sendRaw("q")
                    session.copyMode = false
                }) { Text(s.copyModeExit, color = MoaMuted, fontSize = 12.sp) }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DragPad(
                    modifier = Modifier.width(128.dp).height(70.dp),
                    title = s.copyModeCursorMove,
                    subtitle = s.copyModeDrag,
                    accent = MoaTeal,
                    threshold = 24.dp
                ) { direction ->
                    val letter = when (direction) {
                        TerminalView.DIRECTION_UP -> 'A'
                        TerminalView.DIRECTION_DOWN -> 'B'
                        TerminalView.DIRECTION_RIGHT -> 'C'
                        else -> 'D'
                    }
                    sendRaw("\u001b[$letter")
                }
                Row(
                    modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CopyPaletteButton(s.copyModeToggleSelect) { sendRaw(" ") }
                    CopyPaletteButton(s.copyModeCopyAndExit, accent = true) {
                        sendRaw("\r")
                        session.copyMode = false
                        vm.emitMessage(s.copyModeCopiedMsg)
                    }
                    CopyPaletteButton("PgUp") { sendRaw("\u001b[5~") }
                    CopyPaletteButton("PgDn") { sendRaw("\u001b[6~") }
                    CopyPaletteButton(s.copyModeSearch) { searchOpen = true }
                    CopyPaletteButton(s.copyModeLineStart) { sendRaw("0") }
                    CopyPaletteButton(s.copyModeLineEnd) { sendRaw("$") }
                }
            }
        }
    }
    if (searchOpen) {
        TmuxTextPromptDialog(
            title = s.copyModeSearchDialogTitle,
            description = s.copyModeSearchDialogDesc,
            placeholder = s.copyModeSearchPlaceholder,
            confirmLabel = s.copyModeSearch,
            onDismiss = { searchOpen = false },
            onConfirm = { query ->
                searchOpen = false
                val q = query.replace("\r", "").replace("\n", "")
                if (q.isNotEmpty()) sendRaw("/" + q + "\r")
            }
        )
    }
}
