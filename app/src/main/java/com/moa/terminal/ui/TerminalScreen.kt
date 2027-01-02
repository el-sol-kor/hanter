package com.moa.terminal.ui

import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import com.moa.terminal.MainDestination
import com.moa.terminal.MoaViewModel
import com.moa.terminal.TabConnectionState
import com.moa.terminal.TerminalSession
import com.moa.terminal.data.TerminalDefaults
import com.moa.terminal.terminal.TerminalView
import com.moa.terminal.terminal.TerminalSnapshot
import com.moa.terminal.terminal.TmuxLayout
import com.moa.terminal.terminal.TmuxDividerAxis
import com.moa.terminal.terminal.TmuxLayoutDetector
import com.moa.terminal.terminal.tmuxRestoreTwoPaneCommand
import com.moa.terminal.terminal.tmuxTwoPaneMatches
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.roundToInt

private const val TMUX_RESTORE_TAG = "MoaTmuxRestore"
private data class TmuxRestoreRequest(
    val revision: Int,
    val target: TmuxLayout,
    val ptySerialBefore: Long,
    val outputBefore: Long,
    val inputRevision: Int
)
private fun tmuxLayoutKey(layout: TmuxLayout): String = buildString {
    append(layout.cols).append('x').append(layout.rows).append('|')
    for (p in layout.panes) append(p.left).append(',').append(p.top).append(',')
        .append(p.right).append(',').append(p.bottom).append(';')
}
private fun tmuxLayoutDescription(layout: TmuxLayout): String =
    "panes=" + layout.panes.joinToString(" ") { "[${it.left},${it.top}-${it.right},${it.bottom}]" } +
        " dividers=" + layout.dividers.joinToString(" ") { "${it.axis}@${it.index}[${it.start}..${it.end}]" }
private fun tmuxPromptLine(snapshot: TerminalSnapshot): String {
    val line = snapshot.lines.getOrNull(snapshot.rows - 1) ?: return ""
    return buildString {
        for (cell in line.cells) {
            if (cell != null && cell.width != 0) append(cell.text)
        }
    }
}

@Composable
fun TerminalScreen(vm: MoaViewModel, wide: Boolean, imeVisible: Boolean) {
    val tabs = vm.tabs
    // SnapshotStateList reordering is not always enough to move already-composed keyed FlowRow
    // children on this Compose version. The revision key forces the visual list to be rebuilt in
    // the same order as the ViewModel's live sessions.
    val orderedTabs = remember(vm.tabOrderRevision, tabs.size) { tabs.toList() }
    val active = orderedTabs.firstOrNull { it.id == vm.activeTabId } ?: orderedTabs.firstOrNull()
    if (active == null) {
        EmptyTerminalScreen(vm)
        return
    }

    var terminalView by remember(active.id) { mutableStateOf<TerminalView?>(null) }
    // One automatic focus request per actual AndroidView instance. This runs when the view is
    // delivered to update, which is reliable even if CONNECTED beat first layout on a slow host.
    val autoFocusedView = remember(active.id) { arrayOfNulls<TerminalView>(1) }
    var ctrlArmed by remember(active.id) { mutableStateOf(false) }
    var altArmed by remember(active.id) { mutableStateOf(false) }
    var tmuxOpen by remember(active.id) { mutableStateOf(false) }
    var tmuxStatusDetected by remember(active.id) {
        mutableStateOf(TmuxLayoutDetector.hasStatusBar(active.emulator.snapshot()))
    }
    val tmuxDetectTrigger = remember(active.id) { Channel<Unit>(Channel.CONFLATED) }
    DisposableEffect(active.id, active.emulator) {
        val listener: () -> Unit = { tmuxDetectTrigger.trySend(Unit) }
        active.emulator.addChangeListener(listener)
        tmuxDetectTrigger.trySend(Unit)
        onDispose {
            active.emulator.removeChangeListener(listener)
        }
    }
    LaunchedEffect(active.id, active.emulator) {
        for (unused in tmuxDetectTrigger) {
            tmuxStatusDetected = TmuxLayoutDetector.hasStatusBar(active.emulator.snapshot())
            delay(120L)
        }
    }
    val showTmuxButton = active.state == TabConnectionState.CONNECTED &&
        (active.tmuxGesturesEnabled || tmuxStatusDetected)
    LaunchedEffect(showTmuxButton) {
        if (!showTmuxButton) tmuxOpen = false
    }
    LaunchedEffect(active.id, active.state, tmuxStatusDetected, vm.settings.tmuxNotificationBridgeEnabled) {
        if (active.state == TabConnectionState.CONNECTED &&
            tmuxStatusDetected &&
            vm.settings.tmuxNotificationBridgeEnabled
        ) {
            vm.ensureTmuxNotifications(active)
        }
    }
    var tmuxRestoreTarget by remember(active.id) { mutableStateOf<TmuxLayout?>(null) }
    var tmuxTargetDirty by remember(active.id) { mutableStateOf(false) }
    var tmuxCaptureRevision by remember(active.id) { mutableStateOf(0) }
    var tmuxResizeRevision by remember(active.id) { mutableStateOf(0) }
    var tmuxInputRevision by remember(active.id) { mutableStateOf(0) }
    var tmuxRestoreRequest by remember(active.id) { mutableStateOf<TmuxRestoreRequest?>(null) }
    var tmuxCommandGuardUntil by remember(active.id) { mutableStateOf(0L) }
    LaunchedEffect(active.id, active.state) {
        if (active.state == TabConnectionState.ERROR) terminalView?.hideKeyboardOnly()
    }
    // Learn the user's stable split only after tmux has actually redrawn at a settled viewport.
    // Startup resizing and keyboard animations must never become the saved preference.
    LaunchedEffect(active.id, active.state, tmuxResizeRevision, tmuxInputRevision, tmuxCaptureRevision) {
        if (active.state != TabConnectionState.CONNECTED) return@LaunchedEffect
        if (tmuxRestoreTarget != null && !tmuxTargetDirty) return@LaunchedEffect
        val revisionAtStart = tmuxResizeRevision
        val inputAtStart = tmuxInputRevision
        delay(260L)
        if (active.state != TabConnectionState.CONNECTED || vm.activeTabId != active.id ||
            revisionAtStart != tmuxResizeRevision || inputAtStart != tmuxInputRevision) return@LaunchedEffect
        val view = terminalView ?: return@LaunchedEffect
        var lastOutput = -1L
        var lastKey: String? = null
        var stableSince = SystemClock.uptimeMillis()
        val started = stableSince
        while (isActive && SystemClock.uptimeMillis() - started < 1_500L) {
            delay(50L)
            if (active.state != TabConnectionState.CONNECTED || vm.activeTabId != active.id ||
                revisionAtStart != tmuxResizeRevision || inputAtStart != tmuxInputRevision) return@LaunchedEffect
            val now = SystemClock.uptimeMillis()
            val output = active.emulator.outputRevision
            val snapshot = view.terminalSnapshot() ?: continue
            val layout = TmuxLayoutDetector.detect(snapshot, active.tmuxGesturesEnabled, styledBordersOnly = true)
            if (layout == null || layout.panes.size != 2) {
                lastOutput = output
                lastKey = null
                stableSince = now
                continue
            }
            val key = tmuxLayoutKey(layout)
            if (output != lastOutput || key != lastKey) {
                lastOutput = output
                lastKey = key
                stableSince = now
            } else if (now - stableSince >= 200L) {
                tmuxRestoreTarget = layout
                tmuxTargetDirty = false
                Log.i(TMUX_RESTORE_TAG, "baseline learned ${layout.cols}x${layout.rows} ${tmuxLayoutDescription(layout)}")
                return@LaunchedEffect
            }
        }
        val finalLayout = view.terminalSnapshot()?.let { TmuxLayoutDetector.detect(it, active.tmuxGesturesEnabled, styledBordersOnly = true) }
        val styles = finalLayout?.let { l ->
            val snap = view.terminalSnapshot()
            l.dividers.joinToString(" ") { d ->
                val r = if (d.axis == TmuxDividerAxis.HORIZONTAL) d.index else (d.start + d.end) / 2
                val c = if (d.axis == TmuxDividerAxis.HORIZONTAL) (d.start + d.end) / 2 else d.index
                val cell = snap?.lines?.getOrNull(r)?.cells?.getOrNull(c)
                val style = cell?.style
                "${d.axis}@${d.index}:glyph=${cell?.text?.firstOrNull()?.code?.toString(16)} fg=${style?.fg?.toString(16)} bg=${style?.bg?.toString(16)} flags=${style?.flags}"
            }
        }
        Log.i(TMUX_RESTORE_TAG, "baseline not learned: ${finalLayout?.let(::tmuxLayoutDescription) ?: "no tmux layout"} samples=$styles")
    }
    LaunchedEffect(active.id, active.state, tmuxResizeRevision, tmuxInputRevision) {
        val request = tmuxRestoreRequest ?: return@LaunchedEffect
        Log.i(TMUX_RESTORE_TAG, "request rev=${request.revision} at ${active.emulator.cols}x${active.emulator.rows} saved=${request.target.cols}x${request.target.rows} ptyBefore=${request.ptySerialBefore} outBefore=${request.outputBefore} input=${request.inputRevision}")
        fun stillValid(): Boolean =
            active.state == TabConnectionState.CONNECTED &&
                vm.activeTabId == active.id &&
                request.revision == tmuxResizeRevision &&
                request.inputRevision == tmuxInputRevision
        if (!stillValid()) { Log.i(TMUX_RESTORE_TAG, "abort: stale before wait"); return@LaunchedEffect }
        val view = terminalView ?: run { Log.i(TMUX_RESTORE_TAG, "abort: no view"); return@LaunchedEffect }
        val conn = active.connection ?: run { Log.i(TMUX_RESTORE_TAG, "abort: no connection"); return@LaunchedEffect }
        if (view.hasUncommittedImeText()) { Log.i(TMUX_RESTORE_TAG, "abort: IME composing"); return@LaunchedEffect }

        // A previous automatic command cannot be recalled after it was written. Let it finish
        // and its redraw arrive before deciding whether another command is needed.
        val waitGuard = tmuxCommandGuardUntil - SystemClock.uptimeMillis()
        if (waitGuard > 0L) delay(waitGuard)
        if (!stillValid()) { Log.i(TMUX_RESTORE_TAG, "abort: stale after guard"); return@LaunchedEffect }
        if (view.hasUncommittedImeText()) { Log.i(TMUX_RESTORE_TAG, "abort: IME composing after guard"); return@LaunchedEffect }

        // SshShellSession debounces viewport sizes. Do not inspect or inject until the final
        // window-change has actually gone out and tmux has answered with a fresh redraw.
        var waitedForPty = 0L
        while (isActive && conn.ptyApplySerial <= request.ptySerialBefore && waitedForPty < 2_000L) {
            delay(40L)
            waitedForPty += 40L
        }
        if (conn.ptyApplySerial <= request.ptySerialBefore) {
            Log.i(TMUX_RESTORE_TAG, "timeout waiting pty apply serial=${conn.ptyApplySerial}")
            return@LaunchedEffect
        }
        if (!stillValid()) { Log.i(TMUX_RESTORE_TAG, "abort: stale after pty apply"); return@LaunchedEffect }

        val redrawStarted = SystemClock.uptimeMillis()
        var lastOutput = request.outputBefore
        var lastLayoutKey: String? = null
        var stableSince = redrawStarted
        var freshLayout = false
        while (isActive && SystemClock.uptimeMillis() - redrawStarted < 3_000L) {
            delay(50L)
            if (!stillValid()) { Log.i(TMUX_RESTORE_TAG, "abort: viewport changed while waiting redraw"); return@LaunchedEffect }
            if (view.hasUncommittedImeText()) { Log.i(TMUX_RESTORE_TAG, "abort: IME composing while waiting redraw"); return@LaunchedEffect }
            val now = SystemClock.uptimeMillis()
            val output = active.emulator.outputRevision
            if (output <= request.outputBefore) continue
            val snapshot = view.terminalSnapshot() ?: continue
            val layout = TmuxLayoutDetector.detect(snapshot, active.tmuxGesturesEnabled, styledBordersOnly = true)
            if (layout == null) {
                lastLayoutKey = null
                lastOutput = output
                stableSince = now
                continue
            }
            val key = tmuxLayoutKey(layout)
            if (output != lastOutput || key != lastLayoutKey) {
                lastOutput = output
                lastLayoutKey = key
                stableSince = now
            } else if (now - stableSince >= 200L) {
                freshLayout = true
                break
            }
        }
        if (!freshLayout) {
            Log.i(TMUX_RESTORE_TAG, "timeout waiting fresh tmux redraw; output=${active.emulator.outputRevision} lastLayout=${lastLayoutKey != null}")
            return@LaunchedEffect
        }
        if (!stillValid() || view.hasUncommittedImeText()) { Log.i(TMUX_RESTORE_TAG, "abort: changed after redraw"); return@LaunchedEffect }

        val current = TmuxLayoutDetector.detect(view.terminalSnapshot() ?: return@LaunchedEffect, active.tmuxGesturesEnabled, styledBordersOnly = true)
            ?: return@LaunchedEffect
        val command = tmuxRestoreTwoPaneCommand(request.target, current)
        if (command == null) {
            if (tmuxTwoPaneMatches(request.target, current)) {
                Log.i(TMUX_RESTORE_TAG, "confirmed without command at ${active.emulator.cols}x${active.emulator.rows}")
            }
            return@LaunchedEffect
        }

        val guardUntil = SystemClock.uptimeMillis() + 1_800L
        tmuxCommandGuardUntil = guardUntil
        Log.i(TMUX_RESTORE_TAG, "open prompt at ${active.emulator.cols}x${active.emulator.rows}: $command current=${tmuxLayoutDescription(current)}")
        // Feed tmux one state transition at a time. A single burst containing prefix, prompt,
        // command and Enter can lose its tail while tmux switches key tables. Wait until the
        // prompt row actually contains ':' before typing, then until the whole command is
        // echoed before pressing Enter. Never retry the prefix while a prompt may still be open.
        conn.send("\u0002:")
        var promptReady = false
        val promptStarted = SystemClock.uptimeMillis()
        while (isActive && SystemClock.uptimeMillis() - promptStarted < 900L) {
            delay(35L)
            if (!stillValid() || view.hasUncommittedImeText()) {
                conn.send("\u001b")
                return@LaunchedEffect
            }
            val snapshot = view.terminalSnapshot() ?: continue
            if (tmuxPromptLine(snapshot).trimStart().startsWith(":")) {
                promptReady = true
                break
            }
        }
        if (!promptReady) {
            Log.i(TMUX_RESTORE_TAG, "prompt did not open; cancelled")
            conn.send("\u001b")
            tmuxCommandGuardUntil = 0L
            return@LaunchedEffect
        }
        Log.i(TMUX_RESTORE_TAG, "prompt visible; typing command")
        conn.send(command)
        var commandEchoed = false
        val typingStarted = SystemClock.uptimeMillis()
        while (isActive && SystemClock.uptimeMillis() - typingStarted < 1_200L) {
            delay(35L)
            if (!stillValid() || view.hasUncommittedImeText()) {
                conn.send("\u001b")
                return@LaunchedEffect
            }
            val snapshot = view.terminalSnapshot() ?: continue
            if (tmuxPromptLine(snapshot).contains(command)) {
                commandEchoed = true
                break
            }
        }
        if (!commandEchoed) {
            Log.i(TMUX_RESTORE_TAG, "command was not fully echoed; cancelled before Enter")
            conn.send("\u001b")
            tmuxCommandGuardUntil = 0L
            return@LaunchedEffect
        }
        Log.i(TMUX_RESTORE_TAG, "command fully echoed; pressing Enter")
        conn.send("\r")
        var confirmed = false
        var lastObserved: TmuxLayout? = null
        var lastBottomAfterEnter: String? = null
        val verifyStarted = SystemClock.uptimeMillis()
        while (isActive && SystemClock.uptimeMillis() - verifyStarted < 1_600L) {
            delay(60L)
            val observed = TmuxLayoutDetector.detect(view.terminalSnapshot() ?: continue, active.tmuxGesturesEnabled, styledBordersOnly = true)
            lastObserved = observed
            val bottomNow = tmuxPromptLine(view.terminalSnapshot() ?: continue)
            if (bottomNow != lastBottomAfterEnter) {
                lastBottomAfterEnter = bottomNow
                Log.i(TMUX_RESTORE_TAG, "after Enter bottom=${bottomNow.take(140)}")
            }
            if (observed != null && tmuxTwoPaneMatches(request.target, observed)) {
                confirmed = true
                break
            }
        }
        if (isActive) {
            if (tmuxCommandGuardUntil == guardUntil) tmuxCommandGuardUntil = 0L
            Log.i(TMUX_RESTORE_TAG, if (confirmed) "confirmed after command" else "not confirmed before timeout; observed=${lastObserved?.let(::tmuxLayoutDescription) ?: "none"}; bottom=${tmuxPromptLine(view.terminalSnapshot() ?: return@LaunchedEffect)}")
        }
    }

    Column(Modifier.fillMaxSize().background(Color(0xFF020403))) {
        Box(Modifier.fillMaxWidth().weight(1f)) {
            key(active.id) {
                AndroidView(
                    factory = { ctx ->
                        TerminalView(ctx).also { terminalView = it }
                    },
                    update = { view ->
                        terminalView = view
                        view.setEmulator(active.emulator)
                        view.setTerminalFontSize(vm.settings.fontSizeSp.toFloat())
                        view.inputEnabled = active.state == TabConnectionState.CONNECTED
                        view.tmuxGesturesEnabled = active.tmuxGesturesEnabled
                        view.tmuxPrefixByte = TerminalDefaults.TMUX_PREFIX_BYTE
                        view.onInput = { bytes ->
                            tmuxInputRevision++
                            active.connection?.send(bytes)
                        }
                        view.onBeforeViewportResize = { snapshot ->
                            val layout = TmuxLayoutDetector.detect(snapshot, active.tmuxGesturesEnabled, styledBordersOnly = true)
                            Log.i(TMUX_RESTORE_TAG, "viewport before resize snapshot=${snapshot.cols}x${snapshot.rows} panes=${layout?.panes?.size ?: -1} ${layout?.let(::tmuxLayoutDescription) ?: ""}")
                            val nextRevision = tmuxResizeRevision + 1
                            tmuxResizeRevision = nextRevision
                            if (layout != null && layout.panes.size == 2 && tmuxTargetDirty) {
                                // The user just dragged a divider and another viewport change beat
                                // the capture loop: this pre-resize layout is still their valid final.
                                tmuxRestoreTarget = layout
                                tmuxTargetDirty = false
                            }
                            val target = tmuxRestoreTarget
                            if (layout != null && layout.panes.size == 2 && target != null) {
                                tmuxRestoreRequest = TmuxRestoreRequest(
                                    revision = nextRevision,
                                    target = target,
                                    ptySerialBefore = active.connection?.ptyApplySerial ?: 0L,
                                    outputBefore = active.emulator.outputRevision,
                                    inputRevision = tmuxInputRevision
                                )
                            } else {
                                tmuxRestoreRequest = null
                            }
                        }
                        view.onTmuxDividerResizeFinished = {
                            tmuxTargetDirty = true
                            tmuxCaptureRevision++
                        }
                        view.onQueryTmuxPanes = { callback ->
                            val connection = active.connection
                            if (connection != null && active.state == TabConnectionState.CONNECTED) {
                                connection.queryTmuxPanes(callback)
                            } else {
                                callback(null)
                            }
                        }
                        view.onResize = { c, r, w, h -> active.connection?.resize(c, r, w, h) }
                        view.onArmedChanged = { ctrl, alt ->
                            if (vm.activeTabId == active.id) {
                                ctrlArmed = ctrl
                                altArmed = alt
                            }
                        }
                        if (active.state == TabConnectionState.CONNECTED && autoFocusedView[0] !== view) {
                            autoFocusedView[0] = view
                            view.post {
                                if (vm.activeTabId == active.id && active.state == TabConnectionState.CONNECTED) {
                                    // Focus only so hardware keys work. With or without an external
                                    // keyboard, the software IME starts collapsed and opens only
                                    // when the keyboard button explicitly asks for it.
                                    view.focusWithoutKeyboard()
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
            when (active.state) {
                TabConnectionState.CONNECTING -> ConnectingPane(active)
                TabConnectionState.ERROR -> ConnectionErrorPane(vm, active)
                TabConnectionState.CONNECTED -> Unit
            }
            if (active.copyMode && active.state == TabConnectionState.CONNECTED) {
                Box(Modifier.align(Alignment.BottomCenter)) {
                    CopyModePalette(vm, active)
                }
            }
        }
        TerminalBottomBar(
            connected = active.state == TabConnectionState.CONNECTED,
            showTmux = showTmuxButton,
            imeVisible = imeVisible,
            ctrlArmed = ctrlArmed,
            altArmed = altArmed,
            fontSizeSp = vm.settings.fontSizeSp,
            onTmux = {
                terminalView?.hideKeyboardOnly()
                tmuxOpen = true
            },
            onKeyboard = {
                if (imeVisible) terminalView?.hideKeyboardOnly()
                else terminalView?.requestTerminalInput(true, allowWithPhysicalKeyboard = true)
            },
            onFontSmaller = { vm.updateSettings(vm.settings.copy(fontSizeSp = vm.settings.fontSizeSp - 1)) },
            onFontLarger = { vm.updateSettings(vm.settings.copy(fontSizeSp = vm.settings.fontSizeSp + 1)) },
            onCtrl = { terminalView?.toggleCtrl() },
            onAlt = { terminalView?.toggleAlt() },
            onKey = { code -> terminalView?.sendAccessoryKeyCode(code) }
        )
    }

    if (tmuxOpen) {
        TmuxControlSheet(vm = vm, session = active, onDismiss = { tmuxOpen = false })
    }
}

@Composable
private fun ConnectingPane(session: TerminalSession) {
    val s = LocalStrings.current
    Box(Modifier.fillMaxSize().background(Color(0xE0020403)), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = MoaTeal, strokeWidth = 3.dp, modifier = Modifier.size(38.dp))
            Spacer(Modifier.height(18.dp))
            Text(s.connectingSsh, color = MoaText, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
            Spacer(Modifier.height(6.dp))
            Text(
                "${session.host.username}@${session.host.address}:${session.host.port}",
                color = MoaMuted,
                fontFamily = FontFamily.Monospace,
                fontSize = 13.sp
            )
            Spacer(Modifier.height(10.dp))
            Text(s.tofuNote, color = MoaFaint, fontSize = 12.sp)
        }
    }
}

@Composable
private fun ConnectionErrorPane(vm: MoaViewModel, session: TerminalSession) {
    val s = LocalStrings.current
    Box(Modifier.fillMaxSize().background(Color(0xF2020403)), contentAlignment = Alignment.Center) {
        Surface(
            modifier = Modifier.padding(20.dp).widthIn(max = 560.dp),
            shape = RoundedCornerShape(24.dp),
            color = MoaSurface,
            border = BorderStroke(1.dp, MoaDanger.copy(alpha = 0.35f))
        ) {
            Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(58.dp).clip(RoundedCornerShape(18.dp)).background(MoaDanger.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.WifiOff, contentDescription = null, tint = MoaDanger, modifier = Modifier.size(30.dp))
                }
                Spacer(Modifier.height(14.dp))
                Text(s.sshErrorTitle(session.title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MoaText, textAlign = TextAlign.Center)
                Spacer(Modifier.height(5.dp))
                Text("${session.host.username}@${session.host.address}:${session.host.port}", color = MoaMuted, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                Spacer(Modifier.height(14.dp))
                Surface(shape = RoundedCornerShape(14.dp), color = MoaBg, border = BorderStroke(1.dp, MoaBorder), modifier = Modifier.fillMaxWidth()) {
                    Text(
                        session.errorMessage ?: s.unknownError,
                        color = Color(0xFFA4FFB6),
                        fontSize = 13.sp,
                        lineHeight = 20.sp,
                        modifier = Modifier.padding(14.dp)
                    )
                }
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        onClick = { vm.retrySession(session) },
                        shape = RoundedCornerShape(13.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MoaTeal, contentColor = Color(0xFF0A0A0A))
                    ) {
                        Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(s.retry, fontWeight = FontWeight.Bold)
                    }
                    TextButton(onClick = { vm.closeTab(session) }) { Text(s.closeTab, color = MoaMuted) }
                }
                Spacer(Modifier.height(8.dp))
                Text(s.editHostHintInError, color = MoaFaint, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun TerminalBottomBar(
    connected: Boolean,
    showTmux: Boolean,
    imeVisible: Boolean,
    ctrlArmed: Boolean,
    altArmed: Boolean,
    fontSizeSp: Int,
    onTmux: () -> Unit,
    onKeyboard: () -> Unit,
    onFontSmaller: () -> Unit,
    onFontLarger: () -> Unit,
    onCtrl: () -> Unit,
    onAlt: () -> Unit,
    onKey: (Int) -> Unit
) {
    val s = LocalStrings.current
    Surface(color = MoaPanel, modifier = Modifier.fillMaxWidth()) {
        Column {
            HorizontalDivider(color = MoaBorder.copy(alpha = 0.55f), thickness = 1.dp)
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(
                    modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (showTmux) {
                        Surface(
                            modifier = Modifier.height(32.dp).width(48.dp).clip(RoundedCornerShape(9.dp)).clickable(onClick = onTmux),
                            shape = RoundedCornerShape(9.dp),
                            color = MoaTealDark,
                            border = BorderStroke(1.dp, MoaTeal.copy(alpha = 0.75f))
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    "tmux",
                                    color = MoaTealBright,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Black,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    modifier = Modifier.clearAndSetSemantics { contentDescription = s.tmuxMenuCd }
                                )
                            }
                        }
                    }
                    KeyChip("Esc", enabled = connected) { onKey(KeyEvent.KEYCODE_ESCAPE) }
                    KeyChip("Ctrl", active = ctrlArmed, enabled = connected, onClick = onCtrl)
                    KeyChip("Alt", active = altArmed, enabled = connected, onClick = onAlt)
                    KeyChip("Tab", enabled = connected) { onKey(KeyEvent.KEYCODE_TAB) }
                    KeyChip("←", enabled = connected, repeatOnHold = true) { onKey(KeyEvent.KEYCODE_DPAD_LEFT) }
                    KeyChip("↓", enabled = connected, repeatOnHold = true) { onKey(KeyEvent.KEYCODE_DPAD_DOWN) }
                    KeyChip("↑", enabled = connected, repeatOnHold = true) { onKey(KeyEvent.KEYCODE_DPAD_UP) }
                    KeyChip("→", enabled = connected, repeatOnHold = true) { onKey(KeyEvent.KEYCODE_DPAD_RIGHT) }
                    KeyChip("Home", enabled = connected) { onKey(KeyEvent.KEYCODE_MOVE_HOME) }
                    KeyChip("End", enabled = connected) { onKey(KeyEvent.KEYCODE_MOVE_END) }
                    KeyChip("PgUp", enabled = connected) { onKey(KeyEvent.KEYCODE_PAGE_UP) }
                    KeyChip("PgDn", enabled = connected) { onKey(KeyEvent.KEYCODE_PAGE_DOWN) }
                    KeyChip("⌫", enabled = connected, repeatOnHold = true) { onKey(KeyEvent.KEYCODE_DEL) }
                    if (ctrlArmed || altArmed) {
                        Text(
                            s.oneShotModifier(ctrlArmed, altArmed),
                            color = MoaTealBright,
                            fontSize = 11.sp,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                    ControlIconButton(
                        Icons.Outlined.Remove,
                        s.fontSmallerCd,
                        enabled = connected && fontSizeSp > 11,
                        onClick = onFontSmaller
                    )
                    ControlIconButton(
                        Icons.Outlined.Add,
                        s.fontLargerCd,
                        enabled = connected && fontSizeSp < 24,
                        onClick = onFontLarger
                    )
                    ControlIconButton(
                        Icons.Outlined.Keyboard,
                        s.keyboardCd,
                        enabled = connected,
                        active = imeVisible,
                        onClick = onKeyboard
                    )
                }
            }
        }
    }
}

@Composable
private fun KeyChip(
    label: String,
    active: Boolean = false,
    enabled: Boolean = true,
    repeatOnHold: Boolean = false,
    onClick: () -> Unit
) {
    val currentOnClick by rememberUpdatedState(onClick)
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    var repeated by remember { mutableStateOf(false) }
    val indication = LocalIndication.current
    LaunchedEffect(repeatOnHold, enabled, pressed) {
        if (repeatOnHold && enabled && pressed) {
            repeated = true
            currentOnClick()
            delay(KEY_REPEAT_INITIAL_MS)
            while (true) {
                currentOnClick()
                delay(KEY_REPEAT_INTERVAL_MS)
            }
        }
    }
    Surface(
        modifier = Modifier.clip(RoundedCornerShape(9.dp)).clickable(
            interactionSource = interactionSource,
            indication = indication,
            enabled = enabled
        ) {
            if (!repeatOnHold || !repeated) currentOnClick()
            repeated = false
        },
        shape = RoundedCornerShape(9.dp),
        color = if (active && enabled) MoaTeal else MoaSurfaceHigh,
        border = BorderStroke(1.dp, if (active) MoaTealBright else MoaBorder)
    ) {
        Box(Modifier.height(32.dp).padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
            Text(
                label,
                color = when {
                    !enabled -> MoaFaint
                    active -> Color(0xFF0A0A0A)
                    else -> MoaText
                },
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                maxLines = 1
            )
        }
    }
}

private const val KEY_REPEAT_INITIAL_MS = 400L
private const val KEY_REPEAT_INTERVAL_MS = 50L

@Composable
private fun ControlIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    enabled: Boolean,
    active: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier.size(width = 38.dp, height = 32.dp).clip(RoundedCornerShape(9.dp)).clickable(enabled = enabled, onClick = onClick),
        shape = RoundedCornerShape(9.dp),
        color = when {
            active -> MoaTeal.copy(alpha = 0.22f)
            else -> MoaSurfaceHigh
        },
        border = BorderStroke(1.dp, if (active) MoaTeal else MoaBorder)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                icon,
                contentDescription = contentDescription,
                tint = when {
                    !enabled -> MoaFaint
                    active -> MoaTealBright
                    else -> MoaText
                },
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun EmptyTerminalScreen(vm: MoaViewModel) {
    val s = LocalStrings.current
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Surface(shape = RoundedCornerShape(26.dp), color = MoaSurface, border = BorderStroke(1.dp, MoaBorder), modifier = Modifier.widthIn(max = 500.dp)) {
            Column(Modifier.padding(30.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(70.dp).clip(RoundedCornerShape(22.dp)).background(MoaTeal.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Terminal, contentDescription = null, tint = MoaTeal, modifier = Modifier.size(36.dp))
                }
                Spacer(Modifier.height(16.dp))
                Text(s.emptyTerminalTitle, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MoaText)
                Spacer(Modifier.height(8.dp))
                Text(
                    s.emptyTerminalBody,
                    color = MoaMuted,
                    fontSize = 14.sp,
                    lineHeight = 21.sp,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(20.dp))
                Button(
                    onClick = { vm.navigate(MainDestination.SNIPPETS) },
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MoaTeal, contentColor = Color(0xFF0A0A0A))
                ) { Text(s.goToSnippets, fontWeight = FontWeight.Bold) }
            }
        }
    }
}
